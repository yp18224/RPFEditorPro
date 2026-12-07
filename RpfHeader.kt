package com.example.rpfeditor

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class RpfHeader(
    val magic: String,
    val entryCount: Long,
    val nameTableField: Long,
    val encryptionTag: Long,
    val fileLength: Long
) {
    val nameTableLength: Long get() = nameTableField and 0x0FFFFFFFL
    val encryptionName: String get() = when (encryptionTag) {
        0L -> "NONE"
        0x4E45504FL -> "OPEN"
        0x0FFFFFF9L -> "AES"
        0x0FEFFFFFL -> "NG"
        else -> "Unknown (0x${encryptionTag.toString(16)})"
    }
}

object RpfHeaderReader {
    /**
     * Reads only the 16-byte header. File length is Long so files >2 GB
     * are not truncated by a 32-bit size value.
     */
    fun read(fd: android.os.ParcelFileDescriptor, fileLength: Long): RpfHeader {
        require(fileLength >= 16L) { "File terlalu kecil untuk header RPF." }
        // Use positional reads without wrapping the descriptor in a stream:
        // closing a FileInputStream would also close the caller-owned PFD.
        val bytes = ByteArray(16)
        val buffer = ByteBuffer.wrap(bytes)
        var position = 0L
        while (buffer.hasRemaining()) {
            val count = android.system.Os.pread(fd.fileDescriptor, buffer, position)
            require(count > 0) { "Header RPF terpotong saat dibaca." }
            position += count.toLong()
        }
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val version = b.int.toLong() and 0xFFFFFFFFL
        val entries = b.int.toLong() and 0xFFFFFFFFL
        val names = b.int.toLong() and 0xFFFFFFFFL
        val encryption = b.int.toLong() and 0xFFFFFFFFL
        val magic = when (version) {
            0x52504637L -> "RPF7"
            0x52504638L -> "RPF8"
            else -> "Unknown (0x${version.toString(16)})"
        }
        return RpfHeader(magic, entries, names, encryption, fileLength)
    }
}
