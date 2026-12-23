package com.example.rpfeditor

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * v0.9.25: pasang mod langsung dari zip/rar, daftar mod
 * terpasang + cadangan file asli untuk hapus mod kembali
 * asli, dan pembantu cari tekstur (warna/nama bagian).
 * File ini murni java.io supaya bisa diuji di luar Android.
 */
internal object ModArchive {
    val ownerMark: String = "RPF Editor Pro - Yudha Pratama"

    data class Extracted(val file: File, val name: String)
    data class Result(
        val files: List<Extracted>,
        val skipped: List<String>,
        val kind: String
    )

    private val modExtensions = setOf(
        "ydd", "ytd", "ymt", "yft", "rpf", "xml", "meta",
        "dat", "ini", "cfg", "dds", "png", "jpg", "jpeg"
    )
    private const val MAX_FILES = 2000
    private const val MAX_TOTAL = 2_147_483_648L
    private const val MAX_ONE = 1_073_741_824L

    private fun baseName(path: String): String =
        path.replace('\\', '/').substringAfterLast('/').trim()

    private fun wanted(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return ext in modExtensions
    }

    private fun safeCacheFile(dir: File, name: String): File {
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "file" }
        return File(dir, "modzip_${System.nanoTime()}_$safe")
    }

    private fun writeCapped(input: InputStream, out: File, cap: Long): Long {
        var total = 0L
        val buf = ByteArray(1024 * 1024)
        out.outputStream().buffered(1024 * 1024).use { sink ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                require(total <= cap) { "File di dalam arsip terlalu besar." }
                sink.write(buf, 0, n)
            }
        }
        return total
    }

    /** Deteksi zip/rar dari magic, lalu ekstrak file mod-nya. */
    fun extract(source: File, cacheDir: File): Result {
        val magic = ByteArray(8)
        val read = FileInputStream(source).use { input ->
            var total = 0
            while (total < magic.size) {
                val n = input.read(magic, total, magic.size - total)
                if (n < 0) break
                total += n
            }
            total
        }
        val isZip = read >= 4 && magic[0] == 'P'.code.toByte() &&
            magic[1] == 'K'.code.toByte()
        val isRar = read >= 7 && magic[0] == 0x52.toByte() &&
            magic[1] == 0x61.toByte() && magic[2] == 0x72.toByte() &&
            magic[3] == 0x21.toByte() && magic[4] == 0x1A.toByte() &&
            magic[5] == 0x07.toByte()
        return when {
            isZip -> extractZip(source, cacheDir, depth = 0)
            isRar -> extractRar(source, cacheDir)
            else -> throw IllegalArgumentException(
                "File ini bukan zip/rar. Pilih file mod .zip atau .rar."
            )
        }
    }

    private fun extractZip(source: File, cacheDir: File, depth: Int): Result {
        val files = mutableListOf<Extracted>()
        val skipped = mutableListOf<String>()
        var totalBytes = 0L
        ZipInputStream(FileInputStream(source).buffered(1024 * 1024)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = baseName(entry.name)
                if (entry.isDirectory || name.isBlank() ||
                    name.startsWith(".") || entry.name.contains("__MACOSX")
                ) continue
                if (files.size >= MAX_FILES) {
                    skipped.add("$name dilewati: batas $MAX_FILES file tercapai.")
                    continue
                }
                val ext = name.substringAfterLast('.', "")
                    .lowercase(Locale.US)
                if (ext == "zip" || ext == "rar") {
                    // Arsip di dalam arsip: buka satu tingkat lagi.
                    if (depth >= 1) {
                        skipped.add("$name dilewati: arsip bersarang terlalu dalam.")
                        continue
                    }
                    val inner = safeCacheFile(cacheDir, name)
                    try {
                        writeCapped(zip, inner, MAX_ONE)
                        val sub = extract(inner, cacheDir)
                        files.addAll(sub.files)
                        skipped.addAll(sub.skipped)
                    } catch (e: Throwable) {
                        skipped.add(
                            "$name dilewati: " +
                                (e.message ?: e.javaClass.simpleName)
                        )
                    } finally {
                        inner.delete()
                    }
                    continue
                }
                if (!wanted(name)) {
                    skipped.add("$name dilewati: bukan file mod.")
                    continue
                }
                val out = safeCacheFile(cacheDir, name)
                try {
                    val written = writeCapped(zip, out, MAX_ONE)
                    totalBytes += written
                    require(totalBytes <= MAX_TOTAL) {
                        "Total isi zip lebih dari 2 GiB."
                    }
                    files.add(Extracted(out, name))
                } catch (e: Throwable) {
                    out.delete()
                    skipped.add(
                        "$name dilewati: " +
                            (e.message ?: e.javaClass.simpleName)
                    )
                }
            }
        }
        return Result(files, skipped, "zip")
    }

    // ---------- RAR (isi tersimpan / stored) ----------
    // RAR dengan kompresi memakai algoritme tertutup yang
    // tidak bisa dibuka tanpa pustaka khusus; file seperti
    // itu disebut jelas di daftar dilewati, bukan diam-diam.

    private fun extractRar(source: File, cacheDir: File): Result {
        val bytes = source.readBytes()
        val rar5 = bytes.size >= 8 && bytes[6] == 0x01.toByte() &&
            bytes[7] == 0x00.toByte()
        return if (rar5) extractRar5(bytes, cacheDir)
        else extractRar4(bytes, cacheDir)
    }

    private fun u16(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun u32(b: ByteArray, o: Int): Long =
        (b[o].toLong() and 0xFF) or
            ((b[o + 1].toLong() and 0xFF) shl 8) or
            ((b[o + 2].toLong() and 0xFF) shl 16) or
            ((b[o + 3].toLong() and 0xFF) shl 24)

    private fun extractRar4(b: ByteArray, cacheDir: File): Result {
        val files = mutableListOf<Extracted>()
        val skipped = mutableListOf<String>()
        var pos = 7
        while (pos + 7 <= b.size && files.size < MAX_FILES) {
            val type = b[pos + 2].toInt() and 0xFF
            val flags = u16(b, pos + 3)
            val headSize = u16(b, pos + 5)
            if (headSize < 7) break
            val dataStart = pos + headSize
            if (type == 0x74) {
                // File header RAR4.
                if (pos + 32 > b.size) break
                var packSize = u32(b, pos + 7)
                var unpSize = u32(b, pos + 11)
                val method = b[pos + 25].toInt() and 0xFF
                val nameSize = u16(b, pos + 26)
                var namePos = pos + 32
                if (flags and 0x0100 != 0) {
                    if (namePos + 8 > b.size) break
                    packSize += u32(b, namePos) shl 32
                    unpSize += u32(b, namePos + 4) shl 32
                    namePos += 8
                }
                val rawName = if (namePos + nameSize <= b.size) {
                    String(b, namePos, nameSize, Charsets.UTF_8)
                        .substringBefore('\u0000')
                } else ""
                val name = baseName(rawName)
                val isDir = flags and 0xE000 == 0xE000
                when {
                    isDir || name.isBlank() -> Unit
                    !wanted(name) ->
                        skipped.add("$name dilewati: bukan file mod.")
                    method != 0x30 -> skipped.add(
                        "$name dilewati: isi rar terkompresi belum " +
                            "bisa dibuka langsung, ekstrak rar-nya dulu " +
                            "lalu pasang file-nya."
                    )
                    unpSize > MAX_ONE || dataStart + packSize > b.size ->
                        skipped.add("$name dilewati: ukuran tidak valid.")
                    else -> {
                        val out = safeCacheFile(cacheDir, name)
                        out.writeBytes(
                            b.copyOfRange(
                                dataStart,
                                (dataStart + packSize).toInt()
                            )
                        )
                        files.add(Extracted(out, name))
                    }
                }
                pos = (dataStart + packSize).toInt()
            } else {
                val addSize = if (flags and 0x8000 != 0 &&
                    pos + 11 <= b.size
                ) u32(b, pos + 7) else 0L
                pos = (dataStart + addSize).toInt()
                if (type == 0x7B) break
            }
        }
        return Result(files, skipped, "rar")
    }

    private class Vint(val value: Long, val next: Int)

    private fun vint(b: ByteArray, start: Int): Vint {
        var value = 0L
        var shift = 0
        var pos = start
        while (pos < b.size && shift < 64) {
            val byte = b[pos].toInt() and 0xFF
            value = value or ((byte and 0x7F).toLong() shl shift)
            pos++
            if (byte and 0x80 == 0) break
            shift += 7
        }
        return Vint(value, pos)
    }

    private fun extractRar5(b: ByteArray, cacheDir: File): Result {
        val files = mutableListOf<Extracted>()
        val skipped = mutableListOf<String>()
        var pos = 8
        while (pos + 5 <= b.size && files.size < MAX_FILES) {
            // CRC32 header 4 byte, lalu ukuran header (vint).
            val sizeV = vint(b, pos + 4)
            val headerStart = sizeV.next
            val headerEnd = headerStart + sizeV.value.toInt()
            if (sizeV.value <= 0 || headerEnd > b.size) break
            var p = headerStart
            val typeV = vint(b, p); p = typeV.next
            val flagsV = vint(b, p); p = flagsV.next
            var extraSize = 0L
            var dataSize = 0L
            if (flagsV.value and 0x0001 != 0L) {
                val v = vint(b, p); extraSize = v.value; p = v.next
            }
            if (flagsV.value and 0x0002 != 0L) {
                val v = vint(b, p); dataSize = v.value; p = v.next
            }
            val dataStart = headerEnd
            if (typeV.value == 2L) {
                // File header RAR5.
                val fileFlags = vint(b, p); p = fileFlags.next
                val unpV = vint(b, p); p = unpV.next
                val attrV = vint(b, p); p = attrV.next
                if (fileFlags.value and 0x0002 != 0L) p += 4 // mtime
                if (fileFlags.value and 0x0004 != 0L) p += 4 // data CRC
                val compV = vint(b, p); p = compV.next
                val hostV = vint(b, p); p = hostV.next
                val nameLenV = vint(b, p); p = nameLenV.next
                val nameLen = nameLenV.value.toInt()
                val rawName = if (p + nameLen <= b.size) {
                    String(b, p, nameLen, Charsets.UTF_8)
                } else ""
                val name = baseName(rawName)
                val method = ((compV.value ushr 7) and 0x7).toInt()
                val isDir = fileFlags.value and 0x0001 != 0L
                when {
                    isDir || name.isBlank() -> Unit
                    !wanted(name) ->
                        skipped.add("$name dilewati: bukan file mod.")
                    method != 0 -> skipped.add(
                        "$name dilewati: isi rar terkompresi belum " +
                            "bisa dibuka langsung, ekstrak rar-nya dulu " +
                            "lalu pasang file-nya."
                    )
                    dataSize > MAX_ONE ||
                        dataStart + dataSize > b.size ->
                        skipped.add("$name dilewati: ukuran tidak valid.")
                    else -> {
                        val out = safeCacheFile(cacheDir, name)
                        out.writeBytes(
                            b.copyOfRange(
                                dataStart,
                                (dataStart + dataSize).toInt()
                            )
                        )
                        files.add(Extracted(out, name))
                    }
                }
            }
            pos = (dataStart + dataSize).toInt()
            if (typeV.value == 5L) break
            if (extraSize < 0) break
        }
        return Result(files, skipped, "rar")
    }
}

