package com.example.rpfeditor

import android.os.ParcelFileDescriptor
import android.system.Os
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/**
 * Conservative RPF7 writer.
 *
 * Supports only NONE/OPEN TOCs. Encrypted payloads (AES/NG) are never
 * decrypted or re-encrypted: an unchanged encrypted entry is copied
 * byte-for-byte with its encryption flag, sizes, and name preserved, so
 * other entries in the same archive can still be edited. Replacing an
 * encrypted entry is refused. Oversized names/tables and data offsets
 * outside RPF7's 23-bit 512-byte block address space are refused.
 *
 * Inputs are staged as files in app-private storage; the writer never buffers
 * a whole archive or whole entry in memory.
 */
object Rpf7Writer {
    val ownerMark: String = "RPF Editor Pro - Yudha Pratama"
    private const val DIR_IDENT = 0x7FFFFF00L
    private const val BLOCK = 512L
    private const val MAX_BLOCK_OFFSET = 0x7FFFFFL
    private const val MAX_U24 = 0xFFFFFFL
    private const val MAX_U32 = 0xFFFFFFFFL
    // Resource >= 0xFFFFFF: TOC memakai sentinel 0xFFFFFF dan ukuran asli
    // ditulis tersamar di byte header RSC7 [7],[14],[5],[2] (format RPF7).
    private const val MAX_RESOURCE_SIZE = 1_073_741_824L // batas praktis 1 GiB

    data class SourceFile(
        val path: String,
        val original: Rpf7Entry? = null,
        val replacement: File? = null
    )

    data class Result(val entryCount: Int, val outputBytes: Long)

    private data class Node(
        val name: String,
        val path: String,
        val directory: Boolean,
        val original: Rpf7Entry?,
        val replacement: File?,
        val children: MutableList<Node> = mutableListOf(),
        var firstChild: Int = 0,
        var childCount: Int = 0,
        var nameOffset: Int = 0,
        var outputOffset: Long = 0,
        var storedSize: Long = 0,
        var rawSize: Long = 0,
        var resource: Boolean = original?.kind == RpfEntryKind.RESOURCE,
        var systemFlags: Long = original?.systemFlags ?: 0L,
        var graphicsFlags: Long = original?.graphicsFlags ?: 0L,
        var encryptionType: Long = original?.encryptionType ?: 0L,
        val originalIndex: Int = original?.index ?: Int.MAX_VALUE
    )

