package com.zeus.filemanager

import android.os.Bundle
import android.webkit.WebView
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.util.zip.ZipFile

// Leitor de e-book EPUB (EPUB é um ZIP com XHTML + metadados).
// Implementation manual: ekstrai o conteúdo para cache e renderiza em WebView.
// Navegação entre capítulos via links internos.
class EpubViewerActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var extractedDir: File? = null
    private var currentXhtml: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra("file_path") ?: run { finish(); return }

        webView = WebView(this)
        webView.settings.javaScriptEnabled = true
        setContentView(webView)

        Thread { extractAndOpen(File(path)) }.start()
    }

    private fun extractAndOpen(epub: File) {
        try {
            val outDir = File(cacheDir, "epub-${epub.nameWithoutExtension}")
            outDir.mkdirs()
            extractedDir = outDir

            ZipFile(epub).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement() as java.util.zip.ZipEntry
                    val outFile = File(outDir, entry.name)
                    if (entry.isDirectory) { outFile.mkdirs(); continue }
                    outFile.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }

            // Encontra o arquivo XHTML principal (content.opf -> spine, ou index)
            val firstXhtml = outDir.walkTopDown()
                .firstOrNull { it.extension.equals("xhtml", true) || it.extension.equals("html", true) }
            currentXhtml = firstXhtml?.absolutePath
            runOnUiThread { openXhtml(firstXhtml) }
        } catch (e: Exception) {
            runOnUiThread { toast("Erro ao abrir EPUB: ${e.message}") }
        }
    }

    private fun openXhtml(file: File?) {
        if (file == null) { toast("EPUB sem conteúdo XHTML"); return }
        // Carrega o XHTML local via file:// (WebView pode acessar arquivos do cache)
        webView.loadUrl("file://" + file.absolutePath)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
