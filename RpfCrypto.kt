package com.example.rpfeditor

import java.io.InputStream
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * Dekripsi entry RPF7 terenkripsi AES.
 *
 * Format terdokumentasi (CodeWalker GTACrypto): AES-256, ECB, tanpa
 * padding, satu putaran; hanya blok 16 byte utuh yang ditransformasi,
 * sisa byte di ekor dibiarkan apa adanya. Data didekripsi SEBELUM
 * inflate deflate.
 *
 * Kunci AES game TIDAK dibundel di aplikasi ini. Pengguna mengimpor
 * kunci dari instalasinya sendiri lewat Menu pilihan; kunci disimpan
 * di penyimpanan privat aplikasi dan tidak pernah ditampilkan.
 * Enkripsi NG membutuhkan tabel dekripsi dari memori game yang
 * berjalan dan tidak didukung di sini.
 */
object RpfCrypto {
    @Volatile var aesKey: ByteArray? = null

    fun hasKey(): Boolean = aesKey?.size == 32

    /** Terima 32 byte mentah atau teks hex 64 karakter. */
    fun parseKeyFile(bytes: ByteArray): ByteArray? {
        if (bytes.size == 32) return bytes.copyOf()
        val text = String(bytes, Charsets.UTF_8).trim()
            .replace(Regex("[^0-9a-fA-F]"), "")
        if (text.length != 64) return null
        return ByteArray(32) { i ->
            text.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun cipher(mode: Int, key: ByteArray): Cipher =
        Cipher.getInstance("AES/ECB/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"))
        }

    /** Transformasi blok 16 byte utuh; ekor <16 byte apa adanya. */
    fun transform(data: ByteArray, key: ByteArray, encrypt: Boolean): ByteArray {
        val whole = data.size - data.size % 16
        if (whole == 0) return data.copyOf()
        val c = cipher(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, key)
        val out = data.copyOf()
        val done = c.doFinal(data, 0, whole, out, 0)
        require(done == whole) { "Transformasi AES tidak lengkap." }
        return out
    }

    fun decrypt(data: ByteArray, key: ByteArray): ByteArray =
        transform(data, key, encrypt = false)

    fun encrypt(data: ByteArray, key: ByteArray): ByteArray =
        transform(data, key, encrypt = true)

    /**
     * Stream dekripsi AES-ECB: membaca sumber dalam kelipatan 16 byte,
     * ekor terakhir (<16 byte) diteruskan apa adanya.
     */
    class DecryptingInputStream(
        private val source: InputStream,
        key: ByteArray,
        private val totalLength: Long
    ) : InputStream() {
        private val cipher = cipher(Cipher.DECRYPT_MODE, key)
        private var remaining = totalLength
        private var buffer = ByteArray(0)
        private var pos = 0

        private fun fill(): Boolean {
            if (pos < buffer.size) return true
            if (remaining <= 0L) return false
            val want = minOf(64L * 1024L, remaining).toInt()
            val raw = ByteArray(want)
            var got = 0
            while (got < want) {
                val n = source.read(raw, got, want - got)
                if (n < 0) break
                got += n
            }
            if (got == 0) { remaining = 0; return false }
            remaining -= got
            val whole = if (remaining == 0L) got - got % 16 else got - got % 16
            buffer = if (whole > 0) {
                val out = raw.copyOf(got)
                cipher.doFinal(raw, 0, whole, out, 0)
                out
            } else raw.copyOf(got)
            pos = 0
            return buffer.isNotEmpty()
        }

        override fun read(): Int {
            if (!fill()) return -1
            return buffer[pos++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (!fill()) return -1
            val n = minOf(len, buffer.size - pos)
            System.arraycopy(buffer, pos, b, off, n)
            pos += n
            return n
        }

        override fun close() = source.close()
    }
}
