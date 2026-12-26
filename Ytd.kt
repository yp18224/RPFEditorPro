package com.example.rpfeditor

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// ===== Editor isi .ytd (v15) =====
// Modul format murni Kotlin (tanpa Android) supaya bisa diuji di JVM.
//
// .ytd: RSC7 versi 13, system segment = pgDictionary<grcTexture>,
// graphics segment = data piksel. Struktur mengikuti layout 64-bit
// yang dipakai CodeWalker/OpenIV:
//   dictionary 64 byte: 0x20 ptr daftar hash nama (u32 JOAAT urut),
//     0x28 u16 jumlah, 0x30 ptr daftar ptr tekstur, 0x38 u16 jumlah.
//   grcTexture 144 byte: 0x28 ptr nama, 0x50 u16 width, 0x52 height,
//     0x54 depth, 0x56 stride, 0x58 format, 0x5D u8 levels,
//     0x70 ptr data di graphics segment.
// Format di 0x58: kode D3DFMT atau FourCC. Port Android GTA V memakai
// FourCC ASTC (mis. "AS66" = ASTC 6x6, 16 byte/blok) selain DXT/BC7;
// format blok Android lain (ETC/ATC) juga diterima sebagai data blok
// apa adanya: bisa dibuka, diekstrak DDS, di-replace/add dari DDS,
// tetapi pratinjau/encode dari PNG belum didukung.
// Pointer virtual: system 0x50000000+offset, graphics 0x60000000+offset.
// Rebuild memakai page packing: blok tidak boleh melintasi batas page
// (game memetakan tiap page terpisah), page terbesar dulu.


internal fun joaatHash(name: String): Int {
    var hash = 0
    for (ch in name.lowercase(Locale.US)) {
        hash += ch.code
        hash += hash shl 10
        hash = hash xor (hash ushr 6)
    }
    hash += hash shl 3
    hash = hash xor (hash ushr 11)
    hash += hash shl 15
    return hash
}

internal fun align16(value: Int): Int = (value + 15) and 15.inv()

internal class BinWriter(val bytes: ByteArray) {
    fun u8(off: Int, v: Int) { bytes[off] = (v and 0xFF).toByte() }
    fun u16(off: Int, v: Int) {
        bytes[off] = (v and 0xFF).toByte()
        bytes[off + 1] = ((v ushr 8) and 0xFF).toByte()
    }
    fun u32(off: Int, v: Int) {
        for (i in 0 until 4) bytes[off + i] = ((v ushr (8 * i)) and 0xFF).toByte()
    }
    fun u64(off: Int, v: Long) {
        for (i in 0 until 8) bytes[off + i] = ((v ushr (8 * i)) and 0xFF).toByte()
    }
}

internal class BinReader(val bytes: ByteArray, val base: Int = 0) {
    fun u8(off: Int): Int = bytes[base + off].toInt() and 0xFF
    fun u16(off: Int): Int = u8(off) or (u8(off + 1) shl 8)
    fun u32(off: Int): Int =
        u8(off) or (u8(off + 1) shl 8) or (u8(off + 2) shl 16) or (u8(off + 3) shl 24)
    fun u64(off: Int): Long {
        var v = 0L
        for (i in 7 downTo 0) v = (v shl 8) or u8(off + i).toLong()
        return v
    }
    fun cString(off: Int, limit: Int): String {
        require(off in 0 until limit) { "Pointer string di luar segment." }
        var end = off
        while (end < limit && bytes[base + end].toInt() != 0) end++
        require(end < limit) { "String tidak diakhiri NUL." }
        return String(bytes, base + off, end - off, Charsets.UTF_8)
    }
}

// ---------- RSC7 ----------

internal object Rsc7 {
    val ownerMark: String = "RPF Editor Pro - Yudha Pratama"
    const val MAGIC = 0x37435352 // "RSC7"
    const val SYSTEM_BASE = 0x50000000L
    const val GRAPHICS_BASE = 0x60000000L
    private const val MAX_INFLATED = 768L * 1024 * 1024

    class Parts(
        val version: Int,
        val systemFlags: Int,
        val graphicsFlags: Int,
        val system: ByteArray,
        val graphics: ByteArray
    )

    class PackedSection(
        val bytes: ByteArray,
        val offsets: IntArray,
        val flagsNoVersion: Int
    )

    /**
     * Rentang byte di dalam array yang sudah ada, tanpa menyalin.
     * Dipakai agar data tekstur .ytd besar tidak digandakan di
     * memori: tekstur menunjuk langsung ke graphics segment asli.
     */
    class Slice(val bytes: ByteArray, val offset: Int, val size: Int) {
        constructor(bytes: ByteArray) : this(bytes, 0, bytes.size)
    }

    /** Satu potong keluaran layout: slice data, atau nol bila null. */
    class LayoutSegment(val slice: Slice?, val size: Int)

    /**
     * Hasil page packing tanpa materialisasi byte segment: cukup
     * offset tiap blok, flags, dan urutan potongan keluarannya,
     * sehingga segment besar bisa di-deflate streaming dari data
     * aslinya tanpa salinan segment utuh kedua.
     */
    class SectionLayout(
        val offsets: IntArray,
        val flagsNoVersion: Int,
        val totalSize: Int,
        val segments: List<LayoutSegment>
    )

    fun isRsc7(bytes: ByteArray): Boolean =
        bytes.size >= 16 && BinReader(bytes).u32(0) == MAGIC

    fun sizeFromFlags(flags: Int): Long {
        val base = 0x200L shl (flags and 0xF)
        val units = ((flags ushr 27) and 1) * 1L +
            ((flags ushr 26) and 1) * 2L +
            ((flags ushr 25) and 1) * 4L +
            ((flags ushr 24) and 1) * 8L +
            ((flags ushr 17) and 0x7F) * 16L +
            ((flags ushr 11) and 0x3F) * 32L +
            ((flags ushr 7) and 0xF) * 64L +
            ((flags ushr 5) and 0x3) * 128L +
            ((flags ushr 4) and 1) * 256L
        return base * units
    }

    /** Jumlah page segment dari flags RSC7. */
    fun pageCount(flags: Int): Int =
        ((flags ushr 27) and 1) + ((flags ushr 26) and 1) +
            ((flags ushr 25) and 1) + ((flags ushr 24) and 1) +
            ((flags ushr 17) and 0x7F) + ((flags ushr 11) and 0x3F) +
            ((flags ushr 7) and 0xF) + ((flags ushr 5) and 0x3) +
            ((flags ushr 4) and 1)

    fun parse(bytes: ByteArray): Parts {
        require(bytes.size >= 16) { "File resource terlalu kecil." }
        val r = BinReader(bytes)
        require(r.u32(0) == MAGIC) { "Bukan resource RSC7 (magic tidak cocok)." }
        val version = r.u32(4)
        val systemFlags = r.u32(8)
        val graphicsFlags = r.u32(12)
        require((systemFlags ushr 28) != 9 && (graphicsFlags ushr 28) != 9) {
            "Resource terenkripsi belum didukung."
        }
        val systemSize = sizeFromFlags(systemFlags)
        val graphicsSize = sizeFromFlags(graphicsFlags)
        val total = systemSize + graphicsSize
        require(total in 0..MAX_INFLATED) {
            "Ukuran segment RSC7 tidak masuk akal: $total byte."
        }
        // Inflate langsung ke array system dan graphics masing-masing:
        // tanpa salinan body dan tanpa payload gabungan yang lalu
        // disalin lagi saat dipecah (hemat dua salinan segment besar).
        val system = ByteArray(systemSize.toInt())
        val graphics = ByteArray(graphicsSize.toInt())
        if (!inflateInto(bytes, 16, system, graphics)) {
            if ((bytes.size - 16).toLong() == total) {
                bytes.copyInto(system, 0, 16, 16 + system.size)
                bytes.copyInto(
                    graphics, 0, 16 + system.size, 16 + total.toInt()
                )
            } else {
                throw IllegalArgumentException(
                    "Isi RSC7 tidak dapat di-decompress (deflate rusak atau varian tidak dikenal)."
                )
            }
        }
        return Parts(version, systemFlags, graphicsFlags, system, graphics)
    }

    /**
     * v1.0.17 hemat RAM: parse RSC7 streaming dari file.
     * File terkompresi tidak dibaca utuh ke ByteArray dulu
     * (dulu salinan terkompresi + system + graphics ditahan
     * bersamaan, heap 512 MB penuh saat membuka .ytd besar
     * di Editor 3D). Yang dialokasikan hanya system dan
     * graphics segment hasil inflate.
     */
    fun parseFile(file: File): Parts {
        require(file.length() >= 16L) {
            "File resource terlalu kecil."
        }
        val header = ByteArray(16)
        FileInputStream(file).use { input ->
            var got = 0
            while (got < 16) {
                val n = input.read(header, got, 16 - got)
                require(n > 0) { "Header RSC7 terpotong." }
                got += n
            }
        }
        val r = BinReader(header)
        require(r.u32(0) == MAGIC) {
            "Bukan resource RSC7 (magic tidak cocok)."
        }
        val version = r.u32(4)
        val systemFlags = r.u32(8)
        val graphicsFlags = r.u32(12)
        require((systemFlags ushr 28) != 9 &&
            (graphicsFlags ushr 28) != 9) {
            "Resource terenkripsi belum didukung."
        }
        val systemSize = sizeFromFlags(systemFlags)
        val graphicsSize = sizeFromFlags(graphicsFlags)
        val total = systemSize + graphicsSize
        require(total in 0..MAX_INFLATED) {
            "Ukuran segment RSC7 tidak masuk akal: $total byte."
        }
        val system = ByteArray(systemSize.toInt())
        val graphics = ByteArray(graphicsSize.toInt())
        val rawStored = file.length() - 16L == total
        FileInputStream(file).use { input ->
            var skipped = 0L
            while (skipped < 16L) {
                val n = input.skip(16L - skipped)
                require(n > 0) { "Header RSC7 terpotong." }
                skipped += n
            }
            if (rawStored) {
                for (target in listOf(system, graphics)) {
                    var got = 0
                    while (got < target.size) {
                        val n = input.read(
                            target, got, target.size - got
                        )
                        require(n > 0) {
                            "Isi RSC7 terpotong."
                        }
                        got += n
                    }
                }
            } else {
                val inflater = Inflater(true)
                try {
                    val chunk = ByteArray(256 * 1024)
                    var done = 0L
                    while (done < total) {
                        if (inflater.needsInput()) {
                            val n = input.read(chunk)
                            require(n > 0) {
                                "Isi RSC7 tidak dapat " +
                                    "di-decompress (deflate " +
                                    "rusak atau varian tidak " +
                                    "dikenal)."
                            }
                            inflater.setInput(chunk, 0, n)
                        }
                        val produced = if (done < system.size) {
                            inflater.inflate(
                                system, done.toInt(),
                                system.size - done.toInt()
                            )
                        } else {
                            inflater.inflate(
                                graphics,
                                (done - system.size).toInt(),
                                (total - done).toInt()
                            )
                        }
                        if (produced == 0) {
                            require(!inflater.finished() &&
                                !inflater.needsDictionary()) {
                                "Isi RSC7 tidak dapat " +
                                    "di-decompress (deflate " +
                                    "rusak atau varian tidak " +
                                    "dikenal)."
                            }
                        } else done += produced
                    }
                } finally {
                    inflater.end()
                }
            }
        }
        return Parts(
            version, systemFlags, graphicsFlags, system, graphics
        )
    }

    /**
     * Inflate body deflate mentah mulai [inputOffset] berurutan ke
     * [first] lalu [second]. True hanya bila tepat sebesar kedua
     * array terisi penuh.
     */
    internal fun inflateInto(
        input: ByteArray, inputOffset: Int,
        first: ByteArray, second: ByteArray
    ): Boolean {
        val expected = first.size + second.size
        if (expected == 0) return true
        val inflater = Inflater(true)
        return try {
            inflater.setInput(input, inputOffset, input.size - inputOffset)
            var done = 0
            while (done < expected) {
                val n = if (done < first.size) {
                    inflater.inflate(first, done, first.size - done)
                } else {
                    inflater.inflate(
                        second, done - first.size, expected - done
                    )
                }
                if (n == 0) {
                    if (inflater.finished() || inflater.needsInput() ||
                        inflater.needsDictionary()
                    ) break
                } else done += n
            }
            done == expected
        } catch (_: Throwable) {
            false
        } finally {
            inflater.end()
        }
    }

    fun deflateRaw(data: ByteArray): ByteArray =
        deflateSlices(listOf(Slice(data)))

    /**
     * Deflate streaming dari potongan-potongan data apa adanya:
     * segment besar tidak perlu digabung/disalin menjadi satu
     * payload dulu. Potongan null berarti byte nol sebanyak
     * ukurannya (padding page). Tanpa flush di tengah, hasil
     * decompress-nya persis rangkaian potongan itu.
     */
    fun deflateRaw(segments: List<LayoutSegment>): ByteArray {
        val total = segments.sumOf { it.size.toLong() }
        val out = ByteArrayOutputStream(
            minOf(maxOf(total / 4, 64L * 1024), 32L * 1024 * 1024).toInt()
        )
        deflateInto(segments, out)
        return out.toByteArray()
    }

    /** Deflate streaming langsung ke [out] yang sudah berisi header. */
    fun deflateInto(segments: List<LayoutSegment>, out: OutputStream) {
        val deflater = Deflater(Deflater.BEST_COMPRESSION, true)
        try {
            val buffer = ByteArray(256 * 1024)
            val zeros = ByteArray(256 * 1024)
            fun drain() {
                while (!deflater.needsInput()) {
                    val n = deflater.deflate(buffer)
                    if (n > 0) out.write(buffer, 0, n)
                    if (n == 0) break
                }
            }
            for (segment in segments) {
                var remaining = segment.size
                var pos = segment.slice?.offset ?: 0
                while (remaining > 0) {
                    val chunk = minOf(remaining, 8 * 1024 * 1024)
                    if (segment.slice != null) {
                        deflater.setInput(segment.slice.bytes, pos, chunk)
                    } else {
                        deflater.setInput(zeros, 0, minOf(chunk, zeros.size))
                    }
                    val fed = if (segment.slice != null) chunk
                        else minOf(chunk, zeros.size)
                    drain()
                    pos += fed
                    remaining -= fed
                }
            }
            deflater.finish()
            while (!deflater.finished()) {
                val n = deflater.deflate(buffer)
                if (n > 0) out.write(buffer, 0, n)
            }
        } finally {
            deflater.end()
        }
    }

    fun deflateSlices(slices: List<Slice>): ByteArray =
        deflateRaw(slices.map { LayoutSegment(it, it.size) })

    // Page packing: ukuran page = base * mult, base = 0x200 << shift,
    // mult di [256,128,64,32,16,8,4,2,1] dengan jumlah page per mult
    // dibatasi lebar field flags. Blok tidak melintasi batas page.
    // Page terkecil yang dipakai game adalah 8 KiB (fixture
    // ped_sp_overlay_txds.rpf: system selalu satu page 8 KiB,
    // graphics 8/32/64/128 KiB). Page 512 B-4 KiB membuat game
    // crash "PageMap overflow (pm=0+0 < map=1+1)" walau rumus
    // ukuran segment dari flags benar, jadi page di bawah 8 KiB
    // tidak pernah dibuat.
    // Page diurutkan terbesar dulu di dalam segment (seperti urutan
    // yang diturunkan game dari flags), jadi blok root harus berada
    // di page terbesar agar tetap di offset 0.
    fun packSection(blocks: List<ByteArray>, rootFirst: Boolean = true): PackedSection {
        val layout = packLayout(blocks.map { Slice(it) }, rootFirst)
        val bytes = ByteArray(layout.totalSize)
        var cursor = 0
        for (segment in layout.segments) {
            if (segment.slice != null && segment.size > 0) {
                segment.slice.bytes.copyInto(
                    bytes, cursor, segment.slice.offset,
                    segment.slice.offset + segment.size
                )
            }
            cursor += segment.size
        }
        return PackedSection(bytes, layout.offsets, layout.flagsNoVersion)
    }

    /**
     * Page packing yang sama persis dengan [packSection], tetapi
     * hasilnya hanya layout (offset, flags, urutan potongan) tanpa
     * menyalin isi blok ke array segment baru.
     */
    fun packLayout(blocks: List<Slice>, rootFirst: Boolean = true): SectionLayout {
        val offsets = IntArray(blocks.size) { -1 }
        if (blocks.isEmpty() || blocks.all { it.size == 0 }) {
            return SectionLayout(offsets, 0, 0, emptyList())
        }
        val largest = blocks.maxOf { align16(it.size) }
        for (shift in 0..14) {
            val basePage = 0x200 shl shift
            if (basePage * 256 < largest) continue
            val packed = tryPack(blocks, basePage, shift, rootFirst)
            if (packed != null) return packed
        }
        throw IllegalArgumentException(
            "Segment terlalu besar untuk page RSC7 (blok terbesar $largest byte)."
        )
    }

    private class Page(val mult: Int, val size: Int) {
        var used: Int = 0
        val placements = mutableListOf<Pair<Int, Int>>() // blockIndex to within
    }

    private fun tryPack(
        blocks: List<Slice>, basePage: Int, shift: Int, rootFirst: Boolean
    ): SectionLayout? {
        val mults = intArrayOf(256, 128, 64, 32, 16, 8, 4, 2, 1)
        val caps = intArrayOf(1, 3, 15, 63, 127, 1, 1, 1, 1)
        val flagShifts = intArrayOf(4, 5, 7, 11, 17, 24, 25, 26, 27)
        val counts = IntArray(mults.size)
        val pages = mutableListOf<Page>()
        fun smallestMultIndex(need: Int): Int {
            for (i in mults.indices.reversed()) {
                if (basePage * mults[i] < 8192) continue
                if (basePage * mults[i] >= need) return i
            }
            return -1
        }
        fun newPage(multIndex: Int): Page? {
            if (basePage * mults[multIndex] < 8192) return null
            if (counts[multIndex] >= caps[multIndex]) return null
            val page = Page(mults[multIndex], basePage * mults[multIndex])
            counts[multIndex]++
            pages.add(page)
            return page
        }
        val order = if (rootFirst) {
            mutableListOf(0).apply {
                addAll((1 until blocks.size)
                    .sortedByDescending { align16(blocks[it].size) })
            }
        } else {
            blocks.indices.sortedByDescending { align16(blocks[it].size) }
                .toMutableList()
        }
        // Mult page root = mult terbesar yang dibutuhkan blok mana pun,
        // supaya page root termasuk yang terbesar dan root tetap di 0
        // setelah page diurutkan menurun.
        var rootMultIndex = -1
        if (rootFirst && blocks.isNotEmpty() && blocks[0].size > 0) {
            var maxMult = 1
            for (block in blocks) {
                val need = align16(block.size)
                if (need == 0) continue
                val idx = smallestMultIndex(need)
                if (idx < 0) return null
                if (mults[idx] > maxMult) maxMult = mults[idx]
            }
            rootMultIndex = mults.indexOf(maxMult)
        }
        for (index in order) {
            val need = align16(blocks[index].size)
            if (need == 0) continue
            val isRoot = rootFirst && index == 0
            // Best-fit ke page yang sudah ada (root selalu page baru).
            var best: Page? = null
            if (!isRoot) {
                for (page in pages) {
                    val free = page.size - page.used
                    if (free >= need && (best == null || free < best.size - best.used)) {
                        best = page
                    }
                }
            }
            val page = best ?: run {
                if (isRoot && rootMultIndex >= 0) {
                    newPage(rootMultIndex)
                } else {
                    var created: Page? = null
                    // Page terkecil yang muat; bila cap-nya penuh, naik
                    // ke mult yang lebih besar.
                    var i = smallestMultIndex(need)
                    while (i >= 0 && created == null) {
                        created = newPage(i)
                        i--
                    }
                    created
                }
            } ?: return null
            page.placements.add(index to page.used)
            page.used += need
        }
        if (pages.size > 128) return null
        // Page terbesar dulu; sort stabil menjaga page root (dibuat
        // pertama, mult terbesar) tetap paling depan.
        val sortedPages = pages.sortedByDescending { it.mult }
        val offsets = IntArray(blocks.size) { -1 }
        var cursor = 0
        for (page in sortedPages) {
            for ((index, within) in page.placements) {
                offsets[index] = cursor + within
            }
            cursor += page.size
        }
        if (rootFirst && blocks.isNotEmpty() && blocks[0].size > 0 && offsets[0] != 0) {
            return null
        }
        var flags = shift
        for (i in mults.indices) {
            flags = flags or (counts[i] shl flagShifts[i])
        }
        if (sizeFromFlags(flags) != cursor.toLong()) return null
        // Urutan keluaran: tiap page terbesar dulu, blok di dalam
        // page menurut offset-nya, celah antarblok dan sisa page
        // adalah nol — persis isi array hasil packing lama, tetapi
        // tanpa menyalin datanya.
        val segments = mutableListOf<LayoutSegment>()
        for (page in sortedPages) {
            var pos = 0
            for ((index, within) in page.placements.sortedBy { it.second }) {
                if (within > pos) {
                    segments.add(LayoutSegment(null, within - pos))
                }
                val block = blocks[index]
                segments.add(LayoutSegment(block, block.size))
                pos = within + block.size
            }
            if (page.size > pos) {
                segments.add(LayoutSegment(null, page.size - pos))
            }
        }
        return SectionLayout(offsets, flags, cursor, segments)
    }

