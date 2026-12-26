package com.example.rpfeditor

import java.util.Locale

// Filter jenis file pakaian di daftar file (v0.7.38), dari pola
// nama komponen ped GTA V: uppr/jbib badan atas, lowr celana,
// feet sepatu, head kepala, hand tangan, hair rambut, accs
// aksesori, dan prop p_head/p_eyes/p_ears dan sebagainya.
// Modul murni tanpa Android supaya bisa diuji di JVM.
// Pencarian nama file tetap berjalan bersamaan dengan filter ini:
// hasil tampil yang cocok dengan jenis terpilih DAN kata pencarian.

internal enum class ClothingFilter(val labelId: String, val labelEn: String) {
    ALL("Semua jenis", "All types"),
    // v1.0.46 saran OpenIV: saring per format file, di atas
    // filter jenis pakaian. Pencarian nama tetap bersamaan.
    FMT_YDR("Model .ydr", ".ydr models"),
    FMT_YDD("Model .ydd", ".ydd models"),
    FMT_YFT("Model .yft", ".yft models"),
    FMT_YTD("Tekstur .ytd", ".ytd textures"),
    FMT_YMT("Outfit .ymt", ".ymt outfits"),
    FMT_XML("XML / .meta", "XML / .meta"),
    UPPER("Badan atas (uppr/jbib)", "Upper body (uppr/jbib)"),
    HOODIE("Hoodie", "Hoodie"),
    PANTS("Celana (lowr)", "Pants (lowr)"),
    SHOES("Sepatu (feet)", "Shoes (feet)"),
    ACCESSORY("Aksesori (accs)", "Accessories (accs)"),
    HEAD("Kepala (head)", "Head (head)"),
    HAND("Tangan (hand)", "Hands (hand)"),
    HAIR("Rambut (hair)", "Hair (hair)"),
    BEARD("Janggut (berd)", "Beard (berd)"),
    TATTOO("Tato (tat)", "Tattoo (tat)"),
    EYES("Mata (p_eyes)", "Eyes (p_eyes)"),
    EARS("Telinga (p_ears)", "Ears (p_ears)"),
    MOUTH("Mulut (p_mouth)", "Mouth (p_mouth)"),
    TEETH("Gigi (teef)", "Teeth (teef)"),
    WRIST("Pergelangan (p_wrist)", "Wrist (p_wrist)"),
    HIP("Pinggang (p_hip)", "Hip (p_hip)"),
    VEST("Rompi (task)", "Vest (task)"),
    DECAL("Dekorasi (decl)", "Decals (decl)"),
    RPF("Arsip RPF", "RPF archives");

    fun label(english: Boolean): String = if (english) labelEn else labelId

    /**
     * True bila [fileName] termasuk jenis ini. Folder hanya tampil
     * di Semua jenis, supaya filter jenis benar-benar hanya
     * menampilkan file jenis itu di folder yang sedang dibuka.
     */
    fun matches(fileName: String, isDirectory: Boolean = false): Boolean {
        if (this == ALL) return true
        if (isDirectory) return false
        val name = fileName.lowercase(Locale.US)
        if (this == RPF) return name.endsWith(".rpf")
        when (this) {
            FMT_YDR -> return name.endsWith(".ydr")
            FMT_YDD -> return name.endsWith(".ydd")
            FMT_YFT -> return name.endsWith(".yft")
            FMT_YTD -> return name.endsWith(".ytd")
            FMT_YMT -> return name.endsWith(".ymt")
            FMT_XML -> return name.endsWith(".xml") ||
                name.endsWith(".meta")
            else -> Unit
        }
        val base = name.substringBeforeLast('.', name)
        val tokens = base.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        fun has(vararg codes: String): Boolean =
            tokens.any { token ->
                codes.any { code ->
                    token == code ||
                        (token.startsWith(code) &&
                            token.drop(code.length).all { it.isDigit() })
                }
            }
        fun prop(code: String): Boolean {
            // Prop ped: p_head, p_eyes, p_lwrist, ...
            for (i in 0 until tokens.size - 1) {
                if (tokens[i] == "p" && tokens[i + 1] == code) return true
            }
            return base.startsWith("p_$code")
        }
        return when (this) {
            // Format dan RPF sudah ditangani di atas.
            ALL, RPF, FMT_YDR, FMT_YDD, FMT_YFT,
            FMT_YTD, FMT_YMT, FMT_XML -> true
            // Hoodie biasanya file uppr/jbib bernama hood: jenis
            // hoodie menang dari badan atas, dan badan atas tidak
            // ikut menampilkan hoodie.
            HOODIE -> tokens.any { it.startsWith("hood") }
            UPPER -> (has("uppr", "jbib")) &&
                tokens.none { it.startsWith("hood") }
            PANTS -> has("lowr")
            SHOES -> has("feet")
            ACCESSORY -> has("accs")
            HEAD -> has("head") || prop("head")
            HAND -> has("hand")
            HAIR -> has("hair")
            BEARD -> has("berd")
            TATTOO -> has("tat", "tattoo")
            EYES -> prop("eyes") || has("eyes")
            EARS -> prop("ears") || has("ears")
            MOUTH -> prop("mouth")
            TEETH -> has("teef")
            WRIST -> prop("lwrist") || prop("rwrist") || has("wrist")
            HIP -> prop("hip")
            VEST -> has("task")
            DECAL -> has("decl")
        }
    }

    companion object {
        /** Jenis pertama yang cocok selain Semua jenis, untuk uji. */
        fun classify(fileName: String, isDirectory: Boolean = false): ClothingFilter =
            values().firstOrNull {
                it != ALL && !it.name.startsWith("FMT_") &&
                    it.matches(fileName, isDirectory)
            } ?: ALL
    }
}
