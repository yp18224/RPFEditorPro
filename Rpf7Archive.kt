package com.example.rpfeditor

import android.os.ParcelFileDescriptor
import android.system.Os
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

enum class RpfEntryKind { DIRECTORY, BINARY, RESOURCE }

data class Rpf7Entry(
    val index: Int,
    val name: String,
    val kind: RpfEntryKind,
    var path: String = "",
    val firstChild: Long = 0,
    val childCount: Long = 0,
    val dataOffset: Long = 0,
    val storedSize: Long = 0,
    val uncompressedSize: Long = 0,
    val encrypted: Boolean = false,
    val encryptionType: Long = 0L,
    val systemFlags: Long = 0L,
    val graphicsFlags: Long = 0L,
    val nameOffset: Long = -1L
) {
    val displayPath: String get() = if (path.isEmpty()) name else "$path/$name"
    val isCompressed: Boolean get() = kind == RpfEntryKind.BINARY && storedSize != 0L
}

data class Rpf7Archive(
    val entryCount: Long,
    val nameTableLength: Long,
    val encryptionTag: Long,
    val entries: List<Rpf7Entry>
) {
    companion object {
        private const val MAGIC_RPF7 = 0x52504637L
        private const val ENC_NONE = 0L
        private const val ENC_OPEN = 0x4E45504FL
        private const val ENC_AES = 0x0FFFFFF9L
        private const val ENC_AES_LAUNCHER = 0x0FFFFFF7L
        private const val ENC_NG = 0x0FEFFFFFL
        private const val MAX_ENTRIES = 500_000L
        private const val MAX_NAMES = 64L * 1024L * 1024L
        private const val BLOCK_SIZE = 512L

        // Tidak ada batas ukuran file di sini: file dibaca secara positional
        // (Os.pread) dan hanya header + TOC + tabel nama yang dimuat ke RAM.
        // Data entry tidak pernah dimuat utuh — ekstraksi memakai streaming.
        // fileLength harus ukuran sebenarnya (Long, dari fstat), bukan dari SAF.
        fun parse(pfd: ParcelFileDescriptor, fileLength: Long): Rpf7Archive =
            parseAt(pfd, 0L, fileLength)

        // v1.0.35: baca TOC arsip .rpf yang tersimpan polos di
        // dalam arsip induk langsung di tempatnya (baseOffset =
        // posisi arsip dalam di file induk), tanpa mengekstrak
        // seluruh arsip dalam ke cache dulu. Entry hasil parse
        // offsetnya tetap relatif terhadap awal arsip dalam.
        fun parseAt(
            pfd: ParcelFileDescriptor, baseOffset: Long,
            fileLength: Long
        ): Rpf7Archive {
            require(fileLength >= 16L) { "Header RPF tidak lengkap atau ukuran file tidak valid: $fileLength." }
            val header = readAt(pfd, baseOffset, 16).order(ByteOrder.LITTLE_ENDIAN)
            val magic = u32(header)
            require(magic == MAGIC_RPF7) {
                "Format belum didukung. Parser tahap ini hanya mendukung RPF7 (GTA V Legacy)."
            }
            val count = u32(header)
            val namesField = u32(header)
            val namesLength = namesField and 0x0FFFFFFFL
            val encryption = u32(header)

            require(count in 1..MAX_ENTRIES) { "Jumlah entry tidak wajar: $count" }
            require(namesLength <= MAX_NAMES) { "Tabel nama terlalu besar untuk batas aman prototipe." }

            val tableBytesLong = count * 16L
            val namesOffset = 16L + tableBytesLong
            val dataStart = namesOffset + namesLength
            require(dataStart >= namesOffset && dataStart <= fileLength) {
                "Tabel arsip terpotong atau offset tidak valid."
            }
            require(tableBytesLong <= Int.MAX_VALUE && namesLength <= Int.MAX_VALUE) {
                "Metadata arsip terlalu besar untuk parser tahap ini."
            }

            var tableBytes = readAt(pfd, baseOffset + 16L, tableBytesLong.toInt()).array()
            var names = readAt(pfd, baseOffset + namesOffset, namesLength.toInt()).array()
            if (encryption != ENC_NONE && encryption != ENC_OPEN) {
                // v0.9.31: TOC AES dibuka dengan kunci AES yang
                // diimpor pengguna sendiri (Menu pilihan), sama
                // seperti entry terenkripsi. Tanpa kunci, TOC yang
                // ternyata polos (tanda enkripsi sisa repack port)
                // tetap dibuka bila terbukti valid. NG tidak bisa
                // dibuka tanpa tabel dari memori game; tidak ada
                // kunci game yang dibundel atau diambil aplikasi.
                fun looksValidToc(t: ByteArray, n: ByteArray): Boolean {
                    if (t.size < 16 || n.isEmpty()) return false
                    val second = (t[4].toLong() and 0xFF) or
                        ((t[5].toLong() and 0xFF) shl 8) or
                        ((t[6].toLong() and 0xFF) shl 16) or
                        ((t[7].toLong() and 0xFF) shl 24)
                    if (second != 0x7FFFFF00L) return false
                    var printable = 0
                    for (b in n) {
                        val v = b.toInt() and 0xFF
                        if (v == 0 || v in 32..126) printable++
                    }
                    return printable * 100 / n.size >= 95
                }
                val isAes = encryption == ENC_AES ||
                    encryption == ENC_AES_LAUNCHER
                val key = RpfCrypto.aesKey
                when {
                    isAes && key != null && key.size == 32 -> {
                        val decTable = RpfCrypto.decrypt(tableBytes, key)
                        val decNames = RpfCrypto.decrypt(names, key)
                        require(looksValidToc(decTable, decNames)) {
                            "TOC AES tidak terbuka dengan kunci AES " +
                                "yang diimpor. Kunci tiap port bisa " +
                                "berbeda; periksa kunci dari " +
                                "instalasimu sendiri."
                        }
                        tableBytes = decTable
                        names = decNames
                    }
                    looksValidToc(tableBytes, names) -> {
                        // Tanda enkripsi sisa, isi TOC polos: lanjut.
                    }
                    isAes -> throw IllegalArgumentException(
                        "TOC RPF ini terenkripsi AES. Impor kunci " +
                            "AES dari instalasimu sendiri lewat Menu " +
                            "pilihan, lalu buka lagi. Aplikasi tetap " +
                            "berjalan tanpa kunci untuk RPF OPEN."
                    )
                    else -> throw IllegalArgumentException(
                        "TOC RPF ini terenkripsi NG, yang belum bisa " +
                            "dibuka tanpa tabel dari memori game. " +
                            "Pakai RPF versi OPEN/repack atau file " +
                            ".awc lepasnya. Di Radio Konverter, file " +
                            ".awc yang tersimpan polos di dalam RPF " +
                            "tetap dicari otomatis."
                    )
                }
            }
            val table = ByteBuffer.wrap(tableBytes)
                .order(ByteOrder.LITTLE_ENDIAN)
            val result = ArrayList<Rpf7Entry>(count.toInt())

            for (i in 0 until count.toInt()) {
                val start = table.position()
                val first = u32(table)
                val second = u32(table)
                table.position(start)

                val entry = when {
                    second == 0x7FFFFF00L -> {
                        val nameOffset = first
                        table.position(start + 8)
                        val childIndex = u32(table)
                        val childCount = u32(table)
                        Rpf7Entry(
                            index = i,
                            name = readName(names, nameOffset, allowEmpty = i == 0),
                            kind = RpfEntryKind.DIRECTORY,
                            firstChild = childIndex,
                            childCount = childCount,
                            nameOffset = nameOffset
                        )
                    }
                    (second and 0x80000000L) == 0L -> {
                        val nameOffset = u16(table)
                        val compressedSize = u24(table)
                        val offsetBlocks = u24(table) and 0x7FFFFFL
                        val rawSize = u32(table)
                        // 0 = tidak terenkripsi. Nilai nonzero apa pun (AES, NG,
                        // atau tipe lain dari tool lain) diperlakukan terenkripsi:
                        // payload dipertahankan apa adanya saat rebuild, entry-nya
                        // sendiri tetap tidak bisa di-replace/diedit/diekstrak.
                        val encryptionType = u32(table)
                        val offset = offsetBlocks * BLOCK_SIZE
                        require(offset <= fileLength && offset + (if (compressedSize == 0L) rawSize else compressedSize) <= fileLength) {
                            "Data entry $i berada di luar ukuran arsip."
                        }
                        Rpf7Entry(
                            index = i,
                            name = readName(names, nameOffset),
                            kind = RpfEntryKind.BINARY,
                            dataOffset = offset,
                            storedSize = compressedSize,
                            uncompressedSize = rawSize,
                            encrypted = encryptionType != 0L,
                            encryptionType = encryptionType,
                            nameOffset = nameOffset.toLong()
                        )
                    }
                    else -> {
                        val nameOffset = u16(table)
                        val encodedSize = u24(table)
              val offsetBlocks = u24(table) and 0x7FFFFFL
              val systemFlags = u32(table)
              val graphicsFlags = u32(table)
              val offset = offsetBlocks * BLOCK_SIZE
              require(offset <= fileLength) { "Offset resource entry $i di luar arsip." }
              val resourceSize = if (encodedSize == 0xFFFFFFL) {
                  val h = readAt(pfd, baseOffset + offset, 16).array()
                  (h[7].toLong() and 0xFFL) or
                      ((h[14].toLong() and 0xFFL) shl 8) or
                      ((h[5].toLong() and 0xFFL) shl 16) or
                      ((h[2].toLong() and 0xFFL) shl 24)
              } else encodedSize
              require(encodedSize != 0xFFFFFFL || resourceSize >= 0xFFFFFFL) {
                  "Ukuran tersamar resource entry $i tidak valid."
              }
              require(resourceSize >= 16L && offset + resourceSize <= fileLength) {
                  "Ukuran/data resource entry $i tidak valid atau terpotong."
              }
              Rpf7Entry(
                  index = i,
                  name = readName(names, nameOffset),
                  kind = RpfEntryKind.RESOURCE,
                  dataOffset = offset,
                  storedSize = resourceSize,
                  systemFlags = systemFlags,
                  graphicsFlags = graphicsFlags,
                  encrypted = (systemFlags ushr 28) == 9L || (graphicsFlags ushr 28) == 9L,
                  nameOffset = nameOffset.toLong()
              )
                    }
                }
                result.add(entry)
            }

            // Resolve flat directory ranges iteratively; avoid recursive stack growth.
            require(result[0].kind == RpfEntryKind.DIRECTORY) { "Entry pertama bukan root directory." }
            val visited = BooleanArray(result.size)
            val pending = ArrayDeque<Pair<Int, String>>()
            pending.add(0 to "")
            visited[0] = true
            while (pending.isNotEmpty()) {
                val (dirIndex, directoryPath) = pending.removeLast()
                val dir = result[dirIndex]
                val end = dir.firstChild + dir.childCount
                require(dir.firstChild >= 0 && end >= dir.firstChild && end <= result.size.toLong()) {
                    "Rentang child directory ${dir.name} tidak valid."
                }
                for (childIndex in dir.firstChild until end) {
                    val child = result[childIndex.toInt()]
                    require(!visited[child.index]) { "Struktur direktori berulang atau siklik." }
                    visited[child.index] = true
                    child.path = directoryPath
                    if (child.kind == RpfEntryKind.DIRECTORY) {
                        val childDirectoryPath = if (directoryPath.isEmpty()) child.name
                            else "$directoryPath/${child.name}"
                        pending.add(child.index to childDirectoryPath)
                    }
                }
            }
            return Rpf7Archive(count, namesLength, encryption, result)
        }

        fun extractBinary(
            pfd: ParcelFileDescriptor,
            entry: Rpf7Entry,
            output: OutputStream
        ) {
            require(entry.kind == RpfEntryKind.BINARY) {
                "Ekstraksi tahap ini hanya mendukung binary entry; resource RSC7 belum didukung."
            }
            val storedLength = if (entry.storedSize == 0L) entry.uncompressedSize else entry.storedSize
            require(storedLength >= 0L) { "Ukuran data tidak valid." }
            // mode 0 = apa adanya, 1 = deflate mentah, 2 = zlib.
            // Port repack (mis. data fuzzy) kadang menyimpan XML
            // plaintext tanpa kompresi atau zlib, tetapi flag
            // enkripsi lama masih tertinggal di TOC.
            fun attempt(source: InputStream, target: OutputStream, mode: Int = -1) {
                val m = if (mode >= 0) mode else if (entry.storedSize == 0L) 0 else 1
                val bounded = ExactSizeOutputStream(target, entry.uncompressedSize)
                when (m) {
                    0 -> source.copyTo(bounded, 64 * 1024)
                    else -> InflaterInputStream(source, Inflater(m == 1), 64 * 1024).use { inflater ->
                        inflater.copyTo(bounded, 64 * 1024)
                    }
                }
                bounded.finish()
            }
            fun looksPlainText(): Boolean {
                val n = minOf(storedLength, 512L).toInt()
                if (n <= 0) return false
                val head = readAt(pfd, entry.dataOffset, n).array()
                var printable = 0
                for (b in head) {
                    val v = b.toInt() and 0xFF
                    if (v == 9 || v == 10 || v == 13 || v in 32..126 || v >= 128) printable++
                }
                return printable * 100 / n >= 95
            }
            fun plain() = PositionalSliceInputStream(pfd, entry.dataOffset, storedLength)

            // v1.0.30 (laporan Yudha 2026-12-24): dlclist.xml yang
            // isinya XML biasa masih ditolak terenkripsi di data
            // fuzzy. Perbaikan lama hanya menerima plaintext bila
            // ukurannya persis sama dengan TOC atau inflate-nya
            // persis sebesar uncompressedSize. Repack port bisa
            // menyisakan flag enkripsi DAN ukuran TOC yang basi:
            // XML polos dengan storedSize != uncompressedSize,
            // padding nol di ekor, teks UTF-16, atau deflate/zlib/
            // gzip yang hasil decompress-nya tidak persis sebesar
            // TOC. Percobaan longgar di bawah hanya menerima hasil
            // yang terbukti dari isinya sendiri (seluruhnya teks,
            // atau stream kompresi selesai bersih dan hasilnya
            // teks / ukurannya dekat TOC), jadi ciphertext AES/NG
            // sungguhan tetap ditolak seperti sebelumnya.
            fun isTextBytes(bytes: ByteArray): Boolean {
                if (bytes.isEmpty()) return false
                var start = 0
                if (bytes.size >= 3 &&
                    bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() &&
                    bytes[2] == 0xBF.toByte()
                ) start = 3
                val utf16Bom = bytes.size >= 2 &&
                    ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) ||
                        (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()))
                if (utf16Bom) start = 2
                val remaining = bytes.size - start
                if (remaining <= 0) return false
                // UTF-16LE/BE: separuh byte-nya nol di posisi yang
                // tetap, separuhnya lagi karakter terbaca.
                if (remaining >= 4) {
                    val pairs = remaining / 2
                    var leZero = 0; var leText = 0
                    var beZero = 0; var beText = 0
                    for (i in 0 until pairs) {
                        val a = bytes[start + i * 2].toInt() and 0xFF
                        val b = bytes[start + i * 2 + 1].toInt() and 0xFF
                        if (b == 0) leZero++
                        if (a == 9 || a == 10 || a == 13 || a in 32..126) leText++
                        if (a == 0) beZero++
                        if (b == 9 || b == 10 || b == 13 || b in 32..126) beText++
                    }
                    if ((leZero * 100 / pairs >= 90 && leText * 100 / pairs >= 90) ||
                        (beZero * 100 / pairs >= 90 && beText * 100 / pairs >= 90)
                    ) return true
                    if (utf16Bom) return false
                }
                var printable = 0
                for (i in start until bytes.size) {
                    val v = bytes[i].toInt() and 0xFF
                    if (v == 0) return false
                    if (v == 9 || v == 10 || v == 13 || v in 32..126 || v >= 128) printable++
                }
                return printable * 100 / remaining >= 95
            }

            fun tryPlainFuzzy(target: OutputStream): Boolean {
                val cap = 32L * 1024L * 1024L
                val fileLength = try {
                    Os.fstat(pfd.fileDescriptor).st_size
                } catch (_: Throwable) { -1L }
                val remaining = if (fileLength > entry.dataOffset)
                    fileLength - entry.dataOffset else -1L
                fun readSlice(length: Long): ByteArray? {
                    if (length <= 0L || length > cap) return null
                    if (remaining >= 0L && length > remaining) return null
                    return try {
                        readAt(pfd, entry.dataOffset, length.toInt()).array()
                    } catch (_: Throwable) { null }
                }
                fun trimmed(bytes: ByteArray): ByteArray {
                    var end = bytes.size
                    while (end > 0 && bytes[end - 1].toInt() == 0) end--
                    var begin = 0
                    // Padding nol/spasi di kepala sebelum XML.
                    while (begin < end && begin <= 512 &&
                        (bytes[begin].toInt() == 0 ||
                            bytes[begin] == ' '.code.toByte() ||
                            bytes[begin] == '\t'.code.toByte() ||
                            bytes[begin] == '\r'.code.toByte() ||
                            bytes[begin] == '\n'.code.toByte())
                    ) begin++
                    if (begin > 512) begin = 0
                    return bytes.copyOfRange(begin, end)
                }
                fun endsAsXml(bytes: ByteArray): Boolean {
                    var end = bytes.size
                    while (end > 0) {
                        val v = bytes[end - 1].toInt() and 0xFF
                        if (v == 0 || v == 9 || v == 10 || v == 13 || v == 32) end--
                        else break
                    }
                    if (end <= 0) return false
                    if (bytes[end - 1] == '>'.code.toByte()) return true
                    // UTF-16: '>' diikuti/didahului byte nol.
                    return end >= 2 &&
                        ((bytes[end - 2] == '>'.code.toByte() &&
                            bytes[end - 1].toInt() == 0) ||
                            (bytes[end - 1] == '>'.code.toByte() &&
                                bytes[end - 2].toInt() == 0))
                }

                // 1) XML/teks polos, ukuran TOC mana pun yang basi.
                val candidateLengths = linkedSetOf(
                    entry.uncompressedSize, storedLength, entry.storedSize
                )
                val textCandidates = ArrayList<ByteArray>()
                for (length in candidateLengths) {
                    val raw = readSlice(length) ?: continue
                    val body = trimmed(raw)
                    if (body.isNotEmpty() && isTextBytes(body)) {
                        textCandidates.add(body)
                    }
                }
                if (textCandidates.isNotEmpty()) {
                    val complete = textCandidates.filter { endsAsXml(it) }
                    val chosen = when {
                        complete.isNotEmpty() ->
                            complete.maxByOrNull { it.size }!!
                        // Belum ada yang berakhir sebagai XML utuh:
                        // mungkin kedua ukuran TOC lebih kecil dari
                        // isi sebenarnya. Baca lebih jauh dan ambil
                        // awalan teksnya sampai padding/biner entry
                        // berikutnya, bila berakhir sebagai XML.
                        else -> {
                            val base = maxOf(
                                entry.uncompressedSize, storedLength
                            )
                            val extended = readSlice(
                                minOf(cap, base + 1024L * 1024L)
                            )
                            var found: ByteArray? = null
                            if (extended != null) {
                                var end = 0
                                while (end < extended.size) {
                                    val v = extended[end].toInt() and 0xFF
                                    if (v == 0) break
                                    if (!(v == 9 || v == 10 || v == 13 ||
                                            v in 32..126 || v >= 128)
                                    ) break
                                    end++
                                }
                                val body = trimmed(
                                    extended.copyOfRange(0, end)
                                )
                                if (body.size > (textCandidates
                                        .maxOfOrNull { it.size } ?: 0) &&
                                    isTextBytes(body) && endsAsXml(body)
                                ) found = body
                            }
                            found ?: textCandidates.maxByOrNull { it.size }!!
                        }
                    }
                    target.write(chosen)
                    target.flush()
                    return true
                }

                // Kedua ukuran TOC kosong/basi kecil, tetapi di
                // offset-nya langsung XML polos: ambil awalan
                // teksnya bila berakhir sebagai XML utuh.
                if (textCandidates.isEmpty()) {
                    val base = maxOf(entry.uncompressedSize, storedLength)
                    val probe = readSlice(minOf(cap, base + 1024L * 1024L))
                    if (probe != null) {
                        var end = 0
                        while (end < probe.size) {
                            val v = probe[end].toInt() and 0xFF
                            if (v == 0) break
                            if (!(v == 9 || v == 10 || v == 13 ||
                                    v in 32..126 || v >= 128)
                            ) break
                            end++
                        }
                        val body = trimmed(probe.copyOfRange(0, end))
                        if (body.size >= 32 && body.size > base &&
                            isTextBytes(body) && endsAsXml(body) &&
                            body.any { it == '<'.code.toByte() }
                        ) {
                            target.write(body)
                            target.flush()
                            return true
                        }
                    }
                }

                // 2) Deflate mentah / zlib / gzip polos yang hasil
                // decompress-nya tidak persis sebesar TOC.
                fun inflateTolerant(
                    input: ByteArray, mode: Int
                ): ByteArray? {
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(64 * 1024)
                    try {
                        if (mode == 3) {
                            java.util.zip.GZIPInputStream(
                                java.io.ByteArrayInputStream(input)
                            ).use { gzip ->
                                while (true) {
                                    val n = gzip.read(buffer)
                                    if (n < 0) break
                                    if (out.size() + n > cap) return null
                                    out.write(buffer, 0, n)
                                }
                            }
                        } else {
                            val inflater = Inflater(mode == 1)
                            try {
                                inflater.setInput(input)
                                while (!inflater.finished()) {
                                    val n = inflater.inflate(buffer)
                                    if (n > 0) {
                                        if (out.size() + n > cap) return null
                                        out.write(buffer, 0, n)
                                    } else if (inflater.needsInput() ||
                                        inflater.needsDictionary()
                                    ) {
                                        return null
                                    }
                                }
                            } finally {
                                inflater.end()
                            }
                        }
                    } catch (_: Throwable) {
                        return null
                    }
                    val body = out.toByteArray()
                    if (body.isEmpty()) return null
                    val uncompressed = entry.uncompressedSize
                    val sizeClose = uncompressed <= 0L ||
                        kotlin.math.abs(body.size.toLong() - uncompressed) <=
                        maxOf(4096L, uncompressed / 20L)
                    val magicOk = body.size >= 4 &&
                        ((body[0] == 'R'.code.toByte() &&
                            body[1] == 'P'.code.toByte()) ||
                            (body[0] == 'R'.code.toByte() &&
                                body[1] == 'S'.code.toByte()))
                    return if (isTextBytes(trimmed(body)) || sizeClose || magicOk) {
                        body
                    } else null
                }
                val inputLengths = linkedSetOf(
                    storedLength,
                    minOf(
                        cap,
                        maxOf(storedLength, entry.uncompressedSize) + 4096L
                    )
                )
                for (length in inputLengths) {
                    val input = readSlice(length) ?: continue
                    for (mode in intArrayOf(1, 2, 3)) {
                        val body = inflateTolerant(input, mode) ?: continue
                        target.write(body)
                        target.flush()
                        return true
                    }
                }
                return false
            }

            if (!entry.encrypted) {
                attempt(plain(), output)
                return
            }
            // Entry terenkripsi. Urutan percobaan:
            // 1) Bila kunci AES pengguna tersedia: dekripsi AES-256 ECB
            //    lalu inflate (format terdokumentasi CodeWalker).
            // 2) Bila tidak ada kunci dan data terkompresi: coba baca
            //    apa adanya. Arsip OPEN hasil repack port kadang masih
            //    membawa flag enkripsi lama padahal datanya sudah
            //    plaintext deflate; inflate yang berhasil persis
            //    sebesar ukuran TOC membuktikannya.
            // Enkripsi NG tidak didukung: tabelnya hanya ada di memori
            // game yang berjalan dan tidak dibundel di aplikasi.
            // Data terkompresi: validasi plaintext dulu (flag lama di
            // arsip OPEN), karena inflate yang persis sebesar ukuran
            // TOC adalah bukti kuat datanya memang plaintext. Ini juga
            // menjaga entry plaintext tetap terbaca walau kunci AES
            // sudah diimpor.
            val sink = object : OutputStream() {
                override fun write(b: Int) {}
                override fun write(b: ByteArray, off: Int, len: Int) {}
            }
            // Tanpa kompresi: hanya diterima bila awal datanya
            // terbukti teks biasa (XML dlclist dsb.), bukan
            // ciphertext yang kebetulan ukurannya sama.
            if (entry.storedSize == 0L && looksPlainText()) {
                attempt(plain(), output, 0)
                return
            }
            if (entry.storedSize != 0L) {
                for (mode in intArrayOf(1, 2)) {
                    val plainOk = try { attempt(plain(), sink, mode); true } catch (_: Exception) { false }
                    if (plainOk) {
                        attempt(plain(), output, mode)
                        return
                    }
                }
                // Tersimpan apa adanya walau kolom ukuran
                // terkompresi terisi: diterima hanya bila
                // ukurannya persis dan awalnya teks biasa.
                if (storedLength == entry.uncompressedSize && looksPlainText()) {
                    attempt(plain(), output, 0)
                    return
                }
            }
            // v1.0.30: isi polos dengan ukuran TOC basi (dlclist.xml
            // data fuzzy). Divalidasi dari isinya, lihat tryPlainFuzzy.
            if (tryPlainFuzzy(output)) return
            val key = RpfCrypto.aesKey
            if (key != null && key.size == 32) {
                try {
                    val mode = if (entry.storedSize == 0L) 0 else 1
                    val ok = try {
                        attempt(RpfCrypto.DecryptingInputStream(plain(), key, storedLength), sink, mode); true
                    } catch (_: Exception) { false }
                    if (ok) {
                        attempt(RpfCrypto.DecryptingInputStream(plain(), key, storedLength), output, mode)
                    } else if (entry.storedSize != 0L) {
                        attempt(RpfCrypto.DecryptingInputStream(plain(), key, storedLength), output, 2)
                    } else throw IllegalArgumentException("dekripsi tidak menghasilkan data valid")
                    return
                } catch (e: Exception) {
                    throw IllegalArgumentException(
                        "Entry terenkripsi tidak dapat dibuka dengan kunci AES yang diimpor. " +
                        "Mungkin enkripsinya NG, yang belum didukung. (" +
                        (e.message ?: e.javaClass.simpleName) + ")")
                }
            }
            throw IllegalArgumentException(
                "Entry ini terenkripsi. Impor kunci AES RPF dari instalasimu sendiri " +
                "lewat Menu pilihan untuk membukanya. Enkripsi NG belum didukung.")
        }

        /**
         * Ekstrak resource RSC7 (.ydd/.ytd/.ymt/.yft dll): salin persis
         * storedSize byte dari dataOffset, tanpa deflate/inflate.
         * Resource sudah membawa kompresi internal RSC7.
         */
        fun extractResource(
            pfd: ParcelFileDescriptor,
            entry: Rpf7Entry,
            output: OutputStream,
            fileLength: Long = -1L
        ) {
            require(entry.kind == RpfEntryKind.RESOURCE) {
                "Entry ini bukan resource RSC7."
            }
            require(!entry.encrypted) {
                "Resource terenkripsi. Dekripsi AES/NG belum tersedia pada tahap ini."
            }
            require(entry.storedSize >= 16L) {
                "Ukuran resource tidak valid: ${entry.storedSize} byte."
            }
            require(entry.dataOffset >= 0L) { "Offset resource tidak valid." }
            val knownLength = if (fileLength > 0L) fileLength else try {
                Os.fstat(pfd.fileDescriptor).st_size
            } catch (_: Throwable) { -1L }
            if (knownLength > 0L) {
                require(entry.dataOffset <= knownLength &&
                    entry.dataOffset + entry.storedSize <= knownLength) {
                    "Data resource berada di luar ukuran arsip."
                }
            }
            val bounded = ExactSizeOutputStream(output, entry.storedSize)
            // v0.7.49: resource asli patchday (mis.
            // s_f_y_stripper_01/02.ydd di patchday4ng.rpf)
            // tersimpan dengan 16 byte header tersamar: magic
            // RSC7 tidak ada, tetapi payload deflate mulai tepat
            // di offset +16 dan flags segment ada di TOC.
            // Ekstrak apa adanya membuat file asli tidak dapat
            // dibaca sebagai template konversi .ydd (parse RSC7
            // gagal di magic), sehingga hasil konversi memakai
            // vtable build lama dan game crash Invalid fixup
            // (uji v0.7.47/v0.7.48 identik byte-per-byte).
            // Header dibangun ulang dari TOC bila magic tidak
            // cocok, sama seperti resource besar di bawah.
            val storedHeader = readAt(pfd, entry.dataOffset, 16).array()
            val magicOk = storedHeader[0] == 0x52.toByte() &&
                storedHeader[1] == 0x53.toByte() &&
                storedHeader[2] == 0x43.toByte() &&
                storedHeader[3] == 0x37.toByte()
            if (entry.storedSize >= 0xFFFFFFL || !magicOk) {
                // Header tersimpan membawa ukuran tersamar di byte
                // [7],[14],[5],[2], dan byte sisanya pada arsip buatan
                // tool lain bisa nol atau sampah (mis. skyline.ytd:
                // versi terbaca 9502912). Jangan percaya byte
                // tersimpan: bangun ulang seluruh header 16 byte dari
                // TOC seperti CodeWalker. Versi resource tersimpan di
                // nibble atas kedua flags.
                val version = ((entry.systemFlags ushr 28) shl 4) or
                    (entry.graphicsFlags ushr 28)
                val header = ByteArray(16)
                header[0] = 0x52; header[1] = 0x53; header[2] = 0x43; header[3] = 0x37
                for (i in 0 until 4) {
                    header[4 + i] = ((version shr (8 * i)) and 0xFF).toByte()
                    header[8 + i] = ((entry.systemFlags shr (8 * i)) and 0xFF).toByte()
                    header[12 + i] = ((entry.graphicsFlags shr (8 * i)) and 0xFF).toByte()
                }
                bounded.write(header)
                val rest = PositionalSliceInputStream(
                    pfd, entry.dataOffset + 16, entry.storedSize - 16)
                rest.copyTo(bounded, 256 * 1024)
            } else {
                val raw = PositionalSliceInputStream(pfd, entry.dataOffset, entry.storedSize)
                raw.copyTo(bounded, 256 * 1024)
            }
            bounded.finish()
        }

        /** Ekstrak entry apa pun yang didukung: binary atau resource. */
        fun extractEntry(
            pfd: ParcelFileDescriptor,
            entry: Rpf7Entry,
            output: OutputStream,
            fileLength: Long = -1L
        ) {
            when (entry.kind) {
                RpfEntryKind.BINARY -> extractBinary(pfd, entry, output)
                RpfEntryKind.RESOURCE -> extractResource(pfd, entry, output, fileLength)
                RpfEntryKind.DIRECTORY ->
                    throw IllegalArgumentException("Folder tidak dapat diekstrak sebagai file.")
            }
        }

        private fun readName(names: ByteArray, offset: Long, allowEmpty: Boolean = false): String {
            require(offset >= 0 && offset < names.size.toLong()) { "Name offset di luar tabel nama." }
            val start = offset.toInt()
            var end = start
            while (end < names.size && names[end].toInt() != 0) end++
            if (end == start) {
                require(allowEmpty) { "Nama entry kosong atau tidak valid." }
                return ""
            }
            return String(names, start, end - start, Charsets.UTF_8).take(512)
        }

        private fun readAt(pfd: ParcelFileDescriptor, offset: Long, length: Int): ByteBuffer {
            require(offset >= 0 && length >= 0) { "Rentang baca tidak valid." }
            val bytes = ByteArray(length)
            val buffer = ByteBuffer.wrap(bytes)
            var pos = offset
            while (buffer.hasRemaining()) {
                val n = Os.pread(pfd.fileDescriptor, buffer, pos)
                if (n <= 0) throw IllegalArgumentException("File terpotong saat membaca metadata.")
                pos += n.toLong()
            }
            return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        }

        private fun u16(b: ByteBuffer): Long = b.short.toLong() and 0xFFFFL
        private fun u24(b: ByteBuffer): Long {
            val a = b.get().toLong() and 0xFFL
            val c = b.get().toLong() and 0xFFL
            val d = b.get().toLong() and 0xFFL
            return a or (c shl 8) or (d shl 16)
        }
        private fun u32(b: ByteBuffer): Long = b.int.toLong() and 0xFFFFFFFFL
    }
}