    fun buildFromSections(
        version: Int, system: PackedSection, graphics: PackedSection
    ): ByteArray = buildFromSegments(
        version, system.flagsNoVersion, graphics.flagsNoVersion,
        listOf(
            LayoutSegment(Slice(system.bytes), system.bytes.size),
            LayoutSegment(Slice(graphics.bytes), graphics.bytes.size)
        )
    )

    /** Bangun RSC7 dengan deflate streaming dari potongan data. */
    fun buildFromSegments(
        version: Int,
        systemFlagsNoVersion: Int,
        graphicsFlagsNoVersion: Int,
        segments: List<LayoutSegment>
    ): ByteArray {
        val total = segments.sumOf { it.size.toLong() }
        // Kapasitas awal dibatasi 8 MB: BAOS yang tumbuh menggandakan
        // array internalnya, dan toByteArray menyalin lagi, jadi
        // kapasitas awal 32 MB membuang RAM di HP kecil. Jalur simpan
        // editor memakai buildFromSegmentsTo langsung ke file.
        val out = ByteArrayOutputStream(
            minOf(maxOf(total / 4, 64L * 1024), 8L * 1024 * 1024).toInt() + 16
        )
        buildFromSegmentsTo(
            version, systemFlagsNoVersion, graphicsFlagsNoVersion, segments, out
        )
        return out.toByteArray()
    }

    /**
     * Seperti [buildFromSegments] tetapi hasil deflate ditulis
     * streaming ke [out] (file staged), tanpa menahan seluruh hasil
     * .ytd sebagai ByteArray di RAM.
     */
    fun buildFromSegmentsTo(
        version: Int,
        systemFlagsNoVersion: Int,
        graphicsFlagsNoVersion: Int,
        segments: List<LayoutSegment>,
        out: OutputStream
    ) {
        val systemFlags = systemFlagsNoVersion or ((version ushr 4 and 0xF) shl 28)
        val graphicsFlags = graphicsFlagsNoVersion or ((version and 0xF) shl 28)
        val header = ByteArray(16)
        val w = BinWriter(header)
        w.u32(0, MAGIC)
        w.u32(4, version)
        w.u32(8, systemFlags)
        w.u32(12, graphicsFlags)
        out.write(header)
        deflateInto(segments, out)
    }

    /** Bangun RSC7 dari satu blok system (+ satu blok graphics). */
    fun buildSingle(
        version: Int, system: ByteArray, graphics: ByteArray = ByteArray(0)
    ): ByteArray {
        val sys = packSection(listOf(system))
        val gfx = if (graphics.isEmpty()) {
            PackedSection(ByteArray(0), intArrayOf(-1), 0)
        } else packSection(listOf(graphics), rootFirst = false)
        return buildFromSections(version, sys, gfx)
    }
}

// ---------- Format tekstur ----------

internal class TexFormat(
    val code: Int,
    val label: String,
    val blockBytes: Int, // >0 untuk format blok
    val bytesPerPixel: Int, // >0 untuk format tak terkompresi
    val blockWidth: Int = 4,
    val blockHeight: Int = 4,
    // Format blok yang datanya hanya disalin apa adanya (ASTC/ETC/ATC):
    // pratinjau dan encode dari gambar belum didukung.
    val opaqueBlock: Boolean = false
) {
    // v0.7.47: format ASTC normal ANxx dibuat baru tiap
    // fromCode() (bukan singleton seperti ASxx), jadi
    // perbandingan == antar instance selalu gagal dan
    // verifikasi konversi .ytd menolak tekstur normal
    // Android (lowr_normal_000/accs_normal_000 mod
    // s_f_y_stripper) sebagai "berubah" padahal kode
    // formatnya sama persis. Kesetaraan format ditentukan
    // kode formatnya.
    override fun equals(other: Any?): Boolean =
        other is TexFormat && other.code == code

    override fun hashCode(): Int = code

    val isBlock: Boolean get() = blockBytes > 0

    // ASTC sRGB ("AS55") maupun unorm/normal ("AN55", dipakai
    // tekstur normal tertanam .ydd Android asli).
    val isAstc: Boolean get() = label.startsWith("ASTC")

    fun levelSize(width: Int, height: Int): Long =
        if (isBlock) {
            ((width + blockWidth - 1) / blockWidth).toLong() *
                ((height + blockHeight - 1) / blockHeight) * blockBytes
        } else {
            width.toLong() * height * bytesPerPixel
        }

    fun chainSize(width: Int, height: Int, levels: Int, depth: Int = 1): Long {
        var total = 0L
        var w = width
        var h = height
        repeat(levels) {
            total += levelSize(w, h)
            w = max(1, w / 2)
            h = max(1, h / 2)
        }
        return total * depth
    }

    fun stride(width: Int): Int =
        if (isBlock) ((width + blockWidth - 1) / blockWidth) * blockBytes
        else width * bytesPerPixel

    companion object {
        private fun fourCc(s: String): Int =
            s[0].code or (s[1].code shl 8) or (s[2].code shl 16) or (s[3].code shl 24)

        val DXT1 = TexFormat(fourCc("DXT1"), "DXT1", 8, 0)
        val DXT3 = TexFormat(fourCc("DXT3"), "DXT3", 16, 0)
        val DXT5 = TexFormat(fourCc("DXT5"), "DXT5", 16, 0)
        val ATI1 = TexFormat(fourCc("ATI1"), "ATI1/BC4", 8, 0)
        val ATI2 = TexFormat(fourCc("ATI2"), "ATI2/BC5", 16, 0)
        // BC7 di resource Legacy: FourCC "BC7 " (0x20374342, seperti
        // enum TextureFormat CodeWalker); DDS DX10 memakai DXGI 98/99.
        // Ukuran blok 16 byte; pratinjau/encode BC7 belum didukung,
        // replace/add dari DDS BC7 mempertahankan data apa adanya.
        val BC7 = TexFormat(fourCc("BC7 "), "BC7", 16, 0, opaqueBlock = true)

        // ASTC: FourCC "AS" + digit lebar/tinggi blok (10 = ':', 12 = '<'),
        // selalu 16 byte per blok. Dipakai port Android GTA V.
        private fun astc(fourCcText: String, w: Int, h: Int) =
            TexFormat(fourCc(fourCcText), "ASTC ${w}x$h", 16, 0, w, h, opaqueBlock = true)

        val ASTC_4x4 = astc("AS44", 4, 4)
        val ASTC_5x4 = astc("AS54", 5, 4)
        val ASTC_5x5 = astc("AS55", 5, 5)
        val ASTC_6x5 = astc("AS65", 6, 5)
        val ASTC_6x6 = astc("AS66", 6, 6)
        val ASTC_8x5 = astc("AS85", 8, 5)
        val ASTC_8x6 = astc("AS86", 8, 6)
        val ASTC_8x8 = astc("AS88", 8, 8)
        val ASTC_10x5 = astc("AS:5", 10, 5)
        val ASTC_10x6 = astc("AS:6", 10, 6)
        val ASTC_10x8 = astc("AS:8", 10, 8)
        val ASTC_10x10 = astc("AS::", 10, 10)
        val ASTC_12x10 = astc("AS<:", 12, 10)
        val ASTC_12x12 = astc("AS<<", 12, 12)

        val ASTC_FORMATS = listOf(
            ASTC_4x4, ASTC_5x4, ASTC_5x5, ASTC_6x5, ASTC_6x6, ASTC_8x5,
            ASTC_8x6, ASTC_8x8, ASTC_10x5, ASTC_10x6, ASTC_10x8,
            ASTC_10x10, ASTC_12x10, ASTC_12x12
        )

        // Format blok Android lain yang mungkin muncul di port mobile.
        val ETC1 = TexFormat(fourCc("ETC1"), "ETC1", 8, 0, opaqueBlock = true)
        val ETC2_RGBA = TexFormat(fourCc("ETC2"), "ETC2 RGBA", 16, 0, opaqueBlock = true)
        val EAC_R11 = TexFormat(fourCc("EAC "), "EAC R11", 8, 0, opaqueBlock = true)
        val EAC_RG11 = TexFormat(fourCc("EAC2"), "EAC RG11", 16, 0, opaqueBlock = true)
        val ATC = TexFormat(fourCc("ATC "), "ATC", 8, 0, opaqueBlock = true)
        val ATCE = TexFormat(fourCc("ATCE"), "ATC explicit alpha", 16, 0, opaqueBlock = true)
        val ATCI = TexFormat(fourCc("ATCI"), "ATC interpolated alpha", 16, 0, opaqueBlock = true)
        val A8R8G8B8 = TexFormat(21, "A8R8G8B8", 0, 4)
        val X8R8G8B8 = TexFormat(22, "X8R8G8B8", 0, 4)
        val R5G6B5 = TexFormat(23, "R5G6B5", 0, 2)
        val A1R5G5B5 = TexFormat(25, "A1R5G5B5", 0, 2)
        val A4R4G4B4 = TexFormat(26, "A4R4G4B4", 0, 2)
        val A8 = TexFormat(28, "A8", 0, 1)
        val A8B8G8R8 = TexFormat(32, "A8B8G8R8", 0, 4)
        val G16R16 = TexFormat(34, "G16R16", 0, 4)
        val A16B16G16R16 = TexFormat(36, "A16B16G16R16", 0, 8)
        val L8 = TexFormat(50, "L8", 0, 1)
        val A8L8 = TexFormat(51, "A8L8", 0, 2)
        val L16 = TexFormat(81, "L16", 0, 2)

        private val byCode = (listOf(
            DXT1, DXT3, DXT5, ATI1, ATI2, BC7, A8R8G8B8, X8R8G8B8, R5G6B5,
            A1R5G5B5, A4R4G4B4, A8, A8B8G8R8, G16R16, A16B16G16R16,
            L8, A8L8, L16, ETC1, ETC2_RGBA, EAC_R11, EAC_RG11, ATC, ATCE, ATCI
        ) + ASTC_FORMATS).associateBy { it.code }

        fun fromCode(code: Int): TexFormat? = when (code) {
            // Kode lama/DXGI yang pernah ditulis versi sebelumnya.
            98, 99, fourCc("BC7\u0000") -> BC7
            else -> byCode[code] ?: astcFromCode(code)
        }

        // FourCC ASTC generik "AS"/"AN" + digit blok (10=':', 12='<'),
        // mis. AN55 = ASTC 5x5 unorm untuk normal map Android.
        private fun astcFromCode(code: Int): TexFormat? {
            val c0 = (code and 0xFF).toChar()
            val c1 = ((code ushr 8) and 0xFF).toChar()
            if (c0 != 'A' || (c1 != 'S' && c1 != 'N')) return null
            fun dim(c: Char): Int? = when (c) {
                in '4'..'9' -> c - '0'
                ':' -> 10
                '<' -> 12
                else -> null
            }
            val w = dim(((code ushr 16) and 0xFF).toChar()) ?: return null
            val h = dim(((code ushr 24) and 0xFF).toChar()) ?: return null
            if (w !in 4..12 || h !in 4..12) return null
            return TexFormat(
                code, "ASTC ${w}x$h", 16, 0, w, h, opaqueBlock = true
            )
        }

        fun fullMipCount(width: Int, height: Int): Int {
            var levels = 1
            var w = width
            var h = height
            while (w > 1 || h > 1) {
                w = max(1, w / 2)
                h = max(1, h / 2)
                levels++
            }
            return levels
        }
    }
}

// ---------- .ytd ----------

internal class YtdTexture(
    var name: String,
    var width: Int,
    var height: Int,
    var depth: Int,
    var format: TexFormat,
    var levels: Int,
    initialData: ByteArray,
    // Struct grcTexture asli/default. Ukurannya TIDAK selalu 144:
    // port Android GTA V memakai struct 176 byte (fixture
    // ped_sp_overlay_txds.rpf: dict 64 + struct 176, hash di 240).
    // Memotongnya ke 144 dan memakai template PC (vtable/stride
    // PC) membuat game crash PageMap overflow walau flags benar.
    var template: ByteArray,
    var formatCode: Int = format.code, // kode format persis di file asli
    // Stride persis dari file asli (0 = hitung dari format).
    // ASTC 6x6 358px asli stride-nya 160, bukan 960 hasil rumus
    // blok, jadi stride asli wajib dipertahankan bila dimensi
    // dan format tidak berubah.
    var stride: Int = 0,
    // Data tekstur hasil parse tidak disalin: tekstur menunjuk
    // rentang di graphics segment asli (backing). Menyalin data
    // tiap tekstur menggandakan segment besar di memori (skyline
    // .ytd: 159 tekstur, graphics ±165 MB, salinannya ±165 MB
    // lagi) sampai simpan kehabisan memori.
    backing: ByteArray? = null,
    backingOffset: Int = 0,
    backingSize: Int = 0
) {
    val hash: Int get() = joaatHash(name)

    private var ownData: ByteArray? = if (backing == null) initialData else null
    private var backingRef: ByteArray? = backing
    private val backingOff: Int = backingOffset
    private val backingLen: Int = backingSize

    /**
     * Data tekstur. Untuk tekstur hasil parse yang belum diganti,
     * ini salinan sesaat dari backing (tidak ditahan), jadi
     * pemanggil yang hanya butuh ukuran/slice pakai [dataSize]
     * atau [dataSlice] agar tidak menyalin.
     */
    var data: ByteArray
        get() = ownData
            ?: backingRef!!.copyOfRange(backingOff, backingOff + backingLen)
        set(value) {
            ownData = value
            backingRef = null
        }

    val dataSize: Int get() = ownData?.size ?: backingLen

    fun dataSlice(): Rsc7.Slice = ownData?.let { Rsc7.Slice(it) }
        ?: Rsc7.Slice(backingRef!!, backingOff, backingLen)

    /** Bandingkan isi data tanpa menyalin tekstur backing. */
    fun dataEquals(other: YtdTexture): Boolean {
        if (dataSize != other.dataSize) return false
        val a = dataSlice()
        val b = other.dataSlice()
        for (i in 0 until a.size) {
            if (a.bytes[a.offset + i] != b.bytes[b.offset + i]) return false
        }
        return true
    }
}

/** Metadata satu tekstur tanpa data piksel (hasil summarize). */
internal class YtdTexInfo(
    val name: String,
    val width: Int,
    val height: Int,
    val depth: Int,
    val format: TexFormat,
    val levels: Int,
    // 8 byte pertama struct (vtable), untuk deteksi struct PC.
    val templateHead: Long
)

