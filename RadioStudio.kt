package com.example.rpfeditor

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * v0.9.30 Radio Konverter / AWC Converter (permintaan Yudha),
 * v0.9.31: codec disamakan dengan pemetaan RAGE asli dan
 * Codec 13 port Android ditangani dengan mendeteksi format
 * isi datanya (MP3/AAC/Ogg/Opus) untuk pratinjau dan ganti
 * lagu dari MP3.
 * v0.9.32: ganti lagu dari MP3 kini juga memperbarui jumlah
 * sampel dan sample rate di metadata, jadi durasi lagu baru
 * mengikuti MP3 pilihan, bukan lagu lama.
 * v0.9.33: deteksi isi Codec 13 diperluas (video Yudha:
 * gimme_more.awc RADIO_02_POP masih belum dikenali) - pindai
 * data mentah tag 0x55 selain payload kanal, framing paket
 * u16LE/u16BE/u32LE dalam blok 2048, paket Vorbis, layout
 * catatan chunk alternatif, dan diagnostik hex ditampilkan
 * bila tetap tidak dikenali supaya contohnya bisa diperiksa
 * dari screenshot tanpa menebak.
 *
 * Engine .awc (kontainer ADAT RAGE): membaca daftar stream dan
 * tag-nya (0x76 format, 0x55 data, 0x48 deskriptor stream musik),
 * memutar pratinjau, dan membangun ulang .awc sesudah satu lagu
 * diganti dari MP3. File .awc yang terenkripsi kunci game tidak
 * dibuka di sini; aplikasi menyebut apa adanya bila itu terjadi,
 * tanpa mengarang kunci.
 */
object AwcEngine {
    val ownerMark: String = "RPF Editor Pro - Yudha Pratama"

    // Pemetaan codec RAGE asli: 0 PCM16, 4 IMA ADPCM, 5 XMA2,
    // 7 MPEG (MP3), 8 Vorbis, 11 Opus. Codec 13 muncul di radio
    // port Android Yudha (ashleys_roachclip.awc, 48 kHz stereo);
    // format isinya dideteksi dari data stream-nya sendiri.
    const val CODEC_PCM = 0
    const val CODEC_ADPCM = 4
    const val CODEC_XMA2 = 5
    const val CODEC_MP3 = 7
    const val CODEC_VORBIS = 8
    const val CODEC_OPUS = 11
    const val CODEC_13 = 13
    // Alias lama sebagian file buatan tool lain.
    const val CODEC_ADPCM_ALIAS = 1

    data class Tag(val type: Int, val size: Int, val offset: Int)

    data class FormatInfo(
        val samples: Long,
        val sampleRate: Int,
        val codec: Int,
        val channels: Int
    )

    data class StreamDesc(
        val blockCount: Int,
        val chunkSize: Int,
        val channels: Int,
        val entrySize: Int,
        val channelSamples: Long,
        val sampleRate: Int,
        val codec: Int
    )

    data class StreamInfo(
        val index: Int,
        val id: Long,
        val tags: List<Tag>,
        val format: FormatInfo?,
        val desc: StreamDesc?
    ) {
        val codec: Int get() = desc?.codec ?: format?.codec ?: -1
        val channels: Int
            get() = desc?.channels ?: format?.channels ?: 1
        val sampleRate: Int
            get() = desc?.sampleRate?.takeIf { it > 0 }
                ?: format?.sampleRate ?: 0
        val samples: Long
            get() = desc?.channelSamples?.takeIf { it > 0 }
                ?: format?.samples ?: 0L
        val isStreamed: Boolean get() = desc != null
        fun durationSec(): Double {
            val rate = if (codec == CODEC_OPUS) 48000
                else sampleRate
            if (rate <= 0 || samples <= 0) return 0.0
            val frames = if (desc == null && channels > 1 &&
                codec == CODEC_OPUS
            ) samples / channels else samples
            return frames.toDouble() / rate
        }
    }

    class Awc(
        val bytes: ByteArray,
        val flags: Long,
        val headerSize: Int,
        val tableEnd: Int,
        val streams: List<StreamInfo>
    )

    data class Pcm(
        val sampleRate: Int,
        val channels: Int,
        val samples: ShortArray
    ) {
        val frames: Int
            get() = if (channels > 0) samples.size / channels
                else 0
    }

    fun codecName(codec: Int): String = when (codec) {
        CODEC_PCM -> "PCM"
        CODEC_ADPCM, CODEC_ADPCM_ALIAS -> "ADPCM"
        CODEC_XMA2 -> "XMA2"
        CODEC_MP3 -> "MP3 (MPEG)"
        CODEC_VORBIS -> "Vorbis"
        CODEC_OPUS -> "Opus"
        CODEC_13 -> "Codec 13 (radio Android)"
        2 -> "PCM float"
        else -> "Codec $codec"
    }

    fun isAdpcm(codec: Int): Boolean =
        codec == CODEC_ADPCM || codec == CODEC_ADPCM_ALIAS

    /** Format isi data stream hasil deteksi tanda tangan data. */
    enum class StreamDataFormat {
        MP3, AAC_ADTS, AAC_PACKETS, OGG, OPUS_PACKETS,
        VORBIS_PACKETS, UNKNOWN
    }

    // framing paket dalam blok 2048: 0 tidak ada, 1 u16LE,
    // 2 u16BE, 3 u32LE (panjang paket mendahului paketnya).
    data class DetectedFormat(
        val format: StreamDataFormat,
        val packetBlocked: Boolean,
        val framing: Int = if (packetBlocked) 1 else 0
    )

    private fun u32(b: ByteArray, o: Int): Long {
        if (o < 0 || o + 4 > b.size) return 0L
        return (b[o].toLong() and 0xFF) or
            ((b[o + 1].toLong() and 0xFF) shl 8) or
            ((b[o + 2].toLong() and 0xFF) shl 16) or
            ((b[o + 3].toLong() and 0xFF) shl 24)
    }

    private fun u16(b: ByteArray, o: Int): Int {
        if (o < 0 || o + 2 > b.size) return 0
        return (b[o].toInt() and 0xFF) or
            ((b[o + 1].toInt() and 0xFF) shl 8)
    }

    private fun putU32(b: ByteArray, o: Int, v: Long) {
        if (o < 0 || o + 4 > b.size) return
        b[o] = (v and 0xFF).toByte()
        b[o + 1] = ((v shr 8) and 0xFF).toByte()
        b[o + 2] = ((v shr 16) and 0xFF).toByte()
        b[o + 3] = ((v shr 24) and 0xFF).toByte()
    }

    private fun putU16(b: ByteArray, o: Int, v: Int) {
        if (o < 0 || o + 2 > b.size) return
        b[o] = (v and 0xFF).toByte()
        b[o + 1] = ((v shr 8) and 0xFF).toByte()
    }

    fun parse(bytes: ByteArray): Awc {
        require(bytes.size >= 16) { "File .awc terlalu kecil." }
        val magic = String(bytes, 0, 4, Charsets.US_ASCII)
        require(magic == "ADAT") {
            "Bukan .awc ADAT yang terbaca (awal file \"$magic\"). " +
                "Kemungkinan file ini terenkripsi kunci game; " +
                "Radio Konverter belum bisa membukanya."
        }
        val flags = u32(bytes, 4)
        val count = u32(bytes, 8).toInt()
        val headerSize = u32(bytes, 12).toInt()
        require(count in 0..100_000) {
            "Jumlah stream .awc tidak wajar: $count"
        }
        var pos = 16
        if (flags and 0x00400000L != 0L) pos += 4
        if (flags and 0x00010000L != 0L) pos += count * 2
        if (flags and 0x00200000L != 0L) pos += (count + 1) * 4
        require(pos + count * 4 <= bytes.size) {
            "Tabel stream .awc terpotong."
        }
        val ids = IntArray(count)
        val tagCounts = IntArray(count)
        for (i in 0 until count) {
            val v = u32(bytes, pos + i * 4)
            tagCounts[i] = ((v shr 29) and 7L).toInt()
            ids[i] = (v and 0x1FFFFFFFL).toInt()
        }
        pos += count * 4
        val streams = mutableListOf<StreamInfo>()
        for (i in 0 until count) {
            val tags = mutableListOf<Tag>()
            for (t in 0 until tagCounts[i]) {
                require(pos + 8 <= bytes.size) {
                    "Tabel tag .awc terpotong."
                }
                val lo = u32(bytes, pos)
                val hi = u32(bytes, pos + 4)
                val offset = (lo and 0x0FFFFFFFL).toInt()
                val size = (((lo shr 28) and 0xFL) or
                    ((hi and 0x00FFFFFFL) shl 4)).toInt()
                val type = ((hi shr 24) and 0xFFL).toInt()
                tags.add(Tag(type, size, offset))
                pos += 8
            }
            var format: FormatInfo? = null
            var desc: StreamDesc? = null
            for (tag in tags) {
                if (tag.offset < 0 ||
                    tag.offset + tag.size > bytes.size
                ) continue
                when (tag.type) {
                    0x76 -> if (tag.size >= 30) {
                        format = FormatInfo(
                            samples = u32(bytes, tag.offset),
                            sampleRate = u16(bytes, tag.offset + 8),
                            codec = bytes[tag.offset + 28]
                                .toInt() and 0xFF,
                            channels = (bytes[tag.offset + 29]
                                .toInt() and 0xFF).coerceAtLeast(1)
                        )
                    }
                    0x48 -> if (tag.size >= 12) {
                        val blocks = u32(bytes, tag.offset).toInt()
                        val chunk = u32(bytes, tag.offset + 4).toInt()
                        val chans = u32(bytes, tag.offset + 8)
                            .toInt().coerceIn(1, 32)
                        val entrySize =
                            if (chans > 0 && tag.size > 12)
                                (tag.size - 12) / chans else 0
                        var samples = 0L
                        var rate = 0
                        var codec = -1
                        if (entrySize >= 16) {
                            val e = tag.offset + 12
                            samples = u32(bytes, e + 4)
                            rate = u16(bytes, e + 10)
                            codec = bytes[e + 12].toInt() and 0xFF
                        }
                        desc = StreamDesc(
                            blocks, chunk, chans, entrySize,
                            samples, rate, codec
                        )
                    }
                }
            }
            streams.add(
                StreamInfo(i, ids[i].toLong(), tags, format, desc)
            )
        }
        return Awc(bytes, flags, headerSize, pos, streams)
    }

