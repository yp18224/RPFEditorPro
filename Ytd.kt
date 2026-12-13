package com.example.rpfeditor

import java.io.ByteArrayOutputStream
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

internal class BinReader(val bytes: ByteArray) {
    fun u8(off: Int): Int = bytes[off].toInt() and 0xFF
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
        while (end < limit && bytes[end].toInt() != 0) end++
        require(end < limit) { "String tidak diakhiri NUL." }
        return String(bytes, off, end - off, Charsets.UTF_8)
    }
}

// ---------- RSC7 ----------

internal object Rsc7 {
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
        val body = bytes.copyOfRange(16, bytes.size)
        val inflated = inflateRaw(body, total.toInt())
        val payload = when {
            inflated != null -> inflated
            body.size.toLong() == total -> body
            else -> throw IllegalArgumentException(
                "Isi RSC7 tidak dapat di-decompress (deflate rusak atau varian tidak dikenal)."
            )
        }
        return Parts(
            version, systemFlags, graphicsFlags,
            payload.copyOfRange(0, systemSize.toInt()),
            payload.copyOfRange(systemSize.toInt(), total.toInt())
        )
    }

    private fun inflateRaw(body: ByteArray, expected: Int): ByteArray? {
        if (expected == 0) return ByteArray(0)
        val inflater = Inflater(true)
        return try {
            inflater.setInput(body)
            val out = ByteArray(expected)
            var done = 0
            while (done < expected) {
                val n = inflater.inflate(out, done, expected - done)
                if (n == 0) {
                    if (inflater.finished() || inflater.needsInput() ||
                        inflater.needsDictionary()
                    ) break
                } else done += n
            }
            if (done == expected) out else null
        } catch (_: Throwable) {
            null
        } finally {
            inflater.end()
        }
    }

    fun deflateRaw(data: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        return try {
            deflater.setInput(data)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(256 * 1024)
            while (!deflater.finished()) {
                val n = deflater.deflate(buffer)
                if (n > 0) out.write(buffer, 0, n)
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    // Page packing: ukuran page = base * mult, base = 0x200 << shift,
    // mult di [256,128,64,32,16,8,4,2,1] dengan jumlah page per mult
    // dibatasi lebar field flags. Blok tidak melintasi batas page.
    // Page diurutkan terbesar dulu di dalam segment (seperti urutan
    // yang diturunkan game dari flags), jadi blok root harus berada
    // di page terbesar agar tetap di offset 0.
    fun packSection(blocks: List<ByteArray>, rootFirst: Boolean = true): PackedSection {
        val offsets = IntArray(blocks.size) { -1 }
        if (blocks.isEmpty() || blocks.all { it.isEmpty() }) {
            return PackedSection(ByteArray(0), offsets, 0)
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
        blocks: List<ByteArray>, basePage: Int, shift: Int, rootFirst: Boolean
    ): PackedSection? {
        val mults = intArrayOf(256, 128, 64, 32, 16, 8, 4, 2, 1)
        val caps = intArrayOf(1, 3, 15, 63, 127, 1, 1, 1, 1)
        val flagShifts = intArrayOf(4, 5, 7, 11, 17, 24, 25, 26, 27)
        val counts = IntArray(mults.size)
        val pages = mutableListOf<Page>()
        fun smallestMultIndex(need: Int): Int {
            for (i in mults.indices.reversed()) {
                if (basePage * mults[i] >= need) return i
            }
            return -1
        }
        fun newPage(multIndex: Int): Page? {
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
        if (rootFirst && blocks.isNotEmpty() && blocks[0].isNotEmpty()) {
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
        if (rootFirst && blocks.isNotEmpty() && blocks[0].isNotEmpty() && offsets[0] != 0) {
            return null
        }
        val bytes = ByteArray(cursor)
        for (i in blocks.indices) {
            if (offsets[i] >= 0 && blocks[i].isNotEmpty()) {
                blocks[i].copyInto(bytes, offsets[i])
            }
        }
        var flags = shift
        for (i in mults.indices) {
            flags = flags or (counts[i] shl flagShifts[i])
        }
        if (sizeFromFlags(flags) != cursor.toLong()) return null
        return PackedSection(bytes, offsets, flags)
    }

    fun buildFromSections(
        version: Int, system: PackedSection, graphics: PackedSection
    ): ByteArray {
        val systemFlags = system.flagsNoVersion or ((version ushr 4 and 0xF) shl 28)
        val graphicsFlags = graphics.flagsNoVersion or ((version and 0xF) shl 28)
        val payload = system.bytes + graphics.bytes
        val compressed = deflateRaw(payload)
        val out = ByteArray(16 + compressed.size)
        val w = BinWriter(out)
        w.u32(0, MAGIC)
        w.u32(4, version)
        w.u32(8, systemFlags)
        w.u32(12, graphicsFlags)
        compressed.copyInto(out, 16)
        return out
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
    val isBlock: Boolean get() = blockBytes > 0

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
            else -> byCode[code]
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
    var data: ByteArray,
    val template: ByteArray, // struct grcTexture 144 byte asli/default
    var formatCode: Int = format.code // kode format persis di file asli
) {
    val hash: Int get() = joaatHash(name)
}

internal class YtdFile(
    val version: Int,
    private val dictTemplate: ByteArray,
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
            sysBlocks.add(tex.template.copyOf(144))
            nameBlockIndex[i] = sysBlocks.size
            sysBlocks.add(tex.name.toByteArray(Charsets.UTF_8) + byteArrayOf(0))
        }
        val gfxBlocks = sorted.map { it.data }
        val sys = Rsc7.packSection(sysBlocks, rootFirst = true)
        val gfx = if (gfxBlocks.isEmpty() || gfxBlocks.all { it.isEmpty() }) {
            Rsc7.PackedSection(ByteArray(0), IntArray(count) { -1 }, 0)
        } else {
            Rsc7.packSection(gfxBlocks, rootFirst = false)
        }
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
            val stride = tex.format.stride(tex.width)
            require(stride <= 0xFFFF) {
                "Tekstur '${tex.name}' terlalu lebar untuk stride .ytd."
            }
            sw.u16(off + 0x56, stride)
            sw.u32(off + 0x58, tex.formatCode)
            sw.u8(off + 0x5D, tex.levels)
            sw.u64(off + 0x70, Rsc7.GRAPHICS_BASE + max(0, gfx.offsets[i]))
        }
        return Rsc7.buildFromSections(version, sys, gfx)
    }

    /**
     * Jalur paling aman untuk replace seukuran: segment asli disalin
     * persis, hanya data tekstur itu yang ditimpa di tempat, flags
     * asli dipertahankan. Mengembalikan null bila tidak seukuran.
     */
    fun buildInPlaceReplace(index: Int, newData: ByteArray): ByteArray? {
        if (index !in textures.indices) return null
        val offset = originalDataOffsets.getOrNull(index) ?: return null
        if (offset < 0 || newData.size != textures[index].data.size) return null
        if (offset + newData.size > originalGraphics.size) return null
        val graphics = originalGraphics.copyOf()
        newData.copyInto(graphics, offset)
        val payload = originalSystem + graphics
        val compressed = Rsc7.deflateRaw(payload)
        val out = ByteArray(16 + compressed.size)
        val w = BinWriter(out)
        w.u32(0, Rsc7.MAGIC)
        w.u32(4, version)
        w.u32(8, originalSystemFlags)
        w.u32(12, originalGraphicsFlags)
        compressed.copyInto(out, 16)
        return out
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

        fun parse(bytes: ByteArray): YtdFile {
            val parts = Rsc7.parse(bytes)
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
                for (i in 0 until textureCount) {
                    val structOff = systemOffset(r.u64(ptrOff + i * 8), "tekstur $i")
                    require(structOff + 144 <= system.size) {
                        "Struct tekstur $i melewati system segment."
                    }
                    val nameOff = systemOffset(r.u64(structOff + 0x28), "nama tekstur $i")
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
                            graphics.copyOfRange(
                                dataOffset.toInt(), (dataOffset + dataSize).toInt()
                            ),
                            system.copyOfRange(structOff, structOff + 144),
                            formatCode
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
    }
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
        val out = ByteArray(headerSize + tex.data.size)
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
        tex.data.copyInto(out, headerSize)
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
    fun canDecode(format: TexFormat): Boolean = !format.opaqueBlock &&
        format != TexFormat.G16R16 && format != TexFormat.A16B16G16R16 &&
        format != TexFormat.L16

    fun canEncode(format: TexFormat): Boolean = canDecode(format)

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
        val slice = data.copyOfRange(offset.toInt(), offset.toInt() + size)
        return Triple(w, h, decodeMip0(format, w, h, slice))
    }

    /** Decode mip0. Mengembalikan piksel ARGB width*height. */
    fun decodeMip0(
        format: TexFormat, width: Int, height: Int, data: ByteArray
    ): IntArray {
        require(canDecode(format)) {
            "Pratinjau format ${format.label} belum didukung."
        }
        val pixels = IntArray(width * height)
        val r = BinReader(data)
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
        val out = ByteArrayOutputStream()
        var w = width
        var h = height
        var current = pixels
        repeat(levels) {
            out.write(encodeLevel(format, w, h, current))
            if (w > 1 || h > 1) {
                val nw = max(1, w / 2)
                val nh = max(1, h / 2)
                current = downsample(current, w, h, nw, nh)
                w = nw
                h = nh
            }
        }
        return out.toByteArray()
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

    private fun encodeLevel(
        format: TexFormat, width: Int, height: Int, pixels: IntArray
    ): ByteArray {
        if (!format.isBlock) {
            val out = ByteArray(format.levelSize(width, height).toInt())
            val w = BinWriter(out)
            for (i in 0 until width * height) {
                val p = pixels[i]
                val a = p ushr 24
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                when (format) {
                    TexFormat.A8R8G8B8, TexFormat.X8R8G8B8 -> {
                        out[i * 4] = b.toByte(); out[i * 4 + 1] = g.toByte()
                        out[i * 4 + 2] = r.toByte(); out[i * 4 + 3] = a.toByte()
                    }
                    TexFormat.A8B8G8R8 -> {
                        out[i * 4] = r.toByte(); out[i * 4 + 1] = g.toByte()
                        out[i * 4 + 2] = b.toByte(); out[i * 4 + 3] = a.toByte()
                    }
                    TexFormat.A1R5G5B5 -> w.u16(
                        i * 2,
                        (if (a >= 128) 0x8000 else 0) or
                            ((r ushr 3) shl 10) or ((g ushr 3) shl 5) or (b ushr 3)
                    )
                    TexFormat.R5G6B5 -> w.u16(
                        i * 2, ((r ushr 3) shl 11) or ((g ushr 2) shl 5) or (b ushr 3)
                    )
                    TexFormat.A4R4G4B4 -> w.u16(
                        i * 2,
                        ((a ushr 4) shl 12) or ((r ushr 4) shl 8) or
                            ((g ushr 4) shl 4) or (b ushr 4)
                    )
                    TexFormat.A8 -> out[i] = a.toByte()
                    TexFormat.L8 -> out[i] =
                        ((r * 299 + g * 587 + b * 114) / 1000).toByte()
                    TexFormat.A8L8 -> {
                        out[i * 2] = ((r * 299 + g * 587 + b * 114) / 1000).toByte()
                        out[i * 2 + 1] = a.toByte()
                    }
                    else -> throw IllegalArgumentException(
                        "Encode format ${format.label} belum didukung."
                    )
                }
            }
            return out
        }
        val blocksX = (width + 3) / 4
        val blocksY = (height + 3) / 4
        val out = ByteArray(blocksX * blocksY * format.blockBytes)
        val w = BinWriter(out)
        for (by in 0 until blocksY) {
            for (bx in 0 until blocksX) {
                val block = IntArray(16)
                for (i in 0 until 16) {
                    val x = min(width - 1, bx * 4 + i % 4)
                    val y = min(height - 1, by * 4 + i / 4)
                    block[i] = pixels[y * width + x]
                }
                val off = (by * blocksX + bx) * format.blockBytes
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
        return out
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