internal class YtdFile(
    val version: Int,
    var dictTemplate: ByteArray,
    val textures: MutableList<YtdTexture>,
    private val originalSystem: ByteArray,
    private val originalGraphics: ByteArray,
    private val originalDataOffsets: IntArray,
    private val originalSystemFlags: Int,
    private val originalGraphicsFlags: Int
) {
    /**
     * Tulis ulang seluruh dictionary dengan page packing baru.
     * Tekstur diurutkan hash nama menaik seperti dictionary asli.
     */
    fun build(): ByteArray {
        val out = ByteArrayOutputStream()
        buildTo(out)
        return out.toByteArray()
    }

    /** Seperti [build] tetapi streaming ke [out] tanpa ByteArray hasil. */
    fun buildTo(out: OutputStream) {
        val sorted = textures.sortedWith { a, b ->
            Integer.compareUnsigned(a.hash, b.hash)
        }
        val count = sorted.size
        require(count <= 0xFFFF) { "Terlalu banyak tekstur: $count." }
        val hashArray = ByteArray(count * 4)
        val hashWriter = BinWriter(hashArray)
        sorted.forEachIndexed { i, tex -> hashWriter.u32(i * 4, tex.hash) }
        val ptrArray = ByteArray(count * 8)
        val sysBlocks = mutableListOf<ByteArray>()
        sysBlocks.add(dictTemplate.copyOf(64))
        sysBlocks.add(hashArray)
        sysBlocks.add(ptrArray)
        val structBlockIndex = IntArray(count)
        val nameBlockIndex = IntArray(count)
        sorted.forEachIndexed { i, tex ->
            structBlockIndex[i] = sysBlocks.size
            sysBlocks.add(tex.template.copyOf(tex.template.size))
            nameBlockIndex[i] = sysBlocks.size
            sysBlocks.add(tex.name.toByteArray(Charsets.UTF_8) + byteArrayOf(0))
        }
        // Blok PagesInfo (dict+0x08): byte +8/+9 = jumlah page
        // system/graphics. Rewrite lama tidak membangunnya, pointer
        // warisan template menunjuk struct tekstur dan page-count
        // terbaca sampah (rambut v0.7.25 diffuse).
        val pagesInfoIndex = sysBlocks.size
        sysBlocks.add(ByteArray(16))
        // Graphics segment tidak dimaterialisasi: cukup layout-nya,
        // data tekstur di-deflate streaming dari backing aslinya.
        // Dulu build menyalin seluruh data tekstur ke array packed
        // lalu menyalinnya lagi jadi payload gabungan.
        val gfxBlocks = sorted.map { it.dataSlice() }
        val sys = Rsc7.packSection(sysBlocks, rootFirst = true)
        val gfx = Rsc7.packLayout(gfxBlocks, rootFirst = false)
        // Patch pointer di segment hasil packing.
        val sw = BinWriter(sys.bytes)
        val dictOff = sys.offsets[0]
        require(dictOff == 0) { "Dictionary tidak di offset 0." }
        sw.u64(
            dictOff + 0x20,
            if (count == 0) 0 else Rsc7.SYSTEM_BASE + sys.offsets[1]
        )
        sw.u16(dictOff + 0x28, count)
        sw.u16(dictOff + 0x2A, count)
        sw.u64(
            dictOff + 0x30,
            if (count == 0) 0 else Rsc7.SYSTEM_BASE + sys.offsets[2]
        )
        sw.u16(dictOff + 0x38, count)
        sw.u16(dictOff + 0x3A, count)
        val pagesInfoOff = sys.offsets[pagesInfoIndex]
        sw.u64(dictOff + 0x08, Rsc7.SYSTEM_BASE + pagesInfoOff)
        sw.u8(pagesInfoOff + 8, Rsc7.pageCount(sys.flagsNoVersion))
        sw.u8(pagesInfoOff + 9, Rsc7.pageCount(gfx.flagsNoVersion))
        sorted.forEachIndexed { i, tex ->
            sw.u64(
                sys.offsets[2] + i * 8,
                Rsc7.SYSTEM_BASE + sys.offsets[structBlockIndex[i]]
            )
            val off = sys.offsets[structBlockIndex[i]]
            sw.u64(off + 0x28, Rsc7.SYSTEM_BASE + sys.offsets[nameBlockIndex[i]])
            sw.u16(off + 0x50, tex.width)
            sw.u16(off + 0x52, tex.height)
            sw.u16(off + 0x54, tex.depth)
            val stride = if (tex.stride > 0) tex.stride
                else tex.format.stride(tex.width)
            require(stride <= 0xFFFF) {
                "Tekstur '${tex.name}' terlalu lebar untuk stride .ytd."
            }
            sw.u16(off + 0x56, stride)
            sw.u32(off + 0x58, tex.formatCode)
            sw.u8(off + 0x5D, tex.levels)
            sw.u64(off + 0x70, Rsc7.GRAPHICS_BASE + max(0, gfx.offsets[i]))
        }
        Rsc7.buildFromSegmentsTo(
            version, sys.flagsNoVersion, gfx.flagsNoVersion,
            listOf(
                Rsc7.LayoutSegment(Rsc7.Slice(sys.bytes), sys.bytes.size)
            ) + gfx.segments,
            out
        )
    }

    /**
     * Rangkai RSC7 dari segment asli dengan beberapa rentang
     * graphics ditimpa, deflate streaming per potongan: segment
     * asli tidak disalin dan payload gabungan tidak dibuat.
     * Isi hasil decompress persis sama dengan cara salin lama.
     */
    private fun buildInPlace(
        system: ByteArray,
        replacements: List<Triple<Int, ByteArray, Int>>
    ): ByteArray {
        val out = ByteArrayOutputStream()
        buildInPlaceTo(system, replacements, out)
        return out.toByteArray()
    }

    private fun buildInPlaceTo(
        system: ByteArray,
        replacements: List<Triple<Int, ByteArray, Int>>,
        out: OutputStream
    ) {
        val segments = mutableListOf<Rsc7.LayoutSegment>()
        segments.add(Rsc7.LayoutSegment(Rsc7.Slice(system), system.size))
        var pos = 0
        for ((offset, newData, _) in replacements.sortedBy { it.first }) {
            if (offset > pos) {
                segments.add(
                    Rsc7.LayoutSegment(
                        Rsc7.Slice(originalGraphics, pos, offset - pos),
                        offset - pos
                    )
                )
            }
            segments.add(
                Rsc7.LayoutSegment(Rsc7.Slice(newData), newData.size)
            )
            pos = offset + newData.size
        }
        if (pos < originalGraphics.size) {
            segments.add(
                Rsc7.LayoutSegment(
                    Rsc7.Slice(
                        originalGraphics, pos, originalGraphics.size - pos
                    ),
                    originalGraphics.size - pos
                )
            )
        }
        Rsc7.buildFromSegmentsTo(
            version,
            originalSystemFlags and 0x0FFFFFFF,
            originalGraphicsFlags and 0x0FFFFFFF,
            segments,
            out
        )
    }

    /**
     * Jalur paling aman untuk replace seukuran: segment asli disalin
     * persis, hanya data tekstur itu yang ditimpa di tempat, flags
     * asli dipertahankan. Mengembalikan null bila tidak seukuran.
     */
    fun buildInPlaceReplace(index: Int, newData: ByteArray): ByteArray? {
        if (index !in textures.indices) return null
        val offset = originalDataOffsets.getOrNull(index) ?: return null
        if (offset < 0 || newData.size != textures[index].dataSize) return null
        if (offset + newData.size > originalGraphics.size) return null
        return buildInPlace(
            originalSystem, listOf(Triple(offset, newData, index))
        )
    }

    /**
     * Seperti [buildInPlaceReplace] tetapi streaming ke [out].
     * False bila tidak seukuran (pemanggil jatuh ke [buildTo]).
     */
    fun buildInPlaceReplaceTo(
        index: Int, newData: ByteArray, out: OutputStream
    ): Boolean {
        if (index !in textures.indices) return false
        val offset = originalDataOffsets.getOrNull(index) ?: return false
        if (offset < 0 || newData.size != textures[index].dataSize) return false
        if (offset + newData.size > originalGraphics.size) return false
        buildInPlaceTo(
            originalSystem, listOf(Triple(offset, newData, index)), out
        )
        return true
    }

    /**
     * Ganti data beberapa tekstur di tempat: system segment dan
     * flags asli dipertahankan byte demi byte, hanya data tekstur
     * di graphics segment yang ditimpa. Ini jalur konversi paling
     * aman bila tekstur hasil konversi seukuran aslinya.
     */
    fun buildInPlaceReplaceAll(
        replacements: Map<Int, ByteArray>,
        renames: Map<Int, String> = emptyMap()
    ): ByteArray? {
        if (replacements.isEmpty()) return null
        // System hanya disalin bila ada rename; tanpa rename segment
        // asli dipakai apa adanya sebagai potongan deflate.
        val system = if (renames.isEmpty()) originalSystem
            else originalSystem.copyOf()
        // Ganti nama tekstur sama-panjang di tempat + hash-nya
        // (diffuse rambut hair_diff_003 -> hair_diff_004 yang
        // dirujuk shader model), system lain byte demi byte asli.
        if (renames.isNotEmpty()) {
            val r = BinReader(system)
            val w = BinWriter(system)
            val hashOff = (r.u64(0x20) - Rsc7.SYSTEM_BASE).toInt()
            val ptrOff = (r.u64(0x30) - Rsc7.SYSTEM_BASE).toInt()
            if (hashOff !in 0 until system.size ||
                ptrOff !in 0 until system.size
            ) return null
            for ((index, newName) in renames) {
                if (index !in textures.indices) return null
                if (newName.length != textures[index].name.length) return null
                val structOff = (r.u64(ptrOff + index * 8) -
                    Rsc7.SYSTEM_BASE).toInt()
                if (structOff !in 0 until system.size - 0x30) return null
                val nameOff = (r.u64(structOff + 0x28) -
                    Rsc7.SYSTEM_BASE).toInt()
                if (nameOff !in 0 until system.size - newName.length) {
                    return null
                }
                newName.toByteArray(Charsets.UTF_8)
                    .copyInto(system, nameOff)
                if (hashOff + index * 4 + 4 > system.size) return null
                w.u32(hashOff + index * 4, joaatHash(newName))
            }
        }
        val patches = mutableListOf<Triple<Int, ByteArray, Int>>()
        for ((index, newData) in replacements) {
            if (index !in textures.indices) return null
            val offset = originalDataOffsets.getOrNull(index) ?: return null
            if (offset < 0 || newData.size != textures[index].dataSize) return null
            if (offset + newData.size > originalGraphics.size) return null
            patches.add(Triple(offset, newData, index))
        }
        // Rentang data tekstur yang tumpang tindih tidak bisa
        // ditimpa per potongan; jatuh ke rewrite biasa.
        val sortedPatches = patches.sortedBy { it.first }
        for (i in 1 until sortedPatches.size) {
            val prev = sortedPatches[i - 1]
            if (prev.first + prev.second.size > sortedPatches[i].first) {
                return null
            }
        }
        return buildInPlace(system, patches)
    }

    companion object {
        fun defaultTextureTemplate(): ByteArray {
            val template = ByteArray(144)
            val w = BinWriter(template)
            w.u32(0x04, 1) // Unknown_4h
            w.u16(0x30, 1) // Unknown_30h
            w.u32(0x40, 20) // UsageData: DIFFUSE
            w.u16(0x54, 1) // Depth
            return template
        }

        fun parse(bytes: ByteArray): YtdFile =
            parseParts(Rsc7.parse(bytes))

        /** v1.0.17: buka .ytd streaming dari file, hemat RAM. */
        fun parseFile(file: File): YtdFile =
            parseParts(Rsc7.parseFile(file))

        private fun parseParts(parts: Rsc7.Parts): YtdFile {
            require(parts.version == 13) {
                "Versi resource .ytd ${parts.version} belum didukung " +
                    "(editor ini untuk GTA V Legacy versi 13)."
            }
            val system = parts.system
            val graphics = parts.graphics
            require(system.size >= 64) {
                "System segment .ytd terlalu kecil (${system.size} byte)."
            }
            val r = BinReader(system)
            fun systemOffset(pointer: Long, what: String): Int {
                val offset = pointer - Rsc7.SYSTEM_BASE
                require(offset in 0 until system.size.toLong()) {
                    "Pointer $what di luar system segment."
                }
                return offset.toInt()
            }
            val hashCount = r.u16(0x28)
            val textureCount = r.u16(0x38)
            require(hashCount == textureCount) {
                "Jumlah hash ($hashCount) tidak sama dengan jumlah tekstur ($textureCount)."
            }
            require(textureCount <= 10000) { "Terlalu banyak tekstur: $textureCount." }
            val textures = mutableListOf<YtdTexture>()
            val dataOffsets = IntArray(textureCount) { -1 }
            if (textureCount > 0) {
                val hashOff = systemOffset(r.u64(0x20), "daftar hash")
                require(hashOff + textureCount * 4 <= system.size) {
                    "Daftar hash melewati system segment."
                }
                val ptrOff = systemOffset(r.u64(0x30), "daftar tekstur")
                require(ptrOff + textureCount * 8 <= system.size) {
                    "Daftar tekstur melewati system segment."
                }
                val structOffsets = IntArray(textureCount) { i ->
                    systemOffset(r.u64(ptrOff + i * 8), "tekstur $i")
                }
                val nameOffsets = IntArray(textureCount) { i ->
                    systemOffset(r.u64(structOffsets[i] + 0x28), "nama tekstur $i")
                }
                // Ukuran struct = jarak ke blok dikenal berikutnya
                // (hash/pointer/struct lain/nama). Port Android:
                // 176 byte; PC: 144 byte. Di luar rentang wajar
                // pakai 144 seperti sebelumnya.
                fun templateSize(structOff: Int): Int {
                    val known = mutableListOf(hashOff, ptrOff)
                    known.addAll(structOffsets.toList())
                    known.addAll(nameOffsets.toList())
                    val next = known.filter { it > structOff }.minOrNull()
                        ?: return 144
                    val size = next - structOff
                    return if (size in 144..512) size else 144
                }
                for (i in 0 until textureCount) {
                    val structOff = structOffsets[i]
                    require(structOff + 144 <= system.size) {
                        "Struct tekstur $i melewati system segment."
                    }
                    val nameOff = nameOffsets[i]
                    val name = r.cString(nameOff, system.size)
                    val width = r.u16(structOff + 0x50)
                    val height = r.u16(structOff + 0x52)
                    val depth = max(1, r.u16(structOff + 0x54))
                    val formatCode = r.u32(structOff + 0x58)
                    val levels = max(1, r.u8(structOff + 0x5D))
                    require(width > 0 && height > 0) {
                        "Tekstur '$name' berukuran tidak valid ${width}x$height."
                    }
                    require(levels <= 16) { "Tekstur '$name' mip levels tidak valid: $levels." }
                    val format = TexFormat.fromCode(formatCode)
                        ?: throw IllegalArgumentException(
                            "Tekstur '$name' memakai format tidak dikenal " +
                                "(kode 0x${formatCode.toString(16)}), belum didukung editor .ytd."
                        )
                    val dataPointer = r.u64(structOff + 0x70)
                    val dataOffset = dataPointer - Rsc7.GRAPHICS_BASE
                    val dataSize = format.chainSize(width, height, levels, depth)
                    require(dataOffset >= 0 && dataOffset + dataSize <= graphics.size) {
                        "Data tekstur '$name' berada di luar graphics segment."
                    }
                    dataOffsets[i] = dataOffset.toInt()
                    textures.add(
                        YtdTexture(
                            name, width, height, depth, format, levels,
                            ByteArray(0),
                            system.copyOfRange(
                                structOff,
                                minOf(system.size, structOff + templateSize(structOff))
                            ),
                            formatCode,
                            r.u16(structOff + 0x56),
                            // Tanpa salinan: tekstur menunjuk
                            // graphics segment asli.
                            backing = graphics,
                            backingOffset = dataOffset.toInt(),
                            backingSize = dataSize.toInt()
                        )
                    )
                }
            }
            return YtdFile(
                parts.version,
                system.copyOfRange(0, 64),
                textures,
                system, graphics, dataOffsets,
                parts.systemFlags, parts.graphicsFlags
            )
        }

        /**
         * Verifikasi hasil tulis tanpa menahan graphics segment:
         * inflate system segment saja untuk memeriksa dictionary
         * dan rentang data tiap tekstur, lalu sisa stream di-inflate
         * dibuang per potongan untuk memastikan deflate-nya utuh
         * dan ukurannya persis. Mengembalikan jumlah tekstur.
         * Dipakai setelah Simpan editor, menggantikan parse penuh
         * yang menggandakan segment besar di memori.
         */
        fun summarize(bytes: ByteArray): List<YtdTexInfo> {
            require(bytes.size >= 16) { "File resource terlalu kecil." }
            val header = BinReader(bytes)
            require(header.u32(0) == Rsc7.MAGIC) {
                "Bukan resource RSC7 (magic tidak cocok)."
            }
            val version = header.u32(4)
            require(version == 13) {
                "Versi resource .ytd $version belum didukung " +
                    "(editor ini untuk GTA V Legacy versi 13)."
            }
            val systemFlags = header.u32(8)
            val graphicsFlags = header.u32(12)
            require((systemFlags ushr 28) != 9 && (graphicsFlags ushr 28) != 9) {
                "Resource terenkripsi belum didukung."
            }
            val systemSize = Rsc7.sizeFromFlags(systemFlags)
            val graphicsSize = Rsc7.sizeFromFlags(graphicsFlags)
            val total = systemSize + graphicsSize
            require(systemSize in 64..Int.MAX_VALUE.toLong() &&
                graphicsSize in 0..Int.MAX_VALUE.toLong()
            ) { "Ukuran segment RSC7 tidak masuk akal: $total byte." }
            val system = ByteArray(systemSize.toInt())
            val inflater = Inflater(true)
            var inflatedTotal = 0L
            try {
                inflater.setInput(bytes, 16, bytes.size - 16)
                var done = 0
                while (done < system.size) {
                    val n = inflater.inflate(system, done, system.size - done)
                    if (n == 0) break
                    done += n
                }
                inflatedTotal = done.toLong()
                if (done == system.size) {
                    // Buang graphics per potongan, jangan ditahan.
                    val discard = ByteArray(256 * 1024)
                    while (inflatedTotal < total) {
                        val want = minOf(
                            discard.size.toLong(), total - inflatedTotal
                        ).toInt()
                        val n = inflater.inflate(discard, 0, want)
                        if (n == 0) break
                        inflatedTotal += n
                    }
                }
            } catch (_: Throwable) {
                inflatedTotal = -1
            } finally {
                inflater.end()
            }
            if (inflatedTotal != total) {
                // Mungkin body tidak terkompresi seperti jalur parse.
                if ((bytes.size - 16).toLong() == total) {
                    bytes.copyInto(system, 0, 16, 16 + system.size)
                } else {
                    throw IllegalArgumentException(
                        "Isi RSC7 tidak dapat di-decompress (deflate rusak atau varian tidak dikenal)."
                    )
                }
            }
            val r = BinReader(system)
            fun systemOffset(pointer: Long, what: String): Int {
                val offset = pointer - Rsc7.SYSTEM_BASE
                require(offset in 0 until system.size.toLong()) {
                    "Pointer $what di luar system segment."
                }
                return offset.toInt()
            }
            val hashCount = r.u16(0x28)
            val textureCount = r.u16(0x38)
            require(hashCount == textureCount) {
                "Jumlah hash ($hashCount) tidak sama dengan jumlah tekstur ($textureCount)."
            }
            require(textureCount <= 10000) { "Terlalu banyak tekstur: $textureCount." }
            val infos = mutableListOf<YtdTexInfo>()
            if (textureCount > 0) {
                val hashOff = systemOffset(r.u64(0x20), "daftar hash")
                require(hashOff + textureCount * 4 <= system.size) {
                    "Daftar hash melewati system segment."
                }
                val ptrOff = systemOffset(r.u64(0x30), "daftar tekstur")
                require(ptrOff + textureCount * 8 <= system.size) {
                    "Daftar tekstur melewati system segment."
                }
                for (i in 0 until textureCount) {
                    val structOff = systemOffset(
                        r.u64(ptrOff + i * 8), "tekstur $i"
                    )
                    require(structOff + 144 <= system.size) {
                        "Struct tekstur $i melewati system segment."
                    }
                    val nameOff = systemOffset(
                        r.u64(structOff + 0x28), "nama tekstur $i"
                    )
                    val name = r.cString(nameOff, system.size)
                    val width = r.u16(structOff + 0x50)
                    val height = r.u16(structOff + 0x52)
                    val depth = max(1, r.u16(structOff + 0x54))
                    val formatCode = r.u32(structOff + 0x58)
                    val levels = max(1, r.u8(structOff + 0x5D))
                    require(width > 0 && height > 0) {
                        "Tekstur '$name' berukuran tidak valid ${width}x$height."
                    }
                    require(levels <= 16) {
                        "Tekstur '$name' mip levels tidak valid: $levels."
                    }
                    val format = TexFormat.fromCode(formatCode)
                        ?: throw IllegalArgumentException(
                            "Tekstur '$name' memakai format tidak dikenal " +
                                "(kode 0x${formatCode.toString(16)}), belum didukung editor .ytd."
                        )
                    val dataOffset = r.u64(structOff + 0x70) -
                        Rsc7.GRAPHICS_BASE
                    val dataSize = format.chainSize(width, height, levels, depth)
                    require(dataOffset >= 0 &&
                        dataOffset + dataSize <= graphicsSize
                    ) {
                        "Data tekstur '$name' berada di luar graphics segment."
                    }
                    infos.add(
                        YtdTexInfo(
                            name, width, height, depth, format, levels,
                            r.u64(structOff)
                        )
                    )
                }
            }
            return infos
        }

        /** Jumlah tekstur, verifikasi tanpa menahan graphics. */
        fun verify(bytes: ByteArray): Int = summarize(bytes).size

        /**
         * Verifikasi file hasil simpan streaming: header dibaca,
         * system segment di-inflate untuk memeriksa dictionary,
         * graphics di-inflate dibuang per potongan. File hasil
         * tidak pernah dimuat utuh ke RAM.
         */
        fun verifyFile(file: File): Int {
            require(file.length() >= 16) { "File resource terlalu kecil." }
            val headerBytes = ByteArray(16)
            FileInputStream(file).use { input ->
                var read = 0
                while (read < 16) {
                    val n = input.read(headerBytes, read, 16 - read)
                    require(n > 0) { "File resource terlalu kecil." }
                    read += n
                }
            }
            val header = BinReader(headerBytes)
            require(header.u32(0) == Rsc7.MAGIC) {
                "Bukan resource RSC7 (magic tidak cocok)."
            }
            val version = header.u32(4)
            require(version == 13) {
                "Versi resource .ytd $version belum didukung " +
                    "(editor ini untuk GTA V Legacy versi 13)."
            }
            val systemFlags = header.u32(8)
            val graphicsFlags = header.u32(12)
            require((systemFlags ushr 28) != 9 && (graphicsFlags ushr 28) != 9) {
                "Resource terenkripsi belum didukung."
            }
            val systemSize = Rsc7.sizeFromFlags(systemFlags)
            val graphicsSize = Rsc7.sizeFromFlags(graphicsFlags)
            val total = systemSize + graphicsSize
            require(systemSize in 64..Int.MAX_VALUE.toLong() &&
                graphicsSize in 0..Int.MAX_VALUE.toLong()
            ) { "Ukuran segment RSC7 tidak masuk akal: $total byte." }
            val system = ByteArray(systemSize.toInt())
            var inflatedTotal = 0L
            if (file.length() - 16 == total) {
                // Body tidak terkompresi seperti jalur parse.
                FileInputStream(file).use { input ->
                    input.skip(16)
                    var read = 0
                    while (read < system.size) {
                        val n = input.read(system, read, system.size - read)
                        require(n > 0) { "System segment terpotong." }
                        read += n
                    }
                }
                inflatedTotal = total
            } else {
                val inflater = Inflater(true)
                try {
                    FileInputStream(file).use { input ->
                        input.skip(16)
                        val inBuf = ByteArray(256 * 1024)
                        val discard = ByteArray(256 * 1024)
                        var inputDone = false
                        fun feed(): Boolean {
                            if (inputDone) return false
                            val n = input.read(inBuf)
                            if (n < 0) {
                                inputDone = true
                                return false
                            }
                            inflater.setInput(inBuf, 0, n)
                            return true
                        }
                        var done = 0
                        while (done < system.size) {
                            if (inflater.needsInput() && !feed()) break
                            val n = inflater.inflate(
                                system, done, system.size - done
                            )
                            if (n == 0 && inflater.finished()) break
                            done += n
                        }
                        inflatedTotal = done.toLong()
                        while (inflatedTotal < total) {
                            if (inflater.needsInput() && !feed()) break
                            val want = minOf(
                                discard.size.toLong(), total - inflatedTotal
                            ).toInt()
                            val n = inflater.inflate(discard, 0, want)
                            if (n == 0 && inflater.finished()) break
                            inflatedTotal += n
                        }
                    }
                } catch (_: Throwable) {
                    inflatedTotal = -1
                } finally {
                    inflater.end()
                }
            }
            require(inflatedTotal == total) {
                "Isi RSC7 tidak dapat di-decompress (deflate rusak atau varian tidak dikenal)."
            }
            // Periksa dictionary dari system segment saja, sama
            // seperti summarize tetapi tanpa bytes file utuh.
            val r = BinReader(system)
            fun systemOffset(pointer: Long, what: String): Int {
                val offset = pointer - Rsc7.SYSTEM_BASE
                require(offset in 0 until system.size.toLong()) {
                    "Pointer $what di luar system segment."
                }
                return offset.toInt()
            }
            val hashCount = r.u16(0x28)
            val textureCount = r.u16(0x38)
            require(hashCount == textureCount) {
                "Jumlah hash ($hashCount) tidak sama dengan jumlah tekstur ($textureCount)."
            }
            require(textureCount <= 10000) { "Terlalu banyak tekstur: $textureCount." }
            if (textureCount > 0) {
                val hashOff = systemOffset(r.u64(0x20), "daftar hash")
                require(hashOff + textureCount * 4 <= system.size) {
                    "Daftar hash melewati system segment."
                }
                val ptrOff = systemOffset(r.u64(0x30), "daftar tekstur")
                require(ptrOff + textureCount * 8 <= system.size) {
                    "Daftar tekstur melewati system segment."
                }
                for (i in 0 until textureCount) {
                    val structOff = systemOffset(
                        r.u64(ptrOff + i * 8), "tekstur $i"
                    )
                    require(structOff + 144 <= system.size) {
                        "Struct tekstur $i melewati system segment."
                    }
                    val nameOff = systemOffset(
                        r.u64(structOff + 0x28), "nama tekstur $i"
                    )
                    val name = r.cString(nameOff, system.size)
                    val width = r.u16(structOff + 0x50)
                    val height = r.u16(structOff + 0x52)
                    val depth = max(1, r.u16(structOff + 0x54))
                    val formatCode = r.u32(structOff + 0x58)
                    val levels = max(1, r.u8(structOff + 0x5D))
                    require(width > 0 && height > 0) {
                        "Tekstur '$name' berukuran tidak valid ${width}x$height."
                    }
                    require(levels <= 16) {
                        "Tekstur '$name' mip levels tidak valid: $levels."
                    }
                    val format = TexFormat.fromCode(formatCode)
                        ?: throw IllegalArgumentException(
                            "Tekstur '$name' memakai format tidak dikenal " +
                                "(kode 0x${formatCode.toString(16)}), belum didukung editor .ytd."
                        )
                    val dataOffset = r.u64(structOff + 0x70) -
                        Rsc7.GRAPHICS_BASE
                    val dataSize = format.chainSize(width, height, levels, depth)
                    require(dataOffset >= 0 &&
                        dataOffset + dataSize <= graphicsSize
                    ) {
                        "Data tekstur '$name' berada di luar graphics segment."
                    }
                }
            }
            return textureCount
        }
    }
}

// ---------- Tekstur tertanam .ydr (v1.0.44) ----------