    private fun tagPayload(awc: Awc, tag: Tag): ByteArray =
        awc.bytes.copyOfRange(
            tag.offset,
            min(awc.bytes.size, tag.offset + tag.size)
        )

    /** Byte data tiap kanal stream musik (0x48+0x55). */
    fun streamedChannelData(
        awc: Awc, stream: StreamInfo
    ): List<ByteArray> {
        val desc = stream.desc ?: return emptyList()
        val dataTag = stream.tags.firstOrNull { it.type == 0x55 }
            ?: return emptyList()
        val chans = desc.channels
        val chunkSize = desc.chunkSize
        if (chunkSize <= 0) return emptyList()
        // Layout catatan kanal dicoba beberapa varian: GTA V
        // memakai catatan 24 byte, jumlah subblok di +4; sebagian
        // format 16 byte; port lain bisa menaruh jumlah di +0.
        // Varian pertama yang masuk akal untuk semua chunk dipakai.
        val layouts = listOf(
            24 to 4, 16 to 4, 24 to 0, 16 to 0, 32 to 4, 32 to 0
        )
        fun countsFor(
            chunkOff: Int, recordSize: Int, countOff: Int,
            block: Int
        ): IntArray? {
            val arr = IntArray(chans)
            for (c in 0 until chans) {
                val v = u32(
                    awc.bytes,
                    chunkOff + c * recordSize + countOff
                ).toInt()
                if (v < 0 || v > 4096) return null
                arr[c] = v
            }
            if (arr.all { it == 0 }) return null
            val header = alignUp(chans * recordSize, 2048)
            if (header + arr.sum() * 2048 > chunkSize &&
                block < desc.blockCount - 1
            ) return null
            return arr
        }
        var chosen: Pair<Int, Int>? = null
        for (layout in layouts) {
            var ok = true
            var checked = 0
            for (block in 0 until min(desc.blockCount, 4)) {
                val chunkOff = dataTag.offset + block * chunkSize
                if (chunkOff >= awc.bytes.size) break
                checked++
                if (countsFor(
                        chunkOff, layout.first, layout.second,
                        block
                    ) == null
                ) { ok = false; break }
            }
            if (ok && checked > 0) { chosen = layout; break }
        }
        val (recordSize, countOff) = chosen ?: return emptyList()
        val outs = Array(chans) { ByteArrayOutputStream() }
        for (block in 0 until desc.blockCount) {
            val chunkOff = dataTag.offset + block * chunkSize
            if (chunkOff >= awc.bytes.size) break
            val counts = countsFor(
                chunkOff, recordSize, countOff, block
            ) ?: break
            var p = chunkOff + alignUp(chans * recordSize, 2048)
            for (c in 0 until chans) {
                val len = counts[c] * 2048
                val end = min(awc.bytes.size, p + len)
                if (end > p) outs[c].write(awc.bytes, p, end - p)
                p += len
            }
        }
        return outs.map { it.toByteArray() }
    }

    private fun alignUp(v: Int, a: Int): Int =
        ((v + a - 1) / a) * a

    /** Paket Opus dari blok 2048 [u16 panjang][paket]. */
    fun opusPackets(blocked: ByteArray): List<ByteArray> {
        val out = mutableListOf<ByteArray>()
        var block = 0
        while (block + 2 <= blocked.size) {
            var p = block
            val blockEnd = min(blocked.size, block + 2048)
            while (p + 2 <= blockEnd) {
                val len = u16(blocked, p)
                p += 2
                if (len == 0) break
                if (p + len > blockEnd) break
                out.add(blocked.copyOfRange(p, p + len))
                p += len
            }
            block += 2048
        }
        return out
    }


    /** Payload data tiap kanal (stream) atau satu payload (suara). */
    fun channelPayloads(
        awc: Awc, stream: StreamInfo
    ): List<ByteArray> {
        if (stream.isStreamed) return streamedChannelData(awc, stream)
        val tag = stream.tags.firstOrNull { it.type == 0x55 }
            ?: return emptyList()
        return listOf(tagPayload(awc, tag))
    }

    /** Paket dari blok 2048 [u16 panjang][paket], codec apa pun. */
    fun blockedPackets(blocked: ByteArray): List<ByteArray> =
        opusPackets(blocked)

    /** Paket dari blok 2048 dengan framing panjang tertentu. */
    fun blockedPackets(
        blocked: ByteArray, framing: Int
    ): List<ByteArray> {
        if (framing == 1) return opusPackets(blocked)
        val out = mutableListOf<ByteArray>()
        var block = 0
        while (block + 4 <= blocked.size) {
            var p = block
            val blockEnd = min(blocked.size, block + 2048)
            while (p + 4 <= blockEnd) {
                val len = when (framing) {
                    2 -> ((blocked[p].toInt() and 0xFF) shl 8) or
                        (blocked[p + 1].toInt() and 0xFF)
                    3 -> u32(blocked, p).toInt()
                    else -> 0
                }
                p += if (framing == 2) 2 else 4
                if (len == 0) break
                if (len < 0 || p + len > blockEnd) break
                out.add(blocked.copyOfRange(p, p + len))
                p += len
            }
            block += 2048
        }
        return out
    }

    /** Skor framing: paket banyak, ukuran wajar, blok terisi. */
    private fun framingScore(
        blocked: ByteArray, framing: Int
    ): Pair<Int, List<ByteArray>> {
        val sample = blocked.copyOf(min(blocked.size, 2048 * 64))
        val packets = blockedPackets(sample, framing)
        if (packets.size < 8) return 0 to packets
        val sizes = packets.map { it.size }
        val sane = sizes.count { it in 20..1800 }
        if (sane < packets.size * 9 / 10) return 0 to packets
        val coverage = sizes.sum().toDouble() /
            maxOf(1, sample.size)
        if (coverage < 0.25) return 0 to packets
        return (packets.size + (coverage * 100).toInt()) to packets
    }

    private fun adtsFrameLength(data: ByteArray, o: Int): Int {
        if (o + 7 > data.size) return -1
        val b0 = data[o].toInt() and 0xFF
        val b1 = data[o + 1].toInt() and 0xFF
        if (b0 != 0xFF || (b1 and 0xF6) != 0xF0) return -1
        val rateIdx = (data[o + 2].toInt() shr 2) and 0xF
        if (rateIdx >= 13) return -1
        val len = ((data[o + 3].toInt() and 3) shl 11) or
            ((data[o + 4].toInt() and 0xFF) shl 3) or
            ((data[o + 5].toInt() shr 5) and 7)
        return if (len in 7..8191) len else -1
    }

    /** Ambil frame ADTS utuh, lewati padding nol antar-subblok. */
    fun adtsFrames(data: ByteArray): List<ByteArray> {
        val out = mutableListOf<ByteArray>()
        var p = 0
        while (p + 7 <= data.size) {
            val len = adtsFrameLength(data, p)
            if (len > 0 && p + len <= data.size) {
                out.add(data.copyOfRange(p, p + len))
                p += len
            } else {
                p++
            }
        }
        return out
    }

