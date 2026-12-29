package com.zeus.filemanager

import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class CastActivity : AppCompatActivity() {

    private lateinit var manager: CastManager
    private lateinit var statusText: TextView
    private lateinit var deviceList: ListView
    private lateinit var urlText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        manager = CastManager(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }

        val title = TextView(this).apply {
            text = "Cast / TV"
            textSize = 20f
            setPadding(0, 0, 0, 12)
        }
        root.addView(title)

        statusText = TextView(this).apply {
            text = "Pronto para descobrir TVs na rede."
            textSize = 14f
            setPadding(0, 0, 0, 12)
        }
        root.addView(statusText)

        val discoverBtn = Button(this).apply { text = "Descobrir TVs (DLNA)" }
        discoverBtn.setOnClickListener {
            statusText.text = "Descobrindo TVs na rede..."
            manager.startDiscovery({ device ->
                runOnUiThread {
                    val items = manager.getDiscoveredDevices().map {
                        "📺 ${it.name}\n   ${it.address}"
                    }
                    deviceList.adapter = ArrayAdapter(this,
                        android.R.layout.simple_list_item_1, items)
                    statusText.text = "${manager.getDiscoveredDevices().size} TV(s) encontrada(s)."
                }
            })
        }
        root.addView(discoverBtn)

        deviceList = ListView(this)
        root.addView(deviceList, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f, 12f))

        urlText = TextView(this).apply {
            text = "URL de transmissao aparecera aqui."
            textSize = 12f
            setPadding(0, 8, 0, 8)
        }
        root.addView(urlText)

        val filePath = intent.getStringExtra("filePath")
        if (filePath != null) {
            val url = manager.getCastUrl(filePath)
            urlText.text = "URL para TV: $url"
            urlText.setOnClickListener {
                val clip = android.content.ClipData.newPlainText("Cast URL", url)
                val clipboard = getSystemService(android.content.ClipboardManager::class.java)
                clipboard.setPrimaryClip(clip)
                Toast.makeText(this, "URL copiada!", Toast.LENGTH_SHORT).show()
            }
        }

        deviceList.setOnItemClickListener { _, _, position, _ ->
            val devices = manager.getDiscoveredDevices()
            if (position < devices.size) {
                val device = devices[position]
                manager.connect(device)
                statusText.text = "Conectado a: ${device.name} (${device.address})"
                if (filePath != null) {
                    val url = manager.castMedia(filePath)
                    urlText.text = "Transmitindo para ${device.name}:\n$url"
                    urlText.setOnClickListener {
                        val clip = android.content.ClipData.newPlainText("Cast URL", url)
                        val clipboard = getSystemService(android.content.ClipboardManager::class.java)
                        clipboard.setPrimaryClip(clip)
                        Toast.makeText(this, "URL copiada! Abra no browser da TV.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        setContentView(root)
    }
}
