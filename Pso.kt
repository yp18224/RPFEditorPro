package com.example.rpfeditor

import java.io.ByteArrayOutputStream

/**
 * Editor PSO biner (format "PSIN" RAGE, dipakai .meta/.xml biner dan
 * .ymt): file adalah rangkaian section big-endian `ident u32, length u32`
 * lalu payload:
 *  - PSIN: data instance; semua offset section lain mengindeks ke sini
 *    (offset absolut, section data selalu pertama di file).
 *  - PMAP: id blok root + tabel blok (nameHash, offset, ?, length),
 *    id berbasis 1.
 *  - PSCH: skema: indeks (nameHash, offset); di tiap offset ada struktur
 *    (type 0: word, size, ?, count x {name u32, type u8, subtype u8,
 *    offset u16, refKey u32}) atau enum (type 1: word, count x
 *    {name u32, value i32}).
 *  - STRF/STRS/STRE/PSIG/CHKS: tabel string/tanda tangan/checksum,
 *    tidak diubah.
 *
 * Pendekatan edit yang aman: file asli TIDAK pernah dibangun ulang.
 * Nilai daun (scalar) ditampilkan sebagai teks XML; saat simpan, hanya
 * byte nilai yang berubah yang ditambal di tempat (in-place) pada
 * salinan file asli, dengan ukuran dan struktur persis sama. Buka lalu
 * simpan tanpa perubahan = byte-identik. Menambah/menghapus/mengurutkan
 * ulang elemen ditolak. Struktur yang tidak dikenal ditolak dengan
 * pesan jelas, bukan ditebak.
 *
 * Juga menerima PSO yang dibungkus RSC7 (resource .meta/.ymt): segment
 * system adalah PSO-nya; segment graphics dan header dipertahankan,
 * payload di-deflate ulang dengan flags yang sama (ukuran segment tidak
 * berubah karena edit in-place).
 */
internal object Pso {

    class PsoException(message: String) : Exception(message)

    private const val SECTION_PSIN = 0x5053494E // "PSIN"
    private const val SECTION_PMAP = 0x504D4150 // "PMAP"
    private const val SECTION_PSCH = 0x50534348 // "PSCH"
    private const val ARRAYINFO = 0x100
    private const val MAX_DEPTH = 64
    private const val MAX_LEAVES = 60000
    private const val MAX_TEXT = 6 * 1024 * 1024

    /** Daun scalar yang bisa diedit: lokasi byte + cara encode nilai. */
    class Leaf(
        val path: String,          // jalur elemen, mis. /Root/items/Item/mass
        val type: Int,             // tipe member PSO
        val subtype: Int,
        val offset: Int,           // offset absolut di data PSIN
        val capacity: Int,         // kapasitas byte string inline/pointer
        val refKey: Int
    )

    class Document(
        val original: ByteArray,   // byte file persis seperti dibuka
        val rsc7: Rsc7.Parts?,     // non-null bila dibungkus RSC7
        val text: String,          // tampilan XML
        val leaves: List<Leaf>
    )

    fun isPso(bytes: ByteArray): Boolean =
        bytes.size >= 8 && u32be(bytes, 0) == SECTION_PSIN

    /** True bila RSC7 yang segment system-nya PSO. */
    fun isRsc7Pso(bytes: ByteArray): Boolean {
        if (!Rsc7.isRsc7(bytes)) return false
        return try {
            val parts = Rsc7.parse(bytes)
            isPso(parts.system)
        } catch (_: Throwable) {
            false
        }
    }

    fun isEditablePso(bytes: ByteArray): Boolean = isPso(bytes) || isRsc7Pso(bytes)

    // ---------- baca ----------

    private class Entry(
        val nameHash: Int, val type: Int, val subtype: Int,
        val offset: Int, val refKey: Int
    )

    private class StructInfo(val size: Int, val entries: List<Entry>)

    private class Block(val nameHash: Int, val offset: Int, val length: Int)

    private class Parsed(
        val data: ByteArray,
        val rootId: Int,
        val blocks: List<Block>,
        val structs: Map<Int, StructInfo>,
        val enums: Map<Int, List<Pair<Int, Int>>>
    )