    /**
     * Rebuild an archive from an existing parsed archive and a staged change set.
     *
     * replacements: path -> staged replacement file
     * additions: path -> staged new file
     * deletions: paths to remove
     * newFolders: folder baru (boleh kosong) yang dibuat di arsip
     *
     * Destination must be an already-created seekable ParcelFileDescriptor opened "rw".
     */
    fun rebuild(
        source: ParcelFileDescriptor,
        sourceArchive: Rpf7Archive,
        destination: ParcelFileDescriptor,
        replacements: Map<String, File>,
        additions: Map<String, File>,
        deletions: Set<String>,
        newFolders: Set<String> = emptySet(),
        renames: Map<String, String> = emptyMap()
    ): Result {
        require(
            sourceArchive.encryptionTag == 0L ||
                sourceArchive.encryptionTag == 0x4E45504FL ||
                sourceArchive.encryptionTag == 0x0FFFFFF9L ||
                sourceArchive.encryptionTag == 0x0FFFFFF7L ||
                sourceArchive.encryptionTag == 0x0FEFFFFFL
        ) {
            "Writer hanya mendukung TOC NONE/OPEN/AES."
        }

        val originalFiles = sourceArchive.entries.filter { it.kind == RpfEntryKind.BINARY || it.kind == RpfEntryKind.RESOURCE }
        val originalDirs = sourceArchive.entries.filter { it.kind == RpfEntryKind.DIRECTORY && it.displayPath.isNotEmpty() }
        val originalFilePaths = originalFiles.map { it.displayPath }.toSet()
        val originalPaths = originalFilePaths + originalDirs.map { it.displayPath }
        // Rename folder/file: path asli -> nama baru (satu segmen).
        for ((oldPath, newName) in renames) {
            require(oldPath in originalPaths) { "Rename menunjuk path yang tidak ada: $oldPath" }
            require(newName.isNotBlank() && !newName.contains('/') && !newName.contains('\\') &&
                newName != "." && newName != "..") { "Nama baru tidak valid: $newName" }
        }
        fun effectivePath(path: String): String {
            var result = path
            // Terapkan rename dari yang terpanjang (paling dalam) dulu.
            for ((oldPath, newName) in renames.entries.sortedByDescending { it.key.length }) {
                if (result == oldPath || result.startsWith("$oldPath/")) {
                    val parent = oldPath.substringBeforeLast('/', "")
                    val newPath = if (parent.isEmpty()) newName else "$parent/$newName"
                    result = newPath + result.removePrefix(oldPath)
                }
            }
            return result
        }
        // Bentrok nama saudara setelah rename ditolak.
        val effectivePaths = originalPaths.map { effectivePath(it).lowercase() }
        require(effectivePaths.size == effectivePaths.toSet().size) {
            "Nama baru bentrok dengan folder/file lain di folder yang sama."
        }
        require(replacements.keys.all { k ->
            k in originalFilePaths || originalFilePaths.any { effectivePath(it) == k }
        }) { "Replace hanya boleh menunjuk file yang ada." }
        // v0.7.34: entry binary terenkripsi boleh di-replace/diedit.
        // Hasilnya disimpan sebagai entry TIDAK terenkripsi
        // (encryptionType=0) di arsip OPEN/NONE yang sama, cara yang
        // sama seperti mod OPEN dan diterima game. Entry terenkripsi
        // yang tidak diubah tetap dipertahankan byte-for-byte.
        // Resource terenkripsi tetap tidak boleh di-replace karena
        // flag enkripsinya menyatu dengan flags RSC7.
        require(originalFiles.none {
            it.encrypted && it.kind == RpfEntryKind.RESOURCE && it.storedSize >= MAX_U24 &&
                deletions.none { d -> it.displayPath == d || it.displayPath.startsWith("$d/") }
        }) {
            "Arsip berisi resource terenkripsi >=16MB yang ukurannya tidak dapat " +
                "dipertahankan dengan aman saat rebuild. Hapus entry itu atau gunakan arsip lain."
        }
        require(deletions.all { d -> d in originalPaths || originalPaths.any { effectivePath(it) == d } }) { "Delete menunjuk path yang tidak ada." }
        require(replacements.keys.intersect(deletions).isEmpty()) { "Path tidak boleh di-replace dan di-delete sekaligus." }

        val root = Node("", "", true, null, null)
        val dirs = mutableMapOf("" to root)

        // Buat folder perantara yang belum ada (termasuk a/b/c) untuk
        // additions. Folder yang sudah ada dengan beda kapitalisasi
        // dipakai ulang; bentrok dengan file yang sudah ada ditolak.
        fun ensureDir(dirPath: String): Node {
            if (dirPath.isEmpty()) return root
            dirs[dirPath]?.let { return it }
            // Cari folder yang sama dengan kapitalisasi berbeda.
            val existingKey = dirs.keys.firstOrNull { it.equals(dirPath, ignoreCase = true) }
            if (existingKey != null) return dirs.getValue(existingKey)
            val parentPath = dirPath.substringBeforeLast('/', "")
            val name = dirPath.substringAfterLast('/')
            require(name.isNotBlank() && name != "." && name != "..") {
                "Nama folder tujuan tidak valid: $dirPath"
            }
            val parentNode = ensureDir(parentPath)
            val clash = parentNode.children.firstOrNull { it.name.equals(name, ignoreCase = true) }
            if (clash != null) {
                require(clash.directory) {
                    "Folder tujuan bentrok dengan file yang sudah ada: $dirPath"
                }
                dirs[dirPath] = clash
                return clash
            }
            val node = Node(name, dirPath, true, null, null)
            parentNode.children.add(node)
            dirs[dirPath] = node
            return node
        }

        // Reconstruct directory nodes from the parsed paths.
        for (entry in originalDirs.sortedBy { it.displayPath.count { ch -> ch == '/' } }) {
            val path = effectivePath(entry.displayPath)
            if (deletions.any { path == it || path.startsWith("$it/") ||
                entry.displayPath == it || entry.displayPath.startsWith("$it/") }) continue
            val parent = path.substringBeforeLast('/', "")
            val name = path.substringAfterLast('/')
            val parentNode = dirs[parent] ?: throw IllegalArgumentException("Parent folder hilang: $parent")
            val node = Node(name, path, true, entry, null)
            parentNode.children.add(node)
            dirs[path] = node
        }

        for (entry in originalFiles) {
            val path = effectivePath(entry.displayPath)
            if (deletions.any { path == it || path.startsWith("$it/") ||
                entry.displayPath == it || entry.displayPath.startsWith("$it/") }) continue
            val parent = path.substringBeforeLast('/', "")
            val name = path.substringAfterLast('/')
            val parentNode = dirs[parent] ?: throw IllegalArgumentException("Parent folder hilang: $parent")
            parentNode.children.add(Node(name, path, false, entry,
                replacements[path] ?: replacements[entry.displayPath]))
        }

        // Folder baru eksplisit (boleh kosong): dibuat sebagai directory
        // entry walau belum ada file di dalamnya. Folder perantara yang
        // belum ada ikut dibuat. Bentrok dengan file/folder yang sudah
        // ada ditolak; path yang sama dengan folder yang ditandai hapus
        // berarti folder itu dibuat ulang dalam keadaan kosong.
        val seenNewFolders = mutableSetOf<String>()
        for (path in newFolders) {
            require(
                path.isNotBlank() && !path.startsWith("/") && !path.endsWith("/") &&
                    !path.contains('\\') &&
                    path.split('/').none { it.isBlank() || it == "." || it == ".." }
            ) {
                "Path folder baru tidak valid: $path"
            }
            require(seenNewFolders.add(path.lowercase())) {
                "Folder baru duplikat: $path"
            }
            require(deletions.none { path.startsWith("$it/") }) {
                "Folder baru berada di dalam folder yang dihapus: $path"
            }
            val existing = sourceArchive.entries.firstOrNull {
                it.index != 0 && effectivePath(it.displayPath).equals(path, ignoreCase = true)
            }
            require(existing == null || deletions.any { it.equals(path, ignoreCase = true) }) {
                if (existing?.kind == RpfEntryKind.DIRECTORY) "Folder sudah ada: $path"
                else "Nama folder bentrok dengan file yang sudah ada: $path"
            }
            ensureDir(path)
        }

        for ((path, file) in additions) {
            require(file.isFile) { "File tambahan tidak ditemukan: $path" }
            require(
                path.isNotBlank() && !path.startsWith("/") && !path.endsWith("/") &&
                    !path.contains('\\') &&
                    path.split('/').none { it.isBlank() || it == "." || it == ".." }
            ) {
                "Path tambahan tidak valid: $path"
            }
            val name = path.substringAfterLast('/')
            require(name.isNotBlank()) { "Nama file tambahan kosong: $path" }
            require(originalPaths.none { effectivePath(it).equals(path, ignoreCase = true) } || deletions.any { path == it || path.startsWith("$it/") }) {
                "Path sudah ada: $path"
            }
            // Folder tujuan baru dibuat otomatis, termasuk bersarang.
            val parent = path.substringBeforeLast('/', "")
            val parentNode = ensureDir(parent)
            require(parentNode.children.none { it.name.equals(name, ignoreCase = true) }) {
                "Nama file/folder duplikat: $path"
            }
            val node = Node(name, path, false, null, file)
            // File baru .ydd/.ytd/.ymt/.yft wajib resource RSC7 valid:
            // tolak di writer juga, bukan hanya di UI staging, supaya
            // file resource rusak tidak pernah masuk arsip sebagai binary.
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext in setOf("ydd", "ytd", "ymt", "yft")) {
                val header = readResourceHeader(file, path)
                node.systemFlags = header.first
                node.graphicsFlags = header.second
                node.resource = true
            }
            parentNode.children.add(node)
        }

