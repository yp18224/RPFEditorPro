package com.example.rpfeditor

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.view.MotionEvent
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ===== Penampil 3D .yft (v0.7.92 uji) =====
// Contoh terbukti jalan: dlc.rpf Grotti VI kiriman Yudha
// (grottivi.yft LOD0 20 geometry, 24.885 vertex, 18 shader;
// tekstur pasangan grottivi.ytd DXT5). Parser membaca
// fragType -> drawable -> LOD0 -> model -> geometry, bahan
// dari shaderGroup, tekstur dari .ytd pasangan + tertanam.
// v0.7.89: screenshot Yudha membuktikan sisi luar bodi/pintu
// hilang karena backface culling terbalik, jadi culling
// dimatikan (penampil, bukan game). Roda visual GTA adalah
// file terpisah dari .yft mobil (di file hanya ada potongan
// hub), jadi roda pengganti dibuat di posisi bone hub_*
// dengan jari-jari dari tinggi hub di atas titik terendah
// bodi (Grotti: 0,249, sama dengan wheelScale 0,2489).

internal class ModelTexture(
    val name: String,
    val width: Int,
    val height: Int,
    val argb: IntArray
)

internal class ModelGeometry(
    val vertices: FloatArray, // pos3 normal3 uv2 per vertex
    val indices: ShortArray,
    val shaderHash: Int,
    val textureName: String?,
    val transparent: Boolean,
    val paint: Boolean,
    // Kanal warna cat dari matDiffuseColor (2,k,k,0):
    // 1 = primer, 2 = sekunder, 0 = bukan cat.
    val paintChannel: Int = 0,
    // Warna cat RGB dari carvariations.meta dlc (primer/
    // sekunder), -1 bila tidak diketahui.
    val paintColorRgb: Int = -1,
    // v0.7.96: hanya bahan berlubang asli (grille/mesh/
    // badge) yang alpha-nya dipakai memotong piksel;
    // alpha tekstur interior/mesin/plastik adalah peta
    // bayangan, bukan lubang, jadi tidak boleh memotong.
    val cutout: Boolean = false,
    // Lampu/dial menyala: tidak diredupkan cahaya.
    val emissive: Boolean = false,
    // v0.7.97: shader badge/decal/alpha memakai alpha
    // tekstur sebagai cakupan gambar (bukan peta bayangan).
    // Contoh fk8: lapisan vehicle_badges bertekstur
    // fk8_sign_1 (RGB putih, alpha 0 semua) menutupi kaca
    // sehingga kaca tampil putih pekat di v0.7.96.
    val alphaBlend: Boolean = false,
    // Bagian tipis dua sisi (mesh/badge/decal/ped).
    val doubleSided: Boolean = false,
    // Warna dasar polos (pelek/ban pengganti), -1 = ikut bahan.
    val baseColorRgb: Int = -1,
    // Kilau specular 0..1 (cat/pelek/kaca tinggi).
    val specular: Float = 0.15f,
    // Pengali terang tekstur (dinding ban gelap dinaikkan).
    val brightness: Float = 1f,
    // v0.7.99 pilihan baju ped: komponen drawable ini
    // (head/hair/uppr/lowr/hand/feet/jbib/accs/dll),
    // urutan varian modelnya di komponen itu, dan jumlah
    // varian model komponen itu. Null = bukan ped, selalu
    // tampil. Contoh Sophia: hair/jbib 5 varian, feet 3,
    // lowr 2, komponen lain 1.
    val pedComponent: String? = null,
    val pedVariant: Int = 0,
    val pedVariantCount: Int = 1
)

internal class VehicleModel(
    val name: String,
    val geometries: List<ModelGeometry>,
    val textures: Map<String, ModelTexture>,
    val center: FloatArray,
    val radius: Float,
    val vertexCount: Int,
    val missingTextures: List<String>,
    // Nama tekstur livery (sign) yang bisa diganti di
    // penampil, yang sedang tampil di urutan pertama.
    val liveryTextures: List<String> = emptyList(),
    // v0.7.99: model .ydd ped/pakaian. Tombol Baju
    // mengganti varian model tiap komponen (jumlahnya =
    // varian terbanyak satu komponen, Sophia 5), tombol
    // Warna mengganti varian warna tekstur diffuse tiap
    // komponen (huruf a/b/c... di nama *_diff_NNN_x_*,
    // Sophia terbanyak 16 pada feet).
    val isPed: Boolean = false,
    val pedModelCount: Int = 1,
    val pedTextureCount: Int = 1,
    // Bagian yang benar-benar tampil pada pilihan awal
    // (ped: satu varian per komponen, bukan semua varian
    // yang dimuat untuk tombol Baju).
    val visibleParts: Int = 0,
    val ytdTextureCount: Int = 0
)

internal object YftModel {
    private fun f32(r: BinReader, off: Int): Float =
        Float.fromBits(r.u32(off))