/** Satu catatan mod terpasang (v0.9.25). */
internal data class ModRecord(
    val archiveName: String,
    val entryPath: String,
    val fileName: String,
    val action: String, // "replace" atau "tambah"
    val timeMillis: Long,
    val backupName: String // nama file cadangan, "" bila tidak ada
) {
    fun key(): String =
        archiveName.lowercase(Locale.US) + "|" +
            entryPath.lowercase(Locale.US)

    fun toLine(): String = listOf(
        archiveName, entryPath, fileName, action,
        timeMillis.toString(), backupName
    ).joinToString("\t") { it.replace("\t", " ").replace("\n", " ") }

    companion object {
        fun fromLine(line: String): ModRecord? {
            val parts = line.split("\t")
            if (parts.size < 6) return null
            return ModRecord(
                parts[0], parts[1], parts[2], parts[3],
                parts[4].toLongOrNull() ?: 0L, parts[5]
            )
        }
    }
}

internal object ModRegistry {
    private fun registryFile(filesDir: File) =
        File(filesDir, "mod_registry.tsv")

    fun backupDir(filesDir: File): File =
        File(filesDir, "mod_backups").apply { mkdirs() }

    fun load(filesDir: File): MutableList<ModRecord> {
        val file = registryFile(filesDir)
        if (!file.isFile) return mutableListOf()
        return try {
            file.readLines(Charsets.UTF_8)
                .mapNotNull { ModRecord.fromLine(it) }
                .toMutableList()
        } catch (_: Throwable) {
            mutableListOf()
        }
    }