        // v0.7.32: anak tiap direktori WAJIB terurut alfabetis murni
        // (case-insensitive, folder dan file campur menurut nama).
        // Game mencari entry dengan asumsi urutan alfabetis ini
        // (binary search): rename x64 -> android di tempat membuat
        // root tidak alfabetis (content.xml, data, setup2.xml,
        // android) sehingga android/vehicles.rpf tidak ditemukan
        // game walau ada. Ini BUKAN pengurutan folder-dulu v0.7.2
        // yang menghilangkan tato; arsip RAGE valid memang sudah
        // alfabetis, jadi replace saja pada arsip valid tidak
        // mengubah urutan dan hasil rebuild tetap byte-identik
        // (terbukti fixture ped_sp_overlay_txds).
        // Breadth-first flattening keeps every directory's direct
        // children contiguous.
        val flat = mutableListOf<Node>()
        val queue = ArrayDeque<Node>()
        flat.add(root)
        queue.add(root)
        while (queue.isNotEmpty()) {
            val dir = queue.removeFirst()
            dir.children.sortWith(
                compareBy<Node>({ it.name.lowercase() }, { it.originalIndex })
            )
            dir.firstChild = if (dir.children.isEmpty()) 0 else flat.size
            dir.childCount = dir.children.size
            flat.addAll(dir.children)
            dir.children.filter { it.directory }.forEach(queue::addLast)
        }
        require(flat.size <= 1_000_000) { "Jumlah entry melewati batas aman." }

        // Tabel nama UTF-8 NUL-terminated dengan deduplikasi, file-first.
        // Name offset file/resource hanya 16-bit di TOC RPF7, sedangkan
        // directory 32-bit. Arsip besar (mis. streamedpeds_players.rpf)
        // punya ribuan file dengan basename berulang antar folder
        // (accs_000_u.ydd di player_one/player_two/dst). Memberi offset
        // berurutan per entry membuat file belakangan melewati 0xFFFF.
        // Jadi: root "" dulu (offset 0), lalu nama file/resource unik,
        // baru nama directory unik. Basename yang sama berbagi satu offset.
        val names = java.io.ByteArrayOutputStream()
        val nameOffsets = HashMap<String, Int>()
        fun internName(name: String): Int {
            nameOffsets[name]?.let { return it }
            val offset = names.size()
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            names.write(nameBytes)
            names.write(0)
            nameOffsets[name] = offset
            return offset
        }
        internName("")
        // v0.7.2: nama lama di-intern menurut urutan offset aslinya
        // agar tabel nama hasil rebuild sama seperti sumber.
        val existingNames = flat.mapNotNull { node ->
            node.original?.let { if (it.nameOffset >= 0L) it.nameOffset to node.name else null }
        }.distinctBy { it.second }.sortedBy { it.first }
        for ((_, name) in existingNames) if (name.isNotEmpty()) internName(name)
        val uniqueFileNames = flat.filter { !it.directory }.map { it.name }.distinct()
        for (name in uniqueFileNames) {
            require(name.isNotEmpty()) { "Nama entry kosong." }
            val offset = internName(name)
            require(offset <= 0xFFFF) {
                "Nama file unik melewati batas offset 16-bit RPF7: " +
                    "${uniqueFileNames.size} nama file unik, offset nama " +
                    "'$name' = $offset (>65535). Arsip ini tidak dapat " +
                    "di-rebuild tanpa memecahnya menjadi beberapa pack."
            }
        }
        for (node in flat) {
            if (node.directory && node !== root) {
                require(node.name.isNotEmpty()) { "Nama entry kosong." }
                internName(node.name)
            }
        }
        for (node in flat) {
            node.nameOffset = nameOffsets.getValue(node.name)
        }
        // v0.7.2: tabel nama asli RAGE ter-padding ke kelipatan 16
        // byte (fixture ped_sp_overlay_txds.rpf: 1675 -> 1680).
        while (names.size() % 16 != 0) names.write(0)
        val nameBytes = names.toByteArray()
        require(nameBytes.size <= 0x0FFFFFFF) { "Tabel nama terlalu besar." }

