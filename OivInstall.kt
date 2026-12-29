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

    /** v1.0.69: sumber arsip bersarang tujuan. */
    enum class NestedSource { MODS, ORIGINAL, MISSING }

    /**
     * Salinan mods bisa kecil (patch) dan belum berisi arsip
     * bersarang yang ada di arsip asli game. Bila begitu,
     * arsip bersarang disalin dulu dari asli ke salinan mods
     * (folder perantara dibuat), baru file dipasang ke
     * dalamnya. Gagal hanya bila tidak ada di keduanya.
     * Bila sudah ada di mods, tidak disalin ulang.
     */
    fun nestedSource(inMods: Boolean, inOriginal: Boolean): NestedSource =
        when {
            inMods -> NestedSource.MODS
            inOriginal -> NestedSource.ORIGINAL
            else -> NestedSource.MISSING
        }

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

    // ---------- v1.0.66 Uninstall .oiv ----------
    // Catatan install (manifest) disimpan terpisah dari
    // riwayat: menghapus riwayat tidak menghapus kemampuan
    // uninstall. Isinya hanya daftar file, bukan file mod.

    enum class ManifestKind { ADDED, REPLACED, DELETED }

    data class ManifestEntry(
        val kind: ManifestKind,
        /** Arsip tujuan terpetakan, mis. update/update.rpf. */
        val archivePath: String,
        val nestedChain: List<String> = emptyList(),
        val innerPath: String = "",
        /** Path file lepas relatif game, null = di dalam arsip. */
        val loosePath: String? = null,
        val backupUri: String = "",
        val backupDisplay: String = ""
    ) {
        val fileName: String get() =
            (loosePath ?: innerPath).substringAfterLast('/')
        /** Kunci file untuk deteksi install lebih baru. */
        val key: String get() =
            (loosePath?.let { "loose|$it" }
                ?: archivePath + "|" +
                    nestedChain.joinToString("|") + "|" +
                    innerPath).lowercase()
    }

    data class Manifest(
        val id: String,
        val modName: String,
        val date: String,
        val entries: List<ManifestEntry>,
        val dlcNames: List<String> = emptyList()
    )

    private fun esc(s: String): String = s
        .replace("%", "%25").replace("\t", "%09")
        .replace("\n", "%0A").replace("\r", "%0D")
    private fun unesc(s: String): String = s
        .replace("%0D", "\r").replace("%0A", "\n")
        .replace("%09", "\t").replace("%25", "%")

    fun encodeManifest(m: Manifest): String = buildString {
        append(listOf("M", esc(m.id), esc(m.modName),
            esc(m.date), esc(m.dlcNames.joinToString(",")))
            .joinToString("\t"))
        for (e in m.entries) {
            append("\n")
            append(listOf("E", e.kind.name, esc(e.archivePath),
                esc(e.nestedChain.joinToString(">")),
                esc(e.innerPath), esc(e.loosePath ?: ""),
                esc(e.backupUri), esc(e.backupDisplay))
                .joinToString("\t"))
        }
    }

    fun decodeManifest(text: String): Manifest? {
        val lines = text.lines().filter { it.isNotBlank() }
        val head = lines.firstOrNull()?.split("\t") ?: return null
        if (head.size < 5 || head[0] != "M") return null
        val entries = lines.drop(1).mapNotNull { line ->
            val p = line.split("\t")
            if (p.size < 8 || p[0] != "E") return@mapNotNull null
            val kind = try {
                ManifestKind.valueOf(p[1])
            } catch (_: Throwable) { return@mapNotNull null }
            ManifestEntry(
                kind, unesc(p[2]),
                unesc(p[3]).takeIf { it.isNotEmpty() }
                    ?.split(">") ?: emptyList(),
                unesc(p[4]),
                unesc(p[5]).takeIf { it.isNotEmpty() },
                unesc(p[6]), unesc(p[7])
            )
        }
        return Manifest(
            unesc(head[1]), unesc(head[2]), unesc(head[3]),
            entries,
            unesc(head[4]).takeIf { it.isNotEmpty() }
                ?.split(",") ?: emptyList()
        )
    }

    enum class UninstallKind {
        DELETE_LOOSE, RESTORE_LOOSE,
        DELETE_INNER, RESTORE_INNER,
        PAYLOAD_INNER, PAYLOAD_LOOSE,
        REMOVE_DLCLIST, SKIP
    }

    data class UninstallAction(
        val kind: UninstallKind,
        val archivePath: String = "",
        val nestedChain: List<String> = emptyList(),
        val innerPath: String = "",
        val loosePath: String? = null,
        val backupUri: String = "",
        val backupDisplay: String = "",
        /** Sumber payload di paket uninstall.oiv modder. */
        val source: String = "",
        val dlcName: String = "",
        val skipReason: String? = null
    ) {
        val fileName: String get() = when {
            kind == UninstallKind.REMOVE_DLCLIST ->
                "dlclist.xml (dlcpacks:/$dlcName/)"
            loosePath != null ->
                loosePath.substringAfterLast('/')
            else -> innerPath.substringAfterLast('/')
        }
        val key: String get() =
            (loosePath?.let { "loose|$it" }
                ?: archivePath + "|" +
                    nestedChain.joinToString("|") + "|" +
                    innerPath).lowercase()
    }

    /** Rencana uninstall dari manifest install kita. */
    fun uninstallFromManifest(m: Manifest): List<UninstallAction> {
        val out = mutableListOf<UninstallAction>()
        for (e in m.entries) {
            out.add(when {
                e.kind == ManifestKind.DELETED ->
                    // Install menghapus file: uninstall
                    // mengembalikannya dari backup/asli.
                    if (e.loosePath != null) UninstallAction(
                        UninstallKind.RESTORE_LOOSE,
                        e.archivePath, e.nestedChain, e.innerPath,
                        e.loosePath, e.backupUri, e.backupDisplay)
                    else UninstallAction(
                        UninstallKind.RESTORE_INNER,
                        e.archivePath, e.nestedChain, e.innerPath,
                        null, e.backupUri, e.backupDisplay)
                e.loosePath != null &&
                    e.kind == ManifestKind.ADDED ->
                    UninstallAction(
                        UninstallKind.DELETE_LOOSE,
                        e.archivePath, e.nestedChain, e.innerPath,
                        e.loosePath, e.backupUri, e.backupDisplay)
                e.loosePath != null ->
                    UninstallAction(
                        UninstallKind.RESTORE_LOOSE,
                        e.archivePath, e.nestedChain, e.innerPath,
                        e.loosePath, e.backupUri, e.backupDisplay)
                e.kind == ManifestKind.ADDED ->
                    UninstallAction(
                        UninstallKind.DELETE_INNER,
                        e.archivePath, e.nestedChain, e.innerPath,
                        null, e.backupUri, e.backupDisplay)
                else -> UninstallAction(
                    UninstallKind.RESTORE_INNER,
                    e.archivePath, e.nestedChain, e.innerPath,
                    null, e.backupUri, e.backupDisplay)
            })
        }
        for (n in m.dlcNames) {
            out.add(UninstallAction(
                UninstallKind.REMOVE_DLCLIST, dlcName = n))
        }
        return out
    }

    /**
     * Rencana uninstall dari file .oiv yang dipilih lagi.
     * [originalKeys] = kunci file yang ada di arsip/file asli
     * game (format sama dengan ManifestEntry.key): file mod
     * yang ada di asli di-replace -> dikembalikan; yang tidak
     * ada = tambahan -> dihapus.
     * Bila paketnya uninstall.oiv modder (perintah delete /
     * add pengembali), perintahnya dijalankan apa adanya
     * dengan aturan aman yang sama.
     */
    fun uninstallFromPlan(
        plan: Plan, originalKeys: Set<String>,
        isUninstaller: Boolean
    ): List<UninstallAction> {
        val out = mutableListOf<UninstallAction>()
        for (a in plan.actions) {
            val arch = a.mappedArchivePath
            if (a.skipReason != null) {
                out.add(UninstallAction(
                    UninstallKind.SKIP, arch, a.nestedChain,
                    a.innerPath, a.loosePath,
                    skipReason = a.skipReason))
                continue
            }
            if (isUninstaller) {
                out.add(when (a.kind) {
                    Kind.DELETE ->
                        if (a.loosePath != null) UninstallAction(
                            UninstallKind.DELETE_LOOSE, arch,
                            a.nestedChain, a.innerPath, a.loosePath)
                        else UninstallAction(
                            UninstallKind.DELETE_INNER, arch,
                            a.nestedChain, a.innerPath)
                    Kind.ADD ->
                        if (a.loosePath != null) UninstallAction(
                            UninstallKind.PAYLOAD_LOOSE, arch,
                            a.nestedChain, a.innerPath, a.loosePath,
                            source = a.source)
                        else UninstallAction(
                            UninstallKind.PAYLOAD_INNER, arch,
                            a.nestedChain, a.innerPath,
                            source = a.source)
                })
            } else if (a.kind == Kind.ADD) {
                val probe = ManifestEntry(
                    ManifestKind.ADDED, arch, a.nestedChain,
                    a.innerPath, a.loosePath)
                val existed = probe.key in originalKeys
                out.add(when {
                    a.loosePath != null && existed ->
                        UninstallAction(
                            UninstallKind.RESTORE_LOOSE, arch,
                            a.nestedChain, a.innerPath, a.loosePath)
                    a.loosePath != null -> UninstallAction(
                        UninstallKind.DELETE_LOOSE, arch,
                        a.nestedChain, a.innerPath, a.loosePath)
                    existed -> UninstallAction(
                        UninstallKind.RESTORE_INNER, arch,
                        a.nestedChain, a.innerPath)
                    else -> UninstallAction(
                        UninstallKind.DELETE_INNER, arch,
                        a.nestedChain, a.innerPath)
                })
            } else {
                // Install menghapus file: kembalikan dari asli.
                out.add(
                    if (a.loosePath != null) UninstallAction(
                        UninstallKind.RESTORE_LOOSE, arch,
                        a.nestedChain, a.innerPath, a.loosePath)
                    else UninstallAction(
                        UninstallKind.RESTORE_INNER, arch,
                        a.nestedChain, a.innerPath))
            }
        }
        if (!isUninstaller) {
            for (n in plan.dlcNames) {
                out.add(UninstallAction(
                    UninstallKind.REMOVE_DLCLIST, dlcName = n))
            }
        }
        return out
    }

    // ---------- Uninstall: jangan hapus file asli ----------
    // Salinan mods bisa kecil (patch) dan belum berisi file
    // yang ada di arsip asli game, mis. shader .fxc di
    // update2.rpf pada VisualV. File seperti itu tercatat
    // "ditambahkan" padahal aslinya ada.
    // v1.0.72: file pengembali dari arsip asli yang
    // terenkripsi/tidak terbaca (mis. weather.xml,
    // visualsettings.dat, timecycle VisualV) JANGAN
    // ditulis ulang ke salinan mods: isi hasil ekstrak
    // yang tidak terbaca bisa membuat game crash.
    // v1.0.74 membalik v1.0.72: menghapus entri mods
    // terbukti membuat game crash (rockstar_logos.bik
    // 276 B dihapus = crash, terpasang = jalan). Jadi
    // bila sumber pengembali tidak terbaca, tahan
    // payload mod di salinan mods dan laporkan, jangan
    // hapus. Hapus biasa hanya bila benar tidak ada di
    // backup maupun asli (file tambahan mod).

    enum class RestoreDecision {
        RESTORE, KEEP_UNREADABLE, DELETE
    }

    /**
     * [extracted] = isi pengembali terbaca utuh dan aman
     * ditulis ke mods (bukan entri terenkripsi).
     * [existsInSource] = entri ada di backup/arsip asli.
     * [existsInOriginal] = entri ada di arsip asli game,
     * jadi entri mods aman dihapus dan game membaca
     * file aslinya.
     */
    fun uninstallDeleteDecision(
        extracted: Boolean, existsInSource: Boolean,
        existsInOriginal: Boolean = false
    ): RestoreDecision = when {
        extracted -> RestoreDecision.RESTORE
        // v1.0.74: asli terenkripsi/tidak terbaca JANGAN
        // hapus entri mods. Bukti perangkat 2026-12-29:
        // menghapus rockstar_logos.bik 276 B (payload
        // VisualV) dari mods membuat game crash, walau
        // file asli 17,3 MB ada di arsip game; game
        // membutuhkan entri itu ada di salinan mods.
        // Tahan payload mod di mods dan laporkan.
        existsInOriginal || existsInSource ->
            RestoreDecision.KEEP_UNREADABLE
        else -> RestoreDecision.DELETE
    }

    /** v1.0.74: file yang harus tetap ada di salinan mods
     *  saat uninstall, jangan dihapus: payload kecil
     *  seperti rockstar_logos.bik 276 B yang game
     *  butuhkan ada, dan file di folder cloudhats bila
     *  mod lain (mis. CloudsV) juga memakai folder itu,
     *  supaya folder cloudhats tidak dikosongkan. */
    fun keepNeededInMods(
        innerPath: String,
        modsEntrySize: Long = -1L,
        otherModUsesCloudhats: Boolean = false
    ): Boolean {
        val p = normalize(innerPath).lowercase()
        if (otherModUsesCloudhats &&
            (p.contains("/cloudhats/") ||
                p.startsWith("cloudhats/"))) return true
        val name = p.substringAfterLast('/')
        return name.endsWith(".bik") &&
            modsEntrySize in 0L..4096L
    }

    /** Mod lain memakai folder cloudhats? [otherPaths]
     *  innerPath/nestedChain manifest mod lain. */
    fun otherModUsesCloudhats(
        otherPaths: List<String>
    ): Boolean = otherPaths.any {
        val p = normalize(it).lowercase()
        p.contains("cloudhats")
    }

    /** Isi pengembali aman ditulis ulang ke mods hanya
     *  bila ekstraknya berhasil dan entrinya tidak
     *  terenkripsi. Entri terenkripsi yang "berhasil"
     *  diekstrak bisa berisi potongan tidak utuh. */
    fun restoreContentUsable(
        extracted: Boolean, sourceEncrypted: Boolean
    ): Boolean = extracted && !sourceEncrypted

    // ---------- v1.0.73 Uninstall arsip utuh + guard ----------
    // Temuan perangkat Yudha 2026-12-29: uninstall VisualV
    // per entri tetap crash walau shader dikembalikan dan
    // entri terenkripsi dihapus dari mods. Cara paling aman
    // bila syaratnya terpenuhi: kembalikan arsip mods utuh
    // dari backup sebelum install, bukan entri satu per
    // satu. Syarat aman: backup arsip utuh ada dan terbaca,
    // backup itu milik target mods yang sama, dan tidak ada
    // manifest mod lain yang menyentuh arsip yang sama
    // (mengembalikan arsip utuh tidak boleh menghapus mod
    // lain yang dipasang sesudahnya).

    /** true bila arsip boleh dikembalikan utuh dari backup. */
    fun wholeArchiveRestoreSafe(
        hasBackup: Boolean,
        backupMatchesTarget: Boolean,
        backupReadable: Boolean,
        otherManifestTouchesArchive: Boolean,
        hasPayloadActions: Boolean
    ): Boolean = hasBackup && backupMatchesTarget &&
        backupReadable && !otherManifestTouchesArchive &&
        !hasPayloadActions

    /** Manifest lain menyentuh arsip ini? [otherEntries]
     *  pasangan (archivePath, punya dlcNames) manifest lain.
     *  dlclist tinggal di update/update.rpf, jadi manifest
     *  lain ber-dlcNames ikut menyentuh arsip itu. */
    fun otherManifestTouchesArchive(
        archivePath: String,
        otherEntries: List<Pair<String, Boolean>>
    ): Boolean {
        val arch = mapArchivePath(archivePath).lowercase()
        return otherEntries.any { (otherArch, hasDlc) ->
            mapArchivePath(otherArch).lowercase() == arch ||
                (hasDlc && arch == "update/update.rpf")
        }
    }

    /** Backup pertama untuk mod+target yang sama tidak
     *  ditimpa install ulang: siklus pasang-uninstall-
     *  pasang lagi membuat backup berikutnya berisi
     *  keadaan yang sudah termodifikasi/rusak. Kembalikan
     *  indeks backup pertama yang cocok, -1 bila belum ada.
     *  [backups] pasangan (modName, targetUri). */
    fun firstBackupIndex(
        backups: List<Pair<String, String>>,
        modName: String, targetUri: String
    ): Int = backups.indexOfFirst { (name, uri) ->
        name.equals(modName, true) && uri == targetUri
    }

    /** File pengganti yang jauh lebih kecil dari entri
     *  terenkripsi yang digantinya hampir pasti hasil
     *  ekstrak entri terenkripsi yang tidak utuh, mis.
     *  rockstar_logos.bik 17,3 MB menjadi 276 B; memasangnya
     *  menimpa file sehat dan game crash. Tolak hanya
     *  pola ekstrem ini: entri lama terenkripsi, besar,
     *  dan file baru di bawah 1% ukuran lama. */
    fun suspiciousEncryptedExtract(
        existingEncrypted: Boolean,
        existingSize: Long,
        newSize: Long
    ): Boolean = existingEncrypted &&
        existingSize >= 512L * 1024L &&
        newSize >= 0L &&
        newSize * 100L < existingSize

    /** Periksa hasil rebuild: setiap path yang harus ada
     *  benar ada, setiap path yang harus hilang benar
     *  hilang. Kembalikan daftar masalah, kosong = sehat.
     *  Dipakai sebelum hasil rebuild ditulis menimpa
     *  arsip mods, supaya file yang diam-diam tidak
     *  terpasang/terhapus ketahuan, bukan dilaporkan
     *  berhasil. */
    fun verifyRebuildResult(
        resultPaths: List<String>,
        mustExist: List<String>,
        mustBeGone: List<String>
    ): List<String> {
        val have = resultPaths.map {
            normalize(it).lowercase()
        }.toSet()
        val problems = mutableListOf<String>()
        for (p in mustExist) {
            if (normalize(p).lowercase() !in have) {
                problems.add("tidak terpasang: $p")
            }
        }
        for (p in mustBeGone) {
            if (normalize(p).lowercase() in have) {
                problems.add("masih ada sesudah dihapus: $p")
            }
        }
        return problems
    }

    /** Perintah ADD yang folder tujuannya bentuk android
     *  dari x64, mis. x64/movies/rockstar_logos.bik ->
     *  android/movies/... Folder android/movies ada di
     *  port, jadi perintah seperti ini tidak boleh
     *  dilewati hanya karena folder x64-nya tidak ada;
     *  folder tujuan dibuat bila belum ada di salinan
     *  mods. true = target folder port-nya dikenal ada/
     *  boleh dibuat, jangan tandai target tidak ada. */
    fun mappedFolderTargetKnown(innerPath: String): Boolean {
        val p = normalize(innerPath).lowercase()
        val folder = p.substringBeforeLast('/', "")
        return folder == "android" ||
            folder.startsWith("android/") ||
            folder == "common" ||
            folder.startsWith("common/")
    }

    /** Jalur kandidat sumber pengembali: jalur persis, lalu
     *  bentuk folder android<->x64 (port memakai android,
     *  arsip asli bisa menyimpan bentuk x64, dan sebaliknya). */
    fun restorePathCandidates(innerPath: String): List<String> {
        val p = normalize(innerPath).trim('/')
        if (p.isEmpty()) return emptyList()
        val segments = p.split('/')
        fun swapped(from: String, to: String) =
            segments.joinToString("/") {
                if (it.equals(from, true)) to else it
            }
        return listOf(
            p,
            swapped("android", "x64"),
            swapped("x64", "android")
        ).distinctBy { it.lowercase() }
    }

    /**
     * Pilih jalur entri sumber pengembali dari daftar entri
     * arsip asli/backup. Urutan: jalur persis (termasuk
     * bentuk android/x64), lalu nama file yang sama persis
     * bila hanya satu, atau bila folder induknya sama.
     * Mengembalikan jalur entri apa adanya di arsip sumber,
     * null bila tidak ditemukan / ambigu. Ini yang membuat
     * mis. watertune_heistisland.xml tetap ketemu walau
     * foldernya di arsip asli berbeda bentuk.
     */
    fun pickRestoreEntryPath(
        entryPaths: List<String>, innerPath: String
    ): String? {
        val candidates = restorePathCandidates(innerPath)
        for (cand in candidates) {
            entryPaths.firstOrNull {
                normalize(it).equals(cand, true)
            }?.let { return it }
        }
        val fileName = normalize(innerPath)
            .substringAfterLast('/').lowercase()
        if (fileName.isEmpty()) return null
        val sameName = entryPaths.filter {
            normalize(it).substringAfterLast('/')
                .equals(fileName, true)
        }
        if (sameName.size == 1) return sameName[0]
        if (sameName.isEmpty()) return null
        val parent = normalize(innerPath)
            .substringBeforeLast('/', "")
            .substringAfterLast('/').lowercase()
        val sameParent = sameName.filter {
            normalize(it).substringBeforeLast('/', "")
                .substringAfterLast('/')
                .equals(parent, true)
        }
        return if (sameParent.size == 1) sameParent[0] else null
    }

    /** true bila paket tampak uninstall.oiv dari modder. */
    fun looksLikeUninstaller(plan: Plan): Boolean {
        if (plan.modName.contains("uninstall", true) ||
            plan.modName.contains("uninstal", true)
        ) return true
        val runnable = plan.runnable
        return runnable.isNotEmpty() &&
            runnable.all { it.kind == Kind.DELETE }
    }

    /** Cabut baris dlclist nama DLC; teks+true bila tercabut. */
    fun removeDlclistLine(
        xmlText: String, name: String
    ): Pair<String, Boolean> {
        val re = Regex(
            """[ \t]*<Item>\s*dlcpacks:/${Regex.escape(name)}/?\s*</Item>[ \t]*\r?\n?""",
            RegexOption.IGNORE_CASE)
        if (!re.containsMatchIn(xmlText)) return xmlText to false
        return re.replace(xmlText, "") to true
    }

    // ---------- v1.0.68 Peringatan minimap/peta PC ----------
    // File minimap/peta PC (scaleform_minimap.rpf,
    // scaleform_generic.rpf, file minimap/map/scaleform)
    // yang dipasang ke port bisa membuat minimap kosong
    // atau bug. Deteksi murni dari nama/path perintah;
    // peringatan saja, pengguna tetap bisa memasang.

    fun isMinimapOrMapAction(action: Action): Boolean {
        if (action.kind != Kind.ADD &&
            action.kind != Kind.DELETE) return false
        val name = action.fileName.lowercase()
        // Nama file: minimap/scaleform/map (mis.
        // scaleform_minimap.rpf, minimap_0_0.ytd,
        // mapzoomdata.meta). "mapping"/"mapped" bukan peta.
        if (name.contains("minimap") ||
            name.contains("scaleform")) return true
        if (name.contains("map") &&
            !name.contains("mapping") &&
            !name.contains("mapped")) return true
        val paths = listOf(
            action.innerPath, action.innerRaw,
            action.mappedArchivePath,
            action.loosePath ?: ""
        ) + action.nestedChain
        for (raw in paths) {
            val path = normalize(raw).lowercase()
            if (path.isEmpty()) continue
            if (path.contains("minimap") ||
                path.contains("scaleform")) return true
            // Path cdimages scaleform, mis.
            // android/data/cdimages/scaleform_...rpf
            // (tertangkap scaleform di atas) dan folder
            // peta persis map/maps di dalam path.
            val segments = path.split('/')
            if (segments.any { it == "map" || it == "maps" }) {
                return true
            }
            if (path.contains("/cdimages/") &&
                segments.last().contains("map") &&
                !segments.last().contains("mapping")) {
                return true
            }
        }
        return false
    }

    /** Semua perintah minimap/peta di rencana (termasuk
     *  yang dilewati demi keamanan). */
    fun minimapOrMapActions(plan: Plan): List<Action> =
        plan.actions.filter { isMinimapOrMapAction(it) }

    /** Perintah minimap/peta yang benar-benar dijalankan. */
    fun runnableMinimapOrMapActions(plan: Plan): List<Action> =
        plan.runnable.filter { isMinimapOrMapAction(it) }

    // ---------- v1.0.68 Cek Mod sebelum pasang ----------
    // Penilaian murni: pemanggil mengumpulkan fakta dari
    // folder game, fungsi ini memutuskan aman/peringatan/
    // gagal per butir. Tidak mengubah file apa pun.

    enum class CheckLevel { OK, WARN, FAIL }

    data class CheckItem(
        val level: CheckLevel,
        /** Kode butir, diterjemahkan UI menjadi kalimat. */
        val code: String,
        /** Nama arsip/DLC/file terkait, boleh kosong. */
        val detail: String = ""
    )

    data class ArchiveCheck(
        val name: String,
        val existsInMods: Boolean,
        val existsOriginal: Boolean
    ) {
        val exists: Boolean get() =
            existsInMods || existsOriginal
    }

    data class CheckInput(
        val gameFolderChosen: Boolean,
        val archives: List<ArchiveCheck>,
        val spaceNeedBytes: Long,
        val freeBytes: Long,
        val dangerousSkipped: Int,
        val minimapFiles: List<String>,
        val dlcNames: List<String>,
        /** Nama DLC -> baris dlclist sudah ada (true),
         *  belum ada (false), tidak terbaca (null). */
        val dlclistPresent: Map<String, Boolean?>,
        val runnableCount: Int
    )

    fun checkMod(input: CheckInput): List<CheckItem> {
        val out = mutableListOf<CheckItem>()
        out.add(CheckItem(
            if (input.gameFolderChosen) CheckLevel.OK
            else CheckLevel.FAIL,
            "game_folder"))
        if (input.runnableCount <= 0) {
            out.add(CheckItem(CheckLevel.FAIL, "no_runnable"))
        }
        if (input.archives.isEmpty()) {
            out.add(CheckItem(CheckLevel.OK, "archive_none"))
        } else {
            for (arch in input.archives) {
                out.add(CheckItem(
                    if (arch.exists) CheckLevel.OK
                    else CheckLevel.FAIL,
                    when {
                        arch.existsInMods -> "archive_mods"
                        arch.existsOriginal ->
                            "archive_original"
                        else -> "archive_missing"
                    },
                    arch.name))
            }
        }
        out.add(CheckItem(
            if (input.freeBytes > input.spaceNeedBytes)
                CheckLevel.OK else CheckLevel.FAIL,
            "space"))
        out.add(CheckItem(
            if (input.dangerousSkipped > 0) CheckLevel.WARN
            else CheckLevel.OK,
            if (input.dangerousSkipped > 0)
                "dangerous_skipped" else "dangerous_none",
            if (input.dangerousSkipped > 0)
                input.dangerousSkipped.toString() else ""))
        out.add(CheckItem(
            if (input.minimapFiles.isNotEmpty())
                CheckLevel.WARN else CheckLevel.OK,
            if (input.minimapFiles.isNotEmpty())
                "minimap" else "minimap_none",
            input.minimapFiles.joinToString(", ")))
        if (input.dlcNames.isEmpty()) {
            out.add(CheckItem(CheckLevel.OK, "dlclist_none"))
        } else {
            for (name in input.dlcNames) {
                val present = input.dlclistPresent[name]
                out.add(CheckItem(
                    if (present == null) CheckLevel.WARN
                    else CheckLevel.OK,
                    when (present) {
                        true -> "dlclist_present"
                        false -> "dlclist_needed"
                        null -> "dlclist_unknown"
                    },
                    name))
            }
        }
        return out
    }

    // ---------- v1.0.68 Mod lama di dlcpacks mods ----------
    // DLC tambahan lama di
    // mods/update/android/dlcpacks/<nama>/dlc.rpf yang
    // belum ada catatan install-nya dan TIDAK ada
    // padanannya di folder game asli. Bila padanan asli
    // ada (mpheist dll) itu DLC bawaan, jangan tampilkan.

    data class LegacyMod(
        val name: String,
        /** Path file lepas relatif folder game. */
        val loosePath: String
    )

    fun legacyDlcMods(
        relPaths: Collection<String>,
        manifestDlcNames: Set<String>,
        manifestLoosePaths: Set<String>
    ): List<LegacyMod> {
        val manifestNames = manifestDlcNames
            .map { it.lowercase() }.toSet()
        val manifestLoose = manifestLoosePaths
            .map { normalize(it).lowercase() }.toSet()
        // Nama DLC yang ada padanan aslinya di luar mods.
        val originalNames = mutableSetOf<String>()
        // Nama DLC di dalam mods -> nama tampil aslinya.
        val modsNames = linkedMapOf<String, String>()
        for (raw in relPaths) {
            val segments = normalize(raw).split('/')
                .filter { it.isNotEmpty() }
            if (segments.size < 5) continue
            val tail = segments.takeLast(5)
            if (!tail[0].equals("update", true) ||
                !tail[1].equals("android", true) ||
                !tail[2].equals("dlcpacks", true) ||
                !tail[4].equals("dlc.rpf", true)) continue
            val name = tail[3]
            if (name.isEmpty() || name == "." ||
                name == "..") continue
            val beforeUpdate = segments
                .getOrNull(segments.size - 6)
            if (beforeUpdate != null &&
                beforeUpdate.equals("mods", true)) {
                modsNames.putIfAbsent(name.lowercase(), name)
            } else {
                originalNames.add(name.lowercase())
            }
        }
        return modsNames.entries
            .filter { (lower, _) ->
                lower !in originalNames &&
                    lower !in manifestNames &&
                    ("update/android/dlcpacks/$lower/dlc.rpf"
                        !in manifestLoose)
            }
            .map { (_, name) ->
                LegacyMod(
                    name,
                    "update/android/dlcpacks/$name/dlc.rpf")
            }
            .sortedBy { it.name.lowercase() }
    }

    /** Rencana uninstall mod lama: hapus dlc.rpf lepas
     *  (folder kosong dibersihkan jalur uninstall yang
     *  ada) dan cabut baris dlclist-nya. */
    fun legacyUninstallActions(
        mod: LegacyMod
    ): List<UninstallAction> = listOf(
        UninstallAction(
            UninstallKind.DELETE_LOOSE,
            archivePath = "update/update.rpf",
            innerPath = mod.loosePath,
            loosePath = mod.loosePath),
        UninstallAction(
            UninstallKind.REMOVE_DLCLIST,
            dlcName = mod.name)
    )

}