/**
 * v1.0.44 permintaan Yudha: .ydr bisa diedit bebas juga.
 * Contoh file kirimannya prop_phone_ing_03.ydr (iPhone 17
 * Pro): tekstur bodi iPhone17ProSilver 2048x2048
 * A8R8G8B8 tertanam di dalam .ydr itu sendiri, sedangkan
 * tekstur layar phone_screen ada di .ytd pasangannya.
 * Dulu Edit bebas hanya membuka .ytd pasangan, jadi
 * tekstur bodi tertanam tidak bisa diedit sama sekali.
 *
 * Kelas ini membaca textureDictionary tertanam di
 * shaderGroup drawable .ydr sebagai daftar YtdTexture
 * yang sama seperti isi .ytd (jadi kartu tekstur, Edit
 * bebas, ekstrak DDS/PNG, dan replace yang sudah ada
 * bisa dipakai apa adanya), lalu menulis hasil editnya
 * kembali ke file .ydr yang sama: system segment dan
 * flags asli dipertahankan byte demi byte (hanya field
 * format/stride/mip struct tekstur yang disesuaikan bila
 * formatnya berubah), data tekstur ditimpa di tempatnya
 * di graphics segment. Ukuran tekstur tidak boleh
 * berubah dan data hasil edit tidak boleh lebih besar
 * dari tempat aslinya, supaya geometry, skeleton, dan
 * pointer lain di file .ydr tidak bergeser sama sekali.
 */
internal class YdrEmbeddedDoc(
    val file: YtdFile,
    private val system: ByteArray,
    private val graphics: ByteArray,
    private val systemFlags: Int,
    private val graphicsFlags: Int,
    private val structOffsets: IntArray,
    private val dataOffsets: IntArray,
    private val originalSizes: IntArray,
    private val originalDims: List<Triple<Int, Int, Int>>
) {
    val textures: MutableList<YtdTexture> get() = file.textures

    /** Tulis .ydr hasil edit ke [out]. */
    fun buildTo(out: OutputStream) {
        require(textures.size == originalSizes.size) {
            "Jumlah tekstur tertanam .ydr tidak boleh berubah. " +
                "Tekstur baru tidak bisa ditambahkan ke dalam .ydr."
        }
        val sys = system.copyOf()
        val sw = BinWriter(sys)
        val patches = mutableListOf<Triple<Int, ByteArray, Int>>()
        for ((i, tex) in textures.withIndex()) {
            val (ow, oh, od) = originalDims[i]
            require(tex.width == ow && tex.height == oh &&
                tex.depth == od) {
                "Ukuran tekstur tertanam '${tex.name}' harus tetap " +
                    "${ow}x$oh supaya file .ydr tidak rusak. " +
                    "Gunakan gambar dengan ukuran yang sama."
            }
            val data = tex.data
            require(data.size <= originalSizes[i]) {
                "Data tekstur '${tex.name}' hasil edit lebih besar " +
                    "dari tempat aslinya di dalam .ydr. " +
                    "Gunakan format/ukuran yang sama."
            }
            // Struct tekstur disesuaikan dengan format hasil
            // edit (mis. ETC/BC7 yang disimpan sebagai ASTC);
            // field lain di struct tidak disentuh.
            val structOff = structOffsets[i]
            sw.u16(structOff + 0x50, tex.width)
            sw.u16(structOff + 0x52, tex.height)
            sw.u16(structOff + 0x54, tex.depth)
            val stride = if (tex.stride > 0) tex.stride
                else tex.format.stride(tex.width)
            require(stride <= 0xFFFF) {
                "Tekstur '${tex.name}' terlalu lebar untuk stride .ydr."
            }
            sw.u16(structOff + 0x56, stride)
            sw.u32(structOff + 0x58, tex.formatCode)
            sw.u8(structOff + 0x5D, tex.levels)
            // Data yang lebih kecil dari tempat aslinya
            // dilengkapi nol sampai ukuran tempatnya, jadi
            // layout graphics segment persis seperti semula.
            val padded = if (data.size == originalSizes[i]) data
                else data.copyOf(originalSizes[i])
            patches.add(Triple(dataOffsets[i], padded, i))
        }
        val sorted = patches.sortedBy { it.first }
        for (i in 1 until sorted.size) {
            require(sorted[i - 1].first +
                sorted[i - 1].second.size <= sorted[i].first) {
                "Data tekstur tertanam .ydr tumpang tindih, " +
                    "tidak bisa ditulis ulang dengan aman."
            }
        }
        val segments = mutableListOf<Rsc7.LayoutSegment>()
        segments.add(Rsc7.LayoutSegment(Rsc7.Slice(sys), sys.size))
        var pos = 0
        for ((offset, data, _) in sorted) {
            if (offset > pos) {
                segments.add(Rsc7.LayoutSegment(
                    Rsc7.Slice(graphics, pos, offset - pos),
                    offset - pos
                ))
            }
            segments.add(Rsc7.LayoutSegment(
                Rsc7.Slice(data), data.size))
            pos = offset + data.size
        }
        if (pos < graphics.size) {
            segments.add(Rsc7.LayoutSegment(
                Rsc7.Slice(graphics, pos, graphics.size - pos),
                graphics.size - pos
            ))
        }
        Rsc7.buildFromSegmentsTo(
            165,
            systemFlags and 0x0FFFFFFF,
            graphicsFlags and 0x0FFFFFFF,
            segments,
            out
        )
    }
}

internal object YdrEmbedded {
    /**
     * Baca tekstur tertanam satu drawable .ydr. Mengembalikan
     * null bila file ini tidak punya tekstur tertanam yang
     * bisa diedit (shaderGroup/dictionary kosong), supaya
     * pemanggil jatuh ke .ytd pasangannya seperti semula.
     */
    fun parse(bytes: ByteArray): YdrEmbeddedDoc? {
        val parts = Rsc7.parse(bytes)
        require(parts.version == 165) {
            "Versi resource .ydr ${parts.version} belum didukung " +
                "editor tekstur tertanam (perlu 165)."
        }
        val system = parts.system
        val graphics = parts.graphics
        require(system.size >= 0x58) {
            "System segment .ydr terlalu kecil."
        }
        val r = BinReader(system)
        fun sysOff(ptr: Long, what: String): Int? {
            if (ptr == 0L) return null
            val off = ptr - Rsc7.SYSTEM_BASE
            return if (off in 0 until system.size.toLong()) {
                off.toInt()
            } else null
        }
        val sg = sysOff(r.u64(0x10), "shaderGroup") ?: return null
        if (sg + 0x20 > system.size) return null
        val dict = sysOff(r.u64(sg + 0x08), "textureDictionary")
            ?: return null
        if (dict + 0x40 > system.size) return null
        val count = r.u16(dict + 0x38)
        if (count !in 1..512) return null
        val arr = sysOff(r.u64(dict + 0x30), "daftar tekstur")
            ?: return null
        if (arr + count * 8 > system.size) return null
        val textures = mutableListOf<YtdTexture>()
        val structOffsets = mutableListOf<Int>()
        val dataOffsets = mutableListOf<Int>()
        val originalSizes = mutableListOf<Int>()
        val originalDims = mutableListOf<Triple<Int, Int, Int>>()
        for (i in 0 until count) {
            val t = sysOff(r.u64(arr + i * 8), "tekstur $i")
                ?: continue
            if (t + 0x78 > system.size) continue
            val nameOff = sysOff(r.u64(t + 0x28), "nama tekstur")
                ?: continue
            val name = r.cString(nameOff, system.size)
            if (name.isBlank()) continue
            val width = r.u16(t + 0x50)
            val height = r.u16(t + 0x52)
            val depth = max(1, r.u16(t + 0x54))
            val formatCode = r.u32(t + 0x58)
            val levels = max(1, r.u8(t + 0x5D))
            if (width <= 0 || height <= 0 || levels > 16) continue
            val format = TexFormat.fromCode(formatCode) ?: continue
            val dataOff = r.u64(t + 0x70) - Rsc7.GRAPHICS_BASE
            val dataSize = format.chainSize(
                width, height, levels, depth)
            if (dataOff < 0 ||
                dataOff + dataSize > graphics.size ||
                dataSize > Int.MAX_VALUE) continue
            textures.add(YtdTexture(
                name, width, height, depth, format, levels,
                ByteArray(0),
                system.copyOfRange(
                    t, minOf(system.size, t + 176)),
                formatCode,
                r.u16(t + 0x56),
                backing = graphics,
                backingOffset = dataOff.toInt(),
                backingSize = dataSize.toInt()
            ))
            structOffsets.add(t)
            dataOffsets.add(dataOff.toInt())
            originalSizes.add(dataSize.toInt())
            originalDims.add(Triple(width, height, depth))
        }
        if (textures.isEmpty()) return null
        val file = YtdFile(
            165,
            system.copyOfRange(dict, minOf(system.size, dict + 64)),
            textures,
            system, graphics,
            dataOffsets.toIntArray(),
            parts.systemFlags, parts.graphicsFlags
        )
        return YdrEmbeddedDoc(
            file, system, graphics,
            parts.systemFlags, parts.graphicsFlags,
            structOffsets.toIntArray(),
            dataOffsets.toIntArray(),
            originalSizes.toIntArray(),
            originalDims
        )
    }

    /** Jumlah tekstur tertanam hasil tulis (verifikasi). */
    fun verify(bytes: ByteArray): Int =
        parse(bytes)?.textures?.size ?: 0
}

// ---------- DDS ----------

internal class DdsTexture(
    val format: TexFormat,
    val width: Int,
    val height: Int,
    val depth: Int,
    val levels: Int,
    val data: ByteArray
)

internal object Dds {
    fun write(tex: YtdTexture): ByteArray {
        val dx10 = tex.format == TexFormat.BC7
        val headerSize = if (dx10) 148 else 128
        val out = ByteArray(headerSize + tex.dataSize)
        val w = BinWriter(out)
        out[0] = 'D'.code.toByte(); out[1] = 'D'.code.toByte()
        out[2] = 'S'.code.toByte(); out[3] = ' '.code.toByte()
        w.u32(4, 124)
        var flags = 0x1 or 0x2 or 0x4 or 0x1000 // CAPS|HEIGHT|WIDTH|PIXELFORMAT
        if (tex.levels > 1) flags = flags or 0x20000 // MIPMAPCOUNT
        if (tex.format.isBlock) flags = flags or 0x80000 // LINEARSIZE
        else flags = flags or 0x8 // PITCH
        if (tex.depth > 1) flags = flags or 0x800000 // DEPTH
        w.u32(8, flags)
        w.u32(12, tex.height)
        w.u32(16, tex.width)
        w.u32(
            20,
            if (tex.format.isBlock) tex.format.levelSize(tex.width, tex.height).toInt()
            else tex.format.stride(tex.width)
        )
        w.u32(24, tex.depth)
        w.u32(28, tex.levels)
        w.u32(76, 32) // ukuran DDPIXELFORMAT
        when {
            dx10 -> {
                w.u32(80, 0x4) // DDPF_FOURCC
                out[84] = 'D'.code.toByte(); out[85] = 'X'.code.toByte()
                out[86] = '1'.code.toByte(); out[87] = '0'.code.toByte()
                w.u32(128, 98) // DXGI_FORMAT_BC7_UNORM
                w.u32(132, 3) // TEXTURE2D
                w.u32(140, 1) // arraySize
            }
            tex.format.isBlock -> {
                w.u32(80, 0x4)
                w.u32(84, tex.format.code)
            }
            else -> {
                val (pfFlags, bitCount, masks) = when (tex.format) {
                    TexFormat.A8R8G8B8 -> Triple(
                        0x41, 32,
                        intArrayOf(0x00FF0000, 0x0000FF00, 0x000000FF, 0xFF000000.toInt())
                    )
                    TexFormat.X8R8G8B8 -> Triple(
                        0x40, 32,
                        intArrayOf(0x00FF0000, 0x0000FF00, 0x000000FF, 0)
                    )
                    TexFormat.A8B8G8R8 -> Triple(
                        0x41, 32,
                        intArrayOf(0x000000FF, 0x0000FF00, 0x00FF0000, 0xFF000000.toInt())
                    )
                    TexFormat.A1R5G5B5 -> Triple(
                        0x41, 16, intArrayOf(0x7C00, 0x03E0, 0x001F, 0x8000)
                    )
                    TexFormat.R5G6B5 -> Triple(
                        0x40, 16, intArrayOf(0xF800, 0x07E0, 0x001F, 0)
                    )
                    TexFormat.A8 -> Triple(0x2, 8, intArrayOf(0, 0, 0, 0xFF))
                    TexFormat.L8 -> Triple(0x20000, 8, intArrayOf(0xFF, 0, 0, 0))
                    else -> throw IllegalArgumentException(
                        "Format ${tex.format.label} belum bisa diekstrak sebagai DDS."
                    )
                }
                w.u32(80, pfFlags)
                w.u32(88, bitCount)
                for (i in 0 until 4) w.u32(92 + i * 4, masks[i])
            }
        }
        var caps = 0x1000 // TEXTURE
        if (tex.levels > 1) caps = caps or 0x400000 or 0x8 // MIPMAP|COMPLEX
        w.u32(108, caps)
        val slice = tex.dataSlice()
        slice.bytes.copyInto(
            out, headerSize, slice.offset, slice.offset + slice.size
        )
        return out
    }

    fun parse(bytes: ByteArray): DdsTexture {
        require(bytes.size >= 128) { "File DDS terlalu kecil." }
        require(
            bytes[0] == 'D'.code.toByte() && bytes[1] == 'D'.code.toByte() &&
                bytes[2] == 'S'.code.toByte() && bytes[3] == ' '.code.toByte()
        ) { "Bukan file DDS (magic tidak cocok)." }
        val r = BinReader(bytes)
        require(r.u32(4) == 124) { "Header DDS tidak valid." }
        val flags = r.u32(8)
        val height = r.u32(12)
        val width = r.u32(16)
        require(width in 1..16384 && height in 1..16384) {
            "Ukuran DDS tidak valid: ${width}x$height."
        }
        val depth = if (flags and 0x800000 != 0) max(1, r.u32(24)) else 1
        val levels = if (flags and 0x20000 != 0) max(1, r.u32(28)) else 1
        require(levels <= 16) { "Mip levels DDS tidak valid: $levels." }
        val pfFlags = r.u32(80)
        val fourCc = r.u32(84)
        var headerSize = 128
        val format: TexFormat = if (pfFlags and 0x4 != 0) {
            val code = String(bytes, 84, 4, Charsets.US_ASCII)
            when (code) {
                "DXT1" -> TexFormat.DXT1
                "DXT2", "DXT3" -> TexFormat.DXT3
                "DXT4", "DXT5" -> TexFormat.DXT5
                "ATI1", "BC4U" -> TexFormat.ATI1
                "ATI2", "BC5U" -> TexFormat.ATI2
                "BC7 " -> TexFormat.BC7
                "ETC1" -> TexFormat.ETC1
                "ETC2" -> TexFormat.ETC2_RGBA
                "EAC " -> TexFormat.EAC_R11
                "EAC2" -> TexFormat.EAC_RG11
                "ATC " -> TexFormat.ATC
                "ATCE" -> TexFormat.ATCE
                "ATCI" -> TexFormat.ATCI
                "DX10" -> {
                    require(bytes.size >= 148) { "Header DDS DX10 tidak lengkap." }
                    headerSize = 148
                    when (val dxgi = r.u32(128)) {
                        71, 72 -> TexFormat.DXT1
                        74, 75 -> TexFormat.DXT3
                        77, 78 -> TexFormat.DXT5
                        80 -> TexFormat.ATI1
                        83 -> TexFormat.ATI2
                        98, 99 -> TexFormat.BC7
                        28, 29 -> TexFormat.A8B8G8R8
                        87, 91 -> TexFormat.A8R8G8B8
                        88, 93 -> TexFormat.X8R8G8B8
                        65 -> TexFormat.A8
                        61 -> TexFormat.L8
                        86 -> TexFormat.A1R5G5B5
                        in 133..187 -> {
                            // DXGI ASTC: 133 + 4*indeks (+0 typeless,
                            // +1 unorm, +2 srgb), urutan sama ASTC_FORMATS.
                            val index = (dxgi - 133) / 4
                            require((dxgi - 133) % 4 != 3 && index in TexFormat.ASTC_FORMATS.indices) {
                                "Format DDS DXGI $dxgi belum didukung."
                            }
                            TexFormat.ASTC_FORMATS[index]
                        }
                        else -> throw IllegalArgumentException(
                            "Format DDS DXGI $dxgi belum didukung."
                        )
                    }
                }
                else -> TexFormat.ASTC_FORMATS.firstOrNull {
                    it.code == fourCc
                } ?: throw IllegalArgumentException(
                    "Format DDS '$code' belum didukung."
                )
            }
        } else {
            val bitCount = r.u32(88)
            val rm = r.u32(92); val gm = r.u32(96)
            val bm = r.u32(100); val am = r.u32(104)
            when {
                bitCount == 32 && rm == 0x00FF0000 && gm == 0x0000FF00 &&
                    bm == 0x000000FF ->
                    if (am != 0) TexFormat.A8R8G8B8 else TexFormat.X8R8G8B8
                bitCount == 32 && rm == 0x000000FF && gm == 0x0000FF00 &&
                    bm == 0x00FF0000 -> TexFormat.A8B8G8R8
                bitCount == 16 && rm == 0x7C00 -> TexFormat.A1R5G5B5
                bitCount == 16 && rm == 0xF800 -> TexFormat.R5G6B5
                bitCount == 8 && pfFlags and 0x20000 != 0 -> TexFormat.L8
                bitCount == 8 && rm == 0 && gm == 0 && bm == 0 -> TexFormat.A8
                else -> throw IllegalArgumentException(
                    "Format DDS tak terkompresi ini belum didukung " +
                        "($bitCount bpp, mask ${rm.toString(16)}/${gm.toString(16)}/" +
                        "${bm.toString(16)}/${am.toString(16)})."
                )
            }
        }
        val needed = format.chainSize(width, height, levels, depth)
        val available = bytes.size - headerSize
        require(available >= needed) {
            "Data DDS kurang: perlu $needed byte, tersedia $available byte."
        }
        return DdsTexture(
            format, width, height, depth, levels,
            bytes.copyOfRange(headerSize, headerSize + needed.toInt())
        )
    }
}

// ---------- Decode/encode piksel ----------
// Piksel sebagai Int ARGB (format Bitmap Android).

internal object TexCodec {
    fun canDecode(format: TexFormat): Boolean = !format.opaqueBlock

    fun canEncode(format: TexFormat): Boolean =
        canDecode(format) || format.isAstc

    private fun expand565(v: Int): IntArray {
        val r5 = (v ushr 11) and 0x1F
        val g6 = (v ushr 5) and 0x3F
        val b5 = v and 0x1F
        return intArrayOf(
            (r5 shl 3) or (r5 ushr 2),
            (g6 shl 2) or (g6 ushr 4),
            (b5 shl 3) or (b5 ushr 2)
        )
    }

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        (a shl 24) or (r shl 16) or (g shl 8) or b

    /**
     * Decode satu level mip dari rantai data. Mengembalikan
     * (lebar, tinggi, piksel ARGB) level itu.
     */
    fun decodeLevel(
        format: TexFormat, width: Int, height: Int, levels: Int,
        data: ByteArray, level: Int
    ): Triple<Int, Int, IntArray> =
        decodeLevel(format, width, height, levels, Rsc7.Slice(data), level)

    /** Seperti [decodeLevel] tetapi membaca dari slice tanpa salinan. */
    fun decodeLevel(
        format: TexFormat, width: Int, height: Int, levels: Int,
        data: Rsc7.Slice, level: Int
    ): Triple<Int, Int, IntArray> {
        var offset = 0L
        var w = width
        var h = height
        val target = level.coerceIn(0, max(0, levels - 1))
        repeat(target) {
            offset += format.levelSize(w, h)
            w = max(1, w / 2)
            h = max(1, h / 2)
        }
        val size = format.levelSize(w, h).toInt()
        require(offset + size <= data.size) { "Data mip level tidak lengkap." }
        return Triple(
            w, h,
            decodeMip0(format, w, h, data.bytes, data.offset + offset.toInt())
        )
    }

