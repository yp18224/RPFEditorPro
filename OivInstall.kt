package com.example.rpfeditor

/**
 * v1.0.49: logika murni paket .oiv (OpenIV package).
 * Membaca assembly.xml, memetakan folder PC x64 menjadi
 * android, dan menandai penghapusan berbahaya yang harus
 * dilewati demi keamanan port. Tanpa Android API supaya
 * bisa diuji offline.
 */
object OivInstall {

    enum class Kind { ADD, DELETE }

    /**
     * v1.0.64: kebutuhan ruang bebas yang realistis.
     * Arsip dikerjakan satu per satu dan temp rebuild-nya
     * dihapus sebelum arsip berikutnya, jadi kebutuhan
     * bukan jumlah semua arsip. Yang menetap hanya salinan
     * mods baru dan backup (bila ON; salinan mods yang baru
     * dibuat tidak perlu dibackup karena file asli utuh).
     * Puncak = menetap kumulatif + temp arsip terbesar
     * yang sedang dikerjakan pada tahap itu.
     */
    data class SpaceTarget(
        val name: String, val size: Long,
        val needsModsCopy: Boolean
    )
    data class SpaceNeed(val bytes: Long, val archive: String?)

    fun spaceNeed(
        targets: List<SpaceTarget>, backupOn: Boolean,
        loosePermanent: Long = 0L, extraTemp: Long = 0L,
        extraTempName: String? = null
    ): SpaceNeed {
        var permanent = loosePermanent
        var peak = permanent
        var peakName: String? = null
        for (t in targets) {
            if (t.needsModsCopy) permanent += t.size
            else if (backupOn) permanent += t.size
            val need = permanent + t.size
            if (need > peak) { peak = need; peakName = t.name }
        }
        if (extraTemp > 0 && permanent + extraTemp > peak) {
            peak = permanent + extraTemp
            peakName = extraTempName
        }
        return SpaceNeed(peak, peakName)
    }


    data class Action(
        val kind: Kind,
        /** Nama file sumber di dalam paket .oiv (untuk ADD). */
        val source: String,
        /** Arsip tujuan relatif folder game, mis. update/update.rpf. */
        val archivePath: String,
        /** Path di dalam arsip persis seperti tertulis di .oiv. */
        val innerRaw: String,
        /** Path di dalam arsip sesudah x64 -> android. */
        val innerPath: String,
        /** Alasan dilewati; null = dijalankan. */
        val skipReason: String? = null,
        /**
         * v1.0.58: rantai arsip bersarang di dalam archivePath,
         * mis. [levels/gta5/interiors/v_int_44.rpf] untuk
         * perintah di dalam <archive> bersarang. Kosong =
         * langsung di arsip luar. Sudah x64 -> android dan
         * nama arsip x64<huruf>.rpf -> android<huruf>.rpf.
         */
        val nestedChain: List<String> = emptyList()
    ) {
        /** Tujuan bersarang untuk ditampilkan, null bila tidak. */
        val nestedPath: String? get() =
            nestedChain.takeIf { it.isNotEmpty() }
                ?.joinToString(" → ")
        val fileName: String get() =
            innerPath.substringAfterLast('/').ifEmpty { source }
        val innerFolder: String get() =
            innerPath.substringBeforeLast('/', "")
        /**
         * v1.0.53 koreksi Yudha: add-on dlcpacks dipasang
         * sebagai file lepas di folder mods, BUKAN di dalam
         * update.rpf. Path lepas relatif folder game, mis.
         * update/android/dlcpacks/rmodsian/dlc.rpf; null = di
         * dalam arsip seperti biasa.
         */
        val loosePath: String? get() =
            if (nestedChain.isNotEmpty()) null
            else loosePathOf(archivePath, innerPath)
        /**
         * v1.0.57: arsip tujuan sesudah nama PC x64<huruf>.rpf
         * dipetakan ke nama port android<huruf>.rpf.
         */
        val mappedArchivePath: String get() =
            mapArchivePath(archivePath)
    }

