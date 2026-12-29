package com.zeus.filemanager

import android.graphics.Bitmap
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.io.File

// Visualizador de PSD básico: lê a imagem composta e exibe.
// (Leitura de layers é fase futura.)
class PsdViewerActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra("file_path") ?: run { finish(); return }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val infoTv = TextView(this).apply { setPadding(12, 8, 12, 8); textSize = 14f }
        val imageView = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        root.addView(infoTv)
        root.addView(imageView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        Thread {
            try {
                val file = File(path)
                val reader = PsdReader()
                val info = reader.readInfo(file)
                val bitmap: Bitmap? = reader.readComposite(file)
                runOnUiThread {
                    if (bitmap == null) {
                        infoTv.text = "Não foi possível ler o PSD (formato não suportado)"
                    } else {
                        imageView.setImageBitmap(bitmap)
                        infoTv.text = "${info.width}×${info.height} • ${info.channels} canais • profundidade ${info.depth}"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { infoTv.text = "Erro: ${e.message}" }
            }
        }.start()
    }
}
