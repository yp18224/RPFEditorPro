package com.example.rpfeditor

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.system.Os
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.InputType
import android.text.TextWatcher
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.util.TypedValue
import android.view.View
import android.util.Xml
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.HorizontalScrollView
import android.widget.ProgressBar
import android.widget.Switch
import android.widget.EditText
import android.widget.LinearLayout
import android.media.ExifInterface
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.StringReader
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.Executors


// ===== Pilihan bahasa Indonesia/Inggris (v14) =====
// Semua teks UI ditulis dalam Bahasa Indonesia di kode; saat mode
// Inggris aktif, Lang.tr menerjemahkannya di titik tampil
// (TrTextView/TrEditText/dialog/toast). Nama file/path tidak diubah:
// label pendek hanya diterjemahkan bila sama persis satu string utuh,
// sisanya frasa kalimat yang spesifik.

// ===== Pilihan tema gelap/terang (v0.7.26) =====
// Palet UI ditulis sebagai warna tema gelap di kode; Theme.c
// memetakannya ke padanan terang bila tema terang dipilih.
// Pilihan tersimpan dan langsung berlaku: pohon view yang sudah
// tampil diwarnai ulang dari palet yang sama tanpa restart.
internal object Theme {
    var light: Boolean = false

    // v0.7.62: warna aksen bebas pilihan pengguna
    // (bawaan ungu 124,58,237), tersimpan. Semua warna
    // ungu palet di bawah dipetakan dari warna ini.
    var accent: Int = Color.rgb(0, 178, 198)
    val defaultAccent: Int = Color.rgb(0, 178, 198)

    private fun blend(color: Int, other: Int, amount: Float): Int {
        fun ch(a: Int, b: Int) = (a + (b - a) * amount).toInt()
            .coerceIn(0, 255)
        return Color.rgb(
            ch(Color.red(color), Color.red(other)),
            ch(Color.green(color), Color.green(other)),
            ch(Color.blue(color), Color.blue(other))
        )
    }

    /** Varian aksen: 0 aksen, 1 teks, 2 teks muda,
     *  3 teks paling muda, 4 latar ikon, 5 kartu terpilih. */
    fun accentVariant(kind: Int, base: Int, lightMode: Boolean): Int {
        if (base == defaultAccent) {
            return when (kind) {
                0 -> base
                1 -> if (lightMode) Color.rgb(109, 40, 217)
                    else Color.rgb(167, 139, 250)
                2 -> if (lightMode) Color.rgb(109, 40, 217)
                    else Color.rgb(196, 181, 253)
                3 -> if (lightMode) Color.rgb(76, 29, 149)
                    else Color.rgb(221, 214, 254)
                4 -> if (lightMode) Color.rgb(237, 233, 255)
                    else Color.rgb(76, 29, 149)
                else -> if (lightMode) Color.rgb(237, 233, 255)
                    else Color.rgb(42, 36, 64)
            }
        }
        return when (kind) {
            0 -> base
            1 -> if (lightMode) blend(base, Color.BLACK, 0.15f)
                else blend(base, Color.WHITE, 0.35f)
            2 -> if (lightMode) blend(base, Color.BLACK, 0.15f)
                else blend(base, Color.WHITE, 0.55f)
            3 -> if (lightMode) blend(base, Color.BLACK, 0.40f)
                else blend(base, Color.WHITE, 0.75f)
            4 -> if (lightMode) blend(base, Color.WHITE, 0.88f)
                else blend(base, Color.BLACK, 0.40f)
            else -> if (lightMode) blend(base, Color.WHITE, 0.88f)
                else blend(Color.rgb(17, 19, 24), base, 0.30f)
        }
    }

    fun accentVariant(kind: Int): Int =
        accentVariant(kind, accent, light)

    /** Teks di atas tombol aksen: putih atau gelap,
     *  dipilih yang terbaca untuk warna aksen bebas. */
    fun onAccent(base: Int = accent): Int {
        val lum = (0.299 * Color.red(base) +
            0.587 * Color.green(base) +
            0.114 * Color.blue(base)) / 255.0
        return if (lum > 0.62) Color.rgb(15, 23, 42) else Color.WHITE
    }

    // pasangan (gelap -> terang)
    private val pairs = listOf(
        Triple(17, 19, 24) to Triple(245, 247, 250),      // latar utama
        Triple(26, 30, 40) to Triple(255, 255, 255),      // permukaan/kartu
        Triple(13, 15, 20) to Triple(241, 245, 249),      // input/editor
        Triple(23, 27, 36) to Triple(248, 250, 252),
        Triple(29, 33, 43) to Triple(237, 233, 255),      // chip versi
        Triple(35, 39, 51) to Triple(226, 232, 240),      // tombol non-aksen
        Triple(38, 44, 58) to Triple(203, 213, 225),      // garis tepi
        Triple(42, 36, 64) to Triple(237, 233, 255),      // kartu terpilih
        Triple(242, 243, 247) to Triple(15, 23, 42),      // teks utama
        Triple(226, 232, 240) to Triple(30, 41, 59),
        Triple(203, 213, 225) to Triple(51, 65, 85),
        Triple(154, 163, 178) to Triple(71, 85, 105),     // teks sekunder
        Triple(139, 148, 167) to Triple(100, 116, 139),   // teks redup/hint
        Triple(167, 139, 250) to Triple(109, 40, 217),    // aksen teks/kredit
        Triple(196, 181, 253) to Triple(109, 40, 217),
        Triple(221, 214, 254) to Triple(76, 29, 149),
        Triple(248, 113, 113) to Triple(220, 38, 38),     // bahaya
        Triple(69, 10, 10) to Triple(254, 226, 226),      // chip DIHAPUS
        Triple(252, 165, 165) to Triple(185, 28, 28),
        Triple(20, 83, 45) to Triple(220, 252, 231),      // chip BARU
        Triple(134, 239, 172) to Triple(21, 128, 61),
        Triple(69, 26, 3) to Triple(255, 237, 213),       // chip DIUBAH/folder
        Triple(253, 186, 116) to Triple(194, 65, 12),
        Triple(76, 29, 149) to Triple(237, 233, 255),     // ikon rpf
        Triple(49, 46, 129) to Triple(224, 231, 255),     // ikon ydd
        Triple(22, 78, 99) to Triple(224, 242, 254),      // ikon ytd
        Triple(74, 4, 78) to Triple(250, 232, 255),       // ikon ymt
        Triple(80, 7, 36) to Triple(255, 228, 230),       // ikon yft
        Triple(51, 65, 85) to Triple(226, 232, 240)       // ikon lain
        ,
        // v0.8.2: palet gelap teal contoh UI 1; pasangan terang
        // sama seperti palet lama agar tema terang tidak berubah.
        Triple(3, 26, 34) to Triple(245, 247, 250),
        Triple(8, 42, 54) to Triple(255, 255, 255),
        Triple(5, 32, 42) to Triple(241, 245, 249),
        Triple(7, 38, 50) to Triple(248, 250, 252),
        Triple(10, 52, 64) to Triple(237, 233, 255),
        Triple(10, 48, 60) to Triple(226, 232, 240),
        Triple(18, 90, 105) to Triple(203, 213, 225),
        Triple(168, 196, 205) to Triple(71, 85, 105),
        Triple(130, 165, 175) to Triple(100, 116, 139),
        Triple(240, 253, 255) to Triple(240, 253, 255)
    )

    private fun rgb(t: Triple<Int, Int, Int>): Int =
        Color.rgb(t.first, t.second, t.third)

    /** Warna palet: nilai gelap di kode, padanan terang bila aktif. */
    fun c(r: Int, g: Int, b: Int): Int {
        // v0.7.62: warna ungu palet mengikuti aksen bebas.
        when (Triple(r, g, b)) {
            Triple(124, 58, 237) -> return accentVariant(0)
            Triple(167, 139, 250) -> return accentVariant(1)
            Triple(196, 181, 253) -> return accentVariant(2)
            Triple(221, 214, 254) -> return accentVariant(3)
            Triple(76, 29, 149) -> return accentVariant(4)
            Triple(42, 36, 64) -> return accentVariant(5)
        }
        if (!light) {
            // v0.8.2: warna gelap lama dipetakan ke teal gelap
            // contoh UI 1 (modern gelap); tema terang tetap.
            return when (Triple(r, g, b)) {
                Triple(17, 19, 24) -> Color.rgb(3, 26, 34)
                Triple(26, 30, 40) -> Color.rgb(8, 42, 54)
                Triple(13, 15, 20) -> Color.rgb(5, 32, 42)
                Triple(23, 27, 36) -> Color.rgb(7, 38, 50)
                Triple(29, 33, 43) -> Color.rgb(10, 52, 64)
                Triple(35, 39, 51) -> Color.rgb(10, 48, 60)
                Triple(38, 44, 58) -> Color.rgb(18, 90, 105)
                Triple(154, 163, 178) -> Color.rgb(168, 196, 205)
                Triple(139, 148, 167) -> Color.rgb(130, 165, 175)
                else -> Color.rgb(r, g, b)
            }
        }
        val hit = pairs.firstOrNull { it.first == Triple(r, g, b) }
        return if (hit != null) rgb(hit.second) else Color.rgb(r, g, b)
    }

    /** Teks utama (putih di tema gelap, gelap di tema terang). */
    fun text(): Int = if (light) Color.rgb(15, 23, 42) else Color.WHITE

    /** Lapisan overlay progres. */
    fun overlay(): Int =
        if (light) Color.argb(179, 245, 247, 250)
        else Color.argb(179, 17, 19, 24)

    /** Petakan warna yang sudah terpasang ke tema tujuan. */
    fun remap(color: Int, toLight: Boolean): Int {
        // v0.7.62: varian aksen bebas ikut berganti tema.
        for (kind in 0..5) {
            if (color == accentVariant(kind, accent, !toLight)) {
                return accentVariant(kind, accent, toLight)
            }
        }
        if (toLight && color == Color.WHITE) return Color.rgb(15, 23, 42)
        if (!toLight && color == Color.rgb(15, 23, 42)) return Color.WHITE
        for ((dark, lightC) in pairs) {
            if (toLight && color == rgb(dark)) return rgb(lightC)
            // Kembali ke gelap lewat c() agar dapat warna teal baru.
            if (!toLight && color == rgb(lightC)) {
                return c(dark.first, dark.second, dark.third)
            }
        }
        return color
    }
}

internal object Lang {
    var en: Boolean = false
    private val textViews =
        Collections.newSetFromMap(WeakHashMap<TrTextView, Boolean>())
    private val editTexts =
        Collections.newSetFromMap(WeakHashMap<TrEditText, Boolean>())

    fun register(view: TrTextView) { textViews.add(view) }
    fun register(view: TrEditText) { editTexts.add(view) }

    fun refreshAll() {
        textViews.toList().forEach { it.refreshLang() }
        editTexts.toList().forEach { it.refreshLang() }
    }

    /** Hint EditText tidak bisa di-override (setHint final), jadi
     *  diterjemahkan dua arah dari teks hint yang sedang tampil. */
    fun trHint(current: String): String {
        if (en) return tr(current)
        return exact.entries.firstOrNull { it.value == current }?.key ?: current
    }

    fun tr(text: String): String {
        if (!en || text.isEmpty()) return text
        exact[text]?.let { return it }
        var out = text
        out = out.replace(Regex("^Arsip (?=\\S)"), "Archive ")
        for ((id, enText) in sortedPhrases) {
            if (out.contains(id)) out = out.replace(id, enText)
        }
        return out
    }

    private val exact = mapOf(
        "BATAL" to "CANCEL",
        "Lihat 3D" to "View 3D",
        "📁 RPF Editor" to "📁 RPF Editor",
        "⬢ Editor 3D" to "⬢ 3D Editor",
        "🔄 Konversi" to "🔄 Convert",
        "RPF Editor" to "RPF Editor",
        "Konversi" to "Convert",
        "Konversi DLC" to "DLC Convert",
        "Editor 3D" to "3D Editor",
        "Kelola & edit isi file RPF" to "Manage & edit RPF file contents",
        "Konversi ped jadi dlc.rpf" to "Convert a ped into dlc.rpf",
        "Lihat & edit model 3D" to "View & edit 3D models",
        "Daftar File" to "File List",
        "Kelola & edit isi\nfile RPF" to "Manage & edit\nRPF file contents",
        "Konversi ped jadi\ndlc.rpf" to "Convert a ped into\ndlc.rpf",
        "Lihat & edit\nmodel 3D" to "View & edit\n3D models",
        "Penyimpanan" to "Storage",
        "☰ Pilihan" to "☰ Options",
        "🎚\nFilter" to "🎚\nFilter",
        "⌕  Cari file…" to "⌕  Search files…",
        "Bahasa aplikasi" to "App language",
        "Lihat apa yang baru" to "See what's new",
        "✨ Lihat apa yang baru" to "✨ See what's new",
        "▣  Buka RPF" to "▣  Open RPF",
        "＋ Tambah file" to "＋ Add file",
        "📁 Buka RPF" to "📁 Open RPF",
        "🔍 Cari file…" to "🔍 Search files…",
        "• Ikon kubus dibuat sama seperti contoh modern gelap teal: rangka kubus tebal bercahaya dengan kubus besar di tengahnya. Tiga menu RPF Editor, Konversi DLC, dan Editor 3D diperkecil lagi dan keterangannya tampil penuh tidak terpotong, tombol aksi di bawah daftar file kini dua per baris agar tidak terpotong di tepi layar, jadi fokus tetap ke isi file. Tulisan Credit dan YouTube tetap bisa diklik, dan tema terang/gelap, background foto galeri, serta warna aksen bebas tetap ada." to
            "• The cube icon now matches the modern dark teal example: a thick glowing cube frame with a large cube in the middle. The RPF Editor, Konversi DLC, and Editor 3D menus are smaller again with captions fully visible and never cut off, and the action buttons under the file list now sit two per row so nothing is cut off at the screen edge, keeping the focus on the file contents. The Credit and YouTube lines are still tappable, and light/dark theme, gallery photo background, and free accent color are still there.",
        "• Tampilan utama dibuat jauh lebih mirip contoh modern gelap teal yang dipilih: judul RPF Editor Pro berwarna cyan-putih-cyan, latar teal bergelombang, tiga kartu menu besar berkaca, pencarian dan tombol Filter ringkas, kartu file seperti contoh, dan kartu Penyimpanan di atas tombol bawah. Baris bahasa dan Menu pilihan dipindah agar layar bersih; bahasa kini di dalam Menu pilihan. Tulisan Credit dan YouTube tetap bisa diklik, dan tema terang/gelap, background foto galeri, serta warna aksen bebas tetap ada. Pilihan warna aksen kini benar-benar mengubah warna utama tampilan: ikon kubus, judul, kartu menu terpilih, chip, dan tombol Buka RPF mengikuti warna aksen yang dipilih." to
            "• The main screen now looks much closer to the chosen modern dark teal example: a cyan-white-cyan RPF Editor Pro title, a wavy teal background, three large glass menu cards, a compact search field and Filter button, example-style file cards, and a Storage card above the bottom buttons. The language row and Options were moved so the screen stays clean; language is now inside Options. The Credit and YouTube lines are still tappable, and light/dark theme, gallery photo background, and free accent color are still there. The accent color choice now really changes the main screen colors: the cube icon, title, selected menu card, chips, and Open RPF button follow the chosen accent color.",
        "• Tampilan utama dibuat semirip mungkin dengan contoh modern gelap teal: ikon kubus teal seperti contoh, tiga kartu menu besar dengan ikon dan keterangan dua baris penuh (kartu tengah kini bertuliskan Konversi DLC), baris Daftar File bersih dengan chip jumlah file, kartu Penyimpanan ringkas seperti contoh, dan tombol Buka RPF teal-cyan. Tulisan Credit dan YouTube tetap bisa diklik, tombol Pilihan pindah ke bawah nomor versi, dan tema terang/gelap, background foto galeri, serta warna aksen bebas tetap ada. Pilihan warna aksen kini benar-benar mengubah warna utama tampilan: ikon kubus, judul, kartu menu terpilih, chip, dan tombol Buka RPF mengikuti warna aksen yang dipilih." to
            "• The main screen now matches the modern dark teal example as closely as possible: a teal cube icon like the example, three large menu cards with icons and full two-line captions (the middle card now reads Konversi DLC), a clean File List row with a file-count chip, a compact Storage card like the example, and a teal-cyan Open RPF button. The Credit and YouTube lines are still tappable, the Options button moved under the version number, and light/dark theme, gallery photo background, and free accent color are still there. The accent color choice now really changes the main screen colors: the cube icon, title, selected menu card, chips, and Open RPF button follow the chosen accent color.",
        "🔄 Konversi Ped jadi dlc.rpf" to "🔄 Convert Ped to dlc.rpf",
        "Ubah file ped .ydd, .ytd, .ymt, dan .yft menjadi dlc.rpf untuk folder dlcpacks, seperti dlc Misaki yang sudah terbukti aman di game. Pilih file ped-nya, periksa nama ped, lalu simpan ke folder dlcpacks. Sesudah itu tambahkan baris dlclist.xml yang ditampilkan aplikasi dan backup dlclist.xml aslimu dulu." to
            "Turn ped .ydd, .ytd, .ymt, and .yft files into a dlc.rpf for the dlcpacks folder, like the Misaki dlc already proven safe in game. Pick the ped files, check the ped name, then save into the dlcpacks folder. Afterwards add the dlclist.xml line the app shows, and back up your original dlclist.xml first.",
        "📂 Pilih file ped (.ydd .ytd .ymt .yft)" to "📂 Pick ped files (.ydd .ytd .ymt .yft)",
        "Nama ped (dipakai di game):" to "Ped name (used in game):",
        "👩 Ped perempuan" to "👩 Female ped",
        "👨 Ped laki-laki" to "👨 Male ped",
        "💾 Simpan ke folder dlcpacks" to "💾 Save to dlcpacks folder",
        "💾 Simpan dlc.rpf saja" to "💾 Save dlc.rpf only",
        "Belum ada file ped dipilih. Ketuk tombol Pilih file ped, lalu pilih file .ydd, .ytd, .ymt, dan .yft ped yang sama sekaligus." to
            "No ped files picked yet. Tap Pick ped files, then pick the .ydd, .ytd, .ymt, and .yft of the same ped together.",
        "⬢ Editor 3D Kendaraan & Ped" to "⬢ 3D Vehicle & Ped Editor",
        "Menu khusus penampil dan editor 3D, terpisah dari menu RPF Editor. Buka dlc.rpf kendaraan atau ped, isinya dibaca otomatis sampai ke arsip di dalamnya. Ketuk file .yft atau .ydd untuk melihat 3D full dengan tekstur dari .ytd-nya, ketuk file .ytd untuk mengedit isi teksturnya." to
            "A dedicated 3D viewer and editor menu, separate from the RPF Editor menu. Open a vehicle or ped dlc.rpf and its contents are read automatically down into the archive inside it. Tap a .yft or .ydd file to see it in full 3D with its .ytd textures, tap a .ytd file to edit its textures.",
        "Buka RPF kendaraan / ped" to "Open vehicle / ped RPF",
        "⇩ Ekstrak .yft" to "⇩ Extract .yft",
        "⇄ Replace .yft" to "⇄ Replace .yft",
        "⇩ Ekstrak .ydd" to "⇩ Extract .ydd",
        "⇄ Replace .ydd" to "⇄ Replace .ydd",
        "⇩ Ekstrak tekstur .ytd" to "⇩ Extract .ytd textures",
        "⇄ Replace tekstur .ytd" to "⇄ Replace .ytd textures",
        "✏️ Edit isi tekstur .ytd" to "✏️ Edit .ytd textures",
        "← Tutup 3D" to "← Close 3D",
        "Geser satu jari untuk memutar, cubit dua jari untuk zoom" to "Drag with one finger to rotate, pinch with two fingers to zoom",
        "TUTUP" to "CLOSE",
        "TERAPKAN" to "APPLY",
        "TAMBAHKAN" to "ADD",
        "HAPUS" to "DELETE",
        "BUANG" to "DISCARD",
        "BUANG & KEMBALI" to "DISCARD & GO BACK",
        "TETAP EDIT" to "KEEP EDITING",
        "TIMPA & SIMPAN" to "OVERWRITE & SAVE",
        "AKTIFKAN & SIMPAN" to "ENABLE & SAVE",
        "SIMPAN MANUAL SAJA" to "SAVE MANUALLY ONLY",
        "SIMPAN KE ARSIP INDUK" to "SAVE TO PARENT ARCHIVE",
        "SIMPAN PERUBAHAN (TIMPA RPF INI)" to "SAVE CHANGES (OVERWRITE THIS RPF)",
        "Simpan" to "Save",
        "Rapikan" to "Format",
        "Periksa" to "Check",
        "Berikutnya" to "Next",
        "Buka RPF" to "Open RPF",
        "＋ Tambah file" to "＋ Add file",
        "＋ Tambah folder" to "＋ Add folder",
        "Tambah folder" to "Add folder",
        "＋ Buat folder baru" to "＋ Create new folder",
        "Buat folder baru" to "Create new folder",
        "▣ Tambah folder dari penyimpanan" to "▣ Add folder from storage",
        "Tambah folder dari penyimpanan" to "Add folder from storage",
        "Konfirmasi tambah folder" to "Confirm add folder",
        "BUAT FOLDER" to "CREATE FOLDER",
        "Nama folder" to "Folder name",
        "Folder baru" to "New folder",
        "Hapus folder baru" to "Remove new folder",
        "Ubah nama folder" to "Rename folder",
        "Ubah nama file" to "Rename file",
        "Nama baru" to "New name",
        "UBAH NAMA" to "RENAME",
        "← Batal" to "← Cancel",
        "Cari file…" to "Search files…",
        "Cari file di folder ini" to "Search files in this folder",
        "Filter jenis file" to "File type filter",
        "Pilih jenis file yang ditampilkan di folder ini. Pencarian nama file tetap berjalan bersamaan." to
            "Choose which file type to show in this folder. File name search still works together with it.",
        "Tampilkan lebih banyak tekstur" to "Show more textures",
        "Cari teks di XML…" to "Search text in XML…",
        "Cari teks di editor XML" to "Search text in the XML editor",
        "Isi file XML" to "XML file contents",
        "Cubit dua jari untuk zoom teks" to "Pinch with two fingers to zoom the text",
        "✏️ Edit / salin teks" to "✏️ Edit / copy text",
        "👁 Lihat bebas" to "👁 Free view",
        "Mode lihat bebas: geser satu jari untuk bergerak, cubit dua jari untuk zoom" to
            "Free view mode: drag with one finger to move, pinch with two fingers to zoom",
        "Mode edit: ketuk teks untuk edit / salin, cubit dua jari untuk zoom" to
            "Edit mode: tap the text to edit / copy, pinch with two fingers to zoom",
        "Replace langsung tersimpan" to "Replacements save automatically",
        "Belum ada file RPF dipilih" to "No RPF file selected yet",
        "Versi 0.9.9" to "Version 0.9.9",
        "Versi 0.9.9 — lihat apa yang baru" to
            "Version 0.9.9 — see what's new",
        "✨ Apa yang baru di v0.9.9" to "✨ What's new in v0.9.9",
        "☰ Menu aksi file" to "☰ File actions menu",
        "Menu aksi file" to "File actions menu",
        "• File .ytd dan .ydd yang model atau formatnya belum dikenal aplikasi kini tidak lagi dilewati walau konversi ON: file dipasang apa adanya dan ditandai jelas di hasil import sebagai model belum dikenal. File yang sudah dikenal tetap dikonversi seperti biasa." to
            "• .ytd and .ydd files whose model or format the app does not recognize yet are no longer skipped even with conversion ON: the file is installed as-is and clearly marked in the import result as an unrecognized model. Files that are recognized still convert as usual.",
        "📦 Model belum dikenal dipasang apa adanya" to
            "📦 Unrecognized model installed as-is",
        "Model atau format belum dikenal aplikasi — dipasang apa adanya, tidak dilewati" to
            "Model or format not recognized by the app yet — installed as-is, not skipped",
        "• Menu Konversi baru di antara RPF Editor dan Editor 3D: ubah file ped .ydd, .ytd, .ymt, dan .yft menjadi dlc.rpf untuk folder dlcpacks, mengikuti pola dlc Misaki yang sudah terbukti aman di game. Pilih file ped-nya sekaligus, periksa nama ped dan pilihan perempuan/laki-laki, lalu simpan ke folder dlcpacks atau simpan dlc.rpf-nya saja. Aplikasi menampilkan baris dlclist.xml yang perlu ditambahkan; backup dlclist.xml asli dulu. Baris menu utama diperkecil sedikit supaya isi di bawahnya lebih jelas." to
            "• New Convert menu between RPF Editor and 3D Editor: turn ped .ydd, .ytd, .ymt, and .yft files into a dlc.rpf for the dlcpacks folder, following the Misaki dlc pattern already proven safe in game. Pick the ped files together, check the ped name and female/male choice, then save to the dlcpacks folder or save the dlc.rpf only. The app shows the dlclist.xml line to add; back up your original dlclist.xml first. The main menu row is slightly smaller so the content below is clearer.",
        "• Editor 3D: kaca mobil kini jernih tembus pandang sehingga interior terlihat, tidak lagi putih pekat seperti fk8 di versi sebelumnya. Ban dan pelek pengganti kini sebesar roda asli kendaraan (dari vehicles.meta dlc-nya), dinding ban bertekstur dan berhuruf, pelek lima jari-jari dengan cakram rem di belakangnya. Ada tombol Warna untuk mengganti kombinasi warna cat dari carvariations.meta dlc dan tombol Livery untuk mengganti varian livery sign dari .ytd, jadi warna dan livery bisa dilihat semua. Cat, kaca, dan pelek kini berkilau, menu penampil diperkecil lagi supaya model lebih jelas. Editor 3D masih tahap pengembangan, beberapa file mod mungkin belum tampil sempurna, dan tekstur bersama yang tidak ada di dlc mungkin tampil polos." to
            "• 3D Editor: car glass is now clear and translucent so the interior shows through, no longer solid white like the fk8 in the previous version. Substitute tyres and rims now match the vehicle's real wheel size (from its dlc vehicles.meta), with textured lettered tyre sidewalls and five-spoke rims with brake discs behind them. A Color button cycles the paint combinations from the dlc carvariations.meta and a Livery button cycles the sign livery variants from the .ytd, so every color and livery can be seen. Paint, glass, and rims now shine, and the viewer menu is smaller again so the model is clearer. The 3D Editor is still in development, some mod files may not display perfectly yet, and shared textures that are not in the dlc may appear plain.",
        "• Pop up apa yang baru ini: muncul sekali saat pertama membuka versi terbaru, dan bisa dilihat lagi dengan menekan nomor versi di tampilan utama." to
            "• This what's-new pop-up: it appears once when you first open a new version, and you can see it again by tapping the version number on the main screen.",
        "• Background aplikasi bisa dipilih dari foto galeri, dan warna aksen bisa diubah bebas. Atur di Menu pilihan." to
            "• The app background can be chosen from a gallery photo, and the accent color can be changed freely. Set them in Options.",
        "• Penyempurnaan prop helm: mod helm PC native seperti Shark kini terdeteksi otomatis dan dipasang apa adanya tanpa konversi .ydd, karena terbukti tampil dan tidak crash apa adanya; tekstur .ytd tetap mengikuti pilihan konversinya. Mod helm karakter MP seperti Nexx tetap disesuaikan otomatis mengikuti slot topi karakter utama (Franklin, Michael, Trevor) saat konversi .ytd dan .ydd ON. Lapisan kaca helm tertentu mungkin masih tampil hitam dan berkedip; penyempurnaannya masih berlanjut." to
            "• Helmet prop improvements: native PC helmet mods such as Shark are now detected automatically and installed as-is without .ydd conversion, because they are proven to appear and not crash as-is; .ytd textures still follow their own conversion choice. MP character helmet mods such as Nexx are still adjusted automatically to follow the main character's hat slot (Franklin, Michael, Trevor) when .ytd and .ydd conversion are ON. Some helmet visor layers may still appear black and flicker; improvements are ongoing.",
        "• Varian warna tekstur tambahan yang namanya ambigu kini ditambahkan ke folder yang dibuka, tidak lagi dilewati." to
            "• Extra texture color variants with ambiguous names are now added to the opened folder instead of being skipped.",
        "• Perbaikan file yang dilewati: mod pakaian dengan tekstur tertanam besar (seperti uppr_009) kini berhasil dikonversi, dan mod helm ringkas satu bahan seperti p_head_014 terdeteksi otomatis dipasang apa adanya tanpa konversi .ydd agar tidak terlewati dan replace berhasil; tekstur .ytd tetap mengikuti pilihan konversinya." to
            "• Skipped-file fixes: clothing mods with large embedded textures (such as uppr_009) now convert successfully, and compact single-material helmet mods such as p_head_014 are detected automatically and installed as-is without .ydd conversion so they are not skipped and replacement succeeds; .ytd textures still follow their own conversion choice.",
        "⚠️ Selalu backup file RPF" to "⚠️ Always back up your RPF file",
        "Sebelum import atau replace, salin dulu backup file RPF asli yang belum di-mod. Kalau mod gagal memuat atau crash, kembalikan backup itu lalu import lagi dengan konversi .ytd dan .ydd ON." to
            "Before importing or replacing, copy a backup of the original unmodded RPF file first. If a mod fails to load or crashes, restore that backup and import again with .ytd and .ydd conversion ON.",
        "📌 Panduan ON/OFF konversi .ytd dan .ydd:" to
            "📌 .ytd and .ydd conversion ON/OFF guide:",
        "➡️ Import file mod tanpa aktifkan konversi." to
            "➡️ Import the mod file without enabling conversion.",
        "➡️ Jika mod gagal memuat/crash/terpotong gunakan file backup rpf yang belum di mod kemudian import mod dan aktifkan konversi ytd dan yddnya." to
            "➡️ If the mod fails to load/crashes/is cut off, use the unmodded rpf backup file, then import the mod and enable the ytd and ydd conversion.",
        "☕ Dukung pengembangan aplikasi lewat Saweria:" to
            "☕ Support the app's development via Saweria:",
        "Buka Saweria" to "Open Saweria",
        "Pilih arsip RPF7 NONE/OPEN untuk mulai. Buat cadangan sebelum mengedit." to
            "Choose a NONE/OPEN RPF7 archive to start. Make a backup before editing.",
        "DIHAPUS" to "DELETED",
        "BARU" to "NEW",
        "DIUBAH" to "CHANGED",
        "Arsip RPF" to "RPF Archive",
        "Meta XML" to "XML Meta",
        "← Arsip induk" to "← Parent archive",
        "⌂ Arsip" to "⌂ Archive",
        "Folder utama arsip." to "Archive root folder.",
        "Kembali ke daftar utama arsip." to "Back to the archive root.",
        "Auto rebuild sedang berjalan" to "Auto rebuild is running",
        "Auto rebuild aktif" to "Auto rebuild on",
        "Auto rebuild nonaktif" to "Auto rebuild off",
        "Konversi .ytd PC ke Android" to "Convert PC .ytd to Android",
        "Konversi .ydd PC ke Android" to "Convert PC .ydd to Android",
        "Konversi .ydd PC ke Android aktif, model .ydd PC dikonversi" to "PC .ydd conversion on, PC .ydd models are converted",
        "Konversi .ydd PC ke Android nonaktif, model .ydd dipasang apa adanya" to "PC .ydd conversion off, .ydd models are installed as-is",
        "☰ Menu pilihan" to "☰ Options",
        "Tema aplikasi" to "App theme",
        "Tema gelap" to "Dark theme",
        "Tema terang" to "Light theme",
        "Tema gelap aktif" to "Dark theme on",
        "Tema terang aktif" to "Light theme on",
        "☀ Tema terang" to "☀ Light theme",
        "☾ Tema gelap" to "☾ Dark theme",
        "Mode malam aktif, ketuk untuk tema terang" to
            "Night mode on, tap for light theme",
        "Mode terang aktif, ketuk untuk tema gelap" to
            "Light mode on, tap for dark theme",
        "Logo RPF Editor Pro" to "RPF Editor Pro logo",
        "Background aplikasi" to "App background",
        "Pilih foto background dari galeri" to "Choose background photo from gallery",
        "Hapus foto background" to "Remove background photo",
        "Foto background aktif dari galeri" to "Gallery background photo is on",
        "Belum ada foto background, memakai warna tema" to
            "No background photo yet, using the theme color",
        "Foto diberi lapisan tema agar tulisan tetap terbaca." to
            "The photo gets a theme overlay so text stays readable.",
        "Foto background terpasang." to "Background photo applied.",
        "Foto background dihapus." to "Background photo removed.",
        "Gagal memasang foto background" to "Failed to apply background photo",
        "Warna aksen aplikasi" to "App accent color",
        "Warna aksen bawaan teal bisa diganti bebas. Geser merah, hijau, biru lalu terapkan, atau pilih warna cepat di bawah." to
            "The default purple can be changed freely. Slide red, green, blue then apply, or pick a quick color below.",
        "Merah" to "Red",
        "Hijau" to "Green",
        "Biru" to "Blue",
        "Contoh tombol aksen" to "Accent button preview",
        "Terapkan warna aksen" to "Apply accent color",
        "Warna aksen diganti." to "Accent color changed.",
        "Ungu" to "Purple",
        "Biru tua" to "Blue",
        "Toska" to "Teal",
        "Hijau tua" to "Green",
        "Kuning" to "Yellow",
        "Oranye" to "Orange",
        "Merah tua" to "Red",
        "Pink" to "Pink",
        "Menu pilihan" to "Options",
        "Bersihkan cache" to "Clear cache",
        "Entry terenkripsi AES" to "AES-encrypted entries",
        "Impor kunci AES RPF" to "Import RPF AES key",
        "Lepaskan kunci AES" to "Remove AES key",
        "Lepaskan kunci AES?" to "Remove the AES key?",
        "Kunci AES yang tersimpan di aplikasi akan dihapus. Entry terenkripsi AES tidak bisa dibuka lagi sampai kunci diimpor kembali. Aplikasi tetap berjalan." to
            "The AES key stored in the app will be deleted. AES-encrypted entries cannot be opened again until the key is imported again. The app still works.",
        "LEPASKAN" to "REMOVE",
        "BATAL" to "CANCEL",
        "Kunci AES dilepas. Aplikasi tetap berjalan." to
            "AES key removed. The app still works.",
        "Abaikan jika tidak memiliki kunci, aplikasi tetap berjalan." to
            "Ignore this if you do not have a key, the app still works.",
        "Kunci AES sudah diimpor. Entry terenkripsi AES bisa dibuka, diekstrak, dan diedit." to
            "AES key imported. AES-encrypted entries can be opened, extracted, and edited.",
        "Kunci AES belum diimpor. Entry terenkripsi hanya bisa dibuka bila datanya sudah plaintext. Impor kunci dari instalasimu sendiri untuk dekripsi AES." to
            "No AES key imported. Encrypted entries only open if their data is already plaintext. Import the key from your own installation for AES decryption.",
        "Cache file sementara: " to "Temporary file cache: ",
        "Cache dibersihkan, bebas " to "Cache cleared, freed ",
        "File sementara dan pemulihan lama dihapus. Arsip asli dan cadangan tidak disentuh." to
            "Temporary and old recovery files are deleted. Original archives and backups are untouched.",
        "TUTUP" to "CLOSE",
        "Konversi PC→Android" to "Convert PC→Android",
        "Konversi .ytd PC→Android" to "Convert PC .ytd→Android",
        "Konversi .ydd PC→Android" to "Convert PC .ydd→Android",
        "Konversi PC ke Android aktif, semua .ytd PC dikonversi" to "PC to Android conversion on, all PC .ytd files are converted",
        "Konversi PC ke Android nonaktif, file PC dipasang apa adanya" to "PC to Android conversion off, PC files are installed as-is",
        "⇄ Replace / tambah banyak file" to "⇄ Replace / add many files",
        "Tambah dengan nama lain" to "Add with a different name",
        "Simpan ke arsip induk" to "Save to parent archive",
        "Simpan perubahan" to "Save changes",
        "Batalkan perubahan" to "Discard changes",
        "Buka arsip terlebih dahulu." to "Open an archive first.",
        "Simpan ke arsip induk?" to "Save to parent archive?",
        "Timpa arsip RPF asli?" to "Overwrite the original RPF archive?",
        "Path tujuan di dalam RPF" to "Destination path inside the RPF",
        "Tambah file .ydd/.ytd/.ymt/.yft/.meta/.xml" to "Add .ydd/.ytd/.ymt/.yft/.meta/.xml files",
        "Konfirmasi batch file" to "Confirm file batch",
        "Pratinjau replace" to "Replace preview",
        "Pratinjau batch file" to "File batch preview",
        "Hasil import mod" to "Mod import result",
        "TUTUP HASIL IMPORT" to "CLOSE IMPORT RESULT",
        "LANJUT REPLACE" to "CONTINUE REPLACE",
        "Batch dibatalkan, tidak ada perubahan." to "Batch cancelled, no changes made.",
        "Batch dibatalkan." to "Batch cancelled.",
        "Membaca metadata arsip…" to "Reading archive metadata…",
        "Tidak dapat membuka file." to "Could not open the file.",
        "Tidak dapat membuka arsip" to "Could not open archive",
        "Belum ada arsip dibuka" to "No archive open yet",
        "Tidak ada hasil" to "No results",
        "Folder kosong" to "Empty folder",
        "Buka arsip RPF di dalam" to "Open nested RPF archive",
        "Ekstrak resource" to "Extract resource",
        "Ekstrak file" to "Extract file",
        "Entry terenkripsi belum didukung." to "Encrypted entries are not supported yet.",
        "Ganti / Replace resource" to "Replace resource",
        "Ganti / Replace file" to "Replace file",
        "Resource terenkripsi belum didukung." to "Encrypted resources are not supported yet.",
        "Tambah file ke arsip" to "Add files to archive",
        "Replace / tambah banyak file" to "Replace / add many files",
        "Hapus file / folder" to "Delete file / folder",
        "Tidak ada operasi untuk item ini." to "No actions available for this item.",
        "File XML terlalu besar untuk editor" to "XML file too large for the editor",
        "File staged tidak ditemukan." to "Staged file not found.",
        "Sumber arsip tidak dapat dibuka." to "Archive source could not be opened.",
        "Sumber arsip tidak tersedia." to "Archive source is unavailable.",
        "File asli tidak well-formed. Lihat peringatan di editor." to
            "The original file is not well-formed. See the warning in the editor.",
        "Tidak dapat membuka editor XML" to "Could not open the XML editor",
        "Ada tag XML yang tidak ditutup." to "There is an unclosed XML tag.",
        "Buang perubahan XML?" to "Discard XML changes?",
        "XML valid (well-formed)." to "XML is valid (well-formed).",
        "XML tidak valid" to "Invalid XML",
        "Tidak bisa dirapikan" to "Cannot format",
        "XML sudah rapi." to "XML is already formatted.",
        "XML dirapikan (indentasi 2 spasi)." to "XML formatted (2-space indent).",
        "Ketik teks yang dicari dulu." to "Type the text to search for first.",
        "Tidak ada perubahan." to "No changes.",
        "XML tidak valid, belum disimpan" to "Invalid XML, not saved yet",
        "Gagal menyiapkan file XML" to "Failed to prepare the XML file",
        "File RPF ini terenkripsi dan belum dapat dibuka." to
            "This RPF file is encrypted and cannot be opened yet.",
        "Tidak dapat membuka RPF di dalam" to "Could not open nested RPF",
        "Gagal membuka RPF di dalam arsip." to "Failed to open the nested RPF archive.",
        "Perubahan di arsip ini belum disimpan" to "Unsaved changes in this archive",
        "Arsip induk tidak ditemukan." to "Parent archive not found.",
        "Belum ada perubahan di arsip ini." to "No changes in this archive yet.",
        "Simpan ke arsip induk gagal" to "Saving to parent archive failed",
        "File sumber tidak dapat dibaca." to "Source file could not be read.",
        "Gagal menyiapkan file" to "Failed to prepare the file",
        "File sumber tidak dapat dibuka." to "Source file could not be opened.",
        "File tujuan tidak dapat dibuat." to "Destination file could not be created.",
        "Ekstraksi gagal" to "Extraction failed",
        "Menyimpan perubahan…" to "Saving changes…",
        "Arsip sumber tidak dapat dibaca." to "Source archive could not be read.",
        "Simpan berhasil. Arsip asli telah ditimpa." to
            "Saved. The original archive has been overwritten.",
        "Simpan gagal" to "Save failed",
        "Arsip sumber tidak dapat dibuka." to "Source archive could not be opened.",
        "Tujuan tidak mendukung akses tulis acak." to
            "The destination does not support random-access writing.",
        "RPF baru berhasil dibuat. Uji arsip hasil sebelum digunakan." to
            "New RPF created. Test the resulting archive before using it.",
        "Rebuild gagal" to "Rebuild failed",
        "Auto rebuild aktif. Replace/tambah/hapus akan langsung tersimpan otomatis." to
            "Auto rebuild is on. Replace/add/delete will save automatically right away.",
        "Auto rebuild nonaktif. Gunakan tombol Simpan seperti sebelumnya." to
            "Auto rebuild is off. Use the Save button as before.",
        "Auto rebuild & simpan otomatis?" to "Auto rebuild & save automatically?",
        "Auto rebuild nonaktif. Perubahan tetap disiapkan." to
            "Auto rebuild is off. Changes remain staged.",
        "Payload terenkripsi dipertahankan apa adanya." to
            "Encrypted payloads are preserved as-is.",
        "Auto rebuild: memulai… Jangan tutup aplikasi." to
            "Auto rebuild: starting… Do not close the app.",
        "Auto rebuild: memulai…" to "Auto rebuild: starting…",
        "Hasil rebuild tidak ditemukan." to "Rebuild result not found.",
        "Auto rebuild: menulis ke file asli… Jangan tutup aplikasi." to
            "Auto rebuild: writing to the original file… Do not close the app.",
        "Penyedia file tidak mengizinkan penulisan ke file asli." to
            "The file provider does not allow writing to the original file.",
        "Auto rebuild: memverifikasi file asli… Jangan tutup aplikasi." to
            "Auto rebuild: verifying the original file… Do not close the app.",
        "File asli tidak dapat dibuka ulang untuk verifikasi." to
            "The original file could not be reopened for verification.",
        "Jalur arsip di dalam tidak ditemukan." to "Nested archive path not found.",
        "File asli tidak dapat dibuka ulang." to "The original file could not be reopened.",
        "Auto rebuild gagal saat menulis. Hasil rebuild tersimpan di cache, lihat info di layar." to
            "Auto rebuild failed while writing. The rebuild result is kept in cache, see the on-screen info.",
        "Auto rebuild gagal, file asli tidak berubah" to
            "Auto rebuild failed, the original file is unchanged",
        "Tidak diketahui" to "Unknown",
        "Rebuild berjalan…" to "Rebuild running…",
        "Rebuild berjalan" to "Rebuild running",
        "Jangan tutup aplikasi." to "Do not close the app.",
        "Rebuild berjalan, tunggu sampai selesai" to
            "Rebuild running, wait until it finishes",
        "Rebuild berjalan, tunggu sampai selesai…" to
            "Rebuild running, wait until it finishes…",
        "Crash terakhir (diagnostik v11)" to "Last crash (v11 diagnostics)",
        "Arsip ini bukan arsip di dalam. Gunakan SIMPAN PERUBAHAN." to
            "This is not a nested archive. Use SAVE CHANGES.",
        "Isi .ytd (tekstur)" to ".ytd contents (textures)",
        "Buka isi .ytd (tekstur)" to "Open .ytd contents (textures)",
        "＋ Tambah tekstur" to "＋ Add texture",
        "⇩ Ekstrak DDS" to "⇩ Extract DDS",
        "⇩ Ekstrak PNG" to "⇩ Extract PNG",
        "⇩ Ekstrak PNG tidak tersedia" to "⇩ Extract PNG unavailable",
        "Ekstrak PNG tidak tersedia untuk format ini. Gunakan Ekstrak DDS." to
            "PNG extraction is unavailable for this format. Use Extract DDS.",
        "⇄ Replace tekstur" to "⇄ Replace texture",
        "Cari nama tekstur…" to "Search texture name…",
        "Cari tekstur berdasarkan nama" to "Search textures by name",
        "✕ Hapus pencarian" to "✕ Clear search",
        "Tidak ada tekstur yang cocok dengan pencarian." to
            "No textures match the search.",
        "Nama tekstur baru" to "New texture name",
        "TAMBAHKAN TEKSTUR" to "ADD TEXTURE",
        "Buang perubahan tekstur?" to "Discard texture changes?",
        "TETAP EDIT TEKSTUR" to "KEEP EDITING TEXTURES",
        "Tidak ada perubahan tekstur." to "No texture changes.",
        "Pratinjau tidak tersedia untuk format ini." to
            "Preview is not available for this format.",
        "Tekstur diekstrak." to "Texture extracted.",
        "Ekstrak tekstur gagal" to "Texture extraction failed",
        "Tidak dapat membuka isi .ytd" to "Could not open .ytd contents",
        "Gagal menyiapkan file .ytd" to "Failed to prepare the .ytd file",
        "dikonversi PC→Android" to "converted PC→Android",
        "Tekstur dikonversi PC→Android (ASTC)." to
            "Texture converted PC→Android (ASTC)."
    )

    // Frasa kalimat (termasuk potongan template dengan nilai dinamis);
    // diterapkan dari yang terpanjang agar yang spesifik menang.
    private val sortedPhrases: List<Pair<String, String>> by lazy {
        phrases.sortedByDescending { it.first.length }
    }

    private val phrases = listOf(
        "🎨 Warna" to "🎨 Color",
        "👕 Baju" to "👕 Outfit",
        "Pilihan baju/model lain tidak ada di ped ini." to
            "This ped has no other outfit/model choices.",
        "Pilihan warna baju lain tidak ada di .ytd ini." to
            "This .ytd has no other outfit color choices.",
        "• Editor 3D ped: kini ada tombol pilihan baju/model seperti tombol Warna dan Livery pada kendaraan. Tombol Baju mengganti varian model tiap komponen ped (rambut, atasan, bawahan, sepatu, jaket, dan lain-lain) dan tombol Warna mengganti varian warna tekstur bajunya dari isi .ytd, jadi semua pilihan baju dan warnanya bisa dilihat di preview 3D." to
            "• 3D Editor ped: there are now outfit/model choice buttons like the Color and Livery buttons on vehicles. The Outfit button cycles the model variant of each ped component (hair, top, bottoms, shoes, jacket, and more) and the Color button cycles the outfit texture color variants from the .ytd, so every outfit and color choice can be seen in the 3D preview.",
        "File masuk:" to "Incoming file:",
        "Tujuan:" to "Target:",
        "Kesimpulan:" to "Conclusion:",
        "HARUS dikonversi, tetapi saklar konversi sedang mati. Nyalakan saklar Konversi PC→Android di bawah, atau lanjut untuk memasang apa adanya (berisiko tidak tampil/crash)." to
            "MUST be converted, but the conversion switch is off. Turn on the Convert PC→Android switch below, or continue to install it as-is (it may not show up / may crash).",
        "HARUS dikonversi PC→Android" to "MUST be converted PC→Android",
        "Perlu konversi tetapi format ini belum bisa dikonversi aplikasi." to
            "Conversion is needed, but the app cannot convert this format yet.",
        "Tidak perlu konversi, sudah format Android" to
            "No conversion needed, already in Android format",
        "Tidak perlu konversi" to "No conversion needed",
        "file baru, belum ada di arsip" to "new file, not in the archive yet",
        "tidak dapat dibaca" to "could not be read",
        ".ytd di atas 256 MB" to ".ytd over 256 MB",
        "file harus dikonversi," to "file(s) must be converted,",
        " tidak perlu" to " do not need conversion",
        "Replace " to "Replace ",
        " file, tambah baru " to " file(s), add ",
        " file, dilewati " to " new file(s), skipped ",
        "Dilewati:" to "Skipped:",
        "Berhasil dikonversi" to "Converted successfully",
        "Direplace" to "Replaced",
        "Ditambah" to "Added",
        "Folder dibuat" to "Folders created",
        "Import selesai: " to "Import finished: ",
        " dikonversi." to " converted.",
        "Sudah tersimpan otomatis ke file RPF asli." to
            "Saved automatically to the original RPF file.",
        "Perubahan disiapkan. Tekan " to "Changes staged. Press ",
        " untuk menyimpan ke file RPF asli." to
            " to save to the original RPF file.",
        "Tidak ada file yang diterapkan." to "No files were applied.",
        "Auto rebuild gagal. Perubahan tetap disiapkan dan bisa disimpan manual." to
            "Auto rebuild failed. Changes remain staged and can be saved manually.",
        " file .ytd dikonversi PC→Android (format DXT PC diubah ke ASTC Android)." to
            " .ytd file(s) converted PC→Android (PC DXT format changed to Android ASTC).",
        " dikonversi PC→Android (format DXT PC diubah ke ASTC Android)." to
            " converted PC→Android (PC DXT format changed to Android ASTC).",
        "SIMPAN PERUBAHAN (TIMPA RPF INI)" to "SAVE CHANGES (OVERWRITE THIS RPF)",
        "SIMPAN KE ARSIP INDUK" to "SAVE TO PARENT ARCHIVE",
        "Arsip ini berisi payload terenkripsi AES/NG. Payload itu dipertahankan apa adanya (tidak didekripsi), hanya file yang kamu ubah yang ditulis ulang. Wajib buat cadangan dan uji hasilnya di game." to
            "This archive contains AES/NG encrypted payloads. Those payloads are preserved as-is (not decrypted); only the files you changed are rewritten. Always make a backup and test the result in game.",
        "Arsip di dalam ini akan di-rebuild dan disiapkan sebagai perubahan di arsip induk. File asli belum ditimpa; kamu masih harus menekan SIMPAN di level teratas. Pastikan ruang kosong cukup untuk file sementara sebesar arsip ini. Lanjutkan?" to
            "This nested archive will be rebuilt and staged as a change in the parent archive. The original file is not overwritten yet; you still need to press SAVE at the top level. Make sure there is enough free space for a temporary file the size of this archive. Continue?",
        "Perubahan akan disimpan ke file RPF yang sedang dibuka, bukan membuat RPF baru. Sebaiknya buat salinan cadangan terlebih dahulu. Lanjutkan?" to
            "Changes will be saved into the RPF file that is currently open, not into a new RPF. It is best to make a backup copy first. Continue?",
        "Dengan AUTO REBUILD aktif, setiap replace, tambah, dan hapus file akan langsung me-rebuild arsip ini (termasuk arsip induknya) dan menimpa file RPF asli, tanpa menekan tombol simpan." to
            "With AUTO REBUILD on, every replace, add, and delete will immediately rebuild this archive (including its parent archives) and overwrite the original RPF file, without pressing a save button.",
        "Sebaiknya buat salinan cadangan file RPF asli terlebih dahulu. Auto rebuild bisa dimatikan kapan saja lewat switch Auto rebuild." to
            "It is best to make a backup copy of the original RPF file first. Auto rebuild can be turned off at any time with the Auto rebuild switch.",
        "Aktifkan dan simpan perubahan ini sekarang?" to
            "Enable it and save these changes now?",
        "Path tujuan di dalam RPF sudah terisi otomatis dari folder yang sedang dibuka. Folder tujuan baru akan dibuat otomatis. Tekan TAMBAHKAN untuk melanjutkan." to
            "The destination path inside the RPF is filled in automatically from the folder you are in. New destination folders are created automatically. Press ADD to continue.",
        "Pencocokan berdasarkan nama file: nama sama di folder ini di-replace di sini, nama unik di folder lain di-replace di path aslinya, nama yang tidak ditemukan ditambahkan baru di folder ini, nama ambigu ditambahkan di folder yang sedang dibuka." to
            "Matching is by file name: a matching name in this folder is replaced here, a unique name in another folder is replaced at its original path, and names that are not found or are ambiguous are added new in the folder currently open.",
        "Tekan TERAPKAN: semua perubahan disimpan dengan SATU kali auto rebuild untuk seluruh batch." to
            "Press APPLY: all changes are saved with ONE auto rebuild for the whole batch.",
        "Tekan TERAPKAN: semua perubahan disiapkan (DIUBAH/BARU), lalu tekan " to
            "Press APPLY: all changes are staged (CHANGED/NEW), then press ",
        " untuk menerapkan." to " to apply.",
        " untuk menyimpan manual." to " to save manually.",
        " di arsip induk untuk menulis ke file asli." to
            " in the parent archive to write to the original file.",
        "Hapus item ini? Auto rebuild akan langsung me-rebuild arsip dan menyimpan otomatis ke file asli." to
            "Delete this item? Auto rebuild will immediately rebuild the archive and save automatically to the original file.",
        "Tandai item ini untuk dihapus saat perubahan disimpan?" to
            "Mark this item for deletion when changes are saved?",
        "Ada perubahan di editor yang belum disimpan. Buang perubahan itu dan kembali ke daftar file?" to
            "There are unsaved changes in the editor. Discard them and go back to the file list?",
        "perubahan di arsip di dalam ini yang belum disimpan ke arsip induk. Simpan dulu, atau buang perubahan itu?" to
            "change(s) in this nested archive that have not been saved to the parent archive. Save first, or discard those changes?",
        "File ini bukan XML teks (kemungkinan binary PSO), belum bisa diedit di sini. Gunakan Ekstrak lalu Ganti / Replace bila perlu." to
            "This file is not text XML (probably binary PSO) and cannot be edited here yet. Use Extract, then Replace if needed.",
        "Peringatan: file asli tidak well-formed (" to
            "Warning: the original file is not well-formed (",
        "). Simpan akan ditolak sampai XML diperbaiki." to
            "). Saving will be rejected until the XML is fixed.",
        "File XML ini lebih dari 2 MB setelah dekompresi, terlalu besar untuk editor. Gunakan Ekstrak lalu Ganti / Replace." to
            "This XML file is larger than 2 MB after decompression, too large for the editor. Use Extract, then Replace.",
        "File ini ditandai untuk dihapus. Batalkan perubahan dulu untuk mengeditnya." to
            "This file is marked for deletion. Discard the changes first to edit it.",
        "File ini ditandai untuk dihapus di level ini. Batalkan perubahan dulu untuk membukanya." to
            "This file is marked for deletion at this level. Discard the changes first to open it.",
        "Ukuran file tidak dapat dibaca (SAF mengembalikan -1). Coba pindahkan file ke penyimpanan internal lalu buka lagi." to
            "The file size could not be read (SAF returned -1). Try moving the file to internal storage and open it again.",
        "Memori tidak cukup untuk membuka arsip ini. Tutup aplikasi lain lalu coba lagi." to
            "Not enough memory to open this archive. Close other apps and try again.",
        "Screenshot dialog ini dan kirim untuk diagnosis. Log juga tersimpan di: " to
            "Screenshot this dialog and send it for diagnosis. The log is also saved at: ",
        "Penyedia file tidak mengizinkan penulisan. File asli belum ditimpa; hasil rebuild dibuang." to
            "The file provider does not allow writing. The original file was not overwritten; the rebuild result was discarded.",
        "Simpan gagal. File asli mungkin tidak dapat ditulis" to
            "Save failed. The original file may not be writable",
        "Rebuild berjalan. Jangan tutup aplikasi…" to
            "Rebuild running. Do not close the app…",
        "Auto rebuild dimatikan. Perubahan tetap disiapkan; tekan " to
            "Auto rebuild turned off. Changes remain staged; press ",
        "Auto rebuild gagal saat menulis/memverifikasi file asli. File asli mungkin belum/tidak utuh tertimpa. Hasil rebuild TIDAK dihapus, tersimpan di cache: " to
            "Auto rebuild failed while writing/verifying the original file. The original file may not be fully overwritten. The rebuild result was NOT deleted; it is kept in cache: ",
        "Perubahan tetap disiapkan; buka ulang file RPF untuk memeriksa isinya" to
            "Changes remain staged; reopen the RPF file to check its contents",
        "Auto rebuild gagal, file asli tidak berubah. Perubahan tetap disiapkan dan bisa disimpan manual" to
            "Auto rebuild failed, the original file is unchanged. Changes remain staged and can be saved manually",
        "Tekan Buka RPF di bawah untuk memilih file .rpf." to
            "Press Open RPF below to choose a .rpf file.",
        "RPF7 Legacy NONE/OPEN, tanpa batas ukuran file." to
            "RPF7 Legacy NONE/OPEN, no file size limit.",
        "Tidak ada file yang cocok dengan “" to "No file matches “",
        "” di folder ini. Coba kata kunci lain." to
            "” in this folder. Try another keyword.",
        "Belum ada file di folder ini." to "There are no files in this folder yet.",
        "Tekan Tambah file untuk menambahkan .ydd/.ytd/.ymt/.yft/.meta/.xml." to
            "Press Add file to add .ydd/.ytd/.ymt/.yft/.meta/.xml files.",
        "Tampilkan lagi (sisa " to "Show more (remaining ",
        "Menampilkan semua " to "Showing all ",
        " entry di folder ini." to " entries in this folder.",
        "Ketuk folder/arsip untuk membuka, tahan untuk menu." to
            "Tap a folder/archive to open it, long-press for the menu.",
        "Ketuk folder untuk membuka, tahan file untuk menu." to
            "Tap a folder to open it, long-press a file for the menu.",
        ". Ketuk untuk membuka, tahan untuk menu." to
            ". Tap to open, long-press for the menu.",
        ". Ketuk untuk Edit XML, tahan untuk menu." to
            ". Tap to edit XML, long-press for the menu.",
        ". Ketuk untuk menu operasi." to ". Tap for the action menu.",
        "File baru " to "New file ",
        "Folder dibuka: " to "Folder opened: ",
        "Folder baru dibuat di folder ini. Folder kosong tetap tersimpan saat perubahan disimpan." to
            "The new folder is created in this folder. Empty folders are kept when changes are saved.",
        "Nama folder tidak boleh kosong." to "Folder name must not be empty.",
        "Nama folder tidak valid. Jangan gunakan / \\ : * ? \" < > | atau titik di akhir nama." to
            "Invalid folder name. Do not use / \\ : * ? \" < > | or a dot at the end of the name.",
        "Nama sudah dipakai file/folder lain di folder ini: " to
            "That name is already used by another file/folder in this folder: ",
        "Folder baru disiapkan: " to "New folder staged: ",
        "Folder baru dihapus: " to "New folder removed: ",
        ". Ketuk untuk membuka, tahan untuk menghapus folder baru." to
            ". Tap to open, long-press to remove the new folder.",
        "Tekan Tambah file atau Tambah folder untuk mengisi folder ini." to
            "Press Add file or Add folder to fill this folder.",
        "RPF7 berhasil dibaca • " to "RPF7 read successfully • ",
        "Arsip di dalam dibuka • " to "Nested archive opened • ",
        "Kembali ke arsip induk • " to "Back to parent archive • ",
        "Membuka arsip di dalam " to "Opening nested archive ",
        "Membuka editor XML: " to "Opening XML editor: ",
        "Mengedit XML: " to "Editing XML: ",
        "Membuka " to "Opening ",
        "Replace diterima: " to "Replace accepted: ",
        "Replace disiapkan: " to "Replace staged: ",
        "Edit XML diterima: " to "XML edit accepted: ",
        "Edit XML disiapkan: " to "XML edit staged: ",
        "File baru disiapkan: " to "New file staged: ",
        "Auto rebuild akan menyimpannya otomatis." to
            "Auto rebuild will save it automatically.",
        "Auto rebuild dimulai (satu kali untuk seluruh batch)…" to
            "Auto rebuild started (once for the whole batch)…",
        "Auto rebuild dimulai…" to "Auto rebuild started…",
        "Perubahan di " to "Changes in ",
        " disiapkan. Tekan " to " staged. Press ",
        "Me-rebuild " to "Rebuilding ",
        "… Jangan tutup aplikasi." to "… Do not close the app.",
        " selesai: " to " finished: ",
        "Menyimpan perubahan ke arsip yang sama… Jangan tutup aplikasi." to
            "Saving changes to the same archive… Do not close the app.",
        "Perubahan tersimpan ke arsip yang sama • " to
            "Changes saved to the same archive • ",
        "Rebuild selesai: " to "Rebuild finished: ",
        "Tersimpan otomatis • " to "Saved automatically • ",
        "Tersimpan otomatis: " to "Saved automatically: ",
        "Auto rebuild: me-rebuild arsip induk " to
            "Auto rebuild: rebuilding parent archive ",
        "Auto rebuild: me-rebuild " to "Auto rebuild: rebuilding ",
        " Jangan tutup aplikasi." to " Do not close the app.",
        "Ekstraksi selesai: " to "Extraction finished: ",
        "Menyiapkan " to "Preparing ",
        "Mengonversi file " to "Converting file ",
        "Menyiapkan file " to "Preparing file ",
        "Memeriksa dan mengonversi file " to "Checking and converting file ",
        " dari " to " of ",
        "Menyiapkan folder dari penyimpanan…" to "Preparing folder from storage…",
        "Memeriksa format .ytd (konversi PC ke Android bila perlu)…" to
            "Checking .ytd format (converting PC to Android if needed)…",
        "Mengonversi .ytd PC ke Android…" to "Converting PC .ytd to Android…",
        "Menyiapkan file pengganti…" to "Preparing replacement file…",
        " file untuk ditambahkan ke " to " file(s) to add to ",
        " file untuk replace/tambah banyak file…" to
            " file(s) for batch replace/add…",
        "folder utama arsip" to "the archive root folder",
        "File tanpa nama ditolak." to "Unnamed file rejected.",
        "File tanpa nama dilewati." to "Unnamed file skipped.",
        "Tambah file selesai: " to "Add files finished: ",
        " ditambahkan, " to " added, ",
        " ditolak." to " rejected.",
        "Batch selesai: " to "Batch finished: ",
        " ditambah, " to " added, ",
        " dilewati." to " skipped.",
        "Arsip berubah saat file disiapkan. Batch dibatalkan." to
            "The archive changed while files were being prepared. Batch cancelled.",
        "  (tidak ada)" to "  (none)",
        " lainnya" to " more",
        "Tambah baru " to "Add new ",
        "Dilewati " to "Skipped ",
        "Path tujuan tidak valid: " to "Invalid destination path: ",
        ". Gunakan contoh player_one/namafile.ydd tanpa segmen kosong, . atau .." to
            ". Use e.g. player_one/filename.ydd with no empty, . or .. segments",
        " sudah ada sebagai folder." to " already exists as a folder.",
        " terenkripsi, replace belum didukung." to
            " is encrypted; replacing it is not supported yet.",
        " adalah folder, tidak bisa di-replace file." to
            " is a folder and cannot be replaced by a file.",
        " dilewati: " to " skipped: ",
        " ditolak: " to " rejected: ",
        "nama sama ditemukan beberapa kali di folder ini (" to
            "the same name was found multiple times in this folder (",
        "nama sama ada di beberapa file BARU ter-stage (" to
            "the same name exists in several staged NEW files (",
        "nama sama ditemukan di beberapa tempat (" to
            "the same name was found in several places (",
        ") dan tidak ada di folder yang sedang dibuka, ambigu." to
            ") and none is in the folder currently open, ambiguous.",
        "), ambigu." to "), ambiguous.",
        "tanda hapus dibatalkan" to "deletion mark cancelled",
        "mengganti file BARU yang belum tersimpan" to
            "replaces a NEW file that has not been saved yet",
        "ada file terpilih lain dengan nama sama, yang terakhir yang dipakai." to
            "another selected file has the same name; the last one is used.",
        "ekstensi tujuan ." to "destination extension .",
        " tidak sama dengan ekstensi file ." to
            " does not match the file extension .",
        "terlalu kecil (" to "too small (",
        " byte), harus RSC7 valid minimal 16 byte." to
            " bytes); it must be a valid RSC7 of at least 16 bytes.",
        "melewati batas praktis 1 GB per resource." to
            "exceeds the practical 1 GB limit per resource.",
        "tidak memiliki header RSC7 valid." to "does not have a valid RSC7 header.",
        "versi RSC7 resource besar ini tidak dapat dipertahankan persis pada encoding ukuran RPF7." to
            "the RSC7 version of this large resource cannot be preserved exactly in the RPF7 size encoding.",
        "File sumber tidak dapat dibaca: " to "Source file could not be read: ",
        "Pilih file ." to "Choose a .",
        " untuk mengganti resource ini." to " file to replace this resource.",
        "File pengganti tidak valid. File ." to "Invalid replacement file. The .",
        " harus memiliki header RSC7." to " file must have an RSC7 header.",
        "Tidak ditemukan: " to "Not found: ",
        "Tidak dapat menulis XML sebagai " to "Could not write XML as ",
        "XML tidak well-formed: " to "XML is not well-formed: ",
        " di dalam (" to " inside (",
        ") tidak ditemukan setelah rebuild." to ") was not found after the rebuild.",
        "Arsip di dalam (" to "Nested archive (",
        "File sementara " to "Temporary file ",
        " tidak ditemukan." to " not found.",
        "Perubahan: " to "Changes: ",
        "Status diubah" to "Status changed",
        "Status baru" to "Status new",
        "Status dihapus" to "Status deleted",
        "Hapus " to "Delete ",
        ". Tekan " to ". Press ",
        "Tidak dapat membuka arsip: " to "Could not open archive: ",
        "Tidak dapat membuka editor XML: " to "Could not open the XML editor: ",
        "Tidak dapat membuka RPF di dalam: " to "Could not open nested RPF: ",
        "Tidak dapat menulis XML sebagai " to "Could not write XML as ",
        "Tidak bisa dirapikan: " to "Cannot format: ",
        "Gagal menyiapkan file XML: " to "Failed to prepare the XML file: ",
        "Gagal menyiapkan file: " to "Failed to prepare the file: ",
        "Simpan ke arsip induk gagal: " to "Saving to parent archive failed: ",
        "Ekstraksi gagal: " to "Extraction failed: ",
        "Simpan gagal: " to "Save failed: ",
        "Rebuild gagal: " to "Rebuild failed: ",
        "Auto rebuild gagal, file asli tidak berubah: " to
            "Auto rebuild failed, the original file is unchanged: ",
        "Menyiapkan folder " to "Preparing folder ",
        " dari penyimpanan…" to " from storage…",
        "Folder dipilih: " to "Selected folder: ",
        "Tujuan di RPF: " to "Destination in RPF: ",
        "Isi folder: " to "Folder contents: ",
        " folder, " to " folder(s), ",
        " file, total " to " file(s), total ",
        "Replace " to "Replace ",
        " file, tambah baru " to " file(s), add new ",
        " file, dilewati " to " file(s), skipped ",
        " item." to " item(s).",
        "Tambah folder selesai: " to "Add folder finished: ",
        " folder dibuat, " to " folder(s) created, ",
        " file baru, " to " new file(s), ",
        " dilewati." to " skipped.",
        "Tambah folder dibatalkan, tidak ada perubahan." to
            "Add folder cancelled, no changes made.",
        "Tambah folder dibatalkan." to "Add folder cancelled.",
        "Folder yang dipilih tidak dapat dibaca: " to
            "The selected folder could not be read: ",
        "Nama folder yang dipilih tidak valid." to
            "The selected folder name is invalid.",
        " sudah ada sebagai file, folder tidak dapat ditambahkan di situ." to
            " already exists as a file; the folder cannot be added there.",
        "Folder terlalu besar untuk ditambahkan sekaligus: " to
            "Folder is too large to add at once: ",
        " Batasnya " to " The limit is ",
        " file dan total " to " files and ",
        ". Tambahkan subfoldernya satu per satu." to
            " total. Add its subfolders one by one.",
        "Struktur folder terlalu dalam (lebih dari " to
            "Folder structure is too deep (more than ",
        " tingkat): " to " levels): ",
        " sudah ada sebagai file di dalam RPF." to
            " already exists as a file inside the RPF.",
        " bentrok dengan folder di dalam RPF." to
            " conflicts with a folder inside the RPF.",
        " terenkripsi, replace belum didukung." to
            " is encrypted; replacing it is not supported yet.",
        "Tekan TERAPKAN: seluruh folder disimpan dengan SATU kali auto rebuild." to
            "Press APPLY: the whole folder is saved with ONE auto rebuild.",
        "Tekan TERAPKAN: seluruh folder disiapkan (DIUBAH/BARU), lalu tekan " to
            "Press APPLY: the whole folder is staged (CHANGED/NEW), then press ",
        "duplikat di dalam folder yang dipilih, yang terakhir yang dipakai." to
            "duplicate inside the selected folder; the last one is used.",
        // Error parser/writer (Rpf7Archive/Rpf7Writer/RpfHeader)
        "Header RPF tidak lengkap atau ukuran file tidak valid: " to
            "Incomplete RPF header or invalid file size: ",
        "Format belum didukung. Parser tahap ini hanya mendukung RPF7 (GTA V Legacy)." to
            "Format not supported yet. This parser only supports RPF7 (GTA V Legacy).",
        "Jumlah entry tidak wajar: " to "Unreasonable entry count: ",
        "Tabel nama terlalu besar untuk batas aman prototipe." to
            "Name table too large for the safe prototype limit.",
        "TOC terenkripsi (AES/NG). Tahap ini baru mendukung NONE/OPEN; tidak ada upaya melewati enkripsi." to
            "Encrypted TOC (AES/NG). Only NONE/OPEN is supported so far; no attempt is made to bypass encryption.",
        "Tabel arsip terpotong atau offset tidak valid." to
            "Archive table is truncated or has invalid offsets.",
        "Metadata arsip terlalu besar untuk parser tahap ini." to
            "Archive metadata too large for this parser.",
        " berada di luar ukuran arsip." to " is outside the archive size.",
        "Data entry " to "Entry data ",
        "Offset resource entry " to "Resource offset of entry ",
        " di luar arsip." to " is outside the archive.",
        "Ukuran tersamar resource entry " to "Encoded size of resource entry ",
        " tidak valid." to " is invalid.",
        "Ukuran/data resource entry " to "Size/data of resource entry ",
        " tidak valid atau terpotong." to " is invalid or truncated.",
        "Entry pertama bukan root directory." to
            "The first entry is not the root directory.",
        "Rentang child directory " to "Child directory range ",
        "Struktur direktori berulang atau siklik." to
            "Directory structure repeats or is cyclic.",
        "Ekstraksi tahap ini hanya mendukung binary entry; resource RSC7 belum didukung." to
            "Extraction currently only supports binary entries; RSC7 resources are not supported yet.",
        "Data entry terenkripsi. Dekripsi AES/NG belum tersedia pada tahap ini." to
            "Encrypted entry data. AES/NG decryption is not available yet.",
        "Ukuran data tidak valid." to "Invalid data size.",
        "Entry ini bukan resource RSC7." to "This entry is not an RSC7 resource.",
        "Resource terenkripsi. Dekripsi AES/NG belum tersedia pada tahap ini." to
            "Encrypted resource. AES/NG decryption is not available yet.",
        "Ukuran resource tidak valid: " to "Invalid resource size: ",
        "Offset resource tidak valid." to "Invalid resource offset.",
        "Data resource berada di luar ukuran arsip." to
            "Resource data is outside the archive size.",
        "Folder tidak dapat diekstrak sebagai file." to
            "A folder cannot be extracted as a file.",
        "Name offset di luar tabel nama." to "Name offset is outside the name table.",
        "Nama entry kosong atau tidak valid." to "Entry name is empty or invalid.",
        "Rentang baca tidak valid." to "Invalid read range.",
        "File terpotong saat membaca metadata." to
            "File truncated while reading metadata.",
        "Data hasil dekompresi melebihi ukuran pada TOC." to
            "Decompressed data exceeds the size in the TOC.",
        "Ukuran hasil ekstraksi tidak cocok: " to "Extracted size mismatch: ",
        " dari " to " of ",
        "Writer hanya mendukung TOC NONE/OPEN." to
            "The writer only supports NONE/OPEN TOCs.",
        "Replace hanya boleh menunjuk file yang ada." to
            "Replace must target an existing file.",
        "Entry terenkripsi tidak dapat di-replace. Payload terenkripsi hanya dipertahankan apa adanya bila tidak diubah." to
            "Encrypted entries cannot be replaced. Encrypted payloads are only preserved as-is when unchanged.",
        "Arsip berisi resource terenkripsi >=16MB yang ukurannya tidak dapat dipertahankan dengan aman saat rebuild. Hapus entry itu atau gunakan arsip lain." to
            "The archive contains an encrypted resource >=16MB whose size cannot be preserved safely during rebuild. Delete that entry or use another archive.",
        "Delete menunjuk path yang tidak ada." to
            "Delete targets a path that does not exist.",
        "Path tidak boleh di-replace dan di-delete sekaligus." to
            "A path cannot be replaced and deleted at the same time.",
        "Nama folder tujuan tidak valid: " to "Invalid destination folder name: ",
        "Folder tujuan bentrok dengan file yang sudah ada: " to
            "Destination folder conflicts with an existing file: ",
        "Parent folder hilang: " to "Parent folder missing: ",
        "File tambahan tidak ditemukan: " to "Added file not found: ",
        "Path tambahan tidak valid: " to "Invalid added path: ",
        "Nama file tambahan kosong: " to "Added file name is empty: ",
        "Path sudah ada: " to "Path already exists: ",
        "Nama file/folder duplikat: " to "Duplicate file/folder name: ",
        "Jumlah entry melewati batas aman." to "Entry count exceeds the safe limit.",
        "Nama entry kosong." to "Entry name is empty.",
        "Nama file unik melewati batas offset 16-bit RPF7: " to
            "Unique file names exceed the RPF7 16-bit offset limit: ",
        " nama file unik, offset nama " to " unique file names, name offset ",
        "Arsip ini tidak dapat di-rebuild tanpa memecahnya menjadi beberapa pack." to
            "This archive cannot be rebuilt without splitting it into several packs.",
        "Tabel nama terlalu besar." to "Name table too large.",
        "Metadata melewati batas offset RPF7." to
            "Metadata exceeds the RPF7 offset limit.",
        "File staged tidak ditemukan: " to "Staged file not found: ",
        "File terlalu besar untuk ukuran entry RPF7." to
            "File too large for the RPF7 entry size.",
        "Entry tidak memiliki sumber data." to "Entry has no data source.",
        "Rebuild melewati batas offset RPF7 sekitar 4 GiB. Pecah arsip menjadi beberapa pack." to
            "Rebuild exceeds the RPF7 offset limit of about 4 GiB. Split the archive into several packs.",
        "Offset file melewati batas RPF7." to "File offset exceeds the RPF7 limit.",
        "Ukuran resource RSC7 tidak valid atau melewati batas praktis 1 GB." to
            "RSC7 resource size is invalid or exceeds the practical 1 GB limit.",
        "Compressed size melewati 24-bit." to "Compressed size exceeds 24 bits.",
        "Uncompressed size melewati 32-bit." to "Uncompressed size exceeds 32 bits.",
        "File resource terlalu kecil, harus RSC7 valid minimal 16 byte: " to
            "Resource file too small; it must be a valid RSC7 of at least 16 bytes: ",
        "Ukuran resource " to "Resource size ",
        " byte melewati batas praktis 1 GB per resource: " to
            " bytes exceeds the practical 1 GB limit per resource: ",
        "Header RSC7 tidak lengkap: " to "Incomplete RSC7 header: ",
        "bukan resource RSC7 valid (magic RSC7 tidak ditemukan)." to
            "is not a valid RSC7 resource (RSC7 magic not found).",
        "Resource RSC7 terenkripsi belum didukung: " to
            "Encrypted RSC7 resources are not supported yet: ",
        "Versi RSC7 " to "RSC7 version ",
        " pada resource besar tidak dapat dipertahankan persis pada encoding ukuran RPF7: " to
            " on a large resource cannot be preserved exactly in the RPF7 size encoding: ",
        "Data sumber terpotong." to "Source data truncated.",
        "File staged terpotong." to "Staged file truncated.",
        "Gagal menulis output RPF." to "Failed to write RPF output.",
        "File terlalu kecil untuk header RPF." to "File too small for an RPF header.",
        "Header RPF terpotong saat dibaca." to "RPF header truncated while reading.",
        // Error editor XML
        "Encoding XML tidak didukung: " to "Unsupported XML encoding: ",
        "Isi file tidak valid sebagai " to "File contents are not valid as ",
        "Kemungkinan file ini bukan XML teks." to
            "This file is probably not text XML.",
        "Tag penutup tidak lengkap" to "Incomplete closing tag",
        "Tag penutup </" to "Closing tag </",
        "> tanpa tag pembuka" to "> without an opening tag",
        "> tidak cocok dengan <" to "> does not match <",
        "Komentar XML tidak ditutup" to "Unclosed XML comment",
        "CDATA tidak ditutup" to "Unclosed CDATA",
        "Deklarasi/processing instruction tidak ditutup" to
            "Unclosed declaration/processing instruction",
        "Tag tidak ditutup dengan >" to "Tag not closed with >",
        "Nama tag kosong" to "Empty tag name",
        "Tag <" to "Tag <",
        "> tidak ditutup" to "> not closed",
        "Dokumen XML kosong." to "Empty XML document.",
        "Baris " to "Line ",
        ", kolom " to ", column ",
        "Ada teks di luar elemen akar XML." to
            "There is text outside the XML root element.",
        "Tidak ada elemen akar XML." to "There is no XML root element.",
        "Ada lebih dari satu elemen akar XML." to
            "There is more than one XML root element."
    )
}

internal open class TrTextView(context: Context) : TextView(context) {
    private var rawText: CharSequence? = null
    private var rawDescription: CharSequence? = null

    init { Lang.register(this) }

    override fun setText(text: CharSequence?, type: BufferType) {
        rawText = text
        super.setText(text?.let { Lang.tr(it.toString()) }, type)
    }

    override fun setContentDescription(contentDescription: CharSequence?) {
        rawDescription = contentDescription
        super.setContentDescription(
            contentDescription?.let { Lang.tr(it.toString()) }
        )
    }

    fun refreshLang() {
        rawText?.let { super.setText(Lang.tr(it.toString()), BufferType.NORMAL) }
        rawDescription?.let { super.setContentDescription(Lang.tr(it.toString())) }
    }
}

internal class TrEditText(context: Context) : EditText(context) {
    private var rawDescription: CharSequence? = null

    init { Lang.register(this) }

    override fun setContentDescription(contentDescription: CharSequence?) {
        rawDescription = contentDescription
        super.setContentDescription(
            contentDescription?.let { Lang.tr(it.toString()) }
        )
    }

    fun refreshLang() {
        hint?.let { setHint(Lang.trHint(it.toString())) }
        rawDescription?.let { super.setContentDescription(Lang.tr(it.toString())) }
    }
}

internal class TrAlertBuilder(context: Context) :
    AlertDialog.Builder(context, android.R.style.Theme_Material_Dialog_Alert) {

    override fun setTitle(title: CharSequence?): AlertDialog.Builder =
        super.setTitle(title?.let { Lang.tr(it.toString()) })

    override fun setMessage(message: CharSequence?): AlertDialog.Builder =
        super.setMessage(message?.let { Lang.tr(it.toString()) })

    override fun setPositiveButton(
        text: CharSequence?,
        listener: DialogInterface.OnClickListener?
    ): AlertDialog.Builder =
        super.setPositiveButton(text?.let { Lang.tr(it.toString()) }, listener)

    override fun setNegativeButton(
        text: CharSequence?,
        listener: DialogInterface.OnClickListener?
    ): AlertDialog.Builder =
        super.setNegativeButton(text?.let { Lang.tr(it.toString()) }, listener)

    override fun setNeutralButton(
        text: CharSequence?,
        listener: DialogInterface.OnClickListener?
    ): AlertDialog.Builder =
        super.setNeutralButton(text?.let { Lang.tr(it.toString()) }, listener)
}

// XML-HELPERS-START
// Helper murni (tanpa Android) untuk editor XML v9: deteksi encoding,
// deteksi binary bukan teks, validasi struktur dasar, dan format
// indentasi yang aman. Dipisah sebagai fungsi top-level supaya bisa
// diuji di JVM. Validasi otoritatif saat simpan tetap XmlPullParser.
internal data class XmlDecoded(
    val text: String,
    val charsetName: String,
    val hasBom: Boolean
)

internal fun isProbablyXmlText(text: String): Boolean {
    val trimmed = text.trimStart('﻿', ' ', '\t', '\r', '\n')
    if (!trimmed.startsWith("<")) return false
    if (text.contains('\u0000')) return false
    if (text.isEmpty()) return false
    var bad = 0
    for (ch in text) {
        if ((ch < ' ' && ch != '\t' && ch != '\n' && ch != '\r') || ch == '�') bad++
    }
    return bad.toDouble() / text.length <= 0.01
}

internal fun decodeXmlBytes(bytes: ByteArray): XmlDecoded {
    var offset = 0
    var charsetName: String? = null
    var hasBom = false
    when {
        bytes.size >= 3 && bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() -> {
            charsetName = "UTF-8"; offset = 3; hasBom = true
        }
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> {
            charsetName = "UTF-16LE"; offset = 2; hasBom = true
        }
        bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> {
            charsetName = "UTF-16BE"; offset = 2; hasBom = true
        }
        bytes.size >= 4 && bytes[0] == '<'.code.toByte() && bytes[1] == 0.toByte() -> {
            charsetName = "UTF-16LE"
        }
        bytes.size >= 4 && bytes[0] == 0.toByte() && bytes[1] == '<'.code.toByte() -> {
            charsetName = "UTF-16BE"
        }
    }
    var declared: String? = null
    if (charsetName == null) {
        val head = String(bytes, 0, minOf(bytes.size, 256), Charsets.ISO_8859_1)
        declared = Regex("""encoding\s*=\s*["']([^"']+)["']""")
            .find(head)?.groupValues?.get(1)?.trim()
        charsetName = declared ?: "UTF-8"
    }
    val charset = try {
        Charset.forName(charsetName)
    } catch (e: Exception) {
        throw IllegalStateException("Encoding XML tidak didukung: $charsetName")
    }
    val slice = bytes.copyOfRange(offset, bytes.size)
    val text = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(slice)).toString()
    } catch (e: Exception) {
        if (declared == null && charsetName == "UTF-8") {
            String(slice, Charsets.UTF_8)
        } else {
            throw IllegalStateException(
                "Isi file tidak valid sebagai $charsetName. " +
                    "Kemungkinan file ini bukan XML teks."
            )
        }
    }
    return XmlDecoded(text.removePrefix("﻿"), charsetName, hasBom)
}

internal fun encodeXmlText(decoded: XmlDecoded, text: String): ByteArray {
    val charset = Charset.forName(decoded.charsetName)
    val body = text.toByteArray(charset)
    if (!decoded.hasBom) return body
    val bom = when (decoded.charsetName.uppercase(Locale.US)) {
        "UTF-16BE" -> byteArrayOf(0xFE.toByte(), 0xFF.toByte())
        "UTF-16LE", "UTF-16" -> byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        else -> byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    }
    return bom + body
}

internal sealed interface XmlNode
internal data class XmlRaw(val raw: String) : XmlNode
internal data class XmlText(val raw: String) : XmlNode
internal data class XmlElement(
    val name: String,
    val openRaw: String,
    val closeRaw: String?,
    val children: List<XmlNode>
) : XmlNode

internal class XmlParseException(message: String, val position: Int) :
    Exception(message)

internal fun parseXmlNodes(text: String): List<XmlNode> {
    var pos = 0
    fun fail(message: String, at: Int = pos): Nothing =
        throw XmlParseException(message, at)
    fun parseUntil(endTag: String?): List<XmlNode> {
        val nodes = mutableListOf<XmlNode>()
        while (pos < text.length) {
            if (text.startsWith("</", pos)) {
                val closeStart = pos
                val gt = text.indexOf('>', pos)
                if (gt < 0) fail("Tag penutup tidak lengkap", closeStart)
                val name = text.substring(pos + 2, gt).trim()
                if (endTag == null) fail("Tag penutup </$name> tanpa tag pembuka", closeStart)
                if (name != endTag) {
                    fail("Tag penutup </$name> tidak cocok dengan <$endTag>", closeStart)
                }
                pos = gt + 1
                return nodes
            }
            if (text[pos] != '<') {
                val next = text.indexOf('<', pos).let { if (it < 0) text.length else it }
                nodes.add(XmlText(text.substring(pos, next)))
                pos = next
                continue
            }
            val start = pos
            when {
                text.startsWith("<!--", pos) -> {
                    val end = text.indexOf("-->", pos + 4)
                    if (end < 0) fail("Komentar XML tidak ditutup", start)
                    pos = end + 3
                    nodes.add(XmlRaw(text.substring(start, pos)))
                }
                text.startsWith("<![CDATA[", pos) -> {
                    val end = text.indexOf("]]>", pos + 9)
                    if (end < 0) fail("CDATA tidak ditutup", start)
                    pos = end + 3
                    nodes.add(XmlRaw(text.substring(start, pos)))
                }
                text.startsWith("<?", pos) -> {
                    val end = text.indexOf("?>", pos + 2)
                    if (end < 0) fail("Deklarasi/processing instruction tidak ditutup", start)
                    pos = end + 2
                    nodes.add(XmlRaw(text.substring(start, pos)))
                }
                text.startsWith("<!", pos) -> {
                    var i = pos + 2
                    var bracketDepth = 0
                    var quote: Char? = null
                    while (i < text.length) {
                        val c = text[i]
                        if (quote != null) {
                            if (c == quote) quote = null
                        } else when (c) {
                            '"', '\'' -> quote = c
                            '[' -> bracketDepth++
                            ']' -> bracketDepth--
                            '>' -> if (bracketDepth <= 0) break
                        }
                        i++
                    }
                    if (i >= text.length) fail("Deklarasi <!...> tidak ditutup", start)
                    pos = i + 1
                    nodes.add(XmlRaw(text.substring(start, pos)))
                }
                else -> {
                    var i = pos + 1
                    var quote: Char? = null
                    while (i < text.length) {
                        val c = text[i]
                        if (quote != null) {
                            if (c == quote) quote = null
                        } else if (c == '"' || c == '\'') quote = c
                        else if (c == '>') break
                        i++
                    }
                    if (i >= text.length) fail("Tag tidak ditutup dengan >", start)
                    val openRaw = text.substring(start, i + 1)
                    val inner = openRaw.substring(1, openRaw.length - 1).trim()
                    val selfClosing = inner.endsWith("/")
                    val name = inner.removeSuffix("/").trim()
                        .split(Regex("\\s+")).firstOrNull().orEmpty()
                    if (name.isEmpty()) fail("Nama tag kosong", start)
                    pos = i + 1
                    if (selfClosing) {
                        nodes.add(XmlElement(name, openRaw, null, emptyList()))
                    } else {
                        val children = parseUntil(name)
                        // parseUntil mengonsumsi tag penutup; rekonstruksi
                        // persisnya tidak disimpan selain namanya.
                        nodes.add(XmlElement(name, openRaw, "</$name>", children))
                    }
                }
            }
        }
        if (endTag != null) fail("Tag <$endTag> tidak ditutup", text.length)
        return nodes
    }
    return parseUntil(null)
}

internal fun xmlLineColumn(text: String, position: Int): Pair<Int, Int> {
    val upto = text.substring(0, position.coerceIn(0, text.length))
    val line = upto.count { it == '\n' } + 1
    val column = upto.length - upto.lastIndexOf('\n')
    return line to column
}

/** Validasi struktur dasar; null bila lolos, pesan kesalahan bila tidak. */
internal fun validateXmlStructure(text: String): String? {
    if (text.isBlank()) return "Dokumen XML kosong."
    val nodes = try {
        parseXmlNodes(text)
    } catch (e: XmlParseException) {
        val (line, column) = xmlLineColumn(text, e.position)
        return "Baris $line, kolom $column: ${e.message}"
    }
    var roots = 0
    for (node in nodes) {
        when (node) {
            is XmlElement -> roots++
            is XmlText -> if (node.raw.isNotBlank()) {
                return "Ada teks di luar elemen akar XML."
            }
            is XmlRaw -> Unit
        }
    }
    if (roots == 0) return "Tidak ada elemen akar XML."
    if (roots > 1) return "Ada lebih dari satu elemen akar XML."
    return null
}

internal fun renderXmlInline(node: XmlNode): String = when (node) {
    is XmlRaw -> node.raw
    is XmlText -> node.raw
    is XmlElement -> node.openRaw +
        node.children.joinToString("") { renderXmlInline(it) } +
        (node.closeRaw ?: "")
}

internal fun renderXmlBlock(node: XmlNode, depth: Int): String {
    val indent = "  ".repeat(depth)
    return when (node) {
        is XmlRaw -> indent + node.raw
        is XmlText -> indent + node.raw.trim()
        is XmlElement -> {
            if (node.closeRaw == null) return indent + node.openRaw
            val meaningful = node.children.filter {
                !(it is XmlText && it.raw.isBlank())
            }
            when {
                meaningful.isEmpty() ->
                    indent + node.openRaw + node.closeRaw
                meaningful.size == 1 && meaningful[0] is XmlText &&
                    !(meaningful[0] as XmlText).raw.contains('\n') ->
                    indent + node.openRaw +
                        (meaningful[0] as XmlText).raw + node.closeRaw
                meaningful.any { it is XmlText && it.raw.isNotBlank() } ->
                    // Teks campuran: pertahankan isi persis apa adanya.
                    indent + renderXmlInline(node)
                else -> buildString {
                    append(indent).append(node.openRaw)
                    for (child in meaningful) {
                        append('\n').append(renderXmlBlock(child, depth + 1))
                    }
                    append('\n').append(indent).append(node.closeRaw)
                }
            }
        }
    }
}

/**
 * Rapikan indentasi XML 2 spasi. Hanya whitespace antar elemen yang
 * diubah; tag, atribut, komentar, CDATA, dan nilai teks dipertahankan.
 * Melempar XmlParseException bila struktur tidak valid.
 */
internal fun formatXmlText(text: String): String {
    val error = validateXmlStructure(text)
    if (error != null) throw XmlParseException(error, 0)
    val nodes = parseXmlNodes(text).filter {
        !(it is XmlText && it.raw.isBlank())
    }
    val formatted = nodes.joinToString("\n") { renderXmlBlock(it, 0) }
    return if (text.endsWith("\n")) formatted + "\n" else formatted
}
// XML-HELPERS-END


// BATCH-LOGIC-START
// Logika pencocokan nama untuk replace/tambah banyak file (v10).
// Murni tanpa dependensi Android agar bisa diuji di JVM.
internal data class BatchEntryInfo(
    val name: String,
    val displayPath: String,
    val isDirectory: Boolean,
    val encrypted: Boolean,
    val markedDeleted: Boolean
)

/** action: "REPLACE" (entry asli), "REPLACE_STAGED" (file BARU ter-stage),
 *  "ADD" (file baru), atau "SKIP" (dilewati, reason menjelaskan). */
internal data class BatchDecision(
    val action: String,
    val targetPath: String?,
    val reason: String?,
    // v0.7.88: konversi OFF -> nama ambigu di-replace di
    // SEMUA tempat yang cocok sekaligus, tidak dilewati.
    val targetPaths: List<String> = listOfNotNull(targetPath)
)

internal fun batchParentPath(displayPath: String): String =
    displayPath.substringBeforeLast('/', "")

internal fun planBatchMatch(
    fileName: String,
    currentFolder: String,
    entries: List<BatchEntryInfo>,
    stagedAdditionPaths: List<String>,
    // v0.7.88 permintaan Yudha: konversi file ini mati ->
    // pasang apa adanya, abaikan pemeriksaan, tetap replace,
    // tidak mungkin terlewati (nama ambigu = replace semua).
    forceAsIs: Boolean = false
): BatchDecision {
    fun decideEntry(entry: BatchEntryInfo): BatchDecision = when {
        entry.isDirectory -> BatchDecision(
            "SKIP", null,
            "$fileName dilewati: ${entry.displayPath} adalah folder, tidak bisa di-replace file."
        )
        entry.encrypted && !forceAsIs -> BatchDecision(
            "SKIP", null,
            "$fileName dilewati: ${entry.displayPath} terenkripsi, replace belum didukung."
        )
        else -> BatchDecision(
            "REPLACE", entry.displayPath,
            if (entry.markedDeleted) "tanda hapus dibatalkan" else null
        )
    }
    fun decideAll(matches: List<BatchEntryInfo>): BatchDecision {
        val files = matches.filter { !it.isDirectory }
        if (files.isEmpty()) return decideEntry(matches.first())
        return BatchDecision(
            "REPLACE", files.first().displayPath,
            "di-replace apa adanya di ${files.size} tempat",
            files.map { it.displayPath }
        )
    }

    val nameMatches = entries.filter { it.name.equals(fileName, ignoreCase = true) }
    val inFolder = nameMatches.filter {
        batchParentPath(it.displayPath).equals(currentFolder, ignoreCase = true)
    }
    // a. Nama sama di folder yang sedang dibuka -> replace entry itu.
    if (inFolder.size == 1) return decideEntry(inFolder[0])
    if (inFolder.size > 1 && forceAsIs) return decideAll(inFolder)
    if (inFolder.size > 1) return BatchDecision(
        "SKIP", null,
        "$fileName dilewati: nama sama ditemukan beberapa kali di folder ini (" +
            inFolder.joinToString(", ") { it.displayPath } + "), ambigu."
    )

    // File BARU yang sudah ter-stage dengan nama sama: ganti isinya.
    val stagedMatches = stagedAdditionPaths.filter {
        it.substringAfterLast('/').equals(fileName, ignoreCase = true)
    }
    val stagedInFolder = stagedMatches.filter {
        batchParentPath(it).equals(currentFolder, ignoreCase = true)
    }
    if (stagedInFolder.size == 1) {
        return BatchDecision("REPLACE_STAGED", stagedInFolder[0], "mengganti file BARU yang belum tersimpan")
    }

    if (nameMatches.isEmpty()) {
        if (stagedMatches.size == 1) {
            return BatchDecision("REPLACE_STAGED", stagedMatches[0], "mengganti file BARU yang belum tersimpan")
        }
        if (stagedMatches.size > 1 && forceAsIs) return BatchDecision(
            "REPLACE_STAGED", stagedMatches.first(),
            "di-replace apa adanya di ${stagedMatches.size} tempat",
            stagedMatches
        )
        if (stagedMatches.size > 1) return BatchDecision(
            "SKIP", null,
            "$fileName dilewati: nama sama ada di beberapa file BARU ter-stage (" +
                stagedMatches.joinToString(", ") + "), ambigu."
        )
        // d. Tidak ditemukan sama sekali -> tambah baru di folder ini.
        val target = if (currentFolder.isEmpty()) fileName else "$currentFolder/$fileName"
        return BatchDecision("ADD", target, null)
    }
    // b. Unik di seluruh level arsip -> replace di path aslinya.
    if (nameMatches.size == 1) return decideEntry(nameMatches[0])
    // c. v0.7.59: beberapa tempat, tidak ada di folder
    // yang sedang dibuka, dan pengguna memang membuka
    // folder tertentu (mis. player_one_p untuk helm
    // Franklin, varian warna g/h hanya ada di folder
    // freemode): tambah baru di folder yang dibuka,
    // sama seperti nama yang tidak ditemukan sama
    // sekali (varian i-l). Di akar arsip tetap ambigu.
    if (currentFolder.isNotEmpty()) {
        return BatchDecision(
            "ADD", "$currentFolder/$fileName", null
        )
    }
    // v0.7.88: di akar arsip nama ambigu + konversi mati ->
    // replace apa adanya di semua tempat yang cocok
    // (mis. p_head_014 di lima folder karakter sekaligus),
    // tidak lagi dilewati.
    if (forceAsIs) return decideAll(nameMatches)
    return BatchDecision(
        "SKIP", null,
        "$fileName dilewati: nama sama ditemukan di beberapa tempat (" +
            nameMatches.joinToString(", ") { it.displayPath } +
            ") dan tidak ada di folder yang sedang dibuka, ambigu."
    )
}
// BATCH-LOGIC-END

class MainActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var info: TextView
    private lateinit var fileName: TextView
    private lateinit var entriesContainer: LinearLayout
    private lateinit var actionContainer: LinearLayout
    private lateinit var breadcrumbContainer: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var filterButton: TextView
    private var clothingFilter: ClothingFilter = ClothingFilter.ALL
    private var optionsDialog: AlertDialog? = null
    // v0.7.62: background foto galeri + warna aksen bebas.
    private lateinit var mainContainer: LinearLayout
    private lateinit var backgroundImage: ImageView
    private lateinit var backgroundOverlay: View
    private var backgroundBitmap: Bitmap? = null
    private lateinit var themeToggleButton: TextView
    private lateinit var autoSwitch: Switch
    private lateinit var openButton: TextView
    private lateinit var langIdChip: TrTextView
    private lateinit var langEnChip: TrTextView
    private var activeToast: Toast? = null
    private lateinit var addButton: TextView
    private lateinit var progressOverlay: FrameLayout
    private lateinit var progressText: TextView
    private lateinit var progressDetail: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var editorContainer: LinearLayout
    private lateinit var editorTitle: TextView
    private lateinit var editorPath: TextView
    private lateinit var editorStatus: TextView
    private lateinit var editorInput: EditText
    private lateinit var editorSearch: EditText
    private lateinit var editorModeButton: TextView
    private lateinit var editorHint: TextView
    // v0.7.56: editor XML mulai di mode lihat bebas; geser satu
    // jari menggerakkan tampilan tanpa kursor edit.
    private var editorFreeView: Boolean = true
    private var editorEntry: Rpf7Entry? = null
    private var editorStagedPath: String? = null
    private var editorOriginalText: String = ""
    private var editorDecoded: XmlDecoded? = null
    private var editorPso: Pso.Document? = null
    private lateinit var modelContainer: LinearLayout
    private lateinit var modelTitle: TextView
    private lateinit var modelStatus: TextView
    private lateinit var modelGlView: ModelGlView
    // v0.7.91 permintaan Yudha: menu Editor 3D dipisah dari
    // menu RPF Editor, masing-masing fokus sendiri.
    private lateinit var rpfModeButton: LinearLayout
    private lateinit var convertModeButton: LinearLayout
    private lateinit var editor3dModeButton: LinearLayout
    private lateinit var fileCountChip: TextView
    private lateinit var breadcrumbScroll: HorizontalScrollView
    private lateinit var headerTitle: TextView
    private lateinit var storageCard: LinearLayout
    private lateinit var storageText: TextView
    private lateinit var storageBar: ProgressBar
    private lateinit var headerLogo: ImageView
    private lateinit var optionsButton: TextView
    private var mainMode: Int = 0
    // v0.8.0 permintaan Yudha: menu Konversi ped jadi
    // dlc.rpf di antara RPF Editor dan Editor 3D, sesudah
    // dlc Misaki buatan tangan terbukti aman di game.
    private lateinit var convertContainer: LinearLayout
    private lateinit var convertStatus: TrTextView
    private lateinit var convertNameInput: TrEditText
    private lateinit var convertFemaleChip: TextView
    private lateinit var convertMaleChip: TextView
    private var convertMode: Boolean = false
    private var convertFemale: Boolean = true
    private val convertFiles = linkedMapOf<String, File>()
    private val convertOriginalNames = linkedMapOf<String, String>()
    private lateinit var editor3dContainer: LinearLayout
    private lateinit var editor3dStatus: TextView
    private lateinit var editor3dList: LinearLayout
    private var editor3dMode: Boolean = false
    private val rpfOnlyViews = mutableListOf<View>()
    private var modelEntry: Rpf7Entry? = null
    private var modelPairEntry: Rpf7Entry? = null
    private var modelExtractButton: TextView? = null
    private var modelReplaceButton: TextView? = null
    // Kombinasi warna cat + varian livery model yang
    // sedang tampil, untuk tombol Warna/Livery penampil.
    private var modelPaintCombos: List<IntArray> = emptyList()
    private var modelPaintIndex: Int = 0
    private var modelLiveryTextures: List<String> = emptyList()
    private var modelLiveryIndex: Int = 0
    private var modelColorButton: TextView? = null
    private var modelLiveryButton: TextView? = null
    // v0.7.99 pilihan baju ped: tombol Warna/Livery
    // kendaraan berubah jadi tombol Baju (varian model
    // tiap komponen) dan Warna (varian warna tekstur
    // baju) saat model yang tampil adalah ped .ydd.
    private var modelIsPed: Boolean = false
    private var modelPedModelCount: Int = 1
    private var modelPedModelIndex: Int = 0
    private var modelPedTextureCount: Int = 1
    private var modelPedTextureIndex: Int = 0
    private val editor3dAutoOpened = mutableSetOf<Int>()
    // v0.7.92: part kendaraan (spoiler, bumper, livery, dan
    // lain-lain) dari arsip modifikasi di arsip induk ikut
    // ditampilkan di daftar Editor 3D, tidak hanya .yft/.ytd
    // kendaraan utama (screenshot Skyline Yudha).
    private data class Editor3dPart(
        val partEntry: Rpf7Entry,
        val levelIndex: Int,
        val archiveEntry: Rpf7Entry
    )
    private var editor3dPartsCacheKey: String? = null
    private var editor3dPartsCache: List<Editor3dPart> = emptyList()
    private var editor3dPartsScanningKey: String? = null
    private var pendingEditor3dPart: String? = null
    private lateinit var ytdContainer: LinearLayout
    private lateinit var ytdTitle: TextView
    private lateinit var ytdPath: TextView
    private lateinit var ytdStatus: TextView
    private lateinit var ytdSearchInput: EditText
    private lateinit var ytdListContainer: LinearLayout
    private var ytdSearchQuery: String = ""
    private var ytdVisibleLimit: Int = 40
    private val ytdThumbBitmaps = mutableListOf<Bitmap>()
    private var suppressYtdSearchCallback: Boolean = false
    private var ytdEntry: Rpf7Entry? = null
    private var ytdStagedPath: String? = null
    private var ytdDoc: YtdFile? = null
    private var ytdDirty: Boolean = false
    private var ytdInPlaceIndex: Int = -1
    private var pendingYtdReplaceIndex: Int = -1
    private var pendingYtdExtractBytes: ByteArray? = null
    private var searchQuery: String = ""
    private var suppressSearchCallback: Boolean = false

    private var selectedUri: Uri? = null
    private var selectedEntry: Rpf7Entry? = null
    private var archive: Rpf7Archive? = null
    private var currentArchiveFile: File? = null
    private data class ArchiveLevel(
        val archive: Rpf7Archive,
        val sourceFile: File?,
        val title: String,
        val selected: Rpf7Entry?,
        val folderPath: String,
        // displayPath entry .rpf di parent yang menunjuk ke level ini
        // (untuk level yang sedang dibuka, nilainya disimpan di
        // currentParentEntryPath; di stack, ini milik level parent-nya).
        val parentEntryPath: String?,
        val stagedReplacements: LinkedHashMap<String, File>,
        val stagedAdditions: LinkedHashMap<String, File>,
        val stagedDeletions: LinkedHashSet<String>,
        val stagedNewFolders: LinkedHashSet<String>,
        val stagedRenames: LinkedHashMap<String, String> = linkedMapOf()
    )
    private var currentParentEntryPath: String? = null
    private val archiveStack = mutableListOf<ArchiveLevel>()
    private var currentFolderPath = ""
    private var visibleEntryLimit = 200
    private var stagedReplacements = linkedMapOf<String, File>()
    // Hasil import terakhir (v0.7.31): ditampilkan sebagai dialog
    // di tengah layar sesudah auto rebuild selesai, bukan teks
    // panjang di layar utama.
    private data class ImportResult(
        val converted: List<String>,
        val replaced: List<String>,
        val added: List<String>,
        val skipped: List<String>,
        val foldersCreated: List<String> = emptyList(),
        // v0.7.54: ped utuh dipasang apa adanya walau
        // konversi .ydd ON (terbukti jalan di perangkat).
        val fullPedAsIs: List<String> = emptyList(),
        // v0.7.84: prop PC native pola Shark dipasang
        // apa adanya walau konversi .ydd ON.
        val nativePropAsIs: List<String> = emptyList(),
        // v0.9.9: .ytd/.ydd model/format belum dikenal
        // dipasang apa adanya walau konversi ON, tidak
        // dilewati (permintaan Yudha).
        val unknownAsIs: List<String> = emptyList()
    )
    private var pendingImportResult: ImportResult? = null
    private var stagedAdditions = linkedMapOf<String, File>()
    private var stagedDeletions = linkedSetOf<String>()
    // Folder baru yang disiapkan (path penuh di level ini), boleh kosong.
    private var stagedNewFolders = linkedSetOf<String>()
    private var stagedRenames = linkedMapOf<String, String>()
    private var pendingExtract: Rpf7Entry? = null
    private var pendingReplacement: Rpf7Entry? = null
    private var pendingAddFolder: String = ""
    private var pendingAddRename: Boolean = false
    private var pendingBatchFolder: String = ""
    private var pendingImportFolder: String = ""

    // AUTO REBUILD (v5): replace/tambah/hapus langsung me-rebuild rantai
    // arsip (nested -> induk -> ... -> file asli) dan menimpa file asli
    // tanpa user menekan tombol simpan. Default AKTIF, pilihan awet di
    // SharedPreferences. Persetujuan sekali per arsip teratas yang dibuka.
    private var autoRebuildEnabled: Boolean = true
    private var pcConvertEnabled: Boolean = false
    private lateinit var pcConvertSwitch: Switch
    private lateinit var pcConvertStatus: TrTextView
    // Saklar konversi .ydd terpisah dari .ytd (v0.7.12).
    private var yddConvertEnabled: Boolean = false
    private lateinit var yddConvertSwitch: Switch
    private lateinit var yddConvertStatus: TrTextView
    private var autoConsentGiven: Boolean = false
    private var autoRebuildRunning: Boolean = false

    private val openFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            if (blockedByAutoRebuild()) return@registerForActivityResult
            selectedUri = uri
            autoConsentGiven = false
            currentArchiveFile?.delete()
            archiveStack.forEach { level ->
                level.sourceFile?.delete()
                (level.stagedReplacements.values + level.stagedAdditions.values)
                    .forEach { it.delete() }
            }
            (stagedReplacements.values + stagedAdditions.values).forEach { it.delete() }
            currentArchiveFile = null
            currentParentEntryPath = null
            archiveStack.clear()
            currentFolderPath = ""
            selectedEntry = null
            stagedReplacements.clear()
            stagedAdditions.clear()
            stagedDeletions.clear()
            stagedNewFolders.clear()
            stagedRenames.clear()
            inspect(uri)
        }
    }

    private val chooseReplacement = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val entry = pendingReplacement
        if (uri != null && entry != null) stageUri(uri) { file ->
            if (autoRebuildRunning) {
                file.delete()
                toast("Rebuild berjalan, tunggu sampai selesai…")
                return@stageUri
            }
            if (entry.kind == RpfEntryKind.RESOURCE) {
                val expectedExt = entry.name.substringAfterLast('.', "").lowercase(Locale.US)
                val actualExt = file.name.substringAfterLast('.', "").lowercase(Locale.US)
                if (expectedExt !in setOf("yft", "ydd", "ymt", "ytd") || actualExt != expectedExt) {
                    file.delete()
                    toast("Pilih file .$expectedExt untuk mengganti resource ini.")
                    return@stageUri
                }
                val magic = ByteArray(4)
                val magicRead = FileInputStream(file).use { it.read(magic) }
                if (magicRead != 4 || !magic.contentEquals(byteArrayOf(0x52, 0x53, 0x43, 0x37))) {
                    file.delete()
                    toast("File pengganti tidak valid. File .$expectedExt harus memiliki header RSC7.")
                    return@stageUri
                }
            }
            // v0.7.7: pratinjau dulu sebelum replace diterapkan,
            // agar pengguna tahu file perlu konversi PC→Android
            // atau tidak. Klasifikasi di worker thread.
            showPrepareProgress("Menyiapkan file…", 1, 1, entry.name)
            worker.execute {
                val preview = previewFor(file, file.name, entry.displayPath, entry)
                runOnUiThread {
                    hideProgress()
                    if (autoRebuildRunning) {
                        file.delete()
                        toast("Rebuild berjalan, tunggu sampai selesai…")
                        return@runOnUiThread
                    }
                    val body = TrTextView(this@MainActivity).apply {
                        text = preview.text(pcConvertEnabled, yddConvertEnabled)
                        textSize = 14f
                        setTextColor(Theme.c(242, 243, 247))
                        setPadding(dp(20), dp(8), dp(20), dp(8))
                    }
                    darkAlertBuilder()
                        .setTitle("Pratinjau replace")
                        .setView(previewDialogView(
                            body, null,
                            showYtdSwitch = preview.kind == PreviewKind.YTD,
                            showYddSwitch = preview.kind == PreviewKind.YDD
                        ) {
                            body.text = preview.text(
                                pcConvertEnabled, yddConvertEnabled
                            )
                        })
                        .setNegativeButton("BATAL") { _, _ ->
                            file.delete()
                            info.text = "Replace dibatalkan, tidak ada perubahan."
                        }
                        .setOnCancelListener {
                            file.delete()
                            info.text = "Replace dibatalkan, tidak ada perubahan."
                        }
                        .setPositiveButton("LANJUT REPLACE") { _, _ ->
                            proceedSingleReplace(file, entry)
                        }
                        .create().showDark()
                }
            }
        }
    }

    // Tambah file: pilih file dulu (boleh banyak sekaligus), path tujuan
    // otomatis dari folder yang sedang dibuka + nama asli file.
    // Contoh: di player_one memilih accs_999_u.ydd -> player_one/accs_999_u.ydd
    private val chooseAdditions = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty() && !blockedByAutoRebuild()) {
            handlePickedAdditions(uris, pendingAddFolder, pendingAddRename)
        }
    }

    // Tambah dengan nama lain: satu file, lalu dialog path terisi otomatis.
    private val chooseAdditionRename = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !blockedByAutoRebuild()) {
            handlePickedAdditions(listOf(uri), pendingAddFolder, forceRenameDialog = true)
        }
    }

    // Replace/tambah banyak file sekaligus (v10): pilih banyak file,
    // aplikasi mencocokkan nama file dengan entry di arsip.
    private val chooseBatchFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty() && !blockedByAutoRebuild()) {
            handlePickedBatch(uris, pendingBatchFolder)
        }
    }

    // Tambah folder dari penyimpanan: pilih satu folder (mis. folder mod
    // di dlcpacks), seluruh isi + subfoldernya dimasukkan ke folder RPF
    // yang sedang dibuka dengan struktur dipertahankan.
    private val chooseFolderTree =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null && !blockedByAutoRebuild()) {
                handlePickedFolderTree(uri, pendingImportFolder)
            }
        }

    private val saveExtracted = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val source = selectedUri
        val nestedSource = currentArchiveFile
        val entry = pendingExtract
        if (uri != null && entry != null && !blockedByAutoRebuild()) {
            if (nestedSource != null) extractToFile(uri, nestedSource, entry)
            else if (source != null) extractTo(uri, source, entry)
        }
    }

    private val saveRebuilt = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val source = selectedUri
        val parsed = archive
        if (uri != null && source != null && parsed != null && !blockedByAutoRebuild()) {
            rebuildTo(uri, source, parsed)
        }
    }

    private val chooseTextureReplace =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val index = pendingYtdReplaceIndex
            if (uri != null && index >= 0 && !blockedByAutoRebuild()) {
                applyTextureReplace(index, uri)
            }
        }

    private val chooseTextureAdd =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && !blockedByAutoRebuild()) {
                promptAddTexture(uri)
            }
        }

    private val saveTextureExtract =
        registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
            val bytes = pendingYtdExtractBytes
            pendingYtdExtractBytes = null
            if (uri != null && bytes != null) {
                worker.execute {
                    try {
                        val out = contentResolver.openOutputStream(uri, "wt")
                            ?: throw IllegalStateException("File tujuan tidak dapat dibuat.")
                        out.use { it.write(bytes) }
                        runOnUiThread { toast("Tekstur diekstrak.") }
                    } catch (e: Throwable) {
                        runOnUiThread {
                            toast(describeError("Ekstrak tekstur gagal", e))
                        }
                    }
                }
            }
        }

    private val chooseAesKey =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importAesKey(uri)
        }

    // v0.7.65: pemilih foto galeri bawaan Android (bukan
    // pemilih file), khusus gambar, untuk background aplikasi.
    private val chooseBackgroundPhoto =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) importBackgroundPhoto(uri)
        }

    // v0.8.0 Konversi ped -> dlc.rpf: pilih file ped,
    // simpan hasil ke folder dlcpacks atau sebagai dlc.rpf saja.
    private val chooseConvertFiles =
        registerForActivityResult(
            ActivityResultContracts.OpenMultipleDocuments()
        ) { uris ->
            if (uris.isNotEmpty()) handlePickedConvertFiles(uris)
        }

    private val saveConvertDlc =
        registerForActivityResult(
            ActivityResultContracts.CreateDocument("application/octet-stream")
        ) { uri ->
            if (uri != null) saveConvertDlcToUri(uri)
        }

    private val chooseConvertDlcpacksTree =
        registerForActivityResult(
            ActivityResultContracts.OpenDocumentTree()
        ) { uri ->
            if (uri != null) saveConvertDlcToTree(uri)
        }

    private fun aesKeyFile(): File = File(filesDir, "rpf-aes-key.bin")

    private fun loadAesKey() {
        try {
            val f = aesKeyFile()
            if (f.isFile) RpfCrypto.aesKey = RpfCrypto.parseKeyFile(f.readBytes())
        } catch (_: Throwable) { RpfCrypto.aesKey = null }
    }

    private fun importAesKey(uri: Uri) {
        worker.execute {
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("File kunci tidak dapat dibuka.")
                val key = RpfCrypto.parseKeyFile(bytes)
                    ?: throw IllegalStateException(
                        "File kunci tidak valid. Isinya harus 32 byte mentah atau teks hex 64 karakter.")
                aesKeyFile().writeBytes(key)
                RpfCrypto.aesKey = key
                runOnUiThread { toast("Kunci AES RPF tersimpan. Entry terenkripsi AES sekarang bisa dibuka.") }
            } catch (e: Throwable) {
                runOnUiThread { toast(describeError("Impor kunci AES gagal", e)) }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashHandler()
        loadAesKey()
        // v0.7.24 permintaan Yudha: setiap aplikasi dibuka, saklar
        // konversi .ytd dan .ydd mati, saklar auto rebuild aktif.
        // Pengguna bisa menyalakan konversi manual selama sesi ini
        // lewat Menu pilihan/pratinjau; membuka aplikasi lagi
        // mengembalikan posisi awal ini.
        autoRebuildEnabled = true
        pcConvertEnabled = false
        yddConvertEnabled = false
        getSharedPreferences("rpf_editor", MODE_PRIVATE).edit()
            .putBoolean("auto_rebuild", true)
            .putBoolean("pc_convert", false)
            .putBoolean("ydd_convert", false)
            .apply()
        Lang.en = getSharedPreferences("rpf_editor", MODE_PRIVATE)
            .getBoolean("lang_en", false)
        // v0.7.26: tema tersimpan (gelap bawaan / terang).
        Theme.light = getSharedPreferences("rpf_editor", MODE_PRIVATE)
            .getBoolean("theme_light", false)
        // v0.7.62: warna aksen bebas tersimpan.
        Theme.accent = getSharedPreferences("rpf_editor", MODE_PRIVATE)
            .getInt("accent_color", Theme.defaultAccent)
        // v0.7.16: bersihkan sisa file sementara sesi sebelumnya
        // (ekstrak nested besar, staged, rebuild gagal) agar cache
        // tidak membengkak. Pemulihan terbaru <24 jam dipertahankan.
        Thread { cleanupStaleCache(emptySet(), keepNewestRecovery = true) }.start()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (::editorContainer.isInitialized &&
                    editorContainer.visibility == View.VISIBLE
                ) {
                    if (blockedByAutoRebuild()) return
                    confirmCloseXmlEditor()
                    return
                }
                if (::modelContainer.isInitialized &&
                    modelContainer.visibility == View.VISIBLE
                ) {
                    closeModelViewer()
                    return
                }
                if (::ytdContainer.isInitialized &&
                    ytdContainer.visibility == View.VISIBLE
                ) {
                    if (blockedByAutoRebuild()) return
                    confirmCloseYtdEditor()
                    return
                }
                if (blockedByAutoRebuild()) return
                when {
                    editor3dMode && archiveStack.isEmpty() &&
                        currentFolderPath.isEmpty() -> setEditor3dMode(false)
                    currentFolderPath.isNotEmpty() -> {
                        currentFolderPath = currentFolderPath.substringBeforeLast('/', "")
                        selectedEntry = null
                        visibleEntryLimit = 200
                        clearSearch()
                        renderEntries()
                        renderActions()
                        info.text = if (currentFolderPath.isEmpty()) {
                            "Kembali ke daftar utama arsip."
                        } else {
                            "Folder dibuka: " + currentFolderPath
                        }
                    }
                    archiveStack.isNotEmpty() -> navigateToParent()
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
        applySystemBarTheme()

        // UI v7: layout tetap — header, breadcrumb, pencarian, daftar
        // scroll di tengah, kartu Auto rebuild + tombol utama selalu
        // terlihat di bawah. Semua view programmatic, tanpa library baru.
        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(10))
            setBackgroundColor(Theme.c(17, 19, 24))
        }
        mainContainer = main

        // Header bertumpuk (perbaikan v14): judul + credit selebar
        // layar agar tidak terpotong chip bahasa di layar sempit /
        // font besar; nama arsip + chip versi satu baris, pilihan
        // bahasa baris berikutnya rata kanan.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        // v0.8.6: header persis contoh UI 1 — logo besar
        // membulat, judul cyan-putih-cyan, Credit dan YouTube
        // tetap bergaris bawah dan bisa diklik (permintaan
        // Yudha), tombol tema lingkaran di kanan atas, nomor
        // versi kecil di bawahnya. Baris nama arsip, bahasa,
        // dan Menu pilihan tidak lagi memenuhi layar utama:
        // nama arsip tampil di kartu Penyimpanan, bahasa di
        // dalam Menu pilihan, tombol Menu pilihan di samping
        // judul Daftar File.
        val title = TextView(this).apply {
            textSize = 29f
            typeface = Typeface.DEFAULT_BOLD
            includeFontPadding = false
            maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(
                18, 29, 1, TypedValue.COMPLEX_UNIT_SP
            )
            contentDescription = "RPF Editor Pro"
        }
        headerTitle = title
        val credit = TrTextView(this).apply {
            text = "Credit by : Yudha Pratama"
            textSize = 13f
            setTextColor(Color.rgb(168, 216, 226))
            paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
            setPadding(0, dp(5), 0, dp(1))
            isClickable = true
            isFocusable = true
            contentDescription = "Credit by : Yudha Pratama — buka Facebook"
            setOnClickListener {
                openLink("https://www.facebook.com/share/1AN6QG2Gcv/")
            }
        }
        val youtube = TrTextView(this).apply {
            text = "YouTube : RPF Editor Pro"
            textSize = 12.5f
            setTextColor(Color.rgb(248, 130, 130))
            paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
            setPadding(0, 0, 0, dp(1))
            isClickable = true
            isFocusable = true
            contentDescription = "YouTube : RPF Editor Pro — buka YouTube"
            setOnClickListener {
                openLink("https://www.youtube.com/@RPFEditorPro")
            }
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        // v0.8.8 permintaan Yudha: ikon kubus header memakai
        // gambar aslinya persis (logo_header), bukan gambar ulang.
        headerLogo = ImageView(this).apply {
            setImageResource(R.drawable.logo_header)
            scaleType = ImageView.ScaleType.CENTER_CROP
            elevation = dp(6).toFloat()
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(
                        0, 0, view.width, view.height, dp(18).toFloat()
                    )
                }
            }
            clipToOutline = true
            contentDescription = "Logo RPF Editor Pro"
        }
        topRow.addView(headerLogo, LinearLayout.LayoutParams(dp(76), dp(76)).apply {
            marginEnd = dp(13)
        })
        val titleColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleColumn.addView(title, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        titleColumn.addView(credit, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        titleColumn.addView(youtube, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        topRow.addView(titleColumn, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        val themeColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        themeToggleButton = makeButton(
            if (Theme.light) "☀" else "☾",
            accent = false
        ) {
            setThemeLight(!Theme.light)
        }.apply {
            textSize = 23f
            minWidth = dp(54)
            minimumHeight = dp(54)
            setPadding(0, 0, 0, 0)
            contentDescription = if (Theme.light)
                "Mode terang aktif, ketuk untuk tema gelap"
            else
                "Mode malam aktif, ketuk untuk tema terang"
            background = glassBg(false, 999)
        }
        themeColumn.addView(themeToggleButton,
            LinearLayout.LayoutParams(dp(54), dp(54)))
        themeColumn.addView(TrTextView(this).apply {
            text = "0.9.9"
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(140, 210, 220))
            setPadding(dp(6), dp(4), dp(6), dp(4))
            isClickable = true
            isFocusable = true
            contentDescription = "Versi 0.9.9 — lihat apa yang baru"
            setOnClickListener { showWhatsNewDialog() }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        optionsButton = makeButton("☰ Pilihan", accent = false) {
            showOptionsDialog()
        }.apply {
            textSize = 10.5f
            maxLines = 1
            ellipsize = null
            minimumHeight = dp(30)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = glassBg(false, 999)
            setTextColor(Theme.accentVariant(1))
            contentDescription = "☰ Menu pilihan"
        }
        themeColumn.addView(optionsButton, LinearLayout.LayoutParams(dp(68), dp(30)))
        topRow.addView(themeColumn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(8) })
        header.addView(topRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        applyTitleColors()
        main.addView(header)

        // v0.7.91: menu terpisah di atas. RPF Editor fokus
        // daftar file; Editor 3D penampil/editor kendaraan.
        // v0.8.0 permintaan Yudha: menu Konversi ped jadi
        // dlc.rpf di antara keduanya, ukuran baris menu
        // diperkecil sedikit supaya isi di bawahnya jelas.
        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(0))
        }
        // v0.8.6 UI contoh 1 (modern gelap teal, pilihan Yudha):
        // tiga kartu menu sama besar, ikon di kotak warna, nama,
        // dan keterangan singkat; label tetap terbaca penuh.
        fun modeCard(
            glyph: String, iconColors: IntArray, title: String,
            subtitle: String, mode: Int
        ): LinearLayout {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(5), dp(7), dp(5), dp(6))
                isClickable = true
                isFocusable = true
                contentDescription = title
                background = glassBg(mode == 0, 22)
                elevation = dp(4).toFloat()
                setOnClickListener { setMainMode(mode) }
            }
            card.addView(ImageView(this).apply {
                setImageBitmap(modeIconBitmap(mode))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(dp(6), dp(6), dp(6), dp(6))
                background = gradientBg(iconColors, 17)
                contentDescription = title
            }, LinearLayout.LayoutParams(dp(38), dp(38)))
            card.addView(TrTextView(this).apply {
                text = title
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = null
                setAutoSizeTextTypeUniformWithConfiguration(
                    11, 14, 1, TypedValue.COMPLEX_UNIT_SP
                )
                setTextColor(Theme.text())
                setPadding(0, dp(5), 0, 0)
            })
            card.addView(TrTextView(this).apply {
                text = subtitle
                textSize = 10.5f
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = null
                setLineSpacing(0f, 1.12f)
                setTextColor(Theme.c(154, 163, 178))
                setPadding(0, dp(3), 0, 0)
            })
            return card
        }
        rpfModeButton = modeCard(
            "▤",
            intArrayOf(Color.rgb(6, 70, 86), Color.rgb(4, 48, 62)),
            "RPF Editor", "Kelola & edit isi\nfile RPF", 0
        )
        convertModeButton = modeCard(
            "⇄",
            intArrayOf(Color.rgb(0, 160, 165), Color.rgb(0, 120, 125)),
            "Konversi DLC", "Konversi ped jadi\ndlc.rpf", 1
        )
        editor3dModeButton = modeCard(
            "⬡",
            intArrayOf(Color.rgb(99, 102, 241), Color.rgb(67, 56, 202)),
            "Editor 3D", "Lihat & edit\nmodel 3D", 2
        )
        modeRow.addView(rpfModeButton, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ).apply { marginEnd = dp(10) })
        modeRow.addView(convertModeButton, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ).apply { marginEnd = dp(10) })
        modeRow.addView(editor3dModeButton, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        main.addView(modeRow)

        // Status di layar utama hanya untuk pesan penting singkat
        // (mis. error). Ringkasan import tampil di dialog tengah,
        // jadi teks status panjang tidak lagi memenuhi layar:
        // teks kosong = elemen disembunyikan sepenuhnya.
        info = object : TrTextView(this) {
            override fun setText(text: CharSequence?, type: BufferType) {
                super.setText(text, type)
                visibility = if (text.isNullOrBlank()) View.GONE
                    else View.VISIBLE
            }
        }.apply {
            text = ""
            textSize = 12.5f
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(Theme.c(154, 163, 178))
            setPadding(0, dp(6), 0, dp(2))
        }
        main.addView(info)
        rpfOnlyViews.add(info)

        // Breadcrumb folder (bisa digeser menyamping bila panjang).
        breadcrumbContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(3), 0, dp(5))
        }
        breadcrumbScroll = HorizontalScrollView(this).apply {
            visibility = View.GONE
            isHorizontalScrollBarEnabled = false
            addView(breadcrumbContainer)
        }
        main.addView(breadcrumbScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        rpfOnlyViews.add(breadcrumbScroll)

        // Pencarian file di folder aktif: lebar penuh seperti
        // contoh, tombol Filter kotak kecil berlabel di kanan.
        searchInput = TrEditText(this).apply {
            hint = Lang.tr("🔍 Cari file…")
            setSingleLine(true)
            textSize = 15f
            setTextColor(Theme.text())
            setHintTextColor(Theme.c(139, 148, 167))
            background = glassBg(false, 18)
            setPadding(dp(18), dp(12), dp(18), dp(12))
            minHeight = dp(50)
            contentDescription = "Cari file di folder ini"
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (suppressSearchCallback) return
                    searchQuery = s?.toString()?.trim().orEmpty()
                    visibleEntryLimit = 200
                    renderEntries()
                }
            })
        }
        filterButton = makeButton("🎚\nFilter", accent = false) {
            showClothingFilterDialog()
        }.apply {
            textSize = 11.5f
            maxLines = 2
            ellipsize = null
            setLineSpacing(0f, 1.05f)
            setPadding(dp(4), dp(6), dp(4), dp(6))
            minimumHeight = dp(50)
            background = glassBg(false, 18)
            setTextColor(Theme.accentVariant(1))
            contentDescription = "Filter jenis file"
        }
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        searchRow.addView(searchInput, LinearLayout.LayoutParams(
            0, dp(50), 1f
        ).apply { marginEnd = dp(10) })
        searchRow.addView(filterButton, LinearLayout.LayoutParams(
            dp(62), dp(50)
        ))
        main.addView(searchRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })
        rpfOnlyViews.add(searchRow)
        refreshFilterButton()

        // Judul daftar file + tombol Menu pilihan ringkas +
        // chip jumlah file, seperti contoh UI 1.
        val listHeading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(7), 0, dp(6))
        }
        listHeading.addView(TrTextView(this).apply {
            text = "Daftar File"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
        }, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        fileCountChip = TrTextView(this).apply {
            text = "📁 0 file"
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(0, 200, 215))
            background = glassBg(false, 999)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            contentDescription = "Jumlah file yang tampil"
        }
        listHeading.addView(fileCountChip)
        main.addView(listHeading)
        rpfOnlyViews.add(listHeading)

        // Daftar file (scroll) di tengah.
        entriesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val entriesScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(entriesContainer)
        }
        main.addView(entriesScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        rpfOnlyViews.add(entriesScroll)

        // Aksi sekunder sebagai chip menyamping, hanya bila relevan.
        // v0.8.6: tombol aksi dua per baris agar tidak ada
        // yang terpotong di tepi layar.
        actionContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(2))
        }
        val actionScroll = actionContainer
        main.addView(actionScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        rpfOnlyViews.add(actionScroll)

        // Kartu Penyimpanan seperti contoh UI 1: nama arsip
        // yang dibuka, total ukuran file yang tampil, dan
        // batang ukurannya.
        storageCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassBg(false, 18)
            setPadding(dp(13), dp(10), dp(13), dp(10))
        }
        storageCard.addView(TextView(this).apply {
            text = "🗄"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(0, 200, 215))
            background = roundedBg(
                Color.argb(70, 0, 170, 190), 999
            )
            contentDescription = "Penyimpanan"
        }, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            marginEnd = dp(11)
        })
        val storageTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        storageTexts.addView(TrTextView(this).apply {
            text = "Penyimpanan"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
        })
        fileName = TrTextView(this).apply {
            text = "Belum ada file RPF dipilih"
            visibility = View.GONE
            textSize = 12f
            setTextColor(Theme.c(154, 163, 178))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        storageTexts.addView(fileName)
        storageText = TrTextView(this).apply {
            text = "0 B dari 0 file"
            textSize = 12f
            setTextColor(Theme.c(154, 163, 178))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        storageTexts.addView(storageText)
        storageCard.addView(storageTexts, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        storageBar = ProgressBar(
            this, null, android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
            contentDescription = "Penyimpanan"
        }
        storageCard.addView(storageBar, LinearLayout.LayoutParams(
            dp(118), dp(8)
        ).apply { marginStart = dp(12) })
        // v0.8.6 permintaan Yudha: tampilan Penyimpanan
        // bawah dihapus agar layar bersih fokus daftar isi.
        // storageCard tetap dibuat terpisah hanya untuk
        // menampung keadaan nama arsip (fileName).

        // Dua tombol utama di bawah, seperti contoh UI 1.
        val mainButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        openButton = makeButton("📁 Buka RPF", accent = true) {
            if (!blockedByAutoRebuild()) openFile.launch(arrayOf("*/*"))
        }.apply {
            textSize = 17f
            background = primaryGradientBg()
            setTextColor(Color.WHITE)
        }
        addButton = makeButton("＋ Tambah file", accent = false) {
            launchAddFiles(rename = false)
        }.apply {
            textSize = 16f
            background = glassBg(false, 20)
            setTextColor(Color.rgb(0, 200, 215))
        }
        mainButtons.addView(openButton, LinearLayout.LayoutParams(
            0, dp(56), 1f
        ).apply { marginEnd = dp(12) })
        mainButtons.addView(addButton, LinearLayout.LayoutParams(
            0, dp(56), 1f
        ))
        main.addView(mainButtons)
        rpfOnlyViews.add(mainButtons)

        // Panel menu Editor 3D (v0.7.91): menggantikan daftar
        // file RPF saat mode Editor 3D aktif.
        editor3dContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }
        editor3dContainer.addView(TrTextView(this).apply {
            text = "⬢ Editor 3D Kendaraan & Ped"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
        })
        editor3dContainer.addView(TrTextView(this).apply {
            text = "Menu khusus penampil dan editor 3D, terpisah dari menu RPF Editor. Buka dlc.rpf kendaraan, lalu pilih file .yft di bawah. Model tampil 3D dan bisa diputar; dari tampilan 3D bisa ekstrak dan replace file .yft serta tekstur .ytd pasangannya."
            textSize = 13f
            setTextColor(Theme.c(154, 163, 178))
            setPadding(0, dp(6), 0, dp(10))
        })
        val editor3dButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        // v0.7.91 permintaan Yudha: tombol Muat ulang daftar
        // dihilangkan, daftar terisi otomatis saat arsip dibuka.
        editor3dButtons.addView(makeButton("Buka RPF kendaraan / ped", accent = true) {
            if (!blockedByAutoRebuild()) openFile.launch(arrayOf("*/*"))
        }.apply {
            textSize = 13.5f; maxLines = 2; ellipsize = null
            minimumHeight = dp(56); setPadding(dp(6), dp(6), dp(6), dp(6))
        },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        editor3dContainer.addView(editor3dButtons)
        editor3dStatus = TrTextView(this).apply {
            textSize = 13f
            setTextColor(Theme.c(196, 181, 253))
            setPadding(0, dp(10), 0, dp(6))
        }
        editor3dContainer.addView(editor3dStatus)
        editor3dList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        editor3dContainer.addView(ScrollView(this).apply {
            isFillViewport = true
            addView(editor3dList)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        main.addView(editor3dContainer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // Panel menu Konversi (v0.8.0): ubah file ped
        // .ydd/.ytd/.ymt/.yft menjadi dlc.rpf untuk dlcpacks.
        convertContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
        }
        val convertScrollContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        convertScrollContent.addView(TrTextView(this).apply {
            text = "🔄 Konversi Ped jadi dlc.rpf"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
        })
        convertScrollContent.addView(TrTextView(this).apply {
            text = "Ubah file ped .ydd, .ytd, .ymt, dan .yft menjadi dlc.rpf untuk folder dlcpacks, seperti dlc Misaki yang sudah terbukti aman di game. Pilih file ped-nya, periksa nama ped, lalu simpan ke folder dlcpacks. Sesudah itu tambahkan baris dlclist.xml yang ditampilkan aplikasi dan backup dlclist.xml aslimu dulu."
            textSize = 13f
            setTextColor(Theme.c(154, 163, 178))
            setPadding(0, dp(6), 0, dp(10))
        })
        convertScrollContent.addView(makeButton(
            "📂 Pilih file ped (.ydd .ytd .ymt .yft)", accent = true
        ) {
            chooseConvertFiles.launch(arrayOf("*/*"))
        }.apply {
            textSize = 13.5f; maxLines = 2; ellipsize = null
            minimumHeight = dp(52); setPadding(dp(6), dp(6), dp(6), dp(6))
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        convertStatus = TrTextView(this).apply {
            text = "Belum ada file ped dipilih. Ketuk tombol Pilih file ped, lalu pilih file .ydd, .ytd, .ymt, dan .yft ped yang sama sekaligus."
            textSize = 13f
            setTextColor(Theme.c(196, 181, 253))
            setPadding(0, dp(10), 0, dp(6))
        }
        convertScrollContent.addView(convertStatus)
        convertScrollContent.addView(TrTextView(this).apply {
            text = "Nama ped (dipakai di game):"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
            setPadding(0, dp(6), 0, dp(4))
        })
        convertNameInput = TrEditText(this).apply {
            hint = "misaki"
            setSingleLine(true)
            textSize = 14f
            setTextColor(Theme.text())
            setHintTextColor(Theme.c(139, 148, 167))
            background = roundedBg(
                Theme.c(26, 30, 40), 14, Theme.c(38, 44, 58)
            )
            setPadding(dp(14), dp(10), dp(14), dp(10))
            minHeight = dp(48)
            contentDescription = "Nama ped"
        }
        convertScrollContent.addView(convertNameInput)
        val convertGenderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        convertFemaleChip = makeButton("👩 Ped perempuan", accent = true) {
            convertFemale = true
            refreshConvertGenderChips()
        }.apply {
            textSize = 13f; maxLines = 2; ellipsize = null
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        convertMaleChip = makeButton("👨 Ped laki-laki", accent = false) {
            convertFemale = false
            refreshConvertGenderChips()
        }.apply {
            textSize = 13f; maxLines = 2; ellipsize = null
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        convertGenderRow.addView(convertFemaleChip,
            LinearLayout.LayoutParams(0, dp(48), 1f)
                .apply { marginEnd = dp(6) })
        convertGenderRow.addView(convertMaleChip,
            LinearLayout.LayoutParams(0, dp(48), 1f))
        convertScrollContent.addView(convertGenderRow)
        convertScrollContent.addView(makeButton(
            "💾 Simpan ke folder dlcpacks", accent = true
        ) {
            if (convertReadyOrToast()) {
                chooseConvertDlcpacksTree.launch(null)
            }
        }.apply {
            textSize = 13.5f; maxLines = 2; ellipsize = null
            minimumHeight = dp(52); setPadding(dp(6), dp(6), dp(6), dp(6))
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        convertScrollContent.addView(makeButton(
            "💾 Simpan dlc.rpf saja", accent = false
        ) {
            if (convertReadyOrToast()) saveConvertDlc.launch("dlc.rpf")
        }.apply {
            textSize = 13.5f; maxLines = 2; ellipsize = null
            minimumHeight = dp(52); setPadding(dp(6), dp(6), dp(6), dp(6))
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        convertContainer.addView(ScrollView(this).apply {
            isFillViewport = true
            addView(convertScrollContent)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        main.addView(convertContainer, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))


        // Editor XML layar-penuh (v9): menggantikan daftar file
        // sementara. EditText monospace tanpa wrap (scroll vertikal
        // dan horizontal) supaya indentasi terbaca apa adanya.
        editorContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundColor(Theme.c(17, 19, 24))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
        }
        val editorHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        editorHeader.addView(makeButton("← Batal", accent = false) {
            confirmCloseXmlEditor()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).apply {
            marginEnd = dp(10)
        })
        val editorTitles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        editorTitle = TrTextView(this).apply {
            text = "Edit XML"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        editorPath = TrTextView(this).apply {
            textSize = 12f
            setTextColor(Theme.c(139, 148, 167))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
        }
        editorTitles.addView(editorTitle)
        editorTitles.addView(editorPath)
        editorHeader.addView(
            editorTitles,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        editorHeader.addView(makeButton("Simpan", accent = true) {
            saveXmlEditor()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).apply {
            marginStart = dp(10)
        })
        editorContainer.addView(editorHeader)
        editorStatus = TrTextView(this).apply {
            textSize = 12.5f
            setTextColor(Theme.c(253, 186, 116))
            setPadding(0, dp(8), 0, 0)
            visibility = View.GONE
        }
        editorContainer.addView(editorStatus)
        val editorSearchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        editorSearch = TrEditText(this).apply {
            hint = Lang.tr("Cari teks di XML…")
            setSingleLine(true)
            textSize = 14f
            setTextColor(Theme.text())
            setHintTextColor(Theme.c(139, 148, 167))
            background = roundedBg(Theme.c(26, 30, 40), 14, Theme.c(38, 44, 58))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            minHeight = dp(48)
            contentDescription = "Cari teks di editor XML"
        }
        editorSearchRow.addView(
            editorSearch,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginEnd = dp(8) }
        )
        editorSearchRow.addView(makeButton("Berikutnya", accent = false) {
            findNextInXmlEditor()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)))
        editorContainer.addView(editorSearchRow)
        // v0.7.56: tombol mode editor XML. Mulai di lihat bebas
        // supaya tampilan bisa digeser satu jari tanpa kursor;
        // ketuk tombol ini untuk masuk edit / salin teks.
        editorModeButton = makeButton("✏️ Edit / salin teks", accent = true) {
            setXmlEditorFreeView(!editorFreeView, focusEditor = editorFreeView)
        }
        editorContainer.addView(editorModeButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ).apply { bottomMargin = dp(10) })
        // v0.7.55: ukuran teks editor XML tersimpan, diubah
        // dengan cubit dua jari (pinch zoom) di area teks.
        var editorTextSizeSp = getSharedPreferences("rpf_editor", MODE_PRIVATE)
            .getFloat("xml_editor_text_size", 13.5f).coerceIn(10f, 28f)
        editorInput = TrEditText(this).apply {
            textSize = editorTextSizeSp
            typeface = Typeface.MONOSPACE
            setTextColor(Theme.c(242, 243, 247))
            setHintTextColor(Theme.c(139, 148, 167))
            background = roundedBg(Theme.c(13, 15, 20), 14, Theme.c(38, 44, 58))
            setPadding(dp(14), dp(12), dp(14), dp(12))
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setHorizontallyScrolling(true)
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = true
            contentDescription = "Isi file XML"
        }
        // Cubit dua jari mengubah ukuran teks saja di kedua mode.
        // Di mode lihat bebas, geser satu jari menggerakkan
        // tampilan ke segala arah tanpa kursor/seleksi; di mode
        // edit, satu jari tetap kursor, seleksi, dan salin seperti
        // biasa. Selama dua jari menyentuh layar, sentuhan ditahan
        // di sini supaya tampilan tidak melompat, lalu ukuran
        // disimpan.
        val editorScaleDetector = ScaleGestureDetector(this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    editorTextSizeSp = (editorTextSizeSp * detector.scaleFactor)
                        .coerceIn(10f, 28f)
                    editorInput.setTextSize(
                        TypedValue.COMPLEX_UNIT_SP, editorTextSizeSp
                    )
                    return true
                }
                override fun onScaleEnd(detector: ScaleGestureDetector) {
                    getSharedPreferences("rpf_editor", MODE_PRIVATE).edit()
                        .putFloat("xml_editor_text_size", editorTextSizeSp)
                        .apply()
                }
            })
        var editorPinching = false
        var editorCancelSent = false
        var editorDragLastX = 0f
        var editorDragLastY = 0f
        editorInput.setOnTouchListener { view, event ->
            if (editorCancelSent) return@setOnTouchListener false
            if (event.pointerCount >= 2 && !editorPinching) {
                editorPinching = true
                // Batalkan sentuhan satu jari yang sedang berjalan di
                // EditText supaya seleksi/scroll tidak ikut bergerak.
                val cancel = MotionEvent.obtain(event)
                cancel.action = MotionEvent.ACTION_CANCEL
                editorCancelSent = true
                view.onTouchEvent(cancel)
                editorCancelSent = false
                cancel.recycle()
            }
            if (editorPinching) {
                editorScaleDetector.onTouchEvent(event)
                if (event.actionMasked == MotionEvent.ACTION_UP ||
                    event.actionMasked == MotionEvent.ACTION_CANCEL
                ) {
                    editorPinching = false
                    getSharedPreferences("rpf_editor", MODE_PRIVATE).edit()
                        .putFloat("xml_editor_text_size", editorTextSizeSp)
                        .apply()
                    clampXmlEditorScroll()
                    view.performClick()
                }
                true
            } else if (editorFreeView) {
                // Lihat bebas: tahan semua sentuhan satu jari di sini
                // supaya kursor edit tidak muncul, lalu geser
                // tampilan mengikuti jari (dibatasi isi teks).
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        editorDragLastX = event.x
                        editorDragLastY = event.y
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = editorDragLastX - event.x
                        val dy = editorDragLastY - event.y
                        editorDragLastX = event.x
                        editorDragLastY = event.y
                        scrollXmlEditorBy(dx, dy)
                    }
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL -> view.performClick()
                }
                true
            } else {
                false
            }
        }
        editorContainer.addView(editorInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        editorHint = TrTextView(this).apply {
            text = "Mode lihat bebas: geser satu jari untuk bergerak, cubit dua jari untuk zoom"
            textSize = 11.5f
            gravity = Gravity.CENTER
            setTextColor(Theme.c(139, 148, 167))
            setPadding(0, dp(6), 0, 0)
        }
        editorContainer.addView(editorHint)
        setXmlEditorFreeView(true)
        val editorButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        editorButtons.addView(makeButton("Rapikan", accent = false) {
            formatXmlEditor()
        }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(8) })
        editorButtons.addView(makeButton("Periksa", accent = false) {
            checkXmlEditor()
        }, LinearLayout.LayoutParams(0, dp(52), 1f))
        editorContainer.addView(editorButtons)

        // Editor isi .ytd (v15): daftar tekstur dengan pratinjau,
        // ekstrak DDS/PNG, replace, dan tambah tekstur.
        ytdContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(12))
            setBackgroundColor(Theme.c(17, 19, 24))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
        }
        val ytdHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        ytdHeader.addView(makeButton("← Batal", accent = false) {
            confirmCloseYtdEditor()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).apply {
            marginEnd = dp(10)
        })
        val ytdTitles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        ytdTitle = TrTextView(this).apply {
            text = "Isi .ytd (tekstur)"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        ytdPath = TrTextView(this).apply {
            textSize = 12f
            setTextColor(Theme.c(139, 148, 167))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
        }
        ytdTitles.addView(ytdTitle)
        ytdTitles.addView(ytdPath)
        ytdHeader.addView(
            ytdTitles,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        ytdHeader.addView(makeButton("Simpan", accent = true) {
            saveYtdEditor()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).apply {
            marginStart = dp(10)
        })
        ytdContainer.addView(ytdHeader)
        ytdStatus = TrTextView(this).apply {
            textSize = 12.5f
            setTextColor(Theme.c(154, 163, 178))
            setPadding(0, dp(8), 0, 0)
        }
        ytdContainer.addView(ytdStatus)
        ytdContainer.addView(makeButton("＋ Tambah tekstur", accent = true) {
            if (!blockedByAutoRebuild()) chooseTextureAdd.launch(arrayOf("*/*"))
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ).apply { topMargin = dp(10) })
        // Pencarian tekstur berdasarkan nama: menyaring daftar saat
        // mengetik tanpa menyentuh doc, jadi perubahan tekstur yang
        // belum disimpan tidak hilang. Indeks asli tiap tekstur
        // dipertahankan agar tombol pada hasil saringan tetap tepat.
        val ytdSearchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        ytdSearchInput = TrEditText(this).apply {
            hint = Lang.tr("Cari nama tekstur…")
            setSingleLine(true)
            textSize = 14f
            setTextColor(Theme.text())
            setHintTextColor(Theme.c(139, 148, 167))
            background = roundedBg(Theme.c(26, 30, 40), 14, Theme.c(38, 44, 58))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            minHeight = dp(48)
            contentDescription = "Cari tekstur berdasarkan nama"
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (suppressYtdSearchCallback) return
                    ytdSearchQuery = s?.toString()?.trim().orEmpty()
                    ytdVisibleLimit = 40
                    renderYtdTextures()
                }
            })
        }
        ytdSearchRow.addView(ytdSearchInput, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ).apply { marginEnd = dp(8) })
        ytdSearchRow.addView(makeButton("✕ Hapus pencarian", accent = false) {
            clearYtdSearch()
        }.apply {
            textSize = 13.5f
            maxLines = 2
            ellipsize = null
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        ytdContainer.addView(ytdSearchRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })
        ytdListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        ytdContainer.addView(ScrollView(this).apply {
            isFillViewport = true
            addView(ytdListContainer)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // Overlay progres saat rebuild/simpan berjalan.
        progressText = TrTextView(this).apply {
            text = "Rebuild berjalan…"
            textSize = 14f
            setTextColor(Theme.text())
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(14), dp(16), dp(4))
        }
        val progressCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBg(Theme.c(26, 30, 40), 20, Theme.c(38, 44, 58))
            setPadding(dp(24), dp(22), dp(24), dp(18))
            addView(ProgressBar(this@MainActivity).apply {
                isIndeterminate = true
                contentDescription = "Proses berjalan"
            })
            addView(progressText)
            progressDetail = TrTextView(this@MainActivity).apply {
                textSize = 13f
                setTextColor(Theme.c(139, 148, 167))
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(2), dp(8), dp(6))
                visibility = View.GONE
            }
            addView(progressDetail)
            progressBar = ProgressBar(
                this@MainActivity, null, android.R.attr.progressBarStyleHorizontal
            ).apply {
                isIndeterminate = false
                max = 100
                progress = 0
                visibility = View.GONE
                contentDescription = "Progres penyiapan file"
            }
            addView(progressBar, LinearLayout.LayoutParams(
                dp(240), ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            addView(TextView(this@MainActivity).apply {
                text = "Jangan tutup aplikasi."
                textSize = 12f
                setTextColor(Theme.c(139, 148, 167))
                gravity = Gravity.CENTER
            })
        }
        progressOverlay = FrameLayout(this).apply {
            setBackgroundColor(Theme.overlay())
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            contentDescription = "Proses berjalan, tunggu sampai selesai"
            addView(progressCard, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply { marginStart = dp(32); marginEnd = dp(32) })
            setOnClickListener { toast("Proses berjalan, tunggu sampai selesai…") }
        }

        // Penampil 3D kendaraan (v0.7.88 uji): overlay layar penuh.
        modelContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(8))
            setBackgroundColor(Theme.c(17, 19, 24))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
        }
        val modelHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        modelHeader.addView(makeButton("← Tutup 3D", accent = false) {
            closeModelViewer()
        }.apply {
            textSize = 12f; minimumHeight = dp(36)
            setPadding(dp(10), dp(2), dp(10), dp(2))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply {
            marginEnd = dp(8)
        })
        modelTitle = TrTextView(this).apply {
            text = "Lihat 3D"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        modelHeader.addView(modelTitle, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        modelContainer.addView(modelHeader)
        modelStatus = TrTextView(this).apply {
            text = "Geser satu jari untuk memutar, cubit dua jari untuk zoom"
            textSize = 11f
            maxLines = 2
            setTextColor(Theme.c(139, 148, 167))
            setPadding(0, dp(2), 0, dp(2))
        }
        modelContainer.addView(modelStatus)
        // v0.7.91 permintaan Yudha: ekstrak dan replace langsung
        // dari tampilan 3D, dua baris agar label terbaca penuh.
        fun modelActionRow(
            first: String, second: String,
            firstAction: () -> Unit, secondAction: () -> Unit
        ) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(5))
            addView(makeButton(first, accent = false) { firstAction() }
                .apply {
                    textSize = 12f; maxLines = 1; ellipsize = null
                    minimumHeight = dp(38)
                    setPadding(dp(6), dp(4), dp(6), dp(4))
                },
                LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                ).apply { marginEnd = dp(8) })
            addView(makeButton(second, accent = false) { secondAction() }
                .apply {
                    textSize = 12f; maxLines = 1; ellipsize = null
                    minimumHeight = dp(38)
                    setPadding(dp(6), dp(4), dp(6), dp(4))
                },
                LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                ))
        }
        val modelRow = modelActionRow(
            "⇩ Ekstrak .yft", "⇄ Replace .yft",
            { extractModelEntry(modelEntry) },
            { replaceModelEntry(modelEntry) }
        )
        modelExtractButton = modelRow.getChildAt(0) as? TextView
        modelReplaceButton = modelRow.getChildAt(1) as? TextView
        modelContainer.addView(modelRow)
        modelContainer.addView(modelActionRow(
            "⇩ Ekstrak tekstur .ytd", "⇄ Replace tekstur .ytd",
            { extractModelEntry(modelPairEntry) },
            { replaceModelEntry(modelPairEntry) }
        ))
        // Edit isi .ytd + ganti warna cat + ganti livery,
        // satu baris kecil supaya model dapat ruang lebih
        // (permintaan Yudha menu diperkecil).
        val modelEditRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(5))
        }
        fun modelSmallButton(
            label: String, accent: Boolean, action: () -> Unit
        ) = makeButton(label, accent = accent) { action() }.apply {
            textSize = 11.5f; maxLines = 1; ellipsize = null
            minimumHeight = dp(38)
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        modelEditRow.addView(modelSmallButton(
            "✏️ Edit isi .ytd", true
        ) {
            val pair = modelPairEntry
            if (pair == null) {
                toast("Tekstur pasangan .ytd tidak ditemukan di folder ini.")
            } else {
                closeModelViewer()
                openYtdEditor(pair, null)
            }
        }, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f
        ).apply { marginEnd = dp(6) })
        val colorBtn = modelSmallButton("🎨 Warna 1/1", false) {
            if (modelIsPed) {
                if (modelPedModelCount > 1) {
                    modelPedModelIndex =
                        (modelPedModelIndex + 1) %
                            modelPedModelCount
                    modelGlView.setPedOutfit(
                        modelPedModelIndex,
                        modelPedTextureIndex
                    )
                    updateModelColorLiveryButtons()
                } else {
                    toast("Pilihan baju/model lain tidak ada di ped ini.")
                }
            } else if (modelPaintCombos.size > 1) {
                modelPaintIndex =
                    (modelPaintIndex + 1) % modelPaintCombos.size
                val combo = modelPaintCombos[modelPaintIndex]
                modelGlView.setPaintOverride(combo[0], combo[1])
                updateModelColorLiveryButtons()
            } else {
                toast("Kombinasi warna lain tidak ada di dlc ini.")
            }
        }
        modelColorButton = colorBtn
        modelEditRow.addView(colorBtn, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ).apply { marginEnd = dp(6) })
        val liveryBtn = modelSmallButton("🖼 Livery 1/1", false) {
            if (modelIsPed) {
                if (modelPedTextureCount > 1) {
                    modelPedTextureIndex =
                        (modelPedTextureIndex + 1) %
                            modelPedTextureCount
                    modelGlView.setPedOutfit(
                        modelPedModelIndex,
                        modelPedTextureIndex
                    )
                    updateModelColorLiveryButtons()
                } else {
                    toast("Pilihan warna baju lain tidak ada di .ytd ini.")
                }
            } else if (modelLiveryTextures.size > 1) {
                modelLiveryIndex =
                    (modelLiveryIndex + 1) % modelLiveryTextures.size
                modelGlView.setLiveryOverride(
                    modelLiveryTextures[modelLiveryIndex]
                )
                updateModelColorLiveryButtons()
            } else {
                toast("Varian livery lain tidak ada di .ytd ini.")
            }
        }
        modelLiveryButton = liveryBtn
        modelEditRow.addView(liveryBtn, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        modelContainer.addView(modelEditRow)
        modelGlView = ModelGlView(this)
        modelContainer.addView(modelGlView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // v0.7.62: foto background galeri di lapisan paling
        // belakang + lapisan tema tembus pandang di atasnya
        // agar tulisan tetap terbaca; kartu tetap solid.
        backgroundImage = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.GONE
            contentDescription = "Background aplikasi"
        }
        backgroundOverlay = View(this).apply {
            visibility = View.GONE
        }
        val root = FrameLayout(this).apply {
            setBackgroundColor(Theme.c(17, 19, 24))
            addView(backgroundImage, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            addView(backgroundOverlay, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            addView(main, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            addView(editorContainer, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            addView(ytdContainer, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            addView(modelContainer, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            addView(progressOverlay, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
        }
        // Target SDK 35 edge-to-edge: beri ruang sebesar status bar /
        // navigation bar supaya judul tidak tertutup jam di atas layar.
        root.setOnApplyWindowInsetsListener { _, insets ->
            main.setPadding(
                dp(18), dp(14) + insets.systemWindowInsetTop,
                dp(18), dp(12) + insets.systemWindowInsetBottom
            )
            editorContainer.setPadding(
                dp(16), dp(16) + insets.systemWindowInsetTop,
                dp(16), dp(12) + insets.systemWindowInsetBottom
            )
            ytdContainer.setPadding(
                dp(16), dp(16) + insets.systemWindowInsetTop,
                dp(16), dp(12) + insets.systemWindowInsetBottom
            )
            modelContainer.setPadding(
                dp(16), dp(16) + insets.systemWindowInsetTop,
                dp(16), dp(12) + insets.systemWindowInsetBottom
            )
            insets
        }
        setContentView(root)
        applyBackgroundTheme()
        applyAccentTints(window.decorView)
        root.requestApplyInsets()
        renderEntries()
        renderActions()
        // Pop up apa yang baru hanya sekali per versi; bila dialog
        // crash diagnostik sedang tampil, tunda ke pembukaan
        // berikutnya agar tidak bertumpuk dan tidak terlewat.
        if (!showPreviousCrashIfAny()) maybeShowWhatsNew()
    }

    private fun describeError(prefix: String, e: Throwable): String {
        val detail = e.message ?: e.javaClass.simpleName
        return if (e is OutOfMemoryError) {
            "Memori tidak cukup untuk membuka arsip ini. Tutup aplikasi lain lalu coba lagi. ($prefix: $detail)"
        } else {
            "$prefix: $detail"
        }
    }

    private fun hasStagedChanges(): Boolean =
        stagedReplacements.isNotEmpty() || stagedAdditions.isNotEmpty() ||
            stagedDeletions.isNotEmpty() || stagedNewFolders.isNotEmpty() ||
            stagedRenames.isNotEmpty()

    private fun saveLabel(): String =
        if (currentArchiveFile != null) "SIMPAN KE ARSIP INDUK"
        else "SIMPAN PERUBAHAN (TIMPA RPF INI)"

    private fun crashLogFile(): File {
        val dir = try { getExternalFilesDir(null) } catch (_: Throwable) { null }
        return File(dir ?: cacheDir, "crash-log.txt")
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            try {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                crashLogFile().writeText(
                    "RPF Editor Pro crash\nWaktu: $ts\nThread: ${thread.name}\n" +
                        "Error: ${e.javaClass.name}: ${e.message}\n\n$sw"
                )
            } catch (_: Throwable) {
                // Jangan sampai handler diagnostik menimbulkan crash kedua.
            }
            if (previous != null) previous.uncaughtException(thread, e)
            else {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }

    private fun showPreviousCrashIfAny(): Boolean {
        try {
            val f = crashLogFile()
            if (!f.isFile || f.length() == 0L) return false
            val text = f.readText().take(2000)
            darkAlertBuilder()
                .setTitle("Crash terakhir (diagnostik v11)")
                .setMessage(text + "\n\nScreenshot dialog ini dan kirim untuk diagnosis. Log juga tersimpan di: " + f.absolutePath)
                .setPositiveButton("TUTUP", null)
                .setOnDismissListener { try { f.delete() } catch (_: Throwable) {} }
                .create().showDark()
            return true
        } catch (_: Throwable) {
            // Log diagnostik tidak boleh menggagalkan launch.
            return false
        }
    }

    /**
     * v0.7.84 permintaan Yudha: pop up apa yang baru muncul sekali
     * saat pertama membuka versi terbaru. Versi terakhir yang sudah
     * dilihat disimpan; membuka aplikasi lagi di versi yang sama
     * tidak memunculkannya lagi. Isi pop up bisa dilihat lagi
     * kapan pun dengan menekan nomor versi di tampilan utama.
     */
    private fun maybeShowWhatsNew() {
        val prefs = getSharedPreferences("rpf_editor", MODE_PRIVATE)
        if (prefs.getString("whats_new_seen_version", null) == "0.9.9") return
        prefs.edit().putString("whats_new_seen_version", "0.9.9").apply()
        showWhatsNewDialog()
    }

    private fun showWhatsNewDialog() {
        fun bodyText(text: String, bold: Boolean = false) =
            TrTextView(this).apply {
                this.text = text
                textSize = 14f
                if (bold) typeface = Typeface.DEFAULT_BOLD
                setTextColor(
                    if (bold) Theme.text() else Theme.c(203, 213, 225)
                )
                setPadding(0, dp(4), 0, dp(4))
            }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
            addView(bodyText(
                "• File .ytd dan .ydd yang model atau formatnya belum dikenal aplikasi kini tidak lagi dilewati walau konversi ON: file dipasang apa adanya dan ditandai jelas di hasil import sebagai model belum dikenal. File yang sudah dikenal tetap dikonversi seperti biasa."
            ))
            addView(bodyText("⚠️ Selalu backup file RPF", bold = true))
            addView(bodyText(
                "Sebelum import atau replace, salin dulu backup file RPF asli yang belum di-mod. Kalau mod gagal memuat atau crash, kembalikan backup itu lalu import lagi dengan konversi .ytd dan .ydd ON."
            ))
            addView(bodyText(
                "📌 Panduan ON/OFF konversi .ytd dan .ydd:", bold = true
            ))
            addView(bodyText(
                "➡️ Import file mod tanpa aktifkan konversi."
            ))
            addView(bodyText(
                "➡️ Jika mod gagal memuat/crash/terpotong gunakan file backup rpf yang belum di mod kemudian import mod dan aktifkan konversi ytd dan yddnya."
            ))
            addView(bodyText(
                "☕ Dukung pengembangan aplikasi lewat Saweria:", bold = true
            ))
            addView(TrTextView(this@MainActivity).apply {
                text = "https://saweria.co/Yudhapratama18224"
                textSize = 14f
                setTextColor(Theme.c(167, 139, 250))
                paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
                setPadding(0, dp(4), 0, dp(8))
                isClickable = true
                isFocusable = true
                contentDescription = "Buka Saweria"
                setOnClickListener {
                    openLink("https://saweria.co/Yudhapratama18224")
                }
            })
        }
        val scroll = ScrollView(this).apply { addView(content) }
        darkAlertBuilder()
            .setTitle("✨ Apa yang baru di v0.9.9")
            .setView(scroll)
            .setPositiveButton("TUTUP", null)
            .create().showDark()
    }

    /**
     * Warna cat kendaraan GTA dari nomor indeks
     * carvariations.meta (primer/sekunder), RGB terkemas.
     * Nilai pendekatan warna resmi game untuk indeks yang
     * umum; indeks tak dikenal tampil perak.
     */
    private fun vehiclePaintRgb(index: Int): Int = when (index) {
        0 -> 0x0D1116; 1 -> 0x1C1E21; 2 -> 0x32383D
        3 -> 0x454B52; 4 -> 0x999DA0; 5 -> 0xC2C4C6
        6 -> 0x979A97; 7 -> 0x637380; 8 -> 0x485663
        9 -> 0x3C3F47; 10 -> 0x23292E; 11 -> 0x1D2129
        12 -> 0x13181F; 13 -> 0x121110; 14 -> 0x0F0F10
        15 -> 0x121110; 16 -> 0x1E2429; 17 -> 0x333A3C
        18 -> 0xFFCF20; 19 -> 0xF78616; 20 -> 0xE08E1A
        21 -> 0xB8642A; 22 -> 0xA77441; 23 -> 0x916532
        24 -> 0x785F33; 25 -> 0x7A5C3B; 26 -> 0x800000
        27 -> 0x6B0000; 28 -> 0x690000; 29 -> 0x380C00
        30 -> 0x611009; 31 -> 0x771E19; 32 -> 0xA51E23
        33 -> 0x8C1B1B; 34 -> 0x6F1818; 35 -> 0xDA1918
        36 -> 0xF23D1E; 37 -> 0xB6111B; 38 -> 0xF6682E
        39 -> 0xC64D2A; 40 -> 0x731A14; 41 -> 0xB84A2B
        42 -> 0xD9A679; 43 -> 0x9B8C78; 44 -> 0x755C2E
        45 -> 0x5A3E2B; 46 -> 0x2E1F18; 47 -> 0x1F2A1D
        48 -> 0x2D4226; 49 -> 0x23401D; 50 -> 0x122E1F
        51 -> 0x1E261E; 52 -> 0x2F3D29; 53 -> 0x3B4A2F
        54 -> 0x5C6B47; 55 -> 0x6B7F5E; 56 -> 0x7A8B6F
        57 -> 0x9DB08C; 58 -> 0x4A5D23; 59 -> 0x3E4A1F
        60 -> 0x2F3B4C; 61 -> 0x1E2A38; 62 -> 0x0F1E2E
        63 -> 0x1B2F4A; 64 -> 0x253D5C; 65 -> 0x2E4A6B
        66 -> 0x375A7F; 67 -> 0x4A6B8A; 68 -> 0x5C7A99
        69 -> 0x6E8CA8; 70 -> 0x1F3A5F; 71 -> 0x16283F
        72 -> 0x0E1A2B; 73 -> 0x1C4E80; 74 -> 0x2A6FA1
        75 -> 0x3A8FB7; 76 -> 0x5FB4D9; 77 -> 0x8FD0E8
        78 -> 0xB8E2F2; 79 -> 0x1A5276; 80 -> 0x154360
        81 -> 0x0B2C4A; 82 -> 0x1F618D; 83 -> 0x2E86C1
        84 -> 0x3498DB; 85 -> 0x5DADE2; 86 -> 0x85C1E9
        87 -> 0xAED6F1; 88 -> 0xD6EAF8; 89 -> 0xF9E79F
        90 -> 0xF7DC6F; 91 -> 0xF4D03F; 92 -> 0xD4AC0D
        93 -> 0xB7950B; 94 -> 0x7D6608; 95 -> 0x6E5100
        96 -> 0x5D4037; 97 -> 0x4E342E; 98 -> 0x3E2723
        99 -> 0x8D6E63; 100 -> 0xA1887F; 101 -> 0xBCAAA4
        102 -> 0xD7CCC8; 103 -> 0xEFEBE9; 104 -> 0xF5F5F5
        105 -> 0xE0E0E0; 106 -> 0xBDBDBD; 107 -> 0x9E9E9E
        108 -> 0x757575; 109 -> 0x616161; 110 -> 0x424242
        111 -> 0xF2F3F4; 112 -> 0xEAEAEA; 113 -> 0xD5CDB8
        114 -> 0xC9BFA5; 115 -> 0xB8A88F; 116 -> 0xA99B7E
        117 -> 0x8A8D8F; 118 -> 0x575961; 119 -> 0x9BA0A3
        120 -> 0xD8D8D8; 121 -> 0xE8E8E8; 122 -> 0xC0C0C0
        123 -> 0xFF8C00; 124 -> 0xFF6F00; 125 -> 0xE65100
        126 -> 0xBF360C; 127 -> 0x8D6E00; 128 -> 0x6D4C00
        129 -> 0x4A148C; 130 -> 0x6A1B9A; 131 -> 0x8E24AA
        132 -> 0xAB47BC; 133 -> 0xCE93D8; 134 -> 0xF8BBD0
        135 -> 0xF48FB1; 136 -> 0xEC407A; 137 -> 0xD81B60
        138 -> 0xAD1457; 139 -> 0x880E4F; 140 -> 0x00ACC1
        141 -> 0x0097A7; 142 -> 0x00838F; 143 -> 0x006064
        144 -> 0x26A69A; 145 -> 0x00897B; 146 -> 0x00796B
        147 -> 0x004D40; 148 -> 0x7CB342; 149 -> 0x558B2F
        150 -> 0x33691E; 151 -> 0x1B5E20; 152 -> 0x2E7D32
        153 -> 0x43A047; 154 -> 0x66BB6A; 155 -> 0xA5D6A7
        156 -> 0x9E9E9E; 157 -> 0xFFD54F; 158 -> 0xFFB300
        159 -> 0xFB8C00; 160 -> 0xF4511E
        else -> 0xB8BCC2
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    /** Latar sudut membulat programmatic (tanpa library baru). */
    private fun roundedBg(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(color)
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }



    /** Latar gradien sudut membulat (contoh UI 1). */
    private fun gradientBg(
        colors: IntArray, radiusDp: Int, strokeColor: Int? = null
    ): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, colors
    ).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        if (strokeColor != null) setStroke(dp(1), strokeColor)
    }


    /** Ikon kubus sama seperti contoh UI 1 (permintaan
     *  Yudha v0.8.6): rangka kubus isometrik tebal bercahaya
     *  (enam bidang pita mengelilingi rongga gelap) dengan
     *  kubus besar di tengahnya — muka atas terang, muka
     *  kiri sedang, muka kanan gelap — di kotak membulat
     *  gelap. Warna mengikuti aksen yang dipilih. */
    private fun cubeIconBitmap(): Bitmap {
        val size = 288
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val accent = Theme.accentVariant(1)
        fun shade(f: Float, alpha: Int = 255): Int {
            fun ch(v: Int) = (v * f).toInt().coerceIn(0, 255)
            return Color.argb(alpha, ch(Color.red(accent)),
                ch(Color.green(accent)), ch(Color.blue(accent)))
        }
        fun mixWhite(f: Float, alpha: Int = 255): Int {
            fun ch(v: Int) = (v + (255 - v) * f).toInt().coerceIn(0, 255)
            return Color.argb(alpha, ch(Color.red(accent)),
                ch(Color.green(accent)), ch(Color.blue(accent)))
        }
        fun col(f: Float): Int =
            if (f > 1f) mixWhite((f - 1f) * 0.6f) else shade(f)
        // Kotak membulat gelap seperti contoh.
        paint.shader = LinearGradient(
            0f, 0f, size.toFloat(), size.toFloat(),
            intArrayOf(Color.rgb(8, 62, 76), Color.rgb(2, 24, 36)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(RectF(3f, 3f, size - 3f, size - 3f), 56f, 56f, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = shade(1f, 200)
        canvas.drawRoundRect(RectF(3f, 3f, size - 3f, size - 3f), 56f, 56f, paint)
        paint.style = Paint.Style.FILL

        fun pt(x: Float, y: Float) = (x * size) to (y * size)
        // Segi enam luar rangka kubus.
        val outer = listOf(
            pt(0.500f, 0.176f), pt(0.777f, 0.336f), pt(0.777f, 0.664f),
            pt(0.500f, 0.820f), pt(0.223f, 0.664f), pt(0.223f, 0.336f)
        )
        // Segi enam dalam rangka (tepi rongga gelap).
        val frame = listOf(
            pt(0.500f, 0.273f), pt(0.688f, 0.383f), pt(0.688f, 0.613f),
            pt(0.500f, 0.723f), pt(0.313f, 0.613f), pt(0.313f, 0.383f)
        )
        fun poly(points: List<Pair<Float, Float>>): Path = Path().apply {
            points.forEachIndexed { i, p ->
                if (i == 0) moveTo(p.first, p.second)
                else lineTo(p.first, p.second)
            }
            close()
        }
        fun gradPoly(
            points: List<Pair<Float, Float>>, fTop: Float, fBottom: Float
        ) {
            val ys = points.map { it.second }
            paint.shader = LinearGradient(
                0f, ys.min(), 0f, ys.max(),
                intArrayOf(col(fTop), col(fBottom)),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawPath(poly(points), paint)
            paint.shader = null
        }
        // Cahaya lembut di belakang rangka.
        paint.setShadowLayer(16f, 0f, 0f, shade(1f, 160))
        // Enam bidang pita rangka: kanan-atas paling terang,
        // kiri terang, sisi tegak sedang, bawah terang/sedang.
        val bandShade = arrayOf(
            1.55f to 1.15f, // atas-kanan
            1.05f to 0.72f, // kanan tegak
            0.95f to 0.68f, // bawah-kanan
            1.45f to 1.05f, // bawah-kiri
            1.10f to 0.78f, // kiri tegak
            1.35f to 1.00f  // atas-kiri
        )
        for (i in 0 until 6) {
            val j = (i + 1) % 6
            gradPoly(
                listOf(outer[i], outer[j], frame[j], frame[i]),
                bandShade[i].first, bandShade[i].second
            )
        }
        paint.clearShadowLayer()
        // Rongga gelap di dalam rangka.
        paint.color = Color.rgb(3, 32, 44)
        canvas.drawPath(poly(frame), paint)

        // Kubus besar di tengah rongga.
        val cTop = pt(0.500f, 0.332f)
        val cLeft = pt(0.340f, 0.422f)
        val cMid = pt(0.500f, 0.512f)
        val cRight = pt(0.660f, 0.422f)
        val cBotLeft = pt(0.340f, 0.602f)
        val cBot = pt(0.500f, 0.691f)
        val cBotRight = pt(0.660f, 0.602f)
        paint.setShadowLayer(10f, 0f, 0f, shade(1f, 140))
        gradPoly(listOf(cTop, cRight, cMid, cLeft), 1.60f, 1.20f)
        gradPoly(listOf(cLeft, cMid, cBot, cBotLeft), 0.95f, 0.62f)
        gradPoly(listOf(cMid, cRight, cBotRight, cBot), 0.72f, 0.45f)
        paint.clearShadowLayer()
        // Segitiga bayangan di muka kiri dan kanan kubus dalam.
        paint.color = shade(0.38f, 150)
        canvas.drawPath(poly(listOf(cLeft, cMid, cBotLeft)), paint)
        paint.color = shade(0.30f, 150)
        canvas.drawPath(poly(listOf(cRight, cBotRight, cMid)), paint)
        // Sorot tipis di muka atas kubus dalam.
        paint.color = Color.argb(70, 255, 255, 255)
        canvas.drawPath(poly(listOf(
            pt(0.500f, 0.345f), pt(0.610f, 0.410f),
            pt(0.500f, 0.475f), pt(0.440f, 0.440f)
        )), paint)

        // Garis gelap pemisah seperti contoh: tepi rangka
        // dalam, sudut rangka, dan tepi kubus dalam.
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = Color.rgb(3, 32, 44)
        paint.strokeWidth = 5f
        canvas.drawPath(poly(frame), paint)
        for (i in 0 until 6) {
            canvas.drawLine(outer[i].first, outer[i].second,
                frame[i].first, frame[i].second, paint)
        }
        paint.strokeWidth = 4.5f
        canvas.drawPath(poly(listOf(
            cTop, cRight, cBotRight, cBot, cBotLeft, cLeft
        )), paint)
        canvas.drawLine(cLeft.first, cLeft.second, cMid.first, cMid.second, paint)
        canvas.drawLine(cRight.first, cRight.second, cMid.first, cMid.second, paint)
        canvas.drawLine(cMid.first, cMid.second, cBot.first, cBot.second, paint)
        // Tepi luar bercahaya tipis.
        paint.color = mixWhite(0.35f, 220)
        paint.strokeWidth = 2.5f
        canvas.drawPath(poly(outer), paint)
        return bitmap
    }

    /** Ikon kartu menu seperti contoh: database, panah
     *  melingkar, dan kubus. */
    private fun modeIconBitmap(mode: Int): Bitmap {
        val size = 192
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        when (mode) {
            0 -> {
                paint.color = Color.WHITE
                paint.strokeWidth = 10f
                for (i in 0..2) {
                    val top = 38f + i * 42f
                    canvas.drawOval(RectF(42f, top, 150f, top + 42f), paint)
                    if (i < 2) {
                        canvas.drawLine(42f, top + 21f, 42f, top + 63f, paint)
                        canvas.drawLine(150f, top + 21f, 150f, top + 63f, paint)
                    }
                }
                paint.color = Color.rgb(0, 220, 235)
                paint.strokeWidth = 9f
                canvas.drawLine(128f, 140f, 162f, 168f, paint)
            }
            1 -> {
                paint.color = Color.rgb(0, 225, 240)
                paint.strokeWidth = 13f
                canvas.drawArc(RectF(38f, 38f, 154f, 154f), -35f, 245f, false, paint)
                canvas.drawArc(RectF(38f, 38f, 154f, 154f), 145f, 245f, false, paint)
                paint.style = Paint.Style.FILL
                val a1 = Path().apply {
                    moveTo(150f, 28f); lineTo(166f, 66f); lineTo(126f, 58f); close()
                }
                val a2 = Path().apply {
                    moveTo(42f, 164f); lineTo(26f, 126f); lineTo(66f, 134f); close()
                }
                canvas.drawPath(a1, paint)
                canvas.drawPath(a2, paint)
            }
            else -> {
                paint.color = Color.WHITE
                paint.strokeWidth = 10f
                val cx = 96f; val cy = 96f; val r = 66f
                val pts = (0 until 6).map { i ->
                    val a = Math.toRadians((60.0 * i - 90.0))
                    (cx + r * kotlin.math.cos(a)).toFloat() to
                        (cy + r * kotlin.math.sin(a)).toFloat()
                }
                val path = Path()
                pts.forEachIndexed { i, pt ->
                    if (i == 0) path.moveTo(pt.first, pt.second)
                    else path.lineTo(pt.first, pt.second)
                }
                path.close()
                canvas.drawPath(path, paint)
                canvas.drawLine(cx, cy, pts[1].first, pts[1].second, paint)
                canvas.drawLine(cx, cy, pts[3].first, pts[3].second, paint)
                canvas.drawLine(cx, cy, pts[5].first, pts[5].second, paint)
            }
        }
        return bitmap
    }

    /** Kartu kaca teal tembus pandang seperti contoh UI 1;
     *  tema terang memakai kaca putih. */
    private fun glassBg(selected: Boolean, radiusDp: Int): GradientDrawable {
        return if (Theme.light) {
            gradientBg(
                if (selected) intArrayOf(
                    Color.argb(245, 224, 242, 247),
                    Color.argb(235, 204, 231, 240)
                ) else intArrayOf(
                    Color.argb(238, 255, 255, 255),
                    Color.argb(228, 240, 248, 250)
                ),
                radiusDp,
                if (selected) Theme.accent
                else Color.rgb(190, 215, 222)
            )
        } else {
            gradientBg(
                if (selected) intArrayOf(
                    Color.argb(225, 10, 62, 78),
                    Color.argb(205, 6, 42, 56)
                ) else intArrayOf(
                    Color.argb(205, 8, 47, 60),
                    Color.argb(185, 4, 31, 42)
                ),
                radiusDp,
                if (selected) Theme.accentVariant(1)
                else Color.argb(
                    130, Color.red(Theme.accent),
                    Color.green(Theme.accent), Color.blue(Theme.accent)
                )
            )
        }
    }

    /** Tombol utama gradien aksen ke cyan seperti contoh. */
    private fun primaryGradientBg(): GradientDrawable {
        fun blend(color: Int, other: Int, amount: Float): Int {
            fun ch(a: Int, b: Int) =
                (a + (b - a) * amount).toInt().coerceIn(0, 255)
            return Color.rgb(
                ch(Color.red(color), Color.red(other)),
                ch(Color.green(color), Color.green(other)),
                ch(Color.blue(color), Color.blue(other))
            )
        }
        val cyan = Color.rgb(0, 205, 220)
        return gradientBg(
            intArrayOf(
                blend(Theme.accent, cyan, 0.18f),
                Theme.accent
            ), 20
        )
    }

    /** Judul cyan-putih-cyan seperti contoh UI 1. */
    private fun applyTitleColors() {
        if (!::headerTitle.isInitialized) return
        val cyan = Theme.accentVariant(1)
        val middle = if (Theme.light) Color.rgb(8, 47, 60)
            else Color.WHITE
        val text = SpannableString("RPF Editor Pro")
        text.setSpan(
            ForegroundColorSpan(cyan), 0, 3,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        text.setSpan(
            ForegroundColorSpan(middle), 3, 10,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        text.setSpan(
            ForegroundColorSpan(cyan), 10, 14,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        headerTitle.text = text
    }

    /** Warnai ulang chrome layar utama sesudah ganti
     *  tema / warna aksen agar tetap seperti contoh. */
    private fun refreshMainChrome() {
        applyTitleColors()
        if (::rpfModeButton.isInitialized) {
            rpfModeButton.background = glassBg(mainMode == 0, 22)
            if (::convertModeButton.isInitialized) {
                convertModeButton.background =
                    glassBg(mainMode == 1, 22)
            }
            if (::editor3dModeButton.isInitialized) {
                editor3dModeButton.background =
                    glassBg(mainMode == 2, 22)
            }
        }
        if (::themeToggleButton.isInitialized) {
            themeToggleButton.background = glassBg(false, 999)
            themeToggleButton.setTextColor(
                if (Theme.light) Color.rgb(8, 47, 60) else Color.WHITE
            )
        }
        if (::searchInput.isInitialized) {
            searchInput.background = glassBg(false, 18)
        }
        if (::filterButton.isInitialized) {
            filterButton.background = glassBg(false, 18)
            filterButton.setTextColor(Theme.accentVariant(1))
        }
        if (::fileCountChip.isInitialized) {
            fileCountChip.background = glassBg(false, 999)
            fileCountChip.setTextColor(Theme.accentVariant(1))
        }
        if (::storageCard.isInitialized) {
            storageCard.background = glassBg(false, 18)
        }
        if (::openButton.isInitialized) {
            openButton.background = primaryGradientBg()
            openButton.setTextColor(Color.WHITE)
        }
        if (::optionsButton.isInitialized) {
            optionsButton.background = glassBg(false, 999)
            optionsButton.setTextColor(Theme.accentVariant(1))
        }
        if (::storageBar.isInitialized) {
            storageBar.progressTintList =
                ColorStateList.valueOf(Theme.accent)
            storageBar.progressBackgroundTintList =
                ColorStateList.valueOf(Theme.c(38, 44, 58))
        }
        if (::addButton.isInitialized) {
            addButton.background = glassBg(false, 20)
            addButton.setTextColor(Theme.accentVariant(1))
        }
    }

    /** Perbarui kartu Penyimpanan dari file yang tampil. */
    private fun updateStorageCard(totalBytes: Long, count: Int) {
        if (!::storageText.isInitialized) return
        storageText.text = formatSize(totalBytes)
            .replace('.', ',') +
            if (Lang.en) " from $count files"
            else " dari $count file"
        if (::storageBar.isInitialized) {
            storageBar.progress = if (totalBytes <= 0L) 0 else
                ((totalBytes * 100L) /
                    (totalBytes + 1_000_000_000L)).toInt()
                    .coerceIn(4, 100)
        }
    }

    private fun makeLangChip(
        label: String,
        description: String,
        action: () -> Unit
    ) = TrTextView(this).apply {
        text = label
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        minWidth = dp(44)
        minHeight = dp(36)
        setPadding(dp(10), dp(6), dp(10), dp(6))
        isClickable = true
        isFocusable = true
        contentDescription = description
        setOnClickListener { action() }
    }

    private fun refreshLangChips() {
        if (!::langIdChip.isInitialized || !::langEnChip.isInitialized) return
        langIdChip.background = roundedBg(
            if (!Lang.en) Theme.c(124, 58, 237) else Theme.c(35, 39, 51), 999
        )
        langIdChip.setTextColor(
            if (!Lang.en) Theme.onAccent() else Theme.c(203, 213, 225)
        )
        langEnChip.background = roundedBg(
            if (Lang.en) Theme.c(124, 58, 237) else Theme.c(35, 39, 51), 999
        )
        langEnChip.setTextColor(
            if (Lang.en) Theme.onAccent() else Theme.c(203, 213, 225)
        )
    }

    /** Ganti bahasa UI langsung tanpa restart; pilihan tersimpan. */
    private fun setLanguage(english: Boolean) {
        if (Lang.en == english) return
        Lang.en = english
        getSharedPreferences("rpf_editor", MODE_PRIVATE).edit()
            .putBoolean("lang_en", english).apply()
        refreshLangChips()
        Lang.refreshAll()
        refreshFilterButton()
        // Render ulang daftar/aksi agar contentDescription kartu ikut ganti.
        if (::entriesContainer.isInitialized) renderEntries()
        if (::actionContainer.isInitialized) renderActions()
        if (::ytdContainer.isInitialized &&
            ytdContainer.visibility == View.VISIBLE
        ) renderYtdTextures()
        // Toast dalam bahasa tujuan, tanpa diterjemahkan ulang dan
        // tanpa antre di belakang toast bahasa sebelumnya.
        showToastRaw(
            if (english) "Language changed to English."
            else "Bahasa diganti ke Indonesia."
        )
    }

    /**
     * Semua dialog memakai tema gelap agar teks terang terbaca.
     * Tema aplikasi terang membuat dialog bawaan berlatar putih,
     * sehingga label menu berwarna putih tidak terlihat (bug v6).
     */
    private fun darkAlertBuilder(): AlertDialog.Builder = TrAlertBuilder(this)

    /** Tampilkan dialog gelap #1A1E28 sudut membulat, teks terbaca. */
    private fun AlertDialog.showDark(): AlertDialog {
        show()
        window?.setBackgroundDrawable(
            roundedBg(Theme.c(26, 30, 40), 20, Theme.c(38, 44, 58))
        )
        findViewById<TextView>(android.R.id.title)?.setTextColor(Theme.text())
        findViewById<TextView>(android.R.id.message)
            ?.setTextColor(Theme.c(203, 213, 225))
        for (which in intArrayOf(
            AlertDialog.BUTTON_POSITIVE,
            AlertDialog.BUTTON_NEGATIVE,
            AlertDialog.BUTTON_NEUTRAL
        )) {
            getButton(which)?.setTextColor(Theme.c(167, 139, 250))
        }
        return this
    }

    private fun makeButton(label: String, accent: Boolean = true, action: () -> Unit) = TrTextView(this).apply {
        text = label
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (accent) Theme.onAccent() else Theme.c(226, 232, 240))
        gravity = Gravity.CENTER
        includeFontPadding = true
        minimumHeight = dp(52)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = roundedBg(
            if (accent) Theme.c(124, 58, 237) else Theme.c(35, 39, 51),
            16, if (accent) null else Theme.c(38, 44, 58)
        )
        isClickable = true
        isFocusable = true
        contentDescription = label
        setOnClickListener { action() }
    }

    private fun makeChip(label: String, accent: Boolean, action: () -> Unit) = TrTextView(this).apply {
        text = label
        textSize = 12.5f
        if (accent) typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (accent) Theme.onAccent() else Theme.c(203, 213, 225))
        gravity = Gravity.CENTER
        maxLines = 1
        minHeight = dp(48)
        setPadding(dp(13), dp(8), dp(13), dp(8))
        background = roundedBg(
            if (accent) Theme.c(124, 58, 237) else Theme.c(35, 39, 51), 999
        )
        isClickable = true
        isFocusable = true
        contentDescription = label
        setOnClickListener { action() }
    }

    private fun clearSearch() {
        searchQuery = ""
        if (::searchInput.isInitialized && searchInput.text.isNotEmpty()) {
            suppressSearchCallback = true
            searchInput.setText("")
            suppressSearchCallback = false
        }
    }

    private fun showProgress(message: String) {
        if (!::progressOverlay.isInitialized) return
        progressText.text = message
        if (::progressDetail.isInitialized) progressDetail.visibility = View.GONE
        if (::progressBar.isInitialized) progressBar.visibility = View.GONE
        progressOverlay.visibility = View.VISIBLE
    }

    private fun hideProgress() {
        if (::progressOverlay.isInitialized) progressOverlay.visibility = View.GONE
    }

    /**
     * Overlay loading penyiapan file (v0.7.2): spinner + tahap +
     * progres "X dari Y" + nama file yang sedang diproses, memakai
     * overlay yang sama dengan rebuild agar konsisten dan tidak bisa
     * diketuk tembus. Aman dipanggil dari worker thread.
     */
    private fun showPrepareProgress(
        stage: String,
        current: Int,
        total: Int,
        fileName: String? = null
    ) {
        runOnUiThread {
            if (!::progressOverlay.isInitialized) return@runOnUiThread
            progressText.text = stage
            if (::progressDetail.isInitialized) {
                val count = if (total > 0) "$current dari $total" else ""
                progressDetail.text = listOf(count, fileName ?: "")
                    .filter { it.isNotEmpty() }.joinToString(" • ")
                progressDetail.visibility =
                    if (progressDetail.text.isEmpty()) View.GONE else View.VISIBLE
            }
            if (::progressBar.isInitialized) {
                if (total > 0) {
                    progressBar.max = total
                    progressBar.progress = current.coerceIn(0, total)
                    progressBar.visibility = View.VISIBLE
                } else {
                    progressBar.visibility = View.GONE
                }
            }
            progressOverlay.visibility = View.VISIBLE
        }
    }

    private fun renderBreadcrumb() {
        if (!::breadcrumbContainer.isInitialized) return
        // Contoh UI 1 bersih: breadcrumb hanya tampil bila
        // sedang di dalam folder / arsip bersarang.
        if (::breadcrumbScroll.isInitialized) {
            breadcrumbScroll.visibility =
                if (currentFolderPath.isEmpty() &&
                    archiveStack.isEmpty()
                ) View.GONE else View.VISIBLE
        }
        breadcrumbContainer.removeAllViews()
        fun addChip(label: String, accent: Boolean, action: () -> Unit) {
            breadcrumbContainer.addView(makeChip(label, accent, action),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) })
        }
        fun addSeparator() {
            breadcrumbContainer.addView(TrTextView(this).apply {
                text = "›"
                textSize = 14f
                setTextColor(Theme.c(100, 116, 139))
                gravity = Gravity.CENTER
                setPadding(0, 0, dp(6), 0)
            })
        }
        if (archiveStack.isNotEmpty()) {
            addChip("← Arsip induk", accent = false) { navigateToParent() }
        }
        addChip("⌂ Arsip", accent = currentFolderPath.isEmpty()) {
            if (blockedByAutoRebuild()) return@addChip
            if (currentFolderPath.isNotEmpty()) {
                currentFolderPath = ""
                selectedEntry = null
                visibleEntryLimit = 200
                clearSearch()
                info.text = ""
                renderEntries()
                renderActions()
            }
        }
        val segments = currentFolderPath.split('/').filter { it.isNotEmpty() }
        segments.forEachIndexed { index, segment ->
            addSeparator()
            val target = segments.take(index + 1).joinToString("/")
            addChip(segment, accent = index == segments.lastIndex) {
                if (blockedByAutoRebuild()) return@addChip
                if (target != currentFolderPath) {
                    currentFolderPath = target
                    selectedEntry = null
                    visibleEntryLimit = 200
                    clearSearch()
                    info.text = ""
                    renderEntries()
                    renderActions()
                }
            }
        }
    }

    private fun renderActions() {
        // Switch Auto rebuild mencerminkan keadaan tersimpan; listener
        // dilepas sebentar agar set programmatic tidak memicu toggle.
        if (::autoSwitch.isInitialized) {
            autoSwitch.setOnCheckedChangeListener(null)
            autoSwitch.isChecked = autoRebuildEnabled
            autoSwitch.isEnabled = !autoRebuildRunning
            autoSwitch.alpha = if (autoRebuildRunning) 0.5f else 1f
            autoSwitch.contentDescription = Lang.tr(
                if (autoRebuildRunning) "Auto rebuild sedang berjalan"
                else if (autoRebuildEnabled) "Auto rebuild aktif"
                else "Auto rebuild nonaktif"
            )
            autoSwitch.setOnCheckedChangeListener { _, checked ->
                if (checked != autoRebuildEnabled) toggleAutoRebuild(checked)
            }
        }
        if (::addButton.isInitialized) {
            val canAdd = archive != null && !autoRebuildRunning
            addButton.isEnabled = canAdd
            addButton.alpha = if (canAdd) 1f else 0.45f
        }
        if (::openButton.isInitialized) {
            openButton.isEnabled = !autoRebuildRunning
            openButton.alpha = if (autoRebuildRunning) 0.45f else 1f
        }
        renderBreadcrumb()
        actionContainer.removeAllViews()
        actionRow = null
        actionInRow = 0
        if (archive == null) return
        // Aksi sekunder sebagai chip; hanya yang relevan yang tampil.
        // v0.8.7 permintaan Yudha: empat tombol aksi dipisahkan
        // menjadi satu menu agar tidak makan tempat daftar file.
        addAction("☰ Menu aksi file", accent = true) { showFileActionsMenu() }
        if (archiveStack.isNotEmpty()) {
            addAction("← Arsip induk") { navigateToParent() }
        }
        if (hasStagedChanges()) {
            addAction(
                if (currentArchiveFile != null) "Simpan ke arsip induk"
                else "Simpan perubahan"
            ) { confirmSaveChanges() }
            addAction("Batalkan perubahan") {
                if (blockedByAutoRebuild()) return@addAction
                discardStagedChanges()
            }
        }
    }

    private fun showFileActionsMenu() {
        val labels = arrayOf(
            Lang.tr("⇄ Replace / tambah banyak file"),
            Lang.tr("Tambah dengan nama lain"),
            Lang.tr("▣ Tambah folder dari penyimpanan"),
            Lang.tr("＋ Buat folder baru")
        )
        darkAlertBuilder()
            .setTitle("Menu aksi file")
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> launchBatchFiles()
                    1 -> launchAddFiles(rename = true)
                    2 -> launchImportFolder()
                    3 -> showAddFolderDialog()
                }
            }
            .setNegativeButton("BATAL", null)
            .create().showDark()
    }

    private fun confirmSaveChanges() {
        if (blockedByAutoRebuild()) return
        val parsed = archive ?: return toast("Buka arsip terlebih dahulu.")
        val encryptedNote = if (parsed.entries.any { it.encrypted }) {
            "\n\nArsip ini berisi payload terenkripsi AES/NG. Payload itu " +
                "dipertahankan apa adanya (tidak didekripsi), hanya file yang " +
                "kamu ubah yang ditulis ulang. Wajib buat cadangan dan uji " +
                "hasilnya di game."
        } else ""
        if (currentArchiveFile != null) {
            darkAlertBuilder()
                .setTitle("Simpan ke arsip induk?")
                .setMessage(
                    "Arsip di dalam ini akan di-rebuild dan disiapkan sebagai " +
                        "perubahan di arsip induk. File asli belum ditimpa; " +
                        "kamu masih harus menekan SIMPAN di level teratas. " +
                        "Pastikan ruang kosong cukup untuk file sementara sebesar arsip ini. Lanjutkan?" + encryptedNote
                )
                .setNegativeButton("BATAL", null)
                .setPositiveButton("SIMPAN KE ARSIP INDUK") { _, _ -> saveChangesToParent() }
                .create().showDark()
        } else {
            darkAlertBuilder()
                .setTitle("Timpa arsip RPF asli?")
                .setMessage("Perubahan akan disimpan ke file RPF yang sedang dibuka, bukan membuat RPF baru. Sebaiknya buat salinan cadangan terlebih dahulu. Lanjutkan?" + encryptedNote)
                .setNegativeButton("BATAL", null)
                .setPositiveButton("TIMPA & SIMPAN") { _, _ -> saveChangesInPlace() }
                .create().showDark()
        }
    }

    private var actionRow: LinearLayout? = null
    private var actionInRow = 0

    private fun addAction(label: String, accent: Boolean = false, action: () -> Unit) {
        if (actionRow == null || actionInRow >= 2) {
            actionRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, dp(6))
            }
            actionContainer.addView(actionRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            actionInRow = 0
        }
        val chip = makeChip(label, accent = accent, action).apply {
            textSize = 11.5f
            minHeight = dp(40)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setAutoSizeTextTypeUniformWithConfiguration(
                9, 12, 1, TypedValue.COMPLEX_UNIT_SP
            )
        }
        actionRow!!.addView(chip, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ).apply { if (actionInRow == 0) marginEnd = dp(8) })
        actionInRow++
    }

    private fun launchAddFiles(rename: Boolean) {
        if (blockedByAutoRebuild()) return
        if (archive == null) return toast("Buka arsip terlebih dahulu.")
        pendingAddFolder = currentFolderPath
        pendingAddRename = rename
        if (rename) {
            chooseAdditionRename.launch(arrayOf("*/*"))
        } else {
            chooseAdditions.launch(arrayOf("*/*"))
        }
    }

    /** Buat folder baru (boleh kosong) di folder arsip yang sedang dibuka. */
    private fun showAddFolderDialog() {
        if (blockedByAutoRebuild()) return
        val parsed = archive ?: return toast("Buka arsip terlebih dahulu.")
        val parentFolder = currentFolderPath
        val input = TrEditText(this).apply {
            hint = "Nama folder"
            setSingleLine(true)
            textSize = 14f
            setTextColor(Theme.text())
            setHintTextColor(Theme.c(139, 148, 167))
            background = roundedBg(Theme.c(17, 19, 24), 12, Theme.c(38, 44, 58))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minHeight = dp(48)
            contentDescription = "Nama folder"
        }
        darkAlertBuilder()
            .setTitle("Buat folder baru")
            .setMessage(
                (if (parentFolder.isEmpty()) "folder utama arsip" else parentFolder) +
                    "\nFolder baru dibuat di folder ini. Folder kosong tetap tersimpan saat perubahan disimpan."
            )
            .setView(input)
            .setNegativeButton("BATAL", null)
            .setPositiveButton("BUAT FOLDER") { _, _ ->
                if (blockedByAutoRebuild()) return@setPositiveButton
                val name = input.text.toString().trim()
                val error = validateNewFolderName(parsed, parentFolder, name)
                if (error != null) {
                    toast(error)
                    return@setPositiveButton
                }
                val path = if (parentFolder.isEmpty()) name else "$parentFolder/$name"
                stagedNewFolders.add(path)
                info.text = "Folder baru disiapkan: $path"
                refreshStatus()
                renderEntries()
                renderActions()
                if (autoRebuildEnabled) {
                    maybeAutoSave()
                } else {
                    toast("Folder baru disiapkan: $path. Tekan " + saveLabel() + " untuk menerapkan.")
                }
            }
            .create().showDark()
    }

    /** Null bila nama folder baru valid di [parentFolder]. */
    private fun validateNewFolderName(
        parsed: Rpf7Archive,
        parentFolder: String,
        name: String
    ): String? {
        if (name.isEmpty()) return "Nama folder tidak boleh kosong."
        if (name == "." || name == ".." || name.endsWith(".") ||
            name.any { it in "/\\:*?\"<>|" || it.code < 32 }
        ) {
            return "Nama folder tidak valid. Jangan gunakan / \\ : * ? \" < > | atau titik di akhir nama."
        }
        val path = if (parentFolder.isEmpty()) name else "$parentFolder/$name"
        // Duplikat dengan entry asli yang tidak ditandai hapus,
        // file BARU yang disiapkan, atau folder baru lain di folder ini.
        val clashExisting = parsed.entries.any { entry ->
            entry.index != 0 &&
                entry.displayPath.equals(path, ignoreCase = true) &&
                stagedDeletions.none { it.equals(entry.displayPath, ignoreCase = true) }
        }
        val clashStaged = stagedAdditions.keys.any { it.equals(path, ignoreCase = true) } ||
            stagedNewFolders.any { it.equals(path, ignoreCase = true) }
        if (clashExisting || clashStaged) {
            return "Nama sudah dipakai file/folder lain di folder ini: $name"
        }
        return null
    }

    private data class AddCandidate(
        var file: File,
        val originalName: String,
        val targetPath: String,
        var convertedYtd: Boolean = false,
        var fullPedAsIs: Boolean = false,
        var nativePropAsIs: Boolean = false,
        var unknownAsIs: Boolean = false
    )

    private fun cleanFileName(raw: String): String {
        val baseName = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = baseName.map { ch ->
            if (ch in "/\\:*?\"<>|" || ch.code < 32) '_' else ch
        }.joinToString("").trim().trim('.')
        // Pertahankan ekstensi persis; hanya karakter ilegal yang diganti.
        return cleaned
    }

    private fun isResourceName(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase(Locale.US) in setOf("ydd", "ytd", "ymt", "yft")

    private fun automaticAddPath(folder: String, fileName: String): String =
        if (folder.isEmpty()) fileName else "$folder/$fileName"

    /** Normalisasi path tujuan dari dialog nama lain. Null jika tidak valid. */
    private fun normalizeAddPath(raw: String): String? {
        val path = raw.trim().replace('\\', '/').trim('/')
        if (path.isBlank()) return null
        val segments = path.split('/')
        if (segments.any { it.isBlank() || it == "." || it == ".." }) return null
        val cleanedSegments = segments.mapIndexed { index, segment ->
            val cleaned = cleanFileName(segment)
            // Segmen folder boleh tanpa ekstensi; nama file tidak boleh kosong.
            if (cleaned.isBlank()) return null
            if (index == segments.lastIndex && cleaned.substringBeforeLast('.', "").isBlank()) return null
            cleaned
        }
        return cleanedSegments.joinToString("/")
    }

    /**
     * Pratinjau 3 baris yang kesimpulannya bisa digambar ulang saat
     * saklar konversi di dialog diubah, tanpa membaca file lagi.
     * Kebutuhan konversi (needsConversion) tidak berubah oleh saklar.
     */
    private enum class PreviewKind { YTD, YDD, OTHER }

    private data class ReplacePreview(
        val head: String,
        val verdict: PreviewVerdict,
        val kind: PreviewKind = PreviewKind.YTD
    ) {
        val needsConversion: Boolean
            get() = YtdPreviewClassify.needsConversion(verdict)

        fun text(ytdSwitchOn: Boolean, yddSwitchOn: Boolean): String {
            val switchOn = if (kind == PreviewKind.YDD) yddSwitchOn else ytdSwitchOn
            val switchName = if (kind == PreviewKind.YDD)
                "Konversi .ydd PC→Android" else "Konversi PC→Android"
            val conclusion = when (verdict) {
                PreviewVerdict.CANNOT_CONVERT ->
                    "Model atau format belum dikenal aplikasi — " +
                        "dipasang apa adanya, tidak dilewati"
                PreviewVerdict.MUST_CONVERT,
                PreviewVerdict.MUST_CONVERT_SWITCH_OFF ->
                    if (switchOn) "HARUS dikonversi PC→Android"
                    else "HARUS dikonversi, tetapi saklar konversi sedang mati. " +
                        "Nyalakan saklar $switchName di bawah, atau lanjut " +
                        "untuk memasang apa adanya (berisiko tidak tampil/crash)."
                PreviewVerdict.ALREADY_ANDROID ->
                    "Tidak perlu konversi, sudah format Android"
                PreviewVerdict.PED_AS_IS ->
                    "Ped utuh terdeteksi — dipasang apa adanya, " +
                        "konversi .ydd dilewati"
                PreviewVerdict.PROP_AS_IS ->
                    "Prop PC asli terdeteksi — dipasang apa " +
                        "adanya, konversi .ydd dilewati"
                PreviewVerdict.NOT_YTD -> "Tidak perlu konversi"
            }
            return "$head\nKesimpulan: $conclusion"
        }
    }

    /** Ubah saklar konversi .ydd + simpan (terpisah dari .ytd). */
    private fun setYddConvertEnabled(checked: Boolean) {
        if (checked == yddConvertEnabled) return
        yddConvertEnabled = checked
        getSharedPreferences("rpf_editor", MODE_PRIVATE).edit()
            .putBoolean("ydd_convert", checked).apply()
        if (::yddConvertSwitch.isInitialized) {
            yddConvertSwitch.isChecked = checked
            yddConvertStatus.text = if (checked)
                "Konversi .ydd PC ke Android aktif, model .ydd PC dikonversi"
            else
                "Konversi .ydd PC ke Android nonaktif, model .ydd dipasang apa adanya"
        }
    }

    private fun optionSwitchRow(
        title: String,
        status: TrTextView,
        switch: Switch
    ): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(Theme.c(23, 27, 36), 16, Theme.c(38, 44, 58))
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TrTextView(this).apply {
            text = title
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
        })
        texts.addView(status)
        card.addView(texts, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        card.addView(switch)
        return card
    }


    // ---------- PEMBERSIHAN CACHE (v0.7.16) ----------
    private fun activeCacheFiles(): Set<String> {
        val files = mutableSetOf<File>()
        currentArchiveFile?.let { files.add(it) }
        archiveStack.forEach { level ->
            level.sourceFile?.let { files.add(it) }
            files.addAll(level.stagedReplacements.values)
            files.addAll(level.stagedAdditions.values)
        }
        files.addAll(stagedReplacements.values)
        files.addAll(stagedAdditions.values)
        return files.map { it.absolutePath }.toSet()
    }

    private fun cacheSizeBytes(): Long =
        cacheDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    /**
     * Hapus file sementara yang sudah selesai dipakai. File aktif
     * ([keep]) dan crash-log tidak disentuh. Bila
     * [keepNewestRecovery], satu file pemulihan rebuild terbaru
     * yang berumur <24 jam dipertahankan; pemulihan lain dihapus.
     * [minAgeMs] melindungi file yang baru dibuat dan mungkin
     * belum terdaftar sebagai aktif (callback UI belum berjalan)
     * pada pembersihan terjadwal; penghapusan eksplisit file yang
     * jelas selesai tetap langsung dilakukan pemanggil.
     * Mengembalikan byte yang dibebaskan.
     */
    private fun cleanupStaleCache(
        keep: Set<String>,
        keepNewestRecovery: Boolean,
        minAgeMs: Long = 0L
    ): Long {
        val now = System.currentTimeMillis()
        val all = cacheDir.listFiles()?.filter { it.isFile } ?: return 0L
        val byPath = all.associateBy { it.absolutePath }
        val entries = all.map {
            CacheCleanup.Entry(
                it.absolutePath, it.name, it.length(), it.lastModified()
            )
        }
        var freed = 0L
        val planned = CacheCleanup.plan(
            entries, keep, now, keepNewestRecovery
        )
        for (path in planned) {
            val file = byPath[path] ?: continue
            if (minAgeMs > 0L && now - file.lastModified() < minAgeMs) {
                continue
            }
            val size = file.length()
            if (file.delete()) freed += size
        }
        return freed
    }

    /**
     * Jadwalkan pembersihan sisa cache di worker. Snapshot file
     * aktif diambil di UI thread; file berumur <60 detik tidak
     * disentuh agar file yang baru disiapkan dan callback-nya
     * belum berjalan tidak terhapus di tengah operasi.
     */
    private fun scheduleCacheCleanup(keepNewestRecovery: Boolean = true) {
        val keep = activeCacheFiles()
        worker.execute {
            cleanupStaleCache(
                keep, keepNewestRecovery, minAgeMs = 60_000L
            )
        }
    }

    /** Buang perubahan level ini beserta file staged-nya. */
    private fun discardStagedChanges() {
        (stagedReplacements.values + stagedAdditions.values)
            .forEach { it.delete() }
        stagedReplacements.clear()
        stagedAdditions.clear()
        stagedDeletions.clear()
        stagedNewFolders.clear()
            stagedRenames.clear()
        selectedEntry = null
        refreshStatus()
        renderEntries()
        renderActions()
        scheduleCacheCleanup()
    }

    /**
     * Menu pilihan (v0.7.12): bahasa, auto rebuild, konversi .ytd,
     * dan konversi .ydd dalam dialog tersendiri agar layar awal
     * fokus ke daftar isi file. Semua saklar berlabel teks.
     */

    /** Warna status/navigation bar mengikuti tema aktif. */
    private fun applySystemBarTheme() {
        window.statusBarColor = Theme.c(17, 19, 24)
        window.navigationBarColor = Theme.c(17, 19, 24)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            if (Theme.light) {
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                    View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            } else 0
    }

    /**
     * Ganti tema langsung tanpa restart: pilihan tersimpan, pohon
     * view yang sudah tampil diwarnai ulang dari palet yang sama,
     * daftar/aksi dirender ulang, dialog Menu pilihan ikut berubah.
     * Teks putih di atas tombol aksen ungu dipertahankan.
     */
    private fun setThemeLight(light: Boolean) {
        if (Theme.light == light) return
        Theme.light = light
        getSharedPreferences("rpf_editor", MODE_PRIVATE).edit()
            .putBoolean("theme_light", light).apply()
        applySystemBarTheme()
        recolorTree(window.decorView, light)
        optionsDialog?.window?.decorView?.let { recolorTree(it, light) }
        applyBackgroundTheme()
        refreshMainChrome()
        if (::entriesContainer.isInitialized) renderEntries()
        if (::actionContainer.isInitialized) renderActions()
        refreshLangChips()
        if (::themeToggleButton.isInitialized) {
            themeToggleButton.text = if (light) "☀" else "☾"
            themeToggleButton.contentDescription = if (light)
                "Mode terang aktif, ketuk untuk tema gelap"
            else
                "Mode malam aktif, ketuk untuk tema terang"
        }
        toast(if (light) "Tema terang aktif" else "Tema gelap aktif")
    }

    private fun recolorTree(view: View, toLight: Boolean) {
        val accent = Theme.c(124, 58, 237)
        var onAccent = false
        when (val bg = view.background) {
            is android.graphics.drawable.ColorDrawable -> {
                val mapped = Theme.remap(bg.color, toLight)
                if (mapped != bg.color) view.setBackgroundColor(mapped)
            }
            is GradientDrawable -> {
                val current = try {
                    bg.color?.defaultColor
                } catch (_: Throwable) { null }
                if (current != null) {
                    onAccent = current == accent
                    val mapped = Theme.remap(current, toLight)
                    if (mapped != current) bg.setColor(mapped)
                }
            }
        }
        if (view is TextView && !onAccent) {
            view.setTextColor(Theme.remap(view.currentTextColor, toLight))
            view.setHintTextColor(
                Theme.remap(view.currentHintTextColor, toLight)
            )
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                recolorTree(view.getChildAt(i), toLight)
            }
        }
    }

    // ===== Background foto galeri + warna aksen bebas (v0.7.62) =====
    // Permintaan Yudha: background aplikasi bisa dari foto
    // galeri dan warna ungu aksen bisa diganti bebas.
    // Pilihan di Menu pilihan, tersimpan, langsung berlaku.

    private fun backgroundPhotoFile(): File =
        File(filesDir, "theme-background.jpg")

    private fun hasBackgroundPhoto(): Boolean =
        backgroundPhotoFile().isFile &&
            getSharedPreferences("rpf_editor", MODE_PRIVATE)
                .getBoolean("background_photo", false)

    /** Pasang/lepas foto background. Foto di lapisan belakang,
     *  lapisan tema tembus pandang di atasnya, wadah utama
     *  transparan; kartu dan tombol tetap solid terbaca. */
    /** Latar teal bergelombang seperti contoh UI 1,
     *  digambar langsung tanpa file gambar tambahan. */
    private fun generatedBackground(): Bitmap {
        val w = 720
        val h = 1280
        val bitmap = Bitmap.createBitmap(
            w, h, Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            if (Theme.light) intArrayOf(
                Color.rgb(232, 247, 250), Color.rgb(205, 235, 242),
                Color.rgb(190, 226, 238)
            ) else intArrayOf(
                Color.rgb(3, 34, 46), Color.rgb(2, 24, 34),
                Color.rgb(1, 16, 24)
            ),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = RadialGradient(
            w * 0.92f, h * 0.04f, w * 0.75f,
            if (Theme.light) Color.argb(70, 0, 180, 200)
            else Color.argb(95, 0, 170, 195),
            Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null
        // Garis diagonal cahaya di kanan atas.
        paint.style = Paint.Style.STROKE
        for (i in 0..4) {
            paint.strokeWidth = 2f + i
            paint.color = if (Theme.light)
                Color.argb(36, 0, 150, 175)
            else Color.argb(52, 0, 190, 210)
            val off = i * 46f
            canvas.drawLine(
                w * 0.55f + off, 0f, w.toFloat(),
                h * 0.30f - off * 0.4f, paint
            )
        }
        // Gelombang halus di bagian bawah.
        for (i in 0..6) {
            paint.strokeWidth = 1.6f
            paint.color = if (Theme.light)
                Color.argb(42, 0, 150, 175)
            else Color.argb(58, 0, 185, 205)
            val baseY = h * (0.78f + i * 0.035f)
            val path = Path()
            path.moveTo(0f, baseY)
            path.cubicTo(
                w * 0.30f, baseY - 70f - i * 8f,
                w * 0.62f, baseY + 55f,
                w.toFloat(), baseY - 35f
            )
            canvas.drawPath(path, paint)
        }
        return bitmap
    }

    private fun applyBackgroundTheme() {
        if (!::backgroundImage.isInitialized) return
        val active = hasBackgroundPhoto()
        if (active && backgroundBitmap == null) {
            backgroundBitmap = try {
                BitmapFactory.decodeFile(backgroundPhotoFile().absolutePath)
            } catch (_: Throwable) { null }
        }
        if (active && backgroundBitmap != null) {
            backgroundImage.setImageBitmap(backgroundBitmap)
            backgroundImage.visibility = View.VISIBLE
            backgroundOverlay.visibility = View.VISIBLE
            // Lapisan teal lebih pekat agar foto tetap ada
            // tetapi tampilan dekat contoh dan terbaca.
            backgroundOverlay.setBackgroundColor(
                if (Theme.light) Color.argb(205, 232, 247, 250)
                else Color.argb(232, 2, 24, 33)
            )
            mainContainer.setBackgroundColor(Color.TRANSPARENT)
            if (::editorContainer.isInitialized) {
                editorContainer.setBackgroundColor(Theme.c(17, 19, 24))
            }
            if (::ytdContainer.isInitialized) {
                ytdContainer.setBackgroundColor(Theme.c(17, 19, 24))
            }
            if (::modelContainer.isInitialized) {
                modelContainer.setBackgroundColor(Theme.c(17, 19, 24))
            }
        } else {
            // Tanpa foto galeri: latar contoh UI 1.
            backgroundImage.setImageBitmap(generatedBackground())
            backgroundImage.visibility = View.VISIBLE
            backgroundOverlay.visibility = View.GONE
            mainContainer.setBackgroundColor(Color.TRANSPARENT)
            if (::editorContainer.isInitialized) {
                editorContainer.setBackgroundColor(Theme.c(17, 19, 24))
            }
            if (::ytdContainer.isInitialized) {
                ytdContainer.setBackgroundColor(Theme.c(17, 19, 24))
            }
            if (::modelContainer.isInitialized) {
                modelContainer.setBackgroundColor(Theme.c(17, 19, 24))
            }
        }
    }

    /** Salin foto galeri ke penyimpanan aplikasi (diperkecil
     *  maks 1600px, putaran EXIF diikuti) agar tetap terpasang
     *  sesudah aplikasi dibuka lagi tanpa izin galeri. */
    private fun importBackgroundPhoto(uri: Uri) {
        worker.execute {
            try {
                val bounds = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                // decodeStream dengan inJustDecodeBounds memang
                // mengembalikan null; yang dibaca bounds-nya.
                // v0.7.62 keliru menganggap null itu gagal buka,
                // jadi semua foto ditolak.
                val boundsInput = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Foto tidak dapat dibuka.")
                boundsInput.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    throw IllegalStateException("Foto tidak dapat dibaca.")
                }
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 1600 ||
                    bounds.outHeight / (sample * 2) >= 1600
                ) sample *= 2
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                }
                val photoInput = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Foto tidak dapat dibuka.")
                var bitmap = photoInput.use {
                    BitmapFactory.decodeStream(it, null, opts)
                } ?: throw IllegalStateException("Foto tidak dapat dibaca.")
                val rotation = try {
                    contentResolver.openInputStream(uri)?.use { input ->
                        when (ExifInterface(input).getAttributeInt(
                            ExifInterface.TAG_ORIENTATION,
                            ExifInterface.ORIENTATION_NORMAL
                        )) {
                            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                            else -> 0f
                        }
                    } ?: 0f
                } catch (_: Throwable) { 0f }
                if (rotation != 0f) {
                    val matrix = Matrix().apply { postRotate(rotation) }
                    bitmap = Bitmap.createBitmap(
                        bitmap, 0, 0, bitmap.width, bitmap.height,
                        matrix, true
                    )
                }
                backgroundPhotoFile().outputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                }
                getSharedPreferences("rpf_editor", MODE_PRIVATE).edit()
                    .putBoolean("background_photo", true).apply()
                runOnUiThread {
                    backgroundBitmap = bitmap
                    applyBackgroundTheme()
                    toast("Foto background terpasang.")
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    toast(describeError("Gagal memasang foto background", e))
                }
            }
        }
    }

    private fun removeBackgroundPhoto() {
        try { backgroundPhotoFile().delete() } catch (_: Throwable) { }
        getSharedPreferences("rpf_editor", MODE_PRIVATE).edit()
            .putBoolean("background_photo", false).apply()
        backgroundBitmap = null
        applyBackgroundTheme()
        toast("Foto background dihapus.")
    }

    /** Tint saklar, progress, dan slider mengikuti aksen. */
    private fun applyAccentTints(view: View) {
        when (view) {
            is Switch -> {
                val states = arrayOf(
                    intArrayOf(android.R.attr.state_checked),
                    intArrayOf()
                )
                view.thumbTintList = ColorStateList(
                    states,
                    intArrayOf(Theme.accent, Theme.c(154, 163, 178))
                )
                view.trackTintList = ColorStateList(
                    states,
                    intArrayOf(
                        Theme.accentVariant(1), Theme.c(38, 44, 58)
                    )
                )
            }
            is ProgressBar -> {
                view.progressTintList =
                    ColorStateList.valueOf(Theme.accent)
                view.indeterminateTintList =
                    ColorStateList.valueOf(Theme.accent)
            }
            is SeekBar -> {
                view.progressTintList =
                    ColorStateList.valueOf(Theme.accent)
                view.thumbTintList =
                    ColorStateList.valueOf(Theme.accent)
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyAccentTints(view.getChildAt(i))
            }
        }
    }

    /** Warnai ulang pohon view dari aksen lama ke aksen baru. */
    private fun recolorAccentTree(view: View, oldAccent: Int) {
        // Chip warna cepat mempertahankan warnanya sendiri.
        if (view.tag == "accent-preset") return
        var onAccent = false
        fun mapped(color: Int): Int {
            for (kind in 0..5) {
                if (color == Theme.accentVariant(
                        kind, oldAccent, Theme.light
                    )
                ) {
                    return Theme.accentVariant(kind)
                }
            }
            return color
        }
        when (val bg = view.background) {
            is android.graphics.drawable.ColorDrawable -> {
                val newColor = mapped(bg.color)
                if (newColor != bg.color) view.setBackgroundColor(newColor)
                onAccent = newColor == Theme.accent
            }
            is GradientDrawable -> {
                val current = try {
                    bg.color?.defaultColor
                } catch (_: Throwable) { null }
                if (current != null) {
                    val newColor = mapped(current)
                    if (newColor != current) bg.setColor(newColor)
                    onAccent = newColor == Theme.accent
                }
            }
        }
        if (view is TextView) {
            if (onAccent) {
                view.setTextColor(Theme.onAccent())
            } else {
                view.setTextColor(mapped(view.currentTextColor))
                view.setHintTextColor(mapped(view.currentHintTextColor))
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                recolorAccentTree(view.getChildAt(i), oldAccent)
            }
        }
    }

    /** Ganti warna aksen langsung tanpa restart, tersimpan. */
    private fun setAccentColor(color: Int) {
        val old = Theme.accent
        if (old == color) return
        Theme.accent = color
        getSharedPreferences("rpf_editor", MODE_PRIVATE).edit()
            .putInt("accent_color", color).apply()
        recolorAccentTree(window.decorView, old)
        optionsDialog?.window?.decorView?.let {
            recolorAccentTree(it, old)
        }
        applyAccentTints(window.decorView)
        optionsDialog?.window?.decorView?.let { applyAccentTints(it) }
        refreshLangChips()
        refreshMainChrome()
        if (::entriesContainer.isInitialized) renderEntries()
        if (::actionContainer.isInitialized) renderActions()
        toast("Warna aksen diganti.")
    }

    private fun showOptionsDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        // Bahasa (v0.8.6 dipindah dari layar utama ke sini
        // agar layar utama bersih seperti contoh UI 1).
        container.addView(TrTextView(this).apply {
            text = "Bahasa aplikasi"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
        })
        val langRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(12))
        }
        langIdChip = makeLangChip("ID", "Bahasa Indonesia") {
            setLanguage(false)
        }
        langEnChip = makeLangChip("EN", "English") {
            setLanguage(true)
        }
        langRow.addView(langIdChip, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ).apply { marginEnd = dp(8) })
        langRow.addView(langEnChip, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        container.addView(langRow)
        refreshLangChips()
        container.addView(makeButton(
            "✨ Lihat apa yang baru", accent = false
        ) {
            optionsDialog?.dismiss()
            showWhatsNewDialog()
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })
        // Tema aplikasi (v0.7.26): gelap / terang, tersimpan dan
        // langsung berlaku tanpa restart. Kedua pilihan berlabel.
        container.addView(TrTextView(this).apply {
            text = "Tema aplikasi"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
        })
        val themeStatus = TrTextView(this).apply {
            text = if (Theme.light) "Tema terang aktif" else "Tema gelap aktif"
            textSize = 12f
            setTextColor(Theme.c(139, 148, 167))
            setPadding(0, dp(2), 0, dp(6))
        }
        container.addView(themeStatus)
        val themeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        lateinit var darkChip: TextView
        lateinit var lightChip: TextView
        fun refreshThemeChips() {
            darkChip.background = roundedBg(
                if (!Theme.light) Theme.c(124, 58, 237)
                else Theme.c(35, 39, 51), 999
            )
            darkChip.setTextColor(
                if (!Theme.light) Theme.onAccent() else Theme.c(203, 213, 225)
            )
            lightChip.background = roundedBg(
                if (Theme.light) Theme.c(124, 58, 237)
                else Theme.c(35, 39, 51), 999
            )
            lightChip.setTextColor(
                if (Theme.light) Theme.onAccent() else Theme.c(203, 213, 225)
            )
            themeStatus.text =
                if (Theme.light) "Tema terang aktif" else "Tema gelap aktif"
        }
        darkChip = makeChip("Tema gelap", accent = false) {
            setThemeLight(false)
            refreshThemeChips()
        }
        lightChip = makeChip("Tema terang", accent = false) {
            setThemeLight(true)
            refreshThemeChips()
        }
        themeRow.addView(darkChip, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ).apply { marginEnd = dp(8) })
        themeRow.addView(lightChip, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        refreshThemeChips()
        container.addView(themeRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })
        // Background foto galeri (v0.7.62): bebas berkreasi,
        // foto diberi lapisan tema agar tulisan terbaca.
        container.addView(TrTextView(this).apply {
            text = "Background aplikasi"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
            setPadding(0, dp(4), 0, dp(2))
        })
        val backgroundStatus = TrTextView(this).apply {
            text = if (hasBackgroundPhoto())
                "Foto background aktif dari galeri"
            else "Belum ada foto background, memakai warna tema"
            textSize = 12f
            setTextColor(Theme.c(139, 148, 167))
        }
        container.addView(backgroundStatus)
        container.addView(TrTextView(this).apply {
            text = "Foto diberi lapisan tema agar tulisan tetap terbaca."
            textSize = 12f
            setTextColor(Theme.c(139, 148, 167))
            setPadding(0, dp(2), 0, dp(6))
        })
        lateinit var removeBackgroundButton: TextView
        container.addView(makeButton(
            "Pilih foto background dari galeri", accent = true
        ) {
            optionsDialog?.dismiss()
            chooseBackgroundPhoto.launch(
                PickVisualMediaRequest(
                    ActivityResultContracts.PickVisualMedia.ImageOnly
                )
            )
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        removeBackgroundButton = makeButton(
            "Hapus foto background", accent = false
        ) {
            removeBackgroundPhoto()
            backgroundStatus.text =
                "Belum ada foto background, memakai warna tema"
            removeBackgroundButton.visibility = View.GONE
        }
        removeBackgroundButton.visibility =
            if (hasBackgroundPhoto()) View.VISIBLE else View.GONE
        container.addView(removeBackgroundButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        // Warna aksen bebas (v0.7.62): geser merah/hijau/biru
        // atau pilih warna cepat; semua berlabel teks.
        container.addView(TrTextView(this).apply {
            text = "Warna aksen aplikasi"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
            setPadding(0, dp(16), 0, dp(2))
        })
        container.addView(TrTextView(this).apply {
            text = "Warna aksen bawaan teal bisa diganti bebas. Geser merah, hijau, biru lalu terapkan, atau pilih warna cepat di bawah."
            textSize = 12f
            setTextColor(Theme.c(139, 148, 167))
            setPadding(0, 0, 0, dp(6))
        })
        var accentR = Color.red(Theme.accent)
        var accentG = Color.green(Theme.accent)
        var accentB = Color.blue(Theme.accent)
        val accentPreview = makeButton("Contoh tombol aksen", accent = true) { }
        fun refreshAccentPreview() {
            val color = Color.rgb(accentR, accentG, accentB)
            accentPreview.background = roundedBg(color, 14)
            accentPreview.setTextColor(Theme.onAccent(color))
        }
        fun accentSlider(
            label: String, initial: Int, onChange: (Int) -> Unit
        ): LinearLayout {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val name = TrTextView(this).apply {
                text = label
                textSize = 13f
                setTextColor(Theme.text())
            }
            row.addView(name, LinearLayout.LayoutParams(
                dp(52), ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            val value = TrTextView(this).apply {
                text = initial.toString()
                textSize = 13f
                gravity = Gravity.END
                setTextColor(Theme.c(139, 148, 167))
            }
            val slider = SeekBar(this).apply {
                max = 255
                progress = initial
                contentDescription = label
                minHeight = dp(48)
                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(
                            bar: SeekBar?, progress: Int, fromUser: Boolean
                        ) {
                            value.text = progress.toString()
                            onChange(progress)
                            refreshAccentPreview()
                        }
                        override fun onStartTrackingTouch(bar: SeekBar?) { }
                        override fun onStopTrackingTouch(bar: SeekBar?) { }
                    }
                )
            }
            row.addView(slider, LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            ))
            row.addView(value, LinearLayout.LayoutParams(
                dp(40), ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            return row
        }
        lateinit var sliderR: LinearLayout
        lateinit var sliderG: LinearLayout
        lateinit var sliderB: LinearLayout
        fun syncAccentSliders() {
            // Bangun ulang baris slider agar posisi mengikuti
            // warna yang dipilih dari warna cepat / bawaan.
            val parent = sliderR.parent as? LinearLayout ?: return
            val index = parent.indexOfChild(sliderR)
            parent.removeView(sliderR)
            parent.removeView(sliderG)
            parent.removeView(sliderB)
            sliderR = accentSlider("Merah", accentR) { accentR = it }
            sliderG = accentSlider("Hijau", accentG) { accentG = it }
            sliderB = accentSlider("Biru", accentB) { accentB = it }
            parent.addView(sliderB, index)
            parent.addView(sliderG, index)
            parent.addView(sliderR, index)
            applyAccentTints(parent)
            refreshAccentPreview()
        }
        sliderR = accentSlider("Merah", accentR) { accentR = it }
        sliderG = accentSlider("Hijau", accentG) { accentG = it }
        sliderB = accentSlider("Biru", accentB) { accentB = it }
        container.addView(sliderR)
        container.addView(sliderG)
        container.addView(sliderB)
        refreshAccentPreview()
        container.addView(accentPreview, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })
        container.addView(makeButton("Terapkan warna aksen", accent = true) {
            setAccentColor(Color.rgb(accentR, accentG, accentB))
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        val accentPresets = listOf(
            "Ungu" to Color.rgb(124, 58, 237),
            "Biru tua" to Color.rgb(37, 99, 235),
            "Toska" to Color.rgb(13, 148, 136),
            "Hijau tua" to Color.rgb(22, 163, 74),
            "Kuning" to Color.rgb(234, 179, 8),
            "Oranye" to Color.rgb(234, 88, 12),
            "Merah tua" to Color.rgb(220, 38, 38),
            "Pink" to Color.rgb(219, 39, 119)
        )
        for (rowPresets in accentPresets.chunked(4)) {
            val presetRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(8), 0, 0)
            }
            for ((label, color) in rowPresets) {
                val chip = makeChip(label, accent = false) {
                    accentR = Color.red(color)
                    accentG = Color.green(color)
                    accentB = Color.blue(color)
                    setAccentColor(color)
                    syncAccentSliders()
                }.apply {
                    tag = "accent-preset"
                    background = roundedBg(color, 999)
                    setTextColor(Theme.onAccent(color))
                    textSize = 12f
                    setPadding(dp(6), dp(8), dp(6), dp(8))
                }
                presetRow.addView(chip, LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                ).apply { marginEnd = dp(6) })
            }
            container.addView(presetRow)
        }
        // Auto rebuild.
        autoSwitch = Switch(this).apply {
            isChecked = autoRebuildEnabled
            isEnabled = !autoRebuildRunning
            contentDescription = Lang.tr("Auto rebuild")
            minHeight = dp(48)
            setOnCheckedChangeListener { _, checked ->
                if (checked != autoRebuildEnabled) toggleAutoRebuild(checked)
            }
        }
        container.addView(optionSwitchRow(
            "Auto rebuild",
            TrTextView(this).apply {
                text = "Replace langsung tersimpan"
                textSize = 12f
                setTextColor(Theme.c(139, 148, 167))
            },
            autoSwitch
        ))
        // Konversi .ytd.
        pcConvertStatus = TrTextView(this).apply {
            text = if (pcConvertEnabled)
                "Konversi PC ke Android aktif, semua .ytd PC dikonversi"
            else "Konversi PC ke Android nonaktif, file PC dipasang apa adanya"
            textSize = 12f
            setTextColor(Theme.c(139, 148, 167))
        }
        pcConvertSwitch = Switch(this).apply {
            isChecked = pcConvertEnabled
            contentDescription = Lang.tr("Konversi .ytd PC ke Android")
            minHeight = dp(48)
            setOnCheckedChangeListener { _, checked ->
                if (checked != pcConvertEnabled) {
                    setPcConvertEnabled(checked)
                    toast(pcConvertStatus.text.toString())
                }
            }
        }
        container.addView(optionSwitchRow(
            "Konversi .ytd PC ke Android", pcConvertStatus, pcConvertSwitch
        ), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        // Konversi .ydd (saklar sendiri, terpisah dari .ytd).
        yddConvertStatus = TrTextView(this).apply {
            text = if (yddConvertEnabled)
                "Konversi .ydd PC ke Android aktif, model .ydd PC dikonversi"
            else
                "Konversi .ydd PC ke Android nonaktif, model .ydd dipasang apa adanya"
            textSize = 12f
            setTextColor(Theme.c(139, 148, 167))
        }
        yddConvertSwitch = Switch(this).apply {
            isChecked = yddConvertEnabled
            contentDescription = Lang.tr("Konversi .ydd PC ke Android")
            minHeight = dp(48)
            setOnCheckedChangeListener { _, checked ->
                if (checked != yddConvertEnabled) {
                    setYddConvertEnabled(checked)
                    toast(yddConvertStatus.text.toString())
                }
            }
        }
        container.addView(optionSwitchRow(
            "Konversi .ydd PC ke Android", yddConvertStatus, yddConvertSwitch
        ), LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        // Kunci AES RPF (v0.7.34): tidak dibundel, pengguna mengimpor
        // dari instalasinya sendiri untuk membuka entry terenkripsi.
        container.addView(TrTextView(this).apply {
            text = "Entry terenkripsi AES"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
            setPadding(0, dp(16), 0, dp(4))
        })
        val aesKeyStatus = TrTextView(this).apply {
            text = if (RpfCrypto.hasKey())
                "Kunci AES sudah diimpor. Entry terenkripsi AES bisa dibuka, diekstrak, dan diedit."
            else
                "Kunci AES belum diimpor. Entry terenkripsi hanya bisa dibuka bila datanya sudah plaintext. Impor kunci dari instalasimu sendiri untuk dekripsi AES."
            textSize = 12f
            setTextColor(Theme.c(139, 148, 167))
        }
        container.addView(aesKeyStatus)
        container.addView(TrTextView(this).apply {
            text = "Abaikan jika tidak memiliki kunci, aplikasi tetap berjalan."
            textSize = 12f
            setTextColor(Theme.c(139, 148, 167))
            setPadding(0, dp(4), 0, 0)
        })
        container.addView(makeButton("Impor kunci AES RPF", accent = false) {
            chooseAesKey.launch(arrayOf("*/*"))
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        // v0.7.55: lepaskan kunci yang sudah diimpor (hanya tampil
        // bila kunci ada), dengan konfirmasi dulu.
        lateinit var removeAesKeyButton: TextView
        removeAesKeyButton = makeButton("Lepaskan kunci AES", accent = false) {
            darkAlertBuilder()
                .setTitle("Lepaskan kunci AES?")
                .setMessage(
                    "Kunci AES yang tersimpan di aplikasi akan dihapus. " +
                    "Entry terenkripsi AES tidak bisa dibuka lagi sampai " +
                    "kunci diimpor kembali. Aplikasi tetap berjalan."
                )
                .setPositiveButton("LEPASKAN") { _, _ ->
                    try { aesKeyFile().delete() } catch (_: Throwable) { }
                    RpfCrypto.aesKey?.fill(0)
                    RpfCrypto.aesKey = null
                    aesKeyStatus.text =
                        "Kunci AES belum diimpor. Entry terenkripsi hanya bisa dibuka bila datanya sudah plaintext. Impor kunci dari instalasimu sendiri untuk dekripsi AES."
                    removeAesKeyButton.visibility = View.GONE
                    toast("Kunci AES dilepas. Aplikasi tetap berjalan.")
                }
                .setNegativeButton("BATAL", null)
                .create().showDark()
        }
        removeAesKeyButton.visibility =
            if (RpfCrypto.hasKey()) View.VISIBLE else View.GONE
        container.addView(removeAesKeyButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        // Ukuran cache + tombol bersihkan (v0.7.16).
        val cacheText = TrTextView(this).apply {
            text = "Cache file sementara: " + formatSize(cacheSizeBytes())
            textSize = 13f
            setTextColor(Theme.c(242, 243, 247))
            setPadding(0, dp(16), 0, dp(4))
        }
        container.addView(cacheText)
        container.addView(TrTextView(this).apply {
            text = "File sementara dan pemulihan lama dihapus. Arsip asli dan cadangan tidak disentuh."
            textSize = 12f
            setTextColor(Theme.c(139, 148, 167))
        })
        container.addView(makeButton("Bersihkan cache", accent = false) {
            if (blockedByAutoRebuild()) return@makeButton
            val keepActive = activeCacheFiles()
            worker.execute {
                val freed = cleanupStaleCache(
                    keepActive, keepNewestRecovery = false
                )
                runOnUiThread {
                    cacheText.text =
                        "Cache file sementara: " + formatSize(cacheSizeBytes())
                    toast("Cache dibersihkan, bebas " + formatSize(freed))
                }
            }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        applyAccentTints(container)
        optionsDialog = darkAlertBuilder()
            .setTitle("Menu pilihan")
            .setView(ScrollView(this).apply { addView(container) })
            .setPositiveButton("TUTUP", null)
            .create()
        optionsDialog?.showDark()
    }

    /** Ubah saklar konversi + simpan + sinkronkan saklar utama. */
    private fun setPcConvertEnabled(checked: Boolean) {
        if (checked == pcConvertEnabled) return
        pcConvertEnabled = checked
        getSharedPreferences("rpf_editor", MODE_PRIVATE).edit()
            .putBoolean("pc_convert", checked).apply()
        if (::pcConvertSwitch.isInitialized) {
            // Listener saklar utama no-op karena field sudah berubah.
            pcConvertSwitch.isChecked = checked
            pcConvertStatus.text = if (checked) "Konversi PC ke Android aktif, semua .ytd PC dikonversi"
                else "Konversi PC ke Android nonaktif, file PC dipasang apa adanya"
        }
    }

    /**
     * Baris saklar "Konversi PC→Android" untuk dialog pratinjau,
     * di baris sendiri di atas tombol BATAL/LANJUT REPLACE agar
     * tombol tetap terbaca. Mengubahnya langsung memperbarui
     * kesimpulan lewat [onToggle] tanpa menutup dialog.
     */
    private fun pcConvertDialogRow(
        label: String,
        initial: Boolean,
        onToggle: (Boolean) -> Unit
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(6), dp(20), dp(2))
        }
        row.addView(TrTextView(this).apply {
            text = label
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(Switch(this).apply {
            isChecked = initial
            contentDescription = label
            minHeight = dp(48)
            setOnCheckedChangeListener { _, checked -> onToggle(checked) }
        })
        applyAccentTints(row)
        return row
    }

    /** Isi dialog pratinjau: teks bisa digeser + baris saklar. */
    private fun previewDialogView(
        body: TrTextView,
        scrollHeightDp: Int?,
        showYtdSwitch: Boolean,
        showYddSwitch: Boolean,
        onToggle: () -> Unit
    ): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = ScrollView(this).apply { addView(body) }
        container.addView(
            scroll,
            if (scrollHeightDp == null) {
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            } else {
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(scrollHeightDp)
                )
            }
        )
        if (showYtdSwitch) {
            container.addView(pcConvertDialogRow(
                "Konversi .ytd PC→Android", pcConvertEnabled
            ) { checked ->
                setPcConvertEnabled(checked)
                onToggle()
            })
        }
        if (showYddSwitch) {
            container.addView(pcConvertDialogRow(
                "Konversi .ydd PC→Android", yddConvertEnabled
            ) { checked ->
                setYddConvertEnabled(checked)
                onToggle()
            })
        }
        return container
    }

    /** Ringkasan satu baris: "DXT5 (PC) 512×512" per format+dimensi. */
    private fun textureBrief(textures: List<YtdTexInfo>): String {
        if (textures.isEmpty()) return "tidak dapat dibaca"
        val parts = textures.map { tex ->
            val platform = when {
                YtdConvert.isPcDecodable(tex.format) ||
                    tex.format == TexFormat.BC7 -> " (PC)"
                YtdConvert.isAndroidOpaque(tex.format) -> " (Android)"
                else -> ""
            }
            "${tex.format.label}$platform ${tex.width}×${tex.height}"
        }.distinct()
        return if (parts.size <= 2) parts.joinToString(", ")
            else parts.take(2).joinToString(", ") + ", …"
    }

    /** Ekstrak bytes entry arsip saat ini (worker thread). */
    private fun extractEntryBytes(entry: Rpf7Entry): ByteArray {
        val nestedSource = currentArchiveFile
        val topUri = selectedUri
        val temp = File(cacheDir, "ytd_orig_${System.nanoTime()}.ytd")
        try {
            FileOutputStream(temp).use { out ->
                if (nestedSource != null) {
                    ParcelFileDescriptor.open(
                        nestedSource, ParcelFileDescriptor.MODE_READ_ONLY
                    ).use { pfd -> Rpf7Archive.extractEntry(pfd, entry, out) }
                } else if (topUri != null) {
                    (contentResolver.openFileDescriptor(topUri, "r")
                        ?: throw IllegalStateException("Sumber arsip tidak dapat dibuka."))
                        .use { pfd -> Rpf7Archive.extractEntry(pfd, entry, out) }
                } else {
                    throw IllegalStateException("Sumber arsip tidak tersedia.")
                }
            }
            return temp.readBytes()
        } finally { temp.delete() }
    }

    /**
     * v0.7.8: pratinjau ringkas, cukup 3 baris per file. Kesimpulan
     * kebutuhan konversi ditentukan perbandingan format file masuk
     * vs tujuan dan TIDAK berubah oleh saklar konversi; saklar mati
     * hanya menambah peringatan. Worker thread.
     */
    private fun previewFor(
        file: File, originalName: String, targetPath: String, targetEntry: Rpf7Entry?
    ): ReplacePreview {
        val isYtd = originalName.endsWith(".ytd", ignoreCase = true) ||
            targetPath.endsWith(".ytd", ignoreCase = true)
        val isYdd = originalName.endsWith(".ydd", ignoreCase = true) ||
            targetPath.endsWith(".ydd", ignoreCase = true)
        if (isYdd) {
            var targetBrief = "file baru, belum ada di arsip"
            var targetBytes: ByteArray? = null
            if (targetEntry != null) {
                targetBrief = try {
                    targetBytes = extractEntryBytes(targetEntry)
                    val info = YddConvert.inspect(targetBytes!!)
                    when {
                        info == null -> "tidak dapat dibaca"
                        info.isPc -> "model .ydd PC"
                        else -> "model .ydd Android"
                    }
                } catch (_: Throwable) {
                    "tidak dapat dibaca"
                }
            }
            if (file.length() > 256L * 1024 * 1024) {
                return ReplacePreview(
                    "$originalName\n" +
                        "File masuk: model .ydd di atas 256 MB → Tujuan: $targetBrief",
                    PreviewVerdict.CANNOT_CONVERT, PreviewKind.YDD
                )
            }
            val incomingBytes = try {
                file.readBytes()
            } catch (_: Throwable) {
                null
            }
            val info = incomingBytes?.let {
                try {
                    YddConvert.inspect(it)
                } catch (_: Throwable) {
                    null
                }
            }
            return when {
                info == null -> ReplacePreview(
                    "$originalName\n" +
                        "File masuk: model .ydd tidak dapat dibaca → Tujuan: $targetBrief",
                    PreviewVerdict.CANNOT_CONVERT, PreviewKind.YDD
                )
                // v0.7.54: ped utuh dipasang apa adanya walau
                // konversi .ydd ON, sama seperti hasil import.
                info.isPc && incomingBytes != null &&
                    YddConvert.isFullPed(incomingBytes, targetBytes) ->
                    ReplacePreview(
                        "$originalName\n" +
                            "File masuk: model .ydd PC ped utuh → Tujuan: $targetBrief",
                        PreviewVerdict.PED_AS_IS, PreviewKind.YDD
                    )
                // v0.7.84: prop PC native pola Shark
                // dipasang apa adanya walau konversi .ydd
                // ON, sama seperti hasil import.
                info.isPc && incomingBytes != null &&
                    YddConvert.isNativePcPropAsIs(
                        incomingBytes, targetBytes
                    ) ->
                    ReplacePreview(
                        "$originalName\n" +
                            "File masuk: model .ydd PC asli → Tujuan: $targetBrief",
                        PreviewVerdict.PROP_AS_IS, PreviewKind.YDD
                    )
                info.isPc -> ReplacePreview(
                    "$originalName\n" +
                        "File masuk: model .ydd PC → Tujuan: $targetBrief",
                    if (yddConvertEnabled) PreviewVerdict.MUST_CONVERT
                    else PreviewVerdict.MUST_CONVERT_SWITCH_OFF,
                    PreviewKind.YDD
                )
                else -> ReplacePreview(
                    "$originalName\n" +
                        "File masuk: model .ydd Android → Tujuan: $targetBrief",
                    PreviewVerdict.ALREADY_ANDROID, PreviewKind.YDD
                )
            }
        }
        if (!isYtd) {
            return ReplacePreview(
                originalName, PreviewVerdict.NOT_YTD, PreviewKind.OTHER
            )
        }
        // Tujuan: format file yang sekarang ada di arsip, bila ada.
        var targetBrief = "file baru, belum ada di arsip"
        if (targetEntry != null) {
            targetBrief = if (targetEntry.storedSize > 256L * 1024 * 1024) {
                ".ytd di atas 256 MB"
            } else try {
                textureBrief(YtdFile.summarize(extractEntryBytes(targetEntry)))
            } catch (_: Throwable) {
                "tidak dapat dibaca"
            }
        }
        if (file.length() > 256L * 1024 * 1024) {
            return ReplacePreview(
                "$originalName\n" +
                    "File masuk: .ytd di atas 256 MB → Tujuan: $targetBrief",
                PreviewVerdict.CANNOT_CONVERT
            )
        }
        // Pratinjau hanya butuh metadata: summarize tidak menahan
        // graphics segment besar di RAM seperti parse penuh.
        val infos = try {
            YtdFile.summarize(file.readBytes())
        } catch (_: Throwable) {
            return ReplacePreview(
                "$originalName\n" +
                    "File masuk: tidak dapat dibaca → Tujuan: $targetBrief",
                PreviewVerdict.CANNOT_CONVERT
            )
        }
        val incomingBrief = textureBrief(infos)
        val verdict = YtdPreviewClassify.classifyInfos(
            isYtd = true, fileBytes = file.length(),
            textures = infos, switchOn = pcConvertEnabled,
            hasOriginalTarget = targetEntry != null
        )
        return ReplacePreview(
            "$originalName\n" +
                "File masuk: $incomingBrief → Tujuan: $targetBrief",
            verdict
        )
    }

    /** Lanjutkan replace tunggal setelah pratinjau disetujui. */
    private fun proceedSingleReplace(file: File, entry: Rpf7Entry) {
            showPrepareProgress("Mengonversi file PC ke Android…", 1, 1, entry.name)
        worker.execute {
            val converted = try {
                convertYtdIfNeeded(file, entry)
            } catch (e: Throwable) {
                file.delete()
                runOnUiThread {
                    hideProgress()
                    toast(describeError("Konversi PC ke Android gagal", e))
                }
                return@execute
            }
            runOnUiThread {
                hideProgress()
                if (autoRebuildRunning) {
                    converted.file.delete()
                    toast("Rebuild berjalan, tunggu sampai selesai…")
                    return@runOnUiThread
                }
                val stagedFile = converted.file
                val oldStaged = stagedReplacements.put(entry.displayPath, stagedFile)
                if (oldStaged != null && oldStaged != stagedFile) oldStaged.delete()
                stagedDeletions.remove(entry.displayPath)
                val result = ImportResult(
                    converted = if (converted.converted) listOf(entry.name)
                        else emptyList(),
                    replaced = listOf(entry.name),
                    added = emptyList(),
                    skipped = emptyList(),
                    fullPedAsIs = if (converted.fullPedAsIs)
                        listOf(entry.name) else emptyList(),
                    nativePropAsIs = if (converted.nativePropAsIs)
                        listOf(entry.name) else emptyList(),
                    unknownAsIs = if (converted.unknownAsIs)
                        listOf(entry.name) else emptyList()
                )
                val needAutoSave = presentImportResult(result)
                refreshStatus()
                renderEntries()
                renderActions()
                if (needAutoSave) maybeAutoSave()
            }
        }
    }

    /**
     * v0.6.8: konversi .ytd PC (DXT/ATI) ke format Android bila .ytd
     * asli di arsip memakai ASTC/ETC/ATC. Harus dipanggil di worker
     * thread. Mengembalikan (file akhir, dikonversi?). File masuk yang
     * tidak ter-parse sebagai .ytd / asli tidak ter-parse dibiarkan
     * apa adanya (perilaku lama); kegagalan konversi setelah terdeteksi
     * dilempar agar replace ditolak dengan alasan jelas, bukan diam-diam
     * memasang file PC yang membuat game crash.
     */
    private data class ConvertOutcome(
        val file: File,
        val converted: Boolean,
        val fullPedAsIs: Boolean = false,
        val nativePropAsIs: Boolean = false,
        val unknownAsIs: Boolean = false
    )

    /** v0.9.9: file .ytd/.ydd apa pun tidak boleh terlewati
     *  hanya karena model/formatnya belum dikenal. */
    private fun isYtdOrYdd(name: String): Boolean =
        name.endsWith(".ydd", ignoreCase = true) ||
            name.endsWith(".ytd", ignoreCase = true)

    /** v0.7.88: konversi untuk jenis file ini mati (atau file
     *  memang tidak punya konversi) -> pasang apa adanya,
     *  abaikan pemeriksaan format/ambigu, tetap replace. */
    private fun forceAsIsFor(name: String): Boolean = when {
        name.endsWith(".ydd", ignoreCase = true) -> !yddConvertEnabled
        name.endsWith(".ytd", ignoreCase = true) -> !pcConvertEnabled
        else -> true
    }

    /**
     * v0.9.9 permintaan Yudha: walau konversi ON, file
     * .ytd/.ydd yang model/formatnya belum dikenal tidak
     * boleh dilewati. Kegagalan konversi apa pun pada file
     * itu berubah menjadi pasang apa adanya dengan tanda
     * unknownAsIs agar hasil import menyebutkannya jelas.
     * File yang dikenal tetap dikonversi seperti biasa;
     * ped utuh/prop PC asli tetap tanda khususnya sendiri.
     */
    private fun convertYtdIfNeeded(
        file: File,
        entry: Rpf7Entry?
    ): ConvertOutcome {
        val isYdd = file.name.endsWith(".ydd", ignoreCase = true) ||
            entry?.name?.endsWith(".ydd", ignoreCase = true) == true
        val isYtd = file.name.endsWith(".ytd", ignoreCase = true) ||
            entry?.name?.endsWith(".ytd", ignoreCase = true) == true
        val switchOn = when {
            isYdd -> yddConvertEnabled
            isYtd -> pcConvertEnabled
            else -> false
        }
        if (!switchOn) return convertYtdIfNeededInner(file, entry)
        return try {
            convertYtdIfNeededInner(file, entry)
        } catch (e: Exception) {
            if (file.isFile) {
                ConvertOutcome(file, false, unknownAsIs = true)
            } else throw e
        }
    }

    private fun convertYtdIfNeededInner(
        file: File,
        entry: Rpf7Entry?
    ): ConvertOutcome {
        // v0.7.12: model .ydd PC dikonversi dengan saklarnya sendiri,
        // terpisah dari saklar .ytd. Saklar .ydd mati = apa adanya.
        val isYddFile = file.name.endsWith(".ydd", ignoreCase = true) ||
            entry?.name?.endsWith(".ydd", ignoreCase = true) == true
        if (isYddFile) {
            if (!yddConvertEnabled) return ConvertOutcome(file, false)
            if (file.length() > 256L * 1024 * 1024) {
                // Terlalu besar untuk dikonversi: pasang apa
                // adanya, jangan dilewati.
                return ConvertOutcome(file, false, unknownAsIs = true)
            }
            val incomingBytes = file.readBytes()
            if (!YddConvert.isPcYdd(incomingBytes)) {
                // Sudah Android, atau tidak terbaca: yang tidak
                // terbaca ditolak di convertIfNeeded bila PC, di
                // sini cukup periksa parse-nya.
                if (YddConvert.inspect(incomingBytes) == null) {
                    // Model belum dikenal: pasang apa adanya,
                    // jangan dilewati.
                    return ConvertOutcome(
                        file, false, unknownAsIs = true
                    )
                }
                return ConvertOutcome(file, false)
            }
            val originalBytes = if (entry != null &&
                entry.kind == RpfEntryKind.RESOURCE &&
                entry.storedSize <= 256L * 1024 * 1024
            ) {
                try { extractEntryBytes(entry) } catch (_: Throwable) { null }
            } else null
            // v0.7.54: ped utuh terdeteksi kuat dipasang
            // byte-per-byte apa adanya walau konversi .ydd ON
            // (terbukti tampil utuh; hasil konversi crash).
            // Per file: pakaian/rambut tetap dikonversi, .ytd
            // tetap mengikuti pilihannya sendiri.
            if (YddConvert.isFullPed(incomingBytes, originalBytes)) {
                return ConvertOutcome(file, false, fullPedAsIs = true)
            }
            // v0.7.84: prop PC native pola Shark terdeteksi
            // kuat dipasang byte-per-byte apa adanya walau
            // konversi .ydd ON (terbukti tampil tanpa
            // konversi; hasil konversi tidak tampil).
            // Per file: Nexx/pakaian/rambut tetap
            // dikonversi, .ytd tetap pilihannya sendiri.
            if (YddConvert.isNativePcPropAsIs(
                    incomingBytes, originalBytes
                )
            ) {
                return ConvertOutcome(
                    file, false, nativePropAsIs = true
                )
            }
            val result = YddConvert.convertIfNeeded(incomingBytes, originalBytes)
                ?: return ConvertOutcome(file, false)
            val converted = File(
                cacheDir,
                "staged_${System.nanoTime()}_converted_" +
                    file.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            )
            converted.writeBytes(result)
            file.delete()
            return ConvertOutcome(converted, true)
        }
        if (!pcConvertEnabled) return ConvertOutcome(file, false)
        val isYtdFile = file.name.endsWith(".ytd", ignoreCase = true) ||
            entry?.name?.endsWith(".ytd", ignoreCase = true) == true
        if (!isYtdFile) return ConvertOutcome(file, false)
        val cap = 256L * 1024 * 1024
        if (file.length() > cap) {
            return ConvertOutcome(file, false, unknownAsIs = true)
        }
        // v0.7.12: saklar ON mengonversi semua .ytd PC
        // DXT1/DXT3/DXT5/ATI tanpa pengecualian pakaian/kendaraan/
        // tato; saklar OFF (di atas) memasang semua apa adanya.
        val incomingBytes = try { file.readBytes() } catch (_: Throwable) {
            return ConvertOutcome(file, false)
        }
        // Parse awal: kegagalan tidak boleh ditelan diam-diam
        // (v0.7.0), agar file PC tidak terpasang tanpa peringatan.
        val incomingInfos = try { YtdFile.summarize(incomingBytes) } catch (e: Throwable) {
            throw IllegalStateException(
                "File .ytd masuk tidak dapat dibaca untuk konversi PC→Android: " +
                    (e.message ?: e.javaClass.simpleName) +
                    " / Incoming .ytd could not be read for PC→Android conversion."
            )
        }
        val incomingIsPc = incomingInfos.any {
            YtdConvert.needsConvertTexture(it)
        }
        // BC7 / tekstur PC depth>1 belum bisa dikonversi:
        // pasang apa adanya, jangan dilewati.
        val cannotConvert = incomingInfos.any {
            it.format == TexFormat.BC7 ||
                (YtdConvert.needsConvertFormat(it.format) &&
                    it.depth != 1)
        }
        if (cannotConvert) {
            return ConvertOutcome(file, false, unknownAsIs = true)
        }
        if (!incomingIsPc) return ConvertOutcome(file, false)
        // .ytd PC baru tanpa file asli tujuan: tidak ada
        // metadata Android yang bisa diwarisi, jadi pasang
        // apa adanya dengan tanda jelas, jangan dilewati.
        if (entry == null || entry.kind != RpfEntryKind.RESOURCE ||
            !entry.name.endsWith(".ytd", ignoreCase = true) ||
            entry.storedSize > cap
        ) {
            return ConvertOutcome(file, false, unknownAsIs = true)
        }
        val nestedSource = currentArchiveFile
        val topUri = selectedUri
        val originalBytes = try {
            val temp = File(cacheDir, "ytd_orig_${System.nanoTime()}.ytd")
            try {
                FileOutputStream(temp).use { out ->
                    if (nestedSource != null) {
                        ParcelFileDescriptor.open(
                            nestedSource, ParcelFileDescriptor.MODE_READ_ONLY
                        ).use { pfd -> Rpf7Archive.extractEntry(pfd, entry, out) }
                    } else if (topUri != null) {
                        (contentResolver.openFileDescriptor(topUri, "r")
                            ?: throw IllegalStateException("Sumber arsip tidak dapat dibuka."))
                            .use { pfd -> Rpf7Archive.extractEntry(pfd, entry, out) }
                    } else {
                        throw IllegalStateException("Sumber arsip tidak tersedia.")
                    }
                }
                temp.readBytes()
            } finally { temp.delete() }
        } catch (e: Throwable) {
            // v0.7.0: .ytd PC terdeteksi tetapi asli gagal diekstrak
            // (mis. sumber nested salah) -> tolak dengan alasan jelas,
            // jangan pasang file PC diam-diam.
            throw IllegalStateException(
                "Konversi PC→Android gagal: file .ytd asli di arsip tidak " +
                    "dapat diekstrak (${e.message ?: e.javaClass.simpleName}). " +
                    "Replace dibatalkan agar file PC tidak terpasang apa adanya. " +
                    "/ PC→Android conversion failed: original .ytd could not " +
                    "be extracted; replace cancelled."
            )
        }
        try { YtdFile.summarize(originalBytes) } catch (e: Throwable) {
            throw IllegalStateException(
                "Konversi PC→Android gagal: file .ytd asli di arsip tidak " +
                    "dapat dibaca (${e.message ?: e.javaClass.simpleName}). " +
                    "Replace dibatalkan. / PC→Android conversion failed: " +
                    "original .ytd could not be parsed; replace cancelled."
            )
        }
        val result = YtdConvert.convertIfNeeded(incomingBytes, originalBytes)
            ?: return ConvertOutcome(file, false, unknownAsIs = true)
        val converted = File(
            cacheDir,
            "staged_${System.nanoTime()}_converted_" +
                file.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        )
        converted.writeBytes(result.bytes)
        file.delete()
        return ConvertOutcome(converted, true)
    }

    /** Dialog ringkasan hasil import di tengah layar (v0.7.31). */
    private fun showImportResultDialog(result: ImportResult, footer: String) {
        fun group(title: String, items: List<String>): String = buildString {
            append("$title (${items.size})")
            if (items.isEmpty()) append("\n  (tidak ada)")
            else items.forEach { append("\n  • $it") }
        }
        val message = buildString {
            append(group("✓ Berhasil dikonversi", result.converted))
            if (result.fullPedAsIs.isNotEmpty()) {
                append("\n\n")
                append(group(
                    "🧍 Ped utuh dipasang apa adanya",
                    result.fullPedAsIs
                ))
            }
            if (result.nativePropAsIs.isNotEmpty()) {
                append("\n\n")
                append(group(
                    "🪖 Prop PC asli dipasang apa adanya",
                    result.nativePropAsIs
                ))
            }
            if (result.unknownAsIs.isNotEmpty()) {
                append("\n\n")
                append(group(
                    "📦 Model belum dikenal dipasang apa adanya",
                    result.unknownAsIs
                ))
            }
            append("\n\n")
            append(group("⇄ Direplace", result.replaced))
            append("\n\n")
            append(group("＋ Ditambah", result.added))
            if (result.foldersCreated.isNotEmpty()) {
                append("\n\n")
                append(group("▣ Folder dibuat", result.foldersCreated))
            }
            append("\n\n")
            append(group("⚠ Dilewati", result.skipped))
            append("\n\n$footer")
        }
        val body = TrTextView(this).apply {
            text = message
            textSize = 14f
            setTextColor(Theme.c(242, 243, 247))
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        darkAlertBuilder()
            .setTitle("Hasil import mod")
            .setView(ScrollView(this).apply { addView(body) })
            .setPositiveButton("TUTUP HASIL IMPORT", null)
            .create().showDark()
    }

    /**
     * Tampilkan hasil import: bila auto rebuild akan berjalan,
     * dialog ditunda sampai tersimpan otomatis; bila manual atau
     * tidak ada yang diterapkan, dialog langsung tampil.
     * Mengembalikan true bila pemanggil perlu maybeAutoSave().
     */
    private fun presentImportResult(result: ImportResult): Boolean {
        val applied = result.replaced.size + result.added.size +
            result.foldersCreated.size
        info.text = ""
        return when {
            applied > 0 && autoRebuildEnabled -> {
                pendingImportResult = result
                true
            }
            applied > 0 -> {
                showImportResultDialog(
                    result,
                    "Perubahan disiapkan. Tekan " + saveLabel() +
                        " untuk menyimpan ke file RPF asli."
                )
                false
            }
            else -> {
                showImportResultDialog(
                    result, "Tidak ada file yang diterapkan."
                )
                false
            }
        }
    }

    private fun convertedNote(count: Int): String =
        if (count > 0) {
            " $count file dikonversi PC→Android."
        } else ""

    /**
     * Validasi satu file staged untuk ditambahkan ke [targetPath].
     * Mengembalikan pesan penolakan, atau null jika boleh.
     * Validasi resource dilakukan saat staging, bukan menunggu rebuild.
     */
    private fun validateAddition(file: File, originalName: String, targetPath: String): String? {
        val targetName = targetPath.substringAfterLast('/')
        val originalExt = originalName.substringAfterLast('.', "").lowercase(Locale.US)
        val targetExt = targetName.substringAfterLast('.', "").lowercase(Locale.US)
        val resourceExts = setOf("ydd", "ytd", "ymt", "yft")
        if (originalExt in resourceExts || targetExt in resourceExts) {
            if (targetExt !in resourceExts || (originalExt in resourceExts && originalExt != targetExt)) {
                return "$originalName ditolak: ekstensi tujuan .$targetExt tidak sama dengan ekstensi file .$originalExt."
            }
            if (file.length() < 16L) {
                return "$originalName ditolak: file resource .$targetExt terlalu kecil (${file.length()} byte), harus RSC7 valid minimal 16 byte."
            }
            if (file.length() > 1_073_741_824L) {
                return "$originalName ditolak: ukuran resource ${formatSize(file.length())} melewati batas praktis 1 GB per resource."
            }
            val magic = ByteArray(16)
            val read = try {
                FileInputStream(file).use { input ->
                    var total = 0
                    while (total < 16) {
                        val n = input.read(magic, total, 16 - total)
                        if (n <= 0) break
                        total += n
                    }
                    total
                }
            } catch (_: Throwable) { 0 }
            if (read != 16 || magic[0] != 0x52.toByte() || magic[1] != 0x53.toByte() ||
                magic[2] != 0x43.toByte() || magic[3] != 0x37.toByte()) {
                return "$originalName ditolak: file .$targetExt tidak memiliki header RSC7 valid."
            }
            if (file.length() >= 16_777_215L && (magic[5].toInt() != 0 || magic[7].toInt() != 0)) {
                return "$originalName ditolak: versi RSC7 resource besar ini tidak dapat dipertahankan persis pada encoding ukuran RPF7."
            }
        }
        return null
    }

    private fun copyUriToCache(uri: Uri, displayName: String): File {
        val safe = cleanFileName(displayName).ifBlank { "file" }
        // Jaga ekstensi tetap utuh walau nama sangat panjang.
        val ext = safe.substringAfterLast('.', "")
        val stem = if (ext.isNotEmpty() && ext.length < safe.length) {
            safe.dropLast(ext.length + 1).take(70)
        } else safe.take(80)
        val cacheName = if (ext.isNotEmpty() && ext.length < safe.length) "$stem.$ext" else stem
        val target = File(cacheDir, "staged_${System.nanoTime()}_$cacheName")
        contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().buffered(1024 * 1024).use { output ->
                input.copyTo(output, 1024 * 1024)
            }
        } ?: throw IllegalStateException("File sumber tidak dapat dibaca: $displayName")
        return target
    }

    private fun handlePickedAdditions(uris: List<Uri>, folder: String, forceRenameDialog: Boolean) {
        if (archive == null) return toast("Buka arsip terlebih dahulu.")
        val picked = uris.map { uri -> uri to cleanFileName(queryName(uri)) }
        info.text = ""
        showPrepareProgress("Menyiapkan file…", 0, picked.size)
        worker.execute {
            val candidates = mutableListOf<AddCandidate>()
            val rejected = mutableListOf<String>()
            for ((index, pair) in picked.withIndex()) {
                val (uri, originalName) = pair
                showPrepareProgress(
                    "Menyiapkan file…", index + 1, picked.size, originalName
                )
                var staged: File? = null
                try {
                    if (originalName.isBlank()) {
                        rejected.add("File tanpa nama ditolak.")
                        continue
                    }
                    staged = copyUriToCache(uri, originalName)
                    val targetPath = automaticAddPath(folder, originalName)
                    // Untuk dialog nama lain, validasi final dilakukan
                    // setelah user mengonfirmasi path; di sini cukup
                    // siapkan filenya. Untuk multi-select, validasi sekarang.
                    if (!forceRenameDialog && picked.size > 1) {
                        val error = if (forceAsIsFor(originalName) ||
                            isYtdOrYdd(originalName)) null else
                            validateAddition(staged, originalName, targetPath)
                        if (error != null) {
                            rejected.add(error)
                            staged.delete()
                            continue
                        }
                    }
                    candidates.add(AddCandidate(staged, originalName, targetPath))
                } catch (e: Throwable) {
                    staged?.delete()
                    rejected.add("$originalName ditolak: ${e.message ?: e.javaClass.simpleName}")
                }
            }
            runOnUiThread {
                hideProgress()
                when {
                    candidates.isEmpty() -> {
                        presentImportResult(
                            ImportResult(
                                converted = emptyList(),
                                replaced = emptyList(),
                                added = emptyList(),
                                skipped = rejected
                            )
                        )
                        refreshStatus()
                        renderActions()
                    }
                    candidates.size == 1 && (forceRenameDialog || picked.size == 1) -> {
                        // Satu file: dialog konfirmasi dengan path otomatis
                        // sudah terisi. User bisa langsung tekan TAMBAHKAN
                        // tanpa mengetik, atau mengubah nama/folder tujuan.
                        showAddConfirmDialog(candidates[0], rejected)
                    }
                    else -> applyAddCandidates(candidates, rejected)
                }
            }
        }
    }

    private fun showAddConfirmDialog(candidate: AddCandidate, priorRejected: List<String>) {
        val input = TrEditText(this).apply {
            setText(candidate.targetPath)
            hint = "player_one/namafile.ydd"
            setSingleLine(true)
            textSize = 14f
            setTextColor(Theme.text())
            setHintTextColor(Theme.c(139, 148, 167))
            background = roundedBg(Theme.c(17, 19, 24), 12, Theme.c(38, 44, 58))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minHeight = dp(48)
            contentDescription = "Path tujuan di dalam RPF"
            setSelection(text.length)
        }
        darkAlertBuilder()
            .setTitle("Tambah file .ydd/.ytd/.ymt/.yft/.meta/.xml")
            .setMessage(
                "File: ${candidate.originalName}\n" +
                    "Path tujuan di dalam RPF sudah terisi otomatis dari folder yang sedang dibuka. " +
                    "Folder tujuan baru akan dibuat otomatis. Tekan TAMBAHKAN untuk melanjutkan."
            )
            .setView(input)
            .setNegativeButton("BATAL") { _, _ ->
                candidate.file.delete()
                if (priorRejected.isNotEmpty()) toast(priorRejected.joinToString(" "))
            }
            .setPositiveButton("TAMBAHKAN") { _, _ ->
                val normalized = normalizeAddPath(input.text.toString())
                if (normalized == null) {
                    candidate.file.delete()
                    toast("Path tujuan tidak valid: ${input.text}. Gunakan contoh player_one/namafile.ydd tanpa segmen kosong, . atau ..")
                    return@setPositiveButton
                }
                applyAddCandidates(
                    listOf(candidate.copy(targetPath = normalized)),
                    priorRejected
                )
            }
            .setOnCancelListener { candidate.file.delete() }
            .create().showDark()
    }

    /**
     * Terapkan kandidat yang sudah staged ke stagedAdditions/
     * stagedReplacements di level arsip saat ini. Harus dipanggil di UI thread.
     * Duplikat nama yang sudah ada menjadi replace, bukan addition gagal.
     */
    private fun applyAddCandidates(
        candidates: List<AddCandidate>,
        priorRejected: List<String>,
        conversionChecked: Boolean = false
    ) {
        val parsed = archive
        if (parsed == null) {
            candidates.forEach { it.file.delete() }
            toast("Buka arsip terlebih dahulu.")
            return
        }
        if (!conversionChecked) {
            // v0.6.8: kandidat yang menimpa .ytd asli dicek konversi
            // PC->Android dulu di worker thread.
            val needsCheck = candidates.any { candidate ->
                isYtdOrYdd(candidate.targetPath)
            }
            if (needsCheck) {
                info.text = ""
                showPrepareProgress(
                    "Memeriksa dan mengonversi file…", 0, candidates.size
                )
                worker.execute {
                    val conversionRejected = mutableListOf<String>()
                    val kept = mutableListOf<AddCandidate>()
                    for ((index, candidate) in candidates.withIndex()) {
                        showPrepareProgress(
                            "Memeriksa dan mengonversi file…",
                            index + 1, candidates.size, candidate.originalName
                        )
                        val existing = parsed.entries.firstOrNull {
                            it.index != 0 && it.displayPath.equals(
                                candidate.targetPath, ignoreCase = true
                            )
                        }
                        try {
                            val converted = convertYtdIfNeeded(candidate.file, existing)
                            candidate.file = converted.file
                            candidate.convertedYtd = converted.converted
                            candidate.fullPedAsIs = converted.fullPedAsIs
                            candidate.nativePropAsIs =
                                converted.nativePropAsIs
                            candidate.unknownAsIs =
                                converted.unknownAsIs
                            kept.add(candidate)
                        } catch (e: Throwable) {
                            if (forceAsIsFor(candidate.originalName) &&
                                candidate.file.isFile
                            ) {
                                kept.add(candidate)
                            } else {
                                candidate.file.delete()
                                conversionRejected.add(
                                    "${candidate.originalName} ditolak: konversi " +
                                        "PC ke Android gagal: " +
                                        (e.message ?: e.javaClass.simpleName)
                                )
                            }
                        }
                    }
                    runOnUiThread {
                        hideProgress()
                        if (archive !== parsed) {
                            kept.forEach { it.file.delete() }
                            toast("Arsip berubah saat file disiapkan. Batch dibatalkan.")
                        } else {
                            applyAddCandidates(
                                kept, priorRejected + conversionRejected,
                                conversionChecked = true
                            )
                        }
                    }
                }
                return
            }
        }
        val rejected = priorRejected.toMutableList()
        // Hasil akhir per path tujuan (lowercase): file terakhir menang.
        data class Applied(val candidate: AddCandidate, val canonicalPath: String, val isReplace: Boolean)
        val appliedByKey = linkedMapOf<String, Applied>()

        for (candidate in candidates) {
            val error = if (forceAsIsFor(candidate.originalName) ||
                isYtdOrYdd(candidate.originalName)) null else
                validateAddition(candidate.file, candidate.originalName, candidate.targetPath)
            if (error != null) {
                rejected.add(error)
                candidate.file.delete()
                continue
            }
            val existing = parsed.entries.firstOrNull {
                it.index != 0 && it.displayPath.equals(candidate.targetPath, ignoreCase = true)
            }
            if (existing != null && existing.kind == RpfEntryKind.DIRECTORY) {
                rejected.add("${candidate.originalName} ditolak: ${candidate.targetPath} sudah ada sebagai folder.")
                candidate.file.delete()
                continue
            }
            if (stagedNewFolders.any { it.equals(candidate.targetPath, ignoreCase = true) }) {
                rejected.add("${candidate.originalName} ditolak: ${candidate.targetPath} sudah ada sebagai folder.")
                candidate.file.delete()
                continue
            }
            if (existing != null && existing.encrypted &&
                existing.kind == RpfEntryKind.RESOURCE &&
                !forceAsIsFor(candidate.originalName)
            ) {
                rejected.add("${candidate.originalName} ditolak: ${existing.displayPath} resource terenkripsi, replace belum didukung.")
                candidate.file.delete()
                continue
            }
            val canonicalPath = existing?.displayPath ?: candidate.targetPath
            val key = canonicalPath.lowercase(Locale.US)
            // File terakhir dalam batch yang sama menang.
            appliedByKey.remove(key)?.candidate?.file?.delete()
            appliedByKey[key] = Applied(candidate, canonicalPath, isReplace = existing != null)
        }

        var added = 0
        var replaced = 0
        for ((key, applied) in appliedByKey) {
            // Hormati stagedDeletions untuk path persis ini: hapus tanda
            // hapus, lalu stage sebagai replace (jika entry asli ada)
            // atau add. Jangan biarkan konflik add+delete.
            val deletionKey = stagedDeletions.firstOrNull { it.equals(applied.canonicalPath, ignoreCase = true) }
            if (deletionKey != null) stagedDeletions.remove(deletionKey)

            // Duplikat staged dari batch sebelumnya: file terakhir menang,
            // file staged lama dihapus dari cache.
            val oldAdditionKey = stagedAdditions.keys.firstOrNull { it.equals(applied.canonicalPath, ignoreCase = true) }
            val oldReplacementKey = stagedReplacements.keys.firstOrNull { it.equals(applied.canonicalPath, ignoreCase = true) }
            val wasStagedAddition = oldAdditionKey != null
            if (oldAdditionKey != null) stagedAdditions.remove(oldAdditionKey)?.delete()
            if (oldReplacementKey != null) stagedReplacements.remove(oldReplacementKey)?.delete()

            if (applied.isReplace) {
                stagedReplacements[applied.canonicalPath] = applied.candidate.file
                replaced++
            } else {
                stagedAdditions[applied.canonicalPath] = applied.candidate.file
                // Mengganti staged addition lama tetap dihitung add.
                added++
                if (wasStagedAddition) {
                    // Tetap satu file baru di status; hitungan di atas
                    // mencerminkan file yang diterapkan pada batch ini.
                }
            }
        }

        val appliedValues = appliedByKey.values.toList()
        val result = ImportResult(
            converted = appliedValues.filter { it.candidate.convertedYtd }
                .map { it.candidate.originalName },
            fullPedAsIs = appliedValues
                .filter { it.candidate.fullPedAsIs }
                .map { it.candidate.originalName },
            nativePropAsIs = appliedValues
                .filter { it.candidate.nativePropAsIs }
                .map { it.candidate.originalName },
            unknownAsIs = appliedValues
                .filter { it.candidate.unknownAsIs }
                .map { it.candidate.originalName },
            replaced = appliedValues.filter { it.isReplace }
                .map { it.candidate.originalName },
            added = appliedValues.filter { !it.isReplace }
                .map { it.candidate.originalName },
            skipped = rejected
        )
        val needAutoSave = presentImportResult(result)
        renderEntries()
        renderActions()
        refreshStatus()
        // Satu auto rebuild untuk seluruh batch; jika semua ditolak,
        // tidak ada auto rebuild.
        if (needAutoSave) maybeAutoSave()
    }


    // ---------- REPLACE / TAMBAH BANYAK FILE (v10) ----------

    private data class BatchPlanItem(
        var file: File,
        val originalName: String,
        val targetPath: String,
        val isReplace: Boolean,
        val note: String?,
        var convertedYtd: Boolean = false,
        var fullPedAsIs: Boolean = false,
        var nativePropAsIs: Boolean = false,
        var unknownAsIs: Boolean = false,
        val preview: ReplacePreview? = null,
        val needsConversion: Boolean = false,
        val extraTargetPaths: List<String> = emptyList(),
        var extraFiles: MutableList<File> = mutableListOf()
    )

    private fun launchBatchFiles() {
        if (blockedByAutoRebuild()) return
        if (archive == null) return toast("Buka arsip terlebih dahulu.")
        pendingBatchFolder = currentFolderPath
        chooseBatchFiles.launch(arrayOf("*/*"))
    }

    /**
     * Siapkan rencana batch: salin file terpilih ke cache, cocokkan nama
     * dengan entry level arsip saat ini (planBatchMatch), validasi
     * resource seperti replace/add tunggal, lalu tampilkan dialog
     * konfirmasi ringkasan sebelum apa pun diterapkan.
     */
    private fun handlePickedBatch(uris: List<Uri>, folder: String) {
        val parsed = archive ?: return toast("Buka arsip terlebih dahulu.")
        val entryInfos = parsed.entries.filter { it.index != 0 }.map { entry ->
            BatchEntryInfo(
                name = entry.name,
                displayPath = entry.displayPath,
                isDirectory = entry.kind == RpfEntryKind.DIRECTORY,
                encrypted = entry.encrypted && entry.kind == RpfEntryKind.RESOURCE,
                markedDeleted = stagedDeletions.any {
                    it.equals(entry.displayPath, ignoreCase = true)
                }
            )
        }
        val stagedAdditionPaths = stagedAdditions.keys.toList()
        val picked = uris.map { uri -> uri to cleanFileName(queryName(uri)) }
        info.text = ""
        showPrepareProgress("Menyiapkan file…", 0, picked.size)
        worker.execute {
            val plan = mutableListOf<BatchPlanItem>()
            val skipped = mutableListOf<String>()
            // Duplikat nama di antara file terpilih: yang terakhir menang.
            val lastIndexByName = mutableMapOf<String, Int>()
            picked.forEachIndexed { index, (_, name) ->
                lastIndexByName[name.lowercase(Locale.US)] = index
            }
            picked.forEachIndexed { index, (uri, originalName) ->
                showPrepareProgress(
                    "Menyiapkan file…", index + 1, picked.size, originalName
                )
                var staged: File? = null
                try {
                    if (originalName.isBlank()) {
                        skipped.add("File tanpa nama dilewati.")
                        return@forEachIndexed
                    }
                    if (lastIndexByName[originalName.lowercase(Locale.US)] != index) {
                        // v0.7.88: konversi mati -> duplikat nama
                        // terpilih tidak dihitung dilewati; yang
                        // terakhir tetap di-replace apa adanya.
                        if (!forceAsIsFor(originalName)) skipped.add(
                            "$originalName dilewati: ada file terpilih lain dengan nama sama, " +
                                "yang terakhir yang dipakai."
                        )
                        return@forEachIndexed
                    }
                    staged = copyUriToCache(uri, originalName)
                    val decision = planBatchMatch(
                        originalName, folder, entryInfos, stagedAdditionPaths,
                        forceAsIs = forceAsIsFor(originalName)
                    )
                    if (decision.action == "SKIP" || decision.targetPath == null) {
                        skipped.add(decision.reason ?: "$originalName dilewati.")
                        staged.delete()
                        return@forEachIndexed
                    }
                    val error = if (forceAsIsFor(originalName) ||
                            isYtdOrYdd(originalName)) null else
                        validateAddition(staged, originalName, decision.targetPath)
                    if (error != null) {
                        skipped.add(error)
                        staged.delete()
                        return@forEachIndexed
                    }
                    val targetEntry = if (decision.action == "REPLACE") {
                        parsed.entries.firstOrNull {
                            it.index != 0 && it.displayPath.equals(
                                decision.targetPath, ignoreCase = true
                            )
                        }
                    } else null
                    val preview = previewFor(
                        staged, originalName, decision.targetPath, targetEntry
                    )
                    // v0.7.8: konversi batch DITUNDA sampai setelah
                    // dialog pratinjau, agar saklar konversi di dialog
                    // menentukan hasil akhir (dinyalakan di dialog =
                    // file yang dilanjutkan benar-benar dikonversi).
                    plan.add(
                        BatchPlanItem(
                            file = staged,
                            originalName = originalName,
                            targetPath = decision.targetPath,
                            isReplace = decision.action == "REPLACE",
                            note = decision.reason,
                            preview = preview,
                            needsConversion = preview.needsConversion,
                            extraTargetPaths = decision.targetPaths.drop(1)
                        )
                    )
                } catch (e: Throwable) {
                    staged?.delete()
                    skipped.add("$originalName dilewati: ${e.message ?: e.javaClass.simpleName}")
                }
            }
            runOnUiThread {
                hideProgress()
                if (archive !== parsed) {
                    plan.forEach { it.file.delete() }
                    toast("Arsip berubah saat file disiapkan. Batch dibatalkan.")
                    return@runOnUiThread
                }
                showBatchConfirmDialog(parsed, plan, skipped)
            }
        }
    }

    private fun showBatchConfirmDialog(
        parsed: Rpf7Archive,
        plan: List<BatchPlanItem>,
        skipped: List<String>
    ) {
        val replaces = plan.filter { it.isReplace }
        val additions = plan.filter { !it.isReplace }
        fun lines(items: List<String>, max: Int = 12): String {
            if (items.isEmpty()) return "  (tidak ada)"
            val shown = items.take(max).joinToString("\n") { "  • $it" }
            return if (items.size > max) {
                shown + "\n  …dan ${items.size - max} lainnya"
            } else shown
        }
        val needsCount = plan.count { it.needsConversion }
        fun messageFor(): String = buildString {
            append(
                "$needsCount file harus dikonversi, " +
                    "${plan.size - needsCount} tidak perlu\n"
            )
            append(
                "Replace ${replaces.size} file, tambah baru " +
                    "${additions.size} file, dilewati ${skipped.size} file."
            )
            for (item in plan) {
                append(
                    "\n\n" + (item.preview?.text(
                        pcConvertEnabled, yddConvertEnabled
                    ) ?: item.originalName)
                )
            }
            if (skipped.isNotEmpty()) {
                append("\n\nDilewati:\n")
                append(lines(skipped))
            }
        }
        val body = TrTextView(this).apply {
            text = messageFor()
            textSize = 14f
            setTextColor(Theme.c(242, 243, 247))
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val builder = darkAlertBuilder()
            .setTitle("Pratinjau batch file")
            .setOnCancelListener { plan.forEach { it.file.delete() } }
        if (plan.isEmpty()) {
            builder.setView(ScrollView(this).apply { addView(body) })
            builder.setPositiveButton("TUTUP", null)
            info.text = ""
        } else {
            builder.setView(previewDialogView(
                body, 340,
                showYtdSwitch = plan.any {
                    it.preview?.kind == PreviewKind.YTD
                },
                showYddSwitch = plan.any {
                    it.preview?.kind == PreviewKind.YDD
                }
            ) {
                body.text = messageFor()
            })
            builder.setNegativeButton("BATAL") { _, _ ->
                plan.forEach { it.file.delete() }
                info.text = ""
                refreshStatus()
                renderActions()
            }
            builder.setPositiveButton("LANJUT REPLACE") { _, _ ->
                if (blockedByAutoRebuild() || archive !== parsed) {
                    plan.forEach { it.file.delete() }
                    toast("Batch dibatalkan.")
                } else {
                    convertBatchThenApply(parsed, plan, skipped)
                }
            }
        }
        builder.create().showDark()
    }

    /**
     * v0.7.8: konversi .ytd batch dijalankan SETELAH dialog
     * pratinjau disetujui, memakai keadaan saklar konversi saat itu
     * (termasuk bila baru dinyalakan/dimatikan di dialog). File yang
     * gagal dikonversi dilewati dengan alasan, seperti sebelumnya.
     */
    private fun convertBatchThenApply(
        parsed: Rpf7Archive,
        plan: List<BatchPlanItem>,
        skipped: List<String>
    ) {
        showPrepareProgress("Mengonversi file…", 0, plan.size)
        worker.execute {
            val finalPlan = mutableListOf<BatchPlanItem>()
            val finalSkipped = skipped.toMutableList()
            plan.forEachIndexed { index, item ->
                showPrepareProgress(
                    "Mengonversi file…", index + 1, plan.size, item.originalName
                )
                try {
                    val targetEntry = if (item.isReplace) {
                        parsed.entries.firstOrNull {
                            it.index != 0 && it.displayPath.equals(
                                item.targetPath, ignoreCase = true
                            )
                        }
                    } else null
                    val converted = convertYtdIfNeeded(item.file, targetEntry)
                    item.file = converted.file
                    item.convertedYtd = converted.converted
                    item.fullPedAsIs = converted.fullPedAsIs
                    item.nativePropAsIs = converted.nativePropAsIs
                    item.unknownAsIs = converted.unknownAsIs
                    // v0.7.88: salinan terpisah untuk tiap
                    // tempat tambahan yang ikut di-replace.
                    item.extraFiles = item.extraTargetPaths.map { _ ->
                        val copy = File(
                            cacheDir,
                            "staged_${System.nanoTime()}_" +
                                item.file.name
                        )
                        item.file.copyTo(copy, overwrite = true)
                        copy
                    }.toMutableList()
                    finalPlan.add(item)
                } catch (e: Throwable) {
                    if (forceAsIsFor(item.originalName) &&
                        item.file.isFile
                    ) {
                        // Konversi mati: kegagalan apa pun tidak
                        // boleh membuat file terlewati.
                        item.extraFiles = item.extraTargetPaths.map { _ ->
                            val copy = File(
                                cacheDir,
                                "staged_${System.nanoTime()}_" +
                                    item.file.name
                            )
                            item.file.copyTo(copy, overwrite = true)
                            copy
                        }.toMutableList()
                        finalPlan.add(item)
                    } else {
                        item.file.delete()
                        item.extraFiles.forEach { it.delete() }
                        finalSkipped.add(
                            "${item.originalName} dilewati: " +
                                (e.message ?: e.javaClass.simpleName)
                        )
                    }
                }
            }
            runOnUiThread {
                hideProgress()
                if (archive !== parsed || autoRebuildRunning) {
                    finalPlan.forEach { it.file.delete() }
                    toast("Batch dibatalkan.")
                    return@runOnUiThread
                }
                applyBatchPlan(finalPlan, finalSkipped)
            }
        }
    }

    /**
     * Terapkan seluruh rencana batch sekaligus ke staged changes level
     * saat ini, lalu SATU kali auto rebuild (bila aktif) untuk semua file.
     */
    private fun applyBatchPlan(plan: List<BatchPlanItem>, skipped: List<String>) {
        val replacedNames = mutableListOf<String>()
        val addedNames = mutableListOf<String>()
        val convertedNames = mutableListOf<String>()
        val fullPedNames = mutableListOf<String>()
        val nativePropNames = mutableListOf<String>()
        val unknownNames = mutableListOf<String>()
        val finalSkipped = skipped.toMutableList()
        for (item in plan) {
            val targets = listOf(item.targetPath to item.file) +
                item.extraTargetPaths.zip(item.extraFiles)
            var appliedCount = 0
            for ((targetPath, targetFile) in targets) {
                // Nama file tidak boleh bentrok dengan folder baru staged.
                if (stagedNewFolders.any {
                        it.equals(targetPath, ignoreCase = true)
                    }
                ) {
                    targetFile.delete()
                    if (!forceAsIsFor(item.originalName)) finalSkipped.add(
                        "${item.originalName} dilewati: nama sama dengan folder baru."
                    )
                    continue
                }
                val deletionKey = stagedDeletions.firstOrNull {
                    it.equals(targetPath, ignoreCase = true)
                }
                if (deletionKey != null) stagedDeletions.remove(deletionKey)
                val oldAdditionKey = stagedAdditions.keys.firstOrNull {
                    it.equals(targetPath, ignoreCase = true)
                }
                val oldReplacementKey = stagedReplacements.keys.firstOrNull {
                    it.equals(targetPath, ignoreCase = true)
                }
                if (oldAdditionKey != null) {
                    stagedAdditions.remove(oldAdditionKey)?.delete()
                }
                if (oldReplacementKey != null) {
                    stagedReplacements.remove(oldReplacementKey)?.delete()
                }
                if (item.isReplace) {
                    stagedReplacements[targetPath] = targetFile
                } else {
                    stagedAdditions[targetPath] = targetFile
                }
                appliedCount++
            }
            if (appliedCount > 0) {
                val label = if (appliedCount > 1)
                    "${item.originalName} (${appliedCount} tempat)"
                else item.originalName
                if (item.isReplace) replacedNames.add(label)
                else addedNames.add(label)
            }
            if (item.convertedYtd) convertedNames.add(item.originalName)
            if (item.fullPedAsIs) fullPedNames.add(item.originalName)
            if (item.nativePropAsIs) {
                nativePropNames.add(item.originalName)
            }
            if (item.unknownAsIs) {
                unknownNames.add(item.originalName)
            }
        }
        val needAutoSave = presentImportResult(
            ImportResult(
                converted = convertedNames,
                replaced = replacedNames,
                added = addedNames,
                skipped = finalSkipped,
                fullPedAsIs = fullPedNames,
                nativePropAsIs = nativePropNames,
                unknownAsIs = unknownNames
            )
        )
        renderEntries()
        renderActions()
        refreshStatus()
        if (needAutoSave) maybeAutoSave()
    }

    // ---------- TAMBAH FOLDER DARI PENYIMPANAN ----------
    // Pilih satu folder dari penyimpanan (mis. folder mod di dlcpacks
    // yang berisi dlc.rpf), seluruh file + subfoldernya dimasukkan ke
    // folder RPF yang sedang dibuka dengan struktur dipertahankan.
    // Nama folder terpilih menjadi folder tujuan di dalam RPF.

    private data class FolderImportItem(
        val file: File,
        val originalName: String,
        val targetPath: String,
        val isReplace: Boolean,
        val convertedYtd: Boolean = false,
        val fullPedAsIs: Boolean = false,
        val nativePropAsIs: Boolean = false,
        val unknownAsIs: Boolean = false
    )

    private data class FolderImportPlan(
        val rootName: String,
        val destRoot: String,
        // Folder tujuan yang belum ada di arsip (perlu dibuat, boleh kosong).
        val foldersToCreate: List<String>,
        val folderCount: Int,
        val items: List<FolderImportItem>,
        val skipped: List<String>,
        val totalBytes: Long
    )

    private fun launchImportFolder() {
        if (blockedByAutoRebuild()) return
        if (archive == null) return toast("Buka arsip terlebih dahulu.")
        pendingImportFolder = currentFolderPath
        chooseFolderTree.launch(null)
    }

    private fun handlePickedFolderTree(treeUri: Uri, destFolder: String) {
        val parsed = archive ?: return toast("Buka arsip terlebih dahulu.")
        val existingByPath = parsed.entries.filter { it.index != 0 }
            .associateBy { it.displayPath.lowercase(Locale.US) }
        val stagedAdditionKeys = stagedAdditions.keys
            .map { it.lowercase(Locale.US) }.toSet()
        val stagedFolderKeys = stagedNewFolders
            .map { it.lowercase(Locale.US) }.toSet()
        info.text = ""
        showPrepareProgress("Menyiapkan folder dari penyimpanan…", 0, 0)
        worker.execute {
            val maxFiles = 2000
            val maxBytes = 2_147_483_648L // 2 GiB total per impor folder
            val maxDepth = 32
            val itemsByKey = linkedMapOf<String, FolderImportItem>()
            val foldersToCreate = linkedSetOf<String>()
            val skipped = mutableListOf<String>()
            var folderCount = 0
            var fileCount = 0
            var totalBytes = 0L
            var rootName = ""
            var destRoot = ""
            var failure: String? = null
            try {
                val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val rootDocUri = DocumentsContract
                    .buildDocumentUriUsingTree(treeUri, rootDocId)
                var rootRawName = ""
                contentResolver.query(
                    rootDocUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null, null, null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) rootRawName = cursor.getString(0) ?: ""
                }
                rootName = cleanFileName(rootRawName)
                if (rootName.isBlank()) {
                    failure = "Nama folder yang dipilih tidak valid."
                } else {
                    destRoot = automaticAddPath(destFolder, rootName)
                    val existingRoot = existingByPath[destRoot.lowercase(Locale.US)]
                    if ((existingRoot != null &&
                            existingRoot.kind != RpfEntryKind.DIRECTORY) ||
                        destRoot.lowercase(Locale.US) in stagedAdditionKeys
                    ) {
                        failure = "$destRoot sudah ada sebagai file, " +
                            "folder tidak dapat ditambahkan di situ."
                    }
                }
                if (failure == null) {
                    // DFS iteratif: (documentId, path tujuan, kedalaman).
                    val stack = ArrayDeque<Triple<String, String, Int>>()
                    stack.addLast(Triple(rootDocId, destRoot, 0))
                    while (stack.isNotEmpty() && failure == null) {
                        val (docId, targetPath, depth) = stack.removeLast()
                        folderCount++
                        val existingDir = existingByPath[targetPath.lowercase(Locale.US)]
                        val canonicalTarget = existingDir?.displayPath ?: targetPath
                        if (existingDir == null &&
                            targetPath.lowercase(Locale.US) !in stagedFolderKeys
                        ) {
                            foldersToCreate.add(targetPath)
                        }
                        val childrenUri = DocumentsContract
                            .buildChildDocumentsUriUsingTree(treeUri, docId)
                        data class Child(
                            val id: String, val name: String,
                            val mime: String, val size: Long
                        )
                        val children = mutableListOf<Child>()
                        contentResolver.query(
                            childrenUri,
                            arrayOf(
                                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                                DocumentsContract.Document.COLUMN_MIME_TYPE,
                                DocumentsContract.Document.COLUMN_SIZE
                            ),
                            null, null, null
                        )?.use { cursor ->
                            while (cursor.moveToNext()) {
                                children.add(
                                    Child(
                                        id = cursor.getString(0) ?: continue,
                                        name = cursor.getString(1) ?: "",
                                        mime = cursor.getString(2) ?: "",
                                        size = if (cursor.isNull(3)) -1L
                                            else cursor.getLong(3)
                                    )
                                )
                            }
                        } ?: throw IllegalStateException(
                            "isi folder $canonicalTarget tidak dapat dibaca"
                        )
                        // Urut nama agar hasil deterministik; folder diproses
                        // setelah file di level ini (stack LIFO dibalik).
                        val sorted = children.sortedBy {
                            it.name.lowercase(Locale.US)
                        }
                        for (child in sorted.reversed()) {
                            if (failure != null) break
                            val name = cleanFileName(child.name)
                            if (name.isBlank()) {
                                skipped.add("File tanpa nama dilewati.")
                                continue
                            }
                            val childTarget = "$canonicalTarget/$name"
                            val childKey = childTarget.lowercase(Locale.US)
                            if (child.mime ==
                                DocumentsContract.Document.MIME_TYPE_DIR
                            ) {
                                if (depth + 1 > maxDepth) {
                                    skipped.add(
                                        "Struktur folder terlalu dalam " +
                                            "(lebih dari $maxDepth tingkat): $childTarget"
                                    )
                                    continue
                                }
                                val clash = existingByPath[childKey]
                                if ((clash != null &&
                                        clash.kind != RpfEntryKind.DIRECTORY) ||
                                    childKey in stagedAdditionKeys
                                ) {
                                    skipped.add(
                                        "$childTarget sudah ada sebagai file di dalam RPF."
                                    )
                                    continue
                                }
                                stack.addLast(Triple(child.id, childTarget, depth + 1))
                            } else {
                                fileCount++
                                if (fileCount > maxFiles) {
                                    failure = "Folder terlalu besar untuk " +
                                        "ditambahkan sekaligus: lebih dari " +
                                        "$maxFiles file. Batasnya $maxFiles " +
                                        "file dan total ${formatSize(maxBytes)}. " +
                                        "Tambahkan subfoldernya satu per satu."
                                    break
                                }
                                val existing = existingByPath[childKey]
                                if ((existing != null &&
                                        existing.kind == RpfEntryKind.DIRECTORY) ||
                                    childKey in stagedFolderKeys
                                ) {
                                    skipped.add(
                                        "$name dilewati: $childTarget bentrok " +
                                            "dengan folder di dalam RPF."
                                    )
                                    continue
                                }
                                if (existing != null && existing.encrypted && existing.kind == RpfEntryKind.RESOURCE) {
                                    skipped.add(
                                        "$name dilewati: ${existing.displayPath} " +
                                            "resource terenkripsi, replace belum didukung."
                                    )
                                    continue
                                }
                                showPrepareProgress(
                                    "Menyiapkan file…", fileCount, 0, name
                                )
                                var staged: File? = null
                                try {
                                    val childUri = DocumentsContract
                                        .buildDocumentUriUsingTree(treeUri, child.id)
                                    staged = copyUriToCache(childUri, name)
                                    totalBytes += staged.length()
                                    if (totalBytes > maxBytes) {
                                        failure = "Folder terlalu besar untuk " +
                                            "ditambahkan sekaligus: total " +
                                            "${formatSize(totalBytes)}. Batasnya " +
                                            "$maxFiles file dan total " +
                                            "${formatSize(maxBytes)}. Tambahkan " +
                                            "subfoldernya satu per satu."
                                        staged.delete()
                                        break
                                    }
                                    val error = if (isYtdOrYdd(name)) null
                                        else validateAddition(
                                            staged, name, childTarget
                                        )
                                    if (error != null) {
                                        skipped.add(error)
                                        staged.delete()
                                        continue
                                    }
                                    val canonical = existing?.displayPath
                                        ?: childTarget
                                    showPrepareProgress(
                                        "Mengonversi file…", fileCount, 0, name
                                    )
                                    // v0.6.8: konversi .ytd PC->Android.
                                    val converted = convertYtdIfNeeded(
                                        staged, existing
                                    )
                                    val key = canonical.lowercase(Locale.US)
                                    val old = itemsByKey.remove(key)
                                    if (old != null) {
                                        old.file.delete()
                                        skipped.add(
                                            "$name dilewati: duplikat di dalam " +
                                                "folder yang dipilih, yang " +
                                                "terakhir yang dipakai."
                                        )
                                    }
                                    itemsByKey[key] = FolderImportItem(
                                        file = converted.file,
                                        originalName = name,
                                        targetPath = canonical,
                                        isReplace = existing != null,
                                        convertedYtd = converted.converted,
                                        fullPedAsIs = converted.fullPedAsIs,
                                        nativePropAsIs =
                                            converted.nativePropAsIs,
                                        unknownAsIs =
                                            converted.unknownAsIs
                                    )
                                } catch (e: Throwable) {
                                    staged?.delete()
                                    skipped.add(
                                        "$name dilewati: " +
                                            (e.message ?: e.javaClass.simpleName)
                                    )
                                }
                            }
                        }
                    }
                }
            } catch (e: Throwable) {
                failure = "Folder yang dipilih tidak dapat dibaca: " +
                    (e.message ?: e.javaClass.simpleName)
            }
            val plan = FolderImportPlan(
                rootName = rootName,
                destRoot = destRoot,
                foldersToCreate = foldersToCreate.toList(),
                folderCount = folderCount,
                items = itemsByKey.values.toList(),
                skipped = skipped,
                totalBytes = totalBytes
            )
            runOnUiThread {
                hideProgress()
                when {
                    failure != null -> {
                        plan.items.forEach { it.file.delete() }
                        info.text = failure
                        toast(failure)
                        refreshStatus()
                        renderActions()
                    }
                    archive !== parsed -> {
                        plan.items.forEach { it.file.delete() }
                        toast("Arsip berubah saat file disiapkan. Batch dibatalkan.")
                    }
                    else -> showFolderImportConfirmDialog(parsed, plan)
                }
            }
        }
    }

    private fun showFolderImportConfirmDialog(
        parsed: Rpf7Archive,
        plan: FolderImportPlan
    ) {
        val replaces = plan.items.count { it.isReplace }
        val additions = plan.items.size - replaces
        fun lines(items: List<String>, max: Int = 12): String {
            if (items.isEmpty()) return "  (tidak ada)"
            val shown = items.take(max).joinToString("\n") { "  • $it" }
            return if (items.size > max) {
                shown + "\n  …dan ${items.size - max} lainnya"
            } else shown
        }
        val message = buildString {
            append("Folder dipilih: ${plan.rootName}\n")
            append("Tujuan di RPF: ${plan.destRoot}\n")
            append(
                "Isi folder: ${plan.folderCount} folder, " +
                    "${plan.items.size} file, total ${formatSize(plan.totalBytes)}\n"
            )
            append(
                "Replace $replaces file, tambah baru $additions file, " +
                    "dilewati ${plan.skipped.size} item."
            )
            val convertedCount = plan.items.count { it.convertedYtd }
            if (convertedCount > 0) {
                append("\n" + convertedNote(convertedCount).trim())
            }
            if (plan.skipped.isNotEmpty()) {
                append("\n\nDilewati ${plan.skipped.size} file:\n")
                append(lines(plan.skipped))
            }
            append(
                if (autoRebuildEnabled) {
                    "\n\nTekan TERAPKAN: seluruh folder disimpan dengan " +
                        "SATU kali auto rebuild."
                } else {
                    "\n\nTekan TERAPKAN: seluruh folder disiapkan " +
                        "(DIUBAH/BARU), lalu tekan " + saveLabel() + "."
                }
            )
        }
        val body = TrTextView(this).apply {
            text = message
            textSize = 14f
            setTextColor(Theme.c(242, 243, 247))
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val builder = darkAlertBuilder()
            .setTitle("Konfirmasi tambah folder")
            .setView(ScrollView(this).apply { addView(body) })
            .setOnCancelListener { plan.items.forEach { it.file.delete() } }
        if (plan.items.isEmpty() && plan.foldersToCreate.isEmpty()) {
            builder.setPositiveButton("TUTUP") { _, _ ->
                plan.items.forEach { it.file.delete() }
            }
            info.text = ""
        } else {
            builder.setNegativeButton("BATAL") { _, _ ->
                plan.items.forEach { it.file.delete() }
                info.text = ""
                refreshStatus()
                renderActions()
            }
            builder.setPositiveButton("TERAPKAN") { _, _ ->
                if (blockedByAutoRebuild() || archive !== parsed) {
                    plan.items.forEach { it.file.delete() }
                    toast("Tambah folder dibatalkan.")
                } else {
                    applyFolderImportPlan(plan)
                }
            }
        }
        builder.create().showDark()
    }

    /**
     * Terapkan impor folder sekaligus: folder baru (termasuk yang kosong)
     * masuk stagedNewFolders, file masuk stagedAdditions/
     * stagedReplacements, lalu SATU kali auto rebuild bila aktif.
     */
    private fun applyFolderImportPlan(plan: FolderImportPlan) {
        // Impor membatalkan tanda hapus pada folder tujuan, folder/file
        // di dalamnya, dan leluhurnya yang ikut dipakai lagi.
        val touched = plan.foldersToCreate + plan.items.map { it.targetPath } +
            listOf(plan.destRoot)
        val deletionsToCancel = stagedDeletions.filter { deletion ->
            touched.any { path ->
                path.equals(deletion, ignoreCase = true) ||
                    path.startsWith("$deletion/", ignoreCase = true)
            }
        }
        stagedDeletions.removeAll(deletionsToCancel.toSet())

        val foldersCreatedNames = mutableListOf<String>()
        for (folder in plan.foldersToCreate) {
            if (stagedNewFolders.none { it.equals(folder, ignoreCase = true) }) {
                stagedNewFolders.add(folder)
                foldersCreatedNames.add(folder)
            }
        }
        val replacedNames = mutableListOf<String>()
        val addedNames = mutableListOf<String>()
        val convertedNames = mutableListOf<String>()
        val fullPedNames = mutableListOf<String>()
        val nativePropNames = mutableListOf<String>()
        val unknownNames = mutableListOf<String>()
        val finalSkipped = plan.skipped.toMutableList()
        for (item in plan.items) {
            if (stagedNewFolders.any { it.equals(item.targetPath, ignoreCase = true) }) {
                item.file.delete()
                finalSkipped.add(
                    "${item.targetPath} dilewati: nama sama dengan folder baru."
                )
                continue
            }
            val oldAdditionKey = stagedAdditions.keys.firstOrNull {
                it.equals(item.targetPath, ignoreCase = true)
            }
            val oldReplacementKey = stagedReplacements.keys.firstOrNull {
                it.equals(item.targetPath, ignoreCase = true)
            }
            if (oldAdditionKey != null) stagedAdditions.remove(oldAdditionKey)?.delete()
            if (oldReplacementKey != null) {
                stagedReplacements.remove(oldReplacementKey)?.delete()
            }
            if (item.isReplace) {
                stagedReplacements[item.targetPath] = item.file
                replacedNames.add(item.targetPath)
            } else {
                stagedAdditions[item.targetPath] = item.file
                addedNames.add(item.targetPath)
            }
            if (item.convertedYtd) convertedNames.add(item.targetPath)
            if (item.fullPedAsIs) fullPedNames.add(item.targetPath)
            if (item.nativePropAsIs) {
                nativePropNames.add(item.targetPath)
            }
            if (item.unknownAsIs) {
                unknownNames.add(item.targetPath)
            }
        }
        val needAutoSave = presentImportResult(
            ImportResult(
                converted = convertedNames,
                replaced = replacedNames,
                added = addedNames,
                skipped = finalSkipped,
                foldersCreated = foldersCreatedNames,
                fullPedAsIs = fullPedNames,
                nativePropAsIs = nativePropNames,
                unknownAsIs = unknownNames
            )
        )
        renderEntries()
        renderActions()
        refreshStatus()
        if (needAutoSave) maybeAutoSave()
    }

    private fun inspect(uri: Uri) {
        autoConsentGiven = false
        clearSearch()
        entriesContainer.removeAllViews()
        archive = null
        currentArchiveFile = null
        currentParentEntryPath = null
        archiveStack.clear()
        renderActions()
        info.text = "Membaca metadata arsip…"
        val name = queryName(uri)
        fileName.text = name
        visibleEntryLimit = 200
        val reportedLength = querySize(uri)
        worker.execute {
            try {
                // Arsip lama sudah dilepas di openFile; bersihkan sisa
                // temp sesi/arsip sebelumnya sebelum membaca arsip baru.
                // Satu pemulihan terbaru <24 jam tetap dipertahankan.
                cleanupStaleCache(emptySet(), keepNewestRecovery = true)
                val pfd = contentResolver.openFileDescriptor(uri, "r")
                    ?: throw IllegalStateException("Tidak dapat membuka file.")
                // Jangan percaya ukuran dari SAF (OpenableColumns.SIZE) saja:
                // beberapa provider mengembalikan -1 / ukuran terpotong untuk file besar.
                // Ukuran sebenarnya diambil dari fstat() descriptor, tanpa batas 400MB.
                val trueLength = try {
                    Os.fstat(pfd.fileDescriptor).st_size
                } catch (_: Exception) { -1L }
                val length = when {
                    trueLength > 0L -> trueLength
                    reportedLength > 0L -> reportedLength
                    else -> throw IllegalStateException("Ukuran file tidak dapat dibaca (SAF mengembalikan -1). Coba pindahkan file ke penyimpanan internal lalu buka lagi.")
                }
                val parsed = pfd.use { Rpf7Archive.parse(it, length) }
                runOnUiThread {
                    archive = parsed
                    info.text = ""
                    renderEntries()
                    renderActions()
                    refreshStatus()
                }
            } catch (e: Throwable) {
                runOnUiThread { info.text = describeError("Tidak dapat membuka arsip", e) }
            }
        }
    }

    private data class EntryRow(
        val entry: Rpf7Entry?,
        val stagedPath: String?,
        val stagedFolder: Boolean = false
    )

    private fun entryTypeLabel(name: String, kind: RpfEntryKind): String {
        if (kind == RpfEntryKind.DIRECTORY) return "Folder"
        return when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
            "rpf" -> "RPF Archive"
            "ydd" -> "YDD Model"
            "ytd" -> "YTD Texture"
            "ymt" -> "YMT Metadata"
            "yft" -> "YFT Fragment"
            "xml" -> "XML"
            "meta" -> "Meta XML"
            else -> if (kind == RpfEntryKind.RESOURCE) "Resource" else "File"
        }
    }

    private fun entryIcon(name: String, kind: RpfEntryKind): Pair<String, Int> {
        if (kind == RpfEntryKind.DIRECTORY) {
            return "▣" to Color.rgb(202, 138, 4)
        }
        return when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
            "rpf" -> "▣" to Color.rgb(0, 150, 165)
            "ydd" -> "⬡" to Color.rgb(99, 102, 241)
            "ytd" -> "▦" to Color.rgb(219, 39, 119)
            "ymt" -> "⬢" to Color.rgb(147, 51, 234)
            "yft" -> "▲" to Color.rgb(225, 29, 72)
            "xml", "meta" -> "</>" to Color.rgb(22, 163, 74)
            else -> "●" to Color.rgb(71, 85, 105)
        }
    }

    private fun statusChip(label: String, bg: Int, fg: Int) = TrTextView(this).apply {
        text = label
        textSize = 9.5f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(fg)
        gravity = Gravity.CENTER
        background = roundedBg(bg, 999)
        setPadding(dp(7), dp(3), dp(7), dp(3))
        contentDescription = "Status " + label.lowercase(Locale.US)
    }

    private fun emptyState(icon: String, title: String, hint: String) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = glassBg(false, 20)
            setPadding(dp(18), dp(16), dp(18), dp(16))
        }
        card.addView(TextView(this).apply {
            text = icon; textSize = 24f; gravity = Gravity.CENTER
            setTextColor(Color.rgb(0, 200, 215))
        })
        card.addView(TrTextView(this).apply {
            text = title; textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text()); gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, dp(3))
        })
        card.addView(TrTextView(this).apply {
            text = hint; textSize = 12.5f
            setTextColor(Theme.c(139, 148, 167))
            gravity = Gravity.CENTER
        })
        entriesContainer.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })
    }

    private fun refreshFilterButton() {
        if (!::filterButton.isInitialized) return
        val label = clothingFilter.label(Lang.en)
        filterButton.text = "⧉\nFilter"
        filterButton.contentDescription =
            Lang.tr("Filter jenis file") + ": " + label
    }

    /** Baris file di folder yang sedang dibuka (tanpa filter/cari). */
    private fun currentFolderRows(parsed: Rpf7Archive): List<EntryRow> {
        val allInFolder = parsed.entries
            .filter { it.index != 0 }
            .filter { entry ->
                entry.displayPath.trim('/').substringBeforeLast('/', "") ==
                    currentFolderPath
            }
        val stagedHere = stagedAdditions.keys
            .filter { it.substringBeforeLast('/', "") == currentFolderPath }
            .sorted()
        val stagedFoldersHere = stagedNewFolders
            .filter { it.substringBeforeLast('/', "") == currentFolderPath }
            .sorted()
        return allInFolder.map { EntryRow(it, null) } +
            stagedFoldersHere.map { EntryRow(null, it, stagedFolder = true) } +
            stagedHere.map { EntryRow(null, it) }
    }

    private fun rowName(row: EntryRow): String =
        row.entry?.name ?: row.stagedPath!!.substringAfterLast('/')

    private fun rowIsDirectory(row: EntryRow): Boolean =
        row.stagedFolder || row.entry?.kind == RpfEntryKind.DIRECTORY

    /**
     * Pilihan jenis file pakaian dan sebagainya. Memilih satu
     * jenis hanya menampilkan file jenis itu di folder yang sedang
     * dibuka; Semua jenis menampilkan semua lagi. Pencarian nama
     * file tetap berjalan bersamaan dengan pilihan ini.
     */
    private fun showClothingFilterDialog() {
        val parsed = archive
        val rows = if (parsed == null) emptyList() else currentFolderRows(parsed)
        val filters = ClothingFilter.values()
        val labels = filters.map { filter ->
            val count = rows.count { row ->
                filter.matches(rowName(row), rowIsDirectory(row))
            }
            filter.label(Lang.en) + " ($count)"
        }.toTypedArray()
        // Jangan gabungkan setMessage dengan setSingleChoiceItems:
        // AlertDialog Android hanya menampilkan salah satunya (pesan
        // menang, daftar pilihan disembunyikan), sehingga dialog
        // tampil tanpa pilihan sama sekali. Daftar dibuat sebagai
        // tampilan khusus yang bisa di-scroll, penjelasan di atasnya,
        // dan tombol Batal tetap terlihat di bawah dialog.
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        container.addView(TrTextView(this).apply {
            text = "Pilih jenis file yang ditampilkan di folder ini. " +
                "Pencarian nama file tetap berjalan bersamaan."
            textSize = 14f
            setTextColor(Theme.c(203, 213, 225))
            setPadding(0, 0, 0, dp(10))
        })
        val optionsList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        lateinit var dialog: AlertDialog
        filters.forEachIndexed { index, filter ->
            val selected = filter == clothingFilter
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(52)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = roundedBg(
                    if (selected) Theme.c(124, 58, 237)
                    else Theme.c(35, 39, 51), 14
                )
                isClickable = true
                isFocusable = true
                contentDescription = labels[index]
                setOnClickListener {
                    clothingFilter = filter
                    visibleEntryLimit = 200
                    refreshFilterButton()
                    renderEntries()
                    dialog.dismiss()
                }
            }
            row.addView(TextView(this).apply {
                text = if (selected) "◉" else "○"
                textSize = 18f
                setTextColor(
                    if (selected) Theme.onAccent() else Theme.c(167, 139, 250)
                )
                setPadding(0, 0, dp(10), 0)
            })
            row.addView(TextView(this).apply {
                text = labels[index]
                textSize = 15f
                if (selected) typeface = Typeface.DEFAULT_BOLD
                setTextColor(
                    if (selected) Color.WHITE else Theme.text()
                )
                maxLines = 2
            }, LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            ))
            optionsList.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) })
        }
        val optionsScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            addView(optionsList)
        }
        // Tinggi daftar dibatasi supaya tombol Batal selalu terlihat;
        // sisanya di-scroll.
        val maxListHeight = minOf(
            dp(460),
            (resources.displayMetrics.heightPixels * 0.55f).toInt()
        )
        container.addView(optionsScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, maxListHeight
        ))
        dialog = darkAlertBuilder()
            .setTitle("Filter jenis file")
            .setView(container)
            .setNegativeButton("← Batal", null)
            .create()
        dialog.showDark()
    }

    private fun renderEntries() {
        if (::editor3dList.isInitialized) refreshEditor3dList()
        entriesContainer.removeAllViews()
        renderBreadcrumb()
        val parsed = archive
        if (parsed == null) {
            if (::fileCountChip.isInitialized) {
                fileCountChip.text =
                    if (Lang.en) "📁 0 files" else "📁 0 file"
            }
            updateStorageCard(0L, 0)
            emptyState(
                "⬣", "Belum ada arsip dibuka",
                "Tekan Buka RPF di bawah untuk memilih file .rpf.\n" +
                    "RPF7 Legacy NONE/OPEN, tanpa batas ukuran file."
            )
            return
        }
        // Tanpa batas ukuran file: metadata di-parse penuh secara
        // streaming, tapi UI hanya me-render 200 kartu pertama per
        // folder (kartu lebih berat dari TextView lama). Arsip besar
        // >400MB dengan ribuan entry tetap ringan dibuka.
        val allRows = currentFolderRows(parsed)
        // Filter jenis dan pencarian nama berjalan bersamaan:
        // tampil yang cocok dengan keduanya.
        val filtered = allRows.filter { row ->
            val name = rowName(row)
            clothingFilter.matches(name, rowIsDirectory(row)) &&
                (searchQuery.isEmpty() ||
                    name.contains(searchQuery, ignoreCase = true))
        }
        if (filtered.isEmpty()) {
            if (::fileCountChip.isInitialized) {
                fileCountChip.text =
                    if (Lang.en) "📁 0 files" else "📁 0 file"
            }
            updateStorageCard(0L, 0)
            if (clothingFilter != ClothingFilter.ALL) {
                emptyState(
                    "⌕", "Tidak ada hasil",
                    if (Lang.en) {
                        "No " + clothingFilter.label(true) +
                            " files in this folder" +
                            (if (searchQuery.isNotEmpty()) {
                                " matching \u201C" + searchQuery + "\u201D"
                            } else "") +
                            ". Choose All types to show everything."
                    } else {
                        "Tidak ada file " + clothingFilter.label(false) +
                            " di folder ini" +
                            (if (searchQuery.isNotEmpty()) {
                                " yang cocok dengan \u201C" + searchQuery + "\u201D"
                            } else "") +
                            ". Pilih Semua jenis untuk menampilkan semua."
                    }
                )
            } else if (searchQuery.isNotEmpty()) {
                emptyState(
                    "⌕", "Tidak ada hasil",
                    "Tidak ada file yang cocok dengan \u201C" + searchQuery +
                        "\u201D di folder ini. Coba kata kunci lain."
                )
            } else {
                emptyState(
                    "▣", "Folder kosong",
                    "Belum ada file di folder ini.\nTekan Tambah file atau Tambah folder untuk mengisi folder ini."
                )
            }
            return
        }
        if (::fileCountChip.isInitialized) {
            fileCountChip.text = if (Lang.en) {
                "📁 ${filtered.size} files"
            } else {
                "📁 ${filtered.size} file"
            }
        }
        updateStorageCard(
            filtered.sumOf { row ->
                val e = row.entry
                when {
                    e != null && e.kind == RpfEntryKind.RESOURCE ->
                        e.storedSize
                    e != null -> if (e.uncompressedSize > 0L)
                        e.uncompressedSize else e.storedSize
                    row.stagedPath != null ->
                        stagedAdditions[row.stagedPath]?.length() ?: 0L
                    else -> 0L
                }
            },
            filtered.size
        )
        val shown = filtered.take(visibleEntryLimit)
        shown.forEach { row -> entriesContainer.addView(makeEntryCard(row, parsed)) }
        if (filtered.size > shown.size) {
            val remaining = filtered.size - shown.size
            val more = makeButton(
                "Tampilkan lagi (sisa $remaining dari ${filtered.size})", accent = false
            ) {
                if (blockedByAutoRebuild()) return@makeButton
                visibleEntryLimit += 200
                renderEntries()
            }
            entriesContainer.addView(more, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54)
            ).apply { topMargin = dp(10); bottomMargin = dp(8) })
        } else if (filtered.size > 200) {
            entriesContainer.addView(TrTextView(this).apply {
                text = "Menampilkan semua ${filtered.size} entry di folder ini."
                textSize = 12f
                setTextColor(Theme.c(139, 148, 167))
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(12))
            })
        }
    }

    private fun makeEntryCard(row: EntryRow, parsed: Rpf7Archive): LinearLayout {
        val entry = row.entry
        val stagedPath = row.stagedPath
        val isStagedFolder = row.stagedFolder
        val name = entry?.name ?: stagedPath!!.substringAfterLast('/')
        val kind = entry?.kind
            ?: if (isStagedFolder) RpfEntryKind.DIRECTORY
            else if (isResourceName(name)) RpfEntryKind.RESOURCE else RpfEntryKind.BINARY
        val displayPath = entry?.displayPath ?: stagedPath!!
        val deleted = entry != null && stagedDeletions.any {
            displayPath == it || displayPath.startsWith("$it/")
        }
        val replaced = entry != null && stagedReplacements.containsKey(displayPath)
        val isNew = stagedPath != null && !isStagedFolder
        val isRpf = kind == RpfEntryKind.BINARY &&
            name.lowercase(Locale.US).endsWith(".rpf")
        val isXml = (kind == RpfEntryKind.BINARY || kind == RpfEntryKind.RESOURCE) && isXmlName(name)
        val isYtd = name.lowercase(Locale.US).endsWith(".ytd") &&
            (kind == RpfEntryKind.RESOURCE || isNew)
        val selected = entry != null && selectedEntry?.index == entry.index

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassBg(selected, 16)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            minimumHeight = dp(60)
            isClickable = true
            isFocusable = true
            alpha = if (deleted) 0.55f else 1f
            contentDescription = when {
                isStagedFolder -> "Folder baru $name. Ketuk untuk membuka, tahan untuk menghapus folder baru."
                kind == RpfEntryKind.DIRECTORY -> "Folder $name. Ketuk untuk membuka, tahan untuk menu."
                isRpf -> "Arsip $name. Ketuk untuk membuka, tahan untuk menu."
                isXml -> "$name. Ketuk untuk Edit XML, tahan untuk menu."
                isYtd -> "$name. Ketuk untuk membuka isi tekstur, tahan untuk menu."
                isNew -> "File baru $name"
                else -> "$name. Ketuk untuk menu operasi."
            }
        }
        val (glyph, iconBg) = entryIcon(name, kind)
        val iconTile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBg(iconBg, 11)
            contentDescription = entryTypeLabel(name, kind)
        }
        iconTile.addView(TrTextView(this).apply {
            text = glyph
            textSize = if (glyph.length > 1) 10f else 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(240, 253, 255))
            gravity = Gravity.CENTER
            includeFontPadding = false
        })
        iconTile.addView(TrTextView(this).apply {
            text = if (kind == RpfEntryKind.DIRECTORY) {
                "FOLDER"
            } else {
                name.substringAfterLast('.', "FILE")
                    .uppercase(Locale.US).take(5)
            }
            textSize = 7.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(240, 253, 255))
            gravity = Gravity.CENTER
            includeFontPadding = false
        })
        card.addView(iconTile, LinearLayout.LayoutParams(
            dp(42), dp(42)
        ).apply { marginEnd = dp(10) })

        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TrTextView(this).apply {
            text = name
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            if (deleted) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        })
        fun sizeText(bytes: Long): String =
            formatSize(bytes).replace('.', ',')
        val subText = when {
            kind == RpfEntryKind.DIRECTORY -> {
                val childPath = displayPath.trim('/')
                val count = parsed.entries.count {
                    it.index != 0 &&
                        it.displayPath.trim('/').substringBeforeLast('/', "") == childPath
                } + stagedAdditions.keys.count {
                    it.substringBeforeLast('/', "") == childPath
                } + stagedNewFolders.count {
                    it.substringBeforeLast('/', "") == childPath
                }
                if (isStagedFolder) "Folder baru · $count item"
                else "Folder · $count item"
            }
            isNew -> sizeText(
                stagedAdditions[stagedPath]?.length() ?: 0L
            ) + " • " + entryTypeLabel(name, kind)
            kind == RpfEntryKind.RESOURCE ->
                sizeText(entry!!.storedSize) + " • " +
                    entryTypeLabel(name, kind)
            else -> sizeText(
                if (entry!!.uncompressedSize > 0L)
                    entry.uncompressedSize else entry.storedSize
            ) + " • " + entryTypeLabel(name, kind)
        }
        texts.addView(TrTextView(this).apply {
            text = subText
            textSize = 11.5f
            setPadding(0, dp(2), 0, 0)
            setTextColor(Theme.c(139, 148, 167))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        card.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        when {
            deleted -> card.addView(statusChip("DIHAPUS", Theme.c(69, 10, 10), Theme.c(252, 165, 165)))
            isNew || isStagedFolder -> card.addView(statusChip("BARU", Theme.c(20, 83, 45), Theme.c(134, 239, 172)))
            replaced -> card.addView(statusChip("DIUBAH", Theme.c(69, 26, 3), Theme.c(253, 186, 116)))
            else -> {
                card.addView(TextView(this).apply {
                    text = "⋮"; textSize = 17f
                    setTextColor(Theme.c(139, 148, 167))
                    gravity = Gravity.CENTER
                    setPadding(dp(8), 0, dp(2), 0)
                    contentDescription = "Menu file"
                })
                card.addView(TextView(this).apply {
                    text = "○"; textSize = 18f
                    setTextColor(Theme.c(100, 130, 145))
                    gravity = Gravity.CENTER
                    setPadding(dp(4), 0, 0, 0)
                    contentDescription = "Pilih file"
                })
            }
        }

        card.setOnClickListener {
            if (blockedByAutoRebuild()) return@setOnClickListener
            when {
                isNew && isXml -> openXmlEditor(null, displayPath)
                isNew && isYtd -> openYtdEditor(null, displayPath)
                isYtd && entry != null -> {
                    selectedEntry = entry
                    openYtdEditor(entry, null)
                }
                isXml && entry != null -> {
                    selectedEntry = entry
                    openXmlEditor(entry, null)
                }
                isNew -> toast(
                    if (autoRebuildEnabled) {
                        "File baru: $displayPath. Auto rebuild akan menyimpannya otomatis."
                    } else {
                        "File baru disiapkan: $displayPath. Tekan " + saveLabel() + " untuk menerapkan."
                    }
                )
                kind == RpfEntryKind.DIRECTORY -> {
                    currentFolderPath = displayPath.trim('/')
                    visibleEntryLimit = 200
                    selectedEntry = null
                    clearSearch()
                    info.text = ""
                    renderEntries()
                    renderActions()
                }
                isRpf -> {
                    selectedEntry = entry
                    openNestedArchive(entry!!)
                }
                else -> {
                    selectedEntry = entry
                    renderEntries()
                    renderActions()
                    showEntryOperations(entry!!)
                }
            }
        }
        card.setOnLongClickListener {
            if (blockedByAutoRebuild()) return@setOnLongClickListener true
            if (isStagedFolder) {
                showStagedFolderOperations(displayPath)
            } else if (entry != null) {
                selectedEntry = entry
                renderEntries()
                renderActions()
                showEntryOperations(entry)
            }
            true
        }
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(7) }
        card.layoutParams = params
        return card
    }

    /** Menu untuk folder baru yang masih disiapkan (belum tersimpan). */
    private fun showStagedFolderOperations(path: String) {
        if (blockedByAutoRebuild()) return
        val name = path.substringAfterLast('/')
        darkAlertBuilder()
            .setTitle(name)
            .setMessage(path)
            .setNegativeButton("BATAL", null)
            .setNeutralButton("＋ Tambah file") { _, _ ->
                currentFolderPath = path
                visibleEntryLimit = 200
                clearSearch()
                renderEntries()
                renderActions()
                launchAddFiles(rename = false)
            }
            .setPositiveButton("Hapus folder baru") { _, _ ->
                if (blockedByAutoRebuild()) return@setPositiveButton
                // Batalkan folder ini beserta folder/file baru di dalamnya.
                stagedNewFolders.removeAll { it == path || it.startsWith("$path/") }
                val removedFiles = stagedAdditions.keys
                    .filter { it.startsWith("$path/") }
                removedFiles.forEach { stagedAdditions.remove(it)?.delete() }
                if (currentFolderPath == path || currentFolderPath.startsWith("$path/")) {
                    currentFolderPath = path.substringBeforeLast('/', "")
                }
                info.text = "Folder baru dihapus: $path"
                toast("Folder baru dihapus: $path")
                refreshStatus()
                renderEntries()
                renderActions()
            }
            .create().showDark()
    }

    /** Ubah nama folder/file (v0.7.31): dialog input, validasi, staged rename. */
    private fun showRenameDialog(entry: Rpf7Entry) {
        if (blockedByAutoRebuild()) return
        val input = EditText(this).apply {
            setText(entry.name)
            setSelection(entry.name.length)
            hint = "Nama baru"
            setTextColor(Theme.c(242, 243, 247))
            setHintTextColor(Theme.c(139, 148, 167))
        }
        darkAlertBuilder()
            .setTitle(if (entry.kind == RpfEntryKind.DIRECTORY) "Ubah nama folder" else "Ubah nama file")
            .setMessage(entry.displayPath)
            .setView(input)
            .setNegativeButton("BATAL", null)
            .setPositiveButton("UBAH NAMA") { _, _ ->
                if (blockedByAutoRebuild()) return@setPositiveButton
                val newName = input.text.toString().trim()
                val parent = entry.displayPath.substringBeforeLast('/', "")
                val newPath = if (parent.isEmpty()) newName else "$parent/$newName"
                when {
                    newName.isEmpty() -> toast("Nama tidak boleh kosong.")
                    newName.contains('/') || newName.contains('\\') ||
                        newName == "." || newName == ".." ->
                        toast("Nama tidak boleh berisi / atau \\.")
                    newName == entry.name -> toast("Nama sama dengan nama lama.")
                    archive?.entries?.any {
                        it.index != 0 && it.displayPath != entry.displayPath &&
                            it.displayPath.equals(newPath, ignoreCase = true)
                    } == true ||
                    stagedAdditions.keys.any { it.equals(newPath, ignoreCase = true) } ||
                    stagedNewFolders.any { it.equals(newPath, ignoreCase = true) } ->
                        toast("Nama sudah dipakai folder/file lain di folder yang sama.")
                    else -> {
                        // Rename berulang: kunci tetap path asli.
                        val originalKey = stagedRenames.entries.firstOrNull {
                            val p = it.key.substringBeforeLast('/', "")
                            (if (p.isEmpty()) it.value else "$p/${it.value}") == entry.displayPath
                        }?.key ?: entry.displayPath
                        stagedRenames[originalKey] = newName
                        // Path staged/current di bawah folder ini ikut nama baru.
                        fun remap(path: String): String = when {
                            path == entry.displayPath -> newPath
                            path.startsWith(entry.displayPath + "/") ->
                                newPath + path.removePrefix(entry.displayPath)
                            else -> path
                        }
                        stagedReplacements = LinkedHashMap(stagedReplacements.mapKeys { remap(it.key) })
                        stagedAdditions = LinkedHashMap(stagedAdditions.mapKeys { remap(it.key) })
                        stagedDeletions = LinkedHashSet(stagedDeletions.map { remap(it) })
                        stagedNewFolders = LinkedHashSet(stagedNewFolders.map { remap(it) })
                        currentFolderPath = remap(currentFolderPath)
                        info.text = "Nama diubah: ${entry.displayPath} menjadi $newPath"
                        toast("Nama diubah menjadi $newName")
                        refreshStatus()
                        renderEntries()
                        renderActions()
                        maybeAutoSave()
                    }
                }
            }.create().showDark()
    }

    private fun showEntryOperations(entry: Rpf7Entry) {
        if (blockedByAutoRebuild()) return
        data class MenuAction(val icon: String, val label: String, val danger: Boolean, val action: () -> Unit)
        val options = mutableListOf<MenuAction>()
        if (entry.kind == RpfEntryKind.BINARY && entry.name.lowercase(Locale.US).endsWith(".rpf")) {
            options.add(MenuAction("⬣", "Buka arsip RPF di dalam", false) { openNestedArchive(entry) })
        }
        if ((entry.kind == RpfEntryKind.BINARY || entry.kind == RpfEntryKind.RESOURCE) && isXmlName(entry.name)) {
            options.add(MenuAction("</>", "Edit XML / PSO", false) {
                openXmlEditor(entry, null)
            })
        }
        if (entry.name.lowercase(Locale.US).endsWith(".ytd")) {
            options.add(MenuAction("▦", "Buka isi .ytd (tekstur)", false) {
                openYtdEditor(entry, null)
            })
        }
        if (entry.kind == RpfEntryKind.RESOURCE &&
            (entry.name.lowercase(Locale.US).endsWith(".yft") ||
                entry.name.lowercase(Locale.US).endsWith(".ydd"))) {
            options.add(MenuAction("⬢", "Lihat 3D", false) {
                openModelViewer(entry)
            })
        }
        if (entry.kind == RpfEntryKind.BINARY || entry.kind == RpfEntryKind.RESOURCE) {
            options.add(MenuAction("⇩", if (entry.kind == RpfEntryKind.RESOURCE) "Ekstrak resource" else "Ekstrak file", false) {
                if (entry.encrypted && entry.kind == RpfEntryKind.RESOURCE) toast("Resource terenkripsi belum didukung.")
                else { pendingExtract = entry; saveExtracted.launch(entry.name) }
            })
            // Replace tersedia di semua level, termasuk di dalam nested
            // RPF seperti streamedpeds_players.rpf (.ydd/.ytd/.ymt/.yft).
            options.add(MenuAction("⇄", if (entry.kind == RpfEntryKind.RESOURCE) "Ganti / Replace resource" else "Ganti / Replace file", false) {
                if (entry.encrypted && entry.kind == RpfEntryKind.RESOURCE) toast("Resource terenkripsi belum didukung.")
                else { pendingReplacement = entry; chooseReplacement.launch(arrayOf("*/*")) }
            })
        }
        options.add(MenuAction("＋", "Tambah file ke arsip", false) { launchAddFiles(rename = false) })
        options.add(MenuAction("▣", "Tambah folder dari penyimpanan", false) { launchImportFolder() })
        options.add(MenuAction("＋", "Buat folder baru", false) { showAddFolderDialog() })
        options.add(MenuAction("⇄", "Replace / tambah banyak file", false) { launchBatchFiles() })
        options.add(MenuAction("✎", "Tambah dengan nama lain", false) { launchAddFiles(rename = true) })
        if (hasStagedChanges()) {
            options.add(MenuAction("✓", if (currentArchiveFile != null) "Simpan ke arsip induk" else "Simpan perubahan", false) {
                confirmSaveChanges()
            })
            options.add(MenuAction("↩", "Batalkan perubahan", false) {
                if (blockedByAutoRebuild()) return@MenuAction
                discardStagedChanges()
            })
        }
        if (entry.index != 0) {
            options.add(MenuAction("✎", if (entry.kind == RpfEntryKind.DIRECTORY) "Ubah nama folder" else "Ubah nama file", false) {
                showRenameDialog(entry)
            })
            options.add(MenuAction("🗑", "Hapus file / folder", true) {
                darkAlertBuilder()
                    .setTitle("Hapus " + entry.name + "?")
                    .setMessage(
                        if (autoRebuildEnabled) {
                            "Hapus item ini? Auto rebuild akan langsung me-rebuild arsip dan menyimpan otomatis ke file asli."
                        } else {
                            "Tandai item ini untuk dihapus saat perubahan disimpan?"
                        }
                    )
                    .setNegativeButton("BATAL", null)
                    .setPositiveButton("HAPUS") { _, _ ->
                        if (blockedByAutoRebuild()) return@setPositiveButton
                        stagedDeletions.add(entry.displayPath)
                        stagedReplacements.remove(entry.displayPath)?.delete()
                        stagedAdditions.remove(entry.displayPath)?.delete()
                        // Folder baru di dalam item yang dihapus ikut batal.
                        stagedNewFolders.removeAll {
                            it.startsWith(entry.displayPath + "/")
                        }
                        refreshStatus()
                        renderEntries()
                        renderActions()
                        maybeAutoSave()
                    }.create().showDark()
            })
        }
        if (options.isEmpty()) {
            toast("Tidak ada operasi untuk item ini.")
            return
        }
        // Menu operasi sederhana berikon (pengganti dialog daftar polos).
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        container.addView(TrTextView(this).apply {
            text = entry.displayPath
            textSize = 12f
            setTextColor(Theme.c(139, 148, 167))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.MIDDLE
            setPadding(dp(12), dp(4), dp(12), dp(8))
        })
        lateinit var dialog: AlertDialog
        for (option in options) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(52)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                isClickable = true
                isFocusable = true
                contentDescription = option.label
                setOnClickListener {
                    dialog.dismiss()
                    option.action()
                }
            }
            row.addView(TrTextView(this).apply {
                text = option.icon
                textSize = 16f
                gravity = Gravity.CENTER
                setTextColor(
                    if (option.danger) Theme.c(248, 113, 113)
                    else Theme.c(167, 139, 250)
                )
            }, LinearLayout.LayoutParams(dp(36), ViewGroup.LayoutParams.WRAP_CONTENT))
            row.addView(TrTextView(this).apply {
                // Keterangan teks tiap simbol, selalu terbaca di latar gelap.
                text = option.label
                textSize = 15f
                maxLines = 2
                setTextColor(
                    if (option.danger) Theme.c(248, 113, 113)
                    else Theme.c(242, 243, 247)
                )
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            container.addView(row)
        }
        dialog = darkAlertBuilder()
            .setTitle(entry.name)
            .setView(ScrollView(this).apply { addView(container) })
            .setNegativeButton("TUTUP", null)
            .create()
        dialog.showDark()
    }


    // ---------- EDITOR XML (v9) ----------

    private fun isXmlName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
        return ext == "xml" || ext == "meta"
    }

    private class XmlTooLargeException :
        Exception("File XML terlalu besar untuk editor")

    private fun readCapped(input: java.io.InputStream, cap: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (out.size() + read > cap) throw XmlTooLargeException()
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun limitedOutput(cap: Int): Pair<ByteArrayOutputStream, OutputStream> {
        val out = ByteArrayOutputStream()
        val limited = object : OutputStream() {
            override fun write(b: Int) {
                if (out.size() + 1 > cap) throw XmlTooLargeException()
                out.write(b)
            }
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (out.size() + len > cap) throw XmlTooLargeException()
                out.write(b, off, len)
            }
        }
        return out to limited
    }

    /**
     * Buka editor XML untuk entry arsip, atau file staged BARU bila
     * [stagedPath] diisi. Isi dimuat di worker: staged replacement
     * bila ada (edit lanjutan), selain itu ekstrak dari arsip saat ini
     * (nested file atau URI teratas) termasuk dekompresi.
     */
    private fun openXmlEditor(entry: Rpf7Entry?, stagedPath: String?) {
        if (blockedByAutoRebuild()) return
        val displayPath = entry?.displayPath ?: stagedPath ?: return
        val name = entry?.name ?: displayPath.substringAfterLast('/')
        if (entry != null && entry.encrypted && entry.kind == RpfEntryKind.RESOURCE) {
            return toast("Resource terenkripsi belum didukung.")
        }
        if (stagedDeletions.any {
                displayPath == it || displayPath.startsWith("$it/")
            }
        ) {
            return toast(
                "File ini ditandai untuk dihapus. Batalkan perubahan dulu untuk mengeditnya."
            )
        }
        val cap = 2 * 1024 * 1024
        val stagedFile = if (stagedPath != null) {
            stagedAdditions[stagedPath]
        } else {
            stagedReplacements[displayPath]
        }
        val nestedSource = currentArchiveFile
        val topUri = selectedUri
        info.text = "Membuka editor XML: $displayPath…"
        showProgress("Membuka $name…")
        worker.execute {
            try {
                val bytes = when {
                    stagedFile != null && stagedFile.isFile ->
                        FileInputStream(stagedFile).use { readCapped(it, cap) }
                    entry == null ->
                        throw IllegalStateException("File staged tidak ditemukan.")
                    entry.uncompressedSize > cap || entry.storedSize > cap ->
                        throw XmlTooLargeException()
                    nestedSource != null ->
                        ParcelFileDescriptor.open(
                            nestedSource, ParcelFileDescriptor.MODE_READ_ONLY
                        ).use { pfd ->
                            val (out, limited) = limitedOutput(cap)
                            if (entry.kind == RpfEntryKind.RESOURCE) Rpf7Archive.extractResource(pfd, entry, limited) else Rpf7Archive.extractBinary(pfd, entry, limited)
                            out.toByteArray()
                        }
                    topUri != null ->
                        (contentResolver.openFileDescriptor(topUri, "r")
                            ?: throw IllegalStateException(
                                "Sumber arsip tidak dapat dibuka."
                            )).use { pfd ->
                            val (out, limited) = limitedOutput(cap)
                            if (entry.kind == RpfEntryKind.RESOURCE) Rpf7Archive.extractResource(pfd, entry, limited) else Rpf7Archive.extractBinary(pfd, entry, limited)
                            out.toByteArray()
                        }
                    else -> throw IllegalStateException(
                        "Sumber arsip tidak tersedia."
                    )
                }
                val psoDoc = if (Pso.isEditablePso(bytes)) {
                    try {
                        Pso.open(bytes)
                    } catch (e: Pso.PsoException) {
                        throw IllegalStateException(e.message)
                    }
                } else null
                val decoded = if (psoDoc != null) {
                    XmlDecoded(psoDoc.text, "UTF-8", false)
                } else decodeXmlBytes(bytes)
                if (psoDoc == null && !isProbablyXmlText(decoded.text)) {
                    throw IllegalStateException(
                        "File ini bukan XML teks dan bukan PSO biner yang dikenal, belum bisa diedit di sini. Gunakan Ekstrak lalu Ganti / Replace bila perlu."
                    )
                }
                val originalError = if (psoDoc != null) null else validateXmlWithPullParser(decoded.text)
                runOnUiThread {
                    hideProgress()
                    editorEntry = entry
                    editorStagedPath = stagedPath
                    editorOriginalText = decoded.text
                    editorDecoded = decoded
                    editorPso = psoDoc
                    editorTitle.text = name
                    editorPath.text = displayPath
                    editorSearch.setText("")
                    editorInput.setText(decoded.text)
                    editorInput.setSelection(0)
                    editorInput.scrollTo(0, 0)
                    // Mulai di lihat bebas: langsung bisa digeser
                    // tanpa kursor edit dan tanpa papan ketik.
                    setXmlEditorFreeView(true)
                    if (psoDoc != null) {
                        editorStatus.text =
                            "File PSO biner: hanya NILAI yang boleh diubah. " +
                                "Jangan tambah/hapus/urutkan elemen."
                        editorStatus.visibility = View.VISIBLE
                    } else if (originalError != null) {
                        editorStatus.text =
                            "Peringatan: file asli tidak well-formed " +
                                "($originalError). Simpan akan ditolak " +
                                "sampai XML diperbaiki."
                        editorStatus.visibility = View.VISIBLE
                        toast("File asli tidak well-formed. Lihat peringatan di editor.")
                    } else {
                        editorStatus.visibility = View.GONE
                    }
                    editorContainer.visibility = View.VISIBLE
                    info.text = "Mengedit XML: $displayPath"
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    hideProgress()
                    val message = if (e is XmlTooLargeException) {
                        "File XML ini lebih dari 2 MB setelah dekompresi, " +
                            "terlalu besar untuk editor. Gunakan Ekstrak " +
                            "lalu Ganti / Replace."
                    } else {
                        describeError("Tidak dapat membuka editor XML", e)
                    }
                    info.text = message
                    toast(message)
                }
            }
        }
    }

    /** Validasi well-formed otoritatif; null bila valid. */
    private fun validateXmlWithPullParser(text: String): String? {
        validateXmlStructure(text)?.let { return it }
        return try {
            val parser = Xml.newPullParser()
            try {
                parser.setFeature(
                    org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, false
                )
            } catch (_: Throwable) { }
            parser.setInput(StringReader(text))
            var roots = 0
            var depth = 0
            var event = parser.eventType
            while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                when (event) {
                    org.xmlpull.v1.XmlPullParser.START_TAG -> {
                        if (depth == 0) roots++
                        depth++
                    }
                    org.xmlpull.v1.XmlPullParser.END_TAG -> depth--
                }
                event = parser.next()
            }
            when {
                roots == 0 -> "Tidak ada elemen akar XML."
                roots > 1 -> "Ada lebih dari satu elemen akar XML."
                depth != 0 -> "Ada tag XML yang tidak ditutup."
                else -> null
            }
        } catch (e: Throwable) {
            val detail = e.message ?: e.javaClass.simpleName
            "XML tidak well-formed: $detail"
        }
    }

    private fun xmlEditorDirty(): Boolean =
        editorContainer.visibility == View.VISIBLE &&
            editorInput.text.toString() != editorOriginalText

    private fun confirmCloseXmlEditor() {
        if (blockedByAutoRebuild()) return
        if (!xmlEditorDirty()) {
            closeXmlEditor()
            return
        }
        darkAlertBuilder()
            .setTitle("Buang perubahan XML?")
            .setMessage(
                "Ada perubahan di editor yang belum disimpan. " +
                    "Buang perubahan itu dan kembali ke daftar file?"
            )
            .setNegativeButton("TETAP EDIT", null)
            .setPositiveButton("BUANG") { _, _ -> closeXmlEditor() }
            .create().showDark()
    }

    private fun closeXmlEditor() {
        setXmlEditorFreeView(true)
        editorContainer.visibility = View.GONE
        editorEntry = null
        editorStagedPath = null
        editorOriginalText = ""
        editorDecoded = null
        editorPso = null
        renderEntries()
        renderActions()
    }

    /**
     * v0.7.56: mode editor XML. Lihat bebas (awal): geser satu
     * jari menggerakkan tampilan, kursor dan seleksi mati, papan
     * ketik tertutup. Edit: kursor, seleksi/salin, dan papan
     * ketik seperti biasa. Cubit dua jari zoom di kedua mode.
     */
    private fun setXmlEditorFreeView(
        free: Boolean,
        focusEditor: Boolean = false,
        showKeyboard: Boolean = true
    ) {
        editorFreeView = free
        editorInput.isCursorVisible = !free
        editorInput.isFocusable = !free
        editorInput.isFocusableInTouchMode = !free
        editorInput.setTextIsSelectable(!free)
        editorModeButton.text =
            if (free) "✏️ Edit / salin teks" else "👁 Lihat bebas"
        editorModeButton.contentDescription =
            if (free) "✏️ Edit / salin teks" else "👁 Lihat bebas"
        editorModeButton.setTextColor(
            if (free) Theme.onAccent() else Theme.c(226, 232, 240)
        )
        editorModeButton.background = roundedBg(
            if (free) Theme.c(124, 58, 237) else Theme.c(35, 39, 51), 14
        )
        editorHint.text = if (free) {
            "Mode lihat bebas: geser satu jari untuk bergerak, cubit dua jari untuk zoom"
        } else {
            "Mode edit: ketuk teks untuk edit / salin, cubit dua jari untuk zoom"
        }
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE)
            as? InputMethodManager
        if (free) {
            editorInput.clearFocus()
            imm?.hideSoftInputFromWindow(editorInput.windowToken, 0)
        } else if (focusEditor) {
            editorInput.requestFocus()
            if (showKeyboard) {
                imm?.showSoftInput(editorInput, InputMethodManager.SHOW_IMPLICIT)
            }
        }
    }

    /** Geser tampilan editor XML, dibatasi tepi isi teks. */
    private fun scrollXmlEditorBy(dx: Float, dy: Float) {
        val layout = editorInput.layout ?: return
        val maxX = (layout.width + editorInput.paddingLeft +
            editorInput.paddingRight - editorInput.width).coerceAtLeast(0)
        val maxY = (layout.height + editorInput.paddingTop +
            editorInput.paddingBottom - editorInput.height).coerceAtLeast(0)
        editorInput.scrollTo(
            (editorInput.scrollX + dx.toInt()).coerceIn(0, maxX),
            (editorInput.scrollY + dy.toInt()).coerceIn(0, maxY)
        )
    }

    /** Sesudah zoom, tarik tampilan kembali ke dalam isi teks. */
    private fun clampXmlEditorScroll() {
        editorInput.post { scrollXmlEditorBy(0f, 0f) }
    }

    private fun checkXmlEditor() {
        val error = validateXmlWithPullParser(editorInput.text.toString())
        if (error == null) {
            toast("XML valid (well-formed).")
        } else {
            darkAlertBuilder()
                .setTitle("XML tidak valid")
                .setMessage(error)
                .setPositiveButton("OK", null)
                .create().showDark()
        }
    }

    private fun formatXmlEditor() {
        val text = editorInput.text.toString()
        val error = validateXmlWithPullParser(text)
        if (error != null) {
            darkAlertBuilder()
                .setTitle("Tidak bisa dirapikan")
                .setMessage(error)
                .setPositiveButton("OK", null)
                .create().showDark()
            return
        }
        try {
            val formatted = formatXmlText(text)
            if (formatted == text) {
                toast("XML sudah rapi.")
            } else {
                val cursor = editorInput.selectionStart
                editorInput.setText(formatted)
                editorInput.setSelection(cursor.coerceIn(0, formatted.length))
                clampXmlEditorScroll()
                toast("XML dirapikan (indentasi 2 spasi).")
            }
        } catch (e: Throwable) {
            toast(describeError("Tidak bisa dirapikan", e))
        }
    }

    private fun findNextInXmlEditor() {
        val query = editorSearch.text.toString()
        if (query.isEmpty()) return toast("Ketik teks yang dicari dulu.")
        val text = editorInput.text.toString()
        val from = editorInput.selectionEnd.coerceIn(0, text.length)
        var index = text.indexOf(query, from, ignoreCase = true)
        if (index < 0) index = text.indexOf(query, 0, ignoreCase = true)
        if (index < 0) return toast("Tidak ditemukan: $query")
        // Hasil cari langsung bisa disalin: masuk mode edit tanpa
        // memunculkan papan ketik, teks yang ketemu terseleksi.
        setXmlEditorFreeView(false, focusEditor = true, showKeyboard = false)
        editorInput.setSelection(index, index + query.length)
    }

    private fun saveXmlEditor() {
        if (blockedByAutoRebuild()) return
        val entry = editorEntry
        val stagedPath = editorStagedPath
        val displayPath = entry?.displayPath ?: stagedPath ?: return
        val decoded = editorDecoded ?: return
        val text = editorInput.text.toString()
        if (text == editorOriginalText) {
            toast("Tidak ada perubahan.")
            return
        }
        val error = if (editorPso != null) null else validateXmlWithPullParser(text)
        if (error != null) {
            darkAlertBuilder()
                .setTitle("XML tidak valid, belum disimpan")
                .setMessage(error)
                .setPositiveButton("OK", null)
                .create().showDark()
            return
        }
        val psoDoc = editorPso
        val bytes = try {
            if (psoDoc != null) Pso.applyEdits(psoDoc, text)
            else encodeXmlText(decoded, text)
        } catch (e: Pso.PsoException) {
            darkAlertBuilder()
                .setTitle("PSO belum disimpan")
                .setMessage(e.message)
                .setPositiveButton("OK", null)
                .create().showDark()
            return
        } catch (e: Throwable) {
            toast(describeError("Tidak dapat menulis XML sebagai " +
                decoded.charsetName, e))
            return
        }
        val staged = File(
            cacheDir,
            "xml_edit_${System.nanoTime()}_" +
                displayPath.substringAfterLast('/')
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
        )
        try {
            staged.writeBytes(bytes)
        } catch (e: Throwable) {
            staged.delete()
            toast(describeError("Gagal menyiapkan file XML", e))
            return
        }
        if (stagedPath != null) {
            val old = stagedAdditions.put(stagedPath, staged)
            if (old != null && old != staged) old.delete()
        } else {
            val old = stagedReplacements.put(displayPath, staged)
            if (old != null && old != staged) old.delete()
        }
        stagedDeletions.remove(displayPath)
        closeXmlEditor()
        refreshStatus()
        if (autoRebuildEnabled) {
            info.text = "Edit XML diterima: $displayPath. Auto rebuild dimulai…"
            renderEntries()
            renderActions()
            maybeAutoSave()
        } else {
            toast(
                "Edit XML disiapkan: $displayPath. Tekan " + saveLabel() +
                    " untuk menerapkan."
            )
        }
    }

    // ---------- MENU KONVERSI PED -> DLC.RPF (v0.8.0) ----------
    // Pola dlc mengikuti dlc Misaki yang dibuatkan untuk Yudha
    // dan terbukti aman di game (2026-12-20): content.xml,
    // setup2.xml, common/data/peds.meta, dan
    // android/models/cdimages/<nama>.rpf berisi file ped
    // .ydd/.yft/.ymt/.ytd apa adanya.

    private fun refreshConvertGenderChips() {
        if (!::convertFemaleChip.isInitialized) return
        fun style(chip: TextView, selected: Boolean) {
            chip.background = roundedBg(
                if (selected) Theme.c(124, 58, 237)
                else Theme.c(35, 39, 51), 14
            )
            chip.setTextColor(
                if (selected) Theme.onAccent()
                else Theme.c(226, 232, 240)
            )
        }
        style(convertFemaleChip, convertFemale)
        style(convertMaleChip, !convertFemale)
    }

    private fun sanitizePedName(raw: String): String =
        raw.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9_]+"), "_")
            .trim('_')
            .take(31)

    private fun convertPedNameOrNull(): String? {
        val name = sanitizePedName(convertNameInput.text.toString())
        return if (name.matches(Regex("[a-z][a-z0-9_]*"))) name else null
    }

    private fun convertReadyOrToast(): Boolean {
        if ("ydd" !in convertFiles || "ytd" !in convertFiles) {
            toast(
                "Pilih dulu file ped-nya: wajib ada .ydd dan .ytd " +
                    "ped yang sama, .ymt dan .yft ikutkan bila ada."
            )
            return false
        }
        if (convertPedNameOrNull() == null) {
            toast(
                "Nama ped tidak valid. Pakai huruf kecil, angka, " +
                    "dan garis bawah, diawali huruf. Contoh: misaki"
            )
            return false
        }
        return true
    }

    private fun refreshConvertStatus() {
        if (!::convertStatus.isInitialized) return
        if (convertFiles.isEmpty()) {
            convertStatus.text =
                "Belum ada file ped dipilih. Ketuk tombol Pilih file ped, " +
                    "lalu pilih file .ydd, .ytd, .ymt, dan .yft ped " +
                    "yang sama sekaligus."
            return
        }
        val lines = mutableListOf<String>()
        for (ext in listOf("ydd", "ytd", "ymt", "yft")) {
            val file = convertFiles[ext]
            if (file != null) {
                lines.add(
                    "✅ ." + ext + " — " +
                        (convertOriginalNames[ext] ?: file.name) +
                        " (" + formatSize(file.length()) + ")"
                )
            } else {
                lines.add(
                    if (ext == "ydd" || ext == "ytd") {
                        "❌ ." + ext + " — belum dipilih (wajib)"
                    } else {
                        "⚠️ ." + ext + " — tidak ada, dlc dibuat " +
                            "tanpa file ini"
                    }
                )
            }
        }
        convertStatus.text = lines.joinToString("\n")
    }

    private fun handlePickedConvertFiles(uris: List<Uri>) {
        val picked = uris.map { uri -> uri to cleanFileName(queryName(uri)) }
        showPrepareProgress("Menyiapkan file ped…", 0, picked.size)
        worker.execute {
            val accepted = linkedMapOf<String, File>()
            val acceptedNames = linkedMapOf<String, String>()
            val rejected = mutableListOf<String>()
            for ((index, pair) in picked.withIndex()) {
                val (uri, originalName) = pair
                showPrepareProgress(
                    "Menyiapkan file ped…", index + 1, picked.size,
                    originalName
                )
                val ext = originalName.substringAfterLast('.', "")
                    .lowercase(Locale.US)
                if (ext !in setOf("ydd", "ytd", "ymt", "yft")) {
                    rejected.add(
                        "$originalName dilewati: bukan file ped " +
                            ".ydd/.ytd/.ymt/.yft."
                    )
                    continue
                }
                if (ext in accepted) {
                    rejected.add(
                        "$originalName dilewati: file .$ext sudah " +
                            "dipilih, satu ped hanya satu file .$ext."
                    )
                    continue
                }
                var staged: File? = null
                try {
                    staged = copyUriToCache(uri, originalName)
                    val magic = ByteArray(4)
                    val read = FileInputStream(staged).use { it.read(magic) }
                    if (read != 4 || !magic.contentEquals(
                            byteArrayOf(0x52, 0x53, 0x43, 0x37)
                        )
                    ) {
                        rejected.add(
                            "$originalName ditolak: bukan resource " +
                                "RSC7 valid."
                        )
                        staged.delete()
                        continue
                    }
                    accepted[ext] = staged
                    acceptedNames[ext] = originalName
                } catch (e: Throwable) {
                    staged?.delete()
                    rejected.add(
                        describeError("$originalName gagal dibaca", e)
                    )
                }
            }
            runOnUiThread {
                hideProgress()
                if (accepted.isEmpty()) {
                    toast(
                        rejected.firstOrNull()
                            ?: "Tidak ada file ped yang bisa dipakai."
                    )
                    return@runOnUiThread
                }
                convertFiles.values.forEach { it.delete() }
                convertFiles.clear()
                convertFiles.putAll(accepted)
                convertOriginalNames.clear()
                convertOriginalNames.putAll(acceptedNames)
                val stem = (acceptedNames["ydd"] ?: acceptedNames.values.first())
                    .substringBeforeLast('.')
                convertNameInput.setText(sanitizePedName(stem))
                refreshConvertStatus()
                if (rejected.isNotEmpty()) {
                    toast(rejected.joinToString("\n"))
                }
            }
        }
    }

    private fun convertContentXml(name: String): String {
        val upper = name.uppercase(Locale.US)
        return """<?xml version="1.0" encoding="UTF-8"?>
<CDataFileMgr__ContentsOfDataFileXml>
  <disabledFiles />
  <includedXmlFiles />
  <includedDataFiles />
  <dataFiles>
    <Item>
      <filename>dlc_$name:/%PLATFORM%/models/cdimages/$name.rpf</filename>
      <fileType>RPF_FILE</fileType>
      <overlay value="false" />
      <disabled value="true" />
      <persistent value="true" />
    </Item>
    <Item>
      <filename>dlc_$name:/common/data/peds.meta</filename>
      <fileType>PED_METADATA_FILE</fileType>
      <overlay value="false" />
      <disabled value="true" />
      <persistent value="true" />
    </Item>
  </dataFiles>
  <contentChangeSets>
    <Item>
      <changeSetName>${upper}_AUTOGEN</changeSetName>
      <filesToDisable />
      <filesToEnable>
        <Item>dlc_$name:/%PLATFORM%/models/cdimages/$name.rpf</Item>
        <Item>dlc_$name:/common/data/peds.meta</Item>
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

    private fun convertSetup2Xml(name: String): String {
        val upper = name.uppercase(Locale.US)
        return """<?xml version="1.0" encoding="UTF-8"?>
<SSetupData>
  <deviceName>dlc_$name</deviceName>
  <datFile>content.xml</datFile>
  <timeStamp>11/25/2026 12:00:00</timeStamp>
  <nameHash>$name</nameHash>
  <contentChangeSetGroups>
    <Item>
      <NameHash>GROUP_STARTUP</NameHash>
      <ContentChangeSets>
        <Item>${upper}_AUTOGEN</Item>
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

    // Template peds.meta persis pola Misaki/Sophia (perempuan,
    // terbukti aman). Pilihan laki-laki mengganti field jenis
    // kelamin/gerakan/personality-nya saja.
    private fun convertPedsMeta(name: String, female: Boolean): String {
        var meta = """<?xml version="1.0" encoding="UTF-8"?>
<CPedModelInfo__InitDataList>
   <InitDatas>
      <Item>
      <Name>$name</Name>
      <PropsName>null</PropsName>
      <ClipDictionaryName>move_f@multiplayer</ClipDictionaryName>
      <BlendShapeFileName>null</BlendShapeFileName>
      <ExpressionSetName>expr_set_mp_f_freemode_01</ExpressionSetName>
      <ExpressionDictionaryName>null</ExpressionDictionaryName>
      <ExpressionName>null</ExpressionName>
      <Pedtype>CIVFEMALE</Pedtype>
      <MovementClipSet>MOVE_F@MULTIPLAYER</MovementClipSet>
      <MovementClipSets/>
      <StrafeClipSet>MOVE_PED_STRAFING</StrafeClipSet>
      <MovementToStrafeClipSet>MOVE_PED_TO_STRAFE</MovementToStrafeClipSet>
      <InjuredStrafeClipSet>MOVE_STRAFE_INJURED</InjuredStrafeClipSet>
      <FullBodyDamageClipSet>DAM_KO</FullBodyDamageClipSet>
      <AdditiveDamageClipSet>DAM_AD</AdditiveDamageClipSet>
      <DefaultGestureClipSet>ANIM_GROUP_GESTURE_M_GENERIC</DefaultGestureClipSet>
      <FacialClipsetGroupName>facial_clipset_group_gen_male</FacialClipsetGroupName>
      <DefaultVisemeClipSet>ANIM_GROUP_VISEMES_M_LO</DefaultVisemeClipSet>
      <SidestepClipSet>CLIP_SET_ID_INVALID</SidestepClipSet>
      <PoseMatcherName>Male</PoseMatcherName>
      <PoseMatcherProneName>Male_prone</PoseMatcherProneName>
      <GetupSetHash>NMBS_SLOW_GETUPS</GetupSetHash>
      <CreatureMetadataName>null</CreatureMetadataName>
      <DecisionMakerName>Gang</DecisionMakerName>
      <MotionTaskDataSetName>STANDARD_PED</MotionTaskDataSetName>
      <DefaultTaskDataSetName>STANDARD_PED</DefaultTaskDataSetName>
      <PedCapsuleName>STANDARD_PLAYER_MALE</PedCapsuleName>
      <PedLayoutName/>
      <PedComponentSetName/>
      <PedComponentClothName/>
      <PedIKSettingsName/>
      <TaskDataName/>
      <IsStreamedGfx value="false"/>
      <AmbulanceShouldRespondTo value="true"/>
      <CanRideBikeWithNoHelmet value="false"/>
      <CanSpawnInCar value="true"/>
      <IsHeadBlendPed value="false"/>
      <bOnlyBulkyItemVariations value="false"/>
      <RelationshipGroup>AMBIENT_GANG_LOST</RelationshipGroup>
      <NavCapabilitiesName>STANDARD_PED</NavCapabilitiesName>
      <PerceptionInfo>DEFAULT_PERCEPTION</PerceptionInfo>
      <DefaultBrawlingStyle>BS_AI</DefaultBrawlingStyle>
      <DefaultUnarmedWeapon>WEAPON_UNARMED</DefaultUnarmedWeapon>
      <Personality>MP_F_Freemode</Personality>
      <CombatInfo>Gang</CombatInfo>
      <VfxInfoName>VFXPEDINFO_HUMAN_GENERIC</VfxInfoName>
      <AmbientClipsForFlee>FLEE</AmbientClipsForFlee>
      <Radio1>RADIO_GENRE_PUNK</Radio1>
      <Radio2>RADIO_GENRE_MODERN_ROCK</Radio2>
      <FUpOffset value="0.00000000"/>
      <RUpOffset value="0.00000000"/>
      <FFrontOffset value="0.00000000"/>
      <RFrontOffset value="0.14700000"/>
      <MinActivationImpulse value="20.00000000"/>
      <Stubble value="0.00000000"/>
      <HDDist value="0.00000000"/>
      <TargetingThreatModifier value="1.00000000"/>
      <KilledPerceptionRangeModifer value="-1.00000000"/>
      <Sexiness/>
      <Age value="0"/>
      <MaxPassengersInCar value="0"/>
      <ExternallyDrivenDOFs/>
      <PedVoiceGroup>SILENT_MP_PVG</PedVoiceGroup>
      <AnimalAudioObject/>
      <AbilityType>SAT_NONE</AbilityType>
      <ThermalBehaviour>TB_WARM</ThermalBehaviour>
      <SuperlodType>LODType_SuperLOD</SuperlodType>
      <ScenarioPopStreamingSlot>SCENARIO_POP_STREAMING_NORMAL</ScenarioPopStreamingSlot>
      <DefaultSpawningPreference>DSP_NORMAL</DefaultSpawningPreference>
      <DefaultRemoveRangeMultiplier value="1.00000000"/>
      <AllowCloseSpawning value="false"/>
    </Item>
   </InitDatas>
</CPedModelInfo__InitDataList>
"""
        if (!female) {
            meta = meta
                .replace("move_f@multiplayer", "move_m@multiplayer")
                .replace(
                    "expr_set_mp_f_freemode_01",
                    "expr_set_mp_m_freemode_01"
                )
                .replace("CIVFEMALE", "CIVMALE")
                .replace("MOVE_F@MULTIPLAYER", "MOVE_M@MULTIPLAYER")
                .replace("MP_F_Freemode", "MP_M_Freemode")
        }
        return meta
    }

    /** Buat dlc.rpf di cache dan verifikasi dibaca balik. */
    private fun buildConvertDlcFile(name: String): File {
        val stamp = System.nanoTime()
        val inner = File(cacheDir, "convert_${stamp}_$name.rpf")
        val contentFile = File(cacheDir, "convert_${stamp}_content.xml")
        val setupFile = File(cacheDir, "convert_${stamp}_setup2.xml")
        val metaFile = File(cacheDir, "convert_${stamp}_peds.meta")
        val outer = File(cacheDir, "convert_${stamp}_dlc.rpf")
        try {
            val innerFiles = linkedMapOf<String, File>()
            for (ext in listOf("ydd", "yft", "ymt", "ytd")) {
                convertFiles[ext]?.let { innerFiles["$name.$ext"] = it }
            }
            ParcelFileDescriptor.open(
                inner, ParcelFileDescriptor.MODE_CREATE or
                    ParcelFileDescriptor.MODE_READ_WRITE or
                    ParcelFileDescriptor.MODE_TRUNCATE
            ).use { pfd -> Rpf7Writer.create(pfd, innerFiles) }
            contentFile.writeText(convertContentXml(name))
            setupFile.writeText(convertSetup2Xml(name))
            metaFile.writeText(convertPedsMeta(name, convertFemale))
            ParcelFileDescriptor.open(
                outer, ParcelFileDescriptor.MODE_CREATE or
                    ParcelFileDescriptor.MODE_READ_WRITE or
                    ParcelFileDescriptor.MODE_TRUNCATE
            ).use { pfd ->
                Rpf7Writer.create(
                    pfd,
                    linkedMapOf(
                        "android/models/cdimages/$name.rpf" to inner,
                        "common/data/peds.meta" to metaFile,
                        "content.xml" to contentFile,
                        "setup2.xml" to setupFile
                    )
                )
            }
            // Verifikasi baca balik: struktur luar dan dalam utuh.
            val outerParsed = ParcelFileDescriptor.open(
                outer, ParcelFileDescriptor.MODE_READ_ONLY
            ).use { Rpf7Archive.parse(it, outer.length()) }
            val outerPaths = outerParsed.entries
                .map { it.displayPath }.toSet()
            require(
                "content.xml" in outerPaths &&
                    "setup2.xml" in outerPaths &&
                    "common/data/peds.meta" in outerPaths &&
                    "android/models/cdimages/$name.rpf" in outerPaths
            ) { "Hasil dlc.rpf tidak lengkap saat dibaca balik." }
            val innerParsed = ParcelFileDescriptor.open(
                inner, ParcelFileDescriptor.MODE_READ_ONLY
            ).use { Rpf7Archive.parse(it, inner.length()) }
            val innerNames = innerParsed.entries.map { it.name }.toSet()
            for (ext in innerFiles.keys) {
                require(ext in innerNames) {
                    "File $ext hilang dari arsip ped hasil konversi."
                }
            }
            return outer
        } catch (e: Throwable) {
            outer.delete()
            throw e
        } finally {
            inner.delete()
            contentFile.delete()
            setupFile.delete()
            metaFile.delete()
        }
    }

    private fun showConvertResultDialog(name: String, whereText: String) {
        val body = TrTextView(this).apply {
            text = whereText + "\n\n" +
                "Langkah berikutnya:\n" +
                "1. Backup dulu dlclist.xml aslimu.\n" +
                "2. Tambahkan baris ini di dlclist.xml:\n" +
                "<Item>dlcpacks:/$name/</Item>\n" +
                "3. Di game, ped-nya dipanggil dengan nama $name."
            textSize = 14f
            setTextColor(Theme.c(242, 243, 247))
            setPadding(dp(20), dp(8), dp(20), dp(8))
            setTextIsSelectable(true)
        }
        darkAlertBuilder()
            .setTitle("✅ dlc.rpf selesai dibuat")
            .setView(ScrollView(this).apply { addView(body) })
            .setPositiveButton("TUTUP", null)
            .create().showDark()
    }

    private fun saveConvertDlcToUri(uri: Uri) {
        val name = convertPedNameOrNull() ?: return
        showPrepareProgress("Membuat dlc.rpf…", 1, 1, "$name/dlc.rpf")
        worker.execute {
            var built: File? = null
            try {
                built = buildConvertDlcFile(name)
                val out = contentResolver.openOutputStream(uri, "wt")
                    ?: throw IllegalStateException(
                        "File tujuan tidak dapat dibuat."
                    )
                out.use { output ->
                    built.inputStream().buffered(1024 * 1024).use { input ->
                        input.copyTo(output, 1024 * 1024)
                    }
                }
                val size = built.length()
                runOnUiThread {
                    hideProgress()
                    showConvertResultDialog(
                        name,
                        "dlc.rpf ped $name tersimpan (" +
                            formatSize(size) + "). Taruh file ini di " +
                            "dalam folder dlcpacks/$name/ " +
                            "(buat folder $name di dlcpacks bila belum ada)."
                    )
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    hideProgress()
                    toast(describeError("Konversi dlc.rpf gagal", e))
                }
            } finally {
                built?.delete()
            }
        }
    }

    private fun saveConvertDlcToTree(treeUri: Uri) {
        val name = convertPedNameOrNull() ?: return
        showPrepareProgress("Membuat dlc.rpf…", 1, 1, "$name/dlc.rpf")
        worker.execute {
            var built: File? = null
            try {
                built = buildConvertDlcFile(name)
                val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val rootDocUri = DocumentsContract
                    .buildDocumentUriUsingTree(treeUri, rootDocId)
                fun findChild(parentDocId: String, childName: String): Pair<String, String>? {
                    val childrenUri = DocumentsContract
                        .buildChildDocumentsUriUsingTree(treeUri, parentDocId)
                    contentResolver.query(
                        childrenUri,
                        arrayOf(
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            DocumentsContract.Document.COLUMN_MIME_TYPE
                        ),
                        null, null, null
                    )?.use { cursor ->
                        while (cursor.moveToNext()) {
                            if ((cursor.getString(1) ?: "")
                                    .equals(childName, ignoreCase = true)
                            ) {
                                return (cursor.getString(0) ?: "") to
                                    (cursor.getString(2) ?: "")
                            }
                        }
                    }
                    return null
                }
                val folder = findChild(rootDocId, name)
                val folderDocId: String
                if (folder == null) {
                    val created = DocumentsContract.createDocument(
                        contentResolver, rootDocUri,
                        DocumentsContract.Document.MIME_TYPE_DIR, name
                    ) ?: throw IllegalStateException(
                        "Folder $name tidak dapat dibuat di folder " +
                            "yang dipilih."
                    )
                    folderDocId = DocumentsContract.getDocumentId(created)
                } else {
                    require(
                        folder.second ==
                            DocumentsContract.Document.MIME_TYPE_DIR
                    ) {
                        "Di folder yang dipilih sudah ada file bernama " +
                            "$name, bukan folder. Ganti nama ped atau " +
                            "pindahkan file itu dulu."
                    }
                    folderDocId = folder.first
                }
                val folderDocUri = DocumentsContract
                    .buildDocumentUriUsingTree(treeUri, folderDocId)
                val existing = findChild(folderDocId, "dlc.rpf")
                val targetUri = if (existing == null) {
                    DocumentsContract.createDocument(
                        contentResolver, folderDocUri,
                        "application/octet-stream", "dlc.rpf"
                    ) ?: throw IllegalStateException(
                        "File dlc.rpf tidak dapat dibuat di folder $name."
                    )
                } else {
                    DocumentsContract.buildDocumentUriUsingTree(
                        treeUri, existing.first
                    )
                }
                val out = contentResolver.openOutputStream(targetUri, "wt")
                    ?: throw IllegalStateException(
                        "File dlc.rpf tujuan tidak dapat ditulis."
                    )
                out.use { output ->
                    built.inputStream().buffered(1024 * 1024).use { input ->
                        input.copyTo(output, 1024 * 1024)
                    }
                }
                val size = built.length()
                val replaced = existing != null
                runOnUiThread {
                    hideProgress()
                    showConvertResultDialog(
                        name,
                        "Folder $name/dlc.rpf " +
                            (if (replaced) "sudah ditimpa" else "sudah dibuat") +
                            " di folder yang kamu pilih (" +
                            formatSize(size) + "). Pastikan folder yang " +
                            "dipilih tadi adalah folder dlcpacks game."
                    )
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    hideProgress()
                    toast(describeError("Konversi dlc.rpf gagal", e))
                }
            } finally {
                built?.delete()
            }
        }
    }

    // ---------- MENU EDITOR 3D TERPISAH (v0.7.91) ----------

    private fun setEditor3dMode(enabled: Boolean) {
        setMainMode(if (enabled) 2 else 0)
    }

    /** Mode menu utama: 0 RPF Editor, 1 Konversi, 2 Editor 3D. */
    private fun setMainMode(mode: Int) {
        mainMode = mode
        editor3dMode = mode == 2
        convertMode = mode == 1
        if (::editor3dContainer.isInitialized) {
            editor3dContainer.visibility =
                if (mode == 2) View.VISIBLE else View.GONE
        }
        if (::convertContainer.isInitialized) {
            convertContainer.visibility =
                if (mode == 1) View.VISIBLE else View.GONE
        }
        rpfOnlyViews.forEach {
            it.visibility = if (mode == 0) View.VISIBLE else View.GONE
        }
        if (mode == 0) {
            // Breadcrumb dan status kosong tetap tersembunyi
            // agar layar bersih seperti contoh.
            if (::info.isInitialized) {
                info.visibility =
                    if (info.text.isNullOrBlank()) View.GONE
                    else View.VISIBLE
            }
            renderBreadcrumb()
        }
        refreshMainChrome()
        if (mode == 2) refreshEditor3dList()
        if (mode == 1) {
            refreshConvertStatus()
            refreshConvertGenderChips()
        }
    }

    // Kartu daftar Editor 3D: ikon, nama, dan keterangan sama
    // seperti kartu daftar isi RPF Editor (permintaan Yudha).
    private fun makeEditor3dCard(
        entry: Rpf7Entry, actionLabel: String, action: () -> Unit
    ): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(
                Theme.c(26, 30, 40), 16, Theme.c(38, 44, 58)
            )
            setPadding(dp(12), dp(11), dp(12), dp(11))
            minimumHeight = dp(66)
            isClickable = true
            isFocusable = true
            contentDescription = "$actionLabel ${entry.displayPath}"
            setOnClickListener { action() }
        }
        val (glyph, iconBg) = entryIcon(entry.name, entry.kind)
        card.addView(TrTextView(this).apply {
            text = glyph
            textSize = if (glyph.length > 1) 13f else 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.c(221, 214, 254))
            gravity = Gravity.CENTER
            background = roundedBg(iconBg, 12)
            contentDescription = entryTypeLabel(entry.name, entry.kind)
        }, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            marginEnd = dp(11)
        })
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        texts.addView(TrTextView(this).apply {
            text = entry.name
            textSize = 15.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        texts.addView(TrTextView(this).apply {
            text = entryTypeLabel(entry.name, entry.kind) + " · " +
                formatSize(
                    if (entry.kind == RpfEntryKind.RESOURCE) {
                        entry.storedSize
                    } else if (entry.uncompressedSize > 0L) {
                        entry.uncompressedSize
                    } else entry.storedSize
                ) + " · " + entry.displayPath
            textSize = 12.5f
            setTextColor(Theme.c(139, 148, 167))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        card.addView(texts, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        card.addView(TrTextView(this).apply {
            text = "›"; textSize = 20f
            setTextColor(Theme.c(100, 116, 139))
            gravity = Gravity.CENTER
            setPadding(dp(6), 0, dp(2), 0)
        })
        card.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(7) }
        return card
    }

    private fun refreshEditor3dList() {
        if (!::editor3dList.isInitialized) return
        editor3dList.removeAllViews()
        val parsed = archive
        if (parsed == null) {
            editor3dStatus.text =
                "Belum ada arsip dibuka. Tekan Buka RPF kendaraan / ped, " +
                "pilih dlc.rpf kendaraan atau ped kamu."
            return
        }
        val yfts = parsed.entries.filter {
            it.kind == RpfEntryKind.RESOURCE &&
                (it.name.lowercase(Locale.US).endsWith(".yft") ||
                    it.name.lowercase(Locale.US).endsWith(".ydd"))
        }.sortedBy { it.displayPath.lowercase(Locale.US) }
        val ytds = parsed.entries.filter {
            it.kind == RpfEntryKind.RESOURCE &&
                it.name.lowercase(Locale.US).endsWith(".ytd")
        }.sortedBy { it.displayPath.lowercase(Locale.US) }
        val nested = parsed.entries.filter {
            it.kind == RpfEntryKind.BINARY &&
                it.name.lowercase(Locale.US).endsWith(".rpf")
        }.sortedBy { it.displayPath.lowercase(Locale.US) }
        // v0.7.91 permintaan Yudha: dlc.rpf dibaca otomatis
        // sampai ke vehicles.rpf di dalamnya, tidak perlu ketuk
        // arsip di dalam arsip satu per satu. Sekali per arsip
        // induk supaya tombol kembali tidak terjebak membuka lagi.
        if (editor3dMode && yfts.isEmpty() && nested.isNotEmpty()) {
            val key = System.identityHashCode(parsed)
            if (key !in editor3dAutoOpened) {
                editor3dAutoOpened.add(key)
                val target = nested.firstOrNull {
                    it.name.equals("vehicles.rpf", ignoreCase = true)
                } ?: nested.firstOrNull {
                    it.displayPath.contains("vehicle", ignoreCase = true)
                } ?: nested.singleOrNull()
                if (target != null) {
                    editor3dStatus.text =
                        "Membaca isi dlc otomatis: membuka " +
                        target.displayPath + "…"
                    openNestedArchive(target)
                    return
                }
            }
        }
        if (yfts.isEmpty() && ytds.isEmpty() && nested.isEmpty()) {
            editor3dStatus.text =
                "Tidak ada file .yft/.ydd di arsip ini. Buka dlc.rpf " +
                "kendaraan atau ped, modelnya biasanya di arsip di dalamnya."
            return
        }
        editor3dStatus.text =
            "${yfts.size} file model .yft/.ydd, ${ytds.size} tekstur " +
            ".ytd" +
            (if (nested.isNotEmpty()) {
                ", ${nested.size} arsip .rpf di dalam"
            } else "") +
            ". Ketuk .yft/.ydd untuk melihat 3D full dengan teksturnya, " +
            "ketuk .ytd untuk mengedit isi teksturnya:"
        yfts.take(200).forEach { entry ->
            editor3dList.addView(makeEditor3dCard(entry, "Lihat 3D") {
                openModelViewer(entry)
            })
        }
        ytds.take(200).forEach { entry ->
            editor3dList.addView(
                makeEditor3dCard(entry, "Edit isi tekstur") {
                    openYtdEditor(entry, null)
                }
            )
        }
        nested.take(100).forEach { entry ->
            editor3dList.addView(makeEditor3dCard(entry, "Buka arsip") {
                openNestedArchive(entry)
            })
        }
        appendEditor3dParts(parsed)
    }

    // Part dari arsip .rpf lain di arsip induk (mis.
    // x64/vehiclemods/skyline_mods.rpf saat yang dibuka
    // vehicles.rpf). Dipindai di worker, hasilnya di-cache
    // per susunan arsip supaya daftar tidak memindai ulang.
    private fun appendEditor3dParts(parsed: Rpf7Archive) {
        if (archiveStack.isEmpty()) return
        val parentNested = mutableListOf<Pair<Int, Rpf7Entry>>()
        for ((levelIndex, level) in archiveStack.withIndex()) {
            val childPath = if (levelIndex == archiveStack.lastIndex) {
                currentParentEntryPath
            } else {
                archiveStack[levelIndex + 1].parentEntryPath
            }
            for (e in level.archive.entries) {
                if (e.kind == RpfEntryKind.BINARY &&
                    e.name.lowercase(Locale.US).endsWith(".rpf") &&
                    e.displayPath != childPath
                ) parentNested.add(levelIndex to e)
            }
        }
        if (parentNested.isEmpty()) return
        val key = (archiveStack.map {
            System.identityHashCode(it.archive)
        } + System.identityHashCode(parsed)).joinToString("|")
        if (editor3dPartsCacheKey == key) {
            if (editor3dPartsCache.isEmpty()) return
            editor3dList.addView(TrTextView(this).apply {
                text = "Part kendaraan dari arsip modifikasi " +
                    "(${editor3dPartsCache.size} part):"
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Theme.text())
                setPadding(dp(2), dp(12), dp(2), dp(8))
            })
            editor3dPartsCache.take(300).forEach { part ->
                editor3dList.addView(
                    makeEditor3dCard(part.partEntry, "Lihat 3D part") {
                        openEditor3dPart(part)
                    }
                )
            }
            return
        }
        if (editor3dPartsScanningKey == key) return
        editor3dPartsScanningKey = key
        val levelsSnap = archiveStack.map {
            Triple(it.archive, it.sourceFile,
                LinkedHashMap(it.stagedReplacements))
        }
        val topUriSnap = selectedUri
        worker.execute {
            val parts = mutableListOf<Editor3dPart>()
            try {
                for ((levelIndex, nestedEntry) in
                    parentNested.take(20)
                ) {
                    if (parts.size >= 300) break
                    var tempNested: File? = null
                    try {
                        tempNested = File(
                            cacheDir,
                            "editor3d_parts_" +
                                System.nanoTime() + ".rpf"
                        )
                        val stagedNested = levelsSnap[levelIndex]
                            .third[nestedEntry.displayPath]
                        if (stagedNested != null &&
                            stagedNested.isFile
                        ) {
                            FileInputStream(stagedNested).use {
                                input ->
                                tempNested.outputStream()
                                    .buffered(1024 * 1024)
                                    .use { out ->
                                        input.copyTo(
                                            out, 1024 * 1024
                                        )
                                    }
                            }
                        } else {
                            val src = levelsSnap[levelIndex]
                                .second?.let {
                                    ParcelFileDescriptor.open(
                                        it,
                                        ParcelFileDescriptor
                                            .MODE_READ_ONLY
                                    )
                                } ?: (topUriSnap?.let {
                                    contentResolver
                                        .openFileDescriptor(it, "r")
                                } ?: continue)
                            src.use { pfd ->
                                tempNested.outputStream()
                                    .buffered(1024 * 1024)
                                    .use { out ->
                                        Rpf7Archive.extractBinary(
                                            pfd, nestedEntry, out
                                        )
                                    }
                            }
                        }
                        val parsedNested =
                            ParcelFileDescriptor.open(
                                tempNested,
                                ParcelFileDescriptor.MODE_READ_ONLY
                            ).use { pfd ->
                                Rpf7Archive.parse(
                                    pfd, tempNested.length()
                                )
                            }
                        for (e in parsedNested.entries) {
                            if (e.kind ==
                                RpfEntryKind.RESOURCE &&
                                e.name.lowercase(Locale.US)
                                    .endsWith(".yft")
                            ) {
                                parts.add(
                                    Editor3dPart(
                                        e, levelIndex, nestedEntry
                                    )
                                )
                            }
                        }
                    } catch (_: Throwable) {
                        // Arsip part gagal dibaca: lewati.
                    } finally {
                        tempNested?.delete()
                    }
                }
            } catch (_: Throwable) {
                // Pemindaian part gagal: daftar utama tetap ada.
            }
            runOnUiThread {
                if (editor3dPartsScanningKey == key) {
                    editor3dPartsScanningKey = null
                }
                // Hanya pakai hasil bila susunan arsip masih sama.
                val nowKey = (archiveStack.map {
                    System.identityHashCode(it.archive)
                } + System.identityHashCode(archive))
                    .joinToString("|")
                if (nowKey == key && editor3dMode) {
                    editor3dPartsCacheKey = key
                    editor3dPartsCache = parts
                        .sortedBy {
                            it.partEntry.displayPath
                                .lowercase(Locale.US)
                        }
                    refreshEditor3dList()
                }
            }
        }
    }

    private fun openEditor3dPart(part: Editor3dPart) {
        if (blockedByAutoRebuild()) return
        val stagedAbove = hasStagedChanges() ||
            archiveStack.drop(part.levelIndex + 1).any {
                it.stagedReplacements.isNotEmpty() ||
                    it.stagedAdditions.isNotEmpty() ||
                    it.stagedDeletions.isNotEmpty()
            }
        if (stagedAbove) {
            toast(
                "Simpan dulu perubahan di arsip ini sebelum " +
                    "membuka part dari arsip modifikasi."
            )
            return
        }
        pendingEditor3dPart = part.partEntry.displayPath
        while (archiveStack.size > part.levelIndex) {
            doNavigateToParent(null)
        }
        openNestedArchive(part.archiveEntry)
    }

    private fun extractModelEntry(entry: Rpf7Entry?) {
        if (entry == null) {
            toast("Tekstur pasangan .ytd tidak ditemukan di folder ini.")
            return
        }
        if (entry.encrypted) {
            toast("Resource terenkripsi belum didukung.")
            return
        }
        closeModelViewer()
        pendingExtract = entry
        saveExtracted.launch(entry.name)
    }

    private fun replaceModelEntry(entry: Rpf7Entry?) {
        if (entry == null) {
            toast("Tekstur pasangan .ytd tidak ditemukan di folder ini.")
            return
        }
        if (entry.encrypted) {
            toast("Resource terenkripsi belum didukung.")
            return
        }
        closeModelViewer()
        pendingReplacement = entry
        chooseReplacement.launch(arrayOf("*/*"))
    }

    // ---------- PENAMPIL 3D .YFT (v0.7.92 uji) ----------

    private fun closeModelViewer() {
        if (::modelContainer.isInitialized) {
            modelContainer.visibility = View.GONE
        }
        if (::modelGlView.isInitialized) modelGlView.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::modelContainer.isInitialized &&
            modelContainer.visibility == View.VISIBLE &&
            ::modelGlView.isInitialized
        ) modelGlView.onResume()
    }

    override fun onPause() {
        if (::modelGlView.isInitialized) modelGlView.onPause()
        super.onPause()
    }

    private fun updateModelColorLiveryButtons() {
        if (modelIsPed) {
            modelColorButton?.text = "👕 Baju " +
                "${modelPedModelIndex + 1}/" +
                "${maxOf(1, modelPedModelCount)}"
            modelLiveryButton?.text = "🎨 Warna " +
                "${modelPedTextureIndex + 1}/" +
                "${maxOf(1, modelPedTextureCount)}"
        } else {
            modelColorButton?.text = "🎨 Warna " +
                "${modelPaintIndex + 1}/" +
                "${maxOf(1, modelPaintCombos.size)}"
            modelLiveryButton?.text = "🖼 Livery " +
                "${modelLiveryIndex + 1}/" +
                "${maxOf(1, modelLiveryTextures.size)}"
        }
    }

    private fun openModelViewer(entry: Rpf7Entry) {
        if (blockedByAutoRebuild()) return
        if (entry.encrypted) return toast("Entry terenkripsi belum didukung.")
        if (stagedDeletions.any {
                entry.displayPath == it ||
                    entry.displayPath.startsWith("$it/")
            }
        ) return toast("File ini ditandai untuk dihapus.")
        val archiveSnap = archive
        val nestedSource = currentArchiveFile
        val topUri = selectedUri
        val stagedYft = stagedReplacements[entry.displayPath]
        val base = entry.name
            .removeSuffix(".yft").removeSuffix(".YFT")
            .removeSuffix(".ydd").removeSuffix(".YDD")
        val modelExt = if (entry.name.lowercase(Locale.US)
                .endsWith(".ydd")
            ) ".ydd" else ".yft"
        modelExtractButton?.text = "⇩ Ekstrak $modelExt"
        modelReplaceButton?.text = "⇄ Replace $modelExt"
        val pairNames = listOf(
            "$base.ytd",
            base.removeSuffix("_hi") + ".ytd",
            base.removeSuffix("_hi") + "+hi.ytd"
        )
        modelEntry = entry
        val pairEntry = archiveSnap?.entries?.firstOrNull { e ->
            e.path == entry.path &&
                pairNames.any { it.equals(e.name, ignoreCase = true) }
        }
        modelPairEntry = pairEntry
        // v0.7.92 permintaan Yudha: semua file .ytd otomatis
        // terbaca, semua teksturnya terlihat, tidak hanya
        // livery. Pengumpulan .ytd sekarang menyeluruh:
        // arsip yang dibuka (semua folder), arsip .rpf di
        // dalamnya (mis. vehiclemods), dan arsip induk sampai
        // dlc.rpf teratas beserta .rpf di dalamnya. Urutan:
        // pasangan kendaraan dulu, lalu +hi, lalu .ytd lain,
        // vehshare terakhir; nama tekstur yang sama yang
        // pertama menang di YftModel.parse.
        val levelSnaps = archiveStack.map {
            Triple(it.archive, it.sourceFile,
                LinkedHashMap(it.stagedReplacements))
        }
        val currentStaged = LinkedHashMap(stagedReplacements)
        fun readEntryFrom(
            source: File?, e: Rpf7Entry, staged: File?
        ): ByteArray {
            if (staged != null && staged.isFile) {
                require(staged.length() <= 256L * 1024 * 1024) {
                    "File lebih dari 256 MB, terlalu besar untuk penampil 3D."
                }
                return staged.readBytes()
            }
            require(e.storedSize <= 256L * 1024 * 1024) {
                "File lebih dari 256 MB, terlalu besar untuk penampil 3D."
            }
            val temp = File(cacheDir, "model3d_${System.nanoTime()}.bin")
            try {
                FileOutputStream(temp).use { out ->
                    if (source != null) {
                        ParcelFileDescriptor.open(
                            source, ParcelFileDescriptor.MODE_READ_ONLY
                        ).use { pfd -> Rpf7Archive.extractEntry(pfd, e, out) }
                    } else if (topUri != null) {
                        (contentResolver.openFileDescriptor(topUri, "r")
                            ?: throw IllegalStateException(
                                "Sumber arsip tidak dapat dibuka."
                            )).use { pfd ->
                            Rpf7Archive.extractEntry(pfd, e, out)
                        }
                    } else throw IllegalStateException(
                        "Sumber arsip tidak tersedia."
                    )
                }
                return temp.readBytes()
            } finally { temp.delete() }
        }
        fun readEntry(e: Rpf7Entry, staged: File?): ByteArray =
            readEntryFrom(nestedSource, e, staged)
        info.text = "Membuka penampil 3D: ${entry.displayPath}…"
        showProgress("Membaca ${entry.name}…")
        if (::modelGlView.isInitialized) modelGlView.clearModel()
        worker.execute {
            try {
                val yftBytes = readEntry(entry, stagedYft)
                val ytdBytesList = mutableListOf<ByteArray>()
                var ytdTotal = 0L
                val seenYtd = mutableSetOf<String>()
                val seenNested = mutableSetOf<String>()
                fun collectYtd(
                    arch: Rpf7Archive, source: File?,
                    staged: Map<String, File>, depth: Int,
                    isCurrent: Boolean
                ) {
                    if (depth > 3 || ytdBytesList.size >= 300 ||
                        ytdTotal > 256L * 1024 * 1024
                    ) return
                    val ytds = arch.entries.filter { e ->
                        e.kind == RpfEntryKind.RESOURCE &&
                            !e.encrypted &&
                            e.name.lowercase(Locale.US)
                                .endsWith(".ytd")
                    }.sortedBy { e ->
                        when {
                            isCurrent && pairEntry != null &&
                                e.index == pairEntry.index -> 0
                            e.name.contains("+hi", true) -> 1
                            e.name.equals(
                                "vehshare.ytd", ignoreCase = true
                            ) -> 3
                            else -> 2
                        }
                    }
                    for (ytdEntry in ytds) {
                        if (ytdBytesList.size >= 300 ||
                            ytdTotal > 256L * 1024 * 1024
                        ) break
                        val key = ytdEntry.displayPath.lowercase(
                            Locale.US
                        ) + "|" + ytdEntry.storedSize
                        if (!seenYtd.add(key)) continue
                        try {
                            val bytes = readEntryFrom(
                                source, ytdEntry,
                                staged[ytdEntry.displayPath]
                            )
                            if (ytdTotal + bytes.size <=
                                256L * 1024 * 1024
                            ) {
                                ytdBytesList.add(bytes)
                                ytdTotal += bytes.size
                            }
                        } catch (_: Throwable) {
                            // Satu .ytd gagal: lanjut yang lain.
                        }
                    }
                    // Arsip .rpf di dalam arsip ini (vehiclemods
                    // dan sejenisnya) ikut dibaca .ytd-nya.
                    // Arsip bersarang raksasa (mis. vehicles.rpf
                    // Dyfurai 286 MB di dlc induk) tidak disalin
                    // dan dipindai ulang: .ytd-nya sudah terbaca
                    // dari arsip kendaraan yang dibuka, menyalin
                    // ratusan MB ke cache membuat mobil besar
                    // tidak bisa dibuka 3D sama sekali.
                    val nestedRpfs = arch.entries.filter { e ->
                        e.kind == RpfEntryKind.BINARY &&
                            e.name.lowercase(Locale.US)
                                .endsWith(".rpf") &&
                            e.uncompressedSize <=
                                64L * 1024 * 1024
                    }
                    for (nestedEntry in nestedRpfs) {
                        if (seenNested.size >= 50) break
                        val nKey = nestedEntry.name.lowercase(
                            Locale.US
                        ) + "|" + nestedEntry.uncompressedSize
                        if (!seenNested.add(nKey)) continue
                        var tempNested: File? = null
                        try {
                            tempNested = File(
                                cacheDir,
                                "model3d_nested_" +
                                    System.nanoTime() + ".rpf"
                            )
                            val stagedNested =
                                staged[nestedEntry.displayPath]
                            if (stagedNested != null &&
                                stagedNested.isFile
                            ) {
                                FileInputStream(stagedNested).use {
                                    input ->
                                    tempNested.outputStream()
                                        .buffered(1024 * 1024)
                                        .use { out ->
                                            input.copyTo(
                                                out, 1024 * 1024
                                            )
                                        }
                                }
                            } else {
                                val src = source?.let {
                                    ParcelFileDescriptor.open(
                                        it,
                                        ParcelFileDescriptor
                                            .MODE_READ_ONLY
                                    )
                                } ?: (topUri?.let {
                                    contentResolver
                                        .openFileDescriptor(it, "r")
                                } ?: throw IllegalStateException(
                                    "Sumber arsip tidak tersedia."
                                ))
                                src.use { pfd ->
                                    tempNested.outputStream()
                                        .buffered(1024 * 1024)
                                        .use { out ->
                                            Rpf7Archive
                                                .extractBinary(
                                                    pfd, nestedEntry,
                                                    out
                                                )
                                        }
                                }
                            }
                            val parsedNested =
                                ParcelFileDescriptor.open(
                                    tempNested,
                                    ParcelFileDescriptor
                                        .MODE_READ_ONLY
                                ).use { pfd ->
                                    Rpf7Archive.parse(
                                        pfd, tempNested.length()
                                    )
                                }
                            collectYtd(
                                parsedNested, tempNested,
                                emptyMap(), depth + 1, false
                            )
                        } catch (_: Throwable) {
                            // Arsip di dalam gagal dibaca:
                            // lanjut yang lain.
                        } finally {
                            tempNested?.delete()
                        }
                    }
                }
                if (archiveSnap != null) {
                    collectYtd(
                        archiveSnap, nestedSource,
                        currentStaged, 0, true
                    )
                }
                // Arsip induk sampai dlc teratas, terdekat dulu.
                for (level in levelSnaps.asReversed()) {
                    collectYtd(
                        level.first, level.second,
                        level.third, 0, false
                    )
                }
                // Semua kombinasi warna cat dari
                // carvariations.meta dlc ini untuk model ini
                // (primer, sekunder, warna roda), plus
                // jari-jari roda dari vehicles.meta
                // (wheelScale). Tombol Warna di penampil
                // mengganti kombinasi tanpa membaca ulang
                // model; contoh fk8 kombinasinya hitam,
                // merah, biru, putih.
                val modelBase = base.removeSuffix("_hi")
                    .lowercase(Locale.US)
                val archivesToSearch = mutableListOf<
                    Triple<Rpf7Archive, File?,
                        Map<String, File>>>()
                if (archiveSnap != null) {
                    archivesToSearch.add(
                        Triple(
                            archiveSnap, nestedSource,
                            currentStaged
                        )
                    )
                }
                for (level in levelSnaps.asReversed()) {
                    archivesToSearch.add(
                        Triple(level.first, level.second,
                            level.third)
                    )
                }
                fun readMetaText(fileName: String): String? {
                    for ((arch, source, staged) in
                        archivesToSearch) {
                        val metaEntry = arch.entries.firstOrNull {
                            it.kind == RpfEntryKind.BINARY &&
                                it.name.equals(
                                    fileName, ignoreCase = true
                                )
                        } ?: continue
                        try {
                            return String(
                                readEntryFrom(
                                    source, metaEntry,
                                    staged[metaEntry.displayPath]
                                ),
                                Charsets.UTF_8
                            )
                        } catch (_: Throwable) { continue }
                    }
                    return null
                }
                val paintCombos: List<IntArray> = try {
                    val combos = mutableListOf<IntArray>()
                    val metaText = readMetaText(
                        "carvariations.meta"
                    )
                    if (metaText != null) {
                        val lower = metaText.lowercase(Locale.US)
                        var searchFrom = 0
                        while (true) {
                            val nameAt = lower.indexOf(
                                "<modelname>", searchFrom
                            )
                            if (nameAt < 0) break
                            val nameEnd = lower.indexOf(
                                "</modelname>", nameAt
                            )
                            if (nameEnd < 0) break
                            val modelName = lower.substring(
                                nameAt + 11, nameEnd
                            ).trim()
                            // Blok model ini sampai modelName
                            // berikutnya; semua <indices> di
                            // dalamnya adalah kombinasi warna.
                            val nextName = lower.indexOf(
                                "<modelname>", nameEnd
                            )
                            val blockEnd = if (nextName < 0)
                                metaText.length else nextName
                            if (modelName == modelBase) {
                                var at = nameEnd
                                while (true) {
                                    val indicesAt = lower.indexOf(
                                        "<indices", at
                                    )
                                    if (indicesAt < 0 ||
                                        indicesAt >= blockEnd
                                    ) break
                                    val indicesEnd = lower.indexOf(
                                        "</indices>", indicesAt
                                    )
                                    if (indicesEnd < 0) break
                                    val nums = Regex("-?\\d+")
                                        .findAll(
                                            metaText.substring(
                                                indicesAt, indicesEnd
                                            )
                                        ).map {
                                            it.value.toIntOrNull()
                                        }.filterNotNull().toList()
                                    if (nums.isNotEmpty()) {
                                        combos.add(intArrayOf(
                                            vehiclePaintRgb(nums[0]),
                                            vehiclePaintRgb(
                                                nums.getOrElse(1) {
                                                    nums[0]
                                                }
                                            ),
                                            vehiclePaintRgb(
                                                nums.getOrElse(3) { 0 }
                                            )
                                        ))
                                    }
                                    at = indicesEnd
                                }
                                if (combos.isNotEmpty()) break
                            }
                            searchFrom = nameEnd
                        }
                    }
                    combos
                } catch (_: Throwable) { emptyList() }
                val paintColorsRgb = paintCombos.firstOrNull()
                    ?.let { intArrayOf(it[0], it[1]) }
                val wheelColorRgb = paintCombos.firstOrNull()
                    ?.getOrElse(2) { -1 } ?: -1
                val wheelScales: FloatArray? = try {
                    val metaText = readMetaText("vehicles.meta")
                    var found: FloatArray? = null
                    if (metaText != null) {
                        val lower = metaText.lowercase(Locale.US)
                        var searchFrom = 0
                        while (found == null) {
                            val nameAt = lower.indexOf(
                                "<modelname>", searchFrom
                            )
                            if (nameAt < 0) break
                            val nameEnd = lower.indexOf(
                                "</modelname>", nameAt
                            )
                            if (nameEnd < 0) break
                            val modelName = lower.substring(
                                nameAt + 11, nameEnd
                            ).trim()
                            val nextName = lower.indexOf(
                                "<modelname>", nameEnd
                            )
                            val blockEnd = if (nextName < 0)
                                metaText.length else nextName
                            if (modelName == modelBase) {
                                val block = metaText.substring(
                                    nameEnd, blockEnd
                                )
                                fun scale(tag: String): Float? =
                                    Regex(
                                        "<" + tag +
                                            "\\s+value=\"([0-9.]+)\""
                                    ).find(block)?.groupValues
                                        ?.get(1)?.toFloatOrNull()
                                val front = scale("wheelScale")
                                if (front != null) {
                                    found = floatArrayOf(
                                        front,
                                        scale("wheelScaleRear")
                                            ?: front
                                    )
                                }
                            }
                            searchFrom = nameEnd
                        }
                    }
                    found
                } catch (_: Throwable) { null }
                val model = YftModel.parse(
                    yftBytes, ytdBytesList, paintColorsRgb,
                    wheelScales, wheelColorRgb
                )
                runOnUiThread {
                    hideProgress()
                    modelTitle.text = entry.name
                    modelPaintCombos = paintCombos
                    modelPaintIndex = 0
                    modelLiveryTextures = model.liveryTextures
                    modelLiveryIndex = 0
                    modelIsPed = model.isPed
                    modelPedModelCount = model.pedModelCount
                    modelPedModelIndex = 0
                    modelPedTextureCount =
                        model.pedTextureCount
                    modelPedTextureIndex = 0
                    updateModelColorLiveryButtons()
                    modelStatus.text =
                        "Geser: putar • Cubit: zoom • " +
                        "${model.visibleParts} bagian • " +
                        "${model.ytdTextureCount} tekstur .ytd terbaca" +
                        if (model.missingTextures.isNotEmpty())
                            " • ${model.missingTextures.size} tekstur bersama polos"
                        else ""
                    modelContainer.visibility = View.VISIBLE
                    modelGlView.onResume()
                    modelGlView.showModel(model)
                    info.text = "Penampil 3D: ${entry.displayPath}"
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    hideProgress()
                    val message = describeError(
                        "Tidak dapat membuka penampil 3D", e
                    )
                    info.text = message
                    toast(message)
                }
            }
        }
    }

    // ---------- EDITOR ISI .YTD (v15) ----------

    private fun openYtdEditor(entry: Rpf7Entry?, stagedPath: String?) {
        if (blockedByAutoRebuild()) return
        val displayPath = entry?.displayPath ?: stagedPath ?: return
        val name = entry?.name ?: displayPath.substringAfterLast('/')
        if (entry != null && entry.encrypted) {
            return toast("Entry terenkripsi belum didukung.")
        }
        if (stagedDeletions.any {
                displayPath == it || displayPath.startsWith("$it/")
            }
        ) {
            return toast(
                "File ini ditandai untuk dihapus. Batalkan perubahan dulu untuk mengeditnya."
            )
        }
        val stagedFile = if (stagedPath != null) {
            stagedAdditions[stagedPath]
        } else {
            stagedReplacements[displayPath]
        }
        val nestedSource = currentArchiveFile
        val topUri = selectedUri
        val cap = 256L * 1024 * 1024
        info.text = "Membuka isi .ytd: $displayPath…"
        showProgress("Membuka $name…")
        worker.execute {
            var temp: File? = null
            try {
                val bytes = when {
                    stagedFile != null && stagedFile.isFile -> {
                        require(stagedFile.length() <= cap) {
                            "File .ytd lebih dari 256 MB, terlalu besar untuk editor tekstur."
                        }
                        stagedFile.readBytes()
                    }
                    entry == null ->
                        throw IllegalStateException("File staged tidak ditemukan.")
                    entry.storedSize > cap ->
                        throw IllegalArgumentException(
                            "File .ytd lebih dari 256 MB, terlalu besar untuk editor tekstur."
                        )
                    else -> {
                        temp = File(cacheDir, "ytd_open_${System.nanoTime()}.ytd")
                        FileOutputStream(temp).use { out ->
                            if (nestedSource != null) {
                                ParcelFileDescriptor.open(
                                    nestedSource, ParcelFileDescriptor.MODE_READ_ONLY
                                ).use { pfd ->
                                    Rpf7Archive.extractEntry(pfd, entry, out)
                                }
                            } else if (topUri != null) {
                                (contentResolver.openFileDescriptor(topUri, "r")
                                    ?: throw IllegalStateException(
                                        "Sumber arsip tidak dapat dibuka."
                                    )).use { pfd ->
                                    Rpf7Archive.extractEntry(pfd, entry, out)
                                }
                            } else {
                                throw IllegalStateException("Sumber arsip tidak tersedia.")
                            }
                        }
                        temp.readBytes()
                    }
                }
                val doc = YtdFile.parse(bytes)
                runOnUiThread {
                    hideProgress()
                    ytdEntry = entry
                    ytdStagedPath = stagedPath
                    ytdDoc = doc
                    ytdDirty = false
                    suppressYtdSearchCallback = true
                    ytdSearchInput.setText("")
                    suppressYtdSearchCallback = false
                    ytdSearchQuery = ""
                    ytdVisibleLimit = 40
                    ytdInPlaceIndex = -1
                    ytdTitle.text = name
                    ytdPath.text = displayPath
                    ytdContainer.visibility = View.VISIBLE
                    renderYtdTextures()
                    info.text = "Mengedit isi .ytd: $displayPath"
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    hideProgress()
                    val message = describeError("Tidak dapat membuka isi .ytd", e)
                    info.text = message
                    toast(message)
                }
            } finally {
                temp?.delete()
            }
        }
    }

    /** Bebaskan bitmap thumbnail kartu yang sedang tampil. */
    private fun recycleYtdThumbs() {
        for (bitmap in ytdThumbBitmaps) {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
        ytdThumbBitmaps.clear()
    }

    private fun clearYtdSearch() {
        suppressYtdSearchCallback = true
        if (::ytdSearchInput.isInitialized) ytdSearchInput.setText("")
        suppressYtdSearchCallback = false
        ytdSearchQuery = ""
        ytdVisibleLimit = 40
        renderYtdTextures()
    }

    private fun renderYtdTextures() {
        val doc = ytdDoc ?: return
        val query = ytdSearchQuery
        val visible = doc.textures.withIndex().filter { (_, tex) ->
            query.isEmpty() || tex.name.contains(query, ignoreCase = true)
        }
        ytdStatus.text = if (Lang.en) {
            (if (query.isEmpty()) {
                "${doc.textures.size} texture(s)"
            } else {
                "Showing ${visible.size} of ${doc.textures.size} texture(s)"
            }) + if (ytdDirty) " · unsaved changes, press Save" else ""
        } else {
            (if (query.isEmpty()) {
                "${doc.textures.size} tekstur"
            } else {
                "Menampilkan ${visible.size} dari ${doc.textures.size} tekstur"
            }) + if (ytdDirty) {
                " · ada perubahan belum disimpan, tekan Simpan"
            } else ""
        }
        // Hanya 40 kartu pertama yang dibuat: membuat kartu +
        // thumbnail semua tekstur sekaligus (159 di skyline)
        // membuang RAM di HP kecil. Pencarian mempersempit daftar.
        ytdListContainer.removeAllViews()
        recycleYtdThumbs()
        val shown = visible.take(ytdVisibleLimit)
        shown.forEach { (index, tex) ->
            ytdListContainer.addView(makeTextureCard(index, tex))
        }
        if (visible.size > shown.size) {
            val remaining = visible.size - shown.size
            ytdListContainer.addView(makeButton(
                "Tampilkan lebih banyak tekstur (sisa $remaining)",
                accent = false
            ) {
                ytdVisibleLimit += 40
                renderYtdTextures()
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) })
        }
        if (visible.isEmpty()) {
            ytdListContainer.addView(TrTextView(this).apply {
                text = if (doc.textures.isEmpty()) {
                    if (Lang.en) {
                        "No textures yet. Press Add texture."
                    } else {
                        "Belum ada tekstur. Tekan Tambah tekstur."
                    }
                } else {
                    "Tidak ada tekstur yang cocok dengan pencarian."
                }
                textSize = 13f
                setTextColor(Theme.c(139, 148, 167))
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(24), dp(12), dp(24))
            })
        }
    }

    private fun makeTextureCard(index: Int, tex: YtdTexture): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(Theme.c(26, 30, 40), 16, Theme.c(38, 44, 58))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val thumb = ImageView(this).apply {
            background = roundedBg(Theme.c(13, 15, 20), 12, Theme.c(38, 44, 58))
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = tex.name
        }
        val bitmap = try {
            if (TexCodec.canDecode(tex.format)) {
                // Thumbnail tersampel maks 128px: tekstur 1-mip
                // 3464x3464 tidak lagi di-decode penuh (48 MB).
                val (w, h, pixels) = TexCodec.decodeThumbnail(
                    tex.format, tex.width, tex.height, tex.levels,
                    tex.dataSlice(), 128
                )
                Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            } else null
        } catch (_: Throwable) {
            null
        }
        if (bitmap != null) {
            thumb.setImageBitmap(bitmap)
            ytdThumbBitmaps.add(bitmap)
        }
        top.addView(thumb, LinearLayout.LayoutParams(dp(64), dp(64)).apply {
            marginEnd = dp(11)
        })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TrTextView(this).apply {
            text = tex.name
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Theme.text())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        texts.addView(TrTextView(this).apply {
            text = "${tex.width}×${tex.height} · ${tex.format.label} · " +
                "${tex.levels} mip · ${formatSize(tex.dataSize.toLong())}" +
                if (bitmap == null) {
                    " · " + Lang.tr("Pratinjau tidak tersedia untuk format ini.")
                } else ""
            textSize = 12f
            setTextColor(Theme.c(139, 148, 167))
            maxLines = 2
        })
        top.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(top)
        // Dua baris agar keterangan tombol terbaca utuh, tidak terpotong
        // jadi "Ekstr..."/"Repla..." di layar HP maupun font besar:
        // baris 1 Ekstrak DDS | Ekstrak PNG, baris 2 Replace selebar kartu.
        // Teks boleh membungkus ke baris kedua, tidak di-ellipsize.
        fun textureButton(label: String, accent: Boolean, action: () -> Unit) =
            makeButton(label, accent = accent, action = action).apply {
                textSize = 14f
                maxLines = 2
                ellipsize = null
                setPadding(dp(8), dp(10), dp(8), dp(10))
            }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }
        val extractRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        extractRow.addView(textureButton("⇩ Ekstrak DDS", accent = false) {
            extractTexture(index, asPng = false)
        }, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ).apply { marginEnd = dp(6) })
        val pngAvailable = TexCodec.canDecode(tex.format)
        extractRow.addView(textureButton(
            if (pngAvailable) "⇩ Ekstrak PNG" else "⇩ Ekstrak PNG tidak tersedia",
            accent = false
        ) {
            if (pngAvailable) {
                extractTexture(index, asPng = true)
            } else {
                toast("Ekstrak PNG tidak tersedia untuk format ini. " +
                    "Gunakan Ekstrak DDS.")
            }
        }.apply {
            if (!pngAvailable) alpha = 0.55f
        }, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        buttons.addView(extractRow)
        buttons.addView(textureButton("⇄ Replace tekstur", accent = true) {
            if (!blockedByAutoRebuild()) {
                pendingYtdReplaceIndex = index
                chooseTextureReplace.launch(arrayOf("*/*"))
            }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })
        card.addView(buttons)
        card.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) }
        return card
    }

    private fun extractTexture(index: Int, asPng: Boolean) {
        val doc = ytdDoc ?: return
        val tex = doc.textures.getOrNull(index) ?: return
        showProgress("Membuka ${tex.name}…")
        worker.execute {
            try {
                val bytes = if (asPng) {
                    require(TexCodec.canDecode(tex.format)) {
                        "Pratinjau tidak tersedia untuk format ini."
                    }
                    val pixels = TexCodec.decodeMip0(
                        tex.format, tex.width, tex.height, tex.dataSlice()
                    )
                    val bitmap = Bitmap.createBitmap(
                        pixels, tex.width, tex.height, Bitmap.Config.ARGB_8888
                    )
                    val out = ByteArrayOutputStream()
                    try {
                        require(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                            "Gagal membuat PNG."
                        }
                    } finally {
                        bitmap.recycle()
                    }
                    out.toByteArray()
                } else {
                    Dds.write(tex)
                }
                runOnUiThread {
                    hideProgress()
                    pendingYtdExtractBytes = bytes
                    saveTextureExtract.launch(
                        tex.name + if (asPng) ".png" else ".dds"
                    )
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    hideProgress()
                    toast(describeError("Ekstrak tekstur gagal", e))
                }
            }
        }
    }

    /** Baca file pilihan (DDS atau gambar) menjadi data tekstur. */
    private fun readTextureSource(
        uri: Uri,
        targetFormat: TexFormat?,
        sameDims: Triple<Int, Int, Int>? = null
    ): DdsTexture {
        // Intip 4 byte pertama saja untuk membedakan DDS vs gambar:
        // gambar tidak lagi dibaca utuh ke ByteArray dulu.
        val magic = ByteArray(4)
        var magicRead = 0
        (contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("File sumber tidak dapat dibuka.")).use { input ->
            while (magicRead < 4) {
                val n = input.read(magic, magicRead, 4 - magicRead)
                if (n < 0) break
                magicRead += n
            }
        }
        val isDds = magicRead >= 4 &&
            magic[0] == 'D'.code.toByte() && magic[1] == 'D'.code.toByte() &&
            magic[2] == 'S'.code.toByte() && magic[3] == ' '.code.toByte()
        if (isDds) {
            val bytes = (contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("File sumber tidak dapat dibuka.")).use {
                readCapped(it, 256 * 1024 * 1024)
            }
            return Dds.parse(bytes)
        }
        // Periksa dimensi dari header gambar sebelum decode penuh,
        // supaya gambar raksasa ditolak jelas, bukan OOM.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        (contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("File sumber tidak dapat dibuka.")).use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        require(bounds.outWidth in 1..16384 && bounds.outHeight in 1..16384) {
            "File ini bukan DDS atau gambar (PNG/JPG) yang valid, " +
                "atau ukurannya tidak valid: ${bounds.outWidth}x${bounds.outHeight}."
        }
        require(bounds.outWidth.toLong() * bounds.outHeight <= 64_000_000L) {
            "Gambar terlalu besar untuk RAM HP: " +
                "${bounds.outWidth}x${bounds.outHeight}. " +
                "Kecilkan gambar paintjob-nya dulu, misalnya maks 4096x4096."
        }
        val bitmap = (contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("File sumber tidak dapat dibuka.")).use {
            BitmapFactory.decodeStream(
                it, null,
                BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
            )
        } ?: throw IllegalArgumentException(
            "File ini bukan DDS atau gambar (PNG/JPG) yang valid."
        )
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        try {
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        } finally {
            // Bitmap dibebaskan sebelum encode: dulu bitmap dan
            // IntArray piksel ditahan bersamaan selama encode
            // (paintjob 3464x3464 = 48 MB + 48 MB).
            bitmap.recycle()
        }
        val format = targetFormat ?: if (pixels.any { (it ushr 24) < 255 }) {
            TexFormat.DXT5
        } else {
            TexFormat.DXT1
        }
        require(TexCodec.canEncode(format)) {
            "Encode ke format ${format.label} belum didukung. " +
                "Gunakan file DDS dengan format yang sama."
        }
        val levels = if (sameDims != null &&
            width == sameDims.first && height == sameDims.second
        ) sameDims.third else TexFormat.fullMipCount(width, height)
        val data = TexCodec.encodeChain(format, width, height, levels, pixels)
        return DdsTexture(format, width, height, 1, levels, data)
    }

    private fun applyTextureReplace(index: Int, uri: Uri) {
        val doc = ytdDoc ?: return
        val tex = doc.textures.getOrNull(index) ?: return
        showProgress("Membuka ${tex.name}…")
        worker.execute {
            try {
                // v0.7.0: target ASTC di-encode ASTC asli block size
                // sama (gambar PNG/JPG maupun DDS PC); target
                // ETC/ATC tetap lewat A8R8G8B8 karena belum ada
                // encoder-nya. Format PC tidak boleh masuk apa adanya.
                val androidOpaque = YtdConvert.isAndroidOpaque(tex.format)
                val astcTarget = YtdConvert.isAstc(tex.format)
                val readTarget = when {
                    !pcConvertEnabled -> null
                    astcTarget -> tex.format
                    androidOpaque -> TexFormat.A8R8G8B8
                    else -> tex.format
                }
                var source = readTextureSource(uri, readTarget, Triple(tex.width, tex.height, tex.levels))
                var convertedTexture = false
                if (pcConvertEnabled && androidOpaque && YtdConvert.isPcDecodable(source.format)) {
                    source = (if (astcTarget) {
                        YtdConvert.convertTextureToAstc(
                            source, tex.format,
                            Triple(tex.width, tex.height, tex.levels)
                        )
                    } else {
                        YtdConvert.convertTextureToAndroid(source)
                    }) ?: throw IllegalArgumentException(
                        "Tekstur PC ini tidak dapat dikonversi ke format Android."
                    )
                    convertedTexture = true
                } else if (astcTarget && source.format == tex.format &&
                    YtdConvert.isPcDecodable(tex.format).not()
                ) {
                    // Gambar yang di-encode langsung ke ASTC asli.
                    convertedTexture = false
                } else if (androidOpaque && source.format == TexFormat.A8R8G8B8 &&
                    tex.format != TexFormat.A8R8G8B8
                ) {
                    convertedTexture = true
                }
                val data = source.data
                val effectiveLevels = source.levels
                runOnUiThread {
                    hideProgress()
                    val sameSize = source.width == tex.width &&
                        source.height == tex.height &&
                        source.format == tex.format &&
                        effectiveLevels == tex.levels &&
                        data.size == tex.dataSize
                    if (!ytdDirty && sameSize) ytdInPlaceIndex = index
                    else ytdInPlaceIndex = -1
                    if (source.width != tex.width ||
                        source.height != tex.height ||
                        source.format != tex.format
                    ) tex.stride = 0
                    tex.width = source.width
                    tex.height = source.height
                    tex.depth = source.depth
                    if (source.format != tex.format) {
                        tex.format = source.format
                        tex.formatCode = source.format.code
                    }
                    tex.levels = effectiveLevels
                    tex.data = data
                    ytdDirty = true
                    renderYtdTextures()
                    toast(
                        "Tekstur diganti: ${tex.name}." +
                            if (convertedTexture) {
                                " Tekstur dikonversi PC→Android (ASTC)." +
                                    " Tekan Simpan untuk menerapkan."
                            } else {
                                " Tekan Simpan untuk menerapkan."
                            }
                    )
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    hideProgress()
                    val message = describeError("Replace tekstur gagal", e)
                    info.text = message
                    toast(message)
                }
            }
        }
    }

    private fun promptAddTexture(uri: Uri) {
        val doc = ytdDoc ?: return
        val suggested = queryName(uri).substringBeforeLast('.')
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9_+-]"), "_")
            .ifEmpty { "tekstur_baru" }
        val input = TrEditText(this).apply {
            setText(suggested)
            setSingleLine(true)
            setTextColor(Theme.text())
            setHintTextColor(Theme.c(139, 148, 167))
            background = roundedBg(Theme.c(13, 15, 20), 12, Theme.c(38, 44, 58))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            contentDescription = "Nama tekstur baru"
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
            addView(input)
        }
        darkAlertBuilder()
            .setTitle("Nama tekstur baru")
            .setView(container)
            .setNegativeButton("BATAL", null)
            .setPositiveButton("TAMBAHKAN TEKSTUR") { _, _ ->
                val name = input.text.toString().trim().lowercase(Locale.US)
                if (!Regex("[a-z0-9_+-]+").matches(name)) {
                    toast("Nama tekstur hanya boleh huruf kecil, angka, _, +, -.")
                    return@setPositiveButton
                }
                applyTextureAdd(name, uri)
            }
            .create().showDark()
    }

    private fun applyTextureAdd(name: String, uri: Uri) {
        val doc = ytdDoc ?: return
        showProgress("Membuka $name…")
        worker.execute {
            try {
                // v0.7.0: dictionary Android tidak boleh ditambah
                // tekstur format PC; sumber PC/gambar menjadi ASTC
                // dengan block size tekstur ASTC yang sudah ada.
                val dictAstc = doc.textures.firstOrNull {
                    YtdConvert.isAstc(it.format)
                }?.format
                val dictOpaque = doc.textures.any {
                    YtdConvert.isAndroidOpaque(it.format)
                }
                var source = readTextureSource(uri, if (pcConvertEnabled) dictAstc else null)
                var convertedTexture = false
                if (pcConvertEnabled && dictOpaque && YtdConvert.isPcDecodable(source.format)) {
                    source = (if (dictAstc != null) {
                        YtdConvert.convertTextureToAstc(source, dictAstc)
                    } else {
                        YtdConvert.convertTextureToAndroid(source)
                    }) ?: throw IllegalArgumentException(
                        "Tekstur PC ini tidak dapat dikonversi ke format Android."
                    )
                    convertedTexture = true
                }
                runOnUiThread {
                    hideProgress()
                    ytdInPlaceIndex = -1
                    val existing = doc.textures.firstOrNull {
                        it.name.equals(name, ignoreCase = true)
                    }
                    if (existing != null) {
                        if (source.width != existing.width ||
                            source.height != existing.height ||
                            source.format != existing.format
                        ) existing.stride = 0
                        existing.width = source.width
                        existing.height = source.height
                        existing.depth = source.depth
                        existing.format = source.format
                        existing.formatCode = source.format.code
                        existing.levels = source.levels
                        existing.data = source.data
                        toast("Tekstur dengan nama itu sudah ada, isinya diganti: $name.")
                    } else {
                        val template = doc.textures.firstOrNull()?.template?.copyOf()
                            ?: YtdFile.defaultTextureTemplate()
                        doc.textures.add(
                            YtdTexture(
                                name, source.width, source.height, source.depth,
                                source.format, source.levels, source.data, template
                            )
                        )
                        toast("Tekstur ditambahkan: $name. Tekan Simpan untuk menerapkan.")
                    }
                    ytdDirty = true
                    renderYtdTextures()
                    if (convertedTexture) {
                        toast("Tekstur dikonversi PC→Android (ASTC).")
                    }
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    hideProgress()
                    val message = describeError("Tambah tekstur gagal", e)
                    info.text = message
                    toast(message)
                }
            }
        }
    }

    private fun confirmCloseYtdEditor() {
        if (blockedByAutoRebuild()) return
        if (!ytdDirty) {
            closeYtdEditor()
            return
        }
        darkAlertBuilder()
            .setTitle("Buang perubahan tekstur?")
            .setMessage(
                "Ada perubahan tekstur yang belum disimpan. " +
                    "Buang perubahan itu dan kembali ke daftar file?"
            )
            .setNegativeButton("TETAP EDIT TEKSTUR", null)
            .setPositiveButton("BUANG") { _, _ -> closeYtdEditor() }
            .create().showDark()
    }

    private fun closeYtdEditor() {
        recycleYtdThumbs()
        ytdVisibleLimit = 40
        suppressYtdSearchCallback = true
        if (::ytdSearchInput.isInitialized) ytdSearchInput.setText("")
        suppressYtdSearchCallback = false
        ytdSearchQuery = ""
        ytdContainer.visibility = View.GONE
        ytdEntry = null
        ytdStagedPath = null
        ytdDoc = null
        ytdDirty = false
        ytdInPlaceIndex = -1
        renderEntries()
        renderActions()
    }

    private fun saveYtdEditor() {
        if (blockedByAutoRebuild()) return
        val doc = ytdDoc ?: return
        val entry = ytdEntry
        val stagedPath = ytdStagedPath
        val displayPath = entry?.displayPath ?: stagedPath ?: return
        if (!ytdDirty) {
            toast("Tidak ada perubahan tekstur.")
            return
        }
        showProgress("Menyimpan perubahan…")
        // Bebaskan thumbnail sebelum simpan supaya RAM-nya bisa
        // dipakai deflate; bila simpan gagal daftar dirender ulang.
        recycleYtdThumbs()
        worker.execute {
            var staged: File? = null
            try {
                staged = File(
                    cacheDir,
                    "ytd_edit_${System.nanoTime()}_" +
                        displayPath.substringAfterLast('/')
                            .replace(Regex("[^A-Za-z0-9._-]"), "_")
                )
                // Hasil .ytd ditulis streaming ke file staged dan
                // diverifikasi dari file: tidak ada ByteArray hasil
                // utuh + salinan BAOS di RAM.
                staged.outputStream().buffered(256 * 1024).use { out ->
                    val inPlaceOk = if (ytdInPlaceIndex >= 0) {
                        val tex = doc.textures[ytdInPlaceIndex]
                        doc.buildInPlaceReplaceTo(ytdInPlaceIndex, tex.data, out)
                    } else false
                    if (!inPlaceOk) doc.buildTo(out)
                }
                require(YtdFile.verifyFile(staged) == doc.textures.size) {
                    "Verifikasi .ytd gagal: jumlah tekstur berubah."
                }
                val stagedFile = staged
                runOnUiThread {
                    hideProgress()
                    if (stagedPath != null) {
                        val old = stagedAdditions.put(stagedPath, stagedFile)
                        if (old != null && old != stagedFile) old.delete()
                    } else {
                        val old = stagedReplacements.put(displayPath, stagedFile)
                        if (old != null && old != stagedFile) old.delete()
                    }
                    stagedDeletions.remove(displayPath)
                    closeYtdEditor()
                    refreshStatus()
                    if (autoRebuildEnabled) {
                        info.text = "Edit .ytd diterima: $displayPath. Auto rebuild dimulai…"
                        renderEntries()
                        renderActions()
                        maybeAutoSave()
                    } else {
                        toast(
                            "Edit .ytd disiapkan: $displayPath. Tekan " + saveLabel() +
                                " untuk menerapkan."
                        )
                    }
                }
            } catch (e: Throwable) {
                staged?.delete()
                runOnUiThread {
                    hideProgress()
                    // Thumbnail tadi dibebaskan sebelum simpan;
                    // render ulang supaya pratinjau tampil lagi.
                    if (ytdDoc != null) renderYtdTextures()
                    val message = describeError("Gagal menyiapkan file .ytd", e)
                    info.text = message
                    toast(message)
                }
            }
        }
    }

    private fun openNestedArchive(entry: Rpf7Entry) {
        if (blockedByAutoRebuild()) return
        // Entry .rpf terenkripsi dicoba dibuka: dekripsi AES bila kunci
        // diimpor, atau plaintext bila flag enkripsi lama.
        if (stagedDeletions.any { entry.displayPath == it || entry.displayPath.startsWith("$it/") }) {
            return toast("File ini ditandai untuk dihapus di level ini. Batalkan perubahan dulu untuk membukanya.")
        }
        info.text = "Membuka arsip di dalam " + entry.name + "…"
        // Jika nested ini sudah pernah di-rebuild dan di-stage ke level
        // ini, buka hasil rebuild itu, bukan data lama di arsip induk.
        val stagedNested = stagedReplacements[entry.displayPath]
        worker.execute {
            var nestedFile: File? = null
            try {
                nestedFile = File(cacheDir, "nested_" + System.nanoTime() + "_" + entry.name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
                if (stagedNested != null && stagedNested.isFile) {
                    FileInputStream(stagedNested).use { input ->
                        nestedFile!!.outputStream().buffered(1024 * 1024).use { out ->
                            input.copyTo(out, 1024 * 1024)
                        }
                    }
                } else {
                    val source = currentArchiveFile?.let {
                        ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY)
                    } ?: (selectedUri?.let { contentResolver.openFileDescriptor(it, "r") }
                        ?: throw IllegalStateException("Sumber arsip tidak tersedia."))
                    source.use { pfd ->
                        nestedFile!!.outputStream().buffered(1024 * 1024).use { out ->
                            Rpf7Archive.extractBinary(pfd, entry, out)
                        }
                    }
                }
                val file = nestedFile!!
                val parsed = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    Rpf7Archive.parse(pfd, file.length())
                }
                runOnUiThread {
                    val parent = archive ?: return@runOnUiThread
                    // Staged changes per level: simpan milik parent ke
                    // stack, mulai staged kosong untuk nested ini.
                    archiveStack.add(
                        ArchiveLevel(
                            archive = parent,
                            sourceFile = currentArchiveFile,
                            title = fileName.text.toString(),
                            selected = selectedEntry,
                            folderPath = currentFolderPath,
                            parentEntryPath = currentParentEntryPath,
                            stagedReplacements = LinkedHashMap(stagedReplacements),
                            stagedAdditions = LinkedHashMap(stagedAdditions),
                            stagedDeletions = LinkedHashSet(stagedDeletions),
                            stagedNewFolders = LinkedHashSet(stagedNewFolders),
                            stagedRenames = LinkedHashMap(stagedRenames)
                        )
                    )
                    currentParentEntryPath = entry.displayPath
                    stagedReplacements = linkedMapOf()
                    stagedAdditions = linkedMapOf()
                    stagedDeletions = linkedSetOf()
                    stagedNewFolders = linkedSetOf()
                    stagedRenames = linkedMapOf()
                    currentFolderPath = ""
                    visibleEntryLimit = 200
                    clearSearch()
                    archive = parsed
                    currentArchiveFile = file
                    selectedEntry = null
                    fileName.text = entry.name
                    info.text = ""
                    renderEntries()
                    renderActions()
                    refreshStatus()
                    val pendingPart = pendingEditor3dPart
                    if (pendingPart != null) {
                        pendingEditor3dPart = null
                        val partEntry = parsed.entries
                            .firstOrNull {
                                it.displayPath == pendingPart &&
                                    it.name.lowercase(Locale.US)
                                        .endsWith(".yft")
                            }
                        if (partEntry != null) {
                            openModelViewer(partEntry)
                        }
                    }
                }
            } catch (e: Throwable) {
                pendingEditor3dPart = null
                nestedFile?.delete()
                runOnUiThread {
                    info.text = describeError("Tidak dapat membuka RPF di dalam", e)
                    toast("Gagal membuka RPF di dalam arsip.")
                }
            }
        }
    }

    private fun navigateToParent() {
        if (blockedByAutoRebuild()) return
        if (archiveStack.isEmpty()) return
        if (hasStagedChanges()) {
            darkAlertBuilder()
                .setTitle("Perubahan di arsip ini belum disimpan")
                .setMessage(
                    "Ada ${stagedReplacements.size + stagedAdditions.size + stagedDeletions.size + stagedNewFolders.size} " +
                        "perubahan di arsip di dalam ini yang belum disimpan ke arsip induk. " +
                        "Simpan dulu, atau buang perubahan itu?"
                )
                .setNegativeButton("BATAL", null)
                .setNeutralButton("BUANG & KEMBALI") { _, _ -> doNavigateToParent(null) }
                .setPositiveButton("SIMPAN KE ARSIP INDUK") { _, _ -> saveChangesToParent() }
                .create().showDark()
            return
        }
        doNavigateToParent(null)
    }

    /**
     * Kembali satu level. Jika [rebuiltNested] tidak null, file hasil
     * rebuild nested itu di-stage sebagai replacement entry .rpf di
     * parent; staged parent yang tersimpan di stack dipulihkan dulu.
     */
    private fun doNavigateToParent(rebuiltNested: File?) {
        if (archiveStack.isEmpty()) {
            rebuiltNested?.delete()
            return
        }
        val parentEntryPath = currentParentEntryPath
        val nestedTitle = fileName.text.toString()
        // File staged level ini sudah dikonsumsi ke rebuiltNested
        // atau dibuang; jangan tinggalkan di cache.
        (stagedReplacements.values + stagedAdditions.values).forEach {
            if (it != rebuiltNested) it.delete()
        }
        if (currentArchiveFile != rebuiltNested) {
            currentArchiveFile?.delete()
        }
        val parent = archiveStack.removeAt(archiveStack.lastIndex)
        archive = parent.archive
        currentArchiveFile = parent.sourceFile
        currentParentEntryPath = parent.parentEntryPath
        fileName.text = parent.title
        selectedEntry = parent.selected
        currentFolderPath = parent.folderPath
        visibleEntryLimit = 200
        clearSearch()
        stagedReplacements = LinkedHashMap(parent.stagedReplacements)
        stagedAdditions = LinkedHashMap(parent.stagedAdditions)
        stagedDeletions = LinkedHashSet(parent.stagedDeletions)
        stagedNewFolders = LinkedHashSet(parent.stagedNewFolders)
        stagedRenames = LinkedHashMap(parent.stagedRenames)
        if (rebuiltNested != null && parentEntryPath != null) {
            val old = stagedReplacements.put(parentEntryPath, rebuiltNested)
            if (old != null && old != rebuiltNested) old.delete()
            stagedAdditions.remove(parentEntryPath)?.let {
                if (it != rebuiltNested) it.delete()
            }
            stagedDeletions.remove(parentEntryPath)
            info.text = "Perubahan di $nestedTitle disiapkan. Tekan " + saveLabel() +
                " di arsip induk untuk menulis ke file asli."
        } else {
            rebuiltNested?.delete()
            info.text = "Kembali ke arsip induk • " + (archive?.entryCount ?: 0) + " entry"
        }
        renderEntries()
        renderActions()
        refreshStatus()
        scheduleCacheCleanup()
    }

    private fun saveChangesToParent() {
        if (blockedByAutoRebuild()) return
        val nestedFile = currentArchiveFile
            ?: return toast("Arsip ini bukan arsip di dalam. Gunakan SIMPAN PERUBAHAN.")
        val parsed = archive ?: return toast("Buka arsip terlebih dahulu.")
        if (archiveStack.isEmpty() || currentParentEntryPath == null) {
            return toast("Arsip induk tidak ditemukan.")
        }
        if (!hasStagedChanges()) return toast("Belum ada perubahan di arsip ini.")
        // Snapshot staged level ini; jangan baca field yang bisa berubah
        // saat user menavigasi selagi worker berjalan.
        val replacementsSnapshot = LinkedHashMap(stagedReplacements)
        val additionsSnapshot = LinkedHashMap(stagedAdditions)
        val deletionsSnapshot = LinkedHashSet(stagedDeletions)
        val newFoldersSnapshot = LinkedHashSet(stagedNewFolders)
        val activeSnapshot = activeCacheFiles()
        val nestedTitle = fileName.text.toString()
        info.text = "Me-rebuild $nestedTitle… Jangan tutup aplikasi."
        showProgress("Me-rebuild $nestedTitle…")
        worker.execute {
            val temp = File(cacheDir, "nested_rebuilt_" + System.nanoTime() + ".rpf")
            try {
                val input = ParcelFileDescriptor.open(nestedFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val output = ParcelFileDescriptor.open(
                    temp,
                    ParcelFileDescriptor.MODE_CREATE or
                        ParcelFileDescriptor.MODE_READ_WRITE or
                        ParcelFileDescriptor.MODE_TRUNCATE
                )
                val result = input.use { src ->
                    output.use { dst ->
                        Rpf7Writer.rebuild(
                            src, parsed, dst,
                            replacementsSnapshot, additionsSnapshot, deletionsSnapshot,
                            newFoldersSnapshot, LinkedHashMap(stagedRenames)
                        )
                    }
                }
                // Validasi hasil rebuild bisa di-parse ulang sebelum
                // di-stage ke parent, supaya parent tidak menerima file rusak.
                ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    Rpf7Archive.parse(pfd, temp.length())
                }
                // Staged level ini sudah tersalin ke hasil rebuild;
                // hapus salinannya dan sisa temp lama sekarang juga.
                // File nested aktif dipertahankan sampai navigasi UI,
                // dan satu pemulihan terbaru tetap disimpan karena
                // file asli teratas belum tertimpa pada tahap ini.
                val consumedStaged =
                    replacementsSnapshot.values + additionsSnapshot.values
                consumedStaged.forEach { it.delete() }
                cleanupStaleCache(
                    activeSnapshot -
                        consumedStaged.map { it.absolutePath }.toSet(),
                    keepNewestRecovery = true
                )
                runOnUiThread {
                    hideProgress()
                    toast("Rebuild $nestedTitle selesai: ${result.entryCount} entry, ${formatSize(result.outputBytes)}")
                    doNavigateToParent(temp)
                }
            } catch (e: Throwable) {
                temp.delete()
                cleanupStaleCache(
                    activeSnapshot, keepNewestRecovery = true
                )
                runOnUiThread {
                    hideProgress()
                    // Tetap di nested, parent tidak diubah.
                    info.text = describeError("Simpan ke arsip induk gagal", e)
                    toast(describeError("Simpan ke arsip induk gagal", e))
                    renderActions()
                    refreshStatus()
                }
            }
        }
    }

    private fun stageUri(uri: Uri, done: (File) -> Unit) {
        showPrepareProgress("Menyiapkan file pengganti…", 0, 0)
        worker.execute {
            var target: File? = null
            try {
                val name = queryName(uri).replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
                val stagedTarget =
                    File(cacheDir, "staged_${System.nanoTime()}_$name")
                target = stagedTarget
                contentResolver.openInputStream(uri)?.use { input ->
                    stagedTarget.outputStream().buffered(1024 * 1024).use { output ->
                        input.copyTo(output, 1024 * 1024)
                    }
                } ?: throw IllegalStateException("File sumber tidak dapat dibaca.")
                runOnUiThread { done(stagedTarget) }
            } catch (e: Throwable) {
                target?.delete()
                runOnUiThread {
                    hideProgress()
                    toast(describeError("Gagal menyiapkan file", e))
                }
            }
        }
    }

    private fun extractTo(destination: Uri, source: Uri, entry: Rpf7Entry) {
        worker.execute {
            try {
                val input = contentResolver.openFileDescriptor(source, "r")
                    ?: throw IllegalStateException("File sumber tidak dapat dibuka.")
                val output = contentResolver.openOutputStream(destination)
                    ?: throw IllegalStateException("File tujuan tidak dapat dibuat.")
                input.use { pfd -> output.use { out -> Rpf7Archive.extractEntry(pfd, entry, out) } }
                runOnUiThread { toast("Ekstraksi selesai: ${entry.name}") }
            } catch (e: Throwable) {
                runOnUiThread { toast(describeError("Ekstraksi gagal", e)) }
            }
        }
    }

    private fun extractToFile(destination: Uri, source: File, entry: Rpf7Entry) {
        worker.execute {
            try {
                val input = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)
                val output = contentResolver.openOutputStream(destination)
                    ?: throw IllegalStateException("File tujuan tidak dapat dibuat.")
                input.use { pfd -> output.use { out -> Rpf7Archive.extractEntry(pfd, entry, out) } }
                runOnUiThread { toast("Ekstraksi selesai: ${entry.name}") }
            } catch (e: Throwable) {
                runOnUiThread { toast(describeError("Ekstraksi gagal", e)) }
            }
        }
    }


    /**
     * v0.6.7: tulis hasil rebuild ke file asli via SAF lalu verifikasi.
     * - Hitung byte yang benar-benar tertulis; harus == ukuran rebuild.
     *   Provider yang memotong tulisan terdeteksi di sini, bukan sukses palsu.
     * - Ukuran sesudah tulis dibaca ulang beberapa kali (fstat bisa basi
     *   sesaat setelah SAF menulis, penyebab error mppatches.rpf lama).
     * - Error ukuran tidak cocok dibedakan dari error parse.
     * Mengembalikan arsip hasil parse ulang file asli.
     */
    private fun writeRebuildToOriginalVerified(uri: Uri, temp: File, expectedSize: Long): Rpf7Archive {
        var written = 0L
        val out = contentResolver.openOutputStream(uri, "wt")
            ?: throw IllegalStateException("Penyedia file tidak mengizinkan penulisan ke file asli.")
        out.use { dst ->
            FileInputStream(temp).use { src ->
                val buf = ByteArray(1024 * 1024)
                while (true) {
                    val n = src.read(buf)
                    if (n < 0) break
                    dst.write(buf, 0, n)
                    written += n
                }
            }
            dst.flush()
        }
        if (written != expectedSize) {
            throw IllegalStateException(
                "Verifikasi ukuran gagal: hanya $written dari $expectedSize byte hasil rebuild " +
                    "yang tertulis ke file asli (penulisan terpotong oleh penyedia file). " +
                    "Hasil rebuild utuh dipertahankan di cache: ${temp.absolutePath}"
            )
        }
        var lastSeenSize = -1L
        var parseError: Throwable? = null
        repeat(5) { attempt ->
            try {
                val parsed = contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    lastSeenSize = try { Os.fstat(pfd.fileDescriptor).st_size } catch (_: Throwable) { -1L }
                    // Parse memakai ukuran rebuild yang sudah terbukti tertulis,
                    // bukan fstat yang mungkin masih basi.
                    Rpf7Archive.parse(pfd, expectedSize)
                }
                if (parsed != null && (lastSeenSize == expectedSize || attempt == 4)) return parsed
                if (parsed != null && lastSeenSize != expectedSize) {
                    // fstat masih basi tapi isi ter-parse utuh: beri kesempatan
                    // fstat menyusul; pada percobaan terakhir hasil parse diterima.
                    parseError = null
                }
            } catch (e: Throwable) {
                parseError = e
            }
            if (attempt < 4) Thread.sleep(300)
        }
        if (lastSeenSize in 0 until expectedSize) {
            throw IllegalStateException(
                "Verifikasi ukuran gagal: file asli terbaca $lastSeenSize byte, " +
                    "seharusnya $expectedSize byte hasil rebuild (penulisan kemungkinan terpotong). " +
                    "Hasil rebuild utuh dipertahankan di cache: ${temp.absolutePath}",
                parseError
            )
        }
        throw IllegalStateException(
            "Verifikasi isi gagal: ukuran file asli cocok ($expectedSize byte) " +
                "tetapi hasil parse ulang gagal: ${parseError?.message}. " +
                "Hasil rebuild utuh dipertahankan di cache: ${temp.absolutePath}",
            parseError
        )
    }

    private fun saveChangesInPlace() {
        if (blockedByAutoRebuild()) return
        if (currentArchiveFile != null) return saveChangesToParent()
        val sourceUri = selectedUri ?: return toast("Sumber arsip tidak tersedia.")
        val parsed = archive ?: return toast("Buka arsip terlebih dahulu.")
        val replacementsSnapshot = LinkedHashMap(stagedReplacements)
        val additionsSnapshot = LinkedHashMap(stagedAdditions)
        val deletionsSnapshot = LinkedHashSet(stagedDeletions)
        val newFoldersSnapshot = LinkedHashSet(stagedNewFolders)
        val stagedFiles =
            (replacementsSnapshot.values + additionsSnapshot.values).distinct()
        val activeSnapshot = activeCacheFiles()
        info.text = "Menyimpan perubahan ke arsip yang sama… Jangan tutup aplikasi."
        showProgress("Menyimpan perubahan…")
        worker.execute {
            val temp = File(cacheDir, "rpf_inplace_${System.nanoTime()}.tmp")
            var writeStarted = false
            var succeeded = false
            try {
                val input = contentResolver.openFileDescriptor(sourceUri, "r")
                    ?: throw IllegalStateException("Arsip sumber tidak dapat dibaca.")
                val output = ParcelFileDescriptor.open(temp,
                    ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_TRUNCATE)
                val result = input.use { src ->
                    output.use { dst ->
                        Rpf7Writer.rebuild(src, parsed, dst, replacementsSnapshot, additionsSnapshot, deletionsSnapshot, newFoldersSnapshot, LinkedHashMap(stagedRenames))
                    }
                }
                writeStarted = true
                // Tulis + verifikasi byte tertulis & parse ulang (v0.6.7).
                val reparsed = writeRebuildToOriginalVerified(sourceUri, temp, result.outputBytes)
                writeStarted = false // sukses terverifikasi: temp boleh dihapus
                succeeded = true
                // File asli sudah tertimpa dan terverifikasi: salinan
                // staged, temp rebuild, dan pemulihan lama tidak
                // diperlukan lagi; hapus sekarang agar cache tidak
                // menyimpan salinan arsip sebesar file asli.
                stagedFiles.forEach { it.delete() }
                cleanupStaleCache(
                    activeSnapshot -
                        stagedFiles.map { it.absolutePath }.toSet(),
                    keepNewestRecovery = false
                )
                runOnUiThread {
                    hideProgress()
                    stagedReplacements.clear()
                    stagedAdditions.clear()
                    stagedDeletions.clear()
                    stagedNewFolders.clear()
            stagedRenames.clear()
                    if (reparsed != null) archive = reparsed
                    selectedEntry = null
                    currentFolderPath = ""
                    visibleEntryLimit = 200
                    clearSearch()
                    info.text = "Perubahan tersimpan ke arsip yang sama • ${result.entryCount} entry • ${formatSize(result.outputBytes)}"
                    toast("Simpan berhasil. Arsip asli telah ditimpa.")
                    renderEntries()
                    renderActions()
                    refreshStatus()
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    hideProgress()
                    info.text = describeError(
                        if (writeStarted) "Simpan gagal saat menulis/memverifikasi file asli. " +
                            "Hasil rebuild TIDAK dihapus, tersimpan di cache: " +
                            temp.absolutePath + " (${formatSize(temp.length())}). " +
                            "Perubahan tetap disiapkan; buka ulang file RPF untuk memeriksa isinya"
                        else "Simpan gagal",
                        e
                    )
                    toast(describeError("Simpan gagal. File asli mungkin tidak dapat ditulis", e))
                }
            } finally {
                if (!succeeded) {
                    // v0.6.7: bila penulisan sudah dimulai dan
                    // verifikasi gagal, hasil rebuild dipertahankan
                    // sebagai satu-satunya pemulihan terbaru.
                    if (!writeStarted) temp.delete()
                    val keep = if (writeStarted) {
                        activeSnapshot + temp.absolutePath
                    } else activeSnapshot
                    cleanupStaleCache(keep, keepNewestRecovery = true)
                } else if (!writeStarted) {
                    temp.delete()
                }
            }
        }
    }

    private fun rebuildTo(destination: Uri, source: Uri, parsed: Rpf7Archive) {
        info.text = "Rebuild berjalan. Jangan tutup aplikasi…"
        worker.execute {
            try {
                val input = contentResolver.openFileDescriptor(source, "r")
                    ?: throw IllegalStateException("Arsip sumber tidak dapat dibuka.")
                val output = contentResolver.openFileDescriptor(destination, "rw")
                    ?: throw IllegalStateException("Tujuan tidak mendukung akses tulis acak.")
                val result = input.use { src ->
                    output.use { dst ->
                        Rpf7Writer.rebuild(src, parsed, dst, stagedReplacements, stagedAdditions, stagedDeletions, LinkedHashSet(stagedNewFolders), LinkedHashMap(stagedRenames))
                    }
                }
                runOnUiThread {
                    info.text = "Rebuild selesai: ${result.entryCount} entry • ${formatSize(result.outputBytes)}"
                    toast("RPF baru berhasil dibuat. Uji arsip hasil sebelum digunakan.")
                }
            } catch (e: Throwable) {
                runOnUiThread {
                    info.text = describeError("Rebuild gagal", e)
                    toast(describeError("Rebuild gagal", e))
                }
            }
        }
    }

    // ---------- AUTO REBUILD (v5) ----------

    private fun blockedByAutoRebuild(): Boolean {
        if (!autoRebuildRunning) return false
        toast("Rebuild berjalan, tunggu sampai selesai…")
        return true
    }

    private fun anyStagedChangesInChain(): Boolean =
        hasStagedChanges() || archiveStack.any {
            it.stagedReplacements.isNotEmpty() ||
                it.stagedAdditions.isNotEmpty() ||
                it.stagedDeletions.isNotEmpty() ||
                it.stagedNewFolders.isNotEmpty() || it.stagedRenames.isNotEmpty()
        }

    private fun toggleAutoRebuild(checked: Boolean) {
        if (blockedByAutoRebuild()) {
            renderActions()
            return
        }
        autoRebuildEnabled = checked
        getSharedPreferences("rpf_editor", MODE_PRIVATE)
            .edit().putBoolean("auto_rebuild", autoRebuildEnabled).apply()
        if (autoRebuildEnabled) {
            // Menyalakan sendiri dianggap persetujuan untuk arsip ini.
            autoConsentGiven = true
            toast("Auto rebuild aktif. Replace/tambah/hapus akan langsung tersimpan otomatis.")
            renderActions()
            maybeAutoSave()
        } else {
            autoConsentGiven = false
            toast("Auto rebuild nonaktif. Gunakan tombol Simpan seperti sebelumnya.")
            renderActions()
        }
    }

    /**
     * Dipanggil setelah replace/tambah/hapus berhasil di-stage.
     * Jika auto aktif: minta persetujuan sekali per arsip teratas, lalu
     * langsung rebuild rantai penuh sampai file asli tertimpa.
     */
    private fun maybeAutoSave() {
        if (!autoRebuildEnabled || autoRebuildRunning) return
        if (archive == null || selectedUri == null) return
        if (!anyStagedChangesInChain()) return
        val allArchives = archiveStack.map { it.archive } + listOfNotNull(archive)
        val hasEncryptedPayload = allArchives.any { parsed -> parsed.entries.any { it.encrypted } }
        val encryptedNote = if (hasEncryptedPayload) {
            "\n\nArsip ini berisi payload terenkripsi AES/NG. Payload itu " +
                "dipertahankan apa adanya (tidak didekripsi), hanya file yang " +
                "kamu ubah yang ditulis ulang. Wajib buat cadangan dan uji " +
                "hasilnya di game."
        } else ""
        if (!autoConsentGiven) {
            darkAlertBuilder()
                .setTitle("Auto rebuild & simpan otomatis?")
                .setMessage(
                    "Dengan AUTO REBUILD aktif, setiap replace, tambah, dan hapus file " +
                        "akan langsung me-rebuild arsip ini (termasuk arsip induknya) dan " +
                        "menimpa file RPF asli, tanpa menekan tombol simpan.\n\n" +
                        "Sebaiknya buat salinan cadangan file RPF asli terlebih dahulu. " +
                        "Auto rebuild bisa dimatikan kapan saja lewat switch Auto rebuild.\n\n" +
                        "Aktifkan dan simpan perubahan ini sekarang?" + encryptedNote
                )
                .setCancelable(false)
                .setNegativeButton("SIMPAN MANUAL SAJA") { _, _ ->
                    autoRebuildEnabled = false
                    autoConsentGiven = false
                    getSharedPreferences("rpf_editor", MODE_PRIVATE)
                        .edit().putBoolean("auto_rebuild", false).apply()
                    info.text = "Auto rebuild dimatikan. Perubahan tetap disiapkan; tekan " +
                        saveLabel() + " untuk menyimpan manual."
                    toast("Auto rebuild nonaktif. Perubahan tetap disiapkan.")
                    renderActions()
                    refreshStatus()
                    pendingImportResult?.let { result ->
                        pendingImportResult = null
                        showImportResultDialog(
                            result,
                            "Perubahan disiapkan. Tekan " + saveLabel() +
                                " untuk menyimpan ke file RPF asli."
                        )
                    }
                }
                .setPositiveButton("AKTIFKAN & SIMPAN") { _, _ ->
                    autoConsentGiven = true
                    startAutoRebuild()
                }
                .create().showDark()
            return
        }
        if (hasEncryptedPayload) {
            toast("Payload terenkripsi dipertahankan apa adanya.")
        }
        startAutoRebuild()
    }

    private data class AutoLevelSnapshot(
        val archive: Rpf7Archive,
        val sourceFile: File?,
        val title: String,
        val parentEntryPath: String?,
        val folderPath: String,
        val replacements: LinkedHashMap<String, File>,
        val additions: LinkedHashMap<String, File>,
        val deletions: LinkedHashSet<String>,
        val newFolders: LinkedHashSet<String>,
        val renames: LinkedHashMap<String, String> = linkedMapOf()
    )

    /**
     * Rantai simpan penuh: rebuild level terdalam, hasilnya jadi
     * replacement entry .rpf di induknya, rebuild induk, dan seterusnya
     * sampai level teratas ditulis menimpa file asli via SAF. Setelah
     * berhasil, navigasi dibuka ulang dari file asli yang baru sehingga
     * user kembali persis ke arsip nested + folder semula dengan
     * metadata segar dan staged changes bersih.
     */
    private fun startAutoRebuild() {
        if (autoRebuildRunning) return
        val topUri = selectedUri ?: return toast("Sumber arsip tidak tersedia.")
        val current = archive ?: return toast("Buka arsip terlebih dahulu.")
        if (!anyStagedChangesInChain()) return

        // Snapshot seluruh rantai di UI thread; worker tidak membaca
        // field UI yang bisa berubah.
        val levels = mutableListOf<AutoLevelSnapshot>()
        for (level in archiveStack) {
            levels.add(
                AutoLevelSnapshot(
                    archive = level.archive,
                    sourceFile = level.sourceFile,
                    title = level.title,
                    parentEntryPath = level.parentEntryPath,
                    folderPath = level.folderPath,
                    replacements = LinkedHashMap(level.stagedReplacements),
                    additions = LinkedHashMap(level.stagedAdditions),
                    deletions = LinkedHashSet(level.stagedDeletions),
                    newFolders = LinkedHashSet(level.stagedNewFolders),
                    renames = LinkedHashMap(level.stagedRenames)
                )
            )
        }
        levels.add(
            AutoLevelSnapshot(
                archive = current,
                sourceFile = currentArchiveFile,
                title = fileName.text.toString(),
                parentEntryPath = currentParentEntryPath,
                folderPath = currentFolderPath,
                replacements = LinkedHashMap(stagedReplacements),
                additions = LinkedHashMap(stagedAdditions),
                deletions = LinkedHashSet(stagedDeletions),
                newFolders = LinkedHashSet(stagedNewFolders),
                renames = LinkedHashMap(stagedRenames)
            )
        )
        val topTitle = levels.first().title
        val restoreFolder = currentFolderPath
        val restoreVisibleLimit = visibleEntryLimit
        val oldNestedFiles = (archiveStack.mapNotNull { it.sourceFile } +
            listOfNotNull(currentArchiveFile)).distinct()
        val stagedFiles = levels.flatMap {
            it.replacements.values + it.additions.values
        }.distinct()
        val activeSnapshot = activeCacheFiles()

        autoRebuildRunning = true
        info.text = ""
        showProgress("Auto rebuild: memulai…")
        renderActions()

        worker.execute {
            val temps = mutableListOf<File>()
            val restoreFiles = mutableListOf<File>()
            var finalTemp: File? = null
            var writeStarted = false
            fun progress(message: String) {
                runOnUiThread {
                    if (autoRebuildRunning) {
                        info.text = message
                        progressText.text = message.removeSuffix(" Jangan tutup aplikasi.")
                    }
                }
            }
            try {
                // Rebuild dari level terdalam naik ke level teratas.
                var childRebuilt: File? = null
                var childEntryPath: String? = null
                for (index in levels.lastIndex downTo 0) {
                    val level = levels[index]
                    val replacements = LinkedHashMap(level.replacements)
                    val additions = LinkedHashMap(level.additions)
                    val deletions = LinkedHashSet(level.deletions)
                    if (childRebuilt != null && childEntryPath != null) {
                        val old = replacements.put(childEntryPath, childRebuilt)
                        if (old != null && old != childRebuilt) old.delete()
                        additions.remove(childEntryPath)
                        deletions.remove(childEntryPath)
                    }
                    progress(
                        when {
                            index == 0 && levels.size > 1 ->
                                "Auto rebuild: me-rebuild arsip induk ${level.title}… Jangan tutup aplikasi."
                            else ->
                                "Auto rebuild: me-rebuild ${level.title}… Jangan tutup aplikasi."
                        }
                    )
                    val temp = File(
                        cacheDir,
                        if (index == 0) "auto_rebuilt_final_${System.nanoTime()}.rpf"
                        else "auto_rebuild_level${index}_${System.nanoTime()}.rpf"
                    )
                    temps.add(temp)
                    val input = if (index == 0) {
                        contentResolver.openFileDescriptor(topUri, "r")
                            ?: throw IllegalStateException("Arsip sumber tidak dapat dibaca.")
                    } else {
                        val sourceFile = level.sourceFile
                            ?: throw IllegalStateException("File sementara ${level.title} tidak ditemukan.")
                        ParcelFileDescriptor.open(sourceFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    }
                    val output = ParcelFileDescriptor.open(
                        temp,
                        ParcelFileDescriptor.MODE_CREATE or
                            ParcelFileDescriptor.MODE_READ_WRITE or
                            ParcelFileDescriptor.MODE_TRUNCATE
                    )
                    input.use { src ->
                        output.use { dst ->
                            Rpf7Writer.rebuild(
                                src, level.archive, dst,
                                replacements, additions, deletions,
                                LinkedHashSet(level.newFolders), LinkedHashMap(level.renames)
                            )
                        }
                    }
                    // Validasi hasil rebuild tiap level sebelum naik.
                    ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        Rpf7Archive.parse(pfd, temp.length())
                    }
                    // Hasil level anak sudah tersalin ke level ini.
                    if (childRebuilt != null) {
                        childRebuilt.delete()
                        temps.remove(childRebuilt)
                    }
                    childRebuilt = temp
                    childEntryPath = level.parentEntryPath
                }
                val rebuiltTop = childRebuilt
                    ?: throw IllegalStateException("Hasil rebuild tidak ditemukan.")
                finalTemp = rebuiltTop
                val finalSize = rebuiltTop.length()

                // Tulis ke file asli hanya setelah file hasil akhir
                // lengkap dan ter-validasi parse di cache.
                progress("Auto rebuild: menulis ke file asli… Jangan tutup aplikasi.")
                writeStarted = true
                // Tulis + verifikasi byte tertulis, fstat retry, parse ulang (v0.6.7).
                progress("Auto rebuild: memverifikasi file asli… Jangan tutup aplikasi.")
                val verifiedTop = writeRebuildToOriginalVerified(topUri, rebuiltTop, finalSize)

                // Buka ulang rantai nested dari file asli yang baru,
                // supaya metadata semua level segar dan user kembali
                // ke posisi semula.
                val newArchives = mutableListOf(verifiedTop)
                val newFiles = mutableListOf<File?>(null)
                for (index in 1..levels.lastIndex) {
                    val entryPath = levels[index].parentEntryPath
                        ?: throw IllegalStateException("Jalur arsip di dalam tidak ditemukan.")
                    val parentArchive = newArchives[index - 1]
                    val entry = parentArchive.entries.firstOrNull {
                        it.displayPath == entryPath
                    } ?: parentArchive.entries.firstOrNull {
                        it.displayPath.equals(entryPath, ignoreCase = true)
                    } ?: throw IllegalStateException(
                        "Arsip di dalam ($entryPath) tidak ditemukan setelah rebuild."
                    )
                    val nestedFile = File(
                        cacheDir,
                        "nested_auto_" + System.nanoTime() + "_" +
                            entry.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
                    )
                    restoreFiles.add(nestedFile)
                    val source = if (index - 1 == 0) {
                        contentResolver.openFileDescriptor(topUri, "r")
                            ?: throw IllegalStateException("File asli tidak dapat dibuka ulang.")
                    } else {
                        ParcelFileDescriptor.open(
                            newFiles[index - 1]!!,
                            ParcelFileDescriptor.MODE_READ_ONLY
                        )
                    }
                    source.use { pfd ->
                        nestedFile.outputStream().buffered(1024 * 1024).use { out ->
                            Rpf7Archive.extractBinary(pfd, entry, out)
                        }
                    }
                    val parsedNested = ParcelFileDescriptor.open(
                        nestedFile, ParcelFileDescriptor.MODE_READ_ONLY
                    ).use { pfd -> Rpf7Archive.parse(pfd, nestedFile.length()) }
                    newArchives.add(parsedNested)
                    newFiles.add(nestedFile)
                }

                // Folder semula; jika folder itu ikut terhapus, naik
                // ke folder induk terdekat yang masih ada.
                var folder = restoreFolder
                val currentArchiveNew = newArchives.last()
                while (folder.isNotEmpty() && currentArchiveNew.entries.none {
                        it.kind == RpfEntryKind.DIRECTORY &&
                            it.displayPath.trim('/') == folder
                    }
                ) {
                    folder = folder.substringBeforeLast('/', "")
                }

                val newStack = mutableListOf<ArchiveLevel>()
                for (index in 0 until levels.lastIndex) {
                    newStack.add(
                        ArchiveLevel(
                            archive = newArchives[index],
                            sourceFile = newFiles[index],
                            title = levels[index].title,
                            selected = null,
                            folderPath = levels[index].folderPath,
                            parentEntryPath = levels[index].parentEntryPath,
                            stagedReplacements = linkedMapOf(),
                            stagedAdditions = linkedMapOf(),
                            stagedDeletions = linkedSetOf(),
                            stagedNewFolders = linkedSetOf()
                        )
                    )
                }
                val newCurrentArchive = newArchives.last()
                val newCurrentFile = newFiles.last()
                val newCurrentTitle = levels.last().title
                val newParentEntryPath = levels.last().parentEntryPath

                // Hasil akhir sudah tertimpa ke file asli dan
                // terverifikasi; file temp tidak diperlukan lagi.
                temps.forEach { it.delete() }
                temps.clear()
                // File asli sudah tertimpa dan terverifikasi. Ekstrak
                // nested lama, staged yang tersimpan, temp rebuild,
                // dan pemulihan lama dihapus sekarang; hanya ekstrak
                // nested baru yang aktif dipertahankan.
                (oldNestedFiles + stagedFiles).forEach { file ->
                    if (file !in restoreFiles) file.delete()
                }
                cleanupStaleCache(
                    restoreFiles.map { it.absolutePath }.toSet(),
                    keepNewestRecovery = false
                )

                runOnUiThread {
                    autoRebuildRunning = false
                    hideProgress()
                    archiveStack.clear()
                    archiveStack.addAll(newStack)
                    archive = newCurrentArchive
                    currentArchiveFile = newCurrentFile
                    currentParentEntryPath = newParentEntryPath
                    fileName.text = newCurrentTitle
                    currentFolderPath = folder
                    visibleEntryLimit = restoreVisibleLimit
                    stagedReplacements = linkedMapOf()
                    stagedAdditions = linkedMapOf()
                    stagedDeletions = linkedSetOf()
                    stagedNewFolders = linkedSetOf()
                    selectedEntry = null
                    // Cache lama: ekstrak nested lama + file staged
                    // yang sudah tersimpan.
                    oldNestedFiles.forEach { if (it != newCurrentFile) it.delete() }
                    stagedFiles.forEach { it.delete() }
                    info.text = ""
                    toast("Tersimpan otomatis: $topTitle")
                    renderEntries()
                    renderActions()
                    refreshStatus()
                    pendingImportResult?.let { result ->
                        pendingImportResult = null
                        showImportResultDialog(
                            result,
                            "Sudah tersimpan otomatis ke file RPF asli."
                        )
                    }
                }
            } catch (e: Throwable) {
                // Ekstrak nested untuk restore yang gagal tidak dipakai.
                restoreFiles.forEach { it.delete() }
                if (writeStarted) {
                    // Jangan hapus hasil rebuild akhir: file asli
                    // mungkin belum/tidak utuh tertimpa.
                    temps.forEach { if (it != finalTemp) it.delete() }
                } else {
                    temps.forEach { it.delete() }
                }
                val keptTemp = if (writeStarted) finalTemp else null
                // Bersihkan sisa temp lama, tetapi pertahankan file
                // aktif/staged dan satu pemulihan terbaru (hasil
                // rebuild akhir bila penulisan file asli sudah mulai).
                cleanupStaleCache(
                    activeSnapshot +
                        listOfNotNull(keptTemp?.absolutePath),
                    keepNewestRecovery = true
                )
                runOnUiThread {
                    autoRebuildRunning = false
                    hideProgress()
                    if (keptTemp != null) {
                        info.text = describeError(
                            "Auto rebuild gagal saat menulis/memverifikasi file asli. " +
                                "File asli mungkin belum/tidak utuh tertimpa. " +
                                "Hasil rebuild TIDAK dihapus, tersimpan di cache: " +
                                keptTemp.absolutePath +
                                " (${formatSize(keptTemp.length())}). " +
                                "Perubahan tetap disiapkan; buka ulang file RPF untuk memeriksa isinya",
                            e
                        )
                        toast("Auto rebuild gagal saat menulis. Hasil rebuild tersimpan di cache, lihat info di layar.")
                    } else {
                        info.text = describeError(
                            "Auto rebuild gagal, file asli tidak berubah. " +
                                "Perubahan tetap disiapkan dan bisa disimpan manual",
                            e
                        )
                        toast(describeError("Auto rebuild gagal, file asli tidak berubah", e))
                    }
                    renderEntries()
                    renderActions()
                    refreshStatus()
                    pendingImportResult?.let { result ->
                        pendingImportResult = null
                        showImportResultDialog(
                            result,
                            "Auto rebuild gagal. Perubahan tetap disiapkan " +
                                "dan bisa disimpan manual."
                        )
                    }
                }
            }
        }
    }

    private fun refreshStatus() {
        // Baris "Perubahan: ..." tidak lagi ditampilkan di layar
        // utama; hasil import ada di dialog tengah dan tanda
        // DIUBAH/BARU/DIHAPUS tetap terlihat di daftar file.
        val current = info.text.toString()
            .substringBefore("\nPerubahan:")
            .substringBefore("\nChanges:")
        if (current != info.text.toString()) info.text = current
    }

    private fun queryName(uri: Uri): String {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) return it.getString(0) ?: "unknown.rpf"
        }
        return uri.lastPathSegment ?: "unknown.rpf"
    }

    private fun querySize(uri: Uri): Long {
        contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) return it.getLong(0)
        }
        return contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
    }

    private fun formatSize(bytes: Long): String {
        if (bytes < 0) return "Tidak diketahui"
        val id = Locale("in", "ID")
        return when {
            bytes >= 1_000_000_000L ->
                String.format(id, "%.2f GB", bytes / 1_000_000_000.0)
            bytes >= 100_000_000L ->
                String.format(id, "%.0f MB", bytes / 1_000_000.0)
            bytes >= 1_000_000L ->
                String.format(id, "%.1f MB", bytes / 1_000_000.0)
            bytes >= 1_000L ->
                String.format(id, "%.1f KB", bytes / 1_000.0)
            else -> "$bytes B"
        }
    }

    /** Buka tautan kredit/YouTube di aplikasi tujuan atau browser. */
    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            toast("Tidak dapat membuka tautan. Salin alamat ini: " + url)
        }
    }

    private fun toast(message: String) = showToastRaw(Lang.tr(message))

    /** Tampilkan toast persis apa adanya; toast lama dibatalkan dulu
     *  agar pesan tidak antre dalam bahasa sebelumnya. */
    private fun showToastRaw(message: String) {
        activeToast?.cancel()
        activeToast = Toast.makeText(this, message, Toast.LENGTH_LONG).also { it.show() }
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