    /**
     * Thumbnail kecil (maks [maxDim] px) tanpa decode tekstur utuh.
     * Cara lama decode mip terkecil yang <=192, tetapi tekstur
     * 1-mip 3464x3464 (paintjob skyline) tetap di-decode penuh:
     * IntArray 48 MB per tekstur, semua kartu ditahan sekaligus,
     * OOM di RAM kecil. Di sini level mip terdalam yang masih
     * >= maxDim dipilih, lalu piksel disampel langsung per blok
     * (format blok) atau per piksel (tak terkompresi), jadi
     * alokasi hanya sebesar thumbnail-nya.
     */
    fun decodeThumbnail(
        format: TexFormat, width: Int, height: Int, levels: Int,
        data: Rsc7.Slice, maxDim: Int = 128
    ): Triple<Int, Int, IntArray> {
        require(canDecode(format)) {
            "Pratinjau format ${format.label} belum didukung."
        }
        var level = 0
        var w = width
        var h = height
        var offset = 0L
        while (level < levels - 1 &&
            max(max(1, w / 2), max(1, h / 2)) >= maxDim
        ) {
            offset += format.levelSize(w, h)
            w = max(1, w / 2)
            h = max(1, h / 2)
            level++
        }
        require(offset + format.levelSize(w, h) <= data.size) {
            "Data mip level tidak lengkap."
        }
        val scale = minOf(1.0, maxDim.toDouble() / max(w, h))
        val tw = max(1, (w * scale).toInt())
        val th = max(1, (h * scale).toInt())
        val pixels = IntArray(tw * th)
        val r = BinReader(data.bytes, data.offset + offset.toInt())
        if (format.isBlock) {
            val blocksX = (w + 3) / 4
            val block = IntArray(16)
            var cachedBlock = -1
            for (y in 0 until th) {
                val sy = min(h - 1, y * h / th)
                for (x in 0 until tw) {
                    val sx = min(w - 1, x * w / tw)
                    val blockIndex = (sy / 4) * blocksX + sx / 4
                    if (blockIndex != cachedBlock) {
                        decodeBlock(
                            format, r, blockIndex * format.blockBytes,
                            block, 4, 4, 0, 0
                        )
                        cachedBlock = blockIndex
                    }
                    pixels[y * tw + x] = block[(sy % 4) * 4 + sx % 4]
                }
            }
            return Triple(tw, th, pixels)
        }
        for (y in 0 until th) {
            val sy = min(h - 1, y * h / th)
            for (x in 0 until tw) {
                val sx = min(w - 1, x * w / tw)
                val i = sy * w + sx
                pixels[y * tw + x] = when (format) {
                    TexFormat.A8R8G8B8 -> {
                        val o = i * 4
                        argb(r.u8(o + 3), r.u8(o + 2), r.u8(o + 1), r.u8(o))
                    }
                    TexFormat.X8R8G8B8 -> {
                        val o = i * 4
                        argb(255, r.u8(o + 2), r.u8(o + 1), r.u8(o))
                    }
                    TexFormat.A8B8G8R8 -> {
                        val o = i * 4
                        argb(r.u8(o + 3), r.u8(o), r.u8(o + 1), r.u8(o + 2))
                    }
                    TexFormat.A1R5G5B5 -> {
                        val v = r.u16(i * 2)
                        val r5 = (v ushr 10) and 0x1F
                        val g5 = (v ushr 5) and 0x1F
                        val b5 = v and 0x1F
                        argb(
                            if (v and 0x8000 != 0) 255 else 0,
                            (r5 shl 3) or (r5 ushr 2),
                            (g5 shl 3) or (g5 ushr 2),
                            (b5 shl 3) or (b5 ushr 2)
                        )
                    }
                    TexFormat.R5G6B5 -> {
                        val c = expand565(r.u16(i * 2))
                        argb(255, c[0], c[1], c[2])
                    }
                    TexFormat.A4R4G4B4 -> {
                        val v = r.u16(i * 2)
                        argb(
                            ((v ushr 12) and 0xF) * 17,
                            ((v ushr 8) and 0xF) * 17,
                            ((v ushr 4) and 0xF) * 17, (v and 0xF) * 17
                        )
                    }
                    TexFormat.A8 -> argb(r.u8(i), 255, 255, 255)
                    TexFormat.L8 -> {
                        val v = r.u8(i)
                        argb(255, v, v, v)
                    }
                    TexFormat.A8L8 -> {
                        val l = r.u8(i * 2)
                        argb(r.u8(i * 2 + 1), l, l, l)
                    }
                    TexFormat.G16R16 -> argb(
                        255, r.u16(i * 4) ushr 8, r.u16(i * 4 + 2) ushr 8, 0
                    )
                    TexFormat.A16B16G16R16 -> argb(
                        r.u16(i * 8 + 6) ushr 8, r.u16(i * 8) ushr 8,
                        r.u16(i * 8 + 2) ushr 8, r.u16(i * 8 + 4) ushr 8
                    )
                    TexFormat.L16 -> {
                        val l = r.u16(i * 2) ushr 8
                        argb(255, l, l, l)
                    }
                    else -> throw IllegalArgumentException(
                        "Decode format ${format.label} belum didukung."
                    )
                }
            }
        }
        return Triple(tw, th, pixels)
    }

    /** Decode mip0 dari slice tanpa menyalin data teksturnya. */
    fun decodeMip0(
        format: TexFormat, width: Int, height: Int, data: Rsc7.Slice
    ): IntArray = decodeMip0(format, width, height, data.bytes, data.offset)

    /** Decode mip0. Mengembalikan piksel ARGB width*height. */
    fun decodeMip0(
        format: TexFormat, width: Int, height: Int, data: ByteArray,
        dataOffset: Int = 0
    ): IntArray {
        require(canDecode(format)) {
            "Pratinjau format ${format.label} belum didukung."
        }
        val pixels = IntArray(width * height)
        val r = BinReader(data, dataOffset)
        if (format.isBlock) {
            val blocksX = (width + 3) / 4
            val blocksY = (height + 3) / 4
            for (by in 0 until blocksY) {
                for (bx in 0 until blocksX) {
                    val blockOff = (by * blocksX + bx) * format.blockBytes
                    decodeBlock(format, r, blockOff, pixels, width, height, bx * 4, by * 4)
                }
            }
            return pixels
        }
        for (i in 0 until width * height) {
            pixels[i] = when (format) {
                TexFormat.A8R8G8B8 -> {
                    val o = i * 4
                    argb(r.u8(o + 3), r.u8(o + 2), r.u8(o + 1), r.u8(o))
                }
                TexFormat.X8R8G8B8 -> {
                    val o = i * 4
                    argb(255, r.u8(o + 2), r.u8(o + 1), r.u8(o))
                }
                TexFormat.A8B8G8R8 -> {
                    val o = i * 4
                    argb(r.u8(o + 3), r.u8(o), r.u8(o + 1), r.u8(o + 2))
                }
                TexFormat.A1R5G5B5 -> {
                    val v = r.u16(i * 2)
                    val r5 = (v ushr 10) and 0x1F
                    val g5 = (v ushr 5) and 0x1F
                    val b5 = v and 0x1F
                    argb(
                        if (v and 0x8000 != 0) 255 else 0,
                        (r5 shl 3) or (r5 ushr 2),
                        (g5 shl 3) or (g5 ushr 2),
                        (b5 shl 3) or (b5 ushr 2)
                    )
                }
                TexFormat.R5G6B5 -> {
                    val c = expand565(r.u16(i * 2))
                    argb(255, c[0], c[1], c[2])
                }
                TexFormat.A4R4G4B4 -> {
                    val v = r.u16(i * 2)
                    argb(
                        ((v ushr 12) and 0xF) * 17, ((v ushr 8) and 0xF) * 17,
                        ((v ushr 4) and 0xF) * 17, (v and 0xF) * 17
                    )
                }
                TexFormat.A8 -> argb(r.u8(i), 255, 255, 255)
                TexFormat.L8 -> {
                    val v = r.u8(i)
                    argb(255, v, v, v)
                }
                TexFormat.A8L8 -> {
                    val l = r.u8(i * 2)
                    argb(r.u8(i * 2 + 1), l, l, l)
                }
                TexFormat.G16R16 -> argb(
                    255, r.u16(i * 4) ushr 8, r.u16(i * 4 + 2) ushr 8, 0
                )
                TexFormat.A16B16G16R16 -> argb(
                    r.u16(i * 8 + 6) ushr 8, r.u16(i * 8) ushr 8,
                    r.u16(i * 8 + 2) ushr 8, r.u16(i * 8 + 4) ushr 8
                )
                TexFormat.L16 -> {
                    val l = r.u16(i * 2) ushr 8
                    argb(255, l, l, l)
                }
                else -> throw IllegalArgumentException(
                    "Decode format ${format.label} belum didukung."
                )
            }
        }
        return pixels
    }

    private fun alphaBlockValues(r: BinReader, off: Int): IntArray {
        val a0 = r.u8(off)
        val a1 = r.u8(off + 1)
        val values = IntArray(8)
        values[0] = a0
        values[1] = a1
        if (a0 > a1) {
            for (i in 1..6) values[1 + i] = ((7 - i) * a0 + i * a1) / 7
        } else {
            for (i in 1..4) values[1 + i] = ((5 - i) * a0 + i * a1) / 5
            values[6] = 0
            values[7] = 255
        }
        return values
    }

    private fun alphaBlockIndices(r: BinReader, off: Int): IntArray {
        var bits = 0L
        for (i in 0 until 6) bits = bits or (r.u8(off + 2 + i).toLong() shl (8 * i))
        return IntArray(16) { ((bits ushr (3 * it)) and 0x7).toInt() }
    }

    private fun decodeBlock(
        format: TexFormat, r: BinReader, off: Int,
        pixels: IntArray, width: Int, height: Int, baseX: Int, baseY: Int
    ) {
        fun put(x: Int, y: Int, pixel: Int) {
            val px = baseX + x
            val py = baseY + y
            if (px < width && py < height) pixels[py * width + px] = pixel
        }
        when (format) {
            TexFormat.ATI1 -> {
                val values = alphaBlockValues(r, off)
                val indices = alphaBlockIndices(r, off)
                for (i in 0 until 16) {
                    val v = values[indices[i]]
                    put(i % 4, i / 4, argb(255, v, v, v))
                }
            }
            TexFormat.ATI2 -> {
                val rv = alphaBlockValues(r, off)
                val ri = alphaBlockIndices(r, off)
                val gv = alphaBlockValues(r, off + 8)
                val gi = alphaBlockIndices(r, off + 8)
                for (i in 0 until 16) {
                    val red = rv[ri[i]]
                    val green = gv[gi[i]]
                    val x = red / 255.0 * 2 - 1
                    val y = green / 255.0 * 2 - 1
                    val z = sqrt(max(0.0, 1 - x * x - y * y))
                    val blue = ((z + 1) / 2 * 255).toInt().coerceIn(0, 255)
                    put(i % 4, i / 4, argb(255, red, green, blue))
                }
            }
            else -> {
                // DXT1/DXT3/DXT5: blok warna di akhir.
                val colorOff = when (format) {
                    TexFormat.DXT1 -> off
                    else -> off + 8
                }
                val c0 = r.u16(colorOff)
                val c1 = r.u16(colorOff + 2)
                val col0 = expand565(c0)
                val col1 = expand565(c1)
                val colors = Array(4) { IntArray(4) } // r,g,b,a
                colors[0] = intArrayOf(col0[0], col0[1], col0[2], 255)
                colors[1] = intArrayOf(col1[0], col1[1], col1[2], 255)
                if (format != TexFormat.DXT1 || c0 > c1) {
                    colors[2] = intArrayOf(
                        (2 * col0[0] + col1[0]) / 3,
                        (2 * col0[1] + col1[1]) / 3,
                        (2 * col0[2] + col1[2]) / 3, 255
                    )
                    colors[3] = intArrayOf(
                        (col0[0] + 2 * col1[0]) / 3,
                        (col0[1] + 2 * col1[1]) / 3,
                        (col0[2] + 2 * col1[2]) / 3, 255
                    )
                } else {
                    colors[2] = intArrayOf(
                        (col0[0] + col1[0]) / 2,
                        (col0[1] + col1[1]) / 2,
                        (col0[2] + col1[2]) / 2, 255
                    )
                    colors[3] = intArrayOf(0, 0, 0, 0)
                }
                val indices = r.u32(colorOff + 4)
                val alphas = IntArray(16) { 255 }
                when (format) {
                    TexFormat.DXT3 -> {
                        for (i in 0 until 16) {
                            val byte = r.u8(off + i / 2)
                            val nibble = if (i % 2 == 0) byte and 0xF else byte ushr 4
                            alphas[i] = nibble * 17
                        }
                    }
                    TexFormat.DXT5 -> {
                        val values = alphaBlockValues(r, off)
                        val idx = alphaBlockIndices(r, off)
                        for (i in 0 until 16) alphas[i] = values[idx[i]]
                    }
                }
                for (i in 0 until 16) {
                    val c = colors[(indices ushr (2 * i)) and 0x3]
                    val a = if (format == TexFormat.DXT1) c[3] else alphas[i]
                    put(i % 4, i / 4, argb(a, c[0], c[1], c[2]))
                }
            }
        }
    }

    /** Encode rantai mip penuh dari piksel ARGB mip0. */
    fun encodeChain(
        format: TexFormat, width: Int, height: Int, levels: Int,
        pixels: IntArray
    ): ByteArray {
        require(canEncode(format)) {
            "Encode ke format ${format.label} belum didukung. " +
                "Gunakan file DDS dengan format yang sama."
        }
        // Output dialokasi tepat sebesar rantai mip: BAOS lama
        // menggandakan array internal saat tumbuh lalu menyalin
        // lagi di toByteArray, dan tiap level dibuat sebagai
        // ByteArray terpisah dulu (paintjob besar OOM di RAM kecil).
        val out = ByteArray(format.chainSize(width, height, levels).toInt())
        var offset = 0
        var w = width
        var h = height
        var current = pixels
        repeat(levels) { level ->
            encodeLevelInto(format, w, h, current, out, offset)
            offset += format.levelSize(w, h).toInt()
            // Jangan downsample setelah level terakhir: hasilnya
            // tidak dipakai, alokasinya murni membuang RAM.
            if (level < levels - 1 && (w > 1 || h > 1)) {
                val nw = max(1, w / 2)
                val nh = max(1, h / 2)
                current = downsample(current, w, h, nw, nh)
                w = nw
                h = nh
            }
        }
        return out
    }

    /** Satu piksel hasil resize bilinear premultiplied-alpha. */
    private fun sampleResized(
        pixels: IntArray, width: Int, height: Int,
        newWidth: Int, newHeight: Int, x: Int, y: Int
    ): Int {
        val fy = if (newHeight == 1) 0.0
            else y.toDouble() * (height - 1) / (newHeight - 1)
        val y0 = fy.toInt().coerceIn(0, height - 1)
        val y1 = min(height - 1, y0 + 1)
        val ty = fy - y0
        val fx = if (newWidth == 1) 0.0
            else x.toDouble() * (width - 1) / (newWidth - 1)
        val x0 = fx.toInt().coerceIn(0, width - 1)
        val x1 = min(width - 1, x0 + 1)
        val tx = fx - x0
        var pa = 0.0; var pr = 0.0; var pg = 0.0; var pb = 0.0
        val corners = arrayOf(
            Triple(x0, y0, (1 - tx) * (1 - ty)),
            Triple(x1, y0, tx * (1 - ty)),
            Triple(x0, y1, (1 - tx) * ty),
            Triple(x1, y1, tx * ty)
        )
        for ((sx, sy, wgt) in corners) {
            val px = pixels[sy * width + sx]
            val a = (px ushr 24).toDouble()
            pa += a * wgt
            pr += ((px ushr 16) and 0xFF) * a / 255.0 * wgt
            pg += ((px ushr 8) and 0xFF) * a / 255.0 * wgt
            pb += (px and 0xFF) * a / 255.0 * wgt
        }
        val aOut = pa.coerceIn(0.0, 255.0)
        fun unpremul(v: Double): Int =
            if (aOut < 0.5) 0
            else (v * 255.0 / aOut).toInt().coerceIn(0, 255)
        return argb(aOut.toInt(), unpremul(pr), unpremul(pg), unpremul(pb))
    }

    /**
     * Encode dari piksel sumber ke dimensi target. Untuk target
     * besar (>4 juta piksel, mis. paintjob 3464x3464) piksel
     * target tidak pernah dibuat utuh: tiap level di-encode per
     * strip setinggi blok dari sampel bilinear sumber, jadi RAM
     * hanya piksel sumber + output. Target kecil memakai jalur
     * lama persis (resize + downsample box per mip).
     */
    fun encodeResizedChain(
        format: TexFormat, pixels: IntArray,
        srcWidth: Int, srcHeight: Int,
        dstWidth: Int, dstHeight: Int, levels: Int
    ): ByteArray {
        require(canEncode(format)) {
            "Encode ke format ${format.label} belum didukung. " +
                "Gunakan file DDS dengan format yang sama."
        }
        if (srcWidth == dstWidth && srcHeight == dstHeight) {
            return encodeChain(format, dstWidth, dstHeight, levels, pixels)
        }
        if (dstWidth.toLong() * dstHeight <= 4_000_000L) {
            return encodeChain(
                format, dstWidth, dstHeight, levels,
                resize(pixels, srcWidth, srcHeight, dstWidth, dstHeight)
            )
        }
        val out = ByteArray(
            format.chainSize(dstWidth, dstHeight, levels).toInt()
        )
        var offset = 0
        var w = dstWidth
        var h = dstHeight
        repeat(levels) {
            val stripH = when {
                format.isAstc -> format.blockHeight
                format.isBlock -> 4
                else -> 1
            }
            var y = 0
            while (y < h) {
                val rows = min(stripH, h - y)
                val strip = IntArray(w * rows)
                for (ry in 0 until rows) {
                    for (x in 0 until w) {
                        strip[ry * w + x] = sampleResized(
                            pixels, srcWidth, srcHeight, w, h, x, y + ry
                        )
                    }
                }
                encodeLevelInto(format, w, rows, strip, out, offset)
                offset += format.levelSize(w, rows).toInt()
                y += rows
            }
            w = max(1, w / 2)
            h = max(1, h / 2)
        }
        return out
    }

    fun downsample(
        pixels: IntArray, width: Int, height: Int, newWidth: Int, newHeight: Int
    ): IntArray {
        val out = IntArray(newWidth * newHeight)
        for (y in 0 until newHeight) {
            for (x in 0 until newWidth) {
                var a = 0; var r = 0; var g = 0; var b = 0; var n = 0
                for (dy in 0 until 2) {
                    for (dx in 0 until 2) {
                        val sx = min(width - 1, x * 2 + dx)
                        val sy = min(height - 1, y * 2 + dy)
                        val p = pixels[sy * width + sx]
                        a += p ushr 24; r += (p ushr 16) and 0xFF
                        g += (p ushr 8) and 0xFF; b += p and 0xFF
                        n++
                    }
                }
                out[y * newWidth + x] = argb(a / n, r / n, g / n, b / n)
            }
        }
        return out
    }

    /** Resize bilinear premultiplied-alpha ke dimensi target. */
    fun resize(
        pixels: IntArray, width: Int, height: Int,
        newWidth: Int, newHeight: Int
    ): IntArray {
        if (width == newWidth && height == newHeight) return pixels
        val out = IntArray(newWidth * newHeight)
        for (y in 0 until newHeight) {
            val fy = if (newHeight == 1) 0.0
                else y.toDouble() * (height - 1) / (newHeight - 1)
            val y0 = fy.toInt().coerceIn(0, height - 1)
            val y1 = min(height - 1, y0 + 1)
            val ty = fy - y0
            for (x in 0 until newWidth) {
                val fx = if (newWidth == 1) 0.0
                    else x.toDouble() * (width - 1) / (newWidth - 1)
                val x0 = fx.toInt().coerceIn(0, width - 1)
                val x1 = min(width - 1, x0 + 1)
                val tx = fx - x0
                var pa = 0.0; var pr = 0.0; var pg = 0.0; var pb = 0.0
                val corners = arrayOf(
                    Triple(x0, y0, (1 - tx) * (1 - ty)),
                    Triple(x1, y0, tx * (1 - ty)),
                    Triple(x0, y1, (1 - tx) * ty),
                    Triple(x1, y1, tx * ty)
                )
                for ((sx, sy, wgt) in corners) {
                    val p = pixels[sy * width + sx]
                    val a = (p ushr 24).toDouble()
                    pa += a * wgt
                    pr += ((p ushr 16) and 0xFF) * a / 255.0 * wgt
                    pg += ((p ushr 8) and 0xFF) * a / 255.0 * wgt
                    pb += (p and 0xFF) * a / 255.0 * wgt
                }
                val aOut = pa.coerceIn(0.0, 255.0)
                fun unpremul(v: Double): Int =
                    if (aOut < 0.5) 0
                    else (v * 255.0 / aOut).toInt().coerceIn(0, 255)
                out[y * newWidth + x] = argb(
                    aOut.toInt(), unpremul(pr), unpremul(pg), unpremul(pb)
                )
            }
        }
        return out
    }

