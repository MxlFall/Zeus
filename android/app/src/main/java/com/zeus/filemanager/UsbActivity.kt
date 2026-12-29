package com.zeus.filemanager

import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

// Interface USB OTG: lista devices USB conectados.
class UsbActivity : AppCompatActivity() {

    private lateinit var helper: UsbHelper
    private lateinit var listView: ListView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        helper = UsbHelper(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }
        val title = TextView(this).apply { text = "🔌 USB OTG"; textSize = 20f; setPadding(0,0,0,12) }
        val hostTv = TextView(this).apply {
            text = if (helper.isUsbAccessAllowed()) "USB Host disponível" else "USB Host não suportado"
            setPadding(0,0,0,12)
        }
        val refreshBtn = Button(this).apply { text = "↻ Atualizar" }
        listView = ListView(this)

        root.addView(title); root.addView(hostTv); root.addView(refreshBtn)
        root.addView(listView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        refreshBtn.setOnClickListener { refreshList() }
        refreshList()
    }

    private fun refreshList() {
        val devices = helper.getConnectedDevices()
        listView.adapter = ArrayAdapter(this,
            android.R.layout.simple_list_item_1,
            if (devices.isEmpty()) listOf("Nenhum device USB conectado")
            else devices.map { "${it.manufacturer} ${it.product} (${it.name})".trim() })
    }
}
