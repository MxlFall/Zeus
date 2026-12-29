package com.zeus.filemanager

import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.io.File

// UI do Cloud (WebDAV): configura servidor/credenciais, lista arquivos remotos,
// navega pastas e faz download.
class CloudActivity : AppCompatActivity() {

    private var manager: CloudManager? = null
    private var currentPath = ""
    private lateinit var listView: ListView
    private lateinit var tvPath: TextView
    private val entries = mutableListOf<CloudEntry>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }

        // Botões de acesso rápido às nuvens populares (WebView)
        val quickCloudsLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        CloudWebViewActivity.CLOUD_SERVICES.forEach { (name, url) ->
            val btn = Button(this).apply {
                text = name
                textSize = 10f
                setOnClickListener {
                    val intent = android.content.Intent(this@CloudActivity, CloudWebViewActivity::class.java)
                    intent.putExtra(CloudWebViewActivity.EXTRA_URL, url)
                    intent.putExtra(CloudWebViewActivity.EXTRA_TITLE, name)
                    startActivity(intent)
                }
            }
            quickCloudsLayout.addView(btn)
        }
        root.addView(quickCloudsLayout)

        val divider = TextView(this).apply {
            text = "── ou configure WebDAV ──"
            textSize = 12f
            setPadding(0, 8, 0, 8)
        }
        root.addView(divider)

        fun input(hint: String, inputType: Int = android.text.InputType.TYPE_CLASS_TEXT): EditText =
            EditText(this).apply { this.hint = hint; this.inputType = inputType }

        val etUrl = input("Servidor WebDAV (https://.../dav/)")
        val etUser = input("Usuário")
        val etPass = input("Senha", android.text.InputType.TYPE_CLASS_TEXT or
            android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val btnConnect = Button(this).apply { text = "Conectar" }
        tvPath = TextView(this).apply { text = ""; setPadding(0, 12, 0, 8) }
        listView = ListView(this)

        root.addView(etUrl); root.addView(etUser); root.addView(etPass); root.addView(btnConnect)
        root.addView(tvPath)
        root.addView(listView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        btnConnect.setOnClickListener {
            val url = etUrl.text.toString().trim()
            val user = etUser.text.toString().trim()
            val pass = etPass.text.toString()
            if (url.isEmpty() || user.isEmpty()) { toast("Preencha servidor e usuário"); return@setOnClickListener }
            manager = CloudManager(url, user, pass)
            currentPath = ""
            loadList()
        }

        listView.setOnItemClickListener { _, _, pos, _ ->
            val e = entries[pos]
            if (e.isDirectory) {
                currentPath = (currentPath.trimEnd('/') + "/" + e.name).trimStart('/')
                loadList()
            } else {
                downloadEntry(e)
            }
        }
    }

    private fun loadList() {
        val m = manager ?: return
        toast("Carregando...")
        Thread {
            try {
                val list = m.list(currentPath)
                runOnUiThread {
                    entries.clear(); entries.addAll(list)
                    tvPath.text = "/" + currentPath
                    listView.adapter = ArrayAdapter(this,
                        android.R.layout.simple_list_item_1,
                        entries.map { (if (it.isDirectory) "📁 " else "📄 ") + it.name })
                }
            } catch (e: Exception) {
                runOnUiThread { toast("Erro: ${e.message}") }
            }
        }.start()
    }

    private fun downloadEntry(entry: CloudEntry) {
        val m = manager ?: return
        val remote = (currentPath.trimEnd('/') + "/" + entry.name).trimStart('/')
        toast("Baixando ${entry.name}...")
        Thread {
            try {
                val out = File(getExternalFilesDir("Download"), entry.name)
                out.parentFile?.mkdirs()
                m.download(remote, out)
                runOnUiThread { toast("Baixado para ${out.absolutePath}") }
            } catch (e: Exception) {
                runOnUiThread { toast("Erro: ${e.message}") }
            }
        }.start()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