    /** Ambil halaman Ogg utuh, lewati padding antar-subblok. */
    fun oggPages(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        var p = 0
        while (p + 27 <= data.size) {
            val isOgg = data[p] == 'O'.code.toByte() &&
                data[p + 1] == 'g'.code.toByte() &&
                data[p + 2] == 'g'.code.toByte() &&
                data[p + 3] == 'S'.code.toByte()
            if (!isOgg) { p++; continue }
            val segs = data[p + 26].toInt() and 0xFF
            if (p + 27 + segs > data.size) break
            var body = 0
            for (i in 0 until segs) {
                body += data[p + 27 + i].toInt() and 0xFF
            }
            val total = 27 + segs + body
            if (p + total > data.size) break
            out.write(data, p, total)
            p += total
        }
        return out.toByteArray()
    }

    /** Bungkus paket AAC mentah jadi ADTS untuk pratinjau. */
    fun wrapAdts(
        packets: List<ByteArray>, sampleRate: Int, channels: Int
    ): ByteArray {
        val rates = intArrayOf(
            96000, 88200, 64000, 48000, 44100, 32000, 24000,
            22050, 16000, 12000, 11025, 8000, 7350
        )
        val rateIdx = rates.indexOf(sampleRate).let {
            if (it < 0) 3 else it
        }
        val chans = channels.coerceIn(1, 2)
        val out = ByteArrayOutputStream()
        for (packet in packets) {
            val len = packet.size + 7
            val h = ByteArray(7)
            h[0] = 0xFF.toByte()
            h[1] = 0xF1.toByte()
            h[2] = ((1 shl 6) or (rateIdx shl 2) or
                (chans shr 2)).toByte()
            h[3] = (((chans and 3) shl 6) or
                (len shr 11)).toByte()
            h[4] = ((len shr 3) and 0xFF).toByte()
            h[5] = (((len and 7) shl 5) or 0x1F).toByte()
            h[6] = 0xFC.toByte()
            out.write(h)
            out.write(packet)
        }
        return out.toByteArray()
    }

    /**
     * Deteksi format isi stream dari tanda tangan datanya.
     * Dipakai untuk Codec 13 radio port Android yang formatnya
     * tidak terdokumentasi: MP3, AAC (ADTS atau paket mentah
     * dalam blok 2048), Ogg, atau paket Opus dalam blok 2048.
     */
    /** Frame ADTS berurutan rapat (bukan kebetulan di data acak). */
    private fun hasConsecutiveAdts(data: ByteArray): Boolean {
        var p = 0
        while (p + 7 <= data.size) {
            val len = adtsFrameLength(data, p)
            if (len > 0 && p + len <= data.size) {
                var q = p + len
                var count = 1
                while (count < 4 && q + 7 <= data.size) {
                    val next = adtsFrameLength(data, q)
                    if (next <= 0 || q + next > data.size) break
                    q += next
                    count++
                }
                if (count >= 4) return true
            }
            p++
        }
        return false
    }

    fun detectFormat(awc: Awc, stream: StreamInfo): DetectedFormat {
        // Kandidat data: payload tiap kanal hasil ekstraksi
        // stream, plus data mentah tag 0x55 apa adanya. Yang
        // kedua menolong bila layout chunk port ini berbeda
        // sehingga ekstraksi kanal meleset: tanda tangan frame
        // tetap ketemu di data mentahnya.
        val candidates = mutableListOf<ByteArray>()
        candidates.addAll(
            channelPayloads(awc, stream).filter { it.isNotEmpty() }
        )
        stream.tags.firstOrNull { it.type == 0x55 }?.let {
            candidates.add(tagPayload(awc, it))
        }
        if (candidates.isEmpty()) {
            return DetectedFormat(StreamDataFormat.UNKNOWN, false)
        }
        for (payload in candidates) {
            val head = payload.copyOf(min(payload.size, 262144))
            if (oggPages(head.copyOf(min(head.size, 65536)))
                    .isNotEmpty()
            ) return DetectedFormat(StreamDataFormat.OGG, false)
            if (hasConsecutiveAdts(head)) {
                return DetectedFormat(
                    StreamDataFormat.AAC_ADTS, false
                )
            }
            if (Mp3Frames.hasConsecutive(head)) {
                return DetectedFormat(StreamDataFormat.MP3, false)
            }
        }
        // Paket mentah dalam blok 2048: coba semua framing
        // panjang, ambil yang skornya tertinggi, lalu kenali
        // codec dari byte pertama paket-paketnya.
        var bestFraming = 0
        var bestScore = 0
        var bestPackets: List<ByteArray> = emptyList()
        for (payload in candidates) {
            for (framing in 1..3) {
                val (score, packets) =
                    framingScore(payload, framing)
                if (score > bestScore) {
                    bestScore = score
                    bestFraming = framing
                    bestPackets = packets
                }
            }
        }
        if (bestScore > 0 && bestPackets.size >= 8) {
            val heads = bestPackets.take(64).map {
                if (it.isEmpty()) 0 else it[0].toInt() and 0xFF
            }
            val opusLike = heads.count { it >= 0x80 }
            val aacLike = heads.count { it < 0x40 }
            // Paket audio Vorbis: bit terendah byte pertama 0.
            val vorbisLike = heads.count { it and 1 == 0 }
            val n = heads.size
            return when {
                opusLike >= n * 2 / 3 -> DetectedFormat(
                    StreamDataFormat.OPUS_PACKETS, true, bestFraming
                )
                aacLike >= n * 2 / 3 -> DetectedFormat(
                    StreamDataFormat.AAC_PACKETS, true, bestFraming
                )
                vorbisLike >= n * 9 / 10 -> DetectedFormat(
                    StreamDataFormat.VORBIS_PACKETS, true,
                    bestFraming
                )
                else -> DetectedFormat(
                    StreamDataFormat.UNKNOWN, true, bestFraming
                )
            }
        }
        return DetectedFormat(StreamDataFormat.UNKNOWN, false)
    }

    /**
     * XXTEA standar (delta 0x9E3779B9, putaran 6+52/n) seperti
     * enkripsi data .awc GTA V. Kunci 16 byte dari instalasi
     * pengguna sendiri; tidak dibundel di aplikasi.
     */
    fun xxtea(data: ByteArray, key: ByteArray, encrypt: Boolean): ByteArray {
        val out = data.copyOf()
        val n = out.size / 4
        if (n < 2 || key.size < 16) return out
        val v = IntArray(n) { u32(out, it * 4).toInt() }
        val k = IntArray(4) { u32(key, it * 4).toInt() }
        val delta = 0x9E3779B9.toInt()
        fun mx(z: Int, y: Int, sum: Int, p: Int, e: Int): Int =
            (((z ushr 5) xor (y shl 2)) + ((y ushr 3) xor (z shl 4))) xor
                ((sum xor y) + (k[(p and 3) xor e] xor z))
        var rounds = 6 + 52 / n
        if (encrypt) {
            var sum = 0
            var z = v[n - 1]
            while (rounds-- > 0) {
                sum += delta
                val e = (sum ushr 2) and 3
                for (p in 0 until n - 1) {
                    val y = v[p + 1]
                    z = v[p] + mx(z, y, sum, p, e)
                    v[p] = z
                }
                val y = v[0]
                z = v[n - 1] + mx(z, y, sum, n - 1, e)
                v[n - 1] = z
            }
        } else {
            var sum = rounds * delta
            var y = v[0]
            while (rounds-- > 0) {
                val e = (sum ushr 2) and 3
                for (p in n - 1 downTo 1) {
                    val z = v[p - 1]
                    y = v[p] - mx(z, y, sum, p, e)
                    v[p] = y
                }
                val z = v[n - 1]
                y = v[0] - mx(z, y, sum, 0, e)
                v[0] = y
                sum -= delta
            }
        }
        for (i in 0 until n) putU32(out, i * 4, v[i].toLong() and 0xFFFFFFFFL)
        return out
    }

    /**
     * Dekripsi/enkripsi data tag 0x55 tiap stream: stream musik
     * per chunk, suara biasa satu tag utuh.
     */
    // scope: 0 = per chunk stream (bawaan), 1 = satu tag utuh,
    // 2 = per blok 2048, 3 = per entrySize deskriptor.
    fun transformData(
        awc: Awc, key: ByteArray, encrypt: Boolean,
        scope: Int = 0
    ): ByteArray {
        val out = awc.bytes.copyOf()
        for (stream in awc.streams) {
            val tag = stream.tags.firstOrNull { it.type == 0x55 }
                ?: continue
            val chunk = when (scope) {
                1 -> 0
                2 -> 2048
                3 -> stream.desc?.entrySize ?: 0
                else -> stream.desc?.chunkSize ?: 0
            }
            if (chunk > 0 && (scope != 0 || stream.isStreamed)) {
                var off = tag.offset
                val end = min(out.size, tag.offset + tag.size)
                while (off < end) {
                    val len = min(chunk, end - off)
                    val part = xxtea(
                        out.copyOfRange(off, off + len), key, encrypt
                    )
                    part.copyInto(out, off)
                    off += len
                }
            } else {
                val end = min(out.size, tag.offset + tag.size)
                val part = xxtea(
                    out.copyOfRange(tag.offset, end), key, encrypt
                )
                part.copyInto(out, tag.offset)
            }
        }
        return out
    }

