package com.zeus.filemanager

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.drawable.IconCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class MainActivity : AppCompatActivity() {

    private var currentDir: DocumentFile? = null
    private val selected = mutableSetOf<String>()
    private lateinit var fileList: ListView
    private lateinit var tvPath: TextView
    private lateinit var tvEmpty: TextView
    private var adapter: FileAdapter? = null
    private lateinit var permissionsHelper: PermissionsHelper

    // Clipboard para copiar/mover (SAF)
    private data class ClipItem(val file: DocumentFile, val move: Boolean)
    private val clipboard = mutableListOf<ClipItem>()

    private val reqOpenFolder = 1001
    private val reqExtractZip = 1002

    // ---------- Categorias ----------
    private enum class Category(val label: String, val exts: Set<String>) {
        ALL("Todas", emptySet()),
        IMAGES("Imagens", setOf("png","jpg","jpeg","gif","webp","bmp","svg")),
        VIDEOS("Vídeos", setOf("mp4","mkv","avi","mov","webm")),
        AUDIO("Áudios", setOf("mp3","wav","ogg","m4a","aac","flac")),
        DOCS("Documentos", setOf("pdf","doc","docx","txt","md","xls","xlsx","ppt","pptx")),
        APKS("APKs", setOf("apk")),
    }
    private var currentCategory: Category = Category.ALL

    private fun matchesCategory(file: DocumentFile, cat: Category): Boolean {
        if (cat == Category.ALL) return true
        if (file.isDirectory) return false
        val name = file.name?.lowercase() ?: return false
        val ext = name.substringAfterLast('.', "")
        return ext in cat.exts
    }

    // ---------- Ocultar / Favoritos / Recentes ----------
    private fun prefs() = getSharedPreferences("zeus_extras", MODE_PRIVATE)
    private fun getHiddenSet(): Set<String> =
        prefs().getStringSet("hidden", emptySet()) ?: emptySet()
    private fun toggleHidden(path: String) {
        val set = getHiddenSet().toMutableSet()
        if (path in set) set.remove(path) else set.add(path)
        prefs().edit().putStringSet("hidden", set).apply()
    }
    private fun isHidden(path: String): Boolean = path in getHiddenSet()

    private fun getFavorites(): Set<String> =
        prefs().getStringSet("favorites", emptySet()) ?: emptySet()
    private fun toggleFavorite(path: String) {
        val set = getFavorites().toMutableSet()
        if (path in set) set.remove(path) else set.add(path)
        prefs().edit().putStringSet("favorites", set).apply()
    }
    private fun isFavorite(path: String): Boolean = path in getFavorites()

    private fun pushRecent(name: String) {
        val recents = prefs().getString("recents", "") ?: ""
        val list = recents.split(",").filter { it.isNotEmpty() }.toMutableList()
        list.remove(name); list.add(0, name)
        prefs().edit().putString("recents", list.take(50).joinToString(",")).apply()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        permissionsHelper = PermissionsHelper(this)

        fileList = findViewById(R.id.fileList)
        tvPath = findViewById(R.id.tvPath)
        tvEmpty = findViewById(R.id.tvEmpty)

        findViewById<Button>(R.id.btnOpenFolder).setOnClickListener { openFolderPicker() }
        findViewById<Button>(R.id.btnZipSelected).setOnClickListener { compressSelected() }
        findViewById<Button>(R.id.btnExtract).setOnClickListener { pickZipToExtract() }
        findViewById<Button>(R.id.btnVault).setOnClickListener {
            startActivity(Intent(this, VaultActivity::class.java))
        }
        findViewById<Button>(R.id.btnAppManager).setOnClickListener {
            startActivity(Intent(this, AppManagerActivity::class.java))
        }
        findViewById<Button>(R.id.btnCloud).setOnClickListener {
            startActivity(Intent(this, CloudActivity::class.java))
        }
        findViewById<Button>(R.id.btnLocalTransfer).setOnClickListener {
            startActivity(Intent(this, LocalTransferActivity::class.java))
        }
        findViewById<Button>(R.id.btnTransferStation).setOnClickListener {
            startActivity(Intent(this, TransferStationActivity::class.java))
        }
        findViewById<Button>(R.id.btnDualPane).setOnClickListener {
            startActivity(Intent(this, DualPaneActivity::class.java))
        }
        findViewById<Button>(R.id.btnUsb).setOnClickListener {
            startActivity(Intent(this, UsbActivity::class.java))
        }
        findViewById<Button>(R.id.btnCast).setOnClickListener {
            startActivity(Intent(this, CastActivity::class.java))
        }

        // Ações de arquivo
        findViewById<Button>(R.id.btnAnalyze).setOnClickListener { analyzeCurrentFolder() }
        findViewById<Button>(R.id.btnZipFolder).setOnClickListener { compressWholeFolder() }
        findViewById<Button>(R.id.btnNewFolder).setOnClickListener { promptCreateFolder() }
        findViewById<Button>(R.id.btnCopy).setOnClickListener { copySelected(move = false) }
        findViewById<Button>(R.id.btnMove).setOnClickListener { copySelected(move = true) }
        findViewById<Button>(R.id.btnPaste).setOnClickListener { pasteClipboard() }
        findViewById<Button>(R.id.btnRename).setOnClickListener { promptRenameSelected() }
        findViewById<Button>(R.id.btnDelete).setOnClickListener { confirmDeleteSelected() }
        findViewById<Button>(R.id.btnTheme).setOnClickListener { toggleTheme() }

        fileList.setOnItemClickListener { _, _, position, _ ->
            val entry = adapter?.getItem(position) ?: return@setOnItemClickListener
            if (entry.isDirectory) navigateInto(entry.file)
            else openFile(entry.file)
        }
        fileList.setOnItemLongClickListener { _, _, position, _ ->
            val entry = adapter?.getItem(position) ?: return@setOnItemLongClickListener true
            showFileActions(entry.file)
            true
        }

        applySavedTheme()
        requestEssentialPermissions()
        setupCategoryChips()
        createShortcuts()
        handleCategoryIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleCategoryIntent(intent)
    }

    private fun handleCategoryIntent(intent: Intent?) {
        val catName = intent?.getStringExtra("category") ?: return
        val cat = Category.values().firstOrNull { it.name == catName } ?: return
        currentCategory = cat
        refreshList()
    }

    // ---------- Permissões em runtime ----------
    private fun requestEssentialPermissions() {
        if (!permissionsHelper.hasMediaPermissions()) {
            permissionsHelper.requestMediaPermissions { granted ->
                if (!granted) toast("Permissão de mídia negada — alguns recursos limitados")
                requestNotificationsThenStorage()
            }
        } else {
            requestNotificationsThenStorage()
        }
    }

    private fun requestNotificationsThenStorage() {
        if (!permissionsHelper.hasNotificationsPermission()) {
            permissionsHelper.requestNotifications { requestStorageHint() }
        } else {
            requestStorageHint()
        }
    }

    private fun requestStorageHint() {
        // SAF não requer MANAGE_EXTERNAL_STORAGE; hint é opcional.
        if (!permissionsHelper.hasAllFilesAccess()) {
            toast("Dica: para acesso direto a pastas do sistema, ative 'Permitir acesso a todos os arquivos' (opcional).")
        }
    }

    fun openAllFilesSettings(): Boolean = permissionsHelper.requestAllFilesAccess()

    // ---------- Theme ----------
    private fun applySavedTheme() {
        val mode = getSharedPreferences("zeus", MODE_PRIVATE).getInt("theme", 0)
        when (mode) {
            1 -> androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(
                androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO)
            2 -> androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(
                androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES)
            else -> androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(
                androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        }
    }

    private fun toggleTheme() {
        val prefs = getSharedPreferences("zeus", MODE_PRIVATE)
        val current = prefs.getInt("theme", 0)
        val next = (current % 3 + 1)
        prefs.edit().putInt("theme", next).apply()
        applySavedTheme()
        recreate()
    }

    // ---------- Categorias (chips + shortcuts) ----------
    private fun setupCategoryChips() {
        val container = findViewById<LinearLayout>(R.id.categoryChips)
        Category.values().forEach { cat ->
            val chip = Button(this).apply {
                text = cat.label
                setOnClickListener { currentCategory = cat; refreshList() }
            }
            container.addView(chip)
        }
    }

    private fun createShortcuts() {
        val icon = IconCompat.createWithResource(this, R.drawable.ic_launcher)
        val cats = Category.values().filter { it != Category.ALL }.map { cat ->
            val intent = Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra("category", cat.name)
            }
            ShortcutInfoCompat.Builder(this, "cat_${cat.name}")
                .setShortLabel(cat.label)
                .setLongLabel("Zeus — ${cat.label}")
                .setIcon(icon)
                .setIntent(intent)
                .build()
        }
        ShortcutManagerCompat.setDynamicShortcuts(this, cats)
    }

    // ---------- File browser (SAF) ----------
    private fun openFolderPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            putExtra("android.content.extra.SHOW_ADVANCED", true)
            putExtra("android.content.extra.FANCY", true)
        }
        startActivityForResult(intent, reqOpenFolder)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            reqOpenFolder -> {
                val treeUri = data.data ?: return
                currentDir = DocumentFile.fromTreeUri(this, treeUri)
                selected.clear()
                refreshList()
            }
            reqExtractZip -> {
                val uri = data.data ?: return
                extractZip(uri)
            }
        }
    }

    private fun navigateInto(dir: DocumentFile) {
        currentDir = dir
        selected.clear()
        refreshList()
    }

    private fun refreshList() {
        val dir = currentDir
        if (dir == null) {
            tvEmpty.visibility = android.view.View.VISIBLE
            fileList.visibility = android.view.View.GONE
            tvPath.text = ""
            return
        }
        val files = dir.listFiles()
            .filter { it.isDirectory || matchesCategory(it, currentCategory) }
            .filter { !isHidden(it.uri.toString()) }
            .sortedWith(compareBy<DocumentFile> {
                if (isFavorite(it.uri.toString())) 0 else 1
            }.thenBy { !it.isDirectory }.thenBy { it.name })
        tvPath.text = dir.name ?: "/"
        tvEmpty.visibility = if (files.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
        fileList.visibility = if (files.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        adapter = FileAdapter(this, files, selected)
        fileList.adapter = adapter
    }

    // ---------- Abrir arquivo ----------
    private fun openFile(file: DocumentFile) {
        val name = file.name ?: return
        pushRecent(name)
        val lower = name.lowercase()

        // PSD (imagem composta)
        if (lower.endsWith(".psd")) { copyToCacheAndOpen(file, name, PsdViewerActivity::class.java); return }
        // IPV (IBIS Paint)
        if (lower.endsWith(".ipv")) { copyToCacheAndOpen(file, name, IpvViewerActivity::class.java); return }
        // TGA (Truevision)
        if (lower.endsWith(".tga")) { copyToCacheAndOpen(file, name, TgaViewerActivity::class.java); return }
        // RPG Maker (MV/MZ JSON, XP/VX/Ace Marshal)
        if (lower.endsWith(".rpgproject") || lower.endsWith(".rxdata") ||
            lower.endsWith(".rvdata") || lower.endsWith(".rvdata2")) {
            copyToCacheAndOpen(file, name, RpgMakerViewerActivity::class.java); return
        }
        // Modelos 3D (OBJ, STL, PLY, GLB, GLTF)
        if (lower.endsWith(".obj") || lower.endsWith(".stl") || lower.endsWith(".ply") ||
            lower.endsWith(".glb") || lower.endsWith(".gltf")) {
            copyToCacheAndOpen(file, name, Model3DViewerActivity::class.java); return
        }
        // EPUB
        if (lower.endsWith(".epub")) { copyToCacheAndOpen(file, name, EpubViewerActivity::class.java); return }
        // CBZ / CBR
        if (lower.endsWith(".cbz") || lower.endsWith(".cbr")) { copyToCacheAndOpen(file, name, ComicViewerActivity::class.java); return }
        // Markdown
        if (lower.endsWith(".md") || lower.endsWith(".markdown")) { copyToCacheAndOpen(file, name, MarkdownActivity::class.java); return }
        // SVG
        if (lower.endsWith(".svg")) {
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(file.uri, "image/svg+xml")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
            return
        }
        // Default: intent externo
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(file.uri, file.type)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(viewIntent, "Abrir com"))
        } catch (e: Exception) {
            toast("Não foi possível abrir: ${e.message}")
        }
    }

    private fun copyToCacheAndOpen(file: DocumentFile, name: String, cls: Class<*>) {
        Thread {
            val tmp = File(cacheDir, name)
            contentResolver.openInputStream(file.uri)?.use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            runOnUiThread {
                startActivity(Intent(this, cls).apply { putExtra("file_path", tmp.absolutePath) })
            }
        }.start()
    }

    // ---------- ZIP ----------
    private fun compressSelected() {
        val dir = currentDir ?: run { toast("Abra uma pasta primeiro"); return }
        val filesToZip = dir.listFiles().filter { !it.isDirectory && selected.contains(it.name) }
        if (filesToZip.isEmpty()) { toast("Selecione ao menos um arquivo"); return }
        toast("Comprimindo...")
        Thread {
            try {
                val outFile = File(cacheDir, "zeus-${System.currentTimeMillis()}.zip")
                ZipOutputStream(FileOutputStream(outFile)).use { zos ->
                    for (f in filesToZip) {
                        val name = f.name ?: continue
                        zos.putNextEntry(ZipEntry(name))
                        contentResolver.openInputStream(f.uri)?.use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
                runOnUiThread { shareFile(outFile, "application/zip"); toast("ZIP criado") }
            } catch (e: Exception) {
                runOnUiThread { toast("Erro: ${e.message}") }
            }
        }.start()
    }

    private fun compressWholeFolder() {
        val dir = currentDir ?: run { toast("Abra uma pasta primeiro"); return }
        val start = {
            val intent = Intent(this, TransferService::class.java).apply {
                action = TransferService.ACTION_ZIP_FOLDER
                putExtra(TransferService.EXTRA_TREE_URI, dir.uri.toString())
                putExtra(TransferService.EXTRA_NAME, dir.name ?: "pasta")
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            toast("Compactando em segundo plano...")
        }
        if (!permissionsHelper.hasNotificationsPermission()) {
            permissionsHelper.requestNotifications { start() }
        } else {
            start()
        }
    }

    private fun pickZipToExtract() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "application/zip"; addCategory(Intent.CATEGORY_OPENABLE)
        }, reqExtractZip)
    }

    private fun extractZip(uri: Uri) {
        toast("Extraindo...")
        Thread {
            try {
                val outDir = File(getExternalFilesDir(null), "zeus-extracted")
                outDir.mkdirs()
                contentResolver.openInputStream(uri)?.use { input ->
                    ZipInputStream(input).use { zis ->
                        var entry: ZipEntry? = zis.nextEntry
                        while (entry != null) {
                            val outFile = File(outDir, entry.name)
                            if (entry.isDirectory) outFile.mkdirs()
                            else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { zis.copyTo(it) }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
                runOnUiThread { toast("Extraído para ${outDir.absolutePath}") }
            } catch (e: Exception) {
                runOnUiThread { toast("Erro: ${e.message}") }
            }
        }.start()
    }

    // ---------- Compartilhar / Download ----------
    private fun shareFile(file: File, mime: String) {
        DownloadManager(this).recordDownload(file.name, file.absolutePath)
        val uri = androidx.core.content.FileProvider.getUriForFile(
            this, "$packageName.fileprovider", file)
        startActivity(Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }

    // ---------- Ações de arquivo ----------
    private fun selectedFiles(): List<DocumentFile> {
        val dir = currentDir ?: return emptyList()
        return dir.listFiles().filter { !it.isDirectory && it.name in selected }
    }

    private fun showTextInputDialog(title: String, prefill: String, onConfirm: (String) -> Unit) {
        val input = EditText(this).apply {
            setText(prefill); inputType = InputType.TYPE_CLASS_TEXT
            setSelection(prefill.length)
        }
        AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("OK") { _, _ ->
                val value = input.text.toString().trim()
                if (value.isNotEmpty()) onConfirm(value)
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun promptCreateFolder() {
        val dir = currentDir ?: run { toast("Abra uma pasta primeiro"); return }
        showTextInputDialog("Nome da nova pasta", "Nova Pasta") { name ->
            try { dir.createDirectory(name); refreshList(); toast("Pasta criada: $name") }
            catch (e: Exception) { toast("Erro: ${e.message}") }
        }
    }

    private fun copySelected(move: Boolean) {
        val files = selectedFiles()
        if (files.isEmpty()) { toast("Selecione ao menos um arquivo"); return }
        clipboard.clear()
        files.forEach { clipboard.add(ClipItem(it, move)) }
        selected.clear(); refreshList()
        toast("${files.size} item(ns) para ${if (move) "mover" else "copiar"}. Navegue e toque em Colar.")
    }

    private fun pasteClipboard() {
        val destDir = currentDir ?: run { toast("Abra uma pasta de destino"); return }
        if (clipboard.isEmpty()) { toast("Clipboard vazio"); return }
        val items = clipboard.toList()
        toast("Colando ${items.size} item(ns)...")
        Thread {
            var ok = 0
            items.forEach { clip ->
                try {
                    copyDocumentRecursive(clip.file, destDir)
                    if (clip.move) deleteRecursive(clip.file)
                    ok++
                } catch (e: Exception) { }
            }
            runOnUiThread {
                if (items.all { it.move }) clipboard.clear()
                refreshList(); toast("Colado: $ok/${items.size} item(ns)")
            }
        }.start()
    }

    private fun promptRenameSelected() {
        val files = selectedFiles()
        if (files.size != 1) { toast("Selecione exatamente um arquivo para renomear"); return }
        val file = files[0]
        showTextInputDialog("Novo nome", file.name ?: "") { newName ->
            try {
                file.renameTo(newName); selected.clear(); refreshList(); toast("Renomeado: $newName")
            } catch (e: Exception) { toast("Erro: ${e.message}") }
        }
    }

    private fun confirmDeleteSelected() {
        val files = selectedFiles()
        if (files.isEmpty()) { toast("Selecione ao menos um arquivo"); return }
        AlertDialog.Builder(this).setTitle("Excluir ${files.size} item(ns)?")
            .setMessage("Esta ação não pode ser desfeita.")
            .setPositiveButton("Excluir") { _, _ ->
                Thread {
                    files.forEach { runCatching { deleteRecursive(it) } }
                    runOnUiThread { selected.clear(); refreshList(); toast("Exclusão concluída") }
                }.start()
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun copyDocumentRecursive(src: DocumentFile, destDir: DocumentFile) {
        if (src.isDirectory) {
            val newDir = destDir.createDirectory(src.name ?: "pasta") ?: return
            src.listFiles().forEach { copyDocumentRecursive(it, newDir) }
        } else {
            val newFile = destDir.createFile(
                src.type ?: "application/octet-stream", src.name ?: "arquivo") ?: return
            contentResolver.openInputStream(src.uri)?.use { input ->
                contentResolver.openOutputStream(newFile.uri)?.use { output -> input.copyTo(output) }
            }
        }
    }

    private fun deleteRecursive(doc: DocumentFile) {
        if (doc.isDirectory) doc.listFiles().forEach { deleteRecursive(it) }
        doc.delete()
    }

    // ---------- Storage Analyzer ----------
    private fun analyzeCurrentFolder() {
        val dir = currentDir ?: run { toast("Abra uma pasta primeiro"); return }
        Thread {
            val files = dir.listFiles().filter { !it.isDirectory }
            val cats = mutableMapOf<String, Pair<Int, Long>>()
            var total = 0L
            for (f in files) {
                val name = f.name?.lowercase() ?: continue
                val ext = name.substringAfterLast('.', "")
                val cat = when (ext) {
                    in setOf("png","jpg","jpeg","gif","webp") -> "Imagens"
                    in setOf("mp4","mkv","avi","mov") -> "Vídeos"
                    in setOf("mp3","wav","ogg","m4a") -> "Áudios"
                    in setOf("zip","rar","7z") -> "Compactados"
                    in setOf("apk") -> "APKs"
                    in setOf("pdf","doc","docx","txt","md","xls","ppt") -> "Documentos"
                    else -> "Outros"
                }
                val size = f.length()
                total += size
                val cur = cats[cat] ?: (0 to 0L)
                cats[cat] = (cur.first + 1) to (cur.second + size)
            }
            val lines = cats.entries.sortedByDescending { it.value.second }
                .map { "${it.key}: ${it.value.first} arq — ${formatSize(it.value.second)}" }
            runOnUiThread {
                AlertDialog.Builder(this).setTitle("Análise de ${dir.name}")
                    .setMessage((listOf("Total: ${formatSize(total)} em ${files.size} arquivo(s)") + lines).joinToString("\n"))
                    .setPositiveButton("Ok", null).show()
            }
        }.start()
    }

    // ---------- Menu de ações (longo-toque) ----------
    private fun showFileActions(file: DocumentFile) {
        val path = file.uri.toString()
        val name = file.name ?: return
        val items = mutableListOf<String>()
        items.add(if (isHidden(path)) "Mostrar" else "Ocultar")
        items.add(if (isFavorite(path)) "Remover dos favoritos" else "Fixar nos favoritos")
        items.add("Abrir")
        AlertDialog.Builder(this).setTitle(name)
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    0 -> { toggleHidden(path); refreshList(); toast(if (isHidden(path)) "Oculto" else "Visível") }
                    1 -> { toggleFavorite(path); refreshList(); toast("Favoritos atualizados") }
                    2 -> openFile(file)
                }
            }.show()
    }

    // ---------- Util ----------
    private fun formatSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        if (bytes < 1024 * 1024) return "%.1f KB".format(bytes / 1024.0)
        if (bytes < 1024 * 1024 * 1024) return "%.1f MB".format(bytes / 1024.0 / 1024.0)
        return "%.2f GB".format(bytes / 1024.0 / 1024.0 / 1024.0)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}

// ---------- Adapter ----------
class FileEntry(val file: DocumentFile) {
    val isDirectory: Boolean get() = file.isDirectory
    val name: String get() = file.name ?: "?"
    val size: Long get() = if (isDirectory) 0 else file.length()
}

class FileAdapter(
    private val context: android.content.Context,
    private val files: List<DocumentFile>,
    private val selected: MutableSet<String>
) : BaseAdapter() {

    private val entries = files.map { FileEntry(it) }

    override fun getCount() = entries.size
    override fun getItem(position: Int) = entries[position]
    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup?): android.view.View {
        val view = convertView ?: android.view.LayoutInflater.from(context)
            .inflate(R.layout.item_file, parent, false)
        val entry = getItem(position)
        view.findViewById<TextView>(R.id.tvName).text = entry.name
        view.findViewById<TextView>(R.id.tvMeta).text =
            if (entry.isDirectory) "Pasta" else formatSize(entry.size)
        view.findViewById<TextView>(R.id.ivIcon).text = if (entry.isDirectory) "📁" else "📄"
        val chk = view.findViewById<CheckBox>(R.id.chkSelect)
        chk.visibility = if (entry.isDirectory) android.view.View.GONE else android.view.View.VISIBLE
        chk.isChecked = selected.contains(entry.name)
        chk.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) selected.add(entry.name) else selected.remove(entry.name)
        }
        return view
    }

    private fun formatSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        if (bytes < 1024 * 1024) return "%.1f KB".format(bytes / 1024.0)
        if (bytes < 1024 * 1024 * 1024) return "%.1f MB".format(bytes / 1024.0 / 1024.0)
        return "%.2f GB".format(bytes / 1024.0 / 1024.0 / 1024.0)
    }
}
