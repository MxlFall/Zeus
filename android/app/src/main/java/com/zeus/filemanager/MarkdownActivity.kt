package com.zeus.filemanager

import android.os.Bundle
import android.webkit.WebView
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.io.File

// Editor Markdown com preview renderizado (WebView + marked.js via CDN).
// Recebe o caminho do arquivo via extra "file_path".
class MarkdownActivity : AppCompatActivity() {

    private lateinit var editText: EditText
    private lateinit var webView: WebView
    private var file: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra("file_path")
        file = path?.let { File(it) }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        editText = EditText(this).apply {
            hint = "Editar Markdown..."
            setPadding(12, 12, 12, 12)
            minLines = 6
        }
        webView = WebView(this)
        val saveBtn = Button(this).apply { text = "💾 Salvar" }

        root.addView(editText, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(webView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(saveBtn)
        setContentView(root)

        // Carrega o conteúdo do arquivo
        file?.let { f ->
            if (f.exists()) editText.setText(f.readText())
        }

        setupWebView()
        updatePreview()

        editText.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, s1: Int, s2: Int, s3: Int) {}
            override fun onTextChanged(s: CharSequence?, s1: Int, s2: Int, s3: Int) { updatePreview() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        saveBtn.setOnClickListener {
            file?.writeText(editText.text.toString())
            toast("Salvo")
        }
    }

    private fun setupWebView() {
        webView.settings.javaScriptEnabled = true
        webView.loadDataWithBaseURL(
            "https://cdn.jsdelivr.net", markdownHtml(), "text/html", "UTF-8", null)
    }

    private fun markdownHtml(): String = """
        <!DOCTYPE html><html><head><meta charset="utf-8">
        <style>body{font-family:sans-serif;padding:12px;line-height:1.5}</style>
        <script src="https://cdn.jsdelivr.net/npm/marked@12.0.0/marked.min.js"></script>
        </head><body><div id="preview"></div>
        <script>
          function render(text){
            document.getElementById('preview').innerHTML = marked.parse(text);
          }
          window.renderMarkdown = render;
        </script></body></html>
    """.trimIndent()

    private fun updatePreview() {
        val text = editText.text.toString()
        // Escapa aspas/simbolos para passar ao JS
        val escaped = text.replace("\\", "\\\\").replace("'", "\\'")
            .replace("\n", "\\n").replace("\r", "")
        webView.loadUrl("javascript:renderMarkdown('$escaped')")
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