    fun save(filesDir: File, records: List<ModRecord>) {
        try {
            registryFile(filesDir).writeText(
                records.joinToString("\n") { it.toLine() },
                Charsets.UTF_8
            )
        } catch (_: Throwable) { }
    }

    /**
     * Catat mod terpasang. Cadangan file asli yang pertama
     * dipertahankan: replace kedua tidak menimpa cadangan,
     * supaya hapus mod benar-benar kembali ke asli.
     */
    fun record(
        filesDir: File,
        archiveName: String,
        entryPath: String,
        fileName: String,
        action: String,
        originalBytes: ByteArray?
    ) {
        val records = load(filesDir)
        val probe = ModRecord(
            archiveName, entryPath, fileName, action,
            System.currentTimeMillis(), ""
        )
        val existing = records.firstOrNull { it.key() == probe.key() }
        var backupName = existing?.backupName.orEmpty()
        if (backupName.isEmpty() && originalBytes != null) {
            backupName = "bak_" +
                Integer.toHexString(probe.key().hashCode()) + "_" +
                entryPath.substringAfterLast('/')
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
            try {
                File(backupDir(filesDir), backupName)
                    .writeBytes(originalBytes)
            } catch (_: Throwable) {
                backupName = ""
            }
        }
        records.removeAll { it.key() == probe.key() }
        records.add(probe.copy(backupName = backupName))
        save(filesDir, records)
    }

    fun remove(filesDir: File, record: ModRecord) {
        val records = load(filesDir)
        records.removeAll { it.key() == record.key() }
        save(filesDir, records)
        if (record.backupName.isNotEmpty()) {
            File(backupDir(filesDir), record.backupName).delete()
        }
    }

    fun clearAll(filesDir: File) {
        load(filesDir).forEach { record ->
            if (record.backupName.isNotEmpty()) {
                File(backupDir(filesDir), record.backupName).delete()
            }
        }
        registryFile(filesDir).delete()
    }
}

/** Pembantu cari tekstur: warna dominan + nama bagian. */
internal object TextureSearch {

    val colorWords = mapOf(
        "merah" to "merah", "red" to "merah",
        "biru" to "biru", "blue" to "biru",
        "hijau" to "hijau", "green" to "hijau",
        "kuning" to "kuning", "yellow" to "kuning",
        "oranye" to "oranye", "orange" to "oranye",
        "ungu" to "ungu", "purple" to "ungu",
        "pink" to "pink", "merah muda" to "pink",
        "coklat" to "coklat", "cokelat" to "coklat",
        "brown" to "coklat",
        "hitam" to "hitam", "black" to "hitam",
        "putih" to "putih", "white" to "putih",
        "abu" to "abu", "abu-abu" to "abu", "gray" to "abu",
        "grey" to "abu", "silver" to "abu", "perak" to "abu",
        "emas" to "kuning", "gold" to "kuning"
    )

    private val partWords = mapOf(
        "baju" to listOf("uppr", "jbib", "shirt", "top"),
        "jaket" to listOf("uppr", "jbib", "jacket"),
        "celana" to listOf("lowr", "pants", "jeans"),
        "sepatu" to listOf("feet", "shoe", "boot"),
        "rambut" to listOf("hair"),
        "helm" to listOf("p_head", "helmet", "hat"),
        "topi" to listOf("p_head", "hat", "cap"),
        "kepala" to listOf("head", "face"),
        "jam" to listOf("accs", "watch"),
        "kalung" to listOf("teef", "accs", "necklace", "chain"),
        "tas" to listOf("task", "bag"),
        "ban" to listOf("tyre", "tire", "wheel"),
        "velg" to listOf("wheel", "rim"),
        "kaca" to listOf("glass", "windscreen", "window"),
        "lampu" to listOf("light", "headlight", "lamp"),
        "jok" to listOf("seat", "interior"),
        "setir" to listOf("steering", "wheel"),
        "bodi" to listOf("body", "sign", "livery", "paint"),
        "livery" to listOf("sign", "livery"),
        "kulit" to listOf("skin", "head", "hand", "leg", "arm"),
        "mata" to listOf("eye"),
        "gigi" to listOf("teef", "teeth")
    )

    /** Kata bagian cocok dengan nama tekstur? */
    fun partMatches(token: String, textureName: String): Boolean {
        val lower = textureName.lowercase(Locale.US)
        if (lower.contains(token)) return true
        val synonyms = partWords[token] ?: return false
        return synonyms.any { lower.contains(it) }
    }

    /**
     * Kategori warna dominan dari piksel ARGB thumbnail.
     * Piksel transparan diabaikan; warna jenuh didahulukan
     * supaya aksen merah di tekstur gelap tetap ketemu.
     */
    fun dominantColor(pixels: IntArray): String? {
        var rSum = 0L; var gSum = 0L; var bSum = 0L; var count = 0L
        var sr = 0L; var sg = 0L; var sb = 0L; var sCount = 0L
        for (px in pixels) {
            val a = px ushr 24
            if (a < 40) continue
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            rSum += r; gSum += g; bSum += b; count++
            val mx = maxOf(r, g, b)
            val mn = minOf(r, g, b)
            if (mx - mn > 60 && mx > 60) {
                sr += r; sg += g; sb += b; sCount++
            }
        }
        if (count == 0L) return null
        val useSaturated = sCount > count / 20 && sCount > 0
        val r = (if (useSaturated) sr / sCount else rSum / count).toInt()
        val g = (if (useSaturated) sg / sCount else gSum / count).toInt()
        val b = (if (useSaturated) sb / sCount else bSum / count).toInt()
        return categorize(r, g, b)
    }

    fun categorize(r: Int, g: Int, b: Int): String {
        val mx = maxOf(r, g, b)
        val mn = minOf(r, g, b)
        if (mx < 45) return "hitam"
        if (mn > 200) return "putih"
        if (mx - mn < 28) {
            return when {
                mx < 90 -> "hitam"
                mx > 190 -> "putih"
                else -> "abu"
            }
        }
        // Coklat: merah dominan, hijau sedang, biru rendah, gelap.
        if (r > g && g > b && mx < 170 && r - b > 40) return "coklat"
        if (r >= g && r >= b) {
            return when {
                g > b + 90 && g > r - 40 -> "kuning"
                g > b + 45 -> "oranye"
                b > g + 35 -> if (b > 130) "pink" else "ungu"
                else -> "merah"
            }
        }
        if (g >= r && g >= b) {
            return if (r > b + 60 && r > g - 50) "kuning" else "hijau"
        }
        return if (r > g + 40) "ungu" else "biru"
    }
}