    private fun u16be(b: ByteArray, off: Int): Int {
        if (off < 0 || off + 2 > b.size) throw PsoException("Struktur PSO tidak dikenal: bacaan di luar file.")
        return ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)
    }

    private fun u32be(b: ByteArray, off: Int): Int {
        if (off < 0 || off + 4 > b.size) throw PsoException("Struktur PSO tidak dikenal: bacaan di luar file.")
        return ((b[off].toInt() and 0xFF) shl 24) or ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or (b[off + 3].toInt() and 0xFF)
    }

    private fun parse(data: ByteArray): Parsed {
        if (!isPso(data)) throw PsoException("Bukan file PSO biner (magic PSIN tidak ditemukan).")
        var psin: ByteArray? = null
        var rootId = 0
        val blocks = mutableListOf<Block>()
        var sawMap = false
        val structs = HashMap<Int, StructInfo>()
        val enums = HashMap<Int, List<Pair<Int, Int>>>()
        var pos = 0
        while (pos + 8 <= data.size) {
            // Segment RSC7 bisa punya padding nol sesudah section PSO.
            if ((pos until data.size).all { data[it].toInt() == 0 }) break
            val ident = u32be(data, pos)
            val length = u32be(data, pos + 4)
            if (length < 8 || pos + length > data.size) {
                throw PsoException("Struktur PSO tidak dikenal: section melewati akhir file.")
            }
            val section = data.copyOfRange(pos, pos + length)
            when (ident) {
                SECTION_PSIN -> psin = section
                SECTION_PMAP -> {
                    if (section.size < 16) throw PsoException("Struktur PSO tidak dikenal: PMAP terlalu pendek.")
                    rootId = u32be(section, 8)
                    var count = u16be(section, 12)
                    var p = 16
                    if (count == 0 || count and 0x8000 != 0) {
                        if (section.size < 24) throw PsoException("Struktur PSO tidak dikenal: PMAP terlalu pendek.")
                        count = u16be(section, 16)
                        p = 24
                    }
                    if (section.size < p + count * 16) {
                        throw PsoException("Struktur PSO tidak dikenal: tabel blok PMAP tidak lengkap.")
                    }
                    for (i in 0 until count) {
                        val off = p + i * 16
                        blocks.add(Block(u32be(section, off), u32be(section, off + 4), u32be(section, off + 12)))
                    }
                    sawMap = true
                }
                SECTION_PSCH -> {
                    if (section.size < 12) throw PsoException("Struktur PSO tidak dikenal: PSCH terlalu pendek.")
                    val count = u32be(section, 8)
                    if (count < 0 || section.size < 12L + count.toLong() * 8) {
                        throw PsoException("Struktur PSO tidak dikenal: indeks PSCH tidak lengkap.")
                    }
                    for (i in 0 until count) {
                        val nameHash = u32be(section, 12 + i * 8)
                        val offset = u32be(section, 16 + i * 8)
                        val word = u32be(section, offset)
                        when (word ushr 24) {
                            0 -> {
                                val entries = word and 0xFFFF
                                val size = u32be(section, offset + 4)
                                val base = offset + 12
                                val out = ArrayList<Entry>(entries)
                                for (n in 0 until entries) {
                                    val e = base + n * 12
                                    if (e + 12 > section.size) {
                                        throw PsoException("Struktur PSO tidak dikenal: member skema di luar file.")
                                    }
                                    out.add(
                                        Entry(
                                            u32be(section, e),
                                            section[e + 4].toInt() and 0xFF,
                                            section[e + 5].toInt() and 0xFF,
                                            u16be(section, e + 6),
                                            u32be(section, e + 8)
                                        )
                                    )
                                }
                                if (!structs.containsKey(nameHash)) structs[nameHash] = StructInfo(size, out)
                            }
                            1 -> {
                                val entries = word and 0x00FFFFFF
                                val base = offset + 4
                                val out = ArrayList<Pair<Int, Int>>(entries)
                                for (n in 0 until entries) {
                                    val e = base + n * 8
                                    if (e + 8 > section.size) {
                                        throw PsoException("Struktur PSO tidak dikenal: member enum di luar file.")
                                    }
                                    out.add(u32be(section, e) to u32be(section, e + 4))
                                }
                                if (!enums.containsKey(nameHash)) enums[nameHash] = out
                            }
                            else -> throw PsoException(
                                "Struktur PSO tidak dikenal: tipe skema ${word ushr 24} belum didukung."
                            )
                        }
                    }
                }
                else -> { /* section lain dipertahankan apa adanya */ }
            }
            pos += length
        }
        val dataSection = psin ?: throw PsoException("Struktur PSO tidak dikenal: tidak ada section data PSIN.")
        if (!sawMap) throw PsoException("Struktur PSO tidak dikenal: tidak ada section PMAP.")
        if (rootId < 1 || rootId > blocks.size) {
            throw PsoException("Struktur PSO tidak dikenal: blok root tidak ada di tabel blok.")
        }
        return Parsed(dataSection, rootId, blocks, structs, enums)
    }

    // ---------- nama ----------

    /** JOAAT (Jenkins one-at-a-time) versi RAGE, huruf kecil. */
    fun joaat(name: String): Int {
        var hash = 0
        for (c in name.lowercase()) {
            hash += c.code
            hash += hash shl 10
            hash = hash xor (hash ushr 6)
        }
        hash += hash shl 3
        hash = hash xor (hash ushr 11)
        hash += hash shl 15
        return hash
    }

    private val knownNames: Map<Int, String> by lazy {
        val names = listOf(
            "Item", "modelName", "txdName", "handlingId", "gameName", "vehicleMakeName",
            "audioNameHash", "layout", "type", "name", "mass", "dragCoeff", "downforceModifier",
            "percentSubmerged", "centreOfMassOffset", "inertiaMultiplier", "driveBiasFront",
            "initialDriveGears", "initialDriveForce", "driveInertia", "clutchChangeRateScaleUpShift",
            "clutchChangeRateScaleDownShift", "initialDriveMaxFlatVel", "brakeForce", "brakeBiasFront",
            "handBrakeForce", "steeringLock", "tractionCurveMax", "tractionCurveMin",
            "tractionCurveLateral", "tractionSpringDeltaMax", "lowSpeedTractionLossMult",
            "camberStiffness", "tractionBiasFront", "tractionLossMult", "suspensionForce",
            "suspensionCompDamp", "suspensionReboundDamp", "suspensionUpperLimit",
            "suspensionLowerLimit", "suspensionRaise", "suspensionBiasFront", "antiRollBarForce",
            "antiRollBarBiasFront", "rollCentreHeightFront", "rollCentreHeightRear",
            "collisionDamageMult", "weaponDamageMult", "deformationDamageMult",
            "engineDamageMult", "petrolTankVolume", "oilVolume", "seatOffsetDistX",
            "seatOffsetDistY", "seatOffsetDistZ", "monetaryValue", "modelFlags", "handlingFlags",
            "damageFlags", "aiHandling", "strModelFlags", "strHandlingFlags", "strDamageFlags",
            "nInitialDriveGears", "fInitialDriveForce", "fInitialDriveMaxFlatVel", "fBrakeForce",
            "fHandBrakeForce", "fSteeringLock", "fMass", "fDragCoeff", "vecCentreOfMassOffset",
            "vecInertiaMultiplier", "fDriveBiasFront", "fTractionCurveMax", "fTractionCurveMin",
            "handlingName", "subHandlingData", "handlingData", "vehicles", "vehicleData",
            "InitDatas", "txdRelationships", "parent", "child", "component", "components",
            "props", "drawables", "textures", "variations", "pedName", "dlcName", "flags",
            "value", "key", "count", "offset", "size", "enabled", "disabled", "visible",
            "position", "rotation", "scale", "color", "colour", "alpha", "radius", "height",
            "width", "length", "speed", "damage", "health", "armor", "price", "level",
            "min", "max", "minX", "maxX", "minY", "maxY", "minZ", "maxZ", "x", "y", "z", "w",
            "hash", "ref", "id", "index", "group", "category", "class", "kitName", "kitType",
            "items", "weight", "kind", "entries", "list", "array", "data", "info", "settings",
            "modShopLabel", "label", "textLabel", "description", "title", "subtitle",
            "weaponHash", "ammoHash", "pedHash", "vehicleHash", "objectHash", "animDict",
            "animName", "clipName", "boneName", "boneId", "slot", "slots", "boneTag",
            "CHandlingDataMgr", "CHandlingData", "CVehicleModelInfoVarGlobal", "vehicleModelInfo",
            "CVehicleModelInfo", "CWeaponInfo", "CPedModelInfo", "CObjectInfo"
        )
        names.associateBy { joaat(it) }
    }

    private fun nameOf(hash: Int): String =
        knownNames[hash] ?: ("hash_%08X".format(hash))

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun unescapeXml(s: String): String = s
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&apos;", "'").replace("&amp;", "&")

    // ---------- render ----------

    private class Renderer(val parsed: Parsed) {
        val out = StringBuilder()
        val leaves = mutableListOf<Leaf>()
        var depth = 0

        fun block(id: Int): Block? = parsed.blocks.getOrNull(id - 1)

        fun deref(raw: Int): Int? {
            val blockId = raw and 0xFFF
            if (blockId == 0) return null
            val b = block(blockId) ?: return null
            return b.offset + ((raw ushr 12) and 0xFFFFF)
        }

        fun indent() {
            repeat(depth) { out.append("  ") }
        }

        fun leaf(path: String, type: Int, subtype: Int, offset: Int, capacity: Int, refKey: Int, text: String) {
            if (leaves.size >= MAX_LEAVES) {
                throw PsoException("File PSO terlalu besar untuk editor (lebih dari $MAX_LEAVES nilai). Gunakan Ekstrak lalu Ganti / Replace.")
            }
            leaves.add(Leaf(path, type, subtype, offset, capacity, refKey))
            out.append(escapeXml(text))
        }

        fun renderRoot() {
            val root = block(parsed.rootId)
                ?: throw PsoException("Struktur PSO tidak dikenal: blok root hilang.")
            out.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            out.append("<!-- File PSO biner: hanya NILAI yang boleh diubah. Jangan tambah/hapus/urutkan elemen. -->\n")
            renderStruct(root.nameHash, root.offset, "/" + nameOf(root.nameHash), nameOf(root.nameHash))
            if (out.length > MAX_TEXT) {
                throw PsoException("File PSO terlalu besar untuk editor. Gunakan Ekstrak lalu Ganti / Replace.")
            }
        }

        fun renderStruct(typeHash: Int, abs: Int, path: String, element: String) {
            if (depth > MAX_DEPTH) throw PsoException("Struktur PSO tidak dikenal: struktur bersarang terlalu dalam.")
            val info = parsed.structs[typeHash]
                ?: throw PsoException("Struktur PSO tidak dikenal: tidak ada skema untuk struktur ${nameOf(typeHash)}.")
            indent(); out.append('<').append(element).append(">\n")
            depth++
            for ((i, entry) in info.entries.withIndex()) {
                if (entry.nameHash == ARRAYINFO) continue
                val member = nameOf(entry.nameHash)
                renderMember(info, i, entry, abs + entry.offset, "$path/$member", member)
            }
            depth--
            indent(); out.append("</").append(element).append(">\n")
        }

        fun need(abs: Int, len: Int) {
            if (abs < 0 || abs + len > parsed.data.size) {
                throw PsoException("Struktur PSO tidak dikenal: nilai di luar section data.")
            }
        }

        fun f32(abs: Int): Float = Float.fromBits(u32be(parsed.data, abs))

        fun renderMember(info: StructInfo, index: Int, entry: Entry, abs: Int, path: String, element: String) {
            when (entry.type) {
                0x0C -> { // Structure
                    when (entry.subtype) {
                        0 -> renderStruct(entry.refKey, abs, path, element)
                        3, 4 -> {
                            need(abs, 8)
                            val raw = u32be(parsed.data, abs)
                            if (raw == 0) {
                                indent(); out.append('<').append(element).append(" />\n")
                                // Daun penanda agar struktur terverifikasi saat simpan.
                                leaves.add(Leaf(path, -1, entry.subtype, abs, 0, entry.refKey))
                            } else {
                                val target = deref(raw)
                                    ?: throw PsoException("Struktur PSO tidak dikenal: pointer struktur menggantung.")
                                val blockId = raw and 0xFFF
                                val typeHash = block(blockId)?.nameHash ?: entry.refKey
                                renderStruct(typeHash, target, path, element)
                            }
                        }
                        else -> throw PsoException("Struktur PSO tidak dikenal: subtype struktur ${entry.subtype} belum didukung.")
                    }
                }
                0x0D -> renderArray(info, entry, abs, path, element)
                0x10 -> renderMap(info, entry, abs, path, element)
                else -> {
                    indent(); out.append('<').append(element).append('>')
                    renderScalar(entry, abs, path)
                    out.append("</").append(element).append(">\n")
                }
            }
        }

        fun renderScalar(entry: Entry, abs: Int, path: String) {
            val d = parsed.data
            when (entry.type) {
                0x00 -> { need(abs, 1); leaf(path, entry.type, entry.subtype, abs, 1, entry.refKey, if (d[abs].toInt() != 0) "true" else "false") }
                0x01 -> { need(abs, 1); leaf(path, entry.type, entry.subtype, abs, 1, entry.refKey, d[abs].toInt().toString()) }
                0x02 -> { need(abs, 1); leaf(path, entry.type, entry.subtype, abs, 1, entry.refKey, (d[abs].toInt() and 0xFF).toString()) }
                0x03 -> { need(abs, 2); leaf(path, entry.type, entry.subtype, abs, 2, entry.refKey, u16be(d, abs).toShort().toString()) }
                0x04, 0x1E -> { need(abs, 2); leaf(path, entry.type, entry.subtype, abs, 2, entry.refKey, u16be(d, abs).toString()) }
                0x05 -> { need(abs, 4); leaf(path, entry.type, entry.subtype, abs, 4, entry.refKey, u32be(d, abs).toString()) }
                0x06 -> { need(abs, 4); leaf(path, entry.type, entry.subtype, abs, 4, entry.refKey, (u32be(d, abs).toLong() and 0xFFFFFFFFL).toString()) }
                0x20 -> {
                    need(abs, 8)
                    val v = (u32be(d, abs).toLong() shl 32) or (u32be(d, abs + 4).toLong() and 0xFFFFFFFFL)
                    leaf(path, entry.type, entry.subtype, abs, 8, entry.refKey, v.toString())
                }
                0x07 -> { need(abs, 4); leaf(path, entry.type, entry.subtype, abs, 4, entry.refKey, f32(abs).toString()) }
                0x08 -> { need(abs, 8); leaf(path, entry.type, entry.subtype, abs, 8, entry.refKey, "${f32(abs)} ${f32(abs + 4)}") }
                0x09, 0x14, 0x15 -> { need(abs, 12); leaf(path, entry.type, entry.subtype, abs, 12, entry.refKey, "${f32(abs)} ${f32(abs + 4)} ${f32(abs + 8)}") }
                0x0A -> { need(abs, 16); leaf(path, entry.type, entry.subtype, abs, 16, entry.refKey, "${f32(abs)} ${f32(abs + 4)} ${f32(abs + 8)} ${f32(abs + 12)}") }
                0x0B -> renderString(entry, abs, path)
                0x0E -> { // Enum
                    val value = when (entry.subtype) {
                        0 -> { need(abs, 4); u32be(d, abs) }
                        2 -> { need(abs, 1); d[abs].toInt() and 0xFF }
                        else -> throw PsoException("Struktur PSO tidak dikenal: subtype enum ${entry.subtype} belum didukung.")
                    }
                    val enumName = parsed.enums[entry.refKey]?.firstOrNull { it.second == value }?.first
                    val text = if (enumName != null) nameOf(enumName) else value.toString()
                    leaf(path, entry.type, entry.subtype, abs, if (entry.subtype == 0) 4 else 1, entry.refKey, text)
                }
                0x0F -> { // Flags
                    val bits = when (entry.subtype) {
                        0 -> { need(abs, 4); u32be(d, abs) }
                        1 -> { need(abs, 2); u16be(d, abs) }
                        2 -> { need(abs, 1); d[abs].toInt() and 0xFF }
                        else -> throw PsoException("Struktur PSO tidak dikenal: subtype flags ${entry.subtype} belum didukung.")
                    }
                    leaf(path, entry.type, entry.subtype, abs, when (entry.subtype) { 0 -> 4; 1 -> 2; else -> 1 }, entry.refKey,
                        "0x%08X".format(bits))
                }
                else -> throw PsoException("Struktur PSO tidak dikenal: tipe member 0x%02X belum didukung.".format(entry.type))
            }
        }

        fun nulString(bytes: ByteArray): String {
            val end = bytes.indexOf(0)
            return String(bytes, 0, if (end < 0) bytes.size else end, Charsets.UTF_8)
        }

        fun renderString(entry: Entry, abs: Int, path: String) {
            val d = parsed.data
            when (entry.subtype) {
                0 -> { // char array inline, kapasitas dari refKey
                    val len = (entry.refKey ushr 16) and 0xFFFF
                    need(abs, len)
                    leaf(path, entry.type, entry.subtype, abs, len, entry.refKey,
                        nulString(d.copyOfRange(abs, abs + len)))
                }
                1, 2 -> { // pointer ke string NUL
                    need(abs, 8)
                    val raw = u32be(d, abs)
                    if (raw == 0) {
                        leaf(path, entry.type, entry.subtype, abs, 0, entry.refKey, "")
                    } else {
                        val target = deref(raw)
                            ?: throw PsoException("Struktur PSO tidak dikenal: pointer string menggantung.")
                        var end = target
                        while (end < d.size && d[end].toInt() != 0 && end - target < 4096) end++
                        val text = nulString(d.copyOfRange(target, end))
                        // Kapasitas aman: panjang asli (tidak menimpa byte sesudah NUL).
                        leaf(path, entry.type, entry.subtype, target, end - target, entry.refKey, text)
                    }
                }
                3 -> { // char pointer + count/cap
                    need(abs, 16)
                    val raw = u32be(d, abs)
                    val count = u16be(d, abs + 8)
                    val cap = u16be(d, abs + 10)
                    val len = if (cap == 0) count else minOf(count, cap)
                    if (len == 0 || raw == 0) {
                        leaf(path, entry.type, entry.subtype, abs, 0, entry.refKey, "")
                    } else {
                        val target = deref(raw)
                            ?: throw PsoException("Struktur PSO tidak dikenal: pointer string menggantung.")
                        need(target, len)
                        leaf(path, entry.type, entry.subtype, target, len, entry.refKey,
                            nulString(d.copyOfRange(target, target + len)))
                    }
                }
                7, 8 -> { // hash nama
                    need(abs, 4)
                    val value = u32be(d, abs)
                    leaf(path, entry.type, entry.subtype, abs, 4, entry.refKey,
                        if (value == 0) "0" else nameOf(value))
                }
                else -> throw PsoException("Struktur PSO tidak dikenal: subtype string ${entry.subtype} belum didukung.")
            }
        }

        fun arrayInfo(info: StructInfo, entry: Entry): Entry {
            var idx = entry.refKey and 0xFFFF
            if (idx >= info.entries.size) idx = entry.refKey and 0xFFF
            return info.entries.getOrNull(idx)
                ?: throw PsoException("Struktur PSO tidak dikenal: array tanpa ARRAYINFO.")
        }

        fun renderArray(info: StructInfo, entry: Entry, abs: Int, path: String, element: String) {
            val elem = arrayInfo(info, entry)
            val (start, count) = when {
                entry.subtype == 0 || (entry.subtype == 4 && elem.subtype == 3) -> {
                    need(abs, 16)
                    val raw = u32be(parsed.data, abs)
                    val count = u16be(parsed.data, abs + 8)
                    if (count == 0) {
                        indent(); out.append('<').append(element).append(" />\n")
                        leaves.add(Leaf(path, -2, entry.subtype, abs, 0, entry.refKey))
                        return
                    }
                    val target = deref(raw)
                        ?: throw PsoException("Struktur PSO tidak dikenal: pointer array menggantung.")
                    target to count
                }
                else -> abs to ((entry.refKey ushr 16) and 0xFFFF)
            }
            indent(); out.append('<').append(element).append(">\n")
            depth++
            renderElements(elem, start, count, "$path/Item")
            depth--
            indent(); out.append("</").append(element).append(">\n")
        }

        fun renderElements(elem: Entry, start: Int, count: Int, path: String) {
            when (elem.type) {
                0x0C -> {
                    if (elem.subtype == 3) {
                        for (n in 0 until count) {
                            val at = start + n * 8
                            need(at, 8)
                            val raw = u32be(parsed.data, at)
                            if (raw == 0) {
                                indent(); out.append("<Item />\n")
                                leaves.add(Leaf(path, -1, 3, at, 0, elem.refKey))
                            } else {
                                val target = deref(raw)
                                    ?: throw PsoException("Struktur PSO tidak dikenal: pointer elemen array menggantung.")
                                val typeHash = block(raw and 0xFFF)?.nameHash ?: elem.refKey
                                renderStruct(typeHash, target, path, "Item")
                            }
                        }
                    } else {
                        val stride = parsed.structs[elem.refKey]?.size ?: 0
                        if (stride <= 0) throw PsoException("Struktur PSO tidak dikenal: array struktur tanpa skema.")
                        for (n in 0 until count) {
                            need(start + n * stride, stride)
                            renderStruct(elem.refKey, start + n * stride, path, "Item")
                        }
                    }
                }
                0x0D -> throw PsoException("Struktur PSO tidak dikenal: array di dalam array belum didukung.")
                0x0F, 0x10 -> throw PsoException("Struktur PSO tidak dikenal: array flags/map belum didukung.")
                else -> {
                    val stride = scalarStride(elem)
                    for (n in 0 until count) {
                        indent(); out.append("<Item>")
                        renderScalar(elem, start + n * stride, path)
                        out.append("</Item>\n")
                    }
                }
            }
        }

        fun scalarStride(elem: Entry): Int = when (elem.type) {
            0x00, 0x01, 0x02 -> 1
            0x03, 0x04, 0x1E -> 2
            0x05, 0x06, 0x07 -> 4
            0x08, 0x20 -> 8
            0x09, 0x14, 0x15, 0x0A -> 16
            0x0E -> 4
            0x0B -> when (elem.subtype) {
                7, 8 -> 4
                2 -> 8
                3 -> 16
                0 -> ((elem.refKey ushr 16) and 0xFFFF).also {
                    if (it == 0) throw PsoException("Struktur PSO tidak dikenal: array string panjang nol.")
                }
                else -> throw PsoException("Struktur PSO tidak dikenal: subtype string array ${elem.subtype} belum didukung.")
            }
            else -> throw PsoException("Struktur PSO tidak dikenal: tipe elemen array 0x%02X belum didukung.".format(elem.type))
        }

        fun renderMap(info: StructInfo, entry: Entry, abs: Int, path: String, element: String) {
            if (entry.subtype != 1) {
                throw PsoException("Struktur PSO tidak dikenal: subtype map ${entry.subtype} belum didukung.")
            }
            need(abs, 24)
            val d = parsed.data
            val x1 = u32be(d, abs)
            val raw: Int
            val count: Int
            if (x1 != 0x01000000) {
                raw = u32be(d, abs + 16); count = u16be(d, abs + 2)
            } else {
                raw = u32be(d, abs + 8); count = u16be(d, abs + 16)
            }
            val keyIdx = entry.refKey and 0xFFFF
            val pairType = info.entries.getOrNull(keyIdx)?.refKey
                ?: throw PsoException("Struktur PSO tidak dikenal: map tanpa ARRAYINFO.")
            indent(); out.append('<').append(element).append(">\n")
            depth++
            if (count > 0) {
                val start = deref(raw)
                    ?: throw PsoException("Struktur PSO tidak dikenal: pointer map menggantung.")
                val stride = parsed.structs[pairType]?.size ?: 0
                if (stride <= 0) throw PsoException("Struktur PSO tidak dikenal: struktur pasangan map tidak dikenal.")
                for (n in 0 until count) {
                    need(start + n * stride, stride)
                    renderStruct(pairType, start + n * stride, "$path/Item", "Item")
                }
            }
            depth--
            indent(); out.append("</").append(element).append(">\n")
        }
    }

    /** Buka PSO (atau RSC7-PSO) menjadi dokumen teks yang bisa diedit. */
    fun open(bytes: ByteArray): Document {
        val rsc7: Rsc7.Parts?
        val psoBytes: ByteArray
        if (isPso(bytes)) {
            rsc7 = null
            psoBytes = bytes
        } else if (Rsc7.isRsc7(bytes)) {
            val parts = try {
                Rsc7.parse(bytes)
            } catch (e: Throwable) {
                throw PsoException("File RSC7 ini tidak dapat dibuka: ${e.message}")
            }
            if (!isPso(parts.system)) {
                throw PsoException("File RSC7 ini bukan PSO biner (segment system bukan PSIN), belum bisa diedit di sini.")
            }
            rsc7 = parts
            psoBytes = parts.system
        } else {
            throw PsoException("Bukan file PSO biner (magic PSIN tidak ditemukan).")
        }
        val parsed = parse(psoBytes)
        val renderer = Renderer(parsed)
        renderer.renderRoot()
        return Document(bytes, rsc7, renderer.out.toString(), renderer.leaves)
    }

    // ---------- simpan ----------

    /**
     * Ambil nilai daun dari teks XML hasil edit, urut sesuai dokumen.
     * Struktur (urutan jalur elemen daun) harus persis sama; bila user
     * menambah/menghapus elemen, jumlah/urutan tidak cocok -> ditolak.
     */
    private fun extractLeafValues(doc: Document, rawText: String): List<String> {
        val text = rawText
            .replace(Regex("""<\?xml[\s\S]*?\?>"""), "")
            .replace(Regex("""<!--[\s\S]*?-->"""), "")
        // Tokenisasi elemen sederhana: cukup untuk format yang kita hasilkan.
        val tagRegex = Regex("""<([A-Za-z_][A-Za-z0-9_.\-]*)([^>]*?)(/?)>|</([A-Za-z_][A-Za-z0-9_.\-]*)>""")
        val stack = mutableListOf<String>()
        val values = mutableListOf<Pair<String, String>>()
        var lastEnd = 0
        var pendingLeafPath: String? = null
        for (m in tagRegex.findAll(text)) {
            val between = text.substring(lastEnd, m.range.first)
            if (pendingLeafPath != null) {
                values.add(pendingLeafPath to unescapeXml(between.trim()))
                pendingLeafPath = null
            } else if (between.isNotBlank() && !between.contains("<!--")) {
                // Teks lepas di luar elemen daun = struktur diubah.
                val cleaned = between.replace(Regex("""<!--[\s\S]*?-->"""), "").trim()
                if (cleaned.isNotEmpty()) {
                    throw PsoException("Struktur PSO tidak boleh diubah: ada teks di luar elemen nilai. Hanya ubah nilai di dalam elemen.")
                }
            }
            lastEnd = m.range.last + 1
            val openName = m.groupValues[1]
            val closeName = m.groupValues[4]
            if (closeName.isNotEmpty()) {
                if (stack.isEmpty() || stack.last() != closeName) {
                    throw PsoException("XML tidak valid: tag penutup </$closeName> tidak cocok.")
                }
                stack.removeAt(stack.lastIndex)
            } else if (m.groupValues[3] == "/") {
                // Elemen kosong: penanda struktur/array kosong.
                val path = "/" + (stack + openName).joinToString("/")
                values.add(path to "\u0000EMPTY")
            } else {
                stack.add(openName)
                val path = "/" + stack.joinToString("/")
                // Daun bila elemen berikutnya adalah penutupnya; ditentukan
                // saat token berikutnya: tandai kandidat.
                pendingLeafPath = path
                // Bila ternyata ada elemen anak, kandidat dibatalkan di
                // iterasi berikutnya karena between kosong... tangani:
                // simpan posisi stack agar bisa dibedakan.
            }
            // Batalkan kandidat daun bila token ini membuka anak baru:
            // (ditangani dengan memeriksa between kosong di bawah)
            if (openName.isNotEmpty() && m.groupValues[3] != "/" && pendingLeafPath != null) {
                // kandidat baru saja diset untuk elemen ini sendiri
            }
        }
        if (stack.isNotEmpty()) throw PsoException("XML tidak valid: ada tag yang tidak ditutup.")
        // Saring: hanya nilai yang jalurnya cocok dengan daun dokumen,
        // berurutan. Kandidat elemen struktur menghasilkan between kosong
        // dan jalur yang bukan daun -> dibuang di sini, lalu urutan akhir
        // diverifikasi persis terhadap daftar daun.
        val leafPaths = doc.leaves.map { it.path }
        val filtered = mutableListOf<Pair<String, String>>()
        var li = 0
        for ((path, value) in values) {
            if (li < leafPaths.size && path == leafPaths[li]) {
                filtered.add(path to value)
                li++
            } else if (value == "\u0000EMPTY" || path in leafPaths) {
                throw PsoException("Struktur PSO tidak boleh diubah: urutan/jumlah elemen berubah. Hanya ubah nilai di dalam elemen.")
            }
            // selain itu: elemen struktur (between kosong), abaikan
        }
        if (filtered.size != doc.leaves.size) {
            throw PsoException("Struktur PSO tidak boleh diubah: jumlah nilai berubah (${filtered.size} dari ${doc.leaves.size}). Hanya ubah nilai di dalam elemen.")
        }
        return filtered.map { it.second }
    }


    private fun putU16(out: ByteArray, off: Int, v: Int) {
        out[off] = (v ushr 8).toByte()
        out[off + 1] = v.toByte()
    }

    private fun putU32(out: ByteArray, off: Int, v: Int) {
        out[off] = (v ushr 24).toByte()
        out[off + 1] = (v ushr 16).toByte()
        out[off + 2] = (v ushr 8).toByte()
        out[off + 3] = v.toByte()
    }

    private fun parseLongStrict(text: String, what: String): Long {
        val t = text.trim()
        return try {
            if (t.startsWith("0x", true) || t.startsWith("-0x", true)) {
                val neg = t.startsWith("-")
                val v = t.removePrefix("-").substring(2).toLong(16)
                if (neg) -v else v
            } else t.toLong()
        } catch (_: Throwable) {
            throw PsoException("Nilai tidak valid untuk $what: \"$text\".")
        }
    }

    private fun parseFloatStrict(text: String, what: String): Float {
        return try {
            text.trim().toFloat()
        } catch (_: Throwable) {
            throw PsoException("Nilai tidak valid untuk $what: \"$text\".")
        }
    }

    private fun checkRange(v: Long, min: Long, max: Long, what: String) {
        if (v < min || v > max) throw PsoException("Nilai $what di luar jangkauan ($min..$max): $v.")
    }

    /** Tambal satu daun pada salinan data PSIN. */
    private fun patchLeaf(out: ByteArray, leaf: Leaf, text: String, enums: Map<Int, List<Pair<Int, Int>>>) {
        val what = leaf.path.substringAfterLast('/')
        val off = leaf.offset
        when (leaf.type) {
            -1, -2 -> {
                if (text != "\u0000EMPTY") {
                    throw PsoException("Struktur PSO tidak boleh diubah pada $what.")
                }
            }
            0x00 -> {
                val v = when (text.trim().lowercase()) {
                    "true", "1" -> 1
                    "false", "0" -> 0
                    else -> throw PsoException("Nilai tidak valid untuk $what: \"$text\" (pakai true/false).")
                }
                out[off] = v.toByte()
            }
            0x01 -> { val v = parseLongStrict(text, what); checkRange(v, -128, 127, what); out[off] = v.toByte() }
            0x02 -> { val v = parseLongStrict(text, what); checkRange(v, 0, 255, what); out[off] = v.toByte() }
            0x03 -> { val v = parseLongStrict(text, what); checkRange(v, -32768, 32767, what); putU16(out, off, v.toInt()) }
            0x04, 0x1E -> { val v = parseLongStrict(text, what); checkRange(v, 0, 65535, what); putU16(out, off, v.toInt()) }
            0x05 -> { val v = parseLongStrict(text, what); checkRange(v, Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong(), what); putU32(out, off, v.toInt()) }
            0x06 -> { val v = parseLongStrict(text, what); checkRange(v, 0, 0xFFFFFFFFL, what); putU32(out, off, v.toInt()) }
            0x20 -> {
                val v = parseLongStrict(text, what)
                putU32(out, off, (v ushr 32).toInt())
                putU32(out, off + 4, v.toInt())
            }
            0x07 -> putU32(out, off, parseFloatStrict(text, what).toRawBits())
            0x08, 0x09, 0x14, 0x15, 0x0A -> {
                val parts = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                val need = if (leaf.type == 0x08) 2 else if (leaf.type == 0x0A) 4 else 3
                if (parts.size != need) {
                    throw PsoException("Nilai $what harus $need angka dipisah spasi: \"$text\".")
                }
                parts.forEachIndexed { i, p -> putU32(out, off + i * 4, parseFloatStrict(p, what).toRawBits()) }
            }
            0x0B -> patchString(out, leaf, text, what)
            0x0E -> {
                val t = text.trim()
                val byName = enums[leaf.refKey]?.firstOrNull { nameOf(it.first) == t || it.first == joaat(t) }?.second
                val v = byName?.toLong()
                    ?: if (t.startsWith("hash_", true)) parseLongStrict("0x" + t.substring(5), what)
                    else parseLongStrict(t, what)
                if (leaf.subtype == 0) {
                    checkRange(v, Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong(), what)
                    putU32(out, off, v.toInt())
                } else {
                    checkRange(v, 0, 255, what)
                    out[off] = v.toByte()
                }
            }
            0x0F -> {
                val v = parseLongStrict(text, what)
                when (leaf.capacity) {
                    4 -> { checkRange(v, 0, 0xFFFFFFFFL, what); putU32(out, off, v.toInt()) }
                    2 -> { checkRange(v, 0, 65535, what); putU16(out, off, v.toInt()) }
                    else -> { checkRange(v, 0, 255, what); out[off] = v.toByte() }
                }
            }
            else -> throw PsoException("Struktur PSO tidak dikenal: tipe member belum didukung.")
        }
    }

    private fun patchString(out: ByteArray, leaf: Leaf, text: String, what: String) {
        if (leaf.subtype == 7 || leaf.subtype == 8) {
            val t = text.trim()
            val v = when {
                t == "0" || t.isEmpty() -> 0
                t.startsWith("hash_", true) -> parseLongStrict("0x" + t.substring(5), what).toInt()
                t.startsWith("0x", true) -> parseLongStrict(t, what).toInt()
                else -> joaat(t)
            }
            putU32(out, leaf.offset, v)
            return
        }
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.any { it.toInt() == 0 }) throw PsoException("Nilai $what mengandung karakter tidak valid.")
        // Inline: kapasitas termasuk NUL penutup. Pointer: kapasitas =
        // panjang asli, tidak boleh lebih panjang agar tidak menimpa data lain.
        val maxLen = if (leaf.subtype == 0) leaf.capacity - 1 else leaf.capacity
        if (bytes.size > maxLen) {
            throw PsoException(
                "Nilai $what terlalu panjang: maksimal $maxLen karakter untuk file ini " +
                    "(struktur PSO tidak boleh diubah ukurannya)."
            )
        }
        if (leaf.capacity == 0) {
            if (bytes.isNotEmpty()) {
                throw PsoException("Nilai $what kosong di file asli dan tidak bisa diisi (struktur PSO tidak boleh diubah).")
            }
            return
        }
        // Tulis string lalu nol-kan sisa kapasitas lama.
        bytes.copyInto(out, leaf.offset)
        for (i in bytes.size until leaf.capacity) out[leaf.offset + i] = 0
        if (leaf.subtype == 0 && leaf.capacity > bytes.size) {
            out[leaf.offset + bytes.size] = 0
        }
    }

    /** Simpan tanpa perubahan dari teks dokumen sendiri (untuk verifikasi). */
    private fun applyEditsRaw(doc: Document): ByteArray {
        val values = extractLeafValues(doc, doc.text)
        val psoOriginal = doc.rsc7?.system ?: doc.original
        val parsed = parse(psoOriginal)
        val out = psoOriginal.copyOf()
        doc.leaves.forEachIndexed { i, leaf -> patchLeaf(out, leaf, values[i], parsed.enums) }
        return out
    }

    /**
     * Terapkan teks hasil edit ke dokumen: kembalikan byte file baru.
     * Tanpa perubahan nilai, hasilnya byte-identik dengan aslinya
     * (untuk RSC7: payload identik, kompresi ulang setara).
     */
    fun applyEdits(doc: Document, text: String): ByteArray {
        val values = extractLeafValues(doc, text)
        val psoOriginal = doc.rsc7?.system ?: doc.original
        val parsed = parse(psoOriginal)
        val out = psoOriginal.copyOf()
        // Offset daun mengindeks section PSIN yang sama dengan awal file
        // PSO (section data pertama), jadi tambal langsung di salinan.
        doc.leaves.forEachIndexed { i, leaf -> patchLeaf(out, leaf, values[i], parsed.enums) }
        // Verifikasi round-trip: hasil tambal harus bisa dibuka lagi dan
        // menghasilkan teks yang sama persis dengan yang diedit.
        val verify = open(out)
        if (verify.leaves.size != doc.leaves.size ||
            !applyEditsRaw(verify).contentEquals(out)
        ) {
            throw PsoException("Verifikasi PSO gagal: hasil simpan tidak stabil. File tidak diubah.")
        }
        val rsc7 = doc.rsc7 ?: return out
        // Bungkus ulang RSC7: header & flags sama, graphics sama,
        // system berukuran sama (edit in-place).
        require(out.size == rsc7.system.size) { "Ukuran segment PSO berubah." }
        val payload = ByteArrayOutputStream()
        payload.write(out)
        payload.write(rsc7.graphics)
        val header = ByteArray(16)
        fun putLe(off: Int, v: Int) {
            header[off] = v.toByte()
            header[off + 1] = (v ushr 8).toByte()
            header[off + 2] = (v ushr 16).toByte()
            header[off + 3] = (v ushr 24).toByte()
        }
        putLe(0, Rsc7.MAGIC)
        putLe(4, rsc7.version)
        putLe(8, rsc7.systemFlags)
        putLe(12, rsc7.graphicsFlags)
        val result = ByteArrayOutputStream()
        result.write(header)
        result.write(Rsc7.deflateRaw(payload.toByteArray()))
        return result.toByteArray()
    }
}