private class PositionalSliceInputStream(
    private val pfd: ParcelFileDescriptor,
    private val start: Long,
    private val length: Long
) : InputStream() {
    private var position = 0L

    override fun read(): Int {
        val one = ByteArray(1)
        val n = read(one, 0, 1)
        return if (n < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
        if (position >= length) return -1
        if (count == 0) return 0
        val amount = minOf(count.toLong(), length - position).toInt()
        val bb = ByteBuffer.wrap(buffer, offset, amount)
        val n = Os.pread(pfd.fileDescriptor, bb, start + position)
        if (n <= 0) return -1
        position += n.toLong()
        return n
    }
}


private class ExactSizeOutputStream(
    private val target: OutputStream,
    private val expectedBytes: Long
) : OutputStream() {
    private var written = 0L

    override fun write(value: Int) {
        require(written < expectedBytes) { "Data hasil dekompresi melebihi ukuran pada TOC." }
        target.write(value)
        written++
    }

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        require(length >= 0 && written + length <= expectedBytes) {
            "Data hasil dekompresi melebihi ukuran pada TOC."
        }
        target.write(buffer, offset, length)
        written += length
    }

    override fun flush() = target.flush()

    override fun close() = target.flush()

    fun finish() {
        require(written == expectedBytes) {
            "Ukuran hasil ekstraksi tidak cocok: $written dari $expectedBytes byte."
        }
        target.flush()
    }
}