    fun parse(
        yftBytes: ByteArray, ytdBytesList: List<ByteArray>,
        // Warna cat primer/sekunder dari carvariations.meta
        // dlc kendaraan ini (RGB terkemas), null bila tidak ada.
        paintColorsRgb: IntArray? = null,
        // Jari-jari roda depan/belakang dari vehicles.meta
        // (wheelScale/wheelScaleRear), null bila tidak ada.
        // Contoh fk8 0,285: tebakan dari tinggi hub v0.7.96
        // hanya 0,23 sehingga ban tampil kecil dan tenggelam.
        wheelScales: FloatArray? = null,
        // Warna roda dari carvariations (indeks ke-4).
        wheelColorRgb: Int = -1
    ): VehicleModel {
        val parts = Rsc7.parse(yftBytes)
        // v0.7.94: selain .yft kendaraan (162), penampil
        // juga membaca .ydd ped/pakaian (165, contoh ped
        // Sophia kiriman Yudha: 19 drawable variasi
        // komponen). Drawable .ydd layout-nya sama dengan
        // drawable .yft (shaderGroup +0x10, LOD +0x50).
        val isYdd = parts.version == 165
        require(parts.version == 162 || isYdd) {
            "Versi resource ${parts.version} belum didukung penampil 3D (perlu .yft 162 atau .ydd 165)."
        }
        val sys = parts.system
        val gfx = parts.graphics
        val r = BinReader(sys)
        fun sysOff(ptr: Long, what: String): Int {
            val off = ptr - Rsc7.SYSTEM_BASE
            require(off in 0 until sys.size.toLong()) {
                "Pointer $what di luar system segment."
            }
            return off.toInt()
        }
        fun ptr(off: Int): Long = r.u64(off)
        fun cstr(off: Int): String = r.cString(off, sys.size)

        val drawables: List<Int>
        val name: String
        if (isYdd) {
            val count = r.u16(0x38)
            require(count in 1..256) {
                "Jumlah drawable .ydd tidak masuk akal: $count."
            }
            val arr = sysOff(ptr(0x30), "daftar drawable .ydd")
            drawables = (0 until count).map {
                sysOff(ptr(arr + it * 8), "drawable .ydd")
            }
            name = "ped"
        } else {
            drawables = listOf(sysOff(ptr(0x30), "drawable"))
            name = try {
                val np = ptr(0x58)
                if (np == 0L) "kendaraan" else cstr(sysOff(np, "nama"))
                    .substringAfterLast('/')
            } catch (_: Throwable) { "kendaraan" }
        }
        val drawable = drawables.first()

        // Shader tiap drawable + daftar tekstur tertanam.
        // Nama tekstur yang dirujuk shader dikumpulkan dulu,
        // baru tekstur .ytd di-decode yang dipakai saja:
        // contoh KR150 .ytd-nya 74 tekstur dan Sophia 119
        // tekstur, decode semuanya boros RAM dan memori GPU.
        data class Shader(val hash: Int, val texNames: List<String>, val paintChannel: Int = 0)
        data class Embedded(
            val name: String, val w: Int, val h: Int,
            val format: TexFormat, val levels: Int, val dataOff: Int
        )
        val embedded = mutableListOf<Embedded>()
        val shadersPerDrawable = mutableListOf<List<Shader>>()
        for (dr in drawables) {
            val shaders = mutableListOf<Shader>()
            val sgPtr = ptr(dr + 0x10)
            if (sgPtr != 0L) {
                val sg = sysOff(sgPtr, "shaderGroup")
                val dictPtr = ptr(sg + 0x08)
                if (dictPtr != 0L) {
                    try {
                        val dict = sysOff(dictPtr, "textureDictionary")
                        val count = r.u16(dict + 0x38)
                        if (count in 1..512) {
                            val arr = sysOff(ptr(dict + 0x30), "daftar tekstur tertanam")
                            for (i in 0 until count) {
                                val tp = ptr(arr + i * 8)
                                if (tp == 0L) continue
                                val t = sysOff(tp, "tekstur tertanam")
                                val tName = cstr(sysOff(ptr(t + 0x28), "nama tekstur"))
                                val w = r.u16(t + 0x50)
                                val h = r.u16(t + 0x52)
                                val fmtText = String(
                                    sys, t + 0x58, 4, Charsets.US_ASCII
                                ).trim()
                                val levels = max(1, r.u8(t + 0x5D))
                                val format = when (fmtText) {
                                    "DXT1" -> TexFormat.DXT1
                                    "DXT3" -> TexFormat.DXT3
                                    "DXT5" -> TexFormat.DXT5
                                    else -> null
                                } ?: continue
                                val dataOff = ptr(t + 0x70) -
                                    Rsc7.GRAPHICS_BASE
                                if (dataOff < 0 || dataOff >= gfx.size) continue
                                embedded.add(
                                    Embedded(
                                        tName, w, h, format, levels,
                                        dataOff.toInt()
                                    )
                                )
                            }
                        }
                    } catch (_: Throwable) {
                        // Tekstur tertanam gagal: lanjut polos.
                    }
                }
                val shaderCount = r.u16(sg + 0x18)
                require(shaderCount in 1..1024) { "Jumlah shader tidak wajar." }
                val shaderArr = sysOff(ptr(sg + 0x10), "daftar shader")
                for (i in 0 until shaderCount) {
                    val sp = ptr(shaderArr + i * 8)
                    if (sp == 0L) { shaders.add(Shader(0, emptyList(), 0)); continue }
                    val s = sysOff(sp, "shader")
                    val hash = r.u32(s + 0x08)
                    val paramCount = r.u8(s + 0x10)
                    val names = mutableListOf<String>()
                    var paintChannel = 0
                    val paramPtr = ptr(s)
                    if (paramPtr != 0L && paramCount in 1..64) {
                        val params = sysOff(paramPtr, "parameter shader")
                        for (p in 0 until paramCount) {
                            val type = r.u64(params + p * 16)
                            val value = r.u64(params + p * 16 + 8)
                            if (value == 0L) continue
                            try {
                                val vo = sysOff(value, "nilai parameter")
                                if (vo + 16 <= sys.size) {
                                    val f0 = f32(r, vo)
                                    val f1 = f32(r, vo + 4)
                                    val f2 = f32(r, vo + 8)
                                    val f3 = f32(r, vo + 12)
                                    if (f0 == 2f && f1 == f2 &&
                                        f3 == 0f && f1 in 1f..6f &&
                                        f1 == f1.toInt().toFloat()
                                    ) paintChannel = f1.toInt()
                                }
                            } catch (_: Throwable) { }
                            if (type > 0x1000) continue
                            try {
                                val t = sysOff(value, "placeholder tekstur")
                                val np = ptr(t + 0x28)
                                if (np != 0L) names.add(cstr(sysOff(np, "nama tekstur shader")))
                            } catch (_: Throwable) { }
                        }
                    }
                    shaders.add(Shader(hash, names, paintChannel))
                }
            }
            shadersPerDrawable.add(shaders)
        }

        // v0.7.99 permintaan Yudha: ped punya beberapa
        // pilihan baju/model, jadi penampil diberi tombol
        // pilihan seperti Warna/Livery kendaraan. Semua
        // drawable .ydd dimuat dan ditandai komponen +
        // urutan variannya (dari awalan nama tekstur
        // diffuse-nya: head/hair/uppr/lowr/hand/feet/
        // jbib/accs/dll, nomor _NNN_ adalah variannya);
        // renderer hanya menggambar satu varian per
        // komponen sesuai tombol Baju, jadi outfit tidak
        // bertumpuk. Contoh Sophia: 19 drawable, hair dan
        // jbib masing-masing 5 varian, feet 3, lowr 2,
        // head/uppr/hand/accs masing-masing 1. Drawable
        // tunggal (pakaian/helm) selalu ditampilkan.
        data class PedDrawable(
            val component: String, val variant: Int,
            val variantCount: Int
        )
        val pedDrawables: Map<Int, PedDrawable> = if (!isYdd) {
            emptyMap()
        } else {
            val known = setOf(
                "head", "berd", "hair", "uppr", "lowr", "hand",
                "feet", "teef", "accs", "task", "decl", "jbib",
                "phead"
            )
            val info = mutableMapOf<Int, Pair<String, Int>>()
            for ((di, shaders) in shadersPerDrawable.withIndex()) {
                val diffuse = shaders.firstOrNull()?.texNames
                    ?.firstOrNull {
                        val l = it.lowercase()
                        l.contains("_diff") || l.contains("diff_")
                    } ?: shaders.firstOrNull()?.texNames
                    ?.firstOrNull()
                val prefix = diffuse?.lowercase()
                    ?.substringBefore('_') ?: ""
                val key = if (prefix in known) prefix
                    else "drawable$di"
                val variant = diffuse?.let {
                    Regex("_(\\d{3})_").find(it.lowercase())
                        ?.groupValues?.get(1)?.toIntOrNull()
                } ?: 999
                info[di] = key to variant
            }
            val byComponent = info.entries.groupBy { it.value.first }
            val result = mutableMapOf<Int, PedDrawable>()
            for ((component, entries) in byComponent) {
                val sorted = entries.sortedWith(
                    compareBy({ it.value.second }, { it.key })
                )
                for ((rank, entry) in sorted.withIndex()) {
                    result[entry.key] = PedDrawable(
                        component, rank, sorted.size
                    )
                }
            }
            result
        }
        val pedModelCount = pedDrawables.values
            .maxOfOrNull { it.variantCount } ?: 1
        // Semua drawable dimuat; pilihan varian per
        // komponen dilakukan renderer (tombol Baju).
        val selectedDrawables: List<Int> =
            drawables.indices.toList()

        // vehicle_paint1..9 (joaat). Grotti memakai paint3
        // (0xE029BF8E) untuk bodi dan paint4 untuk livery.
        fun isPaint(hash: Int): Boolean = hash in intArrayOf(
            0xF9FB7331.toInt(), 0xEDE85B0B.toInt(),
            0xE029BF8E.toInt(), 0xC0CB80D2.toInt(),
            0xB305E547.toInt(), 0xA17C4234.toInt(),
            0x953229A0.toInt(), 0x86598BEF.toInt(),
            0x77F6EF2A.toInt()
        )
        // v0.7.96: contoh fk8/gsxr19/gxa90/rx7tunable
        // kiriman Yudha kaca dan interior banyak tidak
        // tampil. Sebabnya tiga: (1) semua bahan yang nama
        // teksturnya mengandung "glass" dianggap tembus
        // pandang, termasuk lampu yang memakai glassdirt;
        // (2) alpha kaca dikali alpha tekstur kaca yang
        // memang kecil sehingga kaca nyaris hilang;
        // (3) alpha tekstur interior/grille/mesin dipakai
        // memotong piksel padahal itu peta bayangan.
        // Sekarang tembus pandang hanya shader kaca asli:
        // vehicle_vehglass, vehicle_glass, dan hash kaca
        // mod fk8/rx7 (c9866cc2).
        fun isGlass(hash: Int, names: List<String>): Boolean =
            hash == 0x7C98D207.toInt() ||
                hash == 0xC9866CC2.toInt() ||
                hash == 0x8E666507.toInt() ||
                hash == 0xA1046951.toInt() ||
                names.firstOrNull()?.lowercase() in setOf(
                    "glass", "glass2", "generic_glass",
                    "glass_clear", "glass_grey", "rx7_glass_drk"
                )
        // Shader yang alpha teksturnya adalah cakupan:
        // vehicle_badges, vehicle_decal(s), vehicle_alpha,
        // vehicle_cutout. Tanpa ini lapisan sign putih
        // ber-alpha 0 fk8 menutupi kaca (screenshot Yudha
        // v0.7.96), interior_b putih menutupi interior, dan
        // decal interior gxa90 tampil pekat.
        fun isAlphaShader(hash: Int): Boolean = hash in intArrayOf(
            0xFFE6FBEA.toInt(), 0x57FD87B6.toInt(),
            0xE1A53CDD.toInt(), 0x2A257E59.toInt(),
            0x2239AB26.toInt()
        )
        fun isLiveryName(n: String): Boolean {
            val l = n.lowercase()
            return l.contains("_sign") || l.contains("livery")
        }
        fun isNonDiffuse(n: String): Boolean {
            val l = n.lowercase()
            return l.endsWith("_n") || l.endsWith("_s") ||
                l.endsWith("_nm") || l.endsWith("_sp") ||
                l.contains("_normal") || l.contains("normal") ||
                l.contains("spec") || l.contains("mud") ||
                l.contains("_env") || l.contains("worn") ||
                l.contains("blank") || l.contains("material") ||
                l.contains("opacity") || l.contains("dirt") ||
                l.contains("burnt") || l.contains("_ao") ||
                l.contains("tyrewall") || l == "black"
        }

        // v0.7.96 permintaan Yudha: penampil harus
        // menampilkan SEMUA isi .ytd-nya. Semua tekstur
        // dari semua .ytd yang terkumpul (dan tekstur
        // tertanam model) di-decode dan diunggah, bukan
        // hanya yang terpilih satu per shader seperti
        // v0.7.95. Ukuran decode diperkecil mengikuti
        // jumlah tekstur (sign/livery tetap lebih besar)
        // supaya dlc besar seperti gsxr19 (74 tekstur)
        // dan gxa90 (sign 4096) tidak kehabisan memori:
        // isinya tetap semua tampil, hanya resolusi
        // penampilnya yang dibatasi.
        val ytdDocs = mutableListOf<YtdFile>()
        val presentNames = linkedSetOf<String>()
        for (ytdBytes in ytdBytesList) {
            try {
                val doc = YtdFile.parse(ytdBytes)
                ytdDocs.add(doc)
                for (tex in doc.textures) {
                    presentNames.add(tex.name.lowercase())
                }
            } catch (_: Throwable) {
                // .ytd pasangan rusak: model tetap tampil polos.
            }
        }
        for (emb in embedded) presentNames.add(emb.name.lowercase())
        fun present(n: String): Boolean =
            n.lowercase() in presentNames
        val totalTex = presentNames.size
        // v0.8.9: laporan Yudha livery kr150 tidak se-HD
        // sebelumnya. Sebabnya batas decode turun mengikuti
        // JUMLAH semua tekstur .ytd (kr150 74 tekstur ->
        // 384), padahal tekstur bodi "kr150" bukan bernama
        // sign/livery sehingga ikut diperkecil. Sekarang
        // tekstur yang benar-benar dirujuk shader model
        // (diffuse pertama tiap bahan + sign/livery) tetap
        // di-decode besar seperti sebelum semua isi .ytd
        // dimuat, sedangkan tekstur lain yang tidak dirujuk
        // tetap kecil supaya RAM aman. Semua isi .ytd tetap
        // dimuat dan tampil.
        val referencedTex = linkedSetOf<String>()
        for (shaders in shadersPerDrawable) {
            for (sh in shaders) {
                sh.texNames.firstOrNull()?.let {
                    referencedTex.add(it.lowercase())
                }
                for (n in sh.texNames) {
                    if (isLiveryName(n) ||
                        (!isNonDiffuse(n) && present(n))
                    ) referencedTex.add(n.lowercase())
                }
            }
        }
        // v0.9.1 berbasis v0.8.9 + perbaikan Misaki:
        // tekstur normal/spec/env yang tidak digambar
        // tidak di-decode (478 MB di Misaki) dan tekstur
        // dirujuk/diffuse didahulukan, supaya tekstur
        // badan besar tidak hilang diam-diam karena RAM
        // penuh. Batas ukuran v0.8.9 tetap berlaku.
        fun skipTexture(n: String): Boolean {
            val l = n.lowercase()
            if (isLiveryName(l)) return false
            if (l.contains("tyrewall") ||
                l.contains("tire_wall") ||
                l.contains("tyre_wall")
            ) return false
            return isNonDiffuse(l)
        }
        fun texPriority(n: String): Int {
            val l = n.lowercase()
            return when {
                l in referencedTex -> 0
                l.contains("_diff") || isLiveryName(l) -> 1
                else -> 2
            }
        }
        val refCap = when {
            referencedTex.size > 60 -> 512
            referencedTex.size > 28 -> 1024
            else -> 2048
        }
        val maxTexDim = when {
            totalTex > 120 -> 256
            totalTex > 60 -> 384
            totalTex > 30 -> 512
            else -> 1024
        }
        fun baseTexCap(name: String): Int = when {
            isLiveryName(name) -> maxOf(1024, refCap)
            name.lowercase() in referencedTex -> refCap
            else -> maxTexDim
        }
        // v0.9.2: crash OOM Misaki di v0.9.1 (heap 512 MB
        // penuh). Perkirakan total piksel hasil decode
        // SEBELUM decode, lalu turunkan batas ukuran
        // bertahap sampai totalnya di bawah anggaran
        // 96 MB. Tekstur dirujuk/diffuse tetap didahulukan
        // urutannya, jadi yang turun hanya resolusi
        // penampil, bukan tekstur badan hilang/abu-abu.
        val plannedTex = linkedMapOf<String, Pair<Int, Int>>()
        for (doc in ytdDocs) for (tex in doc.textures) {
            val k = tex.name.lowercase()
            if (!skipTexture(tex.name) &&
                TexCodec.canDecode(tex.format) &&
                tex.width > 0 && tex.height > 0 &&
                k !in plannedTex
            ) plannedTex[k] = tex.width to tex.height
        }
        for (emb in embedded) {
            val k = emb.name.lowercase()
            if (!skipTexture(emb.name) && k !in plannedTex)
                plannedTex[k] = emb.w to emb.h
        }
        fun plannedBytes(scale: Int): Long {
            var total = 0L
            for ((name, wh) in plannedTex) {
                val cap = max(256, baseTexCap(name) / scale)
                var w = wh.first; var h = wh.second
                while (w > cap || h > cap) {
                    w = max(1, w / 2); h = max(1, h / 2)
                    if (w <= cap && h <= cap) break
                }
                total += min(w, cap).toLong() *
                    min(h, cap).toLong() * 4L
            }
            return total
        }
        var capScale = 1
        while (plannedBytes(capScale) > 96L * 1024 * 1024 &&
            capScale < 8
        ) capScale *= 2
        fun texCap(name: String): Int =
            max(256, baseTexCap(name) / capScale)
        fun downsample(
            dw: Int, dh: Int, px: IntArray, cap: Int
        ): Triple<Int, Int, IntArray> {
            if (dw <= cap && dh <= cap) return Triple(dw, dh, px)
            val step = maxOf(
                (dw + cap - 1) / cap, (dh + cap - 1) / cap
            )
            val nw = max(1, dw / step); val nh = max(1, dh / step)
            val out = IntArray(nw * nh)
            for (y in 0 until nh) {
                val sy = min(dh - 1, y * step)
                for (x in 0 until nw) {
                    out[y * nw + x] =
                        px[sy * dw + min(dw - 1, x * step)]
                }
            }
            return Triple(nw, nh, out)
        }
        val textures = linkedMapOf<String, ModelTexture>()
        var decodedBytes = 0L
        val allYtdTex = ytdDocs.flatMap { it.textures }
            .sortedBy { texPriority(it.name) }
        for (tex in allYtdTex) {
                val key = tex.name.lowercase()
                if (textures.containsKey(key)) continue
                if (skipTexture(tex.name)) continue
                if (!TexCodec.canDecode(tex.format)) continue
                if (tex.width <= 0 || tex.height <= 0) continue
                val cap = texCap(tex.name)
                var level = 0
                var w = tex.width
                var h = tex.height
                while ((w > cap || h > cap) &&
                    level < tex.levels - 1
                ) {
                    w = max(1, w / 2); h = max(1, h / 2); level++
                }
                try {
                    val (dw, dh, px) = TexCodec.decodeLevel(
                        tex.format, tex.width, tex.height, tex.levels,
                        tex.dataSlice(), level
                    )
                    val (fw, fh, fpx) = downsample(dw, dh, px, cap)
                    val bytes = fw.toLong() * fh * 4L
                    if (decodedBytes + bytes >
                        128L * 1024 * 1024 &&
                        texPriority(tex.name) > 0
                    ) continue
                    decodedBytes += bytes
                    textures[key] = ModelTexture(tex.name, fw, fh, fpx)
                } catch (_: Throwable) { }
        }
        for (emb in embedded.sortedBy { texPriority(it.name) }) {
            val key = emb.name.lowercase()
            if (textures.containsKey(key)) continue
            if (skipTexture(emb.name)) continue
            try {
                val cap = texCap(emb.name)
                var level = 0
                var lw = emb.w; var lh = emb.h
                while ((lw > cap || lh > cap) &&
                    level < emb.levels - 1
                ) {
                    lw = max(1, lw / 2); lh = max(1, lh / 2)
                    level++
                }
                val slice = Rsc7.Slice(
                    gfx, emb.dataOff, gfx.size - emb.dataOff
                )
                val (dw, dh, px) = TexCodec.decodeLevel(
                    emb.format, emb.w, emb.h, emb.levels, slice, level
                )
                val (fw, fh, fpx) = downsample(dw, dh, px, cap)
                val bytes = fw.toLong() * fh * 4L
                if (decodedBytes + bytes >
                    128L * 1024 * 1024 &&
                    texPriority(emb.name) > 0
                ) continue
                decodedBytes += bytes
                textures[key] = ModelTexture(emb.name, fw, fh, fpx)
            } catch (_: Throwable) { }
        }
        val ytdTexTotal = ytdDocs.flatMap { it.textures }
            .map { it.name.lowercase() }.distinct().size
        // Lepas segment .ytd besar sebelum membangun
        // geometri: piksel hasil decode sudah di textures.
        ytdDocs.clear()
        // Varian warna tekstur ped dari isi .ytd: nama
        // diffuse *_diff_NNN_x_* dengan x huruf varian
        // warna (Sophia feet_diff_000_a..p = 16 warna,
        // jbib 5, accs 4, hand 3, head/uppr/lowr 2).
        // Tombol Warna ped mengganti huruf ini di semua
        // komponen sekaligus, berhenti di varian terakhir
        // tiap komponen.
        val pedTextureCount: Int = if (!isYdd) 1 else {
            val components = pedDrawables.values
                .map { it.component }.toSet()
            val diffuseRe =
                Regex("^([a-z]+)_diff_(\\d{3})_([a-z])_")
            val letters = mutableMapOf<String, MutableSet<String>>()
            for (key in textures.keys) {
                val m = diffuseRe.find(key) ?: continue
                if (m.groupValues[1] !in components) continue
                val group = m.groupValues[1] + m.groupValues[2]
                letters.getOrPut(group) { mutableSetOf() }
                    .add(m.groupValues[3])
            }
            maxOf(1, letters.values.maxOfOrNull { it.size } ?: 1)
        }
        // Isi tiap tekstur: seberapa banyak pikselnya
        // benar-benar terlihat (alpha) dan berwarna.
        // Dipakai memilih livery yang ada isinya: contoh
        // fk8 sign_1..4 kosong semua (alpha 0), gxa90
        // a90_sign_1 kosong tetapi sign_2..7 berisi,
        // rx7 skin_sign_1 kosong tetapi skin_sign_2
        // berisi, gsxr19 sign_1 berisi penuh.
        fun texContent(key: String): Double {
            val t = textures[key.lowercase()] ?: return -1.0
            val px = t.argb
            if (px.isEmpty()) return -1.0
            val step = max(1, px.size / 4096)
            var n = 0; var opaque = 0; var alphaSum = 0L
            var i = 0
            while (i < px.size) {
                val a = (px[i] ushr 24) and 0xFF
                alphaSum += a
                if (a > 24) opaque++
                n++; i += step
            }
            if (n == 0) return -1.0
            return opaque.toDouble() / n +
                (alphaSum.toDouble() / n) / 255.0
        }
        // Livery terbaik dari isi .ytd: varian sign/livery
        // bernomor terkecil yang isinya nyata.
        val bestLivery: String? = textures.keys
            .filter { isLiveryName(it) }
            .map { it to texContent(it) }
            .filter { it.second > 0.06 }
            .sortedWith(
                compareBy(
                    { Regex("_(\\d+)$").find(it.first)
                        ?.groupValues?.get(1)?.toIntOrNull() ?: 99 },
                    { -it.second }
                )
            )
            .firstOrNull()?.first
        // Daftar livery untuk tombol ganti livery: yang
        // tampil sekarang dulu, lalu varian sign berisi
        // lain, terakhir sign kosong (tampil warna cat
        // polos) bila ada.
        val liveryTextures: List<String> = run {
            val signs = textures.keys.filter { isLiveryName(it) }
                .sortedWith(
                    compareBy(
                        { Regex("_(\\d+)$").find(it)
                            ?.groupValues?.get(1)?.toIntOrNull() ?: 99 },
                        { it }
                    )
                )
            val filled = signs.filter { texContent(it) > 0.06 }
            val empty = signs.filter { texContent(it) <= 0.06 }
            val ordered = mutableListOf<String>()
            if (bestLivery != null) ordered.add(bestLivery)
            for (n in filled) if (n !in ordered) ordered.add(n)
            if (empty.isNotEmpty()) ordered.add(empty.first())
            ordered
        }
        // Pilihan tekstur diffuse tiap shader.
        // - Cat bodi: sign yang dirujuk bila berisi, lalu
        //   diffuse yang dirujuk (KR150 "kr150"), lalu
        //   livery terbaik dari isi .ytd (gxa90/rx7 yang
        //   sign_1-nya kosong), lalu sign kosong itu
        //   sendiri agar warna cat tampil (fk8).
        // - Bahan lain: tekstur pertama shader adalah
        //   diffuse-nya; bila itu tekstur bersama yang
        //   tidak ada di dlc (mis. "black"), tampil warna
        //   bahan polos, BUKAN peta spec/normal urutan
        //   berikutnya yang dulu membuat bodi bergaris
        //   kotak-kotak dan interior putih.
        fun selectTexture(
            hash: Int, texNames: List<String>
        ): String? {
            if (isPaint(hash)) {
                val refSign = texNames.firstOrNull {
                    isLiveryName(it) && present(it)
                }
                if (refSign != null && texContent(refSign) > 0.06) {
                    return refSign
                }
                // v0.9.3: Skyline Yudha liverynya tidak
                // tampil. Shader bodi paint3-nya merujuk
                // uvmap1/uvmap2 (template putih), sedangkan
                // livery aslinya tekstur sign di .ytd
                // (madicka_sign_2) yang tidak dirujuk shader
                // mana pun, jadi diffuse template dipilih
                // dan sign tidak pernah tampil. Bahan cat
                // livery (paint3/paint4) kini memakai sign
                // berisi dari .ytd lebih dulu.
                if (bestLivery != null &&
                    (hash == 0xE029BF8E.toInt() ||
                        hash == 0xC0CB80D2.toInt())
                ) return bestLivery
                val refDiffuse = texNames.firstOrNull {
                    !isLiveryName(it) && !isNonDiffuse(it) &&
                        present(it)
                }
                if (refDiffuse != null) return refDiffuse
                if (bestLivery != null) return bestLivery
                return refSign
                    ?: texNames.firstOrNull { isLiveryName(it) }
            }
            if (hash == 0x8A7A2BEF.toInt()) {
                // Plat nomor: diffuse di urutan kedua.
                return texNames.getOrNull(1)
                    ?: texNames.firstOrNull()
            }
            val first = texNames.firstOrNull() ?: return null
            if (isNonDiffuse(first)) return null
            return first
        }
        val selectedTex = mutableMapOf<Pair<Int, Int>, String?>()
        for (di in selectedDrawables) {
            for ((si, sh) in shadersPerDrawable[di].withIndex()) {
                selectedTex[di to si] =
                    selectTexture(sh.hash, sh.texNames)
            }
        }

        val geometries = mutableListOf<ModelGeometry>()
        val missing = linkedSetOf<String>()
        var totalVerts = 0
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var maxZ = -Float.MAX_VALUE

        for (di in selectedDrawables) {
        val dr = drawables[di]
        val shaders = shadersPerDrawable[di]
        var lodOff = -1
        for (lod in 0..3) {
            val lp = ptr(dr + 0x50 + lod * 8)
            if (lp != 0L) { lodOff = sysOff(lp, "LOD$lod"); break }
        }
        if (lodOff < 0) continue
        val modelCount = r.u16(lodOff + 0x08)
        if (modelCount !in 1..64) continue
        val modelArr = sysOff(ptr(lodOff), "daftar model")
        for (m in 0 until modelCount) {
            val mp = ptr(modelArr + m * 8)
            if (mp == 0L) continue
            val model = sysOff(mp, "model")
            val geomCount = r.u16(model + 0x10)
            require(geomCount in 1..512) { "Jumlah geometry .yft tidak wajar." }
            val geomArr = sysOff(ptr(model + 0x08), "daftar geometry")
            val shaderIdxPtr = ptr(model + 0x20)
            val shaderIdxOff = if (shaderIdxPtr == 0L) -1
                else sysOff(shaderIdxPtr, "indeks shader")
            for (g in 0 until geomCount) {
                val gp = ptr(geomArr + g * 8)
                if (gp == 0L) continue
                val geom = sysOff(gp, "geometry")
                val indexCount = r.u32(geom + 0x58)
                val stride = r.u16(geom + 0x70)
                val vb = sysOff(ptr(geom + 0x18), "vertexBuffer")
                // v0.7.94: contoh motor KR150 kiriman Yudha
                // jumlah titik di geometry (geom+0x60) nol di
                // semua 98 bagian, padahal vertex buffer
                // (vb+0x18) memuat jumlah sebenarnya dan data
                // vertex/index-nya utuh. Grotti normal di
                // kedua tempat. Jadi bila geometry nol, pakai
                // jumlah dari vertex buffer.
                var vertexCount = r.u16(geom + 0x60)
                if (vertexCount == 0) {
                    val vbCount = r.u64(vb + 0x18)
                    if (vbCount in 1..65535) {
                        vertexCount = vbCount.toInt()
                    }
                }
                if (vertexCount == 0 || indexCount == 0 || stride < 12) continue
                require(vertexCount <= 65535 && indexCount <= 3_000_000) {
                    "Geometry .yft terlalu besar."
                }
                val dataOff = sysOff(ptr(vb + 0x20), "data vertex")
                val declOff = sysOff(ptr(vb + 0x30), "deklarasi vertex")
                val mask = r.u32(declOff)
                // Offset elemen dari mask + nibble tipe.
                val elemOff = IntArray(16) { -1 }
                var acc = 0
                for (slot in 0 until 16) {
                    if (mask and (1 shl slot) == 0) continue
                    val nibbleByte = r.u8(declOff + 8 + slot / 2)
                    val type = if (slot % 2 == 0) nibbleByte and 0xF
                        else (nibbleByte ushr 4) and 0xF
                    val size = when (type) {
                        6 -> 12; 7 -> 16; 5 -> 8; 9 -> 4
                        0 -> 4; 1 -> 8; 2 -> 12; 3 -> 16
                        4 -> 4; 8 -> 2; 10 -> 4; 11 -> 4
                        12 -> 4; 13 -> 8; 14 -> 4; 15 -> 4
                        else -> 4
                    }
                    elemOff[slot] = acc
                    acc += size
                }
                val ib = sysOff(ptr(geom + 0x38), "indexBuffer")
                val indexOff = sysOff(ptr(ib + 0x10), "data index")
                require(dataOff + vertexCount * stride <= sys.size) {
                    "Data vertex .yft melewati segment."
                }
                require(indexOff + indexCount * 2 <= sys.size) {
                    "Data index .yft melewati segment."
                }
                val shaderIndex = if (shaderIdxOff >= 0)
                    r.u16(shaderIdxOff + g * 2) else 0
                val shader = shaders.getOrNull(shaderIndex)
                val hash = shader?.hash ?: 0
                val paint = isPaint(hash)
                // UV bodi/livery = UV1 untuk paint, selain itu UV0.
                // v0.7.95: contoh motor KR150 kiriman Yudha
                // bodinya biru polos gelap karena shader cat
                // vehicle_paint1-nya memakai tekstur diffuse
                // "kr150" di UV0, sedangkan UV1-nya ada di
                // deklarasi tetapi isinya nol semua, jadi
                // seluruh bodi mengambil satu titik tekstur.
                // Grotti vehicle_paint3 sebaliknya: UV1-nya
                // berisi peta livery sign yang sebenarnya dan
                // UV0-nya skala besar untuk detail. Jadi UV1
                // hanya dipakai bila isinya benar-benar
                // menyebar; UV1 kosong/nol jatuh ke UV0.
                var uv1Usable = false
                if (paint && elemOff[7] >= 0 && elemOff[6] >= 0) {
                    var minU = Float.MAX_VALUE
                    var maxU = -Float.MAX_VALUE
                    var minV = Float.MAX_VALUE
                    var maxV = -Float.MAX_VALUE
                    val o7 = elemOff[7]
                    for (v in 0 until vertexCount) {
                        val base = dataOff + v * stride + o7
                        val u = f32(r, base)
                        val w = f32(r, base + 4)
                        if (u < minU) minU = u
                        if (u > maxU) maxU = u
                        if (w < minV) minV = w
                        if (w > maxV) maxV = w
                    }
                    uv1Usable = (maxU - minU) > 0.001f ||
                        (maxV - minV) > 0.001f
                }
                val uvSlot = if (paint && elemOff[7] >= 0 &&
                    (elemOff[6] < 0 || uv1Usable)
                ) 7
                    else if (elemOff[6] >= 0) 6 else 7
                val verts = FloatArray(vertexCount * 8)
                for (v in 0 until vertexCount) {
                    val base = dataOff + v * stride
                    val x = f32(r, base); val y = f32(r, base + 4)
                    val z = f32(r, base + 8)
                    // GTA (x kanan, y depan, z atas) -> GL (x, z, -y)
                    verts[v * 8] = x; verts[v * 8 + 1] = z
                    verts[v * 8 + 2] = -y
                    if (elemOff[3] >= 0) {
                        verts[v * 8 + 3] = f32(r, base + elemOff[3])
                        verts[v * 8 + 4] = f32(r, base + elemOff[3] + 8)
                        verts[v * 8 + 5] = -f32(r, base + elemOff[3] + 4)
                    } else {
                        verts[v * 8 + 4] = 1f
                    }
                    if (uvSlot in 0..15 && elemOff[uvSlot] >= 0) {
                        verts[v * 8 + 6] = f32(r, base + elemOff[uvSlot])
                        // v0.7.93: TANPA balik V. Tekstur diunggah
                        // apa adanya (baris atas dulu) sehingga
                        // GL v=0 = baris atas, sama seperti UV
                        // GTA. Balik V di v0.7.91/92 membuat
                        // pintu Grotti mengambil area tekstur
                        // kosong (alpha 0, RGB putih/gelap)
                        // sehingga pintu putih dan bawahnya
                        // gelap seperti tembus interior.
                        verts[v * 8 + 7] =
                            f32(r, base + elemOff[uvSlot] + 4)
                    }
                    minX = min(minX, x); maxX = max(maxX, x)
                    minY = min(minY, z); maxY = max(maxY, z)
                    minZ = min(minZ, -y); maxZ = max(maxZ, -y)
                }
                val indices = ShortArray(indexCount)
                for (i in 0 until indexCount) {
                    indices[i] = r.u16(indexOff + i * 2).toShort()
                }
                // Tekstur terpilih sudah ditentukan sebelum
                // decode (lihat selectTexture di atas).
                val texName = selectedTex[di to shaderIndex]
                if (texName != null &&
                    !textures.containsKey(texName.lowercase())
                ) missing.add(texName)
                geometries.add(
                    ModelGeometry(
                        verts, indices, hash, texName,
                        transparent = isGlass(hash, shader?.texNames ?: emptyList()),
                        paint = paint,
                        paintChannel = if (paint)
                            (shader?.paintChannel ?: 0) else 0,
                        cutout = isAlphaShader(hash) || run {
                            val tn = (texName ?: "").lowercase()
                            tn.contains("grille") ||
                                tn.contains("grill") ||
                                tn.contains("mesh") ||
                                tn.contains("badge") ||
                                tn.contains("logo")
                        },
                        emissive = hash == 0xE515A6E7.toInt() ||
                            hash == 0x0F8BD089.toInt(),
                        alphaBlend = isAlphaShader(hash),
                        doubleSided = isYdd ||
                            isAlphaShader(hash) ||
                            hash == 0xD963B58B.toInt(),
                        specular = when {
                            paint -> 0.85f
                            isGlass(hash, shader?.texNames
                                ?: emptyList()) -> 0.9f
                            hash == 0x0A93D31C.toInt() -> 0.9f
                            hash == 0x1D5F09CE.toInt() -> 0.45f
                            else -> 0.18f
                        },
                        paintColorRgb = if (paint &&
                            paintColorsRgb != null &&
                            paintColorsRgb.isNotEmpty()
                        ) {
                            val ch = shader?.paintChannel ?: 0
                            if (ch == 2 && paintColorsRgb.size > 1)
                                paintColorsRgb[1]
                            else paintColorsRgb[0]
                        } else -1,
                        pedComponent =
                            pedDrawables[di]?.component,
                        pedVariant =
                            pedDrawables[di]?.variant ?: 0,
                        pedVariantCount =
                            pedDrawables[di]?.variantCount ?: 1
                    )
                )
                totalVerts += vertexCount
            }
        }
        }
        require(geometries.isNotEmpty()) { "Tidak ada geometry model yang terbaca." }

        // Roda pengganti di bone hub_* (lihat catatan di atas),
        // hanya .yft kendaraan, bukan .ydd ped.
        try {
            if (!isYdd) {
            val skPtr = ptr(drawable + 0x18)
            if (skPtr != 0L) {
                val sk = sysOff(skPtr, "skeleton")
                val boneCount = r.u16(sk + 0x5E)
                val boneArr = sysOff(ptr(sk + 0x20), "daftar bone")
                val hubs = mutableListOf<FloatArray>()
                val wheelBones = mutableListOf<FloatArray>()
                if (boneCount in 1..512) {
                    for (b in 0 until boneCount) {
                        val bone = boneArr + b * 0x50
                        val np = ptr(bone + 0x38)
                        if (np == 0L) continue
                        val boneName = cstr(sysOff(np, "nama bone"))
                            .lowercase()
                        val pos = floatArrayOf(
                            f32(r, bone + 0x10), f32(r, bone + 0x14),
                            f32(r, bone + 0x18)
                        )
                        when {
                            boneName.startsWith("hub_") -> hubs.add(pos)
                            boneName in setOf(
                                "wheel_lf", "wheel_rf",
                                "wheel_lr", "wheel_rr"
                            ) -> wheelBones.add(pos)
                        }
                    }
                }
                // v0.7.94: motor KR150 tidak punya bone hub_*
                // dan hanya dua bone wheel_* yang posisinya
                // relatif terhadap fork/swingarm, bukan posisi
                // dunia (wheel_lf z-nya di bawah bodi), dan
                // roda motor sudah ada di geometry modelnya.
                // Roda pengganti hanya untuk mobil: bone hub_*
                // atau empat bone wheel_* sekaligus.
                // Tekstur ban/pelek dari isi .ytd.
                fun pickTex(vararg words: String): String? =
                    textures.keys
                        .filter { k ->
                            words.any { k.contains(it) } &&
                                !isNonDiffuse(k) &&
                                !Regex("_s\\d+$").containsMatchIn(k) &&
                                !k.contains("caliper") &&
                                !k.contains("calliper")
                        }
                        .sortedBy { k ->
                            when {
                                k == "tyre" || k == "tire" ||
                                    k == "rim" || k == "disk" -> 0
                                k.endsWith("_d") -> 1
                                else -> 2
                            }
                        }
                        .firstOrNull()
                // v0.7.98 permintaan Yudha: ban dan velg
                // mengikuti apa yang ada di file .ytd-nya,
                // semua isi .ytd tergambarkan di preview.
                // Tekstur ban ada dua bentuk: atlas lingkaran
                // (fk8/gxa90 tyre, rx7 wheel_b: dinding ban
                // melingkar + tapak di tengah) dan strip
                // (dyfurai dy_tire_wall lebar untuk dinding,
                // dy_tire tinggi untuk tapak). Tekstur velg
                // (gxa90 rim atlas, rx7 ext_rim_d gambar velg
                // tampak depan di separuh kiri) dipakai pada
                // jari-jari/bibir velg; warna dan jumlah
                // jari-jarinya dibaca dari gambarnya.
                val treadTex = pickTex(
                    "fronttyre", "backtyre", "tyre", "tire",
                    "wheel_b"
                )?.takeIf { !it.contains("wall") }
                    ?: pickTex("wheel_b")
                val sidewallTex = textures.keys
                    .filter { k ->
                        (k.contains("tyrewall") ||
                            k.contains("tire_wall") ||
                            k.contains("tyre_wall")) &&
                            !k.contains("spec") &&
                            !k.contains("normal") &&
                            !k.contains("dirt") &&
                            !k.endsWith("_n") &&
                            !k.endsWith("_sp")
                    }
                    .sortedBy { k ->
                        if (k.contains("generic")) 1 else 0
                    }
                    .firstOrNull()
                    ?.takeIf { k ->
                        val t = textures[k]
                        // Strip dinding dipakai bila memang
                        // berbentuk strip, atau tidak ada
                        // atlas ban lingkaran sama sekali.
                        t != null && (t.width >= t.height * 2 ||
                            treadTex == null)
                    }
                val tireTex = treadTex ?: sidewallTex
                val rimTex = textures.keys
                    .filter { k ->
                        (k.contains("rim") || k.contains("wheel")) &&
                            !isNonDiffuse(k) &&
                            !Regex("_s\\d+$").containsMatchIn(k) &&
                            !k.contains("tyre") &&
                            !k.contains("tire") &&
                            !k.contains("wall") &&
                            !k.contains("disk") &&
                            !k.contains("disc") &&
                            !k.contains("brake") &&
                            !k.contains("caliper") &&
                            k != "wheel_b"
                    }
                    .sortedBy { k ->
                        when {
                            k.endsWith("_d") -> 0
                            k == "rim" -> 1
                            else -> 2
                        }
                    }
                    .firstOrNull()
                // Warna velg + jumlah jari-jari dari gambar
                // velg di .ytd. Jumlah jari-jari dibaca dari
                // pola terang-gelap mengelilingi pusat velg
                // (ext_rim_d rx7 terbaca 8); atlas velg yang
                // polanya tidak melingkar (rim gxa90) tidak
                // memaksakan angka, tetap lima jari-jari.
                var rimTexColor = -1
                var spokeCount = 5
                var rimWide = false
                if (rimTex != null) {
                    val t = textures[rimTex]
                    if (t != null && t.width > 8 && t.height > 8) {
                        rimWide = t.width >= t.height * 1.8
                        var sr = 0L; var sg = 0L; var sb = 0L
                        var n = 0
                        for (p in t.argb) {
                            val r = (p shr 16) and 255
                            val g = (p shr 8) and 255
                            val b = p and 255
                            if (r + g + b > 150) {
                                sr += r; sg += g; sb += b; n++
                            }
                        }
                        if (n > 200) {
                            rimTexColor = ((sr / n).toInt() shl 16) or
                                ((sg / n).toInt() shl 8) or
                                (sb / n).toInt()
                        }
                        fun lum(x: Int, y: Int): Double {
                            if (x < 0 || y < 0 ||
                                x >= t.width || y >= t.height
                            ) return 0.0
                            val p = t.argb[y * t.width + x]
                            return (((p shr 16) and 255) +
                                ((p shr 8) and 255) +
                                (p and 255)) / 3.0
                        }
                        val cxp = if (rimWide) t.width * 0.25
                            else t.width * 0.5
                        val cyp = t.height * 0.5
                        val rMax = min(
                            if (rimWide) t.width * 0.25
                            else t.width * 0.5,
                            t.height * 0.5
                        )
                        val prof = DoubleArray(720)
                        for (rf in doubleArrayOf(
                            0.45, 0.55, 0.65, 0.75
                        )) {
                            for (i in 0 until 720) {
                                val a = i / 720.0 * 2 * Math.PI
                                prof[i] += lum(
                                    (cxp + cos(a) * rMax * rf)
                                        .toInt(),
                                    (cyp + sin(a) * rMax * rf)
                                        .toInt()
                                ) / 4
                            }
                        }
                        val mean = prof.average()
                        val scores = (4..16).map { k ->
                            var re = 0.0; var im = 0.0
                            for (i in 0 until 720) {
                                val a = k * i / 720.0 *
                                    2 * Math.PI
                                re += (prof[i] - mean) * cos(a)
                                im += (prof[i] - mean) * sin(a)
                            }
                            k to sqrt(re * re + im * im) / 720
                        }
                        val best = scores.maxByOrNull { it.second }
                        if (best != null && best.second >= 10 &&
                            best.second >= mean * 0.12
                        ) {
                            // Ambil kelipatan terkecilnya:
                            // pola 8 jari-jari juga kuat di 16.
                            spokeCount = scores.first {
                                it.second >= best.second * 0.7
                            }.first
                        }
                    }
                }
                // Tekstur "disk"/"disc" adalah cakram rem,
                // bukan pelek (fk8); cakramnya digambar
                // berlubang sesuai alpha teksturnya, dan
                // kaliper dari .ytd ikut ditampilkan.
                val brakeTex = pickTex("disk", "disc", "brake")
                val caliperTex = textures.keys
                    .filter { k ->
                        (k.contains("caliper") ||
                            k.contains("calliper")) &&
                            !isNonDiffuse(k)
                    }
                    .sortedBy { k ->
                        if (k.endsWith("_d")) 0 else 1
                    }
                    .firstOrNull()
                val wheelPos = when {
                    hubs.size >= 2 -> hubs
                    wheelBones.size >= 4 -> wheelBones
                    else -> emptyList()
                }
                for (pos in wheelPos) {
                    // GTA y positif = depan.
                    val front = pos[1] > 0f
                    val radius = wheelScales?.let {
                        if (front) it[0]
                        else if (it.size > 1) it[1] else it[0]
                    }?.coerceIn(0.16f, 0.45f)
                        ?: ((pos[2] - minY) * 1.18f)
                            .coerceIn(0.20f, 0.38f)
                    val width = if (front) 0.26f else 0.29f
                    // Geser sedikit keluar agar ban mengisi
                    // lengkung roda, tidak tenggelam ke dalam.
                    val shifted = floatArrayOf(
                        pos[0] + if (pos[0] >= 0f) 0.02f else -0.02f,
                        pos[1], pos[2]
                    )
                    geometries.addAll(
                        syntheticWheel(
                            shifted, radius, width, tireTex,
                            brakeTex, wheelColorRgb,
                            sidewallTex, rimTex, caliperTex,
                            rimTexColor, spokeCount, rimWide,
                            textures
                        )
                    )
                    totalVerts += 900
                }
                // v0.7.96: motor seperti gsxr19 geometry
                // rodanya tidak ada di .yft (hanya cakram
                // rem dan rantai), bone wheel_*-nya relatif
                // terhadap fork/swingarm. Bila tidak ada
                // geometry ban sama sekali dan bodi sempit
                // khas motor, roda pengganti ditaruh di
                // ujung depan/belakang model. KR150 yang
                // roda aslinya sudah tampil tidak diubah.
                val hasTireGeom = geometries.any {
                    it.shaderHash == 0x1D5F09CE.toInt()
                }
                if (wheelPos.isEmpty() && !hasTireGeom &&
                    wheelBones.size == 2 &&
                    (maxX - minX) < 1.0f && (maxZ - minZ) > 1.2f
                ) {
                    val length = maxZ - minZ
                    val radius = wheelScales?.getOrNull(0)
                        ?.coerceIn(0.16f, 0.40f)
                        ?: (length * 0.17f)
                            .coerceIn(0.24f, 0.36f)
                    val cy = minY + radius * 0.98f
                    val cx = (minX + maxX) / 2
                    // GL z depan negatif: roda depan di minZ.
                    val front = floatArrayOf(
                        cx, -(minZ + radius), cy - 0f
                    )
                    val rear = floatArrayOf(
                        cx, -(maxZ - radius), cy - 0f
                    )
                    // syntheticWheel menerima koordinat GTA
                    // (x, y depan, z atas): y = -zGL, z = yGL.
                    geometries.addAll(
                        syntheticWheel(
                            front, radius, 0.13f, tireTex,
                            brakeTex, wheelColorRgb,
                            sidewallTex, rimTex, caliperTex,
                            rimTexColor, spokeCount, rimWide,
                            textures
                        )
                    )
                    geometries.addAll(
                        syntheticWheel(
                            rear,
                            wheelScales?.let { if (it.size > 1) it[1] else radius }
                                ?.coerceIn(0.16f, 0.40f) ?: radius,
                            0.17f, tireTex, brakeTex, wheelColorRgb,
                            sidewallTex, rimTex, caliperTex,
                            rimTexColor, spokeCount, rimWide,
                            textures
                        )
                    )
                    totalVerts += 1800
                }
            }
            }
        } catch (_: Throwable) {
            // Skeleton tidak terbaca: model tampil tanpa roda
            // pengganti, sama seperti v0.7.88.
        }
        val center = floatArrayOf(
            (minX + maxX) / 2, (minY + maxY) / 2, (minZ + maxZ) / 2
        )
        val dx = maxX - minX; val dy = maxY - minY; val dz = maxZ - minZ
        val radius = max(0.5f, sqrt(dx * dx + dy * dy + dz * dz) / 2)
        return VehicleModel(
            name, geometries, textures, center, radius,
            totalVerts, missing.toList(), liveryTextures,
            isPed = isYdd,
            pedModelCount = pedModelCount,
            pedTextureCount = pedTextureCount,
            visibleParts = if (isYdd) {
                geometries.count { it.pedVariant == 0 }
            } else geometries.size,
            ytdTextureCount = ytdTexTotal
        )
    }