    private fun encodeLevelInto(
        format: TexFormat, width: Int, height: Int, pixels: IntArray,
        out: ByteArray, outOffset: Int
    ) {
        if (format.isAstc) {
            Astc.encodeLevelInto(format, width, height, pixels, out, outOffset)
            return
        }
        if (!format.isBlock) {
            val w = BinWriter(out)
            for (i in 0 until width * height) {
                val p = pixels[i]
                val a = p ushr 24
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                when (format) {
                    TexFormat.A8R8G8B8, TexFormat.X8R8G8B8 -> {
                        val o = outOffset + i * 4
                        out[o] = b.toByte(); out[o + 1] = g.toByte()
                        out[o + 2] = r.toByte(); out[o + 3] = a.toByte()
                    }
                    TexFormat.A8B8G8R8 -> {
                        val o = outOffset + i * 4
                        out[o] = r.toByte(); out[o + 1] = g.toByte()
                        out[o + 2] = b.toByte(); out[o + 3] = a.toByte()
                    }
                    TexFormat.A1R5G5B5 -> w.u16(
                        outOffset + i * 2,
                        (if (a >= 128) 0x8000 else 0) or
                            ((r ushr 3) shl 10) or ((g ushr 3) shl 5) or (b ushr 3)
                    )
                    TexFormat.R5G6B5 -> w.u16(
                        outOffset + i * 2,
                        ((r ushr 3) shl 11) or ((g ushr 2) shl 5) or (b ushr 3)
                    )
                    TexFormat.A4R4G4B4 -> w.u16(
                        outOffset + i * 2,
                        ((a ushr 4) shl 12) or ((r ushr 4) shl 8) or
                            ((g ushr 4) shl 4) or (b ushr 4)
                    )
                    TexFormat.A8 -> out[outOffset + i] = a.toByte()
                    TexFormat.L8 -> out[outOffset + i] =
                        ((r * 299 + g * 587 + b * 114) / 1000).toByte()
                    TexFormat.A8L8 -> {
                        out[outOffset + i * 2] =
                            ((r * 299 + g * 587 + b * 114) / 1000).toByte()
                        out[outOffset + i * 2 + 1] = a.toByte()
                    }
                    TexFormat.G16R16 -> {
                        w.u16(outOffset + i * 4, r * 257)
                        w.u16(outOffset + i * 4 + 2, g * 257)
                    }
                    TexFormat.A16B16G16R16 -> {
                        w.u16(outOffset + i * 8, r * 257)
                        w.u16(outOffset + i * 8 + 2, g * 257)
                        w.u16(outOffset + i * 8 + 4, b * 257)
                        w.u16(outOffset + i * 8 + 6, a * 257)
                    }
                    TexFormat.L16 -> w.u16(
                        outOffset + i * 2,
                        ((r * 299 + g * 587 + b * 114) / 1000) * 257
                    )
                    else -> throw IllegalArgumentException(
                        "Encode format ${format.label} belum didukung."
                    )
                }
            }
            return
        }
        val blocksX = (width + 3) / 4
        val blocksY = (height + 3) / 4
        val w = BinWriter(out)
        for (by in 0 until blocksY) {
            for (bx in 0 until blocksX) {
                val block = IntArray(16)
                for (i in 0 until 16) {
                    val x = min(width - 1, bx * 4 + i % 4)
                    val y = min(height - 1, by * 4 + i / 4)
                    block[i] = pixels[y * width + x]
                }
                val off = outOffset + (by * blocksX + bx) * format.blockBytes
                when (format) {
                    TexFormat.DXT1 -> encodeColorBlock(w, off, block, allowTransparent = true)
                    TexFormat.DXT3 -> {
                        for (i in 0 until 16 step 2) {
                            val a0 = (block[i] ushr 24) ushr 4
                            val a1 = (block[i + 1] ushr 24) ushr 4
                            w.u8(off + i / 2, a0 or (a1 shl 4))
                        }
                        encodeColorBlock(w, off + 8, block, allowTransparent = false)
                    }
                    TexFormat.DXT5 -> {
                        encodeAlphaBlock(w, off, IntArray(16) { block[it] ushr 24 })
                        encodeColorBlock(w, off + 8, block, allowTransparent = false)
                    }
                    TexFormat.ATI1 -> encodeAlphaBlock(
                        w, off, IntArray(16) { (block[it] ushr 16) and 0xFF }
                    )
                    TexFormat.ATI2 -> {
                        encodeAlphaBlock(
                            w, off, IntArray(16) { (block[it] ushr 16) and 0xFF }
                        )
                        encodeAlphaBlock(
                            w, off + 8, IntArray(16) { (block[it] ushr 8) and 0xFF }
                        )
                    }
                    else -> throw IllegalArgumentException(
                        "Encode format ${format.label} belum didukung."
                    )
                }
            }
        }
    }

    private fun quantize565(r: Int, g: Int, b: Int): Int =
        ((r ushr 3) shl 11) or ((g ushr 2) shl 5) or (b ushr 3)

    private fun encodeColorBlock(
        w: BinWriter, off: Int, block: IntArray, allowTransparent: Boolean
    ) {
        val transparent = allowTransparent && block.any { (it ushr 24) < 128 }
        var minR = 255; var minG = 255; var minB = 255
        var maxR = 0; var maxG = 0; var maxB = 0
        var anyOpaque = false
        for (p in block) {
            if (transparent && (p ushr 24) < 128) continue
            anyOpaque = true
            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF
            minR = min(minR, r); minG = min(minG, g); minB = min(minB, b)
            maxR = max(maxR, r); maxG = max(maxG, g); maxB = max(maxB, b)
        }
        if (!anyOpaque) {
            w.u16(off, 0); w.u16(off + 2, 0)
            var indices = 0
            for (i in 0 until 16) indices = indices or (3 shl (2 * i))
            w.u32(off + 4, indices)
            return
        }
        // Sempitkan sedikit agar endpoint tidak terlalu ekstrem.
        fun insetMin(v: Int, other: Int) = v + (other - v) / 16
        fun insetMax(v: Int, other: Int) = v - (v - other) / 16
        var c0 = quantize565(
            insetMax(maxR, minR), insetMax(maxG, minG), insetMax(maxB, minB)
        )
        var c1 = quantize565(
            insetMin(minR, maxR), insetMin(minG, maxG), insetMin(minB, maxB)
        )
        if (transparent) {
            if (c0 > c1) { val t = c0; c0 = c1; c1 = t }
        } else if (c0 <= c1) {
            if (c1 > 0) c1-- else c0 = 1
            if (c0 <= c1) { val t = c0; c0 = c1; c1 = t }
            if (c0 <= c1) c0 = c1 + 1
        }
        val col0 = expand565(c0)
        val col1 = expand565(c1)
        val palette = Array(4) { IntArray(3) }
        palette[0] = col0
        palette[1] = col1
        if (transparent) {
            palette[2] = intArrayOf(
                (col0[0] + col1[0]) / 2, (col0[1] + col1[1]) / 2,
                (col0[2] + col1[2]) / 2
            )
        } else {
            palette[2] = intArrayOf(
                (2 * col0[0] + col1[0]) / 3, (2 * col0[1] + col1[1]) / 3,
                (2 * col0[2] + col1[2]) / 3
            )
            palette[3] = intArrayOf(
                (col0[0] + 2 * col1[0]) / 3, (col0[1] + 2 * col1[1]) / 3,
                (col0[2] + 2 * col1[2]) / 3
            )
        }
        var indices = 0
        for (i in 0 until 16) {
            val p = block[i]
            val index = if (transparent && (p ushr 24) < 128) {
                3
            } else {
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                var best = 0
                var bestDist = Int.MAX_VALUE
                val limit = if (transparent) 3 else 4
                for (k in 0 until limit) {
                    val dr = r - palette[k][0]
                    val dg = g - palette[k][1]
                    val db = b - palette[k][2]
                    val dist = dr * dr + dg * dg + db * db
                    if (dist < bestDist) { bestDist = dist; best = k }
                }
                best
            }
            indices = indices or (index shl (2 * i))
        }
        w.u16(off, c0)
        w.u16(off + 2, c1)
        w.u32(off + 4, indices)
    }

    private fun encodeAlphaBlock(w: BinWriter, off: Int, values: IntArray) {
        val minV = values.min()
        val maxV = values.max()
        val a0 = maxV
        val a1 = minV
        w.u8(off, a0)
        w.u8(off + 1, a1)
        val palette = IntArray(8)
        palette[0] = a0
        palette[1] = a1
        if (a0 > a1) {
            for (i in 1..6) palette[1 + i] = ((7 - i) * a0 + i * a1) / 7
        } else {
            for (i in 2 until 8) palette[i] = a0
        }
        var bits = 0L
        for (i in 0 until 16) {
            var best = 0
            var bestDist = Int.MAX_VALUE
            for (k in 0 until 8) {
                val dist = kotlin.math.abs(values[i] - palette[k])
                if (dist < bestDist) { bestDist = dist; best = k }
            }
            bits = bits or (best.toLong() shl (3 * i))
        }
        for (i in 0 until 6) w.u8(off + 2 + i, (bits ushr (8 * i)).toInt())
    }
}

// ---------- ASTC encoder/decoder LDR (v0.7.0) ----------
// Encoder partisi tunggal: endpoint RGB/RGBA direct (CEM 8/12),
// grid bobot variabel, ISE trit/quint/bit sesuai spesifikasi Khronos.
// Kandidat layout (grid x range bobot) dievaluasi per blok dengan
// endpoint PCA + least-squares dan dipilih MSE terkecil.

internal object Astc {
    internal class Range(val trits: Boolean, val quints: Boolean, val bits: Int) {
        val levels: Int = (when {
            trits -> 3
            quints -> 5
            else -> 1
        }) shl bits
    }

    private fun b(bits: Int) = Range(false, false, bits)
    private fun t(bits: Int) = Range(true, false, bits)
    private fun q(bits: Int) = Range(false, true, bits)

    // Indeks range: max 1,2,3,4,5,7,9,11,15,19,23,31,39,47,63,79,
    // 95,127,159,191,255.
    internal val RANGES = listOf(
        b(1), t(0), b(2), q(0), t(1), b(3), q(1), t(2), b(4), q(2),
        t(3), b(5), q(3), t(4), b(6), q(4), t(5), b(7), q(5), t(6), b(8)
    )

    internal fun iseBits(range: Range, count: Int): Int {
        var total = count * range.bits
        if (range.trits) total += (8 * count + 4) / 5
        if (range.quints) total += (7 * count + 2) / 3
        return total
    }

    private fun bit(v: Int, i: Int): Int = (v ushr i) and 1

    internal fun decodeTrits(t: Int): IntArray {
        val c: Int; val t4: Int; val t3: Int
        if ((t ushr 2) and 7 == 7) {
            c = (((t ushr 5) and 7) shl 2) or (t and 3); t4 = 2; t3 = 2
        } else {
            c = t and 0x1F
            if ((t ushr 5) and 3 == 3) { t4 = 2; t3 = bit(t, 7) }
            else { t4 = bit(t, 7); t3 = (t ushr 5) and 3 }
        }
        val t2: Int; val t1: Int; val t0: Int
        when {
            c and 3 == 3 -> {
                t2 = 2; t1 = bit(c, 4)
                t0 = (bit(c, 3) shl 1) or (bit(c, 2) and bit(c, 3).inv() and 1)
            }
            (c ushr 2) and 3 == 3 -> { t2 = 2; t1 = 2; t0 = c and 3 }
            else -> {
                t2 = bit(c, 4); t1 = (c ushr 2) and 3
                t0 = (bit(c, 1) shl 1) or (bit(c, 0) and bit(c, 1).inv() and 1)
            }
        }
        return intArrayOf(t0, t1, t2, t3, t4)
    }

    internal fun decodeQuints(qv: Int): IntArray {
        val q0: Int; val q1: Int; val q2: Int
        if ((qv ushr 1) and 3 == 3 && (qv ushr 5) and 3 == 0) {
            q2 = (bit(qv, 0) shl 2) or
                ((bit(qv, 4) and bit(qv, 0).inv() and 1) shl 1) or
                (bit(qv, 3) and bit(qv, 0).inv() and 1)
            q1 = 4; q0 = 4
        } else {
            val c: Int
            if ((qv ushr 1) and 3 == 3) {
                q2 = 4
                c = (((qv ushr 3) and 3) shl 3) or
                    (((qv ushr 5).inv() and 3) shl 1) or bit(qv, 0)
            } else {
                q2 = (qv ushr 5) and 3; c = qv and 0x1F
            }
            if (c and 7 == 5) { q1 = 4; q0 = (c ushr 3) and 3 }
            else { q1 = (c ushr 3) and 3; q0 = c and 7 }
        }
        return intArrayOf(q0, q1, q2)
    }

    private fun replicate(v: Int, from: Int, to: Int): Int {
        if (from == 0) return 0
        var out = 0; var have = 0
        while (have < to) { out = (out shl from) or v; have += from }
        return out ushr (have - to)
    }

    internal fun unquantizeColor(range: Range, tq: Int, m: Int): Int {
        if (!range.trits && !range.quints) return replicate(m, range.bits, 8)
        val a = if (m and 1 == 1) 0x1FF else 0
        val (bb, cc) = when {
            range.trits && range.bits == 1 -> 0 to 204
            range.trits && range.bits == 2 -> {
                val x = bit(m, 1)
                ((x shl 8) or (x shl 4) or (x shl 2) or (x shl 1)) to 93
            }
            range.trits && range.bits == 3 -> {
                val cb = bit(m, 2); val xb = bit(m, 1)
                ((cb shl 8) or (xb shl 7) or (cb shl 3) or (xb shl 2) or
                    (cb shl 1) or xb) to 44
            }
            range.trits && range.bits == 4 -> {
                val x = (m ushr 1) and 7; ((x shl 6) or x) to 22
            }
            range.trits && range.bits == 5 -> {
                val x = (m ushr 1) and 0xF; ((x shl 5) or (x ushr 2)) to 11
            }
            range.trits && range.bits == 6 -> {
                val x = (m ushr 1) and 0x1F; ((x shl 4) or (x ushr 4)) to 5
            }
            !range.trits && range.bits == 1 -> 0 to 113
            !range.trits && range.bits == 2 -> {
                val x = bit(m, 1)
                ((x shl 8) or (x shl 3) or (x shl 2)) to 54
            }
            !range.trits && range.bits == 3 -> {
                val x = (m ushr 1) and 3
                ((x shl 7) or (x shl 1) or (x ushr 1)) to 26
            }
            !range.trits && range.bits == 4 -> {
                val x = (m ushr 1) and 7; ((x shl 6) or (x ushr 1)) to 13
            }
            else -> {
                val x = (m ushr 1) and 0xF; ((x shl 5) or (x ushr 3)) to 6
            }
        }
        val v = (tq * cc + bb) xor a
        return (a and 0x80) or (v ushr 2)
    }

    internal fun unquantizeWeight(range: Range, tq: Int, m: Int): Int {
        val v = when {
            !range.trits && !range.quints -> replicate(m, range.bits, 6)
            range.bits == 0 -> if (range.trits) {
                intArrayOf(0, 32, 63)[tq]
            } else {
                intArrayOf(0, 16, 32, 47, 63)[tq]
            }
            else -> {
                val a = if (m and 1 == 1) 0x7F else 0
                val (bb, cc) = when {
                    range.trits && range.bits == 1 -> 0 to 50
                    range.trits && range.bits == 2 -> {
                        val x = bit(m, 1)
                        ((x shl 6) or (x shl 2) or x) to 23
                    }
                    range.trits -> {
                        val x = (m ushr 1) and 3; ((x shl 5) or x) to 11
                    }
                    range.bits == 1 -> 0 to 28
                    else -> {
                        val x = bit(m, 1); ((x shl 6) or (x shl 1)) to 13
                    }
                }
                val x = (tq * cc + bb) xor a
                (a and 0x20) or (x ushr 2)
            }
        }
        return if (v > 32) v + 1 else v
    }

    private val colorTables: Array<IntArray> = Array(RANGES.size) { idx ->
        val r = RANGES[idx]
        IntArray(r.levels) { k ->
            unquantizeColor(r, if (r.trits || r.quints) k ushr r.bits else 0,
                k and ((1 shl r.bits) - 1))
        }
    }
    private val weightTables: Array<IntArray> = Array(RANGES.size) { idx ->
        val r = RANGES[idx]
        IntArray(r.levels) { k ->
            unquantizeWeight(r, if (r.trits || r.quints) k ushr r.bits else 0,
                k and ((1 shl r.bits) - 1))
        }
    }

    private fun quantizeNearest(table: IntArray, value: Double): Int {
        var best = 0; var bestDist = Double.MAX_VALUE
        for (k in table.indices) {
            val d = kotlin.math.abs(table[k] - value)
            if (d < bestDist) { bestDist = d; best = k }
        }
        return best
    }

    private val tritPack: Map<Int, Int> by lazy {
        val map = mutableMapOf<Int, Int>()
        for (cand in 0..255) {
            val dec = decodeTrits(cand)
            var key = 0
            for (k in 4 downTo 0) key = key * 3 + dec[k]
            if (key !in map) map[key] = cand
        }
        map
    }
    private val quintPack: Map<Int, Int> by lazy {
        val map = mutableMapOf<Int, Int>()
        for (cand in 0..127) {
            val dec = decodeQuints(cand)
            var key = 0
            for (k in 2 downTo 0) key = key * 5 + dec[k]
            if (key !in map) map[key] = cand
        }
        map
    }

    /** Pack nilai ISE (0..levels-1) menjadi stream bit LSB-first. */
    internal fun packIse(range: Range, values: IntArray): BooleanArray {
        val total = iseBits(range, values.size)
        val bits = BooleanArray(total)
        var pos = 0
        fun put(value: Int, count: Int) {
            for (i in 0 until count) {
                if (pos < total) bits[pos] = bit(value, i) == 1
                pos++
            }
        }
        val mask = (1 shl range.bits) - 1
        if (range.trits) {
            var i = 0
            while (i < values.size) {
                val group = IntArray(5)
                for (k in 0 until 5) {
                    group[k] = if (i + k < values.size) values[i + k] ushr range.bits else 0
                }
                // Cari byte T yang decode-nya cocok; bit T di luar
                // stream terpotong dibaca decoder sebagai 0.
                val groupStart = pos
                var packed = -1
                var key = 0
                for (k in 4 downTo 0) key = key * 3 + group[k]
                val fast = tritPack[key]
                val candidates = if (fast != null) {
                    listOf(fast) + (0..255).filter { it != fast }
                } else (0..255).toList()
                for (cand in candidates) {
                    val dec = decodeTrits(cand)
                    if (!dec.contentEquals(group)) continue
                    // Posisi bit T dalam stream grup ini.
                    val tPos = intArrayOf(
                        groupStart + range.bits, groupStart + range.bits + 1,
                        groupStart + 2 * range.bits + 2,
                        groupStart + 2 * range.bits + 3,
                        groupStart + 3 * range.bits + 4,
                        groupStart + 4 * range.bits + 5,
                        groupStart + 4 * range.bits + 6,
                        groupStart + 5 * range.bits + 7
                    )
                    var ok = true
                    for (tb in 0 until 8) {
                        if (tPos[tb] >= total && bit(cand, tb) == 1) { ok = false; break }
                    }
                    if (ok) { packed = cand; break }
                }
                require(packed >= 0) { "Packing trit ASTC gagal." }
                for (k in 0 until 5) {
                    put(if (i + k < values.size) values[i + k] and mask else 0, range.bits)
                    when (k) {
                        0 -> put(packed and 3, 2)
                        1 -> put((packed ushr 2) and 3, 2)
                        2 -> put((packed ushr 4) and 1, 1)
                        3 -> put((packed ushr 5) and 3, 2)
                        4 -> put((packed ushr 7) and 1, 1)
                    }
                }
                i += 5
            }
        } else if (range.quints) {
            var i = 0
            while (i < values.size) {
                val group = IntArray(3)
                for (k in 0 until 3) {
                    group[k] = if (i + k < values.size) values[i + k] ushr range.bits else 0
                }
                val groupStart = pos
                var packed = -1
                var key = 0
                for (k in 2 downTo 0) key = key * 5 + group[k]
                val fast = quintPack[key]
                val candidates = if (fast != null) {
                    listOf(fast) + (0..127).filter { it != fast }
                } else (0..127).toList()
                for (cand in candidates) {
                    val dec = decodeQuints(cand)
                    if (!dec.contentEquals(group)) continue
                    val qPos = intArrayOf(
                        groupStart + range.bits, groupStart + range.bits + 1,
                        groupStart + range.bits + 2,
                        groupStart + 2 * range.bits + 3,
                        groupStart + 2 * range.bits + 4,
                        groupStart + 3 * range.bits + 5,
                        groupStart + 3 * range.bits + 6
                    )
                    var ok = true
                    for (qb in 0 until 7) {
                        if (qPos[qb] >= total && bit(cand, qb) == 1) { ok = false; break }
                    }
                    if (ok) { packed = cand; break }
                }
                require(packed >= 0) { "Packing quint ASTC gagal." }
                for (k in 0 until 3) {
                    put(if (i + k < values.size) values[i + k] and mask else 0, range.bits)
                    when (k) {
                        0 -> put(packed and 7, 3)
                        1 -> put((packed ushr 3) and 3, 2)
                        2 -> put((packed ushr 5) and 3, 2)
                    }
                }
                i += 3
            }
        } else {
            for (v in values) put(v, range.bits)
        }
        return bits
    }

    internal fun unpackIse(
        range: Range, count: Int, readBit: (Int) -> Int
    ): IntArray {
        val total = iseBits(range, count)
        var pos = 0
        fun read(n: Int): Int {
            var v = 0
            for (i in 0 until n) {
                if (pos < total && readBit(pos) == 1) v = v or (1 shl i)
                pos++
            }
            return v
        }
        val out = IntArray(count)
        if (range.trits) {
            var i = 0
            while (i < count) {
                val m = IntArray(5); var t = 0
                m[0] = read(range.bits); t = t or read(2)
                m[1] = read(range.bits); t = t or (read(2) shl 2)
                m[2] = read(range.bits); t = t or (read(1) shl 4)
                m[3] = read(range.bits); t = t or (read(2) shl 5)
                m[4] = read(range.bits); t = t or (read(1) shl 7)
                val tr = decodeTrits(t)
                for (k in 0 until 5) {
                    if (i + k < count) out[i + k] = (tr[k] shl range.bits) or m[k]
                }
                i += 5
            }
        } else if (range.quints) {
            var i = 0
            while (i < count) {
                val m = IntArray(3); var qv = 0
                m[0] = read(range.bits); qv = qv or read(3)
                m[1] = read(range.bits); qv = qv or (read(2) shl 3)
                m[2] = read(range.bits); qv = qv or (read(2) shl 5)
                val qu = decodeQuints(qv)
                for (k in 0 until 3) {
                    if (i + k < count) out[i + k] = (qu[k] shl range.bits) or m[k]
                }
                i += 3
            }
        } else {
            for (i in 0 until count) out[i] = read(range.bits)
        }
        return out
    }

