package com.example.rpfeditor

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.system.Os
import android.provider.OpenableColumns
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.util.Xml
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ProgressBar
import android.widget.Switch
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.OutputStream
import java.io.StringReader
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.concurrent.Executors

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
    val reason: String?
)

internal fun batchParentPath(displayPath: String): String =
    displayPath.substringBeforeLast('/', "")

internal fun planBatchMatch(
    fileName: String,
    currentFolder: String,
    entries: List<BatchEntryInfo>,
    stagedAdditionPaths: List<String>
): BatchDecision {
    fun decideEntry(entry: BatchEntryInfo): BatchDecision = when {
        entry.isDirectory -> BatchDecision(
            "SKIP", null,
            "$fileName dilewati: ${entry.displayPath} adalah folder, tidak bisa di-replace file."
        )
        entry.encrypted -> BatchDecision(
            "SKIP", null,
            "$fileName dilewati: ${entry.displayPath} terenkripsi, replace belum didukung."
        )
        else -> BatchDecision(
            "REPLACE", entry.displayPath,
            if (entry.markedDeleted) "tanda hapus dibatalkan" else null
        )
    }

    val nameMatches = entries.filter { it.name.equals(fileName, ignoreCase = true) }
    val inFolder = nameMatches.filter {
        batchParentPath(it.displayPath).equals(currentFolder, ignoreCase = true)
    }
    // a. Nama sama di folder yang sedang dibuka -> replace entry itu.
    if (inFolder.size == 1) return decideEntry(inFolder[0])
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
    // c. Beberapa tempat dan tidak ada di folder ini -> ambigu, lewati.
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
    private lateinit var autoSwitch: Switch
    private lateinit var openButton: TextView
    private lateinit var addButton: TextView
    private lateinit var progressOverlay: FrameLayout
    private lateinit var progressText: TextView
    private lateinit var editorContainer: LinearLayout
    private lateinit var editorTitle: TextView
    private lateinit var editorPath: TextView
    private lateinit var editorStatus: TextView
    private lateinit var editorInput: EditText
    private lateinit var editorSearch: EditText
    private var editorEntry: Rpf7Entry? = null
    private var editorStagedPath: String? = null
    private var editorOriginalText: String = ""
    private var editorDecoded: XmlDecoded? = null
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
        val stagedDeletions: LinkedHashSet<String>
    )
    private var currentParentEntryPath: String? = null
    private val archiveStack = mutableListOf<ArchiveLevel>()
    private var currentFolderPath = ""
    private var visibleEntryLimit = 200
    private var stagedReplacements = linkedMapOf<String, File>()
    private var stagedAdditions = linkedMapOf<String, File>()
    private var stagedDeletions = linkedSetOf<String>()
    private var pendingExtract: Rpf7Entry? = null
    private var pendingReplacement: Rpf7Entry? = null
    private var pendingAddFolder: String = ""
    private var pendingAddRename: Boolean = false
    private var pendingBatchFolder: String = ""

    // AUTO REBUILD (v5): replace/tambah/hapus langsung me-rebuild rantai
    // arsip (nested -> induk -> ... -> file asli) dan menimpa file asli
    // tanpa user menekan tombol simpan. Default AKTIF, pilihan awet di
    // SharedPreferences. Persetujuan sekali per arsip teratas yang dibuka.
    private var autoRebuildEnabled: Boolean = true
    private var autoConsentGiven: Boolean = false
    private var autoRebuildRunning: Boolean = false

    private val openFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            if (blockedByAutoRebuild()) return@registerForActivityResult
            selectedUri = uri
            autoConsentGiven = false
            currentArchiveFile = null
            currentParentEntryPath = null
            archiveStack.clear()
            currentFolderPath = ""
            selectedEntry = null
            stagedReplacements.clear()
            stagedAdditions.clear()
            stagedDeletions.clear()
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
            val oldStaged = stagedReplacements.put(entry.displayPath, file)
            if (oldStaged != null && oldStaged != file) oldStaged.delete()
            stagedDeletions.remove(entry.displayPath)
            if (autoRebuildEnabled) {
                info.text = "Replace diterima: ${entry.displayPath}. Auto rebuild dimulai…"
                refreshStatus()
                renderEntries()
                renderActions()
                maybeAutoSave()
            } else {
                refreshStatus()
                toast("Replace disiapkan: ${entry.displayPath}. Tekan " + saveLabel() + " untuk menerapkan.")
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installCrashHandler()
        autoRebuildEnabled = getSharedPreferences("rpf_editor", MODE_PRIVATE)
            .getBoolean("auto_rebuild", true)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (::editorContainer.isInitialized &&
                    editorContainer.visibility == View.VISIBLE
                ) {
                    if (blockedByAutoRebuild()) return
                    confirmCloseXmlEditor()
                    return
                }
                if (blockedByAutoRebuild()) return
                when {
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
        window.statusBarColor = Color.rgb(17, 19, 24)
        window.navigationBarColor = Color.rgb(17, 19, 24)

        // UI v7: layout tetap — header, breadcrumb, pencarian, daftar
        // scroll di tengah, kartu Auto rebuild + tombol utama selalu
        // terlihat di bawah. Semua view programmatic, tanpa library baru.
        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(12))
            setBackgroundColor(Color.rgb(17, 19, 24))
        }

        // Header: judul + nama arsip di kiri, chip versi di kanan.
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val headerTexts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(this).apply {
            text = "RPF Editor Pro"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
        }
        val credit = TextView(this).apply {
            text = "Credit by : Yudha Pratama"
            textSize = 12.5f
            setTextColor(Color.rgb(167, 139, 250))
            maxLines = 1
            setPadding(0, dp(2), 0, 0)
        }
        fileName = TextView(this).apply {
            text = "Belum ada file RPF dipilih"
            textSize = 13f
            setTextColor(Color.rgb(154, 163, 178))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        }
        headerTexts.addView(title)
        headerTexts.addView(credit)
        headerTexts.addView(fileName)
        header.addView(headerTexts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(TextView(this).apply {
            text = "0.6.4"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(196, 181, 253))
            background = roundedBg(Color.rgb(29, 33, 43), 999)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            contentDescription = "Versi 0.6.4"
        })
        main.addView(header)

        info = TextView(this).apply {
            text = "Pilih arsip RPF7 NONE/OPEN untuk mulai. Buat cadangan sebelum mengedit."
            textSize = 12.5f
            setTextColor(Color.rgb(154, 163, 178))
            setPadding(0, dp(10), 0, dp(4))
        }
        main.addView(info)

        // Breadcrumb folder (bisa digeser menyamping bila panjang).
        breadcrumbContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        main.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(breadcrumbContainer)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Pencarian file di folder aktif.
        searchInput = EditText(this).apply {
            hint = "Cari file…"
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(139, 148, 167))
            background = roundedBg(Color.rgb(26, 30, 40), 14, Color.rgb(38, 44, 58))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            minHeight = dp(48)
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
        main.addView(searchInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })

        // Daftar file (scroll) di tengah.
        entriesContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val entriesScroll = ScrollView(this).apply {
            isFillViewport = true
            addView(entriesContainer)
        }
        main.addView(entriesScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        // Aksi sekunder sebagai chip menyamping, hanya bila relevan.
        actionContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(2))
        }
        main.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(actionContainer)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Kartu Auto rebuild + switch.
        val autoCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(Color.rgb(23, 27, 36), 16, Color.rgb(38, 44, 58))
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val autoTexts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        autoTexts.addView(TextView(this).apply {
            text = "Auto rebuild"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        autoTexts.addView(TextView(this).apply {
            text = "Replace langsung tersimpan"
            textSize = 12f
            setTextColor(Color.rgb(139, 148, 167))
        })
        autoCard.addView(autoTexts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        autoSwitch = Switch(this).apply {
            isChecked = autoRebuildEnabled
            contentDescription = "Auto rebuild"
            minHeight = dp(48)
            setOnCheckedChangeListener { _, checked ->
                if (checked != autoRebuildEnabled) toggleAutoRebuild(checked)
            }
        }
        autoCard.addView(autoSwitch)
        main.addView(autoCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        // Dua tombol utama di bawah.
        val mainButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        openButton = makeButton("Buka RPF", accent = false) {
            if (!blockedByAutoRebuild()) openFile.launch(arrayOf("*/*"))
        }
        addButton = makeButton("＋ Tambah file", accent = true) { launchAddFiles(rename = false) }
        mainButtons.addView(openButton, LinearLayout.LayoutParams(0, dp(54), 1f).apply { marginEnd = dp(8) })
        mainButtons.addView(addButton, LinearLayout.LayoutParams(0, dp(54), 1.4f))
        main.addView(mainButtons)


        // Editor XML layar-penuh (v9): menggantikan daftar file
        // sementara. EditText monospace tanpa wrap (scroll vertikal
        // dan horizontal) supaya indentasi terbaca apa adanya.
        editorContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(12))
            setBackgroundColor(Color.rgb(17, 19, 24))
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
        editorTitle = TextView(this).apply {
            text = "Edit XML"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        editorPath = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.rgb(139, 148, 167))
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
        editorStatus = TextView(this).apply {
            textSize = 12.5f
            setTextColor(Color.rgb(253, 186, 116))
            setPadding(0, dp(8), 0, 0)
            visibility = View.GONE
        }
        editorContainer.addView(editorStatus)
        val editorSearchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        editorSearch = EditText(this).apply {
            hint = "Cari teks di XML…"
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(139, 148, 167))
            background = roundedBg(Color.rgb(26, 30, 40), 14, Color.rgb(38, 44, 58))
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
        editorInput = EditText(this).apply {
            textSize = 13.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.rgb(242, 243, 247))
            setHintTextColor(Color.rgb(139, 148, 167))
            background = roundedBg(Color.rgb(13, 15, 20), 14, Color.rgb(38, 44, 58))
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
        editorContainer.addView(editorInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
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

        // Overlay progres saat rebuild/simpan berjalan.
        progressText = TextView(this).apply {
            text = "Rebuild berjalan…"
            textSize = 14f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(14), dp(16), dp(4))
        }
        val progressCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBg(Color.rgb(26, 30, 40), 20, Color.rgb(38, 44, 58))
            setPadding(dp(24), dp(22), dp(24), dp(18))
            addView(ProgressBar(this@MainActivity).apply {
                isIndeterminate = true
                contentDescription = "Rebuild berjalan"
            })
            addView(progressText)
            addView(TextView(this@MainActivity).apply {
                text = "Jangan tutup aplikasi."
                textSize = 12f
                setTextColor(Color.rgb(139, 148, 167))
                gravity = Gravity.CENTER
            })
        }
        progressOverlay = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(179, 17, 19, 24))
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            contentDescription = "Rebuild berjalan, tunggu sampai selesai"
            addView(progressCard, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply { marginStart = dp(32); marginEnd = dp(32) })
            setOnClickListener { toast("Rebuild berjalan, tunggu sampai selesai…") }
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(17, 19, 24))
            addView(main, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            addView(editorContainer, FrameLayout.LayoutParams(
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
                dp(16), dp(16) + insets.systemWindowInsetTop,
                dp(16), dp(12) + insets.systemWindowInsetBottom
            )
            editorContainer.setPadding(
                dp(16), dp(16) + insets.systemWindowInsetTop,
                dp(16), dp(12) + insets.systemWindowInsetBottom
            )
            insets
        }
        setContentView(root)
        root.requestApplyInsets()
        renderEntries()
        renderActions()
        showPreviousCrashIfAny()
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
        stagedReplacements.isNotEmpty() || stagedAdditions.isNotEmpty() || stagedDeletions.isNotEmpty()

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

    private fun showPreviousCrashIfAny() {
        try {
            val f = crashLogFile()
            if (!f.isFile || f.length() == 0L) return
            val text = f.readText().take(2000)
            darkAlertBuilder()
                .setTitle("Crash terakhir (diagnostik v11)")
                .setMessage(text + "\n\nScreenshot dialog ini dan kirim untuk diagnosis. Log juga tersimpan di: " + f.absolutePath)
                .setPositiveButton("TUTUP", null)
                .setOnDismissListener { try { f.delete() } catch (_: Throwable) {} }
                .create().showDark()
        } catch (_: Throwable) {
            // Log diagnostik tidak boleh menggagalkan launch.
        }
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

    /**
     * Semua dialog memakai tema gelap agar teks terang terbaca.
     * Tema aplikasi terang membuat dialog bawaan berlatar putih,
     * sehingga label menu berwarna putih tidak terlihat (bug v6).
     */
    private fun darkAlertBuilder(): AlertDialog.Builder =
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)

    /** Tampilkan dialog gelap #1A1E28 sudut membulat, teks terbaca. */
    private fun AlertDialog.showDark(): AlertDialog {
        show()
        window?.setBackgroundDrawable(
            roundedBg(Color.rgb(26, 30, 40), 20, Color.rgb(38, 44, 58))
        )
        findViewById<TextView>(android.R.id.title)?.setTextColor(Color.WHITE)
        findViewById<TextView>(android.R.id.message)
            ?.setTextColor(Color.rgb(203, 213, 225))
        for (which in intArrayOf(
            AlertDialog.BUTTON_POSITIVE,
            AlertDialog.BUTTON_NEGATIVE,
            AlertDialog.BUTTON_NEUTRAL
        )) {
            getButton(which)?.setTextColor(Color.rgb(167, 139, 250))
        }
        return this
    }

    private fun makeButton(label: String, accent: Boolean = true, action: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (accent) Color.WHITE else Color.rgb(226, 232, 240))
        gravity = Gravity.CENTER
        includeFontPadding = true
        minimumHeight = dp(52)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = roundedBg(
            if (accent) Color.rgb(124, 58, 237) else Color.rgb(35, 39, 51), 14
        )
        isClickable = true
        isFocusable = true
        contentDescription = label
        setOnClickListener { action() }
    }

    private fun makeChip(label: String, accent: Boolean, action: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 12.5f
        if (accent) typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (accent) Color.WHITE else Color.rgb(203, 213, 225))
        gravity = Gravity.CENTER
        maxLines = 1
        minHeight = dp(48)
        setPadding(dp(13), dp(8), dp(13), dp(8))
        background = roundedBg(
            if (accent) Color.rgb(124, 58, 237) else Color.rgb(35, 39, 51), 999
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
        progressOverlay.visibility = View.VISIBLE
    }

    private fun hideProgress() {
        if (::progressOverlay.isInitialized) progressOverlay.visibility = View.GONE
    }

    private fun renderBreadcrumb() {
        if (!::breadcrumbContainer.isInitialized) return
        breadcrumbContainer.removeAllViews()
        fun addChip(label: String, accent: Boolean, action: () -> Unit) {
            breadcrumbContainer.addView(makeChip(label, accent, action),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) })
        }
        fun addSeparator() {
            breadcrumbContainer.addView(TextView(this).apply {
                text = "›"
                textSize = 14f
                setTextColor(Color.rgb(100, 116, 139))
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
                info.text = "Folder utama arsip."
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
                    info.text = "Folder dibuka: " + currentFolderPath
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
            autoSwitch.contentDescription =
                if (autoRebuildRunning) "Auto rebuild sedang berjalan"
                else if (autoRebuildEnabled) "Auto rebuild aktif"
                else "Auto rebuild nonaktif"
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
        if (archive == null) return
        // Aksi sekunder sebagai chip; hanya yang relevan yang tampil.
        addAction("⇄ Replace / tambah banyak file", accent = true) { launchBatchFiles() }
        addAction("Tambah dengan nama lain") { launchAddFiles(rename = true) }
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
                stagedReplacements.clear()
                stagedAdditions.clear()
                stagedDeletions.clear()
                selectedEntry = null
                refreshStatus()
                renderEntries()
                renderActions()
            }
        }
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

    private fun addAction(label: String, accent: Boolean = false, action: () -> Unit) {
        actionContainer.addView(makeChip(label, accent = accent, action),
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) })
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

    private data class AddCandidate(
        val file: File,
        val originalName: String,
        val targetPath: String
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
        info.text = "Menyiapkan ${picked.size} file untuk ditambahkan ke " +
            (if (folder.isEmpty()) "folder utama arsip" else folder) + "…"
        worker.execute {
            val candidates = mutableListOf<AddCandidate>()
            val rejected = mutableListOf<String>()
            for ((uri, originalName) in picked) {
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
                        val error = validateAddition(staged, originalName, targetPath)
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
                when {
                    candidates.isEmpty() -> {
                        val summary = "Tambah file selesai: 0 ditambahkan, 0 replace, ${rejected.size} ditolak." +
                            if (rejected.isNotEmpty()) " " + rejected.joinToString(" ") else ""
                        info.text = summary
                        toast(summary)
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
        val input = EditText(this).apply {
            setText(candidate.targetPath)
            hint = "player_one/namafile.ydd"
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(139, 148, 167))
            background = roundedBg(Color.rgb(17, 19, 24), 12, Color.rgb(38, 44, 58))
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minHeight = dp(48)
            contentDescription = "Path tujuan di dalam RPF"
            setSelection(text.length)
        }
        darkAlertBuilder()
            .setTitle("Tambah file .ydd/.ytd/.ymt/.yft")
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
    private fun applyAddCandidates(candidates: List<AddCandidate>, priorRejected: List<String>) {
        val parsed = archive
        if (parsed == null) {
            candidates.forEach { it.file.delete() }
            toast("Buka arsip terlebih dahulu.")
            return
        }
        val rejected = priorRejected.toMutableList()
        // Hasil akhir per path tujuan (lowercase): file terakhir menang.
        data class Applied(val candidate: AddCandidate, val canonicalPath: String, val isReplace: Boolean)
        val appliedByKey = linkedMapOf<String, Applied>()

        for (candidate in candidates) {
            val error = validateAddition(candidate.file, candidate.originalName, candidate.targetPath)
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
            if (existing != null && existing.encrypted) {
                rejected.add("${candidate.originalName} ditolak: ${existing.displayPath} terenkripsi, replace belum didukung.")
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

        val appliedCount = added + replaced
        val summary = "Tambah file selesai: $added ditambahkan, $replaced replace, ${rejected.size} ditolak." +
            when {
                rejected.isNotEmpty() -> " " + rejected.joinToString(" ")
                autoRebuildEnabled && appliedCount > 0 -> " Auto rebuild dimulai…"
                else -> " Tekan " + saveLabel() + " untuk menerapkan."
            }
        info.text = summary
        toast(summary)
        renderEntries()
        renderActions()
        refreshStatus()
        // Satu auto rebuild untuk seluruh batch; jika semua ditolak,
        // tidak ada auto rebuild.
        if (appliedCount > 0) maybeAutoSave()
    }


    // ---------- REPLACE / TAMBAH BANYAK FILE (v10) ----------

    private data class BatchPlanItem(
        val file: File,
        val originalName: String,
        val targetPath: String,
        val isReplace: Boolean,
        val note: String?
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
                encrypted = entry.encrypted,
                markedDeleted = stagedDeletions.any {
                    it.equals(entry.displayPath, ignoreCase = true)
                }
            )
        }
        val stagedAdditionPaths = stagedAdditions.keys.toList()
        val picked = uris.map { uri -> uri to cleanFileName(queryName(uri)) }
        info.text = "Menyiapkan ${picked.size} file untuk replace/tambah banyak file…"
        worker.execute {
            val plan = mutableListOf<BatchPlanItem>()
            val skipped = mutableListOf<String>()
            // Duplikat nama di antara file terpilih: yang terakhir menang.
            val lastIndexByName = mutableMapOf<String, Int>()
            picked.forEachIndexed { index, (_, name) ->
                lastIndexByName[name.lowercase(Locale.US)] = index
            }
            picked.forEachIndexed { index, (uri, originalName) ->
                var staged: File? = null
                try {
                    if (originalName.isBlank()) {
                        skipped.add("File tanpa nama dilewati.")
                        return@forEachIndexed
                    }
                    if (lastIndexByName[originalName.lowercase(Locale.US)] != index) {
                        skipped.add(
                            "$originalName dilewati: ada file terpilih lain dengan nama sama, " +
                                "yang terakhir yang dipakai."
                        )
                        return@forEachIndexed
                    }
                    staged = copyUriToCache(uri, originalName)
                    val decision = planBatchMatch(
                        originalName, folder, entryInfos, stagedAdditionPaths
                    )
                    if (decision.action == "SKIP" || decision.targetPath == null) {
                        skipped.add(decision.reason ?: "$originalName dilewati.")
                        staged.delete()
                        return@forEachIndexed
                    }
                    val error = validateAddition(staged, originalName, decision.targetPath)
                    if (error != null) {
                        skipped.add(error)
                        staged.delete()
                        return@forEachIndexed
                    }
                    plan.add(
                        BatchPlanItem(
                            file = staged,
                            originalName = originalName,
                            targetPath = decision.targetPath,
                            isReplace = decision.action == "REPLACE",
                            note = decision.reason
                        )
                    )
                } catch (e: Throwable) {
                    staged?.delete()
                    skipped.add("$originalName dilewati: ${e.message ?: e.javaClass.simpleName}")
                }
            }
            runOnUiThread {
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
        val message = buildString {
            append("Replace ${replaces.size} file:\n")
            append(lines(replaces.map {
                it.targetPath + if (it.note != null) " (${it.note})" else ""
            }))
            append("\n\nTambah baru ${additions.size} file:\n")
            append(lines(additions.map {
                it.targetPath + if (it.note != null) " (${it.note})" else ""
            }))
            append("\n\nDilewati ${skipped.size} file:\n")
            append(lines(skipped))
            append(
                "\n\nPencocokan berdasarkan nama file: nama sama di folder ini " +
                    "di-replace di sini, nama unik di folder lain di-replace di " +
                    "path aslinya, nama yang tidak ditemukan ditambahkan baru " +
                    "di folder ini, nama ambigu dilewati."
            )
            if (plan.isNotEmpty()) {
                append(
                    if (autoRebuildEnabled) {
                        "\n\nTekan TERAPKAN: semua perubahan disimpan dengan " +
                            "SATU kali auto rebuild untuk seluruh batch."
                    } else {
                        "\n\nTekan TERAPKAN: semua perubahan disiapkan " +
                            "(DIUBAH/BARU), lalu tekan " + saveLabel() + "."
                    }
                )
            }
        }
        val body = TextView(this).apply {
            text = message
            textSize = 14f
            setTextColor(Color.rgb(242, 243, 247))
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val builder = darkAlertBuilder()
            .setTitle("Konfirmasi batch file")
            .setView(ScrollView(this).apply { addView(body) })
            .setOnCancelListener { plan.forEach { it.file.delete() } }
        if (plan.isEmpty()) {
            builder.setPositiveButton("TUTUP", null)
            info.text = "Batch selesai: 0 replace, 0 ditambah, ${skipped.size} dilewati."
        } else {
            builder.setNegativeButton("BATAL") { _, _ ->
                plan.forEach { it.file.delete() }
                info.text = "Batch dibatalkan, tidak ada perubahan."
                refreshStatus()
                renderActions()
            }
            builder.setPositiveButton("TERAPKAN") { _, _ ->
                if (blockedByAutoRebuild() || archive !== parsed) {
                    plan.forEach { it.file.delete() }
                    toast("Batch dibatalkan.")
                } else {
                    applyBatchPlan(plan, skipped)
                }
            }
        }
        builder.create().showDark()
    }

    /**
     * Terapkan seluruh rencana batch sekaligus ke staged changes level
     * saat ini, lalu SATU kali auto rebuild (bila aktif) untuk semua file.
     */
    private fun applyBatchPlan(plan: List<BatchPlanItem>, skipped: List<String>) {
        var replaced = 0
        var added = 0
        for (item in plan) {
            // Replace membatalkan tanda hapus pada path tujuan.
            val deletionKey = stagedDeletions.firstOrNull {
                it.equals(item.targetPath, ignoreCase = true)
            }
            if (deletionKey != null) stagedDeletions.remove(deletionKey)
            // Staged lama untuk path yang sama diganti file batch ini.
            val oldAdditionKey = stagedAdditions.keys.firstOrNull {
                it.equals(item.targetPath, ignoreCase = true)
            }
            val oldReplacementKey = stagedReplacements.keys.firstOrNull {
                it.equals(item.targetPath, ignoreCase = true)
            }
            if (oldAdditionKey != null) stagedAdditions.remove(oldAdditionKey)?.delete()
            if (oldReplacementKey != null) stagedReplacements.remove(oldReplacementKey)?.delete()
            if (item.isReplace) {
                stagedReplacements[item.targetPath] = item.file
                replaced++
            } else {
                stagedAdditions[item.targetPath] = item.file
                added++
            }
        }
        val applied = replaced + added
        val summary = "Batch selesai: $replaced replace, $added ditambah, " +
            "${skipped.size} dilewati." + when {
                applied == 0 -> ""
                autoRebuildEnabled -> " Auto rebuild dimulai (satu kali untuk seluruh batch)…"
                else -> " Tekan " + saveLabel() + " untuk menerapkan."
            }
        info.text = summary
        toast(summary)
        renderEntries()
        renderActions()
        refreshStatus()
        if (applied > 0) maybeAutoSave()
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
                    info.text = "RPF7 berhasil dibaca • ${formatSize(length)} • ${parsed.entryCount} entry. Ketuk folder/arsip untuk membuka, tahan untuk menu."
                    renderEntries()
                    renderActions()
                    refreshStatus()
                }
            } catch (e: Throwable) {
                runOnUiThread { info.text = describeError("Tidak dapat membuka arsip", e) }
            }
        }
    }

    private data class EntryRow(val entry: Rpf7Entry?, val stagedPath: String?)

    private fun entryTypeLabel(name: String, kind: RpfEntryKind): String {
        if (kind == RpfEntryKind.DIRECTORY) return "Folder"
        return when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
            "rpf" -> "Arsip RPF"
            "ydd" -> "Drawable"
            "ytd" -> "Texture"
            "ymt" -> "Metadata"
            "yft" -> "Fragment"
            "xml" -> "XML"
            "meta" -> "Meta XML"
            else -> if (kind == RpfEntryKind.RESOURCE) "Resource" else "File"
        }
    }

    private fun entryIcon(name: String, kind: RpfEntryKind): Pair<String, Int> {
        if (kind == RpfEntryKind.DIRECTORY) return "▣" to Color.rgb(69, 26, 3)
        return when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
            "rpf" -> "⬣" to Color.rgb(76, 29, 149)
            "ydd" -> "◆" to Color.rgb(49, 46, 129)
            "ytd" -> "▦" to Color.rgb(22, 78, 99)
            "ymt" -> "⬢" to Color.rgb(74, 4, 78)
            "yft" -> "▲" to Color.rgb(80, 7, 36)
            "xml", "meta" -> "</>" to Color.rgb(20, 83, 45)
            else -> "●" to Color.rgb(51, 65, 85)
        }
    }

    private fun statusChip(label: String, bg: Int, fg: Int) = TextView(this).apply {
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
            background = roundedBg(Color.rgb(26, 30, 40), 16, Color.rgb(38, 44, 58))
            setPadding(dp(20), dp(26), dp(20), dp(26))
        }
        card.addView(TextView(this).apply {
            text = icon; textSize = 30f; gravity = Gravity.CENTER
            setTextColor(Color.rgb(124, 58, 237))
        })
        card.addView(TextView(this).apply {
            text = title; textSize = 15f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(4))
        })
        card.addView(TextView(this).apply {
            text = hint; textSize = 12.5f
            setTextColor(Color.rgb(139, 148, 167)); gravity = Gravity.CENTER
        })
        entriesContainer.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
    }

    private fun renderEntries() {
        entriesContainer.removeAllViews()
        renderBreadcrumb()
        val parsed = archive
        if (parsed == null) {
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
        val allInFolder = parsed.entries
            .filter { it.index != 0 }
            .filter { entry -> entry.displayPath.trim('/').substringBeforeLast('/', "") == currentFolderPath }
        val stagedHere = stagedAdditions.keys
            .filter { it.substringBeforeLast('/', "") == currentFolderPath }
            .sorted()
        val allRows = allInFolder.map { EntryRow(it, null) } +
            stagedHere.map { EntryRow(null, it) }
        val filtered = if (searchQuery.isEmpty()) allRows else allRows.filter { row ->
            val name = row.entry?.name ?: row.stagedPath!!.substringAfterLast('/')
            name.contains(searchQuery, ignoreCase = true)
        }
        if (filtered.isEmpty()) {
            if (searchQuery.isNotEmpty()) {
                emptyState(
                    "⌕", "Tidak ada hasil",
                    "Tidak ada file yang cocok dengan \u201C" + searchQuery +
                        "\u201D di folder ini. Coba kata kunci lain."
                )
            } else {
                emptyState(
                    "▣", "Folder kosong",
                    "Belum ada file di folder ini.\nTekan Tambah file untuk menambahkan .ydd/.ytd/.ymt/.yft."
                )
            }
            return
        }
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
            entriesContainer.addView(TextView(this).apply {
                text = "Menampilkan semua ${filtered.size} entry di folder ini."
                textSize = 12f
                setTextColor(Color.rgb(139, 148, 167))
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(12))
            })
        }
    }

    private fun makeEntryCard(row: EntryRow, parsed: Rpf7Archive): LinearLayout {
        val entry = row.entry
        val stagedPath = row.stagedPath
        val name = entry?.name ?: stagedPath!!.substringAfterLast('/')
        val kind = entry?.kind
            ?: if (isResourceName(name)) RpfEntryKind.RESOURCE else RpfEntryKind.BINARY
        val displayPath = entry?.displayPath ?: stagedPath!!
        val deleted = entry != null && stagedDeletions.any {
            displayPath == it || displayPath.startsWith("$it/")
        }
        val replaced = entry != null && stagedReplacements.containsKey(displayPath)
        val isNew = stagedPath != null
        val isRpf = kind == RpfEntryKind.BINARY &&
            name.lowercase(Locale.US).endsWith(".rpf")
        val isXml = kind == RpfEntryKind.BINARY && isXmlName(name)
        val selected = entry != null && selectedEntry?.index == entry.index

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(
                if (selected) Color.rgb(42, 36, 64) else Color.rgb(26, 30, 40), 16,
                if (selected) Color.rgb(124, 58, 237) else Color.rgb(38, 44, 58)
            )
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minimumHeight = dp(64)
            isClickable = true
            isFocusable = true
            alpha = if (deleted) 0.55f else 1f
            contentDescription = when {
                kind == RpfEntryKind.DIRECTORY -> "Folder $name. Ketuk untuk membuka, tahan untuk menu."
                isRpf -> "Arsip $name. Ketuk untuk membuka, tahan untuk menu."
                isXml -> "$name. Ketuk untuk Edit XML, tahan untuk menu."
                isNew -> "File baru $name"
                else -> "$name. Ketuk untuk menu operasi."
            }
        }
        val (glyph, iconBg) = entryIcon(name, kind)
        card.addView(TextView(this).apply {
            text = glyph
            textSize = if (glyph.length > 1) 13f else 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(221, 214, 254))
            gravity = Gravity.CENTER
            background = roundedBg(iconBg, 12)
            contentDescription = entryTypeLabel(name, kind)
        }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginEnd = dp(11) })

        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply {
            text = name
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            if (deleted) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        })
        val subText = when {
            kind == RpfEntryKind.DIRECTORY -> {
                val childPath = displayPath.trim('/')
                val count = parsed.entries.count {
                    it.index != 0 &&
                        it.displayPath.trim('/').substringBeforeLast('/', "") == childPath
                } + stagedAdditions.keys.count {
                    it.substringBeforeLast('/', "") == childPath
                }
                "Folder · $count item"
            }
            isNew -> entryTypeLabel(name, kind) + " · " +
                formatSize(stagedAdditions[stagedPath]?.length() ?: 0L)
            kind == RpfEntryKind.RESOURCE ->
                entryTypeLabel(name, kind) + " · " + formatSize(entry!!.storedSize)
            else -> entryTypeLabel(name, kind) + " · " +
                formatSize(if (entry!!.uncompressedSize > 0L) entry.uncompressedSize else entry.storedSize)
        }
        texts.addView(TextView(this).apply {
            text = subText
            textSize = 12f
            setTextColor(Color.rgb(139, 148, 167))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        card.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        when {
            deleted -> card.addView(statusChip("DIHAPUS", Color.rgb(69, 10, 10), Color.rgb(252, 165, 165)))
            isNew -> card.addView(statusChip("BARU", Color.rgb(20, 83, 45), Color.rgb(134, 239, 172)))
            replaced -> card.addView(statusChip("DIUBAH", Color.rgb(69, 26, 3), Color.rgb(253, 186, 116)))
            kind == RpfEntryKind.DIRECTORY || isRpf || isXml -> card.addView(TextView(this).apply {
                text = "›"; textSize = 20f
                setTextColor(Color.rgb(100, 116, 139))
                gravity = Gravity.CENTER
                setPadding(dp(6), 0, dp(2), 0)
            })
        }

        card.setOnClickListener {
            if (blockedByAutoRebuild()) return@setOnClickListener
            when {
                isNew && isXml -> openXmlEditor(null, displayPath)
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
                    info.text = "Folder dibuka: " + currentFolderPath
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
            if (entry != null) {
                selectedEntry = entry
                renderEntries()
                renderActions()
                showEntryOperations(entry)
            }
            true
        }
        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) }
        card.layoutParams = params
        return card
    }

    private fun showEntryOperations(entry: Rpf7Entry) {
        if (blockedByAutoRebuild()) return
        data class MenuAction(val icon: String, val label: String, val danger: Boolean, val action: () -> Unit)
        val options = mutableListOf<MenuAction>()
        if (entry.kind == RpfEntryKind.BINARY && entry.name.lowercase(Locale.US).endsWith(".rpf")) {
            options.add(MenuAction("⬣", "Buka arsip RPF di dalam", false) { openNestedArchive(entry) })
        }
        if (entry.kind == RpfEntryKind.BINARY && isXmlName(entry.name)) {
            options.add(MenuAction("</>", "Edit XML", false) {
                openXmlEditor(entry, null)
            })
        }
        if (entry.kind == RpfEntryKind.BINARY || entry.kind == RpfEntryKind.RESOURCE) {
            options.add(MenuAction("⇩", if (entry.kind == RpfEntryKind.RESOURCE) "Ekstrak resource" else "Ekstrak file", false) {
                if (entry.encrypted) toast("Entry terenkripsi belum didukung.")
                else { pendingExtract = entry; saveExtracted.launch(entry.name) }
            })
            // Replace tersedia di semua level, termasuk di dalam nested
            // RPF seperti streamedpeds_players.rpf (.ydd/.ytd/.ymt/.yft).
            options.add(MenuAction("⇄", if (entry.kind == RpfEntryKind.RESOURCE) "Ganti / Replace resource" else "Ganti / Replace file", false) {
                if (entry.encrypted) toast("Resource terenkripsi belum didukung.")
                else { pendingReplacement = entry; chooseReplacement.launch(arrayOf("*/*")) }
            })
        }
        options.add(MenuAction("＋", "Tambah file ke arsip", false) { launchAddFiles(rename = false) })
        options.add(MenuAction("⇄", "Replace / tambah banyak file", false) { launchBatchFiles() })
        options.add(MenuAction("✎", "Tambah dengan nama lain", false) { launchAddFiles(rename = true) })
        if (hasStagedChanges()) {
            options.add(MenuAction("✓", if (currentArchiveFile != null) "Simpan ke arsip induk" else "Simpan perubahan", false) {
                confirmSaveChanges()
            })
            options.add(MenuAction("↩", "Batalkan perubahan", false) {
                if (blockedByAutoRebuild()) return@MenuAction
                stagedReplacements.clear()
                stagedAdditions.clear()
                stagedDeletions.clear()
                selectedEntry = null
                refreshStatus()
                renderEntries()
                renderActions()
            })
        }
        if (entry.index != 0) {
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
                        stagedReplacements.remove(entry.displayPath)
                        stagedAdditions.remove(entry.displayPath)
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
        container.addView(TextView(this).apply {
            text = entry.displayPath
            textSize = 12f
            setTextColor(Color.rgb(139, 148, 167))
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
            row.addView(TextView(this).apply {
                text = option.icon
                textSize = 16f
                gravity = Gravity.CENTER
                setTextColor(
                    if (option.danger) Color.rgb(248, 113, 113)
                    else Color.rgb(167, 139, 250)
                )
            }, LinearLayout.LayoutParams(dp(36), ViewGroup.LayoutParams.WRAP_CONTENT))
            row.addView(TextView(this).apply {
                // Keterangan teks tiap simbol, selalu terbaca di latar gelap.
                text = option.label
                textSize = 15f
                maxLines = 2
                setTextColor(
                    if (option.danger) Color.rgb(248, 113, 113)
                    else Color.rgb(242, 243, 247)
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
                    entry.uncompressedSize > cap ->
                        throw XmlTooLargeException()
                    nestedSource != null ->
                        ParcelFileDescriptor.open(
                            nestedSource, ParcelFileDescriptor.MODE_READ_ONLY
                        ).use { pfd ->
                            val (out, limited) = limitedOutput(cap)
                            Rpf7Archive.extractBinary(pfd, entry, limited)
                            out.toByteArray()
                        }
                    topUri != null ->
                        (contentResolver.openFileDescriptor(topUri, "r")
                            ?: throw IllegalStateException(
                                "Sumber arsip tidak dapat dibuka."
                            )).use { pfd ->
                            val (out, limited) = limitedOutput(cap)
                            Rpf7Archive.extractBinary(pfd, entry, limited)
                            out.toByteArray()
                        }
                    else -> throw IllegalStateException(
                        "Sumber arsip tidak tersedia."
                    )
                }
                val decoded = decodeXmlBytes(bytes)
                if (!isProbablyXmlText(decoded.text)) {
                    throw IllegalStateException(
                        "File ini bukan XML teks (kemungkinan binary PSO), " +
                            "belum bisa diedit di sini. Gunakan Ekstrak lalu " +
                            "Ganti / Replace bila perlu."
                    )
                }
                val originalError = validateXmlWithPullParser(decoded.text)
                runOnUiThread {
                    hideProgress()
                    editorEntry = entry
                    editorStagedPath = stagedPath
                    editorOriginalText = decoded.text
                    editorDecoded = decoded
                    editorTitle.text = name
                    editorPath.text = displayPath
                    editorSearch.setText("")
                    editorInput.setText(decoded.text)
                    editorInput.setSelection(0)
                    if (originalError != null) {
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
                    editorInput.requestFocus()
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
        editorContainer.visibility = View.GONE
        editorEntry = null
        editorStagedPath = null
        editorOriginalText = ""
        editorDecoded = null
        renderEntries()
        renderActions()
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
        editorInput.requestFocus()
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
        val error = validateXmlWithPullParser(text)
        if (error != null) {
            darkAlertBuilder()
                .setTitle("XML tidak valid, belum disimpan")
                .setMessage(error)
                .setPositiveButton("OK", null)
                .create().showDark()
            return
        }
        val bytes = try {
            encodeXmlText(decoded, text)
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

    private fun openNestedArchive(entry: Rpf7Entry) {
        if (blockedByAutoRebuild()) return
        if (entry.encrypted) return toast("File RPF ini terenkripsi dan belum dapat dibuka.")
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
                            stagedDeletions = LinkedHashSet(stagedDeletions)
                        )
                    )
                    currentParentEntryPath = entry.displayPath
                    stagedReplacements = linkedMapOf()
                    stagedAdditions = linkedMapOf()
                    stagedDeletions = linkedSetOf()
                    currentFolderPath = ""
                    visibleEntryLimit = 200
                    clearSearch()
                    archive = parsed
                    currentArchiveFile = file
                    selectedEntry = null
                    fileName.text = entry.name
                    info.text = "Arsip di dalam dibuka • " + formatSize(file.length()) + " • " + parsed.entryCount + " entry. Ketuk folder untuk membuka, tahan file untuk menu."
                    renderEntries()
                    renderActions()
                    refreshStatus()
                }
            } catch (e: Throwable) {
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
                    "Ada ${stagedReplacements.size + stagedAdditions.size + stagedDeletions.size} " +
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
        currentArchiveFile?.delete()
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
        if (rebuiltNested != null && parentEntryPath != null) {
            val old = stagedReplacements.put(parentEntryPath, rebuiltNested)
            if (old != null && old != rebuiltNested) old.delete()
            stagedAdditions.remove(parentEntryPath)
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
                            replacementsSnapshot, additionsSnapshot, deletionsSnapshot
                        )
                    }
                }
                // Validasi hasil rebuild bisa di-parse ulang sebelum
                // di-stage ke parent, supaya parent tidak menerima file rusak.
                ParcelFileDescriptor.open(temp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    Rpf7Archive.parse(pfd, temp.length())
                }
                runOnUiThread {
                    hideProgress()
                    toast("Rebuild $nestedTitle selesai: ${result.entryCount} entry, ${formatSize(result.outputBytes)}")
                    doNavigateToParent(temp)
                }
            } catch (e: Throwable) {
                temp.delete()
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
        worker.execute {
            try {
                val name = queryName(uri).replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
                val target = File(cacheDir, "staged_${System.nanoTime()}_$name")
                contentResolver.openInputStream(uri)?.use { input ->
                    target.outputStream().buffered(1024 * 1024).use { output ->
                        input.copyTo(output, 1024 * 1024)
                    }
                } ?: throw IllegalStateException("File sumber tidak dapat dibaca.")
                runOnUiThread { done(target) }
            } catch (e: Throwable) {
                runOnUiThread { toast(describeError("Gagal menyiapkan file", e)) }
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

    private fun saveChangesInPlace() {
        if (blockedByAutoRebuild()) return
        if (currentArchiveFile != null) return saveChangesToParent()
        val sourceUri = selectedUri ?: return toast("Sumber arsip tidak tersedia.")
        val parsed = archive ?: return toast("Buka arsip terlebih dahulu.")
        val replacementsSnapshot = LinkedHashMap(stagedReplacements)
        val additionsSnapshot = LinkedHashMap(stagedAdditions)
        val deletionsSnapshot = LinkedHashSet(stagedDeletions)
        info.text = "Menyimpan perubahan ke arsip yang sama… Jangan tutup aplikasi."
        showProgress("Menyimpan perubahan…")
        worker.execute {
            val temp = File(cacheDir, "rpf_inplace_${System.nanoTime()}.tmp")
            try {
                val input = contentResolver.openFileDescriptor(sourceUri, "r")
                    ?: throw IllegalStateException("Arsip sumber tidak dapat dibaca.")
                val output = ParcelFileDescriptor.open(temp,
                    ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_TRUNCATE)
                val result = input.use { src ->
                    output.use { dst ->
                        Rpf7Writer.rebuild(src, parsed, dst, replacementsSnapshot, additionsSnapshot, deletionsSnapshot)
                    }
                }
                contentResolver.openOutputStream(sourceUri, "wt")?.use { out ->
                    FileInputStream(temp).use { inputFile -> inputFile.copyTo(out, 1024 * 1024) }
                } ?: throw IllegalStateException("Penyedia file tidak mengizinkan penulisan. File asli belum ditimpa; hasil rebuild dibuang.")
                // Parse ulang file yang baru ditulis supaya metadata
                // (offset/ukuran entry, termasuk nested .rpf) sesuai
                // dengan isi file sekarang untuk edit berikutnya.
                val reparsed = contentResolver.openFileDescriptor(sourceUri, "r")?.use { pfd ->
                    val len = try { Os.fstat(pfd.fileDescriptor).st_size } catch (_: Throwable) { result.outputBytes }
                    Rpf7Archive.parse(pfd, if (len > 0L) len else result.outputBytes)
                }
                runOnUiThread {
                    hideProgress()
                    stagedReplacements.clear()
                    stagedAdditions.clear()
                    stagedDeletions.clear()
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
                    info.text = describeError("Simpan gagal", e)
                    toast(describeError("Simpan gagal. File asli mungkin tidak dapat ditulis", e))
                }
            } finally {
                temp.delete()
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
                        Rpf7Writer.rebuild(src, parsed, dst, stagedReplacements, stagedAdditions, stagedDeletions)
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
                it.stagedDeletions.isNotEmpty()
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
        val deletions: LinkedHashSet<String>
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
                    deletions = LinkedHashSet(level.stagedDeletions)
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
                deletions = LinkedHashSet(stagedDeletions)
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

        autoRebuildRunning = true
        info.text = "Auto rebuild: memulai… Jangan tutup aplikasi."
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
                                replacements, additions, deletions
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
                contentResolver.openOutputStream(topUri, "wt")?.use { out ->
                    FileInputStream(rebuiltTop).use { inputFile ->
                        inputFile.copyTo(out, 1024 * 1024)
                    }
                } ?: throw IllegalStateException(
                    "Penyedia file tidak mengizinkan penulisan ke file asli."
                )

                // Verifikasi: parse ulang file asli yang baru ditulis.
                progress("Auto rebuild: memverifikasi file asli… Jangan tutup aplikasi.")
                val verifiedTop = contentResolver.openFileDescriptor(topUri, "r")?.use { pfd ->
                    val len = try {
                        Os.fstat(pfd.fileDescriptor).st_size
                    } catch (_: Throwable) { finalSize }
                    Rpf7Archive.parse(pfd, if (len > 0L) len else finalSize)
                } ?: throw IllegalStateException("File asli tidak dapat dibuka ulang untuk verifikasi.")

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
                            stagedDeletions = linkedSetOf()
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
                    selectedEntry = null
                    // Cache lama: ekstrak nested lama + file staged
                    // yang sudah tersimpan.
                    oldNestedFiles.forEach { if (it != newCurrentFile) it.delete() }
                    stagedFiles.forEach { it.delete() }
                    info.text = "Tersimpan otomatis • $topTitle • ${formatSize(finalSize)}"
                    toast("Tersimpan otomatis: $topTitle")
                    renderEntries()
                    renderActions()
                    refreshStatus()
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
                }
            }
        }
    }

    private fun refreshStatus() {
        val count = stagedReplacements.size + stagedAdditions.size + stagedDeletions.size
        info.text = "${info.text.toString().substringBefore("\nPerubahan:")}\nPerubahan: $count (replace ${stagedReplacements.size}, add ${stagedAdditions.size}, delete ${stagedDeletions.size})"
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

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
