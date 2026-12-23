package com.example.rpfeditor

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * v0.9.36: menu Konversi FiveM. Membaca zip mod FiveM
 * kendaraan/ped, mengenali jenis dan nama spawn-nya, dan
 * menyusun rencana add-on DLC (content.xml/setup2.xml).
 * Pembangunan .rpf-nya dikerjakan MainActivity memakai
 * Rpf7Writer yang sudah ada. File ini murni java.io supaya
 * bisa diuji di luar Android dengan contoh zip Yudha.
 *
 * Batas jujur: script fxmanifest.lua tidak jalan di port
 * Android dan tidak ikut dipasang; zip yang isinya hanya
 * suara (.awc) ditolak dengan alasan jelas karena model
 * kendaraannya tidak ada.
 */
internal object FiveMConvert {
    val ownerMark: String = "RPF Editor Pro - Yudha Pratama"

    enum class Kind { VEHICLE, PED }

    data class Plan(
        val kind: Kind,
        /** Nama spawn di game, dari meta/model aslinya. */
        val spawnName: String,
        /** File model utama (kendaraan) / semua stream (ped):
         *  nama file datar -> file hasil ekstrak. */
        val mainFiles: Map<String, File>,
        /** Part tuning kendaraan -> vehiclemods/<spawn>_mods.rpf. */
        val tuningFiles: Map<String, File>,
        /** Meta kendaraan: nama file -> file (folder data). */
        val vehicleMetas: Map<String, File>,
        /** peds.meta asli bila ada; null = dibuatkan template. */
        val pedsMeta: File?,
        val notes: List<String>,
        val totalBytes: Long
    )

    private const val MAX_FILES = 2000
    private const val MAX_TOTAL = 2_147_483_648L
    private const val MAX_ONE = 1_073_741_824L

    private val vehicleMetaTypes = linkedMapOf(
        "handling.meta" to "HANDLING_FILE",
        "vehicles.meta" to "VEHICLE_METADATA_FILE",
        "carcols.meta" to "CARCOLS_FILE",
        "carvariations.meta" to "VEHICLE_VARIATION_FILE",
        "vehiclelayouts.meta" to "VEHICLE_LAYOUTS_FILE"
    )