// ---------- v1.0.0 (176): CAMPURAN OUTFIT TERSIMPAN ----------
// Pilihan bagian/varian/livery ped yang sedang tampil di
// Editor 3D disimpan dengan nama (SharedPreferences di
// MainActivity), lalu diterapkan kembali ke ped yang sama
// atau disalin pilihan tampilannya ke karakter ped lain.
// Ini hanya pilihan tampilan preview: tidak menulis atau
// menimpa file game apa pun. Murni java.io/kotlin supaya
// simpan-muat dan rencana terapkan bisa diuji di JVM.
internal data class OutfitMix(
    val name: String,
    val sourceModel: String,
    /** komponen -> indeks varian terpilih. */
    val selections: Map<String, Int>,
    /** komponen -> nama varian terpilih (untuk dicocokkan
     *  di karakter lain yang urutan variannya beda). */
    val labels: Map<String, String>,
    /** Indeks livery/warna tekstur ped (tombol Livery). */
    val textureIndex: Int,
    /** Indeks varian model ped (bila ada). */
    val modelIndex: Int
) {
    fun summary(): String {
        val parts = selections.keys.sorted().map { comp ->
            val label = labels[comp]
            val friendly = OutfitMixes.friendlyName(comp)
            if (label.isNullOrBlank()) {
                "$friendly ${(selections[comp] ?: 0) + 1}"
            } else {
                "$friendly: $label"
            }
        }
        val livery = if (textureIndex > 0) {
            listOf("Livery ${textureIndex + 1}")
        } else emptyList()
        return (parts + livery).joinToString(", ")
            .ifBlank { "pilihan bawaan" }
    }
}

internal object OutfitMixes {

    fun friendlyName(comp: String): String = when (comp) {
        "uppr" -> "Baju"
        "jbib" -> "Jaket"
        "lowr" -> "Celana"
        "feet" -> "Sepatu"
        "hair" -> "Rambut"
        "phead" -> "Helm"
        "peyes" -> "Kacamata"
        "pears" -> "Aksesori telinga"
        "plwrist" -> "Jam tangan kiri"
        "prwrist" -> "Jam tangan kanan"
        "plhand" -> "Aksesori tangan kiri"
        "prhand" -> "Aksesori tangan kanan"
        "accs" -> "Jam / Kalung / Aksesori"
        "teef" -> "Kalung / Gigi"
        "task" -> "Tas"
        "decl" -> "Hiasan"
        "head" -> "Kepala"
        "berd" -> "Jenggot"
        "hand" -> "Tangan"
        else -> comp
    }

    private fun esc(raw: String): String = raw
        .replace("\\", "\\\\")
        .replace("\t", "\\t")
        .replace("\n", "\\n")
        .replace(";", "\\;")
        .replace("=", "\\=")

    private fun unesc(raw: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    't' -> out.append('\t')
                    'n' -> out.append('\n')
                    else -> out.append(raw[i + 1])
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    /** Satu outfit satu baris; daftar digabung '\n'. */
    fun serialize(outfits: List<OutfitMix>): String =
        outfits.joinToString("\n") { outfit ->
            val sels = outfit.selections.keys.sorted()
                .joinToString(";") { comp ->
                    esc(comp) + "=" +
                        (outfit.selections[comp] ?: 0) + "=" +
                        esc(outfit.labels[comp].orEmpty())
                }
            listOf(
                esc(outfit.name),
                esc(outfit.sourceModel),
                outfit.textureIndex.toString(),
                outfit.modelIndex.toString(),
                sels
            ).joinToString("\t")
        }

    fun deserialize(raw: String?): List<OutfitMix> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split("\n").mapNotNull { line ->
            if (line.isBlank()) return@mapNotNull null
            val fields = line.split("\t")
            if (fields.size < 5) return@mapNotNull null
            val selections = linkedMapOf<String, Int>()
            val labels = linkedMapOf<String, String>()
            if (fields[4].isNotBlank()) {
                // Pisah ';' yang tidak di-escape.
                val items = mutableListOf<String>()
                val cur = StringBuilder()
                var i = 0
                val s = fields[4]
                while (i < s.length) {
                    if (s[i] == '\\' && i + 1 < s.length) {
                        cur.append(s[i]); cur.append(s[i + 1])
                        i += 2
                    } else if (s[i] == ';') {
                        items.add(cur.toString()); cur.clear()
                        i++
                    } else {
                        cur.append(s[i]); i++
                    }
                }
                if (cur.isNotEmpty()) items.add(cur.toString())
                for (item in items) {
                    // comp=index=label, '=' di dalam label
                    // sudah di-escape sebagai \=.
                    val firstEq = item.indexOf('=')
                    if (firstEq <= 0) continue
                    val secondEq =
                        item.indexOf('=', firstEq + 1)
                    if (secondEq < 0) continue
                    val comp = unesc(item.substring(0, firstEq))
                    val index = item.substring(
                        firstEq + 1, secondEq
                    ).toIntOrNull() ?: continue
                    val label = unesc(
                        item.substring(secondEq + 1)
                    )
                    selections[comp] = index
                    if (label.isNotBlank()) labels[comp] = label
                }
            }
            OutfitMix(
                name = unesc(fields[0]),
                sourceModel = unesc(fields[1]),
                selections = selections,
                labels = labels,
                textureIndex = fields[2].toIntOrNull() ?: 0,
                modelIndex = fields[3].toIntOrNull() ?: 0
            )
        }
    }

    data class ApplyPlan(
        /** komponen -> indeks yang benar-benar diterapkan. */
        val applied: Map<String, Int>,
        /** Penjelasan pilihan yang dilewati (slot tidak ada
         *  atau variannya tidak ada di karakter ini). */
        val skipped: List<String>,
        /** Indeks livery yang diterapkan, null bila dilewati. */
        val textureIndex: Int?
    )

