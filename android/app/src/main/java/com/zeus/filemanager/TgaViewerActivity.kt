package com.zeus.filemanager

import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.io.File

class TgaViewerActivity : AppCompatActivity() {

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

        val infoText = TextView(this).apply {
            text = "Carregando..."
            textSize = 14f
        }
        container.addView(infoText)

        val imageView = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0, 1f
            ).apply { bottomMargin = 16 }
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        container.addView(imageView)

        setContentView(container)
        title = file.name

        val info = TgaReader.readInfo(file)
        if (info == null) {
            infoText.text = "Arquivo TGA invalido ou corrompido."
            return
        }

        infoText.text = buildString {
            append("TGA - ${info.width}x${info.height}\n")
            append("Bits per pixel: ${info.bitsPerPixel}\n")
            append("Image type: ${info.imageType}\n")
            append("Has alpha: ${info.hasAlpha}")
        }

        val bitmap = TgaReader.loadBitmap(file)
        if (bitmap != null) {
            imageView.setImageBitmap(bitmap)
        } else {
            infoText.append("\nErro ao carregar imagem.")
        }
    }
}