        // Reserve header + TOC + names; data starts at next 512-byte boundary.
        val tocBytes = flat.size.toLong() * 16L
        val dataStart = align512(16L + tocBytes + nameBytes.size)
        require(dataStart < (MAX_BLOCK_OFFSET + 1L) * BLOCK) { "Metadata melewati batas offset RPF7." }

        val outFd = destination.fileDescriptor
        Os.ftruncate(outFd, dataStart)

        var cursor = dataStart
        // Perbaikan rebuild arsip besar (mis. update.rpf 1,83 GB yang
        // ditolak melewati batas 4 GiB): arsip port dapat berisi entry
        // alias yang berbagi rentang data sumber yang sama (mis. pohon
        // x64 dan android menunjuk data yang sama). Menulis tiap alias
        // sebagai salinan sendiri menggandakan ukuran hasil rebuild
        // walau arsip aslinya jauh di bawah 4 GiB. Jadi data ditulis
        // mengikuti urutan offset asli (alignment asli terpelihara
        // tanpa padding buangan), entry tak berubah yang rentangnya
        // sudah tertulis memakai ulang offset hasil yang sama seperti
        // di arsip asal, dan file pengganti/tambahan ditulis terakhir.
        // Urutan TOC tetap urutan flat alfabetis di bawah.
        fun sourceStoredLength(node: Node): Long {
            val o = node.original ?: return 0L
            return if (o.kind == RpfEntryKind.RESOURCE) o.storedSize
                else if (o.storedSize == 0L) o.uncompressedSize else o.storedSize
        }
        val writeOrder = flat.filter { !it.directory }.sortedWith(
            compareBy<Node>(
                { if (it.replacement == null && it.original != null) 0 else 1 },
                { it.original?.dataOffset ?: Long.MAX_VALUE },
                { -sourceStoredLength(it) }
            )
        )
        // Rentang sumber terlebar yang sudah tertulis: [mulai, akhir, offset hasil]
        var widestWritten: LongArray? = null
        for (node in writeOrder) {
            val unchanged = node.replacement == null && node.original != null
            if (unchanged) {
                val o = node.original!!
                val len = sourceStoredLength(node)
                val w = widestWritten
                if (len > 0L && w != null && o.dataOffset >= w[0] &&
                    o.dataOffset + len <= w[1]
                ) {
                    node.outputOffset = w[2] + (o.dataOffset - w[0])
                    node.storedSize = o.storedSize
                    node.rawSize = o.uncompressedSize
                    node.systemFlags = o.systemFlags
                    node.graphicsFlags = o.graphicsFlags
                    node.resource = o.kind == RpfEntryKind.RESOURCE
                    node.encryptionType = o.encryptionType
                    continue
                }
            }
            // v0.6.7: pertahankan alignment offset asli entry (cap 64KB).
            // File streaming seperti video Bink (.bik) di update.rpf bisa
            // berada di kelipatan 2048/4096+; menurunkannya ke 512 saat
            // rebuild diduga memicu '[bink1] frame decode failed'.
            val align = preservedAlignment(node.original?.dataOffset ?: 0L)
            cursor = alignUp(cursor, align)
            node.outputOffset = cursor
            val old = node.original
            val replacement = node.replacement
            if (replacement != null) {
      node.encryptionType = 0L
      require(replacement.isFile) { "File staged tidak ditemukan: ${node.path}" }
      if (node.resource) {
          val header = readResourceHeader(replacement, node.path)
          node.systemFlags = header.first
          node.graphicsFlags = header.second
          // RSC7 sudah membawa kompresi resource di dalam formatnya.
          // Salin seluruh file; untuk >=0xFFFFFF byte ukuran tersamar
          // ditulis ke header salinan di arsip (file staged tidak diubah).
          node.storedSize = replacement.length()
          node.rawSize = 0L
          copyResourceAt(replacement, outFd, cursor)
      } else if (replacement.length() > MAX_U24 ||
          node.name.endsWith(".rpf", ignoreCase = true) ||
          (old != null && old.storedSize == 0L)) {
          // v0.7.2: arsip nested (.rpf) dan entry binary yang aslinya
          // tersimpan raw tidak boleh di-deflate saat rebuild induk.
          // Arsip nested kecil (<16MB, mis. ped_sp_overlay_txds.rpf
          // 1,9MB) sebelumnya ter-deflate dan game tidak bisa
          // membacanya sebagai arsip streaming: semua tato hilang
          // walau isi tidak berubah. Arsip nested besar lolos hanya
          // karena cabang >MAX_U24 ini.
          // Pengganti binary besar (mis. nested RPF hasil rebuild >16MB,
          // termasuk arsip induk >400MB): hasil deflate tidak akan muat
          // di field compressed-size 24-bit, jadi jangan deflate seluruh
          // file hanya untuk membuangnya. Simpan raw, storedSize=0.
          node.rawSize = replacement.length()
          require(node.rawSize <= MAX_U32) { "File terlalu besar untuk ukuran entry RPF7." }
          node.storedSize = 0
          copyFileAt(replacement, outFd, cursor)
      } else {
          node.rawSize = replacement.length()
          require(node.rawSize <= MAX_U32) { "File terlalu besar untuk ukuran entry RPF7." }
          val compressed = File.createTempFile("rpf-deflate-", ".tmp", replacement.parentFile)
          try {
              compressRaw(replacement, compressed)
              if (compressed.length() < replacement.length() && compressed.length() <= MAX_U24) {
                  node.storedSize = compressed.length()
                  copyFileAt(compressed, outFd, cursor)
              } else {
                  node.storedSize = 0
                  node.rawSize = replacement.length()
                  copyFileAt(replacement, outFd, cursor)
              }
          } finally { compressed.delete() }
      }
  } else {
      require(old != null) { "Entry tidak memiliki sumber data." }
      val storedLength = if (old.kind == RpfEntryKind.RESOURCE) old.storedSize
          else if (old.storedSize == 0L) old.uncompressedSize else old.storedSize
      node.storedSize = old.storedSize
      node.rawSize = old.uncompressedSize
      node.systemFlags = old.systemFlags
      node.graphicsFlags = old.graphicsFlags
      node.resource = old.kind == RpfEntryKind.RESOURCE
      node.encryptionType = old.encryptionType
      copyRangeAt(source, old.dataOffset, storedLength, outFd, cursor)
  }
  val storedLength = if (node.resource || node.storedSize != 0L) node.storedSize else node.rawSize
            if (unchanged) {
                val o = node.original!!
                val end = o.dataOffset + storedLength
                val w = widestWritten
                if (storedLength > 0L && (w == null || end > w[1])) {
                    widestWritten = longArrayOf(o.dataOffset, end, node.outputOffset)
                }
            }
            cursor = align512(cursor + storedLength)
            require(cursor / BLOCK <= MAX_BLOCK_OFFSET) {
                "Rebuild melewati batas offset RPF7 sekitar 4 GiB. Pecah arsip menjadi beberapa pack."
            }
        }

