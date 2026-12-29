package com.zeus.filemanager

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * WebView generico para acesso a servicos de nuvem via navegador.
 * O usuario faz login diretamente no site — credenciais nao passam pelo app.
 *
 * Suporta: MEGA, TeraBox, Google Drive, Dropbox, OneDrive, etc.
 */
class CloudWebViewActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var urlText: TextView

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_TITLE = "title"

        // URLs pre-definidas
        val CLOUD_SERVICES = mapOf(
            "MEGA" to "https://mega.nz",
            "TeraBox" to "https://www.terabox.com",
            "Google Drive" to "https://drive.google.com",
            "Dropbox" to "https://www.dropbox.com",
            "OneDrive" to "https://onedrive.live.com"
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val url = intent.getStringExtra(EXTRA_URL) ?: CLOUD_SERVICES["MEGA"]!!
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Nuvem"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        urlText = TextView(this).apply {
            text = url
            textSize = 11f
            setPadding(8, 4, 8, 4)
        }
        root.addView(urlText)

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            visibility = View.VISIBLE
        }
        root.addView(progressBar)

        webView = WebView(this)
        webView.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0, 1f
        )
        root.addView(webView)

        setContentView(root)
        this.title = title

        webView.apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.mediaPlaybackRequiresUserGesture = false

            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    progressBar.visibility = View.VISIBLE
                    urlText.text = url
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    progressBar.visibility = View.GONE
                    urlText.text = url
                }

                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                    if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                        view?.loadUrl(url)
                        return true
                    }
                    return false
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    progressBar.progress = newProgress
                    if (newProgress == 100) progressBar.visibility = View.GONE
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (title != null) this@CloudWebViewActivity.title = title
                }
            }

            loadUrl(url)
        }
    }

    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.destroy()
        }
        super.onDestroy()
    }
}