    /** Decode block mode: (gridW, gridH, dual, weightRangeIndex) / null. */
    internal fun decodeBlockMode(mode: Int): IntArray? {
        var base = (mode ushr 4) and 1
        var high = (mode ushr 9) and 1
        var dual = (mode ushr 10) and 1
        val a = (mode ushr 5) and 3
        val w: Int; val h: Int
        if (mode and 3 != 0) {
            base = base or ((mode and 3) shl 1)
            val bb = (mode ushr 7) and 3
            when ((mode ushr 2) and 3) {
                0 -> { w = bb + 4; h = a + 2 }
                1 -> { w = bb + 8; h = a + 2 }
                2 -> { w = a + 2; h = bb + 8 }
                else -> {
                    val b1 = bb and 1
                    if (mode and 0x100 != 0) { w = b1 + 2; h = a + 2 }
                    else { w = a + 2; h = b1 + 6 }
                }
            }
        } else {
            base = base or (((mode ushr 2) and 3) shl 1)
            if ((mode ushr 2) and 3 == 0) return null
            val bb = (mode ushr 9) and 3
            when ((mode ushr 7) and 3) {
                0 -> { w = 12; h = a + 2 }
                1 -> { w = a + 2; h = 12 }
                2 -> { w = a + 6; h = bb + 6; dual = 0; high = 0 }
                else -> when ((mode ushr 5) and 3) {
                    0 -> { w = 6; h = 10 }
                    1 -> { w = 10; h = 6 }
                    else -> return null
                }
            }
        }
        val range = base - 2 + 6 * high
        if (range !in 0..11) return null
        return intArrayOf(w, h, dual, range)
    }

    private fun encodeBlockMode(gw: Int, gh: Int, wrange: Int): Int {
        for (mode in 0..2047) {
            if (mode and 0x1FF == 0x1FC) continue
            val dec = decodeBlockMode(mode) ?: continue
            if (dec[0] == gw && dec[1] == gh && dec[2] == 0 && dec[3] == wrange) {
                return mode
            }
        }
        throw IllegalArgumentException(
            "Grid bobot ASTC ${gw}x$gh range $wrange tidak bisa di-encode."
        )
    }

    private class Layout(
        val gw: Int, val gh: Int, val wrange: Int, val crange: Int,
        val mode: Int
    )

    private val layoutCache = mutableMapOf<Triple<Int, Int, Int>, List<Layout>>()

    private fun layouts(bw: Int, bh: Int, ncolour: Int): List<Layout> {
        layoutCache[Triple(bw, bh, ncolour)]?.let { return it }
        val result = computeLayouts(bw, bh, ncolour)
        layoutCache[Triple(bw, bh, ncolour)] = result
        return result
    }

    private fun computeLayouts(bw: Int, bh: Int, ncolour: Int): List<Layout> {
        // Hanya grid besar seperti encoder asli game; grid kecil
        // 3x3/4x4 range tinggi tidak dipakai encoder asli dan
        // dicurigai memicu crash driver saat semua tekstur dimuat.
        val grids = linkedSetOf<Pair<Int, Int>>()
        grids.add(min(bw, 6) to min(bh, 6))
        grids.add(min(bw, 5) to min(bh, 5))
        grids.add(min(bw, 6) to min(bh, 5))
        grids.add(min(bw, 5) to min(bh, 6))
        grids.add(min(bw, 4) to min(bh, 6))
        grids.add(min(bw, 6) to min(bh, 4))
        val out = mutableListOf<Layout>()
        for ((gw, gh) in grids) {
            if (gw < 2 || gh < 2) continue
            for (wrange in 0..5) {
                val wbits = iseBits(RANGES[wrange], gw * gh)
                if (wbits !in 24..96) continue
                val avail = 111 - wbits
                var crange = -1
                for (r in 20 downTo 4) {
                    if (iseBits(RANGES[r], ncolour) <= avail) { crange = r; break }
                }
                if (crange < 0) continue
                // Saring kandidat: utamakan keseimbangan bobot/endpoint.
                val clevels = RANGES[crange].levels
                val wlevels = RANGES[wrange].levels
                val keep = wlevels in intArrayOf(2, 3, 4, 6, 8)
                if (!keep) continue
                val mode = try {
                    encodeBlockMode(gw, gh, wrange)
                } catch (_: Throwable) {
                    continue
                }
                out.add(Layout(gw, gh, wrange, crange, mode))
            }
        }
        require(out.isNotEmpty()) { "Tidak ada layout ASTC untuk blok ${bw}x$bh." }
        return out
    }

    // Koefisien infill per texel: 4 indeks grid + 4 bobot (jumlah 16).
    private val infillCache =
        mutableMapOf<List<Int>, Pair<Array<IntArray>, Array<IntArray>>>()

    private fun infillCoeffs(
        layout: Layout, bw: Int, bh: Int
    ): Pair<Array<IntArray>, Array<IntArray>> {
        val key = listOf(layout.gw, layout.gh, bw, bh)
        infillCache[key]?.let { return it }
        val ds = (1024 + bw / 2) / (bw - 1)
        val dt = (1024 + bh / 2) / (bh - 1)
        val indices = Array(bw * bh) { IntArray(4) }
        val weights = Array(bw * bh) { IntArray(4) }
        for (y in 0 until bh) {
            for (x in 0 until bw) {
                val gs = (ds * x * (layout.gw - 1) + 32) ushr 6
                val gt = (dt * y * (layout.gh - 1) + 32) ushr 6
                val js = gs ushr 4; val fs = gs and 0xF
                val jt = gt ushr 4; val ft = gt and 0xF
                fun idx(gx: Int, gy: Int): Int =
                    if (gx >= layout.gw || gy >= layout.gh) -1
                    else gy * layout.gw + gx
                val w11 = (fs * ft + 8) ushr 4
                val i = y * bw + x
                indices[i] = intArrayOf(
                    idx(js, jt), idx(js + 1, jt), idx(js, jt + 1), idx(js + 1, jt + 1)
                )
                weights[i] = intArrayOf(
                    16 - fs - ft + w11, fs - w11, ft - w11, w11
                )
            }
        }
        val result = indices to weights
        infillCache[key] = result
        return result
    }

    private fun infillWeights(
        layout: Layout, bw: Int, bh: Int, gridValues: IntArray
    ): IntArray {
        val table = weightTables[layout.wrange]
        val (indices, weights) = infillCoeffs(layout, bw, bh)
        val out = IntArray(bw * bh)
        for (i in out.indices) {
            var sum = 8
            for (k in 0 until 4) {
                val gi = indices[i][k]
                if (gi >= 0) sum += table[gridValues[gi]] * weights[i][k]
            }
            out[i] = sum ushr 4
        }
        return out
    }

    private class Candidate(
        val layout: Layout,
        val cem: Int,
        val endpointValues: IntArray, // nilai ISE endpoint
        val gridValues: IntArray,
        val error: Double
    )

    private fun fitCandidate(
        layout: Layout, bw: Int, bh: Int,
        rgba: Array<DoubleArray>, valid: BooleanArray, cem: Int,
        quick: Boolean = false
    ): Candidate {
        val n = bw * bh
        val channels = if (cem == 8) 3 else 4
        // PCA 4 kanal atas texel valid.
        val mean = DoubleArray(4)
        var count = 0
        for (i in 0 until n) if (valid[i]) {
            count++
            for (c in 0 until 4) mean[c] += rgba[i][c]
        }
        for (c in 0 until 4) mean[c] /= max(1, count)
        val cov = Array(4) { DoubleArray(4) }
        for (i in 0 until n) if (valid[i]) {
            for (a in 0 until 4) for (bb in 0 until 4) {
                cov[a][bb] += (rgba[i][a] - mean[a]) * (rgba[i][bb] - mean[bb])
            }
        }
        var axis = DoubleArray(4) { if (it == 3) 0.0 else 1.0 }
        // Mulai dari kanal varians terbesar.
        var bestVar = -1.0
        for (c in 0 until 4) if (cov[c][c] > bestVar) {
            bestVar = cov[c][c]
            axis = DoubleArray(4) { if (it == c) 1.0 else 0.0 }
        }
        repeat(24) {
            val next = DoubleArray(4)
            for (a in 0 until 4) for (bb in 0 until 4) next[a] += cov[a][bb] * axis[bb]
            var norm = 0.0
            for (a in 0 until 4) norm += next[a] * next[a]
            norm = sqrt(norm)
            if (norm < 1e-9) return@repeat
            for (a in 0 until 4) axis[a] = next[a] / norm
        }
        var tMin = Double.MAX_VALUE; var tMax = -Double.MAX_VALUE
        val proj = DoubleArray(n)
        for (i in 0 until n) {
            var t = 0.0
            for (c in 0 until 4) t += (rgba[i][c] - mean[c]) * axis[c]
            proj[i] = t
            if (valid[i]) { tMin = min(tMin, t); tMax = max(tMax, t) }
        }
        if (tMax - tMin < 1e-6) { tMin -= 0.5; tMax += 0.5 }
        var e0 = DoubleArray(4) { (mean[it] + axis[it] * tMin).coerceIn(0.0, 255.0) }
        var e1 = DoubleArray(4) { (mean[it] + axis[it] * tMax).coerceIn(0.0, 255.0) }
        // Urutan endpoint: jumlah RGB e1 >= e0 agar tidak blue-contract.
        if (e1[0] + e1[1] + e1[2] < e0[0] + e0[1] + e0[2]) {
            val tmp = e0; e0 = e1; e1 = tmp
            val tt = tMin; tMin = tMax; tMax = tt
            for (c in 0 until 4) axis[c] = -axis[c]
            for (i in 0 until n) proj[i] = -proj[i]
        }
        val ideal = DoubleArray(n) {
            ((proj[it] - tMin) / (tMax - tMin)).coerceIn(0.0, 1.0)
        }
        // Inisialisasi grid dari sampling bilinear bobot ideal.
        val grid = IntArray(layout.gw * layout.gh)
        val wtable = weightTables[layout.wrange]
        for (gy in 0 until layout.gh) {
            for (gx in 0 until layout.gw) {
                val fx = if (layout.gw == 1) 0.0
                    else gx.toDouble() * (bw - 1) / (layout.gw - 1)
                val fy = if (layout.gh == 1) 0.0
                    else gy.toDouble() * (bh - 1) / (layout.gh - 1)
                val x0 = fx.toInt().coerceIn(0, bw - 1)
                val y0 = fy.toInt().coerceIn(0, bh - 1)
                val x1 = min(bw - 1, x0 + 1); val y1 = min(bh - 1, y0 + 1)
                val tx = fx - x0; val ty = fy - y0
                val v = (ideal[y0 * bw + x0] * (1 - tx) * (1 - ty) +
                    ideal[y0 * bw + x1] * tx * (1 - ty) +
                    ideal[y1 * bw + x0] * (1 - tx) * ty +
                    ideal[y1 * bw + x1] * tx * ty) * 64.0
                grid[gy * layout.gw + gx] = quantizeNearest(wtable, v)
            }
        }

        fun quantizeEndpoints(a: DoubleArray, bb: DoubleArray): Pair<IntArray, Array<DoubleArray>> {
            val table = colorTables[layout.crange]
            val values = IntArray(channels * 2)
            val qa = DoubleArray(4); val qb = DoubleArray(4)
            for (c in 0 until channels) {
                values[c * 2] = quantizeNearest(table, a[c])
                values[c * 2 + 1] = quantizeNearest(table, bb[c])
                qa[c] = table[values[c * 2]].toDouble()
                qb[c] = table[values[c * 2 + 1]].toDouble()
            }
            if (channels == 3) { qa[3] = 255.0; qb[3] = 255.0 }
            return values to arrayOf(qa, qb)
        }

        fun errorOf(qa: DoubleArray, qb: DoubleArray, gridValues: IntArray): Double {
            val eff = infillWeights(layout, bw, bh, gridValues)
            var err = 0.0
            for (i in 0 until n) if (valid[i]) {
                val w = eff[i] / 64.0
                val alphaW = 0.25 + 0.75 * rgba[i][3] / 255.0
                for (c in 0 until 3) {
                    val d = rgba[i][c] - (qa[c] * (1 - w) + qb[c] * w)
                    err += d * d * alphaW
                }
                val da = rgba[i][3] - (qa[3] * (1 - w) + qb[3] * w)
                err += da * da
            }
            return err
        }

        fun refineEndpoints(gridValues: IntArray): Pair<DoubleArray, DoubleArray> {
            val eff = infillWeights(layout, bw, bh, gridValues)
            val na = DoubleArray(4); val nb = DoubleArray(4)
            for (c in 0 until 4) {
                var s00 = 0.0; var s01 = 0.0; var s11 = 0.0
                var sy0 = 0.0; var sy1 = 0.0
                for (i in 0 until n) if (valid[i]) {
                    val w = eff[i] / 64.0
                    val u = 1 - w
                    s00 += u * u; s01 += u * w; s11 += w * w
                    sy0 += u * rgba[i][c]; sy1 += w * rgba[i][c]
                }
                val det = s00 * s11 - s01 * s01
                if (kotlin.math.abs(det) < 1e-9) {
                    na[c] = mean[c]; nb[c] = mean[c]
                } else {
                    na[c] = ((sy0 * s11 - sy1 * s01) / det).coerceIn(0.0, 255.0)
                    nb[c] = ((s00 * sy1 - s01 * sy0) / det).coerceIn(0.0, 255.0)
                }
            }
            if (channels == 3) { na[3] = 255.0; nb[3] = 255.0 }
            return na to nb
        }

        var (endpointValues, qEnds) = quantizeEndpoints(e0, e1)
        var bestError = errorOf(qEnds[0], qEnds[1], grid)
        if (quick) {
            return Candidate(layout, cem, endpointValues, grid, bestError)
        }
        // Endpoint LS -> kuantisasi -> optimasi grid, lalu endpoint
        // LS sekali lagi tanpa mengulang coordinate descent.
        for (round in 0 until 2) {
            val (ra, rb) = refineEndpoints(grid)
            // Jaga urutan jumlah RGB setelah refine.
            val (qa0, qb0) = if (rb[0] + rb[1] + rb[2] >= ra[0] + ra[1] + ra[2]) {
                ra to rb
            } else {
                // Balik grid bobot agar makna interpolasi sama.
                val levels = RANGES[layout.wrange].levels
                for (i in grid.indices) grid[i] = levels - 1 - grid[i]
                rb to ra
            }
            val (values, ends) = quantizeEndpoints(qa0, qb0)
            endpointValues = values; qEnds = ends
            bestError = errorOf(qEnds[0], qEnds[1], grid)
            if (round == 1) break
            // Coordinate descent bobot grid.
            val levels = RANGES[layout.wrange].levels
            for (gi in grid.indices) {
                val current = grid[gi]
                var bestValue = current
                val tries = if (levels <= 16) {
                    (0 until levels).toList()
                } else {
                    listOf(current - 2, current - 1, current + 1, current + 2)
                        .filter { it in 0 until levels }
                }
                for (trial in tries) {
                    if (trial == current) continue
                    grid[gi] = trial
                    val err = errorOf(qEnds[0], qEnds[1], grid)
                    if (err < bestError - 1e-9) {
                        bestError = err; bestValue = trial
                    }
                }
                grid[gi] = bestValue
            }
        }
        return Candidate(layout, cem, endpointValues, grid, bestError)
    }

    private fun setBit(out: ByteArray, pos: Int, value: Int) {
        if (value == 1) {
            out[pos / 8] = (out[pos / 8].toInt() or (1 shl (pos % 8))).toByte()
        }
    }

    private fun setBits(out: ByteArray, start: Int, value: Int, count: Int) {
        for (i in 0 until count) setBit(out, start + i, bit(value, i))
    }

    /** Encode satu blok ASTC dari piksel ARGB bw*bh (valid = dalam gambar). */
    fun encodeBlock(
        format: TexFormat, pixels: IntArray, valid: BooleanArray
    ): ByteArray {
        val bw = format.blockWidth; val bh = format.blockHeight
        require(pixels.size == bw * bh && valid.size == bw * bh)
        val rgba = Array(bw * bh) { i ->
            val p = pixels[i]
            doubleArrayOf(
                ((p ushr 16) and 0xFF).toDouble(),
                ((p ushr 8) and 0xFF).toDouble(),
                (p and 0xFF).toDouble(),
                (p ushr 24).toDouble()
            )
        }
        // Blok konstan: void-extent.
        var constant = true
        var first = -1
        for (i in pixels.indices) if (valid[i]) {
            if (first < 0) first = pixels[i]
            else if (pixels[i] != first) { constant = false; break }
        }
        // Blok transparan penuh: void-extent transparan seperti
        // encoder asli, apa pun RGB di bawah alpha 0. Ini juga
        // membuat hasil deflate jauh lebih kecil.
        val allTransparent = (0 until bw * bh).all {
            !valid[it] || rgba[it][3] <= 0.0
        }
        if (allTransparent) first = 0
        val out = ByteArray(16)
        if ((constant || allTransparent) && first >= 0) {
            setBits(out, 0, 0x1FC, 9)
            setBit(out, 9, 0)
            setBits(out, 10, 3, 2)
            for (pos in 12 until 64) setBit(out, pos, 1)
            val channels = intArrayOf(
                (first ushr 16) and 0xFF, (first ushr 8) and 0xFF,
                first and 0xFF, first ushr 24
            )
            for (c in 0 until 4) {
                setBits(out, 64 + c * 16, channels[c] * 257, 16)
            }
            return out
        }
        val opaque = (0 until bw * bh).all { !valid[it] || rgba[it][3] >= 255.0 }
        val cem = if (opaque) 8 else 12
        val ncolour = if (cem == 8) 6 else 8
        // Dua tahap: nilai semua layout secara cepat (PCA saja),
        // lalu fit penuh 3 layout terbaik.
        val layoutList = layouts(bw, bh, ncolour)
        val ranked = layoutList
            .map { fitCandidate(it, bw, bh, rgba, valid, cem, quick = true) }
            .sortedBy { it.error }
            .take(3)
        var best: Candidate? = null
        for (quickCand in ranked) {
            val cand = fitCandidate(quickCand.layout, bw, bh, rgba, valid, cem)
            if (best == null || cand.error < best.error) best = cand
        }
        val cand = best!!
        setBits(out, 0, cand.layout.mode, 11)
        setBits(out, 11, 0, 2) // satu partisi
        setBits(out, 13, cem, 4)
        val endpointBits = packIse(RANGES[cand.layout.crange], cand.endpointValues)
        for (i in endpointBits.indices) {
            if (endpointBits[i]) setBit(out, 17 + i, 1)
        }
        val weightBits = packIse(RANGES[cand.layout.wrange], cand.gridValues)
        for (i in weightBits.indices) {
            if (weightBits[i]) setBit(out, 127 - i, 1)
        }
        return out
    }

    /** Encode satu level mip ASTC dari piksel ARGB. */
    fun encodeLevel(
        format: TexFormat, width: Int, height: Int, pixels: IntArray
    ): ByteArray {
        val bw = format.blockWidth; val bh = format.blockHeight
        val blocksX = (width + bw - 1) / bw
        val blocksY = (height + bh - 1) / bh
        val out = ByteArray(blocksX * blocksY * 16)
        encodeLevelInto(format, width, height, pixels, out, 0)
        return out
    }

    fun encodeLevelInto(
        format: TexFormat, width: Int, height: Int, pixels: IntArray,
        out: ByteArray, outOffset: Int
    ) {
        val bw = format.blockWidth; val bh = format.blockHeight
        val blocksX = (width + bw - 1) / bw
        val blocksY = (height + bh - 1) / bh
        for (by in 0 until blocksY) {
            for (bx in 0 until blocksX) {
                val blockPixels = IntArray(bw * bh)
                val valid = BooleanArray(bw * bh)
                for (y in 0 until bh) {
                    for (x in 0 until bw) {
                        val sx = bx * bw + x; val sy = by * bh + y
                        val cx = min(width - 1, sx); val cy = min(height - 1, sy)
                        blockPixels[y * bw + x] = pixels[cy * width + cx]
                        valid[y * bw + x] = sx < width && sy < height
                    }
                }
                encodeBlock(format, blockPixels, valid)
                    .copyInto(out, outOffset + (by * blocksX + bx) * 16)
            }
        }
    }

    private fun getBit(data: ByteArray, pos: Int): Int =
        (data[pos / 8].toInt() ushr (pos % 8)) and 1

    private fun getBits(data: ByteArray, start: Int, count: Int): Int {
        var v = 0
        for (i in 0 until count) v = v or (getBit(data, start + i) shl i)
        return v
    }