    /** Skor keterbacaan sesudah dekripsi: format dikenal/header waras. */
    fun readabilityScore(awc: Awc): Int {
        var score = 0
        for (stream in awc.streams) {
            if (stream.tags.none { it.type == 0x55 }) continue
            if (detectFormat(awc, stream).format !=
                StreamDataFormat.UNKNOWN
            ) score += 2
            if (stream.isStreamed &&
                streamedChannelData(awc, stream)
                    .any { it.isNotEmpty() }
            ) score += 1
        }
        return score
    }

    /**
     * Diagnostik singkat stream yang formatnya tidak dikenali,
     * untuk ditampilkan ke pengguna: dari screenshot-nya format
     * isi sebenarnya bisa diperiksa tanpa meminta file contoh.
     */
    fun diagnose(awc: Awc, stream: StreamInfo): String {
        fun hex(bytes: ByteArray, from: Int, count: Int): String {
            val sb = StringBuilder()
            for (i in from until min(bytes.size, from + count)) {
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(
                    "%02X".format(bytes[i].toInt() and 0xFF)
                )
            }
            return sb.toString()
        }
        val sb = StringBuilder()
        sb.append("flags=0x")
            .append(awc.flags.toString(16))
            .append(" codec=").append(stream.codec)
            .append(" kanal=").append(stream.channels)
            .append(" rate=").append(stream.sampleRate)
            .append(" sampel=").append(stream.samples)
        stream.desc?.let {
            sb.append("\nstream: blok=").append(it.blockCount)
                .append(" chunk=").append(it.chunkSize)
                .append(" entry=").append(it.entrySize)
        }
        sb.append("\ntag:")
        for (tag in stream.tags) {
            sb.append(" 0x").append(tag.type.toString(16))
                .append("(").append(tag.size).append(")")
        }
        val dataTag = stream.tags.firstOrNull { it.type == 0x55 }
        if (dataTag != null) {
            sb.append("\ndata awal: ")
                .append(hex(awc.bytes, dataTag.offset, 48))
            sb.append("\ndata+2048: ")
                .append(hex(awc.bytes, dataTag.offset + 2048, 32))
        }
        val payload = channelPayloads(awc, stream)
            .firstOrNull { it.isNotEmpty() }
        if (payload != null) {
            sb.append("\npayload kanal ").append(payload.size)
                .append(" byte, awal: ")
                .append(hex(payload, 0, 32))
        } else {
            sb.append("\npayload kanal kosong")
        }
        return sb.toString()
    }

    /** Dekode PCM/ADPCM jadi PCM16 untuk pratinjau. */
    fun decodePcm(awc: Awc, stream: StreamInfo): Pcm {
        val rate = stream.sampleRate.takeIf { it > 0 } ?: 32000
        val chans = stream.channels.coerceIn(1, 2)
        if (stream.isStreamed) {
            val perChannel = streamedChannelData(awc, stream)
            require(perChannel.isNotEmpty()) {
                "Data stream tidak terbaca."
            }
            val decoded = perChannel.take(chans).map { data ->
                decodeChannel(data, stream.codec)
            }
            var frames = decoded.minOf { it.size }
            if (stream.samples > 0) {
                frames = min(frames, stream.samples.toInt())
            }
            val interleaved = ShortArray(frames * chans)
            for (f in 0 until frames) {
                for (c in 0 until chans) {
                    interleaved[f * chans + c] = decoded[c][f]
                }
            }
            return Pcm(rate, chans, interleaved)
        }
        val dataTag = stream.tags.firstOrNull { it.type == 0x55 }
            ?: throw IllegalStateException("Tag data tidak ada.")
        val data = tagPayload(awc, dataTag)
        return when (stream.codec) {
            CODEC_PCM -> {
                val n = data.size / 2
                val s = ShortArray(n)
                for (i in 0 until n) {
                    s[i] = ((data[i * 2].toInt() and 0xFF) or
                        (data[i * 2 + 1].toInt() shl 8)).toShort()
                }
                Pcm(rate, chans, s)
            }
            CODEC_ADPCM, CODEC_ADPCM_ALIAS -> {
                if (chans == 1) {
                    Pcm(rate, 1, decodeChannel(data, CODEC_ADPCM))
                } else {
                    // Nibble berselang L,R per frame.
                    val frames = data.size
                    val s = ShortArray(frames * 2)
                    val states = Array(2) { ImaState() }
                    for (f in 0 until frames) {
                        val byte = data[f].toInt() and 0xFF
                        s[f * 2] = states[0].decode(byte and 0xF)
                        s[f * 2 + 1] =
                            states[1].decode((byte shr 4) and 0xF)
                    }
                    Pcm(rate, 2, s)
                }
            }
            else -> throw IllegalStateException(
                "Pratinjau PCM belum untuk codec " +
                    codecName(stream.codec) + "."
            )
        }
    }

    private fun decodeChannel(
        data: ByteArray, codec: Int
    ): ShortArray = when (codec) {
        CODEC_PCM -> {
            val n = data.size / 2
            ShortArray(n) { i ->
                ((data[i * 2].toInt() and 0xFF) or
                    (data[i * 2 + 1].toInt() shl 8)).toShort()
            }
        }
        CODEC_ADPCM, CODEC_ADPCM_ALIAS -> {
            val state = ImaState()
            val out = ShortArray(data.size * 2)
            for (i in data.indices) {
                val byte = data[i].toInt() and 0xFF
                out[i * 2] = state.decode(byte and 0xF)
                out[i * 2 + 1] = state.decode((byte shr 4) and 0xF)
            }
            out
        }
        else -> throw IllegalStateException(
            "Codec ${codecName(codec)} tidak didekode PCM."
        )
    }