    data class Plan(
        val modName: String,
        val actions: List<Action>,
        /** Nama DLC yang butuh baris dlclist.xml (v1.0.53). */
        val dlcNames: List<String> = emptyList()
    ) {
        val runnable: List<Action> get() =
            actions.filter { it.skipReason == null }
        val skipped: List<Action> get() =
            actions.filter { it.skipReason != null }
    }

    /** Normalisasi path Windows/PC menjadi path '/'. */
    fun normalize(path: String): String =
        path.replace('\\', '/').trim().trim('/')
            .replace(Regex("/+"), "/")

    /**
     * v1.0.57 koreksi dari screenshot Yudha (.oiv Michael
     * House Retextured): perintah PC menargetkan arsip
     * x64h.rpf, tetapi port Android memakai nama
     * androida.rpf..androidf.rpf dst. Nama arsip
     * x64<huruf>.rpf dipetakan ke android<huruf>.rpf
     * (x64h.rpf -> androidh.rpf), dan x64.rpf -> android.rpf.
     * Nama lain tidak diubah.
     */
    fun mapArchiveName(name: String): String {
        val m = Regex("""^x64([a-z])?\.rpf$""",
            RegexOption.IGNORE_CASE).matchEntire(name.trim())
            ?: return name
        return "android" + (m.groupValues[1].lowercase()) + ".rpf"
    }

    /** mapArchiveName untuk path arsip lengkap. */
    fun mapArchivePath(path: String): String {
        val p = normalize(path)
        if (p.isEmpty()) return p
        // v1.0.63: folder x64 di tengah path arsip juga menjadi
        // android, mis. update/x64/dlcpacks/mpheist/dlc.rpf ->
        // update/android/dlcpacks/mpheist/dlc.rpf, supaya target
        // mods dan pencarian arsip asli menunjuk tempat port.
        val parts = p.split('/').map {
            if (it.equals("x64", true)) "android" else it
        }.toMutableList()
        parts[parts.lastIndex] = mapArchiveName(parts.last())
        return parts.joinToString("/")
    }

    /** Keterangan pemetaan, null bila nama tidak berubah. */
    fun archiveMapNote(path: String): String? {
        val original = normalize(path).substringAfterLast('/')
        val mapped = mapArchiveName(original)
        if (mapped.equals(original, true)) return null
        return "$original di port ini namanya $mapped"
    }

    /** Folder PC x64 di awal path menjadi android (port). */
    fun mapInner(path: String): String {
        val p = normalize(path)
        return when {
            p.equals("x64", true) -> "android"
            p.startsWith("x64/", true) ->
                "android/" + p.substring(4)
            else -> p
        }
    }

    /**
     * Penghapusan berbahaya: file .rpf di folder cdimages
     * dibutuhkan port (contoh scaleform_generic.rpf yang
     * hilang membuat game crash fatal). Penghapusan seperti
     * itu selalu dilewati.
     */
    fun dangerousDelete(innerPath: String): String? {
        val p = innerPath.lowercase()
        if (p.endsWith(".rpf") &&
            (p.contains("/cdimages/") || p.startsWith("cdimages/"))
        ) {
            return "file ini dibutuhkan game"
        }
        return null
    }