    private fun writeCapped(input: InputStream, out: File, cap: Long) {
        var total = 0L
        val buf = ByteArray(1024 * 1024)
        out.parentFile?.mkdirs()
        out.outputStream().buffered(1024 * 1024).use { sink ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                require(total <= cap) {
                    "File di dalam zip terlalu besar."
                }
                sink.write(buf, 0, n)
            }
        }
    }

    /**
     * Ekstrak zip mempertahankan path relatifnya (dibersihkan
     * dari ../), kembalikan daftar (path relatif, file).
     * Zip di dalam zip dibuka satu tingkat.
     */
    fun extractZip(
        source: File, destDir: File, depth: Int = 0
    ): List<Pair<String, File>> {
        val magic = ByteArray(4)
        val read = FileInputStream(source).use { input ->
            var total = 0
            while (total < magic.size) {
                val n = input.read(magic, total, magic.size - total)
                if (n < 0) break
                total += n
            }
            total
        }
        require(
            read >= 4 && magic[0] == 'P'.code.toByte() &&
                magic[1] == 'K'.code.toByte()
        ) {
            "File ini bukan zip. Pilih zip mod FiveM kendaraan " +
                "atau ped."
        }
        val out = mutableListOf<Pair<String, File>>()
        var totalBytes = 0L
        ZipInputStream(
            FileInputStream(source).buffered(1024 * 1024)
        ).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val rel = entry.name.replace('\\', '/')
                    .split('/')
                    .filter { it.isNotBlank() && it != "." && it != ".." }
                    .joinToString("/")
                if (rel.isBlank() || rel.contains("__MACOSX")) continue
                require(out.size < MAX_FILES) {
                    "Isi zip lebih dari $MAX_FILES file."
                }
                val lower = rel.lowercase(Locale.US)
                if (lower.endsWith(".zip") && depth < 1) {
                    val inner = File(
                        destDir,
                        "_inner_${System.nanoTime()}.zip"
                    )
                    try {
                        writeCapped(zip, inner, MAX_ONE)
                        out.addAll(
                            extractZip(inner, destDir, depth + 1)
                        )
                    } finally {
                        inner.delete()
                    }
                    continue
                }
                // Nama file di disk dibuat aman, tetapi nama
                // aslinya (termasuk ^ komponen ped) dipertahankan
                // di path relatif untuk rencana DLC.
                val disk = File(destDir, rel.replace('^', '_'))
                writeCapped(zip, disk, MAX_ONE)
                totalBytes += disk.length()
                require(totalBytes <= MAX_TOTAL) {
                    "Total isi zip lebih dari 2 GiB."
                }
                out.add(rel to disk)
            }
        }
        return out
    }

    private fun base(path: String): String =
        path.substringAfterLast('/')

    private fun ext(name: String): String =
        name.substringAfterLast('.', "").lowercase(Locale.US)

    private fun metaTag(file: File?, tag: String): String? {
        if (file == null || !file.isFile) return null
        val text = try {
            file.readText(Charsets.UTF_8)
        } catch (_: Throwable) {
            return null
        }
        val m = Regex(
            "<$tag>\\s*([^<]+?)\\s*</$tag>",
            RegexOption.IGNORE_CASE
        ).find(text) ?: return null
        return m.groupValues[1].trim().lowercase(Locale.US)
            .takeIf { it.isNotBlank() }
    }

    private fun sanitizeSpawn(raw: String): String =
        raw.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9_]+"), "_")
            .trim('_')

    /**
     * Kenali isi zip FiveM. Melempar IllegalArgumentException
     * dengan alasan jelas bila bukan kendaraan/ped lengkap.
     */
    fun analyze(files: List<Pair<String, File>>): Plan {
        val notes = mutableListOf<String>()
        val stream = files.filter { (rel, _) ->
            val lower = rel.lowercase(Locale.US)
            ("/stream/" in "/$lower" || lower.startsWith("stream/")) &&
                ext(rel) in setOf("yft", "ytd", "ydd", "ymt")
        }
        // Mod lama kadang tidak memakai folder stream: terima
        // file model di mana pun bila folder stream kosong.
        val modelFiles = if (stream.isNotEmpty()) stream else
            files.filter { (rel, _) ->
                ext(rel) in setOf("yft", "ytd", "ydd", "ymt")
            }
        val metas = files.filter { (rel, _) ->
            base(rel).lowercase(Locale.US) in
                vehicleMetaTypes.keys + "peds.meta"
        }.associateBy { base(it.first).lowercase(Locale.US) }
        val hasAudioOnly = modelFiles.isEmpty() && files.any {
            ext(it.first) == "awc" ||
                base(it.first).contains(".dat151") ||
                base(it.first).contains(".dat54")
        }
        if (modelFiles.isEmpty()) {
            throw IllegalArgumentException(
                if (hasAudioOnly) {
                    "Zip ini isinya hanya suara mesin (.awc), " +
                        "model kendaraannya tidak ada, jadi tidak " +
                        "bisa dikonversi jadi kendaraan. Pilih zip " +
                        "kendaraan/ped FiveM yang lengkap, ada " +
                        "folder stream berisi .yft/.ytd atau " +
                        ".ydd/.ytd."
                } else {
                    "Tidak ada file model di zip ini. Pilih zip " +
                        "mod FiveM kendaraan atau ped yang lengkap, " +
                        "ada folder stream berisi .yft/.ytd " +
                        "(kendaraan) atau .ydd/.ytd (ped)."
                }
            )
        }
        if (files.any { base(it.first) == "fxmanifest.lua" }) {
            notes.add(
                "Script fxmanifest.lua FiveM tidak jalan di " +
                    "port Android dan tidak ikut dipasang."
            )
        }
        val totalBytes = files.sumOf { it.second.length() }
        val pedsMeta = metas["peds.meta"]?.second
        val componentPed = modelFiles.any {
            base(it.first).contains('^')
        }
        val isPed = pedsMeta != null || componentPed ||
            (metas["vehicles.meta"] == null &&
                modelFiles.any { ext(it.first) == "ydd" })

        if (isPed) {
            val spawn = sanitizeSpawn(
                metaTag(pedsMeta, "Name")
                    ?: modelFiles.firstOrNull {
                        base(it.first).contains('^')
                    }?.let {
                        base(it.first).substringBefore('^')
                    }
                    ?: base(modelFiles.first().first)
                        .substringBeforeLast('.')
            )
            require(spawn.matches(Regex("[a-z][a-z0-9_]*"))) {
                "Nama ped tidak terbaca dari zip ini."
            }
            val main = linkedMapOf<String, File>()
            for ((rel, file) in modelFiles) {
                val name = base(rel)
                if (name in main) {
                    notes.add(
                        "$name muncul lebih dari sekali, yang " +
                            "dipakai yang pertama."
                    )
                } else {
                    main[name] = file
                }
            }
            if (pedsMeta == null) {
                notes.add(
                    "peds.meta tidak ada di zip, dibuatkan " +
                        "template ped standar."
                )
            }
            return Plan(
                Kind.PED, spawn, main, emptyMap(), emptyMap(),
                pedsMeta, notes, totalBytes
            )
        }

        // Kendaraan.
        val vehiclesMeta = metas["vehicles.meta"]?.second
        val spawn = sanitizeSpawn(
            metaTag(vehiclesMeta, "modelName")
                ?: modelFiles.firstOrNull {
                    ext(it.first) == "yft" &&
                        !base(it.first).lowercase(Locale.US)
                            .endsWith("_hi.yft")
                }?.let { base(it.first).substringBeforeLast('.') }
                ?: ""
        )
        require(spawn.matches(Regex("[a-z][a-z0-9_]*"))) {
            "Nama kendaraan tidak terbaca dari zip ini."
        }
        val mainNames = setOf(
            "$spawn.yft", "${spawn}_hi.yft", "$spawn.ytd",
            "${spawn}_hi.ytd"
        )
        val main = linkedMapOf<String, File>()
        val tuning = linkedMapOf<String, File>()
        for ((rel, file) in modelFiles) {
            val name = base(rel)
            val lower = name.lowercase(Locale.US)
            when {
                lower in mainNames -> {
                    if (name !in main) main[name] = file
                }
                ext(name) == "yft" || ext(name) == "ytd" -> {
                    if (name !in tuning) tuning[name] = file
                }
                else -> notes.add(
                    "$name tidak ikut dipasang (bukan file " +
                        "kendaraan)."
                )
            }
        }
        require(main.keys.any {
            it.lowercase(Locale.US) == "$spawn.yft"
        }) {
            "Model kendaraan $spawn.yft tidak ada di zip ini, " +
                "jadi belum bisa dikonversi. Pilih zip kendaraan " +
                "FiveM yang lengkap."
        }
        if (main.keys.none {
            it.lowercase(Locale.US) == "$spawn.ytd"
        }) {
            notes.add(
                "Tekstur $spawn.ytd tidak ada, kendaraan bisa " +
                    "tampil polos."
            )
        }
        val vehicleMetas = linkedMapOf<String, File>()
        for ((metaName, _) in vehicleMetaTypes) {
            metas[metaName]?.let { vehicleMetas[metaName] = it.second }
        }
        if (vehiclesMeta == null) {
            notes.add(
                "vehicles.meta tidak ada, kendaraan mungkin " +
                    "tidak bisa dipanggil di game."
            )
        }
        for (metaName in listOf(
            "handling.meta", "carvariations.meta", "carcols.meta"
        )) {
            if (metaName !in vehicleMetas) {
                notes.add("$metaName tidak ada di zip.")
            }
        }
        return Plan(
            Kind.VEHICLE, spawn, main, tuning, vehicleMetas,
            null, notes, totalBytes
        )
    }

    /**
     * content.xml add-on DLC. [dlcName] nama folder dlcpacks,
     * [spawn] nama spawn modelnya.
     */
    fun contentXml(dlcName: String, plan: Plan): String {
        val items = mutableListOf<Pair<String, String>>()
        when (plan.kind) {
            Kind.PED -> {
                items.add(
                    "dlc_$dlcName:/%PLATFORM%/models/cdimages/" +
                        "${plan.spawnName}.rpf" to "RPF_FILE"
                )
                items.add(
                    "dlc_$dlcName:/common/data/peds.meta" to
                        "PED_METADATA_FILE"
                )
            }
            Kind.VEHICLE -> {
                for ((metaName, fileType) in vehicleMetaTypes) {
                    if (metaName in plan.vehicleMetas) {
                        items.add(
                            "dlc_$dlcName:/data/$metaName" to fileType
                        )
                    }
                }
                items.add(
                    "dlc_$dlcName:/%PLATFORM%/vehicles.rpf" to
                        "RPF_FILE"
                )
                if (plan.tuningFiles.isNotEmpty()) {
                    items.add(
                        "dlc_$dlcName:/%PLATFORM%/vehiclemods/" +
                            "${plan.spawnName}_mods.rpf" to "RPF_FILE"
                    )
                }
            }
        }
        val dataFiles = items.joinToString("\n") { (path, type) ->
            "    <Item>\n" +
                "      <filename>$path</filename>\n" +
                "      <fileType>$type</fileType>\n" +
                "      <overlay value=\"false\" />\n" +
                "      <disabled value=\"true\" />\n" +
                "      <persistent value=\"true\" />\n" +
                "    </Item>"
        }
        val enable = items.joinToString("\n") { (path, _) ->
            "        <Item>$path</Item>"
        }
        return """<?xml version="1.0" encoding="UTF-8"?>
<CDataFileMgr__ContentsOfDataFileXml>
  <disabledFiles />
  <includedXmlFiles />
  <includedDataFiles />
  <dataFiles>
$dataFiles
  </dataFiles>
  <contentChangeSets>
    <Item>
      <changeSetName>${dlcName}_AUTOGEN</changeSetName>
      <filesToDisable />
      <filesToEnable>
$enable
      </filesToEnable>
      <txdToLoad />
      <txdToUnload />
      <residentResources />
      <unregisterResources />
    </Item>
  </contentChangeSets>
  <patchFiles />
</CDataFileMgr__ContentsOfDataFileXml>
"""
    }

    fun setup2Xml(dlcName: String): String =
        """<?xml version="1.0" encoding="UTF-8"?>
<SSetupData>
  <deviceName>dlc_$dlcName</deviceName>
  <datFile>content.xml</datFile>
  <timeStamp>11/25/2026 12:00:00</timeStamp>
  <nameHash>$dlcName</nameHash>
  <contentChangeSetGroups>
    <Item>
      <NameHash>GROUP_STARTUP</NameHash>
      <ContentChangeSets>
        <Item>${dlcName}_AUTOGEN</Item>
      </ContentChangeSets>
    </Item>
  </contentChangeSetGroups>
  <startupScript />
  <scriptCallstackSize value="0" />
  <type>EXTRACONTENT_COMPAT_PACK</type>
  <order value="30" />
  <minorOrder value="0" />
  <isLevelPack value="false" />
  <dependencyPackHash />
  <requiredVersion />
  <subPackCount value="0" />
</SSetupData>
"""
}
