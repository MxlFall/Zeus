package com.zeus.filemanager

import android.graphics.BitmapFactory
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.util.zip.ZipInputStream

// Visualizador de quadrinhos CBZ (ZIP de imagens) e CBR (requer lib RAR no futuro).
// Exibe as imagens do archive em uma galeria vertical com navegação.
class ComicViewerActivity : AppCompatActivity() {

    private lateinit var imageView: ImageView
    private lateinit var infoTv: TextView
    private val images = mutableListOf<ByteArray>()
    private var index = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra("file_path") ?: run { finish(); return }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        infoTv = TextView(this).apply { setPadding(12, 8, 12, 8); textSize = 14f }
        imageView = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val navLayout = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val prevBtn = Button(this).apply { text = "◀"; setOnClickListener { navigate(-1) } }
        val nextBtn = Button(this).apply { text = "▶"; setOnClickListener { navigate(1) } }
        navLayout.addView(prevBtn); navLayout.addView(nextBtn)

        root.addView(infoTv)
        root.addView(imageView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(navLayout)
        setContentView(root)

        Thread { loadCbz(File(path)) }.start()
    }

    private fun loadCbz(file: File) {
        images.clear()
        try {
            ZipInputStream(file.inputStream()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val name = entry.name.lowercase()
                        if (name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".webp")) {
                            images.add(zis.readBytes())
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            runOnUiThread { toast("Erro ao ler CBZ: ${e.message}") }
            return
        }
        runOnUiThread {
            if (images.isEmpty()) { toast("Nenhuma imagem encontrada no CBZ"); return@runOnUiThread }
            showImage(0)
        }
    }

    private fun showImage(i: Int) {
        index = (i + images.size) % images.size
        val bytes = images[index]
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        imageView.setImageBitmap(bitmap)
        infoTv.text = "Página ${index + 1}/${images.size}"
    }

    private fun navigate(delta: Int) {
        if (images.isEmpty()) return
        showImage(index + delta)
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
