package com.zeus.filemanager

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.io.File

class RpgMakerViewerActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val path = intent.getStringExtra("path") ?: run {
            finish()
            return
        }
        val file = File(path)

        val scrollView = ScrollView(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }
        scrollView.addView(container)

        val typeInfo = TextView(this).apply {
            textSize = 14f
            setPadding(0, 0, 0, 12)
        }
        container.addView(typeInfo)

        val contentText = TextView(this).apply {
            textSize = 12f
            setTypeface(android.graphics.Typeface.MONOSPACE)
        }
        container.addView(contentText)

        setContentView(scrollView)
        title = file.name

        val type = RpgMakerReader.detectType(file)
        typeInfo.text = "Tipo: ${when (type) {
            RpgMakerReader.RpgType.MV_MZ_PROJECT -> "RPG Maker MV/MZ Project (.rpgproject)"
            RpgMakerReader.RpgType.MV_MZ_JSON -> "RPG Maker MV/MZ Data (.json)"
            RpgMakerReader.RpgType.XP_VX_ACE -> "RPG Maker XP/VX/VX Ace (Ruby Marshal)"
            RpgMakerReader.RpgType.UNKNOWN -> "Desconhecido"
        }}"

        when (val data = RpgMakerReader.read(file)) {
            is RpgMakerReader.RpgData.Json -> contentText.text = data.pretty
            is RpgMakerReader.RpgData.JsonArray -> contentText.text = data.pretty
            is RpgMakerReader.RpgData.Marshal -> contentText.text = data.pretty
            is RpgMakerReader.RpgData.Unknown -> contentText.text = data.reason
        }
    }
}
