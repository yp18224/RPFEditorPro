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
 * Supports only NONE/OPEN TOCs and ordinary binary entries. It refuses resource
 * entries, encrypted payloads, oversized names/tables, and data offsets outside
 * RPF7's 23-bit 512-byte block address space.
 *
 * Inputs are staged as files in app-private storage; the writer never buffers
 * a whole archive or whole entry in memory.
 */
object Rpf7Writer {
    private const val DIR_IDENT = 0x7FFFFF00L
    private const val BLOCK = 512L
    private const val MAX_BLOCK_OFFSET = 0x7FFFFFL
    private const val MAX_U24 = 0xFFFFFFL
    private const val MAX_U32 = 0xFFFFFFFFL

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
        var rawSize: Long = 0
    )

    /**
     * Rebuild an archive from an existing parsed archive and a staged change set.
     *
     * replacements: path -> staged replacement file
     * additions: path -> staged new file
     * deletions: paths to remove
     *
     * Destination must be an already-created seekable ParcelFileDescriptor opened "rw".
     */
    fun rebuild(
        source: ParcelFileDescriptor,
        sourceArchive: Rpf7Archive,
        destination: ParcelFileDescriptor,
        replacements: Map<String, File>,
        additions: Map<String, File>,
        deletions: Set<String>
    ): Result {
        require(sourceArchive.encryptionTag == 0L || sourceArchive.encryptionTag == 0x4E45504FL) {
            "Writer hanya mendukung TOC NONE/OPEN."
        }
        require(sourceArchive.entries.none { it.kind == RpfEntryKind.RESOURCE }) {
            "Arsip berisi resource RSC7. Rebuild ditolak agar metadata resource tidak rusak."
        }
        require(sourceArchive.entries.none { it.encrypted }) {
            "Arsip berisi payload terenkripsi. Rebuild ditolak."
        }

        val originalFiles = sourceArchive.entries.filter { it.kind == RpfEntryKind.BINARY }
        val originalDirs = sourceArchive.entries.filter { it.kind == RpfEntryKind.DIRECTORY && it.displayPath.isNotEmpty() }
        val originalFilePaths = originalFiles.map { it.displayPath }.toSet()
        val originalPaths = originalFilePaths + originalDirs.map { it.displayPath }
        require(replacements.keys.all { it in originalFilePaths }) {
            "Replace hanya boleh menunjuk file binary yang ada."
        }
        require(deletions.all { it in originalPaths }) { "Delete menunjuk path yang tidak ada." }
        require(replacements.keys.intersect(deletions).isEmpty()) { "Path tidak boleh di-replace dan di-delete sekaligus." }

        val root = Node("", "", true, null, null)
        val dirs = mutableMapOf("" to root)

        // Reconstruct directory nodes from the parsed paths.
        for (entry in originalDirs.sortedBy { it.displayPath.count { ch -> ch == '/' } }) {
            val path = entry.displayPath
            if (deletions.any { path == it || path.startsWith("$it/") }) continue
            val parent = path.substringBeforeLast('/', "")
            val name = path.substringAfterLast('/')
            val parentNode = dirs[parent] ?: throw IllegalArgumentException("Parent folder hilang: $parent")
            val node = Node(name, path, true, entry, null)
            parentNode.children.add(node)
            dirs[path] = node
        }

        for (entry in originalFiles) {
            val path = entry.displayPath
            if (deletions.any { path == it || path.startsWith("$it/") }) continue
            val parent = path.substringBeforeLast('/', "")
            val name = path.substringAfterLast('/')
            val parentNode = dirs[parent] ?: throw IllegalArgumentException("Parent folder hilang: $parent")
            parentNode.children.add(Node(name, path, false, entry, replacements[path]))
        }

        for ((path, file) in additions) {
            require(file.isFile) { "File tambahan tidak ditemukan: $path" }
            require(path.isNotBlank() && !path.startsWith("/") && !path.split('/').any { it == ".." || it.isBlank() }) {
                "Path tambahan tidak valid: $path"
            }
            require(path !in originalPaths || deletions.any { path == it || path.startsWith("$it/") }) {
                "Path sudah ada: $path"
            }
            val parent = path.substringBeforeLast('/', "")
            val name = path.substringAfterLast('/')
            val parentNode = dirs[parent] ?: throw IllegalArgumentException("Folder tujuan belum ada: $parent")
            require(parentNode.children.none { it.name.equals(name, ignoreCase = true) }) {
                "Nama file/folder duplikat: $path"
            }
            parentNode.children.add(Node(name, path, false, null, file))
        }

        // Breadth-first flattening keeps every directory's direct children contiguous.
        val flat = mutableListOf<Node>()
        val queue = ArrayDeque<Node>()
        flat.add(root)
        queue.add(root)
        while (queue.isNotEmpty()) {
            val dir = queue.removeFirst()
            dir.children.sortWith(compareBy<Node>({ !it.directory }, { it.name.lowercase() }))
            dir.firstChild = flat.size
            dir.childCount = dir.children.size
            flat.addAll(dir.children)
            dir.children.filter { it.directory }.forEach(queue::addLast)
        }
        require(flat.size <= 1_000_000) { "Jumlah entry melewati batas aman." }

        // Create UTF-8 NUL-terminated name table and 16-bit file name offsets.
        val names = java.io.ByteArrayOutputStream()
        for (node in flat) {
            node.nameOffset = names.size()
            val nameBytes = node.name.toByteArray(Charsets.UTF_8)
            require(node.nameOffset <= 0xFFFF) { "Name offset melewati batas 16-bit RPF7." }
            require(nameBytes.isNotEmpty() || node === root) { "Nama entry kosong." }
            names.write(nameBytes)
            names.write(0)
        }
        val nameBytes = names.toByteArray()
        require(nameBytes.size <= 0x0FFFFFFF) { "Tabel nama terlalu besar." }

        // Reserve header + TOC + names; data starts at next 512-byte boundary.
        val tocBytes = flat.size.toLong() * 16L
        val dataStart = align512(16L + tocBytes + nameBytes.size)
        require(dataStart < (MAX_BLOCK_OFFSET + 1L) * BLOCK) { "Metadata melewati batas offset RPF7." }

        val outFd = destination.fileDescriptor
        Os.ftruncate(outFd, dataStart)

        var cursor = dataStart
        for (node in flat) {
            if (node.directory) continue
            node.outputOffset = cursor
            val old = node.original
            val replacement = node.replacement
            if (replacement != null) {
                require(replacement.isFile) { "File staged tidak ditemukan: ${node.path}" }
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
                } finally {
                    compressed.delete()
                }
            } else {
                require(old != null) { "Entry tidak memiliki sumber data." }
                val storedLength = if (old.storedSize == 0L) old.uncompressedSize else old.storedSize
                node.storedSize = old.storedSize
                node.rawSize = old.uncompressedSize
                copyRangeAt(source, old.dataOffset, storedLength, outFd, cursor)
            }
            val storedLength = if (node.storedSize == 0L) node.rawSize else node.storedSize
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
                val stored = node.storedSize
                require(stored == 0L || stored <= MAX_U24) { "Compressed size melewati 24-bit." }
                require(node.rawSize <= MAX_U32) { "Uncompressed size melewati 32-bit." }
                putU16(toc, node.nameOffset)
                putU24(toc, stored)
                putU24(toc, offsetBlocks)
                putU32(toc, node.rawSize)
                putU32(toc, 0L)
            }
        }

        val header = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        putU32(header, 0x52504637L)
        putU32(header, flat.size.toLong())
        putU32(header, nameBytes.size.toLong())
        putU32(header, sourceArchive.encryptionTag)

        writeAt(outFd, 0L, header.array())
        writeAt(outFd, 16L, toc.array())
        writeAt(outFd, 16L + tocBytes, nameBytes)
        Os.ftruncate(outFd, cursor)
        Os.fsync(outFd)
        return Result(flat.size, cursor)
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
            writeAt(destination, destinationOffset + copied, buffer.copyOf(n))
            copied += n
        }
    }

    private fun copyStreamAt(input: FileInputStream, fd: java.io.FileDescriptor, offset: Long, length: Long) {
        val buffer = ByteArray(1024 * 1024)
        var copied = 0L
        while (copied < length) {
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), length - copied).toInt())
            require(n > 0) { "File staged terpotong." }
            writeAt(fd, offset + copied, if (n == buffer.size) buffer else buffer.copyOf(n))
            copied += n
        }
    }

    private fun writeAt(fd: java.io.FileDescriptor, offset: Long, bytes: ByteArray) {
        val buffer = ByteBuffer.wrap(bytes)
        var pos = offset
        while (buffer.hasRemaining()) {
            val n = Os.pwrite(fd, buffer, pos)
            require(n > 0) { "Gagal menulis output RPF." }
            pos += n.toLong()
        }
    }

    private fun align512(value: Long): Long = (value + BLOCK - 1L) and (BLOCK - 1L).inv()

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