    // Roda pengganti v0.7.98: ban dan velg mengikuti isi
    // .ytd mod-nya (permintaan Yudha). Tapak + dinding ban
    // bertekstur tyre/tire_wall dari .ytd (atlas lingkaran
    // fk8 POTENZA/gxa90 TOYO/rx7 wheel_b, atau strip
    // dyfurai dy_tire + dy_tire_wall), jari-jari dan bibir
    // velg bertekstur velg .ytd (rim gxa90, ext_rim_d rx7)
    // dengan jumlah jari-jari dan warna dibaca dari
    // gambarnya, cakram rem berlubang sesuai alpha
    // teksturnya, kaliper .ytd ikut tampil. Bentuk 3D roda
    // asli memang tidak ada di .yft mobil, jadi ini roda
    // pengganti yang kulitnya dari .ytd mod itu sendiri.
    // hub koordinat GTA (x,y,z) -> GL (x,z,-y).
    private fun syntheticWheel(
        hub: FloatArray, radius: Float, width: Float,
        tireTex: String? = null, brakeTex: String? = null,
        wheelColorRgb: Int = -1,
        sidewallTex: String? = null, rimTex: String? = null,
        caliperTex: String? = null, rimTexColor: Int = -1,
        spokeCount: Int = 5, rimWide: Boolean = false,
        textures: Map<String, ModelTexture> = emptyMap()
    ): List<ModelGeometry> {
        val cx = hub[0]; val cy = hub[2]; val cz = -hub[1]
        val side = if (cx >= 0f) 1f else -1f
        val segments = 36
        val out = mutableListOf<ModelGeometry>()
        fun geom(
            verts: FloatArray, idx: List<Short>,
            tex: String?, colorRgb: Int = -1,
            spec: Float = 0.2f, bright: Float = 1f,
            cutout: Boolean = false
        ) = ModelGeometry(
            verts, idx.toShortArray(), 0, tex,
            transparent = false, paint = false,
            cutout = cutout,
            doubleSided = true, baseColorRgb = colorRgb,
            specular = spec, brightness = bright
        )
        // Bentuk tekstur ban: strip tinggi (dy_tire 128x256)
        // dipetakan mengelilingi tapak, atlas persegi
        // dipetakan ke daerah tapak di tengahnya.
        val treadInfo = tireTex?.let { textures[it] }
        val treadStrip = treadInfo != null &&
            treadInfo.height >= treadInfo.width * 1.5
        val sideInfo = (sidewallTex ?: tireTex)
            ?.let { textures[it] }
        val sideStrip = sideInfo != null &&
            sideInfo.width >= sideInfo.height * 2
        // UV velg tampak depan: gambar velg di .ytd
        // dipetakan datar ke muka velg pengganti; tekstur
        // lebar (ext_rim_d) gambar velgnya di separuh kiri.
        fun rimUv(y: Float, z: Float): FloatArray {
            val u = (z - cz) / (radius * 0.65f) * 0.5f + 0.5f
            val v = 0.5f - (y - cy) / (radius * 0.65f) * 0.5f
            return if (rimWide) floatArrayOf(u * 0.5f, v)
                else floatArrayOf(u, v)
        }
        // --- Tapak: profil melengkung mengelilingi sumbu X,
        // UV mengambil daerah tapak di tengah atlas tyre.
        val profile = arrayOf(
            floatArrayOf(-0.50f, 0.80f), floatArrayOf(-0.50f, 0.95f),
            floatArrayOf(-0.38f, 1.00f), floatArrayOf(0.38f, 1.00f),
            floatArrayOf(0.50f, 0.95f), floatArrayOf(0.50f, 0.80f)
        )
        val treadVerts = FloatArray((segments + 1) * profile.size * 8)
        var vi = 0
        for (j in 0..segments) {
            val a = j.toDouble() / segments * Math.PI * 2
            val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
            for ((pi, pr) in profile.withIndex()) {
                treadVerts[vi++] = cx + pr[0] * width
                treadVerts[vi++] = cy + ca * pr[1] * radius
                treadVerts[vi++] = cz + sa * pr[1] * radius
                treadVerts[vi++] = when (pi) {
                    0, 1 -> -0.8f; 4, 5 -> 0.8f; else -> 0f
                }
                treadVerts[vi++] = ca
                treadVerts[vi++] = sa
                if (treadStrip) {
                    // Strip tapak: u melintasi lebar ban,
                    // v mengelilingi roda berulang.
                    treadVerts[vi++] = pr[0] + 0.5f
                    treadVerts[vi++] = j.toFloat() / segments * 6f
                } else {
                    treadVerts[vi++] = 0.27f +
                        (pr[0] + 0.5f) * 0.46f
                    treadVerts[vi++] = 0.30f +
                        (j % 6) / 6f * 0.40f
                }
            }
        }
        val treadIdx = mutableListOf<Short>()
        for (j in 0 until segments) {
            for (pi in 0 until profile.size - 1) {
                val a0 = j * profile.size + pi
                val b0 = (j + 1) * profile.size + pi
                treadIdx.add(a0.toShort()); treadIdx.add(b0.toShort())
                treadIdx.add((a0 + 1).toShort())
                treadIdx.add(b0.toShort()); treadIdx.add((b0 + 1).toShort())
                treadIdx.add((a0 + 1).toShort())
            }
        }
        out.add(geom(treadVerts, treadIdx, tireTex ?: "__ban",
            bright = 1.7f))
        // --- Dinding ban luar + dalam: cincin dengan UV
        // melingkar penuh atlas tyre, huruf dinding ban
        // tampil mengelilingi roda.
        fun sidewall(xOff: Float, normalX: Float): ModelGeometry {
            val rings = floatArrayOf(0.60f, 0.78f, 0.92f, 0.995f)
            val verts = FloatArray((segments + 1) * rings.size * 8)
            var v = 0
            for (j in 0..segments) {
                val a = j.toDouble() / segments * Math.PI * 2
                val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
                for (r in rings) {
                    verts[v++] = cx + xOff
                    verts[v++] = cy + ca * r * radius
                    verts[v++] = cz + sa * r * radius
                    verts[v++] = normalX; verts[v++] = 0f; verts[v++] = 0f
                    if (sideStrip) {
                        // Strip dinding ban: u mengelilingi
                        // roda, v dari velg ke tapak.
                        verts[v++] = j.toFloat() / segments * 4f
                        verts[v++] = (r - 0.60f) / 0.395f
                    } else {
                        verts[v++] = 0.5f + sa * r * 0.5f
                        verts[v++] = 0.5f - ca * r * 0.5f
                    }
                }
            }
            val idx = mutableListOf<Short>()
            for (j in 0 until segments) {
                for (pi in 0 until rings.size - 1) {
                    val a0 = j * rings.size + pi
                    val b0 = (j + 1) * rings.size + pi
                    idx.add(a0.toShort()); idx.add(b0.toShort())
                    idx.add((a0 + 1).toShort())
                    idx.add(b0.toShort()); idx.add((b0 + 1).toShort())
                    idx.add((a0 + 1).toShort())
                }
            }
            return geom(verts, idx,
                (sidewallTex ?: tireTex) ?: "__ban",
                bright = 1.9f)
        }
        out.add(sidewall(side * width * 0.50f, side))
        out.add(sidewall(-side * width * 0.50f, -side))
        // --- Cakram rem di belakang jari-jari.
        fun disc(
            xOff: Float, r: Float, tex: String?,
            colorRgb: Int, spec: Float, bright: Float = 1f,
            cutout: Boolean = false
        ): ModelGeometry {
            val verts = FloatArray((segments + 2) * 8)
            verts[0] = cx + xOff; verts[1] = cy; verts[2] = cz
            verts[3] = side
            verts[6] = 0.5f; verts[7] = 0.5f
            var v = 8
            for (j in 0..segments) {
                val a = j.toDouble() / segments * Math.PI * 2
                val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
                verts[v++] = cx + xOff
                verts[v++] = cy + ca * r
                verts[v++] = cz + sa * r
                verts[v++] = side; verts[v++] = 0f; verts[v++] = 0f
                verts[v++] = 0.5f + sa * 0.5f
                verts[v++] = 0.5f - ca * 0.5f
            }
            val idx = mutableListOf<Short>()
            for (j in 0 until segments) {
                idx.add(0); idx.add((j + 1).toShort())
                idx.add((j + 2).toShort())
            }
            return geom(verts, idx, tex, colorRgb, spec, bright,
                cutout = cutout)
        }
        out.add(disc(side * width * 0.30f, radius * 0.54f,
            brakeTex, 0x8A8D90, 0.55f, 1.5f, cutout = true))
        // --- Kaliper rem dari .ytd di belakang cakram,
        // kotak kecil bertekstur kaliper mod-nya.
        if (caliperTex != null) {
            val verts = mutableListOf<Float>()
            val idx = mutableListOf<Short>()
            fun quadC(
                pts: Array<FloatArray>, normal: FloatArray,
                uvs: Array<FloatArray>
            ) {
                val base = verts.size / 8
                for ((i, pt) in pts.withIndex()) {
                    verts.add(pt[0]); verts.add(pt[1])
                    verts.add(pt[2])
                    verts.add(normal[0]); verts.add(normal[1])
                    verts.add(normal[2])
                    verts.add(uvs[i][0]); verts.add(uvs[i][1])
                }
                idx.add(base.toShort())
                idx.add((base + 1).toShort())
                idx.add((base + 2).toShort())
                idx.add(base.toShort())
                idx.add((base + 2).toShort())
                idx.add((base + 3).toShort())
            }
            // Di sisi belakang cakram (z positif GL =
            // belakang mobil), sedikit di atas pusat.
            val x0 = cx + side * width * 0.18f
            val x1 = cx + side * width * 0.44f
            val y0 = cy + radius * 0.05f
            val y1 = cy + radius * 0.52f
            val z0 = cz + radius * 0.30f
            val z1 = cz + radius * 0.58f
            val uv = arrayOf(
                floatArrayOf(0f, 1f), floatArrayOf(1f, 1f),
                floatArrayOf(1f, 0f), floatArrayOf(0f, 0f)
            )
            quadC(arrayOf(
                floatArrayOf(x1, y0, z0), floatArrayOf(x1, y0, z1),
                floatArrayOf(x1, y1, z1), floatArrayOf(x1, y1, z0)
            ), floatArrayOf(side, 0f, 0f), uv)
            quadC(arrayOf(
                floatArrayOf(x0, y0, z1), floatArrayOf(x0, y0, z0),
                floatArrayOf(x0, y1, z0), floatArrayOf(x0, y1, z1)
            ), floatArrayOf(-side, 0f, 0f), uv)
            quadC(arrayOf(
                floatArrayOf(x0, y1, z0), floatArrayOf(x1, y1, z0),
                floatArrayOf(x1, y1, z1), floatArrayOf(x0, y1, z1)
            ), floatArrayOf(0f, 1f, 0f), uv)
            quadC(arrayOf(
                floatArrayOf(x0, y0, z1), floatArrayOf(x1, y0, z1),
                floatArrayOf(x1, y0, z0), floatArrayOf(x0, y0, z0)
            ), floatArrayOf(0f, -1f, 0f), uv)
            out.add(geom(
                verts.toFloatArray(), idx, caliperTex,
                bright = 1.4f
            ))
        }
        // --- Bibir pelek + laras dalam.
        // Warna roda hitam diterangkan sedikit supaya
        // jari-jari pelek tetap terbaca di atas ban hitam.
        val rimColor = if (rimTexColor >= 0) {
            // Warna velg dari gambar velg di .ytd-nya.
            val r = (rimTexColor shr 16) and 255
            val g = (rimTexColor shr 8) and 255
            val b = rimTexColor and 255
            if (r + g + b < 180) {
                ((r + 90) shl 16) or ((g + 90) shl 8) or (b + 95)
            } else rimTexColor
        } else if (wheelColorRgb >= 0) {
            val r = (wheelColorRgb shr 16) and 255
            val g = (wheelColorRgb shr 8) and 255
            val b = wheelColorRgb and 255
            if (r + g + b < 180) {
                ((r + 110) shl 16) or ((g + 110) shl 8) or (b + 115)
            } else wheelColorRgb
        } else 0xB9BDC2
        fun ring(
            xOff: Float, rIn: Float, rOut: Float, colorRgb: Int
        ): ModelGeometry {
            val verts = FloatArray((segments + 1) * 2 * 8)
            var v = 0
            for (j in 0..segments) {
                val a = j.toDouble() / segments * Math.PI * 2
                val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
                for (r in floatArrayOf(rIn, rOut)) {
                    verts[v++] = cx + xOff
                    verts[v++] = cy + ca * r
                    verts[v++] = cz + sa * r
                    verts[v++] = side; verts[v++] = 0f; verts[v++] = 0f
                    val uv = rimUv(cy + ca * r, cz + sa * r)
                    verts[v++] = uv[0]; verts[v++] = uv[1]
                }
            }
            val idx = mutableListOf<Short>()
            for (j in 0 until segments) {
                val a0 = j * 2; val b0 = (j + 1) * 2
                idx.add(a0.toShort()); idx.add(b0.toShort())
                idx.add((a0 + 1).toShort())
                idx.add(b0.toShort()); idx.add((b0 + 1).toShort())
                idx.add((a0 + 1).toShort())
            }
            return geom(verts, idx, rimTex, colorRgb, 0.85f,
                bright = 1.25f)
        }
        out.add(ring(side * width * 0.46f,
            radius * 0.58f, radius * 0.65f, rimColor))
        // Laras: silinder jari-jari pelek menutup celah
        // antara dinding ban dan cakram.
        run {
            val verts = FloatArray((segments + 1) * 2 * 8)
            var v = 0
            for (j in 0..segments) {
                val a = j.toDouble() / segments * Math.PI * 2
                val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
                for (xOff in floatArrayOf(
                    -side * width * 0.48f, side * width * 0.46f
                )) {
                    verts[v++] = cx + xOff
                    verts[v++] = cy + ca * radius * 0.62f
                    verts[v++] = cz + sa * radius * 0.62f
                    verts[v++] = 0f; verts[v++] = ca; verts[v++] = sa
                    val uv = rimUv(
                        cy + ca * radius * 0.62f,
                        cz + sa * radius * 0.62f
                    )
                    verts[v++] = uv[0]; verts[v++] = uv[1]
                }
            }
            val idx = mutableListOf<Short>()
            for (j in 0 until segments) {
                val a0 = j * 2; val b0 = (j + 1) * 2
                idx.add(a0.toShort()); idx.add(b0.toShort())
                idx.add((a0 + 1).toShort())
                idx.add(b0.toShort()); idx.add((b0 + 1).toShort())
                idx.add((a0 + 1).toShort())
            }
            out.add(geom(verts, idx, rimTex, 0x2A2C2E, 0.3f,
                bright = 0.55f))
        }
        // --- Lima jari-jari pelek (kotak miring) + tutup hub.
        run {
            val verts = mutableListOf<Float>()
            val idx = mutableListOf<Short>()
            fun quad(
                pts: Array<FloatArray>, normal: FloatArray
            ) {
                val base = verts.size / 8
                for (pt in pts) {
                    verts.add(pt[0]); verts.add(pt[1]); verts.add(pt[2])
                    verts.add(normal[0]); verts.add(normal[1])
                    verts.add(normal[2])
                    val uv = rimUv(pt[1], pt[2])
                    verts.add(uv[0]); verts.add(uv[1])
                }
                idx.add(base.toShort()); idx.add((base + 1).toShort())
                idx.add((base + 2).toShort())
                idx.add(base.toShort()); idx.add((base + 2).toShort())
                idx.add((base + 3).toShort())
            }
            val xFront = cx + side * width * 0.47f
            val xBack = cx + side * width * 0.30f
            for (spoke in 0 until spokeCount) {
                val a0 = spoke * Math.PI * 2 / spokeCount + 0.35
                // Jari-jari menyempit ke luar.
                fun pt(x: Float, r: Float, da: Double): FloatArray {
                    val a = a0 + da
                    return floatArrayOf(
                        x,
                        cy + (cos(a) * r).toFloat(),
                        cz + (sin(a) * r).toFloat()
                    )
                }
                val rIn = radius * 0.10f
                val rOut = radius * 0.62f
                val wIn = 1.5 / spokeCount; val wOut = 0.85 / spokeCount
                val f1 = pt(xFront, rIn, -wIn)
                val f2 = pt(xFront, rIn, wIn)
                val f3 = pt(xFront, rOut, wOut)
                val f4 = pt(xFront, rOut, -wOut)
                val b1 = pt(xBack, rIn, -wIn)
                val b2 = pt(xBack, rIn, wIn)
                val b3 = pt(xBack, rOut, wOut)
                val b4 = pt(xBack, rOut, -wOut)
                val nOut = floatArrayOf(side, 0f, 0f)
                quad(arrayOf(f1, f2, f3, f4), nOut)
                quad(arrayOf(b2, b1, b4, b3), nOut)
                quad(arrayOf(f2, b2, b3, f3), nOut)
                quad(arrayOf(b1, f1, f4, b4), nOut)
            }
            out.add(geom(
                verts.toFloatArray(), idx, rimTex, rimColor, 0.85f,
                bright = 1.25f
            ))
        }
        out.add(disc(side * width * 0.48f, radius * 0.15f,
            null, 0x1C1E20, 0.6f))
        out.add(disc(side * width * 0.49f, radius * 0.07f,
            null, rimColor, 0.85f))
        return out
    }
}