        // Build TOC after all offsets are known.
        val toc = ByteBuffer.allocate(tocBytes.toInt()).order(ByteOrder.LITTLE_ENDIAN)
        for (node in flat) {
            if (node.directory) {
                putU32(toc, node.nameOffset.toLong())
                putU32(toc, DIR_IDENT)
                putU32(toc, node.firstChild.toLong())
                putU32(toc, node.childCount.toLong())
            } else {
      val offsetBlocks = node.outputOffset / BLOCK
      require(offsetBlocks <= MAX_BLOCK_OFFSET) { "Offset file melewati batas RPF7." }
      putU16(toc, node.nameOffset)
      if (node.resource) {
          require(node.storedSize >= 16L && node.storedSize <= MAX_RESOURCE_SIZE) {
              "Ukuran resource RSC7 tidak valid atau melewati batas praktis 1 GB."
          }
          putU24(toc, minOf(node.storedSize, MAX_U24))
          putU24(toc, offsetBlocks or 0x800000L)
          putU32(toc, node.systemFlags)
          putU32(toc, node.graphicsFlags)
      } else {
          val stored = node.storedSize
          require(stored == 0L || stored <= MAX_U24) { "Compressed size melewati 24-bit." }
          require(node.rawSize <= MAX_U32) { "Uncompressed size melewati 32-bit." }
          putU24(toc, stored)
          putU24(toc, offsetBlocks)
          putU32(toc, node.rawSize)
          putU32(toc, node.encryptionType)
      }
  }
        }

        val header = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        putU32(header, 0x52504637L)
        putU32(header, flat.size.toLong())
        putU32(header, nameBytes.size.toLong())
        // Arsip asal TOC AES (terbuka dengan kunci impor) atau
        // bertanda NG tetapi TOC polos ditulis kembali sebagai
        // OPEN dengan TOC polos, seperti mod OPEN pada umumnya.
        putU32(
            header,
            if (sourceArchive.encryptionTag == 0L) 0L
            else 0x4E45504FL
        )