    private fun attr(tag: String, name: String): String? =
        Regex("""$name\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
            .find(tag)?.groupValues?.get(1)

    private fun unescapeXml(s: String): String = s
        .replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&apos;", "'")
        .replace("&amp;", "&")

    /**
     * Parse assembly.xml paket .oiv. Mendukung bentuk umum:
     * <archive path="update/update.rpf">
     *   <add source="content.xml">\content.xml</add>
     *   <delete>x64\data\...\file.rpf</delete>
     * </archive>
     * dan <add> di luar archive dengan atribut archive/path.
     */
    fun parseAssembly(xml: String): Plan {
        val modName = Regex(
            """<name>\s*([^<]+?)\s*</name>""",
            RegexOption.IGNORE_CASE
        ).find(xml)?.groupValues?.get(1)?.let { unescapeXml(it) }
            ?: "Mod .oiv"
        val actions = mutableListOf<Action>()
        // v1.0.58 koreksi dari .oiv Michael House Retextured:
        // <archive> bisa bersarang di dalam <archive> lain,
        // mis. x64h.rpf > levels/gta5/interiors/v_int_44.rpf
        // > add .ytd. Regex blok lama berhenti di </archive>
        // pertama (penutup arsip bersarang) sehingga perintah
        // terbaca menargetkan arsip luar dan tekstur dipasang
        // di tingkat yang salah. Sekarang token dibaca berurutan
        // dengan tumpukan arsip: tingkat pertama arsip tujuan,
        // tingkat berikutnya rantai arsip bersarang.
        val tokenRe = Regex(
            """<archive\b([^>]*?)(/?)>|</archive\s*>""" +
            """|<add\b([^>]*)>(.*?)</add\s*>""" +
            """|<delete\b[^>]*>(.*?)</delete\s*>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val stack = mutableListOf<String>()
        fun mappedNested(raw: String): String =
            mapArchivePath(mapInner(raw))
        for (m in tokenRe.findAll(xml)) {
            val token = m.value
            when {
                token.startsWith("</archive", true) -> {
                    if (stack.isNotEmpty()) {
                        stack.removeAt(stack.lastIndex)
                    }
                }
                token.startsWith("<archive", true) -> {
                    val path = normalize(unescapeXml(
                        attr(m.groupValues[1], "path") ?: ""))
                    if (m.groupValues[2] != "/") stack.add(path)
                }
                token.startsWith("<add", true) -> {
                    val source = normalize(unescapeXml(
                        attr(m.groupValues[3], "source") ?: ""))
                    val innerRaw = unescapeXml(m.groupValues[4]).trim()
                    if (source.isEmpty() || innerRaw.isEmpty()) continue
                    val arch = stack.firstOrNull()?.ifEmpty { null }
                        ?: normalize(unescapeXml(
                            attr(m.groupValues[3], "archive")
                                ?: "update/update.rpf"))
                    actions.add(Action(
                        Kind.ADD, source, arch,
                        normalize(innerRaw), mapInner(innerRaw),
                        nestedChain = stack.drop(1)
                            .map { mappedNested(it) }
                    ))
                }
                token.startsWith("<delete", true) -> {
                    val innerRaw = unescapeXml(m.groupValues[5]).trim()
                    if (innerRaw.isEmpty()) continue
                    val arch = stack.firstOrNull()?.ifEmpty { null }
                        ?: "update/update.rpf"
                    val inner = mapInner(innerRaw)
                    actions.add(Action(
                        Kind.DELETE, "", arch,
                        normalize(innerRaw), inner,
                        skipReason = dangerousDelete(inner),
                        nestedChain = stack.drop(1)
                            .map { mappedNested(it) }
                    ))
                }
            }
        }
        // Penghapusan file yang namanya sama dengan file yang
        // ditambahkan di arsip yang sama juga dilewati: file
        // hasil tambah adalah penggantinya, menghapusnya lagi
        // membuat file hilang dari game.
        fun keyOf(a: Action): String =
            a.archivePath.lowercase() + "|" +
            a.nestedChain.joinToString("|") { it.lowercase() } +
            "|" + a.fileName.lowercase()
        val addedNames = actions.filter { it.kind == Kind.ADD }
            .map { keyOf(it) }.toSet()
        val finalActions = actions.map { a ->
            if (a.kind == Kind.DELETE && a.skipReason == null &&
                keyOf(a) in addedNames &&
                a.innerPath.lowercase().endsWith(".rpf")
            ) {
                a.copy(skipReason = "file ini dibutuhkan game")
            } else a
        }
        return Plan(modName, finalActions, detectDlcNames(xml, finalActions))
    }

