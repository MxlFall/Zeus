package com.zeus.filemanager

import android.graphics.Bitmap
import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.io.File

class IpvViewerActivity : AppCompatActivity() {

    private lateinit var imageView: ImageView
    private lateinit var infoText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val path = intent.getStringExtra("path") ?: run {
            finish()
            return
        }
        val file = File(path)

        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }

        infoText = TextView(this).apply {
            text = "Carregando..."
            textSize = 14f
        }
        container.addView(infoText)

        imageView = ImageView(this).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                0, 1f
            ).apply { bottomMargin = 16 }
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        container.addView(imageView)

        setContentView(container)
        title = file.name

        loadIpv(file)
    }

    private fun loadIpv(file: File) {
        val info = IpvReader.readInfo(file)
        if (info == null) {
            infoText.text = "Arquivo IPV invalido ou corrompido."
            return
        }

        infoText.text = buildString {
            append("IBIS Paint X - ${info.width}x${info.height}\n")
            append("App: ${info.appName} ${info.version}\n")
            append("Device: ${info.deviceName}\n")
            append("PNG embedded: ${info.pngSize} bytes")
        }

        val bitmap = IpvReader.extractPng(file)
        if (bitmap != null) {
            imageView.setImageBitmap(bitmap)
        } else {
            infoText.append("\nErro ao extrair imagem.")
        }
    }
}