    /**
     * Decode blok partisi tunggal LDR (CEM 8/12 dan void-extent),
     * cukup untuk memvalidasi hasil encoder sendiri.
     */
    fun decodeBlock(format: TexFormat, data: ByteArray, offset: Int): IntArray {
        val bw = format.blockWidth; val bh = format.blockHeight
        val block = data.copyOfRange(offset, offset + 16)
        val mode = getBits(block, 0, 11)
        if (mode and 0x1FF == 0x1FC) {
            val channels = IntArray(4) { getBits(block, 64 + it * 16, 16) ushr 8 }
            val pixel = (channels[3] shl 24) or (channels[0] shl 16) or
                (channels[1] shl 8) or channels[2]
            return IntArray(bw * bh) { pixel }
        }
        val dec = decodeBlockMode(mode)
            ?: throw IllegalArgumentException("Block mode ASTC tidak valid: $mode")
        val (gw, gh, dual, wrange) = dec
        require(dual == 0 && gw <= bw && gh <= bh) {
            "Blok ASTC dual-plane/grid terlalu besar belum didukung decoder ini."
        }
        require(getBits(block, 11, 2) == 0) {
            "Blok ASTC multi-partisi belum didukung decoder ini."
        }
        val cem = getBits(block, 13, 4)
        require(cem == 8 || cem == 12) {
            "CEM ASTC $cem belum didukung decoder ini."
        }
        val ncolour = if (cem == 8) 6 else 8
        val wbits = iseBits(RANGES[wrange], gw * gh)
        val avail = 111 - wbits
        var crange = -1
        for (r in 20 downTo 4) {
            if (iseBits(RANGES[r], ncolour) <= avail) { crange = r; break }
        }
        require(crange >= 0) { "Range endpoint ASTC tidak ditemukan." }
        val colourValues = unpackIse(RANGES[crange], ncolour) { pos ->
            getBit(block, 17 + pos)
        }
        val table = colorTables[crange]
        val v = IntArray(ncolour) { table[colourValues[it]] }
        val e0: IntArray; val e1: IntArray
        if (v[1] + v[3] + v[5] >= v[0] + v[2] + v[4]) {
            e0 = intArrayOf(v[0], v[2], v[4], if (cem == 12) v[6] else 255)
            e1 = intArrayOf(v[1], v[3], v[5], if (cem == 12) v[7] else 255)
        } else {
            fun contract(r: Int, g: Int, bb: Int, a: Int) =
                intArrayOf((r + bb) / 2, (g + bb) / 2, bb, a)
            e0 = contract(v[1], v[3], v[5], if (cem == 12) v[7] else 255)
            e1 = contract(v[0], v[2], v[4], if (cem == 12) v[6] else 255)
        }
        val gridValues = unpackIse(RANGES[wrange], gw * gh) { pos ->
            getBit(block, 127 - pos)
        }
        val layout = Layout(gw, gh, wrange, crange, mode)
        val eff = infillWeights(layout, bw, bh, gridValues)
        return IntArray(bw * bh) { i ->
            val w = eff[i]
            fun interp(c: Int): Int {
                val a = e0[c] * 257; val bb = e1[c] * 257
                val value = (a * (64 - w) + bb * w + 32) ushr 6
                return ((value * 255 + 32767) / 65535).coerceIn(0, 255)
            }
            (interp(3) shl 24) or (interp(0) shl 16) or
                (interp(1) shl 8) or interp(2)
        }
    }

    /** Decode mip0 ASTC hasil encoder sendiri. */
    fun decodeLevel(
        format: TexFormat, width: Int, height: Int, data: ByteArray
    ): IntArray {
        val bw = format.blockWidth; val bh = format.blockHeight
        val blocksX = (width + bw - 1) / bw
        val blocksY = (height + bh - 1) / bh
        val out = IntArray(width * height)
        for (by in 0 until blocksY) {
            for (bx in 0 until blocksX) {
                val decoded = decodeBlock(format, data, (by * blocksX + bx) * 16)
                for (y in 0 until bh) {
                    for (x in 0 until bw) {
                        val sx = bx * bw + x; val sy = by * bh + y
                        if (sx < width && sy < height) {
                            out[sy * width + sx] = decoded[y * bw + x]
                        }
                    }
                }
            }
        }
        return out
    }
}


// ---------- Konversi .ytd PC -> Android (v0.7.0) ----------
// Mod PC memakai tekstur DXT/ATI; port Android GTA V memakai ASTC.
// .ytd PC yang di-replace utuh ke arsip Android tidak terbaca game
// (tato hilang / crash), dan hasil konversi A8R8G8B8 v0.6.9 juga
// tidak tampil untuk dictionary overlay tato. Karena itu tekstur PC
// sekarang di-encode menjadi ASTC asli dengan block size, dimensi,
// dan jumlah mip yang sama dengan file asli bila asli ASTC. Bila
// file di arsip sudah terlanjur DXT/A8R8G8B8 dari replace versi
// lama, target ASTC 6x6 dengan dimensi file masuk.

internal object YtdConvert {
    class Result(
        val bytes: ByteArray,
        val convertedTextures: Int,
        val targetFormats: List<String>
    )

    /** Format blok khas Android (ASTC/ETC/EAC/ATC), bukan BC7 (PC). */
    fun isAndroidOpaque(format: TexFormat): Boolean =
        format.opaqueBlock && format != TexFormat.BC7

    fun isAstc(format: TexFormat): Boolean = format.isAstc

    /** Format blok PC yang bisa di-decode ke RGBA. */
    fun isPcDecodable(format: TexFormat): Boolean =
        format == TexFormat.DXT1 || format == TexFormat.DXT3 ||
            format == TexFormat.DXT5 || format == TexFormat.ATI1 ||
            format == TexFormat.ATI2

    /** v0.7.11: semua format PC DXT1/DXT3/DXT5/ATI1/ATI2
     *  dikonversi bila saklar konversi menyala, tanpa pengecualian
     *  pakaian/kendaraan/tato (keputusan Yudha). */
    fun needsConvertFormat(format: TexFormat): Boolean =
        format == TexFormat.DXT1 || format == TexFormat.DXT3 ||
            format == TexFormat.DXT5 || format == TexFormat.ATI1 ||
            format == TexFormat.ATI2

    // Tekstur A8R8G8B8 bisa berformat "Android" tetapi struct-nya
    // PC (vtable grcTexture PC 0xb6f0ee97): mod rambut
    // hair_diff_004_a_uni 512x512 A8R8G8B8 struct PC, pratinjau
    // lama bilang tidak perlu konversi dan rambut hasil konversi
    // .ydd tampil botak. Struct PC seperti itu harus dikonversi
    // mengikuti template asli, nama tekstur masuk dipertahankan
    // karena shader model merujuk nama itu (hair_diff_004).
    fun isPcStructTexture(tex: YtdTexture): Boolean =
        tex.template.size >= 8 &&
            BinReader(tex.template).u64(0) == 0xb6f0ee97L

    fun needsConvertTexture(tex: YtdTexture): Boolean =
        tex.depth == 1 && (needsConvertFormat(tex.format) ||
            (tex.format == TexFormat.A8R8G8B8 && isPcStructTexture(tex)))

    /** Seperti di atas dari metadata saja (tanpa parse graphics). */
    fun needsConvertTexture(info: YtdTexInfo): Boolean =
        info.depth == 1 && (needsConvertFormat(info.format) ||
            (info.format == TexFormat.A8R8G8B8 &&
                info.templateHead == 0xb6f0ee97L))

    fun needsConversion(incoming: YtdFile, original: YtdFile): Boolean =
        incoming.textures.any { needsConvertTexture(it) }

    /**
     * Konversi .ytd masuk bila perlu. Mengembalikan null bila tidak
     * perlu konversi (tidak ada format PC). Tekstur yang namanya
     * cocok dengan asli ASTC menjadi ASTC block size sama, dimensi
     * dan mip sama dengan asli (resize bilinear bila berbeda).
     */
    fun convertIfNeeded(incomingBytes: ByteArray, originalBytes: ByteArray): Result? {
        val incoming = YtdFile.parse(incomingBytes)
        val original = YtdFile.parse(originalBytes)
        if (!needsConversion(incoming, original)) return null
        val originalByName = original.textures.associateBy {
            it.name.lowercase(Locale.US)
        }
        var converted = 0
        val targetFormats = mutableListOf<String>()
        // Hasil konversi per indeks tekstur asli, untuk jalur
        // in-place yang mempertahankan system segment asli persis.
        val inPlace = mutableMapOf<Int, ByteArray>()
        val inPlaceRenames = mutableMapOf<Int, String>()
        var inPlacePossible = incoming.textures.size == original.textures.size
        for (tex in incoming.textures) {
            if (!needsConvertTexture(tex)) continue
            val preserveName = tex.format == TexFormat.A8R8G8B8 &&
                isPcStructTexture(tex)
            val decoded = TexCodec.decodeMip0(tex.format, tex.width, tex.height, tex.dataSlice())
            val hasAlpha = decoded.any { (it ushr 24) < 255 }
            var matched = originalByName[tex.name.lowercase(Locale.US)]
            if (matched == null && incoming.textures.size == 1 &&
                original.textures.size == 1
            ) {
                // Nama tekstur dalam beda dari nama file (kasus
                // uppr_diff_012_a_uni berisi jbib_diff_006_a_uni):
                // cocokkan satu-satunya tekstur, warisi nama asli.
                // Kecuali A8 struct PC: shader model merujuk nama
                // masuk (hair_diff_004), jadi nama dipertahankan
                // dan jalur in-place (nama asli) tidak dipakai.
                matched = original.textures[0]
                if (preserveName) {
                    // Nama sama panjang bisa diganti di tempat
                    // (hair_diff_004 vs hair_diff_003); beda panjang
                    // jatuh ke rewrite dengan PagesInfo yang benar.
                    if (tex.name.length != matched.name.length) {
                        inPlacePossible = false
                    }
                } else {
                    tex.name = matched.name
                }
            }
            val target: TexFormat
            val targetWidth: Int
            val targetHeight: Int
            val targetLevels: Int
            when {
                matched != null && isAstc(matched.format) -> {
                    target = matched.format
                    targetWidth = matched.width
                    targetHeight = matched.height
                    targetLevels = matched.levels
                }
                matched != null && matched.format == TexFormat.A8B8G8R8 -> {
                    target = TexFormat.A8B8G8R8
                    targetWidth = tex.width; targetHeight = tex.height
                    targetLevels = tex.levels
                }
                matched != null && matched.format == TexFormat.X8R8G8B8 && !hasAlpha -> {
                    target = TexFormat.X8R8G8B8
                    targetWidth = tex.width; targetHeight = tex.height
                    targetLevels = tex.levels
                }
                matched != null && isAndroidOpaque(matched.format) -> {
                    // ETC/ATC/EAC: belum ada encoder-nya, pertahankan
                    // perilaku lama A8R8G8B8.
                    target = TexFormat.A8R8G8B8
                    targetWidth = tex.width; targetHeight = tex.height
                    targetLevels = tex.levels
                }
                else -> {
                    // Asli sudah terlanjur DXT/A8R8G8B8 dari replace
                    // lama, atau tidak ada padanan nama: ASTC 6x6
                    // (block size yang dipakai port Android GTA V).
                    target = TexFormat.ASTC_6x6
                    targetWidth = tex.width; targetHeight = tex.height
                    targetLevels = tex.levels
                }
            }
            val data = TexCodec.encodeResizedChain(
                target, decoded, tex.width, tex.height,
                targetWidth, targetHeight, targetLevels
            )
            require(
                data.size.toLong() ==
                    target.chainSize(targetWidth, targetHeight, targetLevels)
            ) {
                "Konversi tekstur '${tex.name}' menghasilkan ukuran tidak valid."
            }
            tex.format = target
            tex.formatCode = target.code
            tex.width = targetWidth
            tex.height = targetHeight
            tex.levels = targetLevels
            tex.data = data
            if (matched != null) {
                // Warisi struct + stride asli Android, jangan pakai
                // template PC masuk (vtable/stride PC dan struct
                // 144 vs 176 membuat game crash PageMap overflow).
                tex.template = matched.template.copyOf()
                tex.stride = if (target == matched.format &&
                    targetWidth == matched.width &&
                    targetHeight == matched.height
                ) matched.stride else 0
                val matchedIndex = original.textures.indexOf(matched)
                if (target == matched.format &&
                    targetWidth == matched.width &&
                    targetHeight == matched.height &&
                    targetLevels == matched.levels &&
                    data.size == matched.dataSize &&
                    (!preserveName ||
                        tex.name.length == matched.name.length)
                ) {
                    inPlace[matchedIndex] = data
                    if (preserveName && tex.name != matched.name) {
                        inPlaceRenames[matchedIndex] = tex.name
                    }
                } else {
                    inPlacePossible = false
                }
            } else {
                inPlacePossible = false
            }
            converted++
            if (target.label !in targetFormats) targetFormats.add(target.label)
        }
        if (converted == 0) return null
        // Tekstur masuk yang tidak dikonversi harus identik dengan
        // padanan aslinya agar jalur in-place sah.
        if (inPlacePossible) {
            for (tex in incoming.textures) {
                var matched = originalByName[tex.name.lowercase(Locale.US)]
            if (matched == null && incoming.textures.size == 1 &&
                original.textures.size == 1
            ) {
                // Nama tekstur dalam beda dari nama file (kasus
                // uppr_diff_012_a_uni berisi jbib_diff_006_a_uni):
                // cocokkan satu-satunya tekstur, warisi nama asli.
                matched = original.textures[0]
                tex.name = matched.name
            }
                // Tekstur terkonversi sudah tercatat di inPlace.
                if (matched != null &&
                    original.textures.indexOf(matched) in inPlace
                ) continue
                if (matched == null || matched.format != tex.format ||
                    matched.width != tex.width || matched.height != tex.height ||
                    matched.levels != tex.levels ||
                    !matched.dataEquals(tex)
                ) {
                    inPlacePossible = false
                    break
                }
            }
        }
        // Jalur paling aman: system segment, flags, layout, dan
        // tekstur lain asli dipertahankan byte demi byte; hanya
        // data tekstur terkonversi yang ditimpa di graphics.
        val inPlaceBytes = if (inPlacePossible && inPlace.isNotEmpty()) {
            original.buildInPlaceReplaceAll(inPlace, inPlaceRenames)
        } else null
        if (inPlaceBytes != null) {
            // Verifikasi metadata saja: parse penuh menggandakan
            // graphics segment besar di RAM.
            val reparsedInPlace = YtdFile.summarize(inPlaceBytes)
            require(reparsedInPlace.size == original.textures.size) {
                "Verifikasi konversi .ytd gagal: jumlah tekstur berubah."
            }
            return Result(inPlaceBytes, converted, targetFormats)
        }
        // Fallback rewrite: dictionary template asli dipakai agar
        // header dictionary Android tidak diganti versi PC.
        incoming.dictTemplate = original.dictTemplate.copyOf()
        val bytes = incoming.build()
        // Verifikasi metadata hasil tulis dan tidak ada sisa DXT/ATI,
        // tanpa parse graphics segment lagi.
        val reparsed = YtdFile.summarize(bytes)
        require(reparsed.size == incoming.textures.size) {
            "Verifikasi konversi .ytd gagal: jumlah tekstur berubah."
        }
        val before = incoming.textures.associateBy { it.name.lowercase(Locale.US) }
        for (tex in reparsed) {
            val old = before[tex.name.lowercase(Locale.US)]
            require(old != null && old.width == tex.width &&
                old.height == tex.height && old.levels == tex.levels &&
                old.format == tex.format) {
                "Verifikasi konversi .ytd gagal: tekstur '${tex.name}' berubah."
            }
            require(!needsConvertFormat(tex.format) || tex.depth != 1) {
                "Verifikasi konversi .ytd gagal: tekstur '${tex.name}' masih format PC."
            }
        }
        return Result(bytes, converted, targetFormats)
    }

    /**
     * Konversi satu tekstur sumber PC (DDS DXT/ATI dari editor)
     * menjadi ASTC [target] (block size sama dengan tekstur asli).
     * Dimensi/mip sumber dipertahankan kecuali [sameDims] diberikan.
     */
    fun convertTextureToAstc(
        source: DdsTexture,
        target: TexFormat = TexFormat.ASTC_6x6,
        sameDims: Triple<Int, Int, Int>? = null
    ): DdsTexture? {
        if (!isPcDecodable(source.format) || source.depth != 1) return null
        require(isAstc(target)) { "Target konversi bukan ASTC: ${target.label}" }
        val decoded = TexCodec.decodeMip0(
            source.format, source.width, source.height, source.data
        )
        val width = sameDims?.first ?: source.width
        val height = sameDims?.second ?: source.height
        val levels = sameDims?.third ?: source.levels
        val data = TexCodec.encodeResizedChain(
            target, decoded, source.width, source.height, width, height, levels
        )
        return DdsTexture(target, width, height, source.depth, levels, data)
    }

    /** Jalur lama untuk dictionary ETC/ATC tanpa encoder. */
    fun convertTextureToAndroid(source: DdsTexture): DdsTexture? {
        if (!isPcDecodable(source.format) || source.depth != 1) return null
        val pixels = TexCodec.decodeMip0(
            source.format, source.width, source.height, source.data
        )
        val data = TexCodec.encodeChain(
            TexFormat.A8R8G8B8, source.width, source.height, source.levels, pixels
        )
        return DdsTexture(
            TexFormat.A8R8G8B8, source.width, source.height,
            source.depth, source.levels, data
        )
    }
}

// ---------- Klasifikasi pratinjau replace (v0.7.11) ----------
// Murni logika format agar bisa diuji sintetis di JVM. Kebutuhan
// konversi ditentukan format file masuk; saklar konversi TIDAK
// mengubah kebutuhan itu, hanya membedakan peringatan tampilannya.
// v0.7.11: tidak ada pengecualian pakaian/kendaraan/DXT1; semua
// .ytd PC DXT1/DXT3/DXT5/ATI berkesimpulan HARUS dikonversi.

internal enum class PreviewVerdict {
    MUST_CONVERT,          // .ytd PC, saklar nyala: akan dikonversi
    MUST_CONVERT_SWITCH_OFF, // .ytd PC, saklar mati: tetap HARUS, beri peringatan
    CANNOT_CONVERT,        // BC7 / depth>1 / >256MB / tidak terbaca / tanpa target asli
    ALREADY_ANDROID,       // sudah format Android
    PED_AS_IS,             // v0.7.54: ped utuh, dipasang apa adanya
    PROP_AS_IS,            // v0.7.84: prop PC native pola Shark, apa adanya
    NOT_YTD                // bukan .ytd
}

internal object YtdPreviewClassify {
    const val MAX_PREVIEW_BYTES = 256L * 1024 * 1024

    fun classify(
        isYtd: Boolean,
        fileBytes: Long,
        textures: List<YtdTexture>?, // null = tidak dapat dibaca
        switchOn: Boolean,
        hasOriginalTarget: Boolean = true
    ): PreviewVerdict {
        if (!isYtd) return PreviewVerdict.NOT_YTD
        if (textures == null) return PreviewVerdict.CANNOT_CONVERT
        if (fileBytes > MAX_PREVIEW_BYTES) {
            return PreviewVerdict.CANNOT_CONVERT
        }
        val hasPc = textures.any { YtdConvert.needsConvertTexture(it) }
        val cannot = textures.any {
            it.format == TexFormat.BC7 ||
                (YtdConvert.needsConvertFormat(it.format) && it.depth != 1)
        }
        if (cannot) return PreviewVerdict.CANNOT_CONVERT
        return when {
            // File baru tanpa file asli tujuan: tidak ada metadata
            // Android yang bisa diwarisi, jadi belum bisa dikonversi
            // dengan aman; replace file yang sudah ada.
            hasPc && !hasOriginalTarget -> PreviewVerdict.CANNOT_CONVERT
            hasPc && switchOn -> PreviewVerdict.MUST_CONVERT
            hasPc -> PreviewVerdict.MUST_CONVERT_SWITCH_OFF
            else -> PreviewVerdict.ALREADY_ANDROID
        }
    }

    /** Klasifikasi dari metadata saja (pratinjau hemat RAM). */
    fun classifyInfos(
        isYtd: Boolean,
        fileBytes: Long,
        textures: List<YtdTexInfo>?,
        switchOn: Boolean,
        hasOriginalTarget: Boolean = true
    ): PreviewVerdict {
        if (!isYtd) return PreviewVerdict.NOT_YTD
        if (textures == null) return PreviewVerdict.CANNOT_CONVERT
        if (fileBytes > MAX_PREVIEW_BYTES) {
            return PreviewVerdict.CANNOT_CONVERT
        }
        val hasPc = textures.any { YtdConvert.needsConvertTexture(it) }
        val cannot = textures.any {
            it.format == TexFormat.BC7 ||
                (YtdConvert.needsConvertFormat(it.format) && it.depth != 1)
        }
        if (cannot) return PreviewVerdict.CANNOT_CONVERT
        return when {
            hasPc && !hasOriginalTarget -> PreviewVerdict.CANNOT_CONVERT
            hasPc && switchOn -> PreviewVerdict.MUST_CONVERT
            hasPc -> PreviewVerdict.MUST_CONVERT_SWITCH_OFF
            else -> PreviewVerdict.ALREADY_ANDROID
        }
    }

    fun needsConversion(verdict: PreviewVerdict): Boolean =
        verdict == PreviewVerdict.MUST_CONVERT ||
            verdict == PreviewVerdict.MUST_CONVERT_SWITCH_OFF
    // CANNOT_CONVERT (v0.9.9): model/format belum dikenal,
    // dipasang apa adanya dan tidak dilewati, jadi tidak
    // dihitung sebagai file yang harus dikonversi.
}
