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
    val paintColorRgb: Int = -1
)

internal class VehicleModel(
    val name: String,
    val geometries: List<ModelGeometry>,
    val textures: Map<String, ModelTexture>,
    val center: FloatArray,
    val radius: Float,
    val vertexCount: Int,
    val missingTextures: List<String>
)

internal object YftModel {
    private fun f32(r: BinReader, off: Int): Float =
        Float.fromBits(r.u32(off))

    fun parse(
        yftBytes: ByteArray, ytdBytesList: List<ByteArray>,
        // Warna cat primer/sekunder dari carvariations.meta
        // dlc kendaraan ini (RGB terkemas), null bila tidak ada.
        paintColorsRgb: IntArray? = null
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

        // Pilihan drawable .ydd: satu per komponen ped
        // (head/hair/uppr/lowr/hand/feet/jbib/accs/dll dari
        // awalan nama tekstur diffuse-nya), utamakan varian
        // _000, supaya ped tampil satu outfit utuh dan
        // tidak semua variasi bertumpuk. Drawable tunggal
        // (pakaian/helm) selalu ditampilkan.
        val selectedDrawables: List<Int> = if (!isYdd ||
            drawables.size == 1
        ) {
            drawables.indices.toList()
        } else {
            val known = setOf(
                "head", "berd", "hair", "uppr", "lowr", "hand",
                "feet", "teef", "accs", "task", "decl", "jbib",
                "phead"
            )
            val best = linkedMapOf<String, Pair<Int, Int>>()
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
                val cur = best[key]
                if (cur == null || variant < cur.second) {
                    best[key] = di to variant
                }
            }
            best.values.map { it.first }.sorted()
        }

        // vehicle_paint1..9 (joaat). Grotti memakai paint3
        // (0xE029BF8E) untuk bodi dan paint4 untuk livery.
        fun isPaint(hash: Int): Boolean = hash in intArrayOf(
            0xF9FB7331.toInt(), 0xEDE85B0B.toInt(),
            0xE029BF8E.toInt(), 0xC0CB80D2.toInt(),
            0xB305E547.toInt(), 0xA17C4234.toInt(),
            0x953229A0.toInt(), 0x86598BEF.toInt(),
            0x77F6EF2A.toInt()
        )
        fun isGlass(hash: Int, names: List<String>): Boolean =
            names.any { it.contains("glass", true) } ||
                hash == 0x8B1C2A3D.toInt()
        fun isLiveryName(n: String): Boolean {
            val l = n.lowercase()
            return l.contains("_sign") || l.contains("livery")
        }
        fun isNonDiffuse(n: String): Boolean {
            val l = n.lowercase()
            return l.endsWith("_n") || l.endsWith("_s") ||
                l.contains("_normal") || l.contains("normal") ||
                l.contains("spec") || l.contains("mud") ||
                l.contains("_env") || l.contains("worn") ||
                l.contains("blank")
        }