internal class ModelGlView(context: Context) : GLSurfaceView(context) {
    @Volatile var model: VehicleModel? = null
    private val renderer = ModelRenderer()
    private var lastX = 0f
    private var lastY = 0f
    private var lastDist = 0f

    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    // v0.9.2: lepas model lama sebelum model baru
    // diurai, supaya tekstur dua model tidak menumpuk
    // di heap dan menyebabkan OOM (Misaki v0.9.1).
    fun clearModel() {
        model = null
        renderer.model = null
        queueEvent { renderer.release() }
        requestRender()
    }

    fun showModel(m: VehicleModel) {
        model = m
        renderer.model = m
        renderer.paintOverride = null
        renderer.liveryOverride = null
        renderer.pedModelIndex = 0
        renderer.pedTextureIndex = 0
        renderer.resetCamera()
        queueEvent { renderer.upload() }
        requestRender()
    }

    // Ganti kombinasi warna cat (primer/sekunder RGB)
    // tanpa membaca ulang model.
    fun setPaintOverride(primaryRgb: Int, secondaryRgb: Int) {
        renderer.paintOverride =
            intArrayOf(primaryRgb, secondaryRgb)
        requestRender()
    }

    // Ganti tekstur livery sign yang tampil.
    fun setLiveryOverride(textureName: String?) {
        renderer.liveryOverride = textureName
        requestRender()
    }

