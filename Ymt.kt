package com.example.rpfeditor

/**
 * Pembaca/editor .ymt ped (CPedVariationInfo, meta RSC7).
 *
 * Isi .ymt yang sebenarnya: daftar komponen (head, berd, hair,
 * uppr, lowr, hand, feet, teef, accs, task, decl, jbib), tiap
 * komponen berisi daftar drawable (mis. uppr_000, uppr_001) dan
 * tiap drawable berisi daftar tekstur (huruf a, b, c...), plus
 * prop (helm p_head, kacamata p_eyes, jam p_lwrist, dst) dan
 * aSelectionSets (outfit tersimpan, bila ada).
 *
 * Outfit bawaan yang ditampilkan Editor 3D: selection set
 * pertama bila .ymt memilikinya dan strukturnya terbaca, kalau
 * tidak drawable pertama + tekstur pertama tiap komponen
 * (begitu ped tampil saat baru dimuat game).
 *
 * Simpan hanya mengubah byte di tempat (ukuran/struktur sama):
 * - bila selection set terbaca, drawable/tekstur pilihan
 *   ditulis ke selection set pertama;
 * - bila tidak ada, bobot distribution tekstur pilihan dibuat
 *   255 dan tekstur lain pada drawable yang sama dibuat 0,
 *   supaya tekstur pilihan yang dipakai saat outfit acak
 *   dipilih game. Pilihan drawable sendiri tidak tersimpan di
 *   .ymt tanpa selection set (game memilihnya dari luar .ymt),
 *   jadi jangan mengklaim sebaliknya ke pengguna.
 */
