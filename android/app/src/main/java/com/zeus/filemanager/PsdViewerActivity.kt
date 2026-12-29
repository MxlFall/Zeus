package com.zeus.filemanager

import android.graphics.Bitmap
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.io.File

// Visualizador de PSD: lê a imagem composta e as layers, permitindo
// navegar entre elas. (Composição de layers visíveis é fase futura.)
class PsdViewerActivity : AppCompatActivity() {

    private lateinit var imageView: ImageView
    private lateinit var infoTv: TextView
    private lateinit var layerSpinner: Spinner
    private var layers: List<PsdReader.PsdLayer> = emptyList()
    private var composite: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra("file_path") ?: run { finish(); return }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        infoTv = TextView(this).apply { setPadding(12, 8, 12, 8); textSize = 14f }
        layerSpinner = Spinner(this)
        imageView = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        root.addView(infoTv)
        root.addView(layerSpinner)
        root.addView(imageView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        Thread { load(File(path)) }.start()
    }

    private fun load(file: File) {
        try {
            val reader = PsdReader()
            val info = reader.readInfo(file)
            composite = reader.readComposite(file)
            layers = reader.readLayers(file)
            runOnUiThread {
                infoTv.text = "${info.width}×${info.height} • ${info.channels} canais • ${layers.size} layer(s)"
                val names = mutableListOf<String>()
                names.add("Composta")
                layers.forEachIndexed { i, l -> names.add("Layer ${i + 1}${if (l.visible) "" else " (oculta)"}") }
                layerSpinner.adapter = ArrayAdapter(this,
                    android.R.layout.simple_spinner_dropdown_item, names)
                layerSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(parent: AdapterView<*>?, view: android.view.View?, pos: Int, id: Long) {
                        showLayer(pos)
                    }
                    override fun onNothingSelected(parent: AdapterView<*>?) {}
                }
                showLayer(0)
            }
        } catch (e: Exception) {
            runOnUiThread { infoTv.text = "Erro: ${e.message}" }
        }
    }

    private fun showLayer(pos: Int) {
        val bmp = if (pos == 0) composite else layers.getOrNull(pos - 1)?.bitmap
        if (bmp != null) {
            imageView.setImageBitmap(bmp)
        } else {
            imageView.setImageBitmap(null)
            infoTv.text = "Layer ${pos} sem imagem renderizável"
        }
    }
}
