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
        fun parse(pfd: ParcelFileDescriptor, fileLength: Long): Rpf7Archive {
            require(fileLength >= 16L) { "Header RPF tidak lengkap atau ukuran file tidak valid: $fileLength." }
            val header = readAt(pfd, 0L, 16).order(ByteOrder.LITTLE_ENDIAN)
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

            var tableBytes = readAt(pfd, 16L, tableBytesLong.toInt()).array()
            var names = readAt(pfd, namesOffset, namesLength.toInt()).array()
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
                  val h = readAt(pfd, offset, 16).array()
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