    private class ImaState {
        var predictor = 0
        var index = 0
        fun decode(nibble: Int): Short {
            val step = STEP[index]
            var diff = step shr 3
            if (nibble and 4 != 0) diff += step
            if (nibble and 2 != 0) diff += step shr 1
            if (nibble and 1 != 0) diff += step shr 2
            predictor += if (nibble and 8 != 0) -diff else diff
            predictor = predictor.coerceIn(-32768, 32767)
            index = (index + INDEX[nibble and 7]).coerceIn(0, 88)
            return predictor.toShort()
        }
        fun encode(sample: Int): Int {
            val step = STEP[index]
            var diff = sample - predictor
            var nibble = 0
            if (diff < 0) {
                nibble = 8
                diff = -diff
            }
            var quant = step shr 3
            if (diff >= step) {
                nibble = nibble or 4
                diff -= step
                quant += step
            }
            if (diff >= step shr 1) {
                nibble = nibble or 2
                diff -= step shr 1
                quant += step shr 1
            }
            if (diff >= step shr 2) {
                nibble = nibble or 1
                quant += step shr 2
            }
            predictor += if (nibble and 8 != 0) -quant else quant
            predictor = predictor.coerceIn(-32768, 32767)
            index = (index + INDEX[nibble and 7]).coerceIn(0, 88)
            return nibble
        }
        companion object {
            val STEP = intArrayOf(
                7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23,
                25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73,
                80, 88, 97, 107, 118, 130, 143, 157, 173, 190,
                209, 230, 253, 279, 307, 337, 371, 408, 449, 494,
                544, 598, 658, 724, 796, 876, 963, 1060, 1166,
                1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499,
                2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
                5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487,
                12635, 13899, 15289, 16818, 18500, 20350, 22385,
                24623, 27086, 29794, 32767
            )
            val INDEX = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8)
        }
    }

    private fun encodeAdpcmMono(samples: ShortArray): ByteArray {
        val state = ImaState()
        val out = ByteArray((samples.size + 1) / 2)
        for (i in samples.indices) {
            val n = state.encode(samples[i].toInt())
            if (i % 2 == 0) out[i / 2] = n.toByte()
            else out[i / 2] =
                (out[i / 2].toInt() or (n shl 4)).toByte()
        }
        return out
    }

    private fun pcmBytes(samples: ShortArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            out[i * 2] = (samples[i].toInt() and 0xFF).toByte()
            out[i * 2 + 1] =
                ((samples[i].toInt() shr 8) and 0xFF).toByte()
        }
        return out
    }

    fun resample(pcm: Pcm, targetRate: Int, targetChans: Int): Pcm {
        val chans = targetChans.coerceIn(1, 2)
        // Samakan kanal dulu.
        val frames = pcm.frames
        val sameChans = ShortArray(frames * chans)
        for (f in 0 until frames) {
            for (c in 0 until chans) {
                sameChans[f * chans + c] = when {
                    pcm.channels == chans ->
                        pcm.samples[f * chans + c]
                    pcm.channels == 1 -> pcm.samples[f]
                    else -> {
                        val l = pcm.samples[f * pcm.channels].toInt()
                        val r = pcm.samples[f * pcm.channels + 1]
                            .toInt()
                        ((l + r) / 2).toShort()
                    }
                }
            }
        }
        if (pcm.sampleRate == targetRate || frames == 0) {
            return Pcm(targetRate, chans, sameChans)
        }
        val outFrames =
            (frames.toLong() * targetRate / pcm.sampleRate)
                .toInt().coerceAtLeast(1)
        val out = ShortArray(outFrames * chans)
        for (f in 0 until outFrames) {
            val src = f.toDouble() * pcm.sampleRate / targetRate
            val i0 = src.toInt().coerceIn(0, frames - 1)
            val i1 = min(frames - 1, i0 + 1)
            val frac = src - i0
            for (c in 0 until chans) {
                val a = sameChans[i0 * chans + c].toDouble()
                val b = sameChans[i1 * chans + c].toDouble()
                out[f * chans + c] =
                    (a + (b - a) * frac).roundToInt()
                        .coerceIn(-32768, 32767).toShort()
            }
        }
        return Pcm(targetRate, chans, out)
    }

    private fun channelSamples(pcm: Pcm, channel: Int): ShortArray {
        val out = ShortArray(pcm.frames)
        for (f in 0 until pcm.frames) {
            out[f] = pcm.samples[f * pcm.channels + channel]
        }
        return out
    }

    /** Paket Opus dari PCM (48 kHz) lewat encoder HP. */
    fun encodeOpus(pcm48: Pcm): List<ByteArray> {
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_OPUS, 48000, pcm48.channels
        )
        format.setInteger(
            MediaFormat.KEY_BIT_RATE,
            if (pcm48.channels > 1) 128_000 else 80_000
        )
        val codec = MediaCodec.createEncoderByType(
            MediaFormat.MIMETYPE_AUDIO_OPUS
        )
        val packets = mutableListOf<ByteArray>()
        try {
            codec.configure(
                format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE
            )
            codec.start()
            val input = pcmBytes(pcm48.samples)
            var inPos = 0
            var inputDone = false
            val info = MediaCodec.BufferInfo()
            var guard = 0
            while (guard++ < 100_000) {
                if (!inputDone) {
                    val idx = codec.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val buf = codec.getInputBuffer(idx)!!
                        buf.clear()
                        val take = min(buf.capacity(), input.size - inPos)
                        if (take > 0) {
                            buf.put(input, inPos, take)
                            inPos += take
                        }
                        val done = inPos >= input.size
                        codec.queueInputBuffer(
                            idx, 0, take, 0,
                            if (done)
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            else 0
                        )
                        if (done) inputDone = true
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    val isConfig = info.flags and
                        MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (!isConfig && info.size > 0) {
                        val buf = codec.getOutputBuffer(outIdx)!!
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val packet = ByteArray(info.size)
                        buf.get(packet)
                        packets.add(packet)
                    }
                    val eos = info.flags and
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(outIdx, false)
                    if (eos) break
                }
            }
        } finally {
            try { codec.stop() } catch (_: Throwable) {}
            codec.release()
        }
        require(packets.isNotEmpty()) {
            "Encoder Opus HP tidak menghasilkan paket."
        }
        return packets
    }


    /** Paket AAC-LC mentah dari PCM lewat encoder HP. */
    fun encodeAac(pcm: Pcm): List<ByteArray> {
        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            pcm.sampleRate, pcm.channels
        )
        format.setInteger(
            MediaFormat.KEY_AAC_PROFILE, 2 // AAC LC
        )
        format.setInteger(
            MediaFormat.KEY_BIT_RATE,
            if (pcm.channels > 1) 160_000 else 96_000
        )
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        val codec = MediaCodec.createEncoderByType(
            MediaFormat.MIMETYPE_AUDIO_AAC
        )
        val packets = mutableListOf<ByteArray>()
        try {
            codec.configure(
                format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE
            )
            codec.start()
            val input = pcmBytes(pcm.samples)
            var inPos = 0
            var inputDone = false
            val info = MediaCodec.BufferInfo()
            var guard = 0
            while (guard++ < 200_000) {
                if (!inputDone) {
                    val idx = codec.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val buf = codec.getInputBuffer(idx)!!
                        buf.clear()
                        val take = min(buf.capacity(), input.size - inPos)
                        if (take > 0) {
                            buf.put(input, inPos, take)
                            inPos += take
                        }
                        val done = inPos >= input.size
                        codec.queueInputBuffer(
                            idx, 0, take, 0,
                            if (done)
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            else 0
                        )
                        if (done) inputDone = true
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    val isConfig = info.flags and
                        MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (!isConfig && info.size > 0) {
                        val buf = codec.getOutputBuffer(outIdx)!!
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val packet = ByteArray(info.size)
                        buf.get(packet)
                        // Buang header ADTS bila encoder HP
                        // menyertakannya; yang disimpan paket mentah.
                        val raw = if (adtsFrameLength(packet, 0) ==
                            packet.size
                        ) packet.copyOfRange(7, packet.size)
                        else packet
                        packets.add(raw)
                    }
                    val eos = info.flags and
                        MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(outIdx, false)
                    if (eos) break
                }
            }
        } finally {
            try { codec.stop() } catch (_: Throwable) {}
            codec.release()
        }
        require(packets.isNotEmpty()) {
            "Encoder AAC HP tidak menghasilkan paket."
        }
        return packets
    }

    private fun packBlocks(
        packets: List<ByteArray>, framing: Int
    ): ByteArray {
        if (framing == 1) return packOpusBlocks(packets)
        val prefix = if (framing == 2) 2 else 4
        val out = ByteArrayOutputStream()
        var block = ByteArray(2048)
        var p = 0
        fun flush() {
            out.write(block)
            block = ByteArray(2048)
            p = 0
        }
        for (packet in packets) {
            require(packet.size + prefix <= 2048) {
                "Paket audio terlalu besar untuk blok AWC."
            }
            if (p + prefix + packet.size > 2048) flush()
            if (framing == 2) {
                block[p] = ((packet.size shr 8) and 0xFF).toByte()
                block[p + 1] = (packet.size and 0xFF).toByte()
            } else {
                putU32(block, p, packet.size.toLong())
            }
            packet.copyInto(block, p + prefix)
            p += prefix + packet.size
        }
        if (p > 0) flush()
        return out.toByteArray()
    }

    private fun packOpusBlocks(packets: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        var block = ByteArray(2048)
        var p = 0
        fun flush() {
            out.write(block)
            block = ByteArray(2048)
            p = 0
        }
        for (packet in packets) {
            require(packet.size + 2 <= 2048) {
                "Paket audio terlalu besar untuk blok AWC."
            }
            if (p + 2 + packet.size > 2048) flush()
            block[p] = (packet.size and 0xFF).toByte()
            block[p + 1] = ((packet.size shr 8) and 0xFF).toByte()
            packet.copyInto(block, p + 2)
            p += 2 + packet.size
        }
        if (p > 0) flush()
        return out.toByteArray()
    }

    /**
     * Bangun ulang .awc dengan payload tag tertentu diganti.
     * Tag lain dipertahankan byte demi byte; offset tag sesudahnya
     * digeser dan tabel tag ditulis ulang.
     */
    private fun rebuild(
        awc: Awc,
        replacements: Map<Pair<Int, Int>, ByteArray>
    ): ByteArray {
        data class Item(
            val stream: Int, val tagIndex: Int, val tag: Tag,
            val payload: ByteArray
        )
        val items = mutableListOf<Item>()
        for (stream in awc.streams) {
            for ((ti, tag) in stream.tags.withIndex()) {
                val payload = replacements[stream.index to ti]
                    ?: tagPayload(awc, tag)
                items.add(Item(stream.index, ti, tag, payload))
            }
        }
        val ordered = items.sortedBy { it.tag.offset }
        val newOffsets = mutableMapOf<Pair<Int, Int>, Int>()
        var cursor = awc.tableEnd
        val body = ByteArrayOutputStream()
        // Kepala + tabel disalin apa adanya, tag diperbarui nanti.
        val head = awc.bytes.copyOfRange(0, awc.tableEnd)
        for (item in ordered) {
            val align = if (item.tag.type == 0x55) 2048 else 16
            var at = alignUp(cursor, align)
            if (item.tag.offset > at &&
                item.tag.offset - at < 1_000_000
            ) {
                // Pertahankan celah asli bila masih muat.
                at = item.tag.offset
            }
            while (cursor < at) {
                body.write(0)
                cursor++
            }
            newOffsets[item.stream to item.tagIndex] = cursor
            body.write(item.payload)
            cursor += item.payload.size
        }
        // Tulis ulang entri tag di salinan kepala.
        var pos = 16
        val count = awc.streams.size
        if (awc.flags and 0x00400000L != 0L) pos += 4
        if (awc.flags and 0x00010000L != 0L) pos += count * 2
        if (awc.flags and 0x00200000L != 0L) pos += (count + 1) * 4
        pos += count * 4
        for (stream in awc.streams) {
            for ((ti, tag) in stream.tags.withIndex()) {
                val item = items.first {
                    it.stream == stream.index && it.tagIndex == ti
                }
                val offset = newOffsets[stream.index to ti] ?: 0
                val size = item.payload.size
                val lo = (offset.toLong() and 0x0FFFFFFFL) or
                    ((size.toLong() and 0xFL) shl 28)
                val hi = ((size.toLong() shr 4) and 0x00FFFFFFL) or
                    (tag.type.toLong() shl 24)
                putU32(head, pos, lo)
                putU32(head, pos + 4, hi)
                pos += 8
            }
        }
        return head + body.toByteArray()
    }

    /**
     * Ganti satu stream dengan PCM baru (hasil dekode MP3),
     * dikodekan mengikuti codec asli stream itu.
     */
    fun replaceWithPcm(
        awc: Awc, stream: StreamInfo, source: Pcm
    ): ByteArray {
        val codec = stream.codec
        require(
            codec == CODEC_PCM || isAdpcm(codec) ||
                codec == CODEC_OPUS || codec == CODEC_13
        ) {
            "Codec ${codecName(codec)} belum bisa diganti " +
                "dari MP3 di versi ini."
        }
        // Codec 13: format isi dideteksi dari data aslinya.
        // AAC dikodekan AAC lagi, Opus/Ogg/tidak dikenal
        // dikodekan paket Opus; byte codec 13 dipertahankan.
        val detected = if (codec == CODEC_13)
            detectFormat(awc, stream) else null
        val encodeAac = detected?.format ==
            StreamDataFormat.AAC_ADTS ||
            detected?.format == StreamDataFormat.AAC_PACKETS
        val chans = stream.channels.coerceIn(1, 2)
        val rate = when {
            codec == CODEC_OPUS -> 48000
            encodeAac -> stream.sampleRate
                .takeIf { it > 0 } ?: 48000
            codec == CODEC_13 -> 48000
            else -> stream.sampleRate.takeIf { it > 0 } ?: 32000
        }
        val pcm = resample(source, rate, chans)
        val dataTagIndex = stream.tags.indexOfFirst { it.type == 0x55 }
        require(dataTagIndex >= 0) { "Tag data tidak ada." }

        if (stream.isStreamed) {
            val desc = stream.desc!!
            // Payload tiap kanal.
            val channelPayloads = (0 until chans).map { c ->
                val mono = Pcm(rate, 1, channelSamples(pcm, c))
                when {
                    codec == CODEC_PCM -> pcmBytes(mono.samples)
                    isAdpcm(codec) ->
                        encodeAdpcmMono(mono.samples)
                    encodeAac -> {
                        val frames = encodeAac(mono)
                        if (detected?.packetBlocked == true) {
                            packBlocks(frames, detected?.framing ?: 1)
                        } else {
                            wrapAdts(frames, rate, 1)
                        }
                    }
                    else -> packBlocks(
                            encodeOpus(mono),
                            detected?.framing ?: 1
                        )
                }
            }
            // Subblok per chunk mengikuti chunk pertama asli.
            val original = streamedChannelData(awc, stream)
            val origSubPerChunk = run {
                val dataTag = stream.tags[dataTagIndex]
                val v = u32(awc.bytes, dataTag.offset + 4).toInt()
                if (v in 1..256) v else 4
            }
            val subblocks = channelPayloads.map { payload ->
                val n = (payload.size + 2047) / 2048
                (0 until n).map { i ->
                    val chunk = ByteArray(2048)
                    val from = i * 2048
                    val take = min(2048, payload.size - from)
                    if (take > 0) {
                        payload.copyInto(chunk, 0, from, from + take)
                    }
                    chunk
                }
            }
            val totalSub = subblocks.maxOf { it.size }
            val blockCount =
                (totalSub + origSubPerChunk - 1) / origSubPerChunk
            val chunkSize = maxOf(
                desc.chunkSize,
                2048 + chans * origSubPerChunk * 2048
            )
            val data = ByteArrayOutputStream()
            val dataTag = stream.tags[dataTagIndex]
            for (block in 0 until blockCount) {
                val chunk = ByteArray(chunkSize)
                for (c in 0 until chans) {
                    // Salin catatan kanal asli sebagai templat.
                    val templateOff = dataTag.offset + c * 24
                    if (templateOff + 24 <= awc.bytes.size) {
                        awc.bytes.copyInto(
                            chunk, c * 24, templateOff,
                            templateOff + 24
                        )
                    }
                    val from = block * origSubPerChunk
                    val countHere = min(
                        origSubPerChunk,
                        maxOf(0, subblocks[c].size - from)
                    )
                    putU32(chunk, c * 24 + 4, countHere.toLong())
                    putU32(chunk, c * 24 + 8, 0)
                    var p = 2048 + c * origSubPerChunk * 2048
                    for (s in 0 until countHere) {
                        subblocks[c][from + s].copyInto(chunk, p)
                        p += 2048
                    }
                }
                data.write(chunk)
            }
            val replacements =
                mutableMapOf<Pair<Int, Int>, ByteArray>()
            replacements[stream.index to dataTagIndex] =
                data.toByteArray()
            val descIndex =
                stream.tags.indexOfFirst { it.type == 0x48 }
            if (descIndex >= 0) {
                val descPayload =
                    tagPayload(awc, stream.tags[descIndex])
                        .copyOf()
                putU32(descPayload, 0, blockCount.toLong())
                putU32(descPayload, 4, chunkSize.toLong())
                putU32(descPayload, 8, chans.toLong())
                if (desc.entrySize >= 16) {
                    for (c in 0 until chans) {
                        val e = 12 + c * desc.entrySize
                        putU32(
                            descPayload, e + 4,
                            pcm.frames.toLong()
                        )
                        putU16(descPayload, e + 10, rate)
                        if (e + 12 < descPayload.size) {
                            descPayload[e + 12] = codec.toByte()
                        }
                    }
                }
                replacements[stream.index to descIndex] = descPayload
            }
            return rebuild(awc, replacements)
        }

        // Stream biasa: tag format + data.
        val dataPayload = when {
            codec == CODEC_PCM -> pcmBytes(pcm.samples)
            encodeAac -> {
                val frames = encodeAac(pcm)
                if (detected?.packetBlocked == true) {
                    packBlocks(frames, detected.framing)
                } else {
                    wrapAdts(frames, rate, chans)
                }
            }
            isAdpcm(codec) -> {
                if (chans == 1) encodeAdpcmMono(pcm.samples)
                else {
                    val states = Array(2) { ImaState() }
                    val out = ByteArray(pcm.frames)
                    for (f in 0 until pcm.frames) {
                        val l = states[0].encode(
                            pcm.samples[f * 2].toInt()
                        )
                        val r = states[1].encode(
                            pcm.samples[f * 2 + 1].toInt()
                        )
                        out[f] = (l or (r shl 4)).toByte()
                    }
                    out
                }
            }
            else -> packBlocks(encodeOpus(pcm), detected?.framing ?: 1)
        }
        val replacements = mutableMapOf<Pair<Int, Int>, ByteArray>()
        replacements[stream.index to dataTagIndex] = dataPayload
        val formatIndex = stream.tags.indexOfFirst { it.type == 0x76 }
        if (formatIndex >= 0) {
            val fmt = tagPayload(awc, stream.tags[formatIndex])
                .copyOf()
            if (codec == CODEC_OPUS ||
                (codec == CODEC_13 && !encodeAac)
            ) {
                putU32(
                    fmt, 0,
                    pcm.frames.toLong() * chans
                )
                if (fmt.size >= 16) {
                    putU32(fmt, 12, pcm.frames.toLong())
                }
            } else {
                putU32(fmt, 0, pcm.frames.toLong())
            }
            putU16(fmt, 8, rate)
            if (fmt.size > 29) {
                fmt[28] = codec.toByte()
                fmt[29] = chans.toByte()
            }
            replacements[stream.index to formatIndex] = fmt
        }
        return rebuild(awc, replacements)
    }

    /** Ganti stream MP3 dengan frame MP3 asli file pilihan. */
    fun replaceWithMp3(
        awc: Awc, stream: StreamInfo, mp3Bytes: ByteArray
    ): ByteArray {
        require(
            stream.codec == CODEC_MP3 ||
                (stream.codec == CODEC_13 &&
                    detectFormat(awc, stream).format ==
                        StreamDataFormat.MP3)
        ) {
            "Stream ini codec-nya ${codecName(stream.codec)}, " +
                "bukan MP3."
        }
        val frames = Mp3Frames.extract(mp3Bytes)
        require(frames.isNotEmpty()) {
            "Frame MP3 tidak ditemukan di file pilihan."
        }
        // Durasi lagu baru dari frame MP3 pilihan sendiri:
        // jumlah sampel per kanal dan sample rate header-nya.
        // Tanpa ini metadata tetap durasi lagu lama, sehingga
        // durasi tampil tidak berubah dan game berisiko
        // memotong lagu baru mengikuti durasi lama.
        val mp3Info = Mp3Frames.info(frames)
        val joined = ByteArrayOutputStream()
        frames.forEach { joined.write(it) }
        val dataTagIndex = stream.tags.indexOfFirst { it.type == 0x55 }
        require(dataTagIndex >= 0) { "Tag data tidak ada." }
        if (!stream.isStreamed) {
            val replacements =
                mutableMapOf<Pair<Int, Int>, ByteArray>()
            replacements[stream.index to dataTagIndex] =
                joined.toByteArray()
            val formatIndex =
                stream.tags.indexOfFirst { it.type == 0x76 }
            if (formatIndex >= 0 && mp3Info != null) {
                val fmt =
                    tagPayload(awc, stream.tags[formatIndex])
                        .copyOf()
                // Konvensi sama seperti replaceWithPcm:
                // Codec 13 (isi MP3, bukan AAC) menyimpan
                // sampel total semua kanal di fmt+0 dan
                // sampel per kanal di fmt+12; codec MP3 biasa
                // menyimpan sampel per kanal di fmt+0.
                // Byte codec dan channels asli dipertahankan.
                if (stream.codec == CODEC_13) {
                    putU32(
                        fmt, 0,
                        mp3Info.samples *
                            stream.channels.coerceAtLeast(1)
                    )
                    if (fmt.size >= 16) {
                        putU32(fmt, 12, mp3Info.samples)
                    }
                } else {
                    putU32(fmt, 0, mp3Info.samples)
                }
                putU16(fmt, 8, mp3Info.sampleRate)
                replacements[stream.index to formatIndex] = fmt
            }
            return rebuild(awc, replacements)
        }
        // Stream MP3: frame yang sama masuk tiap kanal sebagai
        // subblok 2048 (kanal mono memainkan lagu yang sama).
        val desc = stream.desc!!
        val chans = desc.channels.coerceIn(1, 2)
        val payload = joined.toByteArray()
        val subCount = (payload.size + 2047) / 2048
        val origSubPerChunk = run {
            val dataTag = stream.tags[dataTagIndex]
            val v = u32(awc.bytes, dataTag.offset + 4).toInt()
            if (v in 1..256) v else 4
        }
        val blockCount =
            (subCount + origSubPerChunk - 1) / origSubPerChunk
        val chunkSize = maxOf(
            desc.chunkSize, 2048 + chans * origSubPerChunk * 2048
        )
        val data = ByteArrayOutputStream()
        val dataTag = stream.tags[dataTagIndex]
        for (block in 0 until blockCount) {
            val chunk = ByteArray(chunkSize)
            for (c in 0 until chans) {
                val templateOff = dataTag.offset + c * 24
                if (templateOff + 24 <= awc.bytes.size) {
                    awc.bytes.copyInto(
                        chunk, c * 24, templateOff, templateOff + 24
                    )
                }
                val from = block * origSubPerChunk
                val countHere = min(
                    origSubPerChunk, maxOf(0, subCount - from)
                )
                putU32(chunk, c * 24 + 4, countHere.toLong())
                putU32(chunk, c * 24 + 8, 0)
                var p = 2048 + c * origSubPerChunk * 2048
                for (s in 0 until countHere) {
                    val src = (from + s) * 2048
                    val take = min(2048, payload.size - src)
                    if (take > 0) {
                        payload.copyInto(chunk, p, src, src + take)
                    }
                    p += 2048
                }
            }
            data.write(chunk)
        }
        val replacements = mutableMapOf<Pair<Int, Int>, ByteArray>()
        replacements[stream.index to dataTagIndex] = data.toByteArray()
        val descIndex = stream.tags.indexOfFirst { it.type == 0x48 }
        if (descIndex >= 0) {
            val descPayload =
                tagPayload(awc, stream.tags[descIndex]).copyOf()
            putU32(descPayload, 0, blockCount.toLong())
            putU32(descPayload, 4, chunkSize.toLong())
            // Jumlah sampel per kanal dan sample rate lagu
            // baru di tiap entry kanal; byte codec asli
            // (termasuk 13) tidak disentuh.
            if (desc.entrySize >= 16 && mp3Info != null) {
                for (c in 0 until desc.channels) {
                    val e = 12 + c * desc.entrySize
                    if (e + 16 > descPayload.size) break
                    putU32(descPayload, e + 4, mp3Info.samples)
                    putU16(descPayload, e + 10, mp3Info.sampleRate)
                }
            }
            replacements[stream.index to descIndex] = descPayload
        }
        return rebuild(awc, replacements)
    }

    /** Bungkus paket Opus jadi Ogg Opus untuk pratinjau. */
    fun oggOpus(
        packets: List<ByteArray>, channels: Int
    ): ByteArray {
        val out = ByteArrayOutputStream()
        var seq = 0
        fun page(
            granule: Long, headerType: Int,
            segments: List<ByteArray>
        ) {
            val segTable = mutableListOf<Int>()
            var bodySize = 0
            for (seg in segments) {
                var left = seg.size
                while (left >= 255) {
                    segTable.add(255)
                    left -= 255
                }
                segTable.add(left)
                bodySize += seg.size
            }
            val header = ByteArray(27 + segTable.size)
            "OggS".toByteArray(Charsets.US_ASCII)
                .copyInto(header, 0)
            header[5] = headerType.toByte()
            for (i in 0 until 8) {
                header[6 + i] =
                    ((granule shr (8 * i)) and 0xFF).toByte()
            }
            putU32(header, 14, 0x52504650L)
            putU32(header, 18, seq.toLong())
            seq++
            header[26] = segTable.size.toByte()
            for ((i, s) in segTable.withIndex()) {
                header[27 + i] = s.toByte()
            }
            val body = ByteArrayOutputStream()
            segments.forEach { body.write(it) }
            val bodyBytes = body.toByteArray()
            val crc = oggCrc(header, bodyBytes)
            putU32(header, 22, crc)
            out.write(header)
            out.write(bodyBytes)
        }
        val head = ByteArray(19)
        "OpusHead".toByteArray(Charsets.US_ASCII).copyInto(head, 0)
        head[8] = 1
        head[9] = channels.toByte()
        putU16(head, 10, 312)
        putU32(head, 12, 48000)
        page(0, 2, listOf(head))
        val tags = ByteArrayOutputStream()
        tags.write("OpusTags".toByteArray(Charsets.US_ASCII))
        val vendor = "RPF Editor Pro".toByteArray(Charsets.UTF_8)
        val lenBuf = ByteArray(4)
        putU32(lenBuf, 0, vendor.size.toLong())
        tags.write(lenBuf)
        tags.write(vendor)
        tags.write(ByteArray(4))
        page(0, 0, listOf(tags.toByteArray()))
        var granule = 0L
        var batch = mutableListOf<ByteArray>()
        for ((i, packet) in packets.withIndex()) {
            batch.add(packet)
            granule += 960
            if (batch.size >= 50 || i == packets.lastIndex) {
                page(
                    granule,
                    if (i == packets.lastIndex) 4 else 0,
                    batch
                )
                batch = mutableListOf()
            }
        }
        return out.toByteArray()
    }

    private val oggCrcTable = IntArray(256) { i ->
        var r = i shl 24
        repeat(8) {
            r = if (r and Int.MIN_VALUE != 0)
                (r shl 1) xor 0x04C11DB7 else r shl 1
        }
        r
    }

    private fun oggCrc(header: ByteArray, body: ByteArray): Long {
        var crc = 0
        fun feed(bytes: ByteArray) {
            for (b in bytes) {
                crc = (crc shl 8) xor oggCrcTable[
                    ((crc shr 24) xor (b.toInt() and 0xFF)) and 0xFF
                ]
            }
        }
        feed(header)
        feed(body)
        return crc.toLong() and 0xFFFFFFFFL
    }
}