    // v0.7.99: ganti pilihan baju/model ped (varian
    // drawable tiap komponen) dan warna teksturnya
    // (huruf varian diffuse) tanpa membaca ulang model.
    fun setPedOutfit(modelIndex: Int, textureIndex: Int) {
        renderer.pedModelIndex = modelIndex
        renderer.pedTextureIndex = textureIndex
        requestRender()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x; lastY = event.y
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount >= 2) {
                    val dx = event.getX(0) - event.getX(1)
                    val dy = event.getY(0) - event.getY(1)
                    lastDist = sqrt(dx * dx + dy * dy)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) {
                    val dx = event.getX(0) - event.getX(1)
                    val dy = event.getY(0) - event.getY(1)
                    val dist = sqrt(dx * dx + dy * dy)
                    if (lastDist > 0f && dist > 0f) {
                        renderer.zoom *= lastDist / dist
                        renderer.zoom = renderer.zoom.coerceIn(0.35f, 4f)
                    }
                    lastDist = dist
                } else {
                    renderer.yaw += (event.x - lastX) * 0.35f
                    renderer.pitch += (event.y - lastY) * 0.25f
                    renderer.pitch = renderer.pitch.coerceIn(-80f, 80f)
                    lastX = event.x; lastY = event.y
                }
                requestRender()
            }
        }
        return true
    }

    private class ModelRenderer : Renderer {
        @Volatile var model: VehicleModel? = null
        @Volatile var paintOverride: IntArray? = null
        @Volatile var liveryOverride: String? = null
        @Volatile var pedModelIndex: Int = 0
        @Volatile var pedTextureIndex: Int = 0
        // Varian warna diffuse ped per awalan
        // komponen_diff_NNN_, terurut hurufnya.
        private var pedTexVariants: Map<String, List<String>> =
            emptyMap()
        var yaw = -35f
        var pitch = 18f
        var zoom = 1f
        private var program = 0
        private var uploadedFor: VehicleModel? = null
        private val vbos = mutableListOf<Int>()
        private val ibos = mutableListOf<Int>()
        private val texIds = mutableMapOf<String, Int>()
        private var aspect = 1f

        fun resetCamera() { yaw = -35f; pitch = 18f; zoom = 1f }

        override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
            // Latar sedikit lebih terang supaya bodi hitam
            // (kombinasi pertama fk8) tetap terbaca bentuknya.
            GLES20.glClearColor(0.14f, 0.15f, 0.18f, 1f)
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            // Winding segitiga model GTA searah jarum jam
            // terbalik di koordinat GL (terukur offline:
            // normal geometri searah normal titik), jadi
            // muka depan = CCW dan sisi belakang dibuang.
            // Ini mengurangi lapisan kaca/interior dobel
            // yang membuat kaca putih pekat di v0.7.96.
            GLES20.glFrontFace(GLES20.GL_CCW)
            GLES20.glCullFace(GLES20.GL_BACK)
            program = buildProgram()
            uploadedFor = null
            upload()
        }

        override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
            GLES20.glViewport(0, 0, w, h)
            aspect = if (h == 0) 1f else w.toFloat() / h
        }

        fun release() {
            if (vbos.isNotEmpty()) {
                GLES20.glDeleteBuffers(vbos.size, vbos.toIntArray(), 0)
                GLES20.glDeleteBuffers(ibos.size, ibos.toIntArray(), 0)
                vbos.clear(); ibos.clear()
            }
            if (texIds.isNotEmpty()) {
                GLES20.glDeleteTextures(
                    texIds.size, texIds.values.toIntArray(), 0
                )
                texIds.clear()
            }
            uploadedFor = null
            pedTexVariants = emptyMap()
        }

        fun upload() {
            val m = model ?: return
            if (uploadedFor === m || program == 0) return
            // Bersihkan unggahan lama.
            if (vbos.isNotEmpty()) {
                GLES20.glDeleteBuffers(vbos.size, vbos.toIntArray(), 0)
                GLES20.glDeleteBuffers(ibos.size, ibos.toIntArray(), 0)
                vbos.clear(); ibos.clear()
            }
            if (texIds.isNotEmpty()) {
                GLES20.glDeleteTextures(texIds.size, texIds.values.toIntArray(), 0)
                texIds.clear()
            }
            for ((key, tex) in m.textures) {
                val ids = IntArray(1)
                GLES20.glGenTextures(1, ids, 0)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
                val pot = tex.width and (tex.width - 1) == 0 &&
                    tex.height and (tex.height - 1) == 0
                GLES20.glTexParameteri(
                    GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER,
                    if (pot) GLES20.GL_LINEAR_MIPMAP_LINEAR
                    else GLES20.GL_LINEAR
                )
                GLES20.glTexParameteri(
                    GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER,
                    GLES20.GL_LINEAR
                )
                // v0.8.9: anisotropic filtering supaya
                // tulisan livery tetap tajam saat permukaan
                // miring terhadap kamera.
                try {
                    val maxAniso = FloatArray(1)
                    GLES20.glGetFloatv(0x84FF, maxAniso, 0)
                    if (maxAniso[0] > 1f) {
                        GLES20.glTexParameterf(
                            GLES20.GL_TEXTURE_2D, 0x84FE,
                            minOf(8f, maxAniso[0])
                        )
                    }
                } catch (_: Throwable) { }
                GLES20.glTexParameteri(
                    GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S,
                    if (pot) GLES20.GL_REPEAT
                    else GLES20.GL_CLAMP_TO_EDGE
                )
                GLES20.glTexParameteri(
                    GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T,
                    if (pot) GLES20.GL_REPEAT
                    else GLES20.GL_CLAMP_TO_EDGE
                )
                // Upload langsung RGBA dari piksel ARGB, tanpa
                // Bitmap: Bitmap Android premultiply alpha,
                // sehingga alpha livery (masker cat) hilang dan
                // bodi tampil merah polos (screenshot v0.7.89).
                val rgba = ByteBuffer
                    .allocateDirect(tex.argb.size * 4)
                    .order(ByteOrder.nativeOrder())
                for (px in tex.argb) {
                    rgba.put(((px ushr 16) and 0xFF).toByte())
                    rgba.put(((px ushr 8) and 0xFF).toByte())
                    rgba.put((px and 0xFF).toByte())
                    rgba.put(((px ushr 24) and 0xFF).toByte())
                }
                rgba.position(0)
                GLES20.glTexImage2D(
                    GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA,
                    tex.width, tex.height, 0, GLES20.GL_RGBA,
                    GLES20.GL_UNSIGNED_BYTE, rgba
                )
                if (pot) {
                    GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
                }
                texIds[key] = ids[0]
            }
            val diffuseRe =
                Regex("^([a-z]+_diff_\\d{3}_)[a-z]_")
            pedTexVariants = texIds.keys
                .mapNotNull { key ->
                    diffuseRe.find(key)?.let {
                        it.groupValues[1] to key
                    }
                }
                .groupBy({ it.first }, { it.second })
                .mapValues { it.value.sorted() }
            for (geom in m.geometries) {
                val vb: FloatBuffer = ByteBuffer
                    .allocateDirect(geom.vertices.size * 4)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer()
                vb.put(geom.vertices).position(0)
                val vId = IntArray(1)
                GLES20.glGenBuffers(1, vId, 0)
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vId[0])
                GLES20.glBufferData(
                    GLES20.GL_ARRAY_BUFFER, geom.vertices.size * 4, vb,
                    GLES20.GL_STATIC_DRAW
                )
                vbos.add(vId[0])
                val ib: ShortBuffer = ByteBuffer
                    .allocateDirect(geom.indices.size * 2)
                    .order(ByteOrder.nativeOrder()).asShortBuffer()
                ib.put(geom.indices).position(0)
                val iId = IntArray(1)
                GLES20.glGenBuffers(1, iId, 0)
                GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, iId[0])
                GLES20.glBufferData(
                    GLES20.GL_ELEMENT_ARRAY_BUFFER, geom.indices.size * 2, ib,
                    GLES20.GL_STATIC_DRAW
                )
                ibos.add(iId[0])
            }
            uploadedFor = m
        }

        override fun onDrawFrame(gl: GL10?) {
            GLES20.glClear(
                GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT
            )
            val m = model ?: return
            upload()
            if (program == 0) return
            GLES20.glUseProgram(program)
            val proj = FloatArray(16)
            val view = FloatArray(16)
            val mv = FloatArray(16)
            val mvp = FloatArray(16)
            Matrix.perspectiveM(proj, 0, 45f, aspect, 0.05f, 100f)
            val dist = m.radius * 3.2f * zoom /
                min(1f, max(0.55f, aspect))
            val yawR = Math.toRadians(yaw.toDouble())
            val pitchR = Math.toRadians(pitch.toDouble())
            val eyeX = m.center[0] +
                (dist * cos(pitchR) * sin(yawR)).toFloat()
            val eyeY = m.center[1] + (dist * sin(pitchR)).toFloat()
            val eyeZ = m.center[2] +
                (dist * cos(pitchR) * cos(yawR)).toFloat()
            Matrix.setLookAtM(
                view, 0, eyeX, eyeY, eyeZ,
                m.center[0], m.center[1], m.center[2],
                0f, 1f, 0f
            )
            Matrix.multiplyMM(mvp, 0, proj, 0, view, 0)
            System.arraycopy(view, 0, mv, 0, 16)

            val aPos = GLES20.glGetAttribLocation(program, "aPos")
            val aNormal = GLES20.glGetAttribLocation(program, "aNormal")
            val aUv = GLES20.glGetAttribLocation(program, "aUv")
            GLES20.glUniformMatrix4fv(
                GLES20.glGetUniformLocation(program, "uMvp"), 1, false, mvp, 0
            )
            GLES20.glUniformMatrix4fv(
                GLES20.glGetUniformLocation(program, "uMv"), 1, false, mv, 0
            )
            val uTex = GLES20.glGetUniformLocation(program, "uTex")
            val uUseTex = GLES20.glGetUniformLocation(program, "uUseTex")
            val uPaint = GLES20.glGetUniformLocation(program, "uPaint")
            val uPaintSign =
                GLES20.glGetUniformLocation(program, "uPaintSign")
            val uColor = GLES20.glGetUniformLocation(program, "uColor")
            val uAlpha = GLES20.glGetUniformLocation(program, "uAlpha")
            val uCutout = GLES20.glGetUniformLocation(program, "uCutout")
            val uGlass = GLES20.glGetUniformLocation(program, "uGlass")
            val uEmissive =
                GLES20.glGetUniformLocation(program, "uEmissive")
            val uAlphaBlend =
                GLES20.glGetUniformLocation(program, "uAlphaBlend")
            val uSpec =
                GLES20.glGetUniformLocation(program, "uSpec")
            val uBright =
                GLES20.glGetUniformLocation(program, "uBright")
            GLES20.glUniform1i(uTex, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            // Urutan: pekat, lalu badge/decal ber-alpha,
            // terakhir kaca. Culling sisi belakang aktif
            // kecuali bagian tipis dua sisi.
            val order = m.geometries.indices.sortedBy {
                val g = m.geometries[it]
                when {
                    g.transparent -> 2
                    g.alphaBlend -> 1
                    else -> 0
                }
            }
            for (idx in order) {
                val geom = m.geometries[idx]
                // Pilihan baju ped: hanya satu varian model
                // per komponen yang digambar; komponen yang
                // variannya lebih sedikit berhenti di
                // varian terakhirnya.
                if (geom.pedComponent != null &&
                    geom.pedVariant != min(
                        pedModelIndex, geom.pedVariantCount - 1
                    )
                ) continue
                if (geom.transparent || geom.alphaBlend) {
                    GLES20.glEnable(GLES20.GL_BLEND)
                    GLES20.glBlendFunc(
                        GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA
                    )
                    GLES20.glDepthMask(false)
                } else {
                    GLES20.glDisable(GLES20.GL_BLEND)
                    GLES20.glDepthMask(true)
                }
                if (geom.doubleSided) {
                    GLES20.glDisable(GLES20.GL_CULL_FACE)
                } else {
                    GLES20.glEnable(GLES20.GL_CULL_FACE)
                }
                // Livery terpilih menggantikan sign bawaan
                // pada bahan cat ber-sign.
                // Warna baju ped: huruf varian diffuse
                // diganti sesuai tombol Warna, berhenti di
                // huruf terakhir komponen itu.
                val pedTexName = if (geom.pedComponent != null &&
                    pedTextureIndex > 0
                ) {
                    val base = (geom.textureName ?: "").lowercase()
                    val prefix = Regex(
                        "^([a-z]+_diff_\\d{3}_)[a-z]_"
                    ).find(base)?.groupValues?.get(1)
                    val variants = prefix?.let {
                        pedTexVariants[it]
                    }
                    if (variants.isNullOrEmpty()) geom.textureName
                    else variants[
                        min(pedTextureIndex, variants.size - 1)
                    ]
                } else geom.textureName
                // v0.9.3: tombol Livery juga berlaku pada
                // bahan cat livery paint3/paint4 yang
                // tekstur bawaannya bukan sign (Skyline
                // uvmap1), bukan hanya bahan ber-sign.
                val effectiveTexName = if (geom.paint &&
                    liveryOverride != null &&
                    ((geom.textureName ?: "").lowercase()
                        .let { it.contains("_sign") ||
                            it.contains("livery") } ||
                        geom.shaderHash == 0xE029BF8E.toInt() ||
                        geom.shaderHash == 0xC0CB80D2.toInt())
                ) liveryOverride else pedTexName
                val texId = effectiveTexName?.lowercase()
                    ?.let { texIds[it] } ?: 0
                GLES20.glUniform1f(uUseTex, if (texId != 0) 1f else 0f)
                GLES20.glUniform1f(uPaint, if (geom.paint) 1f else 0f)
                val texLower = (effectiveTexName ?: "").lowercase()
                GLES20.glUniform1f(
                    uPaintSign,
                    if (geom.paint &&
                        (texLower.contains("_sign") ||
                            texLower.contains("livery"))
                    ) 1f else 0f
                )
                val c = baseColor(geom)
                GLES20.glUniform3f(uColor, c[0], c[1], c[2])
                GLES20.glUniform1f(
                    uAlpha, if (geom.transparent) 0.20f else 1f
                )
                GLES20.glUniform1f(
                    uAlphaBlend, if (geom.alphaBlend) 1f else 0f
                )
                GLES20.glUniform1f(uSpec, geom.specular)
                GLES20.glUniform1f(uBright, geom.brightness)
                GLES20.glUniform1f(
                    uCutout, if (geom.cutout) 1f else 0f
                )
                GLES20.glUniform1f(
                    uGlass, if (geom.transparent) 1f else 0f
                )
                GLES20.glUniform1f(
                    uEmissive, if (geom.emissive) 1f else 0f
                )
                if (texId != 0) {
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
                }
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbos[idx])
                GLES20.glEnableVertexAttribArray(aPos)
                GLES20.glVertexAttribPointer(
                    aPos, 3, GLES20.GL_FLOAT, false, 32, 0
                )
                GLES20.glEnableVertexAttribArray(aNormal)
                GLES20.glVertexAttribPointer(
                    aNormal, 3, GLES20.GL_FLOAT, false, 32, 12
                )
                GLES20.glEnableVertexAttribArray(aUv)
                GLES20.glVertexAttribPointer(
                    aUv, 2, GLES20.GL_FLOAT, false, 32, 24
                )
                GLES20.glBindBuffer(
                    GLES20.GL_ELEMENT_ARRAY_BUFFER, ibos[idx]
                )
                GLES20.glDrawElements(
                    GLES20.GL_TRIANGLES, geom.indices.size,
                    GLES20.GL_UNSIGNED_SHORT, 0
                )
            }
            GLES20.glDepthMask(true)
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glDisable(GLES20.GL_CULL_FACE)
        }

        private fun baseColor(geom: ModelGeometry): FloatArray {
            val n = (geom.textureName ?: "").lowercase()
            fun rgb(v: Int) = floatArrayOf(
                ((v shr 16) and 255) / 255f,
                ((v shr 8) and 255) / 255f,
                (v and 255) / 255f
            )
            return when {
                geom.baseColorRgb >= 0 && !geom.paint ->
                    rgb(geom.baseColorRgb)
                // Kombinasi warna pilihan pengguna dari
                // tombol Warna (carvariations dlc ini).
                geom.paint && paintOverride != null -> rgb(
                    if (geom.paintChannel == 2 &&
                        paintOverride!!.size > 1
                    ) paintOverride!![1] else paintOverride!![0]
                )
                // Warna cat asli dari carvariations.meta dlc
                // kendaraan ini (primer/sekunder). Tanpa ini
                // semua kendaraan memakai warna Grotti di
                // bawah: contoh Skyline yang warnanya hitam
                // tampil merah polos dan liverynya tidak
                // terlihat, Dyfurai primernya baja hitam.
                geom.paint && geom.paintColorRgb >= 0 ->
                    floatArrayOf(
                        ((geom.paintColorRgb shr 16) and 255) / 255f,
                        ((geom.paintColorRgb shr 8) and 255) / 255f,
                        (geom.paintColorRgb and 255) / 255f
                    )
                // Warna cat per kanal matDiffuseColor.
                // Grotti kombinasi pertama carvariations:
                // primer Formula Red, sekunder Frost White.
                // Diffuse cat bukan sign tanpa carvariations:
                // pengali putih supaya warna tekstur apa
                // adanya (KR150 hijau), bukan ditimpa merah.
                geom.paint && geom.paintColorRgb < 0 &&
                    !n.contains("_sign") &&
                    !n.contains("livery") ->
                    floatArrayOf(1f, 1f, 1f)
                geom.paint && geom.paintChannel == 1 ->
                    floatArrayOf(0.420f, 0f, 0f)
                geom.paint && geom.paintChannel == 2 ->
                    floatArrayOf(0.702f, 0.725f, 0.788f)
                geom.paint -> floatArrayOf(0.72f, 0.74f, 0.78f)
                geom.transparent -> floatArrayOf(0.45f, 0.65f, 0.75f)
                n == "__ban" || n.contains("tyre") ||
                    n.contains("tire") ->
                    floatArrayOf(0.04f, 0.04f, 0.045f)
                n == "__pelek" || n.contains("aluminium") ||
                    n.contains("galvinised") ->
                    floatArrayOf(0.72f, 0.74f, 0.78f)
                n.contains("detail") || n.contains("doorshut") ||
                    n.contains("mesh") ->
                    floatArrayOf(0.16f, 0.16f, 0.17f)
                n.contains("interior") || n.contains("dash") ->
                    floatArrayOf(0.16f, 0.14f, 0.13f)
                // Bahan polos tanpa tekstur di dlc (tekstur
                // bersama "black"/smallspecmap tidak ada):
                // warna bahan gelap, bukan abu terang.
                geom.shaderHash == 0xD963B58B.toInt() ||
                    geom.shaderHash == 0x2A92AEE4.toInt() ||
                    geom.shaderHash == 0x1FA3ECEE.toInt() ||
                    geom.shaderHash == 0x0A853C1A.toInt() ||
                    geom.shaderHash == 0x1D5F09CE.toInt() ->
                    floatArrayOf(0.10f, 0.10f, 0.11f)
                n.contains("plate") -> floatArrayOf(0.9f, 0.9f, 0.85f)
                n.contains("light") -> floatArrayOf(0.95f, 0.9f, 0.7f)
                else -> floatArrayOf(0.55f, 0.57f, 0.60f)
            }
        }

        private fun buildProgram(): Int {
            val vs = """
                attribute vec3 aPos;
                attribute vec3 aNormal;
                attribute vec2 aUv;
                uniform mat4 uMvp;
                uniform mat4 uMv;
                varying vec3 vNormal;
                varying vec2 vUv;
                varying vec3 vViewPos;
                void main() {
                    gl_Position = uMvp * vec4(aPos, 1.0);
                    vNormal = normalize((uMv * vec4(aNormal, 0.0)).xyz);
                    vViewPos = (uMv * vec4(aPos, 1.0)).xyz;
                    vUv = aUv;
                }
            """.trimIndent()
            val fs = """
                precision mediump float;
                varying vec3 vNormal;
                varying vec2 vUv;
                varying vec3 vViewPos;
                uniform sampler2D uTex;
                uniform float uUseTex;
                uniform float uPaint;
                uniform float uPaintSign;
                uniform vec3 uColor;
                uniform float uAlpha;
                uniform float uCutout;
                uniform float uGlass;
                uniform float uEmissive;
                uniform float uAlphaBlend;
                uniform float uSpec;
                uniform float uBright;
                void main() {
                    vec3 n = normalize(vNormal);
                    if (!gl_FrontFacing) n = -n;
                    vec3 lightDir = normalize(vec3(0.45, 0.8, 0.65));
                    vec3 fillDir = normalize(vec3(-0.6, 0.25, -0.4));
                    float diff = max(dot(n, lightDir), 0.0);
                    float fill = max(dot(n, fillDir), 0.0);
                    // Cahaya dasar + pengisi supaya interior
                    // dan bodi hitam tetap terbaca, kilau
                    // specular dan tepi fresnel supaya cat,
                    // kaca, dan pelek tidak tampil datar.
                    float light = 0.66 + 0.48 * diff + 0.22 * fill;
                    vec3 viewDir = normalize(-vViewPos);
                    vec3 halfDir = normalize(lightDir + viewDir);
                    float spec = pow(max(dot(n, halfDir), 0.0), 42.0)
                        * uSpec * 0.55;
                    float fresnel = pow(
                        1.0 - max(dot(n, viewDir), 0.0), 3.0
                    ) * uSpec * 0.22;
                    vec4 tex = texture2D(uTex, vUv);
                    vec3 base = uColor;
                    float alpha = uAlpha;
                    if (uGlass > 0.5) {
                        // Kaca jernih kebiruan gelap dengan
                        // alpha kecil: interior di belakangnya
                        // harus terlihat. Lapisan kaca luar,
                        // dalam, dan sisi jauh bertumpuk, jadi
                        // alpha per lapisan tidak boleh besar
                        // (0,45 di v0.7.96 membuat kaca fk8
                        // putih pekat).
                        vec3 tint = vec3(0.30, 0.42, 0.50);
                        if (uUseTex > 0.5) {
                            base = mix(tint, tex.rgb, 0.25);
                        } else {
                            base = tint;
                        }
                        alpha = 0.20;
                    } else if (uUseTex > 0.5) {
                        if (uPaint > 0.5 && uPaintSign > 0.5) {
                            base = mix(uColor, tex.rgb, tex.a);
                            alpha = 1.0;
                        } else if (uPaint > 0.5) {
                            base = tex.rgb * uColor;
                            alpha = 1.0;
                        } else {
                            base = tex.rgb * uBright;
                            if (uAlphaBlend > 0.5) {
                                // Badge/decal: alpha adalah
                                // cakupan gambar. Sign putih
                                // ber-alpha 0 dibuang, bukan
                                // digambar putih pekat.
                                if (tex.a < 0.03) discard;
                                alpha = tex.a;
                            } else {
                                // Alpha bahan biasa adalah peta
                                // bayangan/spec, bukan lubang.
                                alpha = 1.0;
                                if (uCutout > 0.5 && tex.a < 0.08) {
                                    discard;
                                }
                            }
                        }
                    }
                    if (uEmissive > 0.5) light = max(light, 1.05);
                    // Angkat sedikit warna gelap agar detail
                    // interior/ban hitam tidak hilang.
                    base = pow(base, vec3(0.88));
                    vec3 lit = base * light
                        + vec3(spec + fresnel);
                    gl_FragColor = vec4(lit, alpha);
                }
            """.trimIndent()
            fun shader(type: Int, src: String): Int {
                val id = GLES20.glCreateShader(type)
                GLES20.glShaderSource(id, src)
                GLES20.glCompileShader(id)
                return id
            }
            val prog = GLES20.glCreateProgram()
            GLES20.glAttachShader(prog, shader(GLES20.GL_VERTEX_SHADER, vs))
            GLES20.glAttachShader(prog, shader(GLES20.GL_FRAGMENT_SHADER, fs))
            GLES20.glLinkProgram(prog)
            return prog
        }
    }
}