internal class YmtFile private constructor(
    private val version: Int,
    private val systemFlags: Int,
    private val graphicsFlags: Int,
    private val system: ByteArray,
    private val graphics: ByteArray,
    val components: List<Component>,
    val props: List<Prop>,
    val selectionSetCount: Int,
    private val selection: Selection?
) {
    class Drawable(
        val index: Int,
        val propMask: Int,
        val alternatives: Int,
        val textureCount: Int,
        internal val texOffsets: List<Int>
    ) {
        /** Akhiran nama file drawable: _u universal, _r raced, _m. */
        val suffix: String
            get() = when ((propMask ushr 4) and 3) {
                1 -> "r"
                2, 3 -> "m"
                else -> "u"
            }
    }

    class Component(
        val slot: Int,
        val name: String,
        val drawables: List<Drawable>
    )

    class Prop(
        val anchor: Int,
        val anchorName: String,
        val propId: Int,
        val textureCount: Int,
        internal val texOffsets: List<Int>
    ) {
        /** Kunci yang sama dengan komponen ped di Editor 3D. */
        val key: String get() = "p" + anchorName
    }

    /** Satu pilihan outfit: drawable + tekstur per kunci bagian. */
    data class Choice(val drawable: Int, val texture: Int)

    private class Selection(
        val choices: Map<String, Choice>,
        // Offset byte drawableId/textureId per kunci bagian,
        // untuk ditulis kembali saat simpan.
        val drawableOffsets: Map<String, Int>,
        val textureOffsets: Map<String, Int>
    )

    val hasSelectionSet: Boolean get() = selection != null

    /** Outfit bawaan menurut .ymt ini. */
    fun initialChoices(): Map<String, Choice> {
        val out = LinkedHashMap<String, Choice>()
        for (c in components) {
            if (c.drawables.isNotEmpty()) {
                out[c.name] = Choice(0, 0)
            }
        }
        // Prop bawaan: prop pertama tiap anchor ditampilkan
        // (helm/kacamata/jam terlihat di pratinjau).
        val seenAnchors = mutableSetOf<Int>()
        for (p in props) {
            if (seenAnchors.add(p.anchor)) {
                out[p.key] = Choice(p.propId, 0)
            }
        }
        selection?.choices?.let { out.putAll(it) }
        return out
    }

    /**
     * Tulis pilihan outfit ke salinan .ymt dan kembalikan byte
     * file barunya. Struktur/ukuran segment tidak berubah.
     */
    fun buildWithChoices(choices: Map<String, Choice>): ByteArray {
        val sys = system.copyOf()
        val sel = selection
        if (sel != null) {
            for ((key, choice) in choices) {
                sel.drawableOffsets[key]?.let { off ->
                    sys[off] = choice.drawable.toByte()
                }
                sel.textureOffsets[key]?.let { off ->
                    sys[off] = choice.texture.toByte()
                }
            }
        } else {
            // Tanpa selection set: atur bobot distribution
            // tekstur (byte ke-2 tiap CPVTextureData komponen).
            for (c in components) {
                val choice = choices[c.name] ?: continue
                val drawable = c.drawables
                    .getOrNull(choice.drawable) ?: continue
                drawable.texOffsets.forEachIndexed { i, off ->
                    if (off + 1 < sys.size) {
                        sys[off + 1] =
                            if (i == choice.texture) 255.toByte()
                            else 0
                    }
                }
            }
        }
        val header = ByteArray(16)
        val w = BinWriter(header)
        w.u32(0, Rsc7.MAGIC)
        w.u32(4, version)
        w.u32(8, systemFlags)
        w.u32(12, graphicsFlags)
        val payload = ByteArray(sys.size + graphics.size)
        sys.copyInto(payload)
        graphics.copyInto(payload, sys.size)
        return header + Rsc7.deflateRaw(payload)
    }

    /**
     * v1.0.26 permintaan Yudha: buka/edit/simpan .ymt
     * seperti XML teks. Isi .ymt ditampilkan sebagai XML
     * (CPedVariationInfo) di editor XML yang sama dengan
     * .xml/.meta. Yang boleh diubah hanya NILAI outfit di
     * <outfit> (drawable + texture tiap bagian); daftar
     * komponen/drawable/prop di bawahnya keterangan isi
     * file aslinya dan jumlahnya tidak boleh berubah,
     * karena struktur biner .ymt ukurannya tetap.
     */
    fun toXmlText(): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<!-- File .ymt ped (CPedVariationInfo). ")
        sb.append("Ubah hanya nilai drawable/texture di ")
        sb.append("<outfit>. selectionSetCount, ")
        sb.append("<components>, dan <props> hanya ")
        sb.append("keterangan isi file: mengubahnya ")
        sb.append("ditolak saat Simpan (tidak diam-diam ")
        sb.append("kembali seperti semula), karena jumlah ")
        sb.append("selection set tidak bisa ditambah hanya ")
        sb.append("dengan mengubah angkanya. Jangan ")
        sb.append("tambah/hapus elemen komponen, drawable, ")
        sb.append("atau prop. ")
        if (selection == null) {
            sb.append(".ymt ini tidak punya selection ")
            sb.append("set outfit, jadi yang tersimpan ")
            sb.append("sebagai utama hanya pilihan texture; ")
            sb.append("pilihan drawable dipilih game dari ")
            sb.append("luar .ymt. ")
        }
        sb.append("-->\n")
        sb.append("<CPedVariationInfo>\n")
        sb.append("  <selectionSetCount value=\"")
            .append(selectionSetCount).append("\" />\n")
        sb.append("  <outfit>\n")
        for ((key, choice) in initialChoices()) {
            sb.append("    <part name=\"").append(key)
                .append("\" drawable=\"")
                .append(choice.drawable)
                .append("\" texture=\"")
                .append(choice.texture)
                .append("\" />\n")
        }
        sb.append("  </outfit>\n")
        sb.append("  <components>\n")
        for (c in components) {
            sb.append("    <component name=\"")
                .append(c.name).append("\" slot=\"")
                .append(c.slot).append("\" drawableCount=\"")
                .append(c.drawables.size).append("\">\n")
            for (d in c.drawables) {
                val num = d.index.toString()
                    .padStart(3, '0')
                sb.append("      <drawable index=\"")
                    .append(d.index).append("\" name=\"")
                    .append(c.name).append('_').append(num)
                    .append('_').append(d.suffix)
                    .append("\" textureCount=\"")
                    .append(d.textureCount)
                    .append("\" propMask=\"")
                    .append(d.propMask)
                    .append("\" alternatives=\"")
                    .append(d.alternatives)
                    .append("\" />\n")
            }
            sb.append("    </component>\n")
        }
        sb.append("  </components>\n")
        sb.append("  <props>\n")
        for (prop in props) {
            val num = prop.propId.toString()
                .padStart(3, '0')
            sb.append("    <prop name=\"p_")
                .append(prop.anchorName)
                .append("\" anchor=\"").append(prop.anchor)
                .append("\" propId=\"").append(prop.propId)
                .append("\" file=\"p_")
                .append(prop.anchorName).append('_')
                .append(num).append(".ydd\" textureCount=\"")
                .append(prop.textureCount)
                .append("\" />\n")
        }
        sb.append("  </props>\n")
        sb.append("</CPedVariationInfo>\n")
        return sb.toString()
    }

    /**
     * Simpan teks XML hasil edit kembali menjadi byte
     * .ymt. Hanya nilai <part> di <outfit> yang dibaca;
     * nama bagian harus dikenal dan nomor drawable/
     * texture harus ada di file aslinya, kalau tidak
     * ditolak dengan pesan jelas dan file tidak diubah.
     *
     * v1.0.28 laporan Yudha (video): selectionSetCount
     * diubah 0 -> 1, Simpan berhasil, tetapi dibuka lagi
     * kembali 0 karena nilai di luar <outfit> diam-diam
     * diabaikan. Sekarang perubahan apa pun di luar nilai
     * drawable/texture <part> (selectionSetCount,
     * <components>, <props>, baris part yang hilang)
     * ditolak dengan pesan jelas dan file tidak diubah,
     * bukan disimpan seolah berhasil lalu tidak berubah.
     */
    fun buildFromXmlText(text: String): ByteArray {
        fun attrsOf(tag: String): Map<String, String> =
            Regex("([A-Za-z]+)=\"([^\"]*)\"")
                .findAll(tag)
                .associate { it.groupValues[1] to it.groupValues[2] }
        fun tagsOf(name: String): List<Map<String, String>> =
            Regex("<$name\\s[^>]*?/?>")
                .findAll(text)
                .map { attrsOf(it.value) }
                .toList()
        fun infoOnlyError(what: String): Nothing =
            throw IllegalArgumentException(
                "$what hanya keterangan isi file .ymt, " +
                    "tidak bisa diubah dari XML ini dan " +
                    "belum disimpan. Ubah hanya nilai " +
                    "drawable/texture pada baris <part> " +
                    "di <outfit>, lalu Simpan lagi."
            )
        val selTags = tagsOf("selectionSetCount")
        if (selTags.size != 1 ||
            selTags[0]["value"] != selectionSetCount.toString()
        ) {
            infoOnlyError(
                "selectionSetCount (di file ini " +
                    "$selectionSetCount)"
            )
        }
        val expectedComponents = components.map {
            mapOf(
                "name" to it.name,
                "slot" to it.slot.toString(),
                "drawableCount" to it.drawables.size.toString()
            )
        }
        if (tagsOf("component") != expectedComponents) {
            infoOnlyError("Daftar <components>")
        }
        val expectedDrawables = components.flatMap { c ->
            c.drawables.map { d ->
                mapOf(
                    "index" to d.index.toString(),
                    "name" to c.name + "_" +
                        d.index.toString().padStart(3, '0') +
                        "_" + d.suffix,
                    "textureCount" to d.textureCount.toString(),
                    "propMask" to d.propMask.toString(),
                    "alternatives" to d.alternatives.toString()
                )
            }
        }
        if (tagsOf("drawable") != expectedDrawables) {
            infoOnlyError("Daftar <drawable> di <components>")
        }
        val expectedProps = props.map { prop ->
            mapOf(
                "name" to "p_" + prop.anchorName,
                "anchor" to prop.anchor.toString(),
                "propId" to prop.propId.toString(),
                "file" to "p_" + prop.anchorName + "_" +
                    prop.propId.toString().padStart(3, '0') +
                    ".ydd",
                "textureCount" to prop.textureCount.toString()
            )
        }
        if (tagsOf("prop") != expectedProps) {
            infoOnlyError("Daftar <props>")
        }
        val partRe = Regex(
            "<part\\s+name=\"([A-Za-z0-9_]+)\"\\s+" +
                "drawable=\"(-?\\d+)\"\\s+" +
                "texture=\"(-?\\d+)\"\\s*/>"
        )
        val found = partRe.findAll(text).toList()
        require(found.isNotEmpty()) {
            "Tidak ada baris <part ... /> di <outfit>. " +
                "Jangan hapus baris part-nya, ubah nilai " +
                "drawable/texture saja."
        }
        require(
            Regex("<part\\s").findAll(text).count() ==
                found.size
        ) {
            "Ada baris <part> yang formatnya berubah " +
                "sehingga tidak terbaca dan belum " +
                "disimpan. Bentuknya harus <part " +
                "name=\"...\" drawable=\"0\" " +
                "texture=\"0\" />, ubah angkanya saja."
        }
        val choices = LinkedHashMap(initialChoices())
        val seen = mutableSetOf<String>()
        for (m in found) {
            val key = m.groupValues[1]
            val drawable = m.groupValues[2].toInt()
            val texture = m.groupValues[3].toInt()
            require(seen.add(key)) {
                "Baris part \"$key\" dobel di <outfit>."
            }
            val comp = components.firstOrNull {
                it.name == key
            }
            if (comp != null) {
                require(drawable in comp.drawables.indices) {
                    "Part \"$key\": drawable $drawable " +
                        "tidak ada, pilihan 0 sampai " +
                        "${comp.drawables.size - 1}."
                }
                val texCount =
                    comp.drawables[drawable].textureCount
                require(texture in 0 until maxOf(1, texCount)) {
                    "Part \"$key\": texture $texture " +
                        "tidak ada, pilihan 0 sampai " +
                        "${maxOf(1, texCount) - 1}."
                }
            } else {
                val prop = props.firstOrNull {
                    it.key == key && it.propId == drawable
                } ?: throw IllegalArgumentException(
                    "Part \"$key\" drawable $drawable " +
                        "tidak ada di .ymt ini."
                )
                require(
                    texture in 0 until maxOf(
                        1, prop.textureCount
                    )
                ) {
                    "Part \"$key\": texture $texture " +
                        "tidak ada, pilihan 0 sampai " +
                        "${maxOf(1, prop.textureCount) - 1}."
                }
            }
            choices[key] = Choice(drawable, texture)
        }
        val missing = initialChoices().keys - seen
        require(missing.isEmpty()) {
            "Baris part ${missing.joinToString(", ")} " +
                "hilang dari <outfit> dan belum disimpan. " +
                "Jangan hapus baris part, ubah nilai " +
                "drawable/texture saja."
        }
        val bytes = buildWithChoices(choices)
        val check = parse(bytes)
        require(
            check.components.size == components.size &&
                check.props.size == props.size
        ) { "Verifikasi .ymt hasil XML gagal." }
        return bytes
    }

    companion object {
        val COMPONENT_NAMES = listOf(
            "head", "berd", "hair", "uppr", "lowr", "hand",
            "feet", "teef", "accs", "task", "decl", "jbib"
        )
        val ANCHOR_NAMES = listOf(
            "head", "eyes", "ears", "mouth", "lhand", "rhand",
            "lwrist", "rwrist", "hip", "lfoot", "rfoot"
        )
        private const val ROOT_HASH = 0x16760659

        fun isPedYmt(bytes: ByteArray): Boolean = try {
            parse(bytes); true
        } catch (_: Throwable) {
            false
        }

        fun parse(bytes: ByteArray): YmtFile {
            val parts = Rsc7.parse(bytes)
            val sys = parts.system
            require(sys.size >= 112) { "Segment .ymt terlalu kecil." }
            fun u16(o: Int): Int {
                require(o in 0..sys.size - 2) { "Offset .ymt di luar file." }
                return (sys[o].toInt() and 0xFF) or
                    ((sys[o + 1].toInt() and 0xFF) shl 8)
            }
            fun u32(o: Int): Int {
                require(o in 0..sys.size - 4) { "Offset .ymt di luar file." }
                return u16(o) or (u16(o + 2) shl 16)
            }
            fun u64(o: Int): Long =
                (u32(o).toLong() and 0xFFFFFFFFL) or
                    (u32(o + 4).toLong() shl 32)
            fun u8(o: Int): Int {
                require(o in sys.indices) { "Offset .ymt di luar file." }
                return sys[o].toInt() and 0xFF
            }

            // Tabel blok meta: pointer di header+48, jumlah di +76.
            val tablePtr = u64(48)
            val blockCount = u16(76)
            require(blockCount in 1..4096) {
                "Bukan .ymt ped (tabel blok meta tidak wajar)."
            }
            val tableOff = (tablePtr and 0xFFFFFFFL).toInt()
            data class Block(val hash: Int, val length: Int, val off: Int)
            val blocks = (0 until blockCount).map { i ->
                val o = tableOff + i * 16
                Block(
                    u32(o), u32(o + 4),
                    (u64(o + 8) and 0xFFFFFFFL).toInt()
                )
            }
            // Pointer meta: 12 bit bawah = nomor blok (1-based),
            // bit berikutnya = offset di dalam blok.
            fun deref(v: Long): Pair<Int, Int>? {
                val id = (v and 0xFFF).toInt()
                if (id == 0 || id > blocks.size) return null
                val off = ((v ushr 12) and 0xFFFFF).toInt()
                val block = blocks[id - 1]
                if (off > block.length) return null
                return block.off + off to block.length - off
            }
            fun arrayAt(rootOff: Int, fieldOff: Int): Pair<Int, Int>? {
                val target = deref(u64(rootOff + fieldOff))
                    ?: return null
                val count = u16(rootOff + fieldOff + 8)
                return target.first to count
            }

            val rootBlock = blocks.firstOrNull { it.hash == ROOT_HASH }
                ?: throw IllegalArgumentException(
                    "Bukan .ymt ped (CPedVariationInfo tidak ditemukan)."
                )
            require(rootBlock.length >= 112) {
                "Blok CPedVariationInfo terlalu kecil."
            }
            val root = rootBlock.off
            val availComp = (0 until 12).map { u8(root + 4 + it) }

            // aComponentData3 di root+16, item 24 byte:
            // numAvailTex u8, aDrawblData3 array di +8.
            val compArray = arrayAt(root, 16)
            val compData = mutableListOf<List<Drawable>>()
            if (compArray != null) {
                val (base, count) = compArray
                require(count in 0..64) { "Jumlah komponen .ymt tidak wajar." }
                for (i in 0 until count) {
                    val o = base + i * 24
                    val drawArray = arrayAt(o, 8)
                    val drawables = mutableListOf<Drawable>()
                    if (drawArray != null) {
                        val (dBase, dCount) = drawArray
                        require(dCount in 0..512) {
                            "Jumlah drawable .ymt tidak wajar."
                        }
                        for (j in 0 until dCount) {
                            // CPVDrawblData 48 byte: propMask u8,
                            // numAlternatives u8, aTexData di +8.
                            // Item CPVTextureData hanya 3 byte
                            // (texId, distribution, padding),
                            // alokasinya di-align 16 byte.
                            val d = dBase + j * 48
                            val texArray = arrayAt(d, 8)
                            val texOffsets = mutableListOf<Int>()
                            if (texArray != null) {
                                val (tBase, tCount) = texArray
                                require(tCount in 0..64) {
                                    "Jumlah tekstur .ymt tidak wajar."
                                }
                                for (k in 0 until tCount) {
                                    texOffsets.add(tBase + k * 3)
                                }
                            }
                            drawables.add(
                                Drawable(
                                    j, u8(d), u8(d + 1),
                                    texOffsets.size, texOffsets
                                )
                            )
                        }
                    }
                    compData.add(drawables)
                }
            }
            val components = mutableListOf<Component>()
            for (slot in 0 until 12) {
                val idx = availComp[slot]
                if (idx == 255) continue
                val drawables = compData.getOrNull(idx) ?: continue
                components.add(
                    Component(slot, COMPONENT_NAMES[slot], drawables)
                )
            }
            require(components.isNotEmpty()) {
                "Bukan .ymt ped (tidak ada komponen pakaian)."
            }

            // propInfo di root+64: numAvailProps u32, lalu
            // aPropMetaData array di +72 (item 56 byte, texData
            // array di +24) dan aAnchors array di +88 (item 24
            // byte: props array, lalu anchor enum). Urutan prop
            // di aPropMetaData mengikuti urutan aAnchors, jadi
            // anchor/propId diambil dari aAnchors (terbukti di
            // sampel Vito: head 2, eyes 2, lwrist 1), bukan
            // menebak byte ekor metadata.
            val propTexOffsets = mutableListOf<List<Int>>()
            val propArray = arrayAt(root, 72)
            if (propArray != null) {
                val (base, count) = propArray
                if (count in 1..512) {
                    for (i in 0 until count) {
                        val o = base + i * 56
                        if (o + 56 > sys.size) break
                        val texArray = arrayAt(o, 24)
                        val texOffsets = mutableListOf<Int>()
                        if (texArray != null) {
                            val (tBase, tCount) = texArray
                            if (tCount in 0..64) {
                                for (k in 0 until tCount) {
                                    // CPedPropTexData 12 byte:
                                    // inclusions, exclusions,
                                    // texId, inclusionId,
                                    // exclusionId, distribution.
                                    texOffsets.add(tBase + k * 12)
                                }
                            }
                        }
                        propTexOffsets.add(texOffsets)
                    }
                }
            }
            val props = mutableListOf<Prop>()
            val anchorArray = arrayAt(root, 88)
            if (anchorArray != null) {
                val (base, count) = anchorArray
                if (count in 1..16) {
                    var propIndex = 0
                    for (i in 0 until count) {
                        val o = base + i * 24
                        if (o + 24 > sys.size) break
                        val anchor = u32(o + 16)
                        val texCounts = arrayAt(o, 0)
                        if (anchor !in ANCHOR_NAMES.indices ||
                            texCounts == null
                        ) continue
                        val (tBase, tCount) = texCounts
                        if (tCount !in 1..128) continue
                        for (j in 0 until tCount) {
                            val texCount =
                                if (tBase + j < sys.size) {
                                    u8(tBase + j)
                                } else 0
                            val offsets = propTexOffsets
                                .getOrNull(propIndex)
                                ?: emptyList()
                            props.add(
                                Prop(
                                    anchor, ANCHOR_NAMES[anchor],
                                    j,
                                    if (offsets.isNotEmpty()) {
                                        offsets.size
                                    } else texCount,
                                    offsets
                                )
                            )
                            propIndex++
                        }
                    }
                }
            }

            // aSelectionSets di root+32.
            val selArray = arrayAt(root, 32)
            val selCount = selArray?.second ?: 0
            val selection = if (selArray != null && selCount > 0) {
                parseSelection(
                    sys, selArray.first, components, props,
                    ::u8, ::u16, ::u64, ::deref
                )
            } else null

            return YmtFile(
                parts.version, parts.systemFlags,
                parts.graphicsFlags, sys, parts.graphics,
                components, props, selCount, selection
            )
        }

        /**
         * Baca selection set pertama. Tata letak CPedSelectionSet
         * yang dikenal: compMask u32, texMask u32, nama (pointer
         * string), components array, props array; item komponen
         * 4 byte (pedCompType, drawableId, textureId, paletteId)
         * dan item prop 4 byte (anchorId, propId, textureId, _).
         * Hasil hanya diterima bila semua nilai masuk akal
         * terhadap daftar komponen/prop .ymt ini; bila tidak,
         * kembalikan null supaya outfit bawaan memakai
         * drawable/tekstur pertama dan simpan memakai
         * distribution, bukan menulis byte yang salah.
         */
        private fun parseSelection(
            sys: ByteArray,
            base: Int,
            components: List<Component>,
            props: List<Prop>,
            u8: (Int) -> Int,
            u16: (Int) -> Int,
            u64: (Int) -> Long,
            deref: (Long) -> Pair<Int, Int>?
        ): Selection? {
            // Coba beberapa awal array components yang mungkin:
            // sesudah compMask+texMask+nama (16), atau tanpa
            // nama (8), atau dengan padding (24/32).
            for (compField in listOf(16, 8, 24, 32)) {
                try {
                    val target = deref(u64(base + compField))
                        ?: continue
                    val count = u16(base + compField + 8)
                    if (count !in 1..12) continue
                    val choices = LinkedHashMap<String, Choice>()
                    val dOff = mutableMapOf<String, Int>()
                    val tOff = mutableMapOf<String, Int>()
                    var valid = true
                    for (i in 0 until count) {
                        val o = target.first + i * 4
                        if (o + 4 > sys.size) { valid = false; break }
                        val slot = u8(o)
                        val drawable = u8(o + 1)
                        val texture = u8(o + 2)
                        val comp = components
                            .firstOrNull { it.slot == slot }
                        if (comp == null ||
                            drawable >= comp.drawables.size ||
                            texture > 63
                        ) { valid = false; break }
                        choices[comp.name] = Choice(drawable, texture)
                        dOff[comp.name] = o + 1
                        tOff[comp.name] = o + 2
                    }
                    if (!valid || choices.isEmpty()) continue
                    // Array props tepat sesudah array components.
                    val propField = compField + 16
                    val pTarget = deref(u64(base + propField))
                    val pCount = u16(base + propField + 8)
                    if (pTarget != null && pCount in 1..16) {
                        for (i in 0 until pCount) {
                            val o = pTarget.first + i * 4
                            if (o + 4 > sys.size) break
                            val anchor = u8(o)
                            val propId = u8(o + 1)
                            val texture = u8(o + 2)
                            if (anchor !in ANCHOR_NAMES.indices ||
                                texture > 63
                            ) continue
                            val key = "p" + ANCHOR_NAMES[anchor]
                            choices[key] = Choice(propId, texture)
                            dOff[key] = o + 1
                            tOff[key] = o + 2
                        }
                    }
                    return Selection(choices, dOff, tOff)
                } catch (_: Throwable) {
                    continue
                }
            }
            return null
        }
    }
}