object Mp3Frames {
    /** Ambil frame MP3 utuh, lewati tag ID3 dan sampah awal. */
    fun extract(bytes: ByteArray): List<ByteArray> {
        var start = 0
        if (bytes.size > 10 &&
            bytes[0] == 'I'.code.toByte() &&
            bytes[1] == 'D'.code.toByte() &&
            bytes[2] == '3'.code.toByte()
        ) {
            val size = ((bytes[6].toInt() and 0x7F) shl 21) or
                ((bytes[7].toInt() and 0x7F) shl 14) or
                ((bytes[8].toInt() and 0x7F) shl 7) or
                (bytes[9].toInt() and 0x7F)
            start = 10 + size
        }
        val frames = mutableListOf<ByteArray>()
        var p = start
        while (p + 4 <= bytes.size) {
            val len = frameLength(bytes, p)
            if (len <= 0) {
                p++
                continue
            }
            if (p + len > bytes.size) break
            frames.add(bytes.copyOfRange(p, p + len))
            p += len
        }
        return frames
    }

    /** Frame MP3 berurutan rapat (bukan kebetulan di data acak). */
    fun hasConsecutive(bytes: ByteArray): Boolean {
        var p = 0
        while (p + 4 <= bytes.size) {
            val len = frameLength(bytes, p)
            if (len > 0 && p + len <= bytes.size) {
                var q = p + len
                var count = 1
                while (count < 4 && q + 4 <= bytes.size) {
                    val next = frameLength(bytes, q)
                    if (next <= 0 || q + next > bytes.size) break
                    q += next
                    count++
                }
                if (count >= 4) return true
            }
            p++
        }
        return false
    }

