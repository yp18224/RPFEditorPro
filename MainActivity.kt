package com.example.rpfeditor

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.system.Os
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
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import java.io.FileInputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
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
    private var lastTappedEntryIndex = -1
    private var lastTappedAt = 0L
    private var currentFolderPath = ""
    private var visibleEntryLimit = 500
    private var stagedReplacements = linkedMapOf<String, File>()
    private var stagedAdditions = linkedMapOf<String, File>()
    private var stagedDeletions = linkedSetOf<String>()
    private var pendingExtract: Rpf7Entry? = null
    private var pendingReplacement: Rpf7Entry? = null
    private var pendingAddFolder: String = ""
    private var pendingAddRename: Boolean = false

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
                if (blockedByAutoRebuild()) return
                when {
                    currentFolderPath.isNotEmpty() -> {
                        currentFolderPath = currentFolderPath.substringBeforeLast('/', "")
                        selectedEntry = null
                        lastTappedEntryIndex = -1
                        lastTappedAt = 0L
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
            text = "Pilih arsip RPF7 NONE/OPEN. Dengan AUTO REBUILD aktif, replace/tambah/hapus langsung me-rebuild dan tersimpan otomatis ke file asli."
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
        content.addView(makeButton("BUKA FILE RPF") {
            if (!blockedByAutoRebuild()) openFile.launch(arrayOf("*/*"))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)).apply { bottomMargin = dp(10) })
        content.addView(fileName)
        content.addView(info)
        content.addView(section("PILIH FILE — ketuk satu kali untuk menampilkan menu operasi"))
        content.addView(actionContainer)
        content.addView(section("ISI ARSIP — ketuk folder dua kali untuk membukanya"))
        content.addView(entriesContainer)
        content.addView(TextView(this).apply {
            text = "\nRPF7 Legacy NONE/OPEN. AUTO REBUILD aktif berarti setiap replace/tambah/hapus langsung menimpa file RPF asli. AES/NG dan resource terenkripsi belum didukung. Buat cadangan sebelum mengedit."
            textSize = 12f
            setTextColor(Color.rgb(255, 190, 110))
            setPadding(0, 18, 0, 10)
        })
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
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
            AlertDialog.Builder(this)
                .setTitle("Crash terakhir (diagnostik v5)")
                .setMessage(text + "\n\nScreenshot dialog ini dan kirim untuk diagnosis. Log juga tersimpan di: " + f.absolutePath)
                .setPositiveButton("TUTUP", null)
                .setOnDismissListener { try { f.delete() } catch (_: Throwable) {} }
                .show()
        } catch (_: Throwable) {
            // Log diagnostik tidak boleh menggagalkan launch.
        }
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
        actionContainer.visibility = android.view.View.VISIBLE
        // Toggle AUTO REBUILD selalu tampil, juga sebelum arsip dibuka.
        addAction(
            if (autoRebuildRunning) "AUTO REBUILD: BERJALAN…"
            else if (autoRebuildEnabled) "AUTO REBUILD: AKTIF"
            else "AUTO REBUILD: NONAKTIF"
        ) { toggleAutoRebuild() }
        if (archive == null) return
        if (archiveStack.isNotEmpty()) {
            addAction("KEMBALI KE ARSIP INDUK") { navigateToParent() }
        }
        if (currentFolderPath.isNotEmpty()) {
            addAction("KEMBALI KE FOLDER SEBELUMNYA") {
                currentFolderPath = currentFolderPath.substringBeforeLast('/', "")
                selectedEntry = null
                renderEntries()
                renderActions()
            }
        }
        // TAMBAH / SIMPAN / BATALKAN tersedia di semua level, termasuk
        // nested RPF. Di nested, simpan berarti rebuild nested ini lalu
        // stage hasilnya ke arsip induk; file asli belum ditimpa.
        addAction("TAMBAH FILE KE ARSIP") { launchAddFiles(rename = false) }
        addAction("TAMBAH DENGAN NAMA LAIN") { launchAddFiles(rename = true) }
        if (hasStagedChanges()) {
            addAction(saveLabel()) { confirmSaveChanges() }
            addAction("BATALKAN PERUBAHAN") {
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
        if (parsed.entries.any { it.encrypted }) {
            return toast("Arsip memiliki payload terenkripsi. Simpan dibatalkan.")
        }
        if (currentArchiveFile != null) {
            AlertDialog.Builder(this)
                .setTitle("Simpan ke arsip induk?")
                .setMessage(
                    "Arsip di dalam ini akan di-rebuild dan disiapkan sebagai " +
                        "perubahan di arsip induk. File asli belum ditimpa; " +
                        "kamu masih harus menekan SIMPAN di level teratas. " +
                        "Pastikan ruang kosong cukup untuk file sementara sebesar arsip ini. Lanjutkan?"
                )
                .setNegativeButton("BATAL", null)
                .setPositiveButton("SIMPAN KE ARSIP INDUK") { _, _ -> saveChangesToParent() }
                .show()
        } else {
            AlertDialog.Builder(this)
                .setTitle("Timpa arsip RPF asli?")
                .setMessage("Perubahan akan disimpan ke file RPF yang sedang dibuka, bukan membuat RPF baru. Sebaiknya buat salinan cadangan terlebih dahulu. Lanjutkan?")
                .setNegativeButton("BATAL", null)
                .setPositiveButton("TIMPA & SIMPAN") { _, _ -> saveChangesInPlace() }
                .show()
        }
    }

    private fun addAction(label: String, action: () -> Unit) {
        actionContainer.addView(makeButton(label, action),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)).apply { topMargin = dp(8) })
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
            if (file.length() >= 16_777_215L) {
                return "$originalName ditolak: ukuran resource ${formatSize(file.length())} (${file.length()} byte) mencapai/melebihi batas 24-bit RPF7 (<16.777.215 byte)."
            }
            val magic = ByteArray(4)
            val read = try {
                FileInputStream(file).use { input ->
                    var total = 0
                    while (total < 4) {
                        val n = input.read(magic, total, 4 - total)
                        if (n <= 0) break
                        total += n
                    }
                    total
                }
            } catch (_: Throwable) { 0 }
            if (read != 4 || !magic.contentEquals(byteArrayOf(0x52, 0x53, 0x43, 0x37))) {
                return "$originalName ditolak: file .$targetExt tidak memiliki header RSC7 valid."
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
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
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
            .show()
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

    private fun inspect(uri: Uri) {
        autoConsentGiven = false
        entriesContainer.removeAllViews()
        archive = null
        currentArchiveFile = null
        currentParentEntryPath = null
        archiveStack.clear()
        renderActions()
        info.text = "Membaca metadata arsip…"
        val name = queryName(uri)
        fileName.text = name
        visibleEntryLimit = 500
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
                    info.text = "RPF7 berhasil dibaca • ${formatSize(length)} • ${parsed.entryCount} entry • tag enkripsi 0x${parsed.encryptionTag.toString(16)}"
                    renderEntries()
                    refreshStatus()
                }
            } catch (e: Throwable) {
                runOnUiThread { info.text = describeError("Tidak dapat membuka arsip", e) }
            }
        }
    }

    private fun renderEntries() {
        entriesContainer.removeAllViews()
        val parsed = archive ?: return
        // Tanpa batas ukuran file: metadata tetap di-parse penuh (streaming, bukan
        // dimuat ke RAM sebagai ByteArray file), tapi UI hanya me-render 500 baris
        // pertama per folder. File RPF besar (mis. >400MB, ribuan entry) sebelumnya
        // membuat ribuan TextView sekaligus -> OOM / ANR / aplikasi tertutup.
        val allInFolder = parsed.entries
            .filter { it.index != 0 }
            .filter { entry -> entry.displayPath.trim('/').substringBeforeLast('/', "") == currentFolderPath }
        val shown = allInFolder.take(visibleEntryLimit)
        shown.forEach { entry ->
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
                    if (blockedByAutoRebuild()) return@setOnClickListener
                    val now = SystemClock.elapsedRealtime()
                    val isDoubleTap = lastTappedEntryIndex == entry.index && now - lastTappedAt < 550L
                    lastTappedEntryIndex = entry.index
                    lastTappedAt = now
                    if (entry.kind == RpfEntryKind.DIRECTORY) {
                        if (isDoubleTap) {
                            currentFolderPath = entry.displayPath.trim('/')
                            visibleEntryLimit = 500
                            selectedEntry = null
                            renderEntries()
                            renderActions()
                            info.text = "Folder dibuka: " + currentFolderPath
                        } else {
                            selectedEntry = entry
                            renderEntries()
                            renderActions()
                            toast("Ketuk folder dua kali untuk membukanya.")
                        }
                    } else {
                        selectedEntry = entry
                        renderEntries()
                        renderActions()
                        showEntryOperations(entry)
                    }
                }
            }
            entriesContainer.addView(row)
        }
        // File baru yang sudah di-stage di folder ini ditampilkan sebagai
        // baris BARU, walaupun belum ada di TOC arsip asli.
        val stagedHere = stagedAdditions.keys
            .filter { it.substringBeforeLast('/', "") == currentFolderPath }
            .sorted()
        for (path in stagedHere) {
            val name = path.substringAfterLast('/')
            val kind = if (isResourceName(name)) "RESOURCE" else "FILE"
            val row = TextView(this).apply {
                text = "   $kind  $path • BARU"
                textSize = 12.5f
                setTextColor(Color.rgb(167, 139, 250))
                setPadding(10, 11, 10, 11)
                setOnClickListener {
                    if (autoRebuildEnabled) {
                        toast("File baru: $path. Auto rebuild akan menyimpannya otomatis.")
                    } else {
                        toast("File baru disiapkan: $path. Tekan " + saveLabel() + " untuk menerapkan.")
                    }
                }
            }
            entriesContainer.addView(row)
        }
        if (allInFolder.size > shown.size) {
            val remaining = allInFolder.size - shown.size
            val more = makeButton("TAMPILKAN 500 LAGI  (sisa $remaining dari ${allInFolder.size})") {
                if (blockedByAutoRebuild()) return@makeButton
                visibleEntryLimit += 500
                renderEntries()
            }
            entriesContainer.addView(more, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)).apply { topMargin = dp(10) })
        } else if (allInFolder.size > 500) {
            val done = TextView(this).apply {
                text = "Menampilkan semua ${allInFolder.size} entry di folder ini."
                textSize = 12f
                setTextColor(Color.LTGRAY)
                setPadding(10, 12, 10, 12)
            }
            entriesContainer.addView(done)
        }
    }

    private fun showEntryOperations(entry: Rpf7Entry) {
        if (blockedByAutoRebuild()) return
        val options = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()
        if (entry.kind == RpfEntryKind.BINARY && entry.name.lowercase(Locale.US).endsWith(".rpf")) {
            options.add("BUKA ARSIP RPF DI DALAM")
            actions.add { openNestedArchive(entry) }
        }
        if (entry.kind == RpfEntryKind.BINARY || entry.kind == RpfEntryKind.RESOURCE) {
            options.add(if (entry.kind == RpfEntryKind.RESOURCE) "EKSTRAK RESOURCE" else "EKSTRAK FILE")
            actions.add {
                if (entry.encrypted) toast("Entry terenkripsi belum didukung.")
                else { pendingExtract = entry; saveExtracted.launch(entry.name) }
            }
            // Replace tersedia di semua level, termasuk di dalam nested
            // RPF seperti streamedpeds_players.rpf (.ydd/.ytd/.ymt/.yft).
            options.add(if (entry.kind == RpfEntryKind.RESOURCE) "GANTI / REPLACE RESOURCE" else "GANTI / REPLACE FILE")
            actions.add {
                if (entry.encrypted) toast("Resource terenkripsi belum didukung.")
                else { pendingReplacement = entry; chooseReplacement.launch(arrayOf("*/*")) }
            }
        }
        if (entry.index != 0) {
            options.add("HAPUS FILE / FOLDER")
            actions.add {
                AlertDialog.Builder(this)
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
                    }.show()
            }
        }
        options.add("TAMBAH FILE KE ARSIP")
        actions.add { launchAddFiles(rename = false) }
        options.add("TAMBAH DENGAN NAMA LAIN")
        actions.add { launchAddFiles(rename = true) }
        if (hasStagedChanges()) {
            options.add(saveLabel())
            actions.add { confirmSaveChanges() }
            options.add("BATALKAN PERUBAHAN")
            actions.add {
                if (blockedByAutoRebuild()) return@add
                stagedReplacements.clear()
                stagedAdditions.clear()
                stagedDeletions.clear()
                selectedEntry = null
                refreshStatus()
                renderEntries()
                renderActions()
            }
        }
        if (options.isEmpty()) {
            toast("Tidak ada operasi untuk item ini.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle(entry.name)
            .setItems(options.toTypedArray()) { _, which -> actions[which].invoke() }
            .setNegativeButton("TUTUP", null)
            .show()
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
                    visibleEntryLimit = 500
                    lastTappedEntryIndex = -1
                    lastTappedAt = 0L
                    archive = parsed
                    currentArchiveFile = file
                    selectedEntry = null
                    fileName.text = entry.name
                    info.text = "Arsip RPF di dalam berhasil dibuka • " + formatSize(file.length()) + " • " + parsed.entryCount + " entry"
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
            AlertDialog.Builder(this)
                .setTitle("Perubahan di arsip ini belum disimpan")
                .setMessage(
                    "Ada ${stagedReplacements.size + stagedAdditions.size + stagedDeletions.size} " +
                        "perubahan di arsip di dalam ini yang belum disimpan ke arsip induk. " +
                        "Simpan dulu, atau buang perubahan itu?"
                )
                .setNegativeButton("BATAL", null)
                .setNeutralButton("BUANG & KEMBALI") { _, _ -> doNavigateToParent(null) }
                .setPositiveButton("SIMPAN KE ARSIP INDUK") { _, _ -> saveChangesToParent() }
                .show()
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
        visibleEntryLimit = 500
        stagedReplacements = LinkedHashMap(parent.stagedReplacements)
        stagedAdditions = LinkedHashMap(parent.stagedAdditions)
        stagedDeletions = LinkedHashSet(parent.stagedDeletions)
        lastTappedEntryIndex = -1
        lastTappedAt = 0L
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
                    toast("Rebuild $nestedTitle selesai: ${result.entryCount} entry, ${formatSize(result.outputBytes)}")
                    doNavigateToParent(temp)
                }
            } catch (e: Throwable) {
                temp.delete()
                runOnUiThread {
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
                    stagedReplacements.clear()
                    stagedAdditions.clear()
                    stagedDeletions.clear()
                    if (reparsed != null) archive = reparsed
                    selectedEntry = null
                    currentFolderPath = ""
                    visibleEntryLimit = 500
                    info.text = "Perubahan tersimpan ke arsip yang sama • ${result.entryCount} entry • ${formatSize(result.outputBytes)}"
                    toast("Simpan berhasil. Arsip asli telah ditimpa.")
                    renderEntries()
                    renderActions()
                    refreshStatus()
                }
            } catch (e: Throwable) {
                runOnUiThread {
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

    private fun toggleAutoRebuild() {
        if (blockedByAutoRebuild()) return
        autoRebuildEnabled = !autoRebuildEnabled
        getSharedPreferences("rpf_editor", MODE_PRIVATE)
            .edit().putBoolean("auto_rebuild", autoRebuildEnabled).apply()
        if (autoRebuildEnabled) {
            // Menyalakan sendiri dianggap persetujuan untuk arsip ini.
            autoConsentGiven = true
            toast("AUTO REBUILD: AKTIF. Replace/tambah/hapus akan langsung tersimpan otomatis.")
            renderActions()
            maybeAutoSave()
        } else {
            autoConsentGiven = false
            toast("AUTO REBUILD: NONAKTIF. Gunakan tombol SIMPAN seperti sebelumnya.")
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
        if (allArchives.any { parsed -> parsed.entries.any { it.encrypted } }) {
            info.text = "Auto rebuild dibatalkan: arsip memiliki payload terenkripsi (AES/NG belum didukung). Perubahan tetap disiapkan."
            toast("Arsip memiliki payload terenkripsi. Auto rebuild dibatalkan.")
            return
        }
        if (!autoConsentGiven) {
            AlertDialog.Builder(this)
                .setTitle("Auto rebuild & simpan otomatis?")
                .setMessage(
                    "Dengan AUTO REBUILD aktif, setiap replace, tambah, dan hapus file " +
                        "akan langsung me-rebuild arsip ini (termasuk arsip induknya) dan " +
                        "menimpa file RPF asli, tanpa menekan tombol simpan.\n\n" +
                        "Sebaiknya buat salinan cadangan file RPF asli terlebih dahulu. " +
                        "Auto rebuild bisa dimatikan kapan saja lewat tombol AUTO REBUILD.\n\n" +
                        "Aktifkan dan simpan perubahan ini sekarang?"
                )
                .setCancelable(false)
                .setNegativeButton("SIMPAN MANUAL SAJA") { _, _ ->
                    autoRebuildEnabled = false
                    autoConsentGiven = false
                    getSharedPreferences("rpf_editor", MODE_PRIVATE)
                        .edit().putBoolean("auto_rebuild", false).apply()
                    info.text = "Auto rebuild dimatikan. Perubahan tetap disiapkan; tekan " +
                        saveLabel() + " untuk menyimpan manual."
                    toast("AUTO REBUILD: NONAKTIF. Perubahan tetap disiapkan.")
                    renderActions()
                    refreshStatus()
                }
                .setPositiveButton("AKTIFKAN & SIMPAN") { _, _ ->
                    autoConsentGiven = true
                    startAutoRebuild()
                }
                .show()
            return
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
        renderActions()

        worker.execute {
            val temps = mutableListOf<File>()
            val restoreFiles = mutableListOf<File>()
            var finalTemp: File? = null
            var writeStarted = false
            fun progress(message: String) {
                runOnUiThread { if (autoRebuildRunning) info.text = message }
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
                    lastTappedEntryIndex = -1
                    lastTappedAt = 0L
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