    /**
     * Rencana menerapkan [outfit] ke ped dengan slot
     * [components] (komponen -> jumlah varian) dan nama
     * varian [labels]. Nama varian dicocokkan dulu supaya
     * salin antar karakter tetap memilih varian yang sama
     * walau urutannya beda; bila namanya tidak ketemu,
     * indeksnya dipakai selama masih dalam jangkauan.
     * Yang slotnya tidak ada dilewati dan dilaporkan,
     * tidak pernah dipaksakan.
     */
    fun planApply(
        outfit: OutfitMix,
        components: Map<String, Int>,
        labels: Map<String, List<String>>,
        textureCount: Int
    ): ApplyPlan {
        val applied = linkedMapOf<String, Int>()
        val skipped = mutableListOf<String>()
        for (comp in outfit.selections.keys.sorted()) {
            val wantedIndex = outfit.selections[comp] ?: 0
            val wantedLabel = outfit.labels[comp]
            val friendly = friendlyName(comp)
            val count = components[comp] ?: 0
            if (count <= 0) {
                skipped.add(
                    "$friendly ($comp): slotnya tidak ada " +
                        "di karakter ini, dilewati."
                )
                continue
            }
            val byLabel = wantedLabel?.let { label ->
                labels[comp]?.indexOfFirst {
                    it.equals(label, ignoreCase = true)
                }?.takeIf { it >= 0 }
            }
            when {
                byLabel != null -> applied[comp] = byLabel
                wantedIndex in 0 until count ->
                    applied[comp] = wantedIndex
                else -> skipped.add(
                    "$friendly ($comp): pilihan ke-" +
                        "${wantedIndex + 1} tidak ada di " +
                        "karakter ini (hanya ada $count " +
                        "pilihan), dilewati."
                )
            }
        }
        val texture = when {
            outfit.textureIndex in 0 until maxOf(1, textureCount) ->
                outfit.textureIndex
            else -> {
                skipped.add(
                    "Livery ${outfit.textureIndex + 1}: " +
                        "tidak ada di karakter ini (hanya " +
                        "ada ${maxOf(1, textureCount)} " +
                        "pilihan), dilewati."
                )
                null
            }
        }
        return ApplyPlan(applied, skipped, texture)
    }
}

// ---------- v1.0.0 (176): PERIKSA MOD SEBELUM DIPASANG ----------
// Membaca isi zip/rar/file mod TANPA memasang apa pun, lalu
// memberi laporan per file + kesimpulan akhir sederhana.
// Memakai ulang detektor yang sudah terbukti: ped utuh dan
// prop PC asli dipasang apa adanya, model/format belum
// dikenal dipasang apa adanya (v0.9.9), file PC dikenal
// perlu konversi ON. Murni tanpa Android supaya bisa diuji
// di JVM dengan contoh zip FiveM kendaraan/ped/suara.
internal object ModCheck {

    /** ok / convert / unknown / warn / blocked */
    data class FileReport(
        val name: String,
        val sizeBytes: Long,
        val verdict: String,
        val detail: String
    )

    /** Keadaan nama file ini di arsip yang sedang dibuka. */
    data class TargetInfo(
        val matchCount: Int,
        val inCurrentFolder: Boolean,
        val encrypted: Boolean,
        val paths: List<String>
    )