    /** Durasi MP3 dari frame-nya: sampel per kanal + rate. */
    data class Info(
        val samples: Long,
        val sampleRate: Int,
        val frameCount: Int
    )

    /**
     * Hitung jumlah sampel per kanal dari frame MP3 utuh:
     * tiap frame MPEG1 Layer III berisi 1152 sampel, MPEG2
     * dan MPEG2.5 Layer III berisi 576 sampel. Sample rate
     * diambil dari header frame pertama yang terbaca.
     */
    fun info(frames: List<ByteArray>): Info? {
        var samples = 0L
        var sampleRate = 0
        var count = 0
        for (frame in frames) {
            if (frame.size < 4) continue
            val header = parseHeader(frame, 0) ?: continue
            if (sampleRate == 0) sampleRate = header.sampleRate
            samples += header.samplesPerFrame
            count++
        }
        if (count == 0 || sampleRate <= 0) return null
        return Info(samples, sampleRate, count)
    }

    private data class Header(
        val version: Int,
        val bitrate: Int,
        val sampleRate: Int,
        val padding: Int,
        val samplesPerFrame: Int
    )

    private fun parseHeader(b: ByteArray, o: Int): Header? {
        if (o < 0 || o + 4 > b.size) return null
        val h = ((b[o].toInt() and 0xFF) shl 24) or
            ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or
            (b[o + 3].toInt() and 0xFF)
        if ((h ushr 21) and 0x7FF != 0x7FF) return null
        val version = (h ushr 19) and 3
        val layer = (h ushr 17) and 3
        if (version == 1 || layer != 1) return null // Layer III saja
        val bitrateIdx = (h ushr 12) and 0xF
        val rateIdx = (h ushr 10) and 3
        if (bitrateIdx == 0 || bitrateIdx == 15 || rateIdx == 3) {
            return null
        }
        val padding = (h ushr 9) and 1
        val bitratesV1 = intArrayOf(
            0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192,
            224, 256, 320
        )
        val bitratesV2 = intArrayOf(
            0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128,
            144, 160
        )
        val rates = when (version) {
            3 -> intArrayOf(44100, 48000, 32000)
            2 -> intArrayOf(22050, 24000, 16000)
            else -> intArrayOf(11025, 12000, 8000)
        }
        val bitrate = (if (version == 3) bitratesV1[bitrateIdx]
            else bitratesV2[bitrateIdx]) * 1000
        return Header(
            version = version,
            bitrate = bitrate,
            sampleRate = rates[rateIdx],
            padding = padding,
            samplesPerFrame = if (version == 3) 1152 else 576
        )
    }