    /**
     * v1.0.53: deteksi kebutuhan dlclist.xml. Nama DLC diambil
     * dari folder dlcpacks/<nama>/ pada path arsip/isi perintah,
     * dari baris dlcpacks:/<nama>/ yang disebut perintah text,
     * dan dari perintah yang menyebut dlclist.
     */
    fun detectDlcNames(xml: String, actions: List<Action>): List<String> {
        val names = linkedSetOf<String>()
        fun clean(raw: String): String? {
            val n = normalize(unescapeXml(raw)).trim()
                .substringBefore('/').trim()
            return n.takeIf {
                it.isNotEmpty() && it != "." && it != ".." &&
                    !it.contains(':') && !it.contains('<')
            }
        }
        val folderRe = Regex(
            """dlcpacks[/\\]([^/\\<>"']+)""", RegexOption.IGNORE_CASE)
        val lineRe = Regex(
            """dlcpacks:/([^/<>"'\s]+)/?""", RegexOption.IGNORE_CASE)
        for (a in actions) {
            for (path in listOf(a.archivePath, a.innerRaw, a.innerPath) +
                a.nestedChain) {
                folderRe.find(path)?.groupValues?.get(1)
                    ?.let { clean(it)?.let(names::add) }
            }
        }
        // Perintah text/add yang menyebut dlclist atau barisnya.
        val plain = unescapeXml(xml)
        for (m in lineRe.findAll(plain)) {
            clean(m.groupValues[1])?.let(names::add)
        }
        if (plain.contains("dlclist", true)) {
            for (m in folderRe.findAll(plain)) {
                clean(m.groupValues[1])?.let(names::add)
            }
        }
        return names.toList()
    }

    fun loosePathOf(archivePath: String, innerPath: String): String? {
        fun fromDlcpacks(path: String): String? {
            val p = normalize(path)
            val at = p.lowercase().indexOf("dlcpacks/")
            if (at < 0) return null
            val tail = p.substring(at)
            // Harus dlcpacks/<nama>/<file...>
            val parts = tail.split('/')
            if (parts.size < 3 || parts[1].isEmpty()) return null
            return "update/android/" + tail
        }
        // Isi perintah menyebut dlcpacks (kasus Lamborghini:
        // inner update/x64/dlcpacks/rmodsian/dlc.rpf,
        // x64 menjadi android juga untuk jalur lepas).
        fromDlcpacks(innerPath)?.let { return it }
        // Arsip tujuan sendiri di dlcpacks/<nama>/dlc.rpf:
        // jalur lepas HANYA bila file yang ditambah adalah
        // dlc.rpf itu sendiri (kasus add-on baru). Bila isi
        // perintah file lain, mis. heist_mp.rpf ke
        // x64/data/cdimages/ di dalam dlc.rpf mpheist
        // (laporan Yudha v1.0.63), file itu harus masuk KE
        // DALAM dlc.rpf tujuan di folder mods, bukan dibuat
        // sebagai folder lepas di luar dlc.rpf. null = di
        // dalam arsip seperti biasa.
        val arch = normalize(archivePath)
        if (arch.lowercase().contains("dlcpacks/")) {
            val inner = normalize(innerPath)
            if (inner.isEmpty() ||
                inner.equals(arch.substringAfterLast('/'), true)
            ) return fromDlcpacks(arch)
            return null
        }
        return null
    }

