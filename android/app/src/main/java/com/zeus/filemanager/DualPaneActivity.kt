package com.zeus.filemanager

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
import java.io.File

// Dual Window: dois paineis de navegador de arquivos lado a lado.
// Cada painel navega independentemente via SAF.
class DualPaneActivity : AppCompatActivity() {

    private inner class Pane(val id: Int) {
        lateinit var listView: ListView
        lateinit var pathTv: TextView
        var currentDir: DocumentFile? = null
        var adapter: FileAdapter? = null
    }

    private val paneA = Pane(0)
    private val paneB = Pane(1)
    private val reqPickA = 4001
    private val reqPickB = 4002
    private var pickingPane: Pane? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(buildPane(paneA, "Painel A", reqPickA), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        val divider = View(this).apply { layoutParams = LinearLayout.LayoutParams(2, LinearLayout.LayoutParams.MATCH_PARENT) }
        root.addView(divider)
        root.addView(buildPane(paneB, "Painel B", reqPickB), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        setContentView(root)
    }

    private fun buildPane(pane: Pane, title: String, reqCode: Int): LinearLayout {
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(8,8,8,8) }
        val titleTv = TextView(this).apply { text = title; textSize = 16f; setTypeface(null, android.graphics.Typeface.BOLD) }
        pane.pathTv = TextView(this).apply { textSize = 12f; setPadding(0,4,0,4) }
        pane.listView = ListView(this)
        val openBtn = Button(this).apply {
            text = "📂 Abrir"
            setOnClickListener { pickingPane = pane; openPicker(reqCode) }
        }
        pane.listView.setOnItemClickListener { _, _, pos, _ ->
            val entry = pane.adapter?.getItem(pos) ?: return@setOnItemClickListener
            if (entry.isDirectory) {
                pane.currentDir = entry.file
                refreshPane(pane)
            } else {
                openFile(entry.file)
            }
        }
        container.addView(titleTv); container.addView(openBtn); container.addView(pane.pathTv)
        container.addView(pane.listView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        return container
    }

    private fun openPicker(reqCode: Int) {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), reqCode)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data?.data == null) return
        val pane = if (requestCode == reqPickA) paneA else paneB
        pane.currentDir = DocumentFile.fromTreeUri(this, data.data!!)
        refreshPane(pane)
    }

    private fun refreshPane(pane: Pane) {
        val dir = pane.currentDir ?: return
        val files = dir.listFiles().sortedWith(compareBy<DocumentFile> { !it.isDirectory }.thenBy { it.name })
        pane.pathTv.text = dir.name ?: "/"
        pane.adapter = FileAdapter(this, files, mutableSetOf())
        pane.listView.adapter = pane.adapter
    }

    private fun openFile(file: DocumentFile) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(file.uri, file.type)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try { startActivity(Intent.createChooser(intent, "Abrir com")) }
        catch (e: Exception) { toast("Não foi possível abrir") }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