    private fun frameLength(b: ByteArray, o: Int): Int {
        val header = parseHeader(b, o) ?: return -1
        return if (header.version == 3) {
            144 * header.bitrate / header.sampleRate +
                header.padding
        } else {
            72 * header.bitrate / header.sampleRate +
                header.padding
        }
    }
}

/** Dekode file audio pilihan (MP3/WAV/M4A/OGG) jadi PCM16. */
object AudioFileDecoder {
    fun decode(file: File): AwcEngine.Pcm {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    track = i
                    format = f
                    break
                }
            }
            require(track >= 0 && format != null) {
                "File pilihan tidak berisi trek audio."
            }
            extractor.selectTrack(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val chans = format.getInteger(
                MediaFormat.KEY_CHANNEL_COUNT
            ).coerceIn(1, 2)
            if (mime == "audio/raw") {
                val bytes = file.readBytes()
                val n = bytes.size / 2
                val s = ShortArray(n) { i ->
                    ((bytes[i * 2].toInt() and 0xFF) or
                        (bytes[i * 2 + 1].toInt() shl 8)).toShort()
                }
                return AwcEngine.Pcm(rate, chans, s)
            }
            val codec = MediaCodec.createDecoderByType(mime)
            val out = mutableListOf<Short>()
            try {
                val decodeFormat = MediaFormat.createAudioFormat(
                    mime, rate, chans
                )
                // Salin csd dari trek asli bila ada.
                for (key in listOf("csd-0", "csd-1", "csd-2")) {
                    if (format.containsKey(key)) {
                        decodeFormat.setByteBuffer(
                            key, format.getByteBuffer(key)
                        )
                    }
                }
                decodeFormat.setInteger(
                    MediaFormat.KEY_PCM_ENCODING,
                    android.media.AudioFormat.ENCODING_PCM_16BIT
                )
                codec.configure(decodeFormat, null, null, 0)
                codec.start()
                var inputDone = false
                val info = MediaCodec.BufferInfo()
                var guard = 0
                while (guard++ < 200_000) {
                    if (!inputDone) {
                        val idx = codec.dequeueInputBuffer(10_000)
                        if (idx >= 0) {
                            val buf = codec.getInputBuffer(idx)!!
                            val size = extractor.readSampleData(buf, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(
                                    idx, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(
                                    idx, 0, size,
                                    extractor.sampleTime, 0
                                )
                                extractor.advance()
                            }
                        }
                    }
                    val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                    if (outIdx >= 0) {
                        if (info.size > 0) {
                            val buf = codec.getOutputBuffer(outIdx)!!
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            buf.order(ByteOrder.LITTLE_ENDIAN)
                            while (buf.remaining() >= 2) {
                                out.add(buf.short)
                            }
                        }
                        val eos = info.flags and
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        codec.releaseOutputBuffer(outIdx, false)
                        if (eos) break
                    }
                }
            } finally {
                try { codec.stop() } catch (_: Throwable) {}
                codec.release()
            }
            require(out.isNotEmpty()) {
                "Audio pilihan gagal didekode."
            }
            return AwcEngine.Pcm(
                rate, chans,
                ShortArray(out.size) { out[it] }
            )
        } finally {
            extractor.release()
        }
    }
}

/** Kenali stasiun radio GTA V dari nama file .awc. */
object RadioStations {
    private val known = listOf(
        "los_santos_rock" to "Los Santos Rock Radio",
        "ls_rock" to "Los Santos Rock Radio",
        "non_stop_pop" to "Non-Stop-Pop FM",
        "nonstop" to "Non-Stop-Pop FM",
        "radio_los_santos" to "Radio Los Santos",
        "west_coast" to "West Coast Classics",
        "rebel" to "Rebel Radio",
        "channel_x" to "Channel X",
        "vinewood" to "Vinewood Boulevard Radio",
        "soulwax" to "Soulwax FM",
        "flylo" to "FlyLo FM",
        "worldwide" to "WorldWide FM",
        "lowdown" to "The Lowdown 91.1",
        "space" to "Space 103.2",
        "mirror_park" to "Radio Mirror Park",
        "blaine" to "Blaine County Radio",
        "wctr" to "WCTR",
        "talk" to "Radio Talk / WCTR",
        "lab" to "The Lab",
        "blonded" to "Blonded Los Santos 97.8 FM",
        "ifruit" to "iFruit Radio",
        "motomami" to "MOTOMAMI Los Santos",
        "media_player" to "Media Player",
        "kult" to "Kult FM",
        "still_slipping" to "Still Slipping Los Santos",
        "self" to "Self Radio",
        "funk" to "Funk / Disco",
        "jazz" to "Jazz",
        "country" to "Country",
        "punk" to "Punk / Channel X",
        "hiphop" to "Hip-Hop",
        "hip_hop" to "Hip-Hop",
        "electronic" to "Electronic / Dance",
        "dance" to "Electronic / Dance",
        "rock" to "Rock",
        "pop" to "Pop",
        "radio" to "Stasiun Radio"
    )

    fun recognize(fileName: String): String? {
        val name = fileName.lowercase()
        for ((key, label) in known) {
            if (name.contains(key)) return label
        }
        return null
    }

    fun isRadioName(fileName: String): Boolean {
        val name = fileName.lowercase()
        return name.endsWith(".awc") &&
            (recognize(name) != null || name.contains("stream") ||
                name.contains("music") || name.contains("song"))
    }
}
