package com.zeus.filemanager

import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.github.junrar.Archive
import java.io.File
import java.util.zip.ZipFile

class ComicViewerActivity : AppCompatActivity() {

    private lateinit var imageView: ImageView
    private lateinit var infoText: TextView
    private lateinit var pageInfo: TextView
    private var pages = listOf<Pair<String, ByteArray>>()
    private var currentPage = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val path = intent.getStringExtra("path") ?: run {
            finish()
            return
        }
        val file = File(path)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }

        infoText = TextView(this).apply {
            text = "Abrindo comic..."
            textSize = 14f
        }
        container.addView(infoText)

        pageInfo = TextView(this).apply {
            text = ""
            textSize = 12f
        }
        container.addView(pageInfo)

        imageView = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0, 1f
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        container.addView(imageView)

        val navLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val prevBtn = Button(this).apply {
            text = "Anterior"
            setOnClickListener { showPage(currentPage - 1) }
        }
        val nextBtn = Button(this).apply {
            text = "Proxima"
            setOnClickListener { showPage(currentPage + 1) }
        }
        navLayout.addView(prevBtn)
        navLayout.addView(nextBtn)
        container.addView(navLayout)

        setContentView(container)
        title = file.name

        loadComic(file)
    }

    private fun loadComic(file: File) {
        val ext = file.extension.lowercase()
        try {
            when (ext) {
                "cbr", "rar" -> loadRar(file)
                "cbz", "zip" -> loadZip(file)
                else -> {
                    infoText.text = "Formato nao suportado: .$ext (use CBR ou CBZ)"
                }
            }
        } catch (e: Exception) {
            infoText.text = "Erro ao abrir comic: ${e.message}"
        }
    }

    private fun loadRar(file: File) {
        val archive = Archive(file)
        val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")

        val imageEntries = archive.fileHeaders
            .filter { header ->
                val ext = header.fileName.substringAfterLast('.', "").lowercase()
                ext in imageExtensions && !header.isDirectory
            }
            .sortedBy { it.fileName }

        if (imageEntries.isEmpty()) {
            infoText.text = "Nenhuma imagem encontrada no comic."
            archive.close()
            return
        }

        val loadedPages = mutableListOf<Pair<String, ByteArray>>()
        for (header in imageEntries) {
            try {
                archive.getInputStream(header).use { inputStream ->
                    loadedPages.add(header.fileName to inputStream.readBytes())
                }
            } catch (e: Exception) {
                // Skip corrupted entries
            }
        }
        archive.close()

        pages = loadedPages
        infoText.text = "CBR: ${pages.size} paginas"
        showPage(0)
    }

    private fun loadZip(file: File) {
        val zipFile = ZipFile(file)
        val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp")

        val entries = zipFile.entries().toList()
            .filter { entry ->
                val ext = entry.name.substringAfterLast('.', "").lowercase()
                ext in imageExtensions && !entry.isDirectory
            }
            .sortedBy { it.name }

        if (entries.isEmpty()) {
            infoText.text = "Nenhuma imagem encontrada no comic."
            zipFile.close()
            return
        }

        val loadedPages = mutableListOf<Pair<String, ByteArray>>()
        for (entry in entries) {
            try {
                zipFile.getInputStream(entry).use { inputStream ->
                    loadedPages.add(entry.name to inputStream.readBytes())
                }
            } catch (e: Exception) {
                // Skip corrupted entries
            }
        }
        zipFile.close()

        pages = loadedPages
        infoText.text = "CBZ: ${pages.size} paginas"
        showPage(0)
    }

    private fun showPage(index: Int) {
        if (pages.isEmpty()) return
        currentPage = index.coerceIn(0, pages.size - 1)

        val (name, bytes) = pages[currentPage]
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        if (bitmap != null) {
            imageView.setImageBitmap(bitmap)
            pageInfo.text = "Pagina ${currentPage + 1}/${pages.size}: $name"
        } else {
            pageInfo.text = "Erro ao carregar pagina: $name"
        }
    }
}
