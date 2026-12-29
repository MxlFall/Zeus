package com.zeus.filemanager

import android.content.Intent
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.io.File

class VaultActivity : AppCompatActivity() {

    private lateinit var vault: Vault
    private lateinit var listView: ListView
    private val reqPickFile = 2001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vault = Vault(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }
        val title = TextView(this).apply { text = "🔒 Cofre (Vault)"; textSize = 20f; setPadding(0, 0, 0, 16) }
        val addBtn = Button(this).apply { text = "＋ Adicionar arquivo" }
        listView = ListView(this)
        root.addView(title)
        root.addView(addBtn)
        root.addView(listView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        addBtn.setOnClickListener { pickFile() }
        listView.setOnItemClickListener { _, _, pos, _ -> openEntry(pos) }
        refreshList()
    }

    private fun pickFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, reqPickFile)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == reqPickFile && resultCode == RESULT_OK && data?.data != null) {
            val uri = data.data!!
            val name = queryName(uri) ?: "arquivo"
            Thread {
                try {
                    vault.encryptFile(uri, name)
                    runOnUiThread { refreshList(); toast("Adicionado ao cofre") }
                } catch (e: Exception) {
                    runOnUiThread { toast("Erro: ${e.message}") }
                }
            }.start()
        }
    }

    private fun refreshList() {
        val names = vault.listFiles()
        listView.adapter = ArrayAdapter(this,
            android.R.layout.simple_list_item_1,
            names.map { vault.originalName(it) })
    }

    private fun openEntry(pos: Int) {
        val vaultName = vault.listFiles()[pos]
        val original = vault.originalName(vaultName)
        val outFile = File(cacheDir, original)
        Thread {
            try {
                vault.decryptFile(vaultName, outFile)
                runOnUiThread {
                    val uri = androidx.core.content.FileProvider.getUriForFile(
                        this, "$packageName.fileprovider", outFile)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "*/*")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, "Abrir"))
                }
            } catch (e: Exception) {
                runOnUiThread { toast("Erro: ${e.message}") }
            }
        }.start()
    }

    private fun queryName(uri: android.net.Uri): String? {
        var name: String? = null
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex( android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) name = cursor.getString(idx)
        }
        return name
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
