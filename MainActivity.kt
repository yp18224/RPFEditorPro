package com.example.rpfeditor

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.OpenableColumns
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var info: TextView
    private lateinit var fileName: TextView
    private lateinit var entriesContainer: LinearLayout
    private lateinit var actionContainer: LinearLayout

    private var selectedUri: Uri? = null
    private var selectedEntry: Rpf7Entry? = null
    private var archive: Rpf7Archive? = null
    private var currentArchiveFile: File? = null
    private data class ArchiveLevel(val archive: Rpf7Archive, val sourceFile: File?, val title: String, val selected: Rpf7Entry?)
    private val archiveStack = mutableListOf<ArchiveLevel>()
    private var lastTappedEntryIndex = -1
    private var lastTappedAt = 0L
    private var stagedReplacements = linkedMapOf<String, File>()
    private var stagedAdditions = linkedMapOf<String, File>()
    private var stagedDeletions = linkedSetOf<String>()
    private var pendingExtract: Rpf7Entry? = null
    private var pendingReplacement: Rpf7Entry? = null
    private var pendingAdditionPath: String? = null

    private val openFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedUri = uri
            currentArchiveFile = null
            archiveStack.clear()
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
            stagedReplacements[entry.displayPath] = file
            refreshStatus()
            toast("Replace disiapkan: ${entry.displayPath}")
        }
    }

    private val chooseAddition = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val path = pendingAdditionPath
        if (uri != null && path != null) stageUri(uri) { file ->
            stagedAdditions[path] = file
            refreshStatus()
            toast("Add disiapkan: $path")
        }
    }

    private val saveExtracted = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val source = selectedUri
        val nestedSource = currentArchiveFile
        val entry = pendingExtract
        if (uri != null && entry != null) {
            if (nestedSource != null) extractToFile(uri, nestedSource, entry)
            else if (source != null) extractTo(uri, source, entry)
        }
    }

    private val saveRebuilt = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val source = selectedUri
        val parsed = archive
        if (uri != null && source != null && parsed != null) rebuildTo(uri, source, parsed)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(17, 19, 24)
        window.navigationBarColor = Color.rgb(17, 19, 24)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 24, 18, 18)
            setBackgroundColor(Color.rgb(17, 19, 24))
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, 24) }
        val title = TextView(this).apply {
            text = "RPF EDITOR PRO"
            textSize = 24f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
        }
        val subtitle = TextView(this).apply {
            text = "GTA V • RPF7 Legacy • editor preview"
            textSize = 14f
            setTextColor(Color.LTGRAY)
            setPadding(0, 6, 0, 20)
        }
        fileName = TextView(this).apply {
            text = "Belum ada file RPF dipilih"
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(0, 14, 0, 8)
        }
        info = TextView(this).apply {
            text = "Pilih arsip RPF7 NONE/OPEN untuk melihat isi, mengekstrak, menyiapkan perubahan, lalu rebuild ke file baru."
            textSize = 13f
            setTextColor(Color.LTGRAY)
            setPadding(0, 8, 0, 14)
        }
        actionContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        entriesContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        content.addView(title)
        content.addView(subtitle)
        content.addView(makeButton("BUKA FILE RPF") { openFile.launch(arrayOf("*/*")) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)).apply { bottomMargin = dp(10) })
        content.addView(fileName)
        content.addView(info)
        content.addView(section("2. PILIH FILE DI DAFTAR, LALU GUNAKAN OPERASI"))
        content.addView(TextView(this).apply { text = "Ketuk nama file di daftar isi arsip untuk memilihnya. Setelah itu tekan REPLACE FILE TERPILIH."; textSize = 12f; setTextColor(Color.LTGRAY); setPadding(0, 0, 0, 8) })
        content.addView(section("OPERASI FILE"))
        content.addView(actionContainer)
        content.addView(section("ISI ARSIP — ketuk file/folder untuk memilih"))
        content.addView(entriesContainer)
        content.addView(TextView(this).apply {
            text = "\nPERINGATAN: fitur edit/rebuild ini hanya untuk RPF7 NONE/OPEN tanpa resource RSC7 atau payload terenkripsi. Belum mendukung seluruh arsip GTA V retail/AES/NG atau Enhanced. Selalu simpan ke file baru dan uji salinan."
            textSize = 12f
            setTextColor(Color.rgb(255, 190, 110))
            setPadding(0, 18, 0, 10)
        })
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        renderActions()
    }

    private fun section(text: String) = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(Color.rgb(167, 139, 250))
        setPadding(0, 18, 0, 6)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun makeButton(label: String, action: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 16f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        includeFontPadding = true
        minHeight = dp(64)
        maxLines = 2
        setPadding(dp(14), dp(12), dp(14), dp(12))
        setBackgroundColor(Color.rgb(91, 63, 160))
        isClickable = true
        isFocusable = true
        contentDescription = label
        setOnClickListener { action() }
    }

    private fun renderActions() {
        actionContainer.removeAllViews()
        if (archiveStack.isNotEmpty()) addAction("KEMBALI KE ARSIP INDUK") { navigateToParent() }
        addAction("EKSTRAK FILE") {
            val entry = selectedEntry ?: return@addAction toast("Pilih file terlebih dahulu.")
            if (entry.kind != RpfEntryKind.BINARY) return@addAction toast("Hanya binary entry yang dapat diekstrak.")
            if (entry.encrypted) return@addAction toast("Entry terenkripsi belum didukung.")
            pendingExtract = entry
            saveExtracted.launch(entry.name)
        }
        addAction("GANTI / REPLACE FILE") {
            if (currentArchiveFile != null) return@addAction toast("Replace arsip bertingkat belum tersedia. Kembali ke arsip induk.")
            val entry = selectedEntry ?: return@addAction toast("Pilih file terlebih dahulu.")
            if (entry.kind != RpfEntryKind.BINARY) return@addAction toast("Replace hanya mendukung binary file.")
            pendingReplacement = entry
            chooseReplacement.launch(arrayOf("*/*"))
        }
        addAction("ADD FILE") { if (currentArchiveFile != null) toast("Tambah file pada arsip bertingkat belum tersedia.") else promptAddPath() }
        addAction("HAPUS FILE / FOLDER") {
            if (currentArchiveFile != null) return@addAction toast("Hapus pada arsip bertingkat belum tersedia.")
            val entry = selectedEntry ?: return@addAction toast("Pilih file/folder terlebih dahulu.")
            if (entry.index == 0) return@addAction toast("Root arsip tidak boleh dihapus.")
            stagedDeletions.add(entry.displayPath)
            stagedReplacements.remove(entry.displayPath)
            stagedAdditions.remove(entry.displayPath)
            selectedEntry = null
            refreshStatus()
            renderEntries()
        }
        addAction("BATALKAN PERUBAHAN") {
            stagedReplacements.clear()
            stagedAdditions.clear()
            stagedDeletions.clear()
            selectedEntry = null
            refreshStatus()
            renderEntries()
        }
        addAction("SIMPAN FILE RPF BARU") {
            if (currentArchiveFile != null) return@addAction toast("Simpan arsip bertingkat belum tersedia. Kembali ke arsip induk.")
            val parsed = archive ?: return@addAction toast("Buka arsip terlebih dahulu.")
            if (stagedReplacements.isEmpty() && stagedAdditions.isEmpty() && stagedDeletions.isEmpty()) {
                return@addAction toast("Belum ada perubahan.")
            }
            if (parsed.entries.any { it.kind == RpfEntryKind.RESOURCE || it.encrypted }) {
                return@addAction toast("Arsip memiliki resource/enkripsi yang belum didukung. Rebuild dibatalkan.")
            }
            saveRebuilt.launch("rebuilt_${fileName.text}.rpf")
        }
    }

    private fun addAction(label: String, action: () -> Unit) {
        actionContainer.addView(makeButton(label, action),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)).apply { topMargin = dp(8) })
    }

    private fun promptAddPath() {
        if (archive == null) return toast("Buka arsip terlebih dahulu.")
        val input = EditText(this).apply {
            hint = "contoh: x64/models/newfile.dat"
            setSingleLine(true)
        }
        AlertDialog.Builder(this)
            .setTitle("Path file baru di dalam RPF")
            .setMessage("Folder tujuan harus sudah ada di dalam arsip.")
            .setView(input)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Pilih file") { _, _ ->
                val path = input.text.toString().trim().replace('\\\\', '/')
                if (path.isBlank() || path.startsWith("/") || path.split('/').any { it.isBlank() || it == "." || it == ".." }) {
                    toast("Path tidak valid.")
                } else {
                    pendingAdditionPath = path
                    chooseAddition.launch(arrayOf("*/*"))
                }
            }.show()
    }

    private fun inspect(uri: Uri) {
        entriesContainer.removeAllViews()
        archive = null
        currentArchiveFile = null
        archiveStack.clear()
        renderActions()
        info.text = "Membaca metadata arsip…"
        val name = queryName(uri)
        fileName.text = name
        val length = querySize(uri)
        worker.execute {
            try {
                val pfd = contentResolver.openFileDescriptor(uri, "r")
                    ?: throw IllegalStateException("Tidak dapat membuka file.")
                val parsed = pfd.use { Rpf7Archive.parse(it, length) }
                runOnUiThread {
                    archive = parsed
                    info.text = "RPF7 berhasil dibaca • ${formatSize(length)} • ${parsed.entryCount} entry • tag enkripsi 0x${parsed.encryptionTag.toString(16)}"
                    renderEntries()
                    refreshStatus()
                }
            } catch (e: Exception) {
                runOnUiThread { info.text = "Tidak dapat membuka arsip: ${e.message ?: "kesalahan tidak diketahui"}" }
            }
        }
    }

    private fun renderEntries() {
        entriesContainer.removeAllViews()
        val parsed = archive ?: return
        parsed.entries.asSequence().filter { it.index != 0 }.take(1500).forEach { entry ->
            val deleted = stagedDeletions.any { entry.displayPath == it || entry.displayPath.startsWith("$it/") }
            val selected = selectedEntry?.index == entry.index
            val kind = when (entry.kind) {
                RpfEntryKind.DIRECTORY -> "FOLDER"
                RpfEntryKind.BINARY -> "FILE"
                RpfEntryKind.RESOURCE -> "RESOURCE"
            }
            val state = when {
                deleted -> " • DIHAPUS"
                stagedReplacements.containsKey(entry.displayPath) -> " • REPLACE"
                else -> ""
            }
            val row = TextView(this).apply {
                text = (if (entry.kind == RpfEntryKind.DIRECTORY) "📁 " else "   ") +
                    "$kind  ${entry.displayPath}$state" +
                    if (entry.kind == RpfEntryKind.BINARY) "\n      ${formatSize(entry.uncompressedSize)}" else ""
                textSize = 12.5f
                setTextColor(if (deleted) Color.GRAY else Color.WHITE)
                setPadding(10, 11, 10, 11)
                setBackgroundColor(if (selected) Color.rgb(65, 52, 100) else Color.TRANSPARENT)
                setOnClickListener {
                    val now = SystemClock.elapsedRealtime()
                    val doubleTap = lastTappedEntryIndex == entry.index && now - lastTappedAt <= 450L
                    lastTappedEntryIndex = entry.index
                    lastTappedAt = now
                    selectedEntry = entry
                    renderEntries()
                    renderActions()
                    if (doubleTap && entry.kind == RpfEntryKind.BINARY && entry.name.lowercase(Locale.US).endsWith(".rpf")) {
                        openNestedArchive(entry)
                    }
                }
            }
            entriesContainer.addView(row)
        }
        if (parsed.entries.size > 1501) {
            entriesContainer.addView(TextView(this).apply {
                text = "Daftar dibatasi 1.500 baris untuk menjaga performa tampilan."
                setTextColor(Color.LTGRAY)
            })
        }
    }

    private fun openNestedArchive(entry: Rpf7Entry) {
        if (entry.encrypted) return toast("File RPF ini terenkripsi dan belum dapat dibuka.")
        info.text = "Membuka arsip di dalam " + entry.name + "…"
        worker.execute {
            var nestedFile: File? = null
            try {
                val source = currentArchiveFile?.let {
                    ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY)
                } ?: (selectedUri?.let { contentResolver.openFileDescriptor(it, "r") }
                    ?: throw IllegalStateException("Sumber arsip tidak tersedia."))
                source.use { pfd ->
                    nestedFile = File(cacheDir, "nested_" + System.nanoTime() + "_" + entry.name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
                    nestedFile!!.outputStream().buffered(1024 * 1024).use { out ->
                        Rpf7Archive.extractBinary(pfd, entry, out)
                    }
                }
                val file = nestedFile!!
                val parsed = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    Rpf7Archive.parse(pfd, file.length())
                }
                runOnUiThread {
                    val parent = archive ?: return@runOnUiThread
                    archiveStack.add(ArchiveLevel(parent, currentArchiveFile, fileName.text.toString(), selectedEntry))
                    archive = parsed
                    currentArchiveFile = file
                    selectedEntry = null
                    fileName.text = entry.name
                    info.text = "Arsip RPF di dalam berhasil dibuka • " + formatSize(file.length()) + " • " + parsed.entryCount + " entry"
                    renderEntries()
                    renderActions()
                }
            } catch (e: Exception) {
                nestedFile?.delete()
                runOnUiThread {
                    info.text = "Tidak dapat membuka RPF di dalam: " + (e.message ?: "format belum didukung")
                    toast("Gagal membuka RPF di dalam arsip.")
                }
            }
        }
    }

    private fun navigateToParent() {
        if (archiveStack.isEmpty()) return
        currentArchiveFile?.delete()
        val parent = archiveStack.removeAt(archiveStack.lastIndex)
        archive = parent.archive
        currentArchiveFile = parent.sourceFile
        fileName.text = parent.title
        selectedEntry = parent.selected
        info.text = "Kembali ke arsip induk • " + (archive?.entryCount ?: 0) + " entry"
        renderEntries()
        renderActions()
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
            } catch (e: Exception) {
                runOnUiThread { toast("Gagal menyiapkan file: ${e.message}") }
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
                input.use { pfd -> output.use { out -> Rpf7Archive.extractBinary(pfd, entry, out) } }
                runOnUiThread { toast("Ekstraksi selesai: ${entry.name}") }
            } catch (e: Exception) {
                runOnUiThread { toast("Ekstraksi gagal: ${e.message}") }
            }
        }
    }

    private fun extractToFile(destination: Uri, source: File, entry: Rpf7Entry) {
        worker.execute {
            try {
                val input = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)
                val output = contentResolver.openOutputStream(destination)
                    ?: throw IllegalStateException("File tujuan tidak dapat dibuat.")
                input.use { pfd -> output.use { out -> Rpf7Archive.extractBinary(pfd, entry, out) } }
                runOnUiThread { toast("Ekstraksi selesai: ${entry.name}") }
            } catch (e: Exception) {
                runOnUiThread { toast("Ekstraksi gagal: ${e.message}") }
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
            } catch (e: Exception) {
                runOnUiThread {
                    info.text = "Rebuild gagal: ${e.message}"
                    toast("Rebuild gagal: ${e.message}")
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
        val gb = bytes / 1_000_000_000.0
        return if (gb >= 1.0) String.format(Locale.US, "%.2f GB", gb)
        else String.format(Locale.US, "%.2f MB", bytes / 1_000_000.0)
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