    data class Report(
        val title: String,
        val files: List<FileReport>,
        val notes: List<String>,
        val finalVerdict: String
    ) {
        fun render(): String = buildString {
            append(finalVerdict)
            append("\n\nPer file (${files.size}):")
            if (files.isEmpty()) {
                append("\n• (tidak ada file mod yang terbaca)")
            }
            for (f in files) {
                append("\n• ")
                append(
                    when (f.verdict) {
                        "ok" -> "✅"
                        "convert" -> "🔄"
                        "unknown" -> "📦"
                        "blocked" -> "⛔"
                        else -> "⚠️"
                    }
                )
                append(" ${f.name} (${formatSize(f.sizeBytes)})\n")
                append("   ${f.detail}")
            }
            if (notes.isNotEmpty()) {
                append("\n\nCatatan:")
                notes.forEach { append("\n• $it") }
            }
            append(
                "\n\nPemeriksaan ini tidak memasang apa pun. " +
                    "Backup file RPF asli dulu sebelum " +
                    "memasang mod."
            )
        }
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 ->
            String.format(
                Locale.US, "%.2f GB",
                bytes / (1024.0 * 1024 * 1024)
            )
        bytes >= 1024L * 1024 ->
            String.format(
                Locale.US, "%.1f MB", bytes / (1024.0 * 1024)
            )
        bytes >= 1024L ->
            String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    /** Nama semua isi zip (path relatif), untuk mendeteksi
     *  script FiveM/.asi yang tidak ikut diekstrak sebagai
     *  file mod. Rar mengembalikan kosong: isi rar yang
     *  dilewati sudah disebut di daftar skipped. */
    fun listZipEntryNames(source: File): List<String> {
        val magic = ByteArray(4)
        val read = FileInputStream(source).use { input ->
            var total = 0
            while (total < magic.size) {
                val n = input.read(magic, total, magic.size - total)
                if (n < 0) break
                total += n
            }
            total
        }
        if (read < 4 || magic[0] != 'P'.code.toByte() ||
            magic[1] != 'K'.code.toByte()
        ) return emptyList()
        val names = mutableListOf<String>()
        try {
            ZipInputStream(
                FileInputStream(source).buffered(1024 * 1024)
            ).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory) names.add(entry.name)
                    if (names.size >= 4000) break
                }
            }
        } catch (_: Throwable) {
            // Zip rusak: laporan utama tetap dari hasil ekstrak.
        }
        return names
    }

    private fun extOf(name: String): String =
        name.substringAfterLast('.', "").lowercase(Locale.US)

    private fun baseOf(name: String): String =
        name.replace('\\', '/').substringAfterLast('/')

    private fun hasRsc7(file: File): Boolean {
        if (file.length() < 4) return false
        val magic = ByteArray(4)
        val read = FileInputStream(file).use { it.read(magic) }
        return read == 4 && magic.contentEquals(
            byteArrayOf(0x52, 0x53, 0x43, 0x37)
        )
    }

    /** Awalan pasangan .ytd untuk satu .ydd/.yft, mis.
     *  uppr_000_u -> uppr_diff_000_, p_head_006 ->
     *  p_head_diff_006_, vito^uppr_000_u -> vito^uppr_diff_000_. */
    private fun pairPrefixes(modelName: String): List<String> {
        val base = modelName.substringBeforeLast('.')
            .lowercase(Locale.US)
        val out = mutableListOf("$base.ytd")
        val m = Regex("^(.+?)_(\\d{3})(?:_[a-z])?$").find(base)
        if (m != null) {
            out.add(
                m.groupValues[1] + "_diff_" +
                    m.groupValues[2] + "_"
            )
        }
        if (base.endsWith("_hi")) {
            out.add(base.removeSuffix("_hi") + ".ytd")
        }
        out.add(base + "+hi.ytd")
        return out
    }

    /**
     * Periksa daftar file hasil ekstrak [files] (file di
     * disk + nama aslinya). [skipped] dari ModArchive,
     * [entryNames] semua nama isi zip (boleh kosong),
     * [targetOf] keadaan nama itu di arsip yang dibuka
     * (null bila tidak ada arsip / tidak diketahui).
     * [ytdConvertOn]/[yddConvertOn] keadaan pilihan
     * konversi sekarang, hanya untuk wording laporan.
     */
    fun check(
        title: String,
        files: List<Pair<File, String>>,
        skipped: List<String>,
        entryNames: List<String>,
        ytdConvertOn: Boolean,
        yddConvertOn: Boolean,
        targetOf: (String) -> TargetInfo?
    ): Report {
        val notes = mutableListOf<String>()
        val reports = mutableListOf<FileReport>()
        val namesLower = files.map {
            baseOf(it.second).lowercase(Locale.US)
        }
        val nameSet = namesLower.toSet()

        // Script FiveM / .asi / suara: tidak jalan di port
        // Android, disebut jelas, bukan diam-diam dilewati.
        val allNames = (entryNames + skipped.map {
            it.substringBefore(" dilewati")
        }).map { baseOf(it) }
        val scripts = allNames.filter {
            val lower = it.lowercase(Locale.US)
            lower == "fxmanifest.lua" ||
                lower == "__resource.lua" ||
                lower.endsWith(".asi") ||
                lower.endsWith(".lua")
        }.distinct()
        if (scripts.isNotEmpty()) {
            notes.add(
                "Script tidak jalan di port Android dan " +
                    "tidak ikut dipasang: " +
                    scripts.joinToString(", ") +
                    ". Mod-nya hanya bisa dipakai dari file " +
                    "model/teksturnya."
            )
        }
        val audio = allNames.filter {
            val lower = it.lowercase(Locale.US)
            lower.endsWith(".awc") || ".dat151" in lower ||
                ".dat54" in lower
        }.distinct()
        val hasModel = files.any {
            extOf(it.second) in setOf("ydd", "yft", "ytd")
        }
        if (audio.isNotEmpty() && !hasModel) {
            notes.add(
                "Isinya hanya suara (${audio.joinToString(", ")}), " +
                    "modelnya tidak ada, jadi tidak bisa " +
                    "menjadi kendaraan/ped."
            )
        } else if (audio.isNotEmpty()) {
            notes.add(
                "Ada file suara (${audio.joinToString(", ")}): " +
                    "suara FiveM tidak ikut terpasang lewat " +
                    "pasang mod biasa."
            )
        }
        // Rar terkompresi tidak bisa dibuka langsung.
        val rarCompressed = skipped.filter {
            "terkompresi" in it
        }
        if (rarCompressed.isNotEmpty()) {
            notes.add(
                "Isi rar terkompresi belum bisa dibuka " +
                    "langsung (${rarCompressed.size} file): " +
                    "ekstrak rar-nya dulu, lalu periksa/" +
                    "pasang file hasil ekstraknya."
            )
        }
        skipped.filter {
            "terkompresi" !in it &&
                "bukan file mod" !in it
        }.forEach { notes.add(it) }

        // Nama sama berulang di dalam paket = ambigu saat
        // dipasang berdasarkan nama file.
        val duplicates = namesLower.groupingBy { it }
            .eachCount().filter { it.value > 1 }
        if (duplicates.isNotEmpty()) {
            notes.add(
                "Nama file sama muncul beberapa kali di " +
                    "paket ini, ambigu saat dipasang " +
                    "berdasarkan nama: " +
                    duplicates.keys.joinToString(", ") +
                    ". Pasang satu per satu ke folder " +
                    "tujuannya."
            )
        }

        for ((file, rawName) in files) {
            val name = baseOf(rawName)
            val ext = extOf(name)
            val size = file.length()
            val details = mutableListOf<String>()
            var verdict = "ok"
            fun raise(to: String) {
                val rank = mapOf(
                    "ok" to 0, "warn" to 1, "unknown" to 2,
                    "convert" to 3, "blocked" to 4
                )
                if ((rank[to] ?: 0) > (rank[verdict] ?: 0)) {
                    verdict = to
                }
            }
            if (size > 256L * 1024 * 1024 &&
                ext in setOf("ydd", "ytd")
            ) {
                raise("unknown")
                details.add(
                    "ukuran besar di atas 256 MB: tidak " +
                        "dikonversi; bila konversi ON akan " +
                        "ditanya Lewati (aman) atau Tetap " +
                        "pasang apa adanya. " +
                        "Pastikan ruang kosong cukup untuk " +
                        "rebuild."
                )
            } else if (size > 64L * 1024 * 1024) {
                raise("warn")
                details.add(
                    "ukuran besar: rebuild butuh ruang " +
                        "kosong kira-kira sebesar file RPF " +
                        "tujuan."
                )
            }
            when (ext) {
                "ydd" -> {
                    if (!hasRsc7(file)) {
                        raise("blocked")
                        details.add(
                            "bukan file .ydd yang valid " +
                                "(header RSC7 tidak ada), " +
                                "tidak bisa dipasang."
                        )
                    } else if (size > 256L * 1024 * 1024) {
                        details.add(
                            "model .ydd dikenal dari " +
                                "header-nya, dipasang apa adanya."
                        )
                    } else {
                        val bytes = try {
                            file.readBytes()
                        } catch (_: Throwable) { null }
                        val info = bytes?.let {
                            YddConvert.inspect(it)
                        }
                        when {
                            bytes == null || info == null -> {
                                raise("unknown")
                                details.add(
                                    "📦 model belum dikenal: " +
                                        "bila konversi .ydd ON " +
                                        "akan ditanya Lewati " +
                                        "(aman) atau Tetap " +
                                        "pasang apa adanya."
                                )
                            }
                            info.isPc &&
                                YddConvert.isFullPed(bytes, null) -> {
                                details.add(
                                    "🧍 ped utuh terdeteksi: " +
                                        "dipasang apa adanya, " +
                                        "konversi .ydd dilewati."
                                )
                            }
                            info.isPc &&
                                YddConvert.isNativePcPropAsIs(
                                    bytes, null
                                ) -> {
                                details.add(
                                    "🪖 prop PC asli " +
                                        "terdeteksi: dipasang " +
                                        "apa adanya, konversi " +
                                        ".ydd dilewati."
                                )
                            }
                            info.isPc -> {
                                raise("convert")
                                details.add(
                                    "model .ydd PC dikenal: " +
                                        "perlu konversi .ydd " +
                                        "ON bila tanpa " +
                                        "konversi gagal/crash/" +
                                        "terpotong (pilihan " +
                                        "sekarang " +
                                        (if (yddConvertOn) {
                                            "ON"
                                        } else {
                                            "OFF"
                                        }) + ")."
                                )
                            }
                            else -> details.add(
                                "model .ydd Android dikenal, " +
                                    "bisa dipasang apa adanya."
                            )
                        }
                    }
                    val prefixes = pairPrefixes(name)
                    val hasPair = nameSet.any { candidate ->
                        candidate != name.lowercase(Locale.US) &&
                            prefixes.any { prefix ->
                                candidate == prefix ||
                                    candidate.startsWith(prefix)
                            }
                    }
                    if (!hasPair) {
                        raise("warn")
                        details.add(
                            "pasangan .ytd-nya tidak ikut " +
                                "di paket ini: wajar bila " +
                                "tekstur aslinya sudah ada " +
                                "di arsip tujuan, tetapi " +
                                "bila belum ada model bisa " +
                                "tampil polos/abu-abu."
                        )
                    }
                }
                "ytd" -> {
                    if (!hasRsc7(file)) {
                        raise("blocked")
                        details.add(
                            "bukan file .ytd yang valid " +
                                "(header RSC7 tidak ada), " +
                                "tidak bisa dipasang."
                        )
                    } else if (size > 256L * 1024 * 1024) {
                        details.add(
                            "tekstur .ytd dikenal dari " +
                                "header-nya, dipasang apa adanya."
                        )
                    } else {
                        val infos = try {
                            YtdFile.summarize(file.readBytes())
                        } catch (_: Throwable) { null }
                        when {
                            infos == null || infos.isEmpty() -> {
                                raise("unknown")
                                details.add(
                                    "📦 format tekstur belum " +
                                        "dikenal: bila konversi " +
                                        ".ytd ON akan ditanya " +
                                        "Lewati (aman) atau " +
                                        "Tetap pasang apa adanya."
                                )
                            }
                            infos.any {
                                it.format == TexFormat.BC7 ||
                                    (YtdConvert
                                        .needsConvertFormat(
                                            it.format
                                        ) && it.depth != 1)
                            } -> {
                                raise("unknown")
                                details.add(
                                    "📦 format tekstur " +
                                        infos.map {
                                            it.format.label
                                        }.distinct()
                                            .joinToString(", ") +
                                        " belum bisa dikonversi " +
                                        "(BC7/depth>1): bila " +
                                        "konversi .ytd ON akan " +
                                        "ditanya Lewati (aman) " +
                                        "atau Tetap pasang apa " +
                                        "adanya."
                                )
                            }
                            infos.any {
                                YtdConvert.needsConvertTexture(it)
                            } -> {
                                raise("convert")
                                details.add(
                                    "tekstur PC " +
                                        infos.map {
                                            it.format.label
                                        }.distinct()
                                            .joinToString(", ") +
                                        " dikenal: perlu " +
                                        "konversi .ytd ON " +
                                        "bila tanpa konversi " +
                                        "gagal/crash/terpotong " +
                                        "(pilihan sekarang " +
                                        (if (ytdConvertOn) {
                                            "ON"
                                        } else {
                                            "OFF"
                                        }) + "). Konversi " +
                                        "memakai file .ytd " +
                                        "asli tujuan sebagai " +
                                        "acuan, jadi replace " +
                                        "file yang sudah ada " +
                                        "di arsip."
                                )
                            }
                            else -> details.add(
                                "tekstur " +
                                    infos.map {
                                        it.format.label
                                    }.distinct()
                                        .joinToString(", ") +
                                    " dikenal, sudah format " +
                                    "Android, bisa dipasang " +
                                    "apa adanya."
                            )
                        }
                    }
                    val base = name.substringBeforeLast('.')
                        .lowercase(Locale.US)
                    val diffMatch = Regex(
                        "^(.+?)_diff_(\\d{3})_"
                    ).find(base)
                    val modelBase = diffMatch?.let {
                        it.groupValues[1] + "_" +
                            it.groupValues[2]
                    }
                    val hasModelPair = nameSet.any { candidate ->
                        candidate == "$base.ydd" ||
                            candidate == "$base.yft" ||
                            (modelBase != null &&
                                candidate.startsWith(
                                    modelBase + "_"
                                ) &&
                                candidate.endsWith(".ydd"))
                    }
                    if (!hasModelPair) {
                        raise("warn")
                        details.add(
                            "model pasangan .ydd/.yft-nya " +
                                "tidak ikut di paket ini: " +
                                "wajar untuk mod tekstur " +
                                "saja bila model aslinya " +
                                "sudah ada di game."
                        )
                    }
                }
                "yft" -> {
                    if (!hasRsc7(file)) {
                        raise("blocked")
                        details.add(
                            "bukan file .yft yang valid " +
                                "(header RSC7 tidak ada), " +
                                "tidak bisa dipasang."
                        )
                    } else {
                        details.add(
                            "model .yft dikenal dari " +
                                "header RSC7-nya, bisa " +
                                "dipasang. Kendaraan FiveM " +
                                "lebih tepat lewat menu " +
                                "Konversi FiveM."
                        )
                    }
                    val prefixes = pairPrefixes(name)
                    // Part tuning kendaraan dan .yft ped
                    // FiveM memakai .ytd bersama model
                    // utamanya (btourbillon24.ytd untuk
                    // btourbillon24_spoiler_a.yft, .ytd
                    // komponen vito^... untuk vito.yft).
                    val sharedPrefix = name
                        .substringBeforeLast('.')
                        .lowercase(Locale.US)
                        .substringBefore('_')
                        .substringBefore('^')
                    val hasPair = nameSet.any { candidate ->
                        prefixes.any { prefix ->
                            candidate == prefix ||
                                candidate.startsWith(prefix)
                        } || (candidate.endsWith(".ytd") &&
                            sharedPrefix.isNotBlank() &&
                            candidate.startsWith(sharedPrefix))
                    }
                    if (!hasPair) {
                        raise("warn")
                        details.add(
                            "pasangan .ytd-nya tidak ikut " +
                                "di paket ini, tekstur " +
                                "kendaraan/ped bisa tampil " +
                                "polos."
                        )
                    }
                }
                "ymt" -> {
                    if (!hasRsc7(file)) {
                        raise("blocked")
                        details.add(
                            "bukan file .ymt yang valid " +
                                "(header RSC7 tidak ada), " +
                                "tidak bisa dipasang."
                        )
                    } else {
                        details.add(
                            "file .ymt dikenal, bisa " +
                                "dipasang bersama modelnya."
                        )
                    }
                }
                "rpf" -> {
                    details.add(
                        "arsip .rpf di dalam paket: buka " +
                            "dulu isinya atau pasang " +
                            "sebagai dlc sesuai petunjuk " +
                            "mod-nya, jangan asal replace."
                    )
                    raise("warn")
                }
                "xml", "meta" -> {
                    details.add(
                        "file data dikenal, bisa dipasang " +
                            "menggantikan file senama. " +
                            "Periksa isinya cocok dengan " +
                            "versi game/port kamu."
                    )
                }
                "dds", "png", "jpg", "jpeg" -> {
                    raise("warn")
                    details.add(
                        "gambar/DDS tidak dipasang " +
                            "langsung: pakai lewat Edit " +
                            "isi .ytd / replace tekstur " +
                            "di dalam .ytd tujuan."
                    )
                }
                "asi", "lua", "dll" -> {
                    raise("blocked")
                    details.add(
                        "script PC/FiveM tidak jalan di " +
                            "port Android, tidak bisa " +
                            "dipasang."
                    )
                }
                "awc" -> {
                    raise("warn")
                    details.add(
                        "file suara .awc: ganti lagu " +
                            "lewat menu Radio Konverter, " +
                            "bukan pasang mod biasa."
                    )
                }
                else -> {
                    raise("warn")
                    details.add(
                        "jenis file ini belum dikenal " +
                            "aplikasi; hanya pasang bila " +
                            "petunjuk mod-nya memang " +
                            "menyuruh mengganti file senama."
                    )
                }
            }
            // Keadaan di arsip yang sedang dibuka.
            val target = try {
                targetOf(name)
            } catch (_: Throwable) { null }
            if (target != null) {
                when {
                    target.encrypted -> {
                        raise("warn")
                        details.add(
                            "file senama di arsip tujuan " +
                                "terenkripsi: replace " +
                                "belum didukung tanpa " +
                                "kunci AES dari instalasimu " +
                                "sendiri (Menu pilihan), " +
                                "atau pakai RPF versi OPEN."
                        )
                    }
                    target.matchCount > 1 &&
                        !target.inCurrentFolder -> {
                        raise("warn")
                        details.add(
                            "nama ambigu: file senama ada " +
                                "di ${target.matchCount} " +
                                "tempat (" +
                                target.paths.take(4)
                                    .joinToString(", ") +
                                ") dan tidak ada di folder " +
                                "yang sedang dibuka. Buka " +
                                "folder tujuannya dulu " +
                                "sebelum memasang."
                        )
                    }
                    target.matchCount == 1 -> details.add(
                        "file senama ditemukan di arsip " +
                            "yang dibuka: ${target.paths.firstOrNull().orEmpty()}."
                    )
                    target.matchCount == 0 -> details.add(
                        "file senama belum ada di arsip " +
                            "yang dibuka: akan ditambah " +
                            "baru di folder yang dibuka."
                    )
                }
            }
            reports.add(
                FileReport(
                    name, size, verdict,
                    details.joinToString(" ")
                )
            )
        }

        val blocked = reports.count { it.verdict == "blocked" }
        val convert = reports.count { it.verdict == "convert" }
        val unknown = reports.count { it.verdict == "unknown" }
        val warn = reports.count { it.verdict == "warn" }
        val finalVerdict = when {
            reports.isEmpty() && rarCompressed.isNotEmpty() ->
                "⚠️ Belum bisa diperiksa isinya: rar " +
                    "terkompresi tidak bisa dibuka langsung. " +
                    "Ekstrak rar-nya dulu, lalu periksa " +
                    "file hasil ekstraknya."
            reports.isEmpty() && audio.isNotEmpty() ->
                "⛔ Tidak bisa dipasang sebagai mod model: " +
                    "isinya hanya suara, modelnya tidak ada."
            reports.isEmpty() ->
                "⛔ Tidak ada file mod yang dikenal di " +
                    "paket ini, jadi belum ada yang bisa " +
                    "dipasang."
            blocked > 0 && blocked == reports.size ->
                "⛔ Tidak bisa dipasang: semua file di " +
                    "paket ini terhalang (lihat per file " +
                    "di bawah)."
            blocked > 0 ->
                "⚠️ Sebagian bisa dipasang, sebagian tidak: " +
                    "$blocked file terhalang, sisanya " +
                    "lihat tanda per file di bawah."
            convert > 0 ->
                "✅ Dikenal dan bisa dipasang. $convert " +
                    "file PC perlu konversi ON bila tanpa " +
                    "konversi gagal/crash/terpotong: " +
                    "import dulu tanpa konversi, bila gagal " +
                    "kembalikan backup RPF lalu import lagi " +
                    "dengan konversi .ytd dan .ydd ON."
            unknown > 0 ->
                "✅ Bisa dicoba dipasang. $unknown file " +
                    "model/formatnya belum dikenal; bila " +
                    "konversi ON akan ditanya Lewati " +
                    "(aman) atau Tetap pasang apa " +
                    "adanya. Siapkan backup untuk kembali."
            warn > 0 ->
                "✅ Dikenal dan bisa dipasang, dengan " +
                    "catatan pada $warn file (pasangan/" +
                    "nama/ukuran) di bawah."
            else ->
                "✅ Dikenal dan bisa dipasang apa adanya."
        }
        return Report(title, reports, notes, finalVerdict)
    }
}