        writeAt(outFd, 0L, header.array())
        writeAt(outFd, 16L, toc.array())
        writeAt(outFd, 16L + tocBytes, nameBytes)
        Os.ftruncate(outFd, cursor)
        Os.fsync(outFd)
        return Result(flat.size, cursor)
    }



    /**
     * v0.8.0: buat arsip RPF7 OPEN baru dari nol (fitur Konversi
     * ped -> dlc.rpf). files: path di dalam arsip -> file sumber.
     * Resource .ydd/.ytd/.ymt/.yft wajib RSC7 valid dan disalin
     * apa adanya; file binary (xml/meta dan arsip nested .rpf)
     * disimpan raw tanpa deflate, sama seperti dlc.rpf Misaki
     * yang sudah terbukti aman di game Yudha. Anak tiap folder
     * terurut alfabetis seperti rebuild.
     */
    fun create(destination: ParcelFileDescriptor, files: Map<String, File>): Result {
        require(files.isNotEmpty()) { "Tidak ada file untuk dibuatkan arsip." }
        val root = Node("", "", true, null, null)
        val dirs = mutableMapOf("" to root)
        fun ensureDir(dirPath: String): Node {
            if (dirPath.isEmpty()) return root
            dirs[dirPath]?.let { return it }
            val parentPath = dirPath.substringBeforeLast('/', "")
            val name = dirPath.substringAfterLast('/')
            require(name.isNotBlank() && name != "." && name != "..") {
                "Nama folder tujuan tidak valid: $dirPath"
            }
            val parentNode = ensureDir(parentPath)
            val clash = parentNode.children.firstOrNull {
                it.name.equals(name, ignoreCase = true)
            }
            if (clash != null) {
                require(clash.directory) {
                    "Folder tujuan bentrok dengan file: $dirPath"
                }
                dirs[dirPath] = clash
                return clash
            }
            val node = Node(name, dirPath, true, null, null)
            parentNode.children.add(node)
            dirs[dirPath] = node
            return node
        }
        for ((path, file) in files) {
            require(file.isFile) { "File sumber tidak ditemukan: $path" }
            require(
                path.isNotBlank() && !path.startsWith("/") &&
                    !path.endsWith("/") && !path.contains('\\') &&
                    path.split('/').none {
                        it.isBlank() || it == "." || it == ".."
                    }
            ) { "Path file tidak valid: $path" }
            val name = path.substringAfterLast('/')
            val parentNode = ensureDir(path.substringBeforeLast('/', ""))
            require(parentNode.children.none {
                it.name.equals(name, ignoreCase = true)
            }) { "Nama file/folder duplikat: $path" }
            val node = Node(name, path, false, null, file)
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext in setOf("ydd", "ytd", "ymt", "yft")) {
                val header = readResourceHeader(file, path)
                node.systemFlags = header.first
                node.graphicsFlags = header.second
                node.resource = true
            }
            parentNode.children.add(node)
        }
        val flat = mutableListOf<Node>()
        val queue = ArrayDeque<Node>()
        flat.add(root)
        queue.add(root)
        while (queue.isNotEmpty()) {
            val dir = queue.removeFirst()
            dir.children.sortWith(compareBy<Node> { it.name.lowercase() })
            dir.firstChild = if (dir.children.isEmpty()) 0 else flat.size
            dir.childCount = dir.children.size
            flat.addAll(dir.children)
            dir.children.filter { it.directory }.forEach(queue::addLast)
        }
        val names = java.io.ByteArrayOutputStream()
        val nameOffsets = HashMap<String, Int>()
        fun internName(name: String): Int {
            nameOffsets[name]?.let { return it }
            val offset = names.size()
            names.write(name.toByteArray(Charsets.UTF_8))
            names.write(0)
            nameOffsets[name] = offset
            return offset
        }
        internName("")
        for (node in flat) {
            if (!node.directory) {
                require(internName(node.name) <= 0xFFFF) {
                    "Nama file melewati batas offset 16-bit RPF7."
                }
            }
        }
        for (node in flat) {
            if (node.directory && node !== root) internName(node.name)
        }
        for (node in flat) node.nameOffset = nameOffsets.getValue(node.name)
        while (names.size() % 16 != 0) names.write(0)
        val nameBytes = names.toByteArray()
        val tocBytes = flat.size.toLong() * 16L
        val dataStart = align512(16L + tocBytes + nameBytes.size)
        val outFd = destination.fileDescriptor
        Os.ftruncate(outFd, dataStart)
        var cursor = dataStart
        // Perbaikan rebuild arsip besar (mis. update.rpf 1,83 GB yang
        // ditolak melewati batas 4 GiB): arsip port dapat berisi entry
        // alias yang berbagi rentang data sumber yang sama (mis. pohon
        // x64 dan android menunjuk data yang sama). Menulis tiap alias
        // sebagai salinan sendiri menggandakan ukuran hasil rebuild
        // walau arsip aslinya jauh di bawah 4 GiB. Jadi data ditulis
        // mengikuti urutan offset asli (alignment asli terpelihara
        // tanpa padding buangan), entry tak berubah yang rentangnya
        // sudah tertulis memakai ulang offset hasil yang sama seperti
        // di arsip asal, dan file pengganti/tambahan ditulis terakhir.
        // Urutan TOC tetap urutan flat alfabetis di bawah.
        fun sourceStoredLength(node: Node): Long {
            val o = node.original ?: return 0L
            return if (o.kind == RpfEntryKind.RESOURCE) o.storedSize
                else if (o.storedSize == 0L) o.uncompressedSize else o.storedSize
        }
        val writeOrder = flat.filter { !it.directory }.sortedWith(
            compareBy<Node>(
                { if (it.replacement == null && it.original != null) 0 else 1 },
                { it.original?.dataOffset ?: Long.MAX_VALUE },
                { -sourceStoredLength(it) }
            )
        )
        // Rentang sumber terlebar yang sudah tertulis: [mulai, akhir, offset hasil]
        var widestWritten: LongArray? = null
        for (node in writeOrder) {
            val unchanged = node.replacement == null && node.original != null
            if (unchanged) {
                val o = node.original!!
                val len = sourceStoredLength(node)
                val w = widestWritten
                if (len > 0L && w != null && o.dataOffset >= w[0] &&
                    o.dataOffset + len <= w[1]
                ) {
                    node.outputOffset = w[2] + (o.dataOffset - w[0])
                    node.storedSize = o.storedSize
                    node.rawSize = o.uncompressedSize
                    node.systemFlags = o.systemFlags
                    node.graphicsFlags = o.graphicsFlags
                    node.resource = o.kind == RpfEntryKind.RESOURCE
                    node.encryptionType = o.encryptionType
                    continue
                }
            }
            val file = node.replacement
                ?: throw IllegalArgumentException("Entry tanpa sumber: ${node.path}")
            cursor = align512(cursor)
            node.outputOffset = cursor
            node.encryptionType = 0L
            if (node.resource) {
                node.storedSize = file.length()
                node.rawSize = 0L
                copyResourceAt(file, outFd, cursor)
            } else {
                node.rawSize = file.length()
                require(node.rawSize <= MAX_U32) {
                    "File terlalu besar untuk ukuran entry RPF7: ${node.path}"
                }
                node.storedSize = 0L
                copyFileAt(file, outFd, cursor)
            }
            val storedLength =
                if (node.resource) node.storedSize else node.rawSize
            cursor = align512(cursor + storedLength)
            require(cursor / BLOCK <= MAX_BLOCK_OFFSET) {
                "Arsip melewati batas offset RPF7 sekitar 4 GiB."
            }
        }
        val toc = ByteBuffer.allocate(tocBytes.toInt())
            .order(ByteOrder.LITTLE_ENDIAN)
        for (node in flat) {
            if (node.directory) {
                putU32(toc, node.nameOffset.toLong())
                putU32(toc, DIR_IDENT)
                putU32(toc, node.firstChild.toLong())
                putU32(toc, node.childCount.toLong())
            } else {
                val offsetBlocks = node.outputOffset / BLOCK
                require(offsetBlocks <= MAX_BLOCK_OFFSET) {
                    "Offset file melewati batas RPF7."
                }
                putU16(toc, node.nameOffset)
                if (node.resource) {
                    require(
                        node.storedSize >= 16L &&
                            node.storedSize <= MAX_RESOURCE_SIZE
                    ) { "Ukuran resource RSC7 tidak valid: ${node.path}" }
                    putU24(toc, minOf(node.storedSize, MAX_U24))
                    putU24(toc, offsetBlocks or 0x800000L)
                    putU32(toc, node.systemFlags)
                    putU32(toc, node.graphicsFlags)
                } else {
                    putU24(toc, 0L)
                    putU24(toc, offsetBlocks)
                    putU32(toc, node.rawSize)
                    putU32(toc, 0L)
                }
            }
        }
        val header = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        putU32(header, 0x52504637L)
        putU32(header, flat.size.toLong())
        putU32(header, nameBytes.size.toLong())
        putU32(header, 0x4E45504FL) // OPEN, sama seperti dlc Misaki
        writeAt(outFd, 0L, header.array())
        writeAt(outFd, 16L, toc.array())
        writeAt(outFd, 16L + tocBytes, nameBytes)
        Os.ftruncate(outFd, cursor)
        Os.fsync(outFd)
        return Result(flat.size, cursor)
    }

    /** Baca header RSC7 16 byte; kembalikan systemFlags to graphicsFlags. */
    private fun readResourceHeader(file: File, path: String): Pair<Long, Long> {
        require(file.length() >= 16L) {
            "File resource terlalu kecil, harus RSC7 valid minimal 16 byte: $path (${file.length()} byte)"
        }
        require(file.length() <= MAX_RESOURCE_SIZE) {
            "Ukuran resource ${file.length()} byte melewati batas praktis 1 GB per resource: $path"
        }
        val header = ByteArray(16)
        FileInputStream(file).use { input ->
            var read = 0
            while (read < header.size) {
                val n = input.read(header, read, header.size - read)
                require(n > 0) { "Header RSC7 tidak lengkap: $path" }
                read += n
            }
        }
        val hb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        require((hb.int.toLong() and MAX_U32) == 0x37435352L) {
            "File $path bukan resource RSC7 valid (magic RSC7 tidak ditemukan)."
        }
        val version = hb.int.toLong() and MAX_U32
        val sysFlags = hb.int.toLong() and MAX_U32
        val gfxFlags = hb.int.toLong() and MAX_U32
        require((sysFlags ushr 28) != 9L && (gfxFlags ushr 28) != 9L) {
            "Resource RSC7 terenkripsi belum didukung: $path"
        }
        // Byte header [5] dan [7] dipakai encoding ukuran tersamar untuk
        // resource besar; versi >=256 akan hilang, jadi tolak dengan jelas.
        require(file.length() < MAX_U24 || version < 256L) {
            "Versi RSC7 $version pada resource besar tidak dapat dipertahankan " +
                "persis pada encoding ukuran RPF7: $path"
        }
        return sysFlags to gfxFlags
    }

    private fun copyResourceAt(file: File, fd: java.io.FileDescriptor, offset: Long) {
        copyFileAt(file, fd, offset)
        val size = file.length()
        if (size >= MAX_U24) {
            // Ukuran asli tersamar: [7]=byte0, [14]=byte1, [5]=byte2, [2]=byte3.
            writeAt(fd, offset + 7, byteArrayOf((size and 0xFF).toByte()))
            writeAt(fd, offset + 14, byteArrayOf(((size shr 8) and 0xFF).toByte()))
            writeAt(fd, offset + 5, byteArrayOf(((size shr 16) and 0xFF).toByte()))
            writeAt(fd, offset + 2, byteArrayOf(((size shr 24) and 0xFF).toByte()))
        }
    }

    private fun compressRaw(input: File, output: File) {
        FileInputStream(input).use { src ->
            FileOutputStream(output).use { dst ->
                val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
                DeflaterOutputStream(dst, deflater, 64 * 1024).use { def ->
                    src.copyTo(def, 64 * 1024)
                }
                deflater.end()
            }
        }
    }

    private fun copyFileAt(file: File, fd: java.io.FileDescriptor, offset: Long) {
        FileInputStream(file).use { input ->
            copyStreamAt(input, fd, offset, file.length())
        }
    }

    private fun copyRangeAt(
        pfd: ParcelFileDescriptor,
        sourceOffset: Long,
        length: Long,
        destination: java.io.FileDescriptor,
        destinationOffset: Long
    ) {
        val buffer = ByteArray(1024 * 1024)
        var copied = 0L
        while (copied < length) {
            val amount = minOf(buffer.size.toLong(), length - copied).toInt()
            val bb = ByteBuffer.wrap(buffer, 0, amount)
            val n = Os.pread(pfd.fileDescriptor, bb, sourceOffset + copied)
            require(n > 0) { "Data sumber terpotong." }
            writeAt(destination, destinationOffset + copied, buffer, n)
            copied += n
        }
    }

    private fun copyStreamAt(input: FileInputStream, fd: java.io.FileDescriptor, offset: Long, length: Long) {
        val buffer = ByteArray(1024 * 1024)
        var copied = 0L
        while (copied < length) {
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), length - copied).toInt())
            require(n > 0) { "File staged terpotong." }
            writeAt(fd, offset + copied, buffer, n)
            copied += n
        }
    }

    private fun writeAt(fd: java.io.FileDescriptor, offset: Long, bytes: ByteArray) {
        writeAt(fd, offset, bytes, bytes.size)
    }

    private fun writeAt(fd: java.io.FileDescriptor, offset: Long, bytes: ByteArray, length: Int) {
        val buffer = ByteBuffer.wrap(bytes, 0, length)
        var pos = offset
        while (buffer.hasRemaining()) {
            val n = Os.pwrite(fd, buffer, pos)
            require(n > 0) { "Gagal menulis output RPF." }
            pos += n.toLong()
        }
    }

    private fun align512(value: Long): Long = (value + BLOCK - 1L) and (BLOCK - 1L).inv()

    /** Alignment terbesar (pangkat dua, maks 64KB, min 512) yang membagi offset asli. */
    internal fun preservedAlignment(originalOffset: Long): Long {
        if (originalOffset <= 0L) return BLOCK
        var align = BLOCK
        while (align < 65536L && originalOffset % (align * 2) == 0L) align *= 2
        return align
    }

    private fun alignUp(value: Long, align: Long): Long =
        if (align <= BLOCK) align512(value) else (value + align - 1L) and (align - 1L).inv()

    private fun putU16(b: ByteBuffer, value: Int) { require(value in 0..0xFFFF); b.putShort(value.toShort()) }
    private fun putU24(b: ByteBuffer, value: Long) {
        require(value in 0..MAX_U24)
        b.put((value and 0xFF).toByte())
        b.put(((value shr 8) and 0xFF).toByte())
        b.put(((value shr 16) and 0xFF).toByte())
    }
    private fun putU32(b: ByteBuffer, value: Long) {
        require(value in 0..MAX_U32)
        b.putInt(value.toInt())
    }
}