        // Dokumen .ytd dibaca dulu nama teksturnya saja.
        // v0.7.95: contoh Skyline .ytd-nya 102 tekstur dan
        // Dyfurai 86 tekstur; men-decode semua tekstur yang
        // dirujuk shader (termasuk spec/normal yang tidak
        // pernah dipilih) membuat penampil kehabisan memori
        // dan mobil besar tidak bisa dibuka sama sekali.
        // Sekarang tekstur terpilih tiap shader ditentukan
        // dulu, hanya itu yang di-decode, dan ukuran decode
        // diperkecil bila tekstur terpilih sangat banyak.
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
        // Pilihan tekstur diffuse tiap shader. Cat bodi
        // mengutamakan tekstur sign/livery yang dirujuk
        // shader (Grotti grottivi_sign_1), lalu diffuse yang
        // dirujuk, dan tekstur sign dari .ytd yang tidak
        // dirujuk hanya sebagai pilihan terakhir: contoh
        // Skyline .ytd-nya berisi madicka_sign_2 yang hampir
        // kosong (alpha rata-rata 13) dan kemarin mengalahkan
        // diffuse bodinya sehingga warna/livery tidak tampil.
        fun selectTexture(
            hash: Int, texNames: List<String>
        ): String? {
            val paint = isPaint(hash)
            return if (paint) {
                texNames.firstOrNull { isLiveryName(it) && present(it) }
                    ?: texNames.firstOrNull { isLiveryName(it) }
                    ?: texNames.firstOrNull {
                        !isNonDiffuse(it) && present(it)
                    }
                    ?: texNames.firstOrNull { !isNonDiffuse(it) }
                    ?: presentNames.firstOrNull { isLiveryName(it) }
                    ?: texNames.firstOrNull { present(it) }
                    ?: texNames.firstOrNull()
            } else {
                texNames.firstOrNull {
                    !isNonDiffuse(it) && present(it)
                } ?: texNames.firstOrNull { !isNonDiffuse(it) }
                    ?: texNames.firstOrNull { present(it) }
                    ?: texNames.firstOrNull()
            }
        }
        val selectedTex = mutableMapOf<Pair<Int, Int>, String?>()
        val wanted = mutableSetOf<String>()
        for (di in selectedDrawables) {
            for ((si, sh) in shadersPerDrawable[di].withIndex()) {
                val chosen = selectTexture(sh.hash, sh.texNames)
                selectedTex[di to si] = chosen
                if (chosen != null) wanted.add(chosen.lowercase())
            }
        }
        val maxTexDim = when {
            wanted.size > 70 -> 256
            wanted.size > 40 -> 512
            else -> 1024
        }
        val textures = linkedMapOf<String, ModelTexture>()
        for (doc in ytdDocs) {
            for (tex in doc.textures) {
                val key = tex.name.lowercase()
                if (key !in wanted) continue
                if (textures.containsKey(key)) continue
                if (!TexCodec.canDecode(tex.format)) continue
                if (tex.width <= 0 || tex.height <= 0) continue
                var level = 0
                var w = tex.width
                var h = tex.height
                while ((w > maxTexDim || h > maxTexDim) &&
                    level < tex.levels - 1
                ) {
                    w = max(1, w / 2); h = max(1, h / 2); level++
                }
                try {
                    val (dw, dh, px) = TexCodec.decodeLevel(
                        tex.format, tex.width, tex.height, tex.levels,
                        tex.dataSlice(), level
                    )
                    textures[key] = ModelTexture(tex.name, dw, dh, px)
                } catch (_: Throwable) { }
            }
        }
        for (emb in embedded) {
            if (emb.name.lowercase() !in wanted) continue
            try {
                var level = 0
                var lw = emb.w; var lh = emb.h
                while ((lw > maxTexDim || lh > maxTexDim) &&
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
                textures[emb.name.lowercase()] =
                    ModelTexture(emb.name, dw, dh, px)
            } catch (_: Throwable) { }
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
                        paintColorRgb = if (paint &&
                            paintColorsRgb != null &&
                            paintColorsRgb.isNotEmpty()
                        ) {
                            val ch = shader?.paintChannel ?: 0
                            if (ch == 2 && paintColorsRgb.size > 1)
                                paintColorsRgb[1]
                            else paintColorsRgb[0]
                        } else -1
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
                val wheelPos = when {
                    hubs.size >= 2 -> hubs
                    wheelBones.size >= 4 -> wheelBones
                    else -> emptyList()
                }
                for (pos in wheelPos) {
                    val radius = ((pos[2] - minY) * 1.12f)
                        .coerceIn(0.18f, 0.45f)
                    val width = if (pos[1] < 0f) 0.27f else 0.24f
                    geometries.addAll(
                        syntheticWheel(pos, radius, width)
                    )
                    totalVerts += 220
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
            totalVerts, missing.toList()
        )
    }

    // Ban + pelek sederhana mengelilingi sumbu X di posisi hub
    // (koordinat GTA x,y,z; diubah ke GL x,z,-y seperti geometry).
    private fun syntheticWheel(
        hub: FloatArray, radius: Float, width: Float
    ): List<ModelGeometry> {
        val cx = hub[0]; val cy = hub[2]; val cz = -hub[1]
        val segments = 28
        // Profil ban: (geser x / lebar, jari-jari / radius).
        val profile = arrayOf(
            floatArrayOf(-0.50f, 0.72f), floatArrayOf(-0.50f, 0.94f),
            floatArrayOf(-0.36f, 1.00f), floatArrayOf(0.36f, 1.00f),
            floatArrayOf(0.50f, 0.94f), floatArrayOf(0.50f, 0.72f)
        )
        val tireVerts = FloatArray((segments + 1) * profile.size * 8)
        var vi = 0
        for (j in 0..segments) {
            val a = (j.toDouble() / segments * Math.PI * 2)
            val ca = cos(a).toFloat(); val sa = sin(a).toFloat()
            for ((pi, pr) in profile.withIndex()) {
                tireVerts[vi++] = cx + pr[0] * width
                tireVerts[vi++] = cy + ca * pr[1] * radius
                tireVerts[vi++] = cz + sa * pr[1] * radius
                // Normal: sisi ban menghadap keluar sumbu X,
                // tapak menghadap radial.
                val nx = when (pi) {
                    0, 1 -> -0.8f; 4, 5 -> 0.8f; else -> 0f
                }
                tireVerts[vi++] = nx
                tireVerts[vi++] = ca
                tireVerts[vi++] = sa
                tireVerts[vi++] = j.toFloat() / segments * 8f
                tireVerts[vi++] = pi.toFloat() / (profile.size - 1)
            }
        }
        val tireIdx = mutableListOf<Short>()
        for (j in 0 until segments) {
            for (pi in 0 until profile.size - 1) {
                val a0 = j * profile.size + pi
                val b0 = (j + 1) * profile.size + pi
                tireIdx.add(a0.toShort()); tireIdx.add(b0.toShort())
                tireIdx.add((a0 + 1).toShort())
                tireIdx.add(b0.toShort()); tireIdx.add((b0 + 1).toShort())
                tireIdx.add((a0 + 1).toShort())
            }
        }
        // Pelek: cakram di sisi luar + tutup hub.
        val outer = if (cx >= 0f) 0.51f else -0.51f
        val rimVerts = FloatArray((segments + 2) * 8)
        rimVerts[0] = cx + outer * width
        rimVerts[1] = cy; rimVerts[2] = cz
        rimVerts[3] = if (cx >= 0f) 1f else -1f
        vi = 8
        for (j in 0..segments) {
            val a = (j.toDouble() / segments * Math.PI * 2)
            rimVerts[vi++] = cx + outer * width
            rimVerts[vi++] = cy + cos(a).toFloat() * radius * 0.70f
            rimVerts[vi++] = cz + sin(a).toFloat() * radius * 0.70f
            rimVerts[vi++] = if (cx >= 0f) 1f else -1f
            rimVerts[vi++] = 0f; rimVerts[vi++] = 0f
            rimVerts[vi++] = cos(a).toFloat() * 0.5f + 0.5f
            rimVerts[vi++] = sin(a).toFloat() * 0.5f + 0.5f
        }
        val rimIdx = mutableListOf<Short>()
        for (j in 0 until segments) {
            rimIdx.add(0); rimIdx.add((j + 1).toShort())
            rimIdx.add((j + 2).toShort())
        }
        return listOf(
            ModelGeometry(
                tireVerts, tireIdx.toShortArray(), 0,
                "__ban", transparent = false, paint = false
            ),
            ModelGeometry(
                rimVerts, rimIdx.toShortArray(), 0,
                "__pelek", transparent = false, paint = false
            )
        )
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

    fun showModel(m: VehicleModel) {
        model = m
        renderer.model = m
        renderer.resetCamera()
        queueEvent { renderer.upload() }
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
            GLES20.glClearColor(0.07f, 0.08f, 0.10f, 1f)
            GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            program = buildProgram()
            uploadedFor = null
            upload()
        }

        override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
            GLES20.glViewport(0, 0, w, h)
            aspect = if (h == 0) 1f else w.toFloat() / h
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
                GLES20.glTexParameteri(
                    GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER,
                    GLES20.GL_LINEAR_MIPMAP_LINEAR
                )
                GLES20.glTexParameteri(
                    GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER,
                    GLES20.GL_LINEAR
                )
                GLES20.glTexParameteri(
                    GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S,
                    GLES20.GL_REPEAT
                )
                GLES20.glTexParameteri(
                    GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T,
                    GLES20.GL_REPEAT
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
                GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
                texIds[key] = ids[0]
            }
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
            GLES20.glUniform1i(uTex, 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            // v0.7.89: culling dimatikan. Di v0.7.88 arah
            // culling terbalik sehingga sisi luar bodi dan
            // pintu hilang dan interior terlihat (screenshot
            // Yudha). Depth test tetap menyembunyikan sisi
            // jauh, dan bagian tipis tampil dari dua sisi.

            val order = m.geometries.indices.sortedBy {
                if (m.geometries[it].transparent) 1 else 0
            }
            for (idx in order) {
                val geom = m.geometries[idx]
                if (geom.transparent) {
                    GLES20.glEnable(GLES20.GL_BLEND)
                    GLES20.glBlendFunc(
                        GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA
                    )
                    GLES20.glDepthMask(false)
                } else {
                    GLES20.glDisable(GLES20.GL_BLEND)
                    GLES20.glDepthMask(true)
                }
                val texId = geom.textureName?.lowercase()
                    ?.let { texIds[it] } ?: 0
                GLES20.glUniform1f(uUseTex, if (texId != 0) 1f else 0f)
                GLES20.glUniform1f(uPaint, if (geom.paint) 1f else 0f)
                val texLower = (geom.textureName ?: "").lowercase()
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
                    uAlpha, if (geom.transparent) 0.38f else 1f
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
        }

        private fun baseColor(geom: ModelGeometry): FloatArray {
            val n = (geom.textureName ?: "").lowercase()
            return when {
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
                void main() {
                    gl_Position = uMvp * vec4(aPos, 1.0);
                    vNormal = normalize((uMv * vec4(aNormal, 0.0)).xyz);
                    vUv = aUv;
                }
            """.trimIndent()
            val fs = """
                precision mediump float;
                varying vec3 vNormal;
                varying vec2 vUv;
                uniform sampler2D uTex;
                uniform float uUseTex;
                uniform float uPaint;
                uniform float uPaintSign;
                uniform vec3 uColor;
                uniform float uAlpha;
                void main() {
                    vec3 n = normalize(vNormal);
                    vec3 lightDir = normalize(vec3(0.45, 0.8, 0.65));
                    float diff = max(dot(n, lightDir), 0.0);
                    float light = 0.45 + 0.68 * diff;
                    vec4 tex = texture2D(uTex, vUv);
                    vec3 base = uColor;
                    float alpha = uAlpha;
                    if (uUseTex > 0.5) {
                        if (uPaint > 0.5 && uPaintSign > 0.5) {
                            // Alpha tekstur sign adalah masker
                            // livery di atas warna cat (Grotti
                            // sign gradasi, Skyline sign decal
                            // putih di atas bodi hitam).
                            base = mix(uColor, tex.rgb, tex.a);
                            alpha = 1.0;
                        } else if (uPaint > 0.5) {
                            // Diffuse cat dikalikan warna cat:
                            // template putih Skyline menjadi
                            // hitam sesuai carvariations-nya,
                            // tekstur hijau KR150 tetap hijau
                            // karena warna catnya putih.
                            base = tex.rgb * uColor;
                            alpha = 1.0;
                        } else {
                            base = tex.rgb;
                            alpha = uAlpha * tex.a;
                            if (alpha < 0.03 && uAlpha > 0.9) discard;
                        }
                    }
                    gl_FragColor = vec4(base * light, alpha);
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