    /**
     * v1.0.55 koreksi Yudha: folder x64 sisa install lama di
     * dalam salinan RPF mods digabung ke folder android lalu
     * folder x64 dihapus. Bentrok nama: file dari install ini
     * (target android/...) menang; bila tidak ada, file android
     * yang sudah ada menang atas isi x64 lama (x64 lama tidak
     * menimpa android). Isi x64 tanpa pasangan android dipindah.
     */
    data class X64Merge(
        /** Pasangan path lama x64/... -> path baru android/... */
        val moves: List<Pair<String, String>>,
        /** Semua path x64/... yang dihapus sesudah digabung. */
        val deletes: List<String>,
        /** true bila folder android belum ada: cukup rename. */
        val renameOnly: Boolean
    ) {
        val hasX64: Boolean get() = deletes.isNotEmpty()
    }

    fun mergeX64(
        existingPaths: Collection<String>,
        installTargets: Collection<String>
    ): X64Merge {
        val existing = existingPaths.map { normalize(it) }
            .filter { it.isNotEmpty() }
        val existingLower = existing.map { it.lowercase() }.toSet()
        val installLower = installTargets
            .map { normalize(it).lowercase() }.toSet()
        fun destOf(path: String): String? {
            val parts = path.split('/')
            val at = parts.indexOfFirst { it.equals("x64", true) }
            // Hanya folder x64 di tingkat atas atau sesudah
            // satu folder (mis. update/x64/...).
            if (at < 0 || at > 1 || at == parts.lastIndex) return null
            val copy = parts.toMutableList()
            copy[at] = "android"
            return copy.joinToString("/")
        }
        val x64Files = existing.filter { destOf(it) != null }
        val x64Dirs = existing.filter {
            val parts = it.split('/')
            parts.last().equals("x64", true) && parts.size <= 2
        }
        if (x64Files.isEmpty() && x64Dirs.isEmpty()) {
            return X64Merge(emptyList(), emptyList(), false)
        }
        val hasAndroid = existing.any {
            it.equals("android", true) ||
                it.startsWith("android/", true) ||
                it.contains("/android/", true)
        }
        val moves = mutableListOf<Pair<String, String>>()
        for (path in x64Files) {
            val dest = destOf(path)!!
            val destLower = dest.lowercase()
            // Bentrok: install ini atau android lama menang,
            // isi x64 lama cukup dihapus.
            if (destLower in installLower ||
                destLower in existingLower
            ) continue
            moves.add(path to dest)
        }
        return X64Merge(moves, x64Files + x64Dirs, !hasAndroid)
    }

    fun dlclistLine(name: String): String =
        "<Item>dlcpacks:/$name/</Item>"

    /**
     * Tambahkan baris dlclist bila belum ada. Mengembalikan
     * teks baru dan true bila baris ditambahkan; false bila
     * baris sudah ada (tidak dobel) atau struktur tidak dikenal
     * (teks dikembalikan apa adanya, pemanggil menampilkan
     * baris manual).
     */
    fun addDlclistLine(xmlText: String, name: String): Pair<String, Boolean> {
        val already = Regex(
            """dlcpacks:/${Regex.escape(name)}/?""",
            RegexOption.IGNORE_CASE)
        if (already.containsMatchIn(xmlText)) return xmlText to false
        val line = "\t\t" + dlclistLine(name) + "\n"
        val pathsClose = Regex("""</Paths>""", RegexOption.IGNORE_CASE)
            .find(xmlText)
        if (pathsClose != null) {
            return xmlText.substring(0, pathsClose.range.first) +
                line + xmlText.substring(pathsClose.range.first) to true
        }
        val packsClose = Regex(
            """</SMandatoryPacks>""", RegexOption.IGNORE_CASE)
            .find(xmlText)
        if (packsClose != null) {
            val block = "\t<Paths>\n$line\t</Paths>\n"
            return xmlText.substring(0, packsClose.range.first) +
                block + xmlText.substring(packsClose.range.first) to true
        }
        return xmlText to false
    }

    /** true bila baris nama DLC sudah ada di teks dlclist. */
    fun dlclistHas(xmlText: String, name: String): Boolean =
        Regex("""dlcpacks:/${Regex.escape(name)}/?""",
            RegexOption.IGNORE_CASE).containsMatchIn(xmlText)

}
