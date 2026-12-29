package com.zeus.filemanager

import android.graphics.Bitmap
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.io.File

// Visualizador de PSD: lê a imagem composta e as layers. Permite ocultar/
// mostrar layers via checkbox e recompor a imagem composta resultante
// (sem editar o arquivo original).
class PsdViewerActivity : AppCompatActivity() {

    private lateinit var imageView: ImageView
    private lateinit var infoTv: TextView
    private lateinit var layerList: ListView

    private var reader = PsdReader()
    private var layers: MutableList<PsdReader.PsdLayer> = mutableListOf()
    private var docWidth = 0
    private var docHeight = 0
    private var showComposite = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra("file_path") ?: run { finish(); return }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        infoTv = TextView(this).apply { setPadding(12, 8, 12, 8); textSize = 14f }
        val recomposeBtn = Button(this).apply {
            text = "🔄 Ver composta (visíveis)"
            setOnClickListener { showComposite = true; refreshList(); showCompositeImage() }
        }
        layerList = ListView(this)
        imageView = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        root.addView(infoTv)
        root.addView(recomposeBtn)
        root.addView(layerList, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(imageView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        Thread { load(File(path)) }.start()
    }

    private fun load(file: File) {
        try {
            val info = reader.readInfo(file)
            docWidth = info.width; docHeight = info.height
            layers = reader.readLayers(file).toMutableList()
            runOnUiThread {
                infoTv.text = "${info.width}×${info.height} • ${layers.size} layer(s)"
                refreshList()
                showCompositeImage()
            }
        } catch (e: Exception) {
            runOnUiThread { infoTv.text = "Erro: ${e.message}" }
        }
    }

    private fun refreshList() {
        layerList.adapter = object : BaseAdapter() {
            override fun getCount() = layers.size
            override fun getItem(p: Int) = layers[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, convert: android.view.View?, parent: android.view.ViewGroup?): android.view.View {
                val ctx = this@PsdViewerActivity
                val row = convert as? LinearLayout ?: LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding(8, 6, 8, 6)
                }
                row.removeAllViews()
                val layer = layers[p]
                val chk = CheckBox(ctx).apply {
                    isChecked = layer.visible
                    setOnCheckedChangeListener { _, isChecked ->
                        layers[p] = layer.copy(visible = isChecked)
                        showCompositeImage()
                    }
                }
                val label = TextView(ctx).apply {
                    text = "Layer ${p + 1} (${layer.right - layer.left}×${layer.bottom - layer.top})"
                    textSize = 14f
                }
                row.addView(chk); row.addView(label)
                return row
            }
        }
    }

    private fun showCompositeImage() {
        if (layers.isEmpty()) return
        val bmp = reader.composeLayers(layers, docWidth, docHeight)
        imageView.setImageBitmap(bmp)
    }
}
