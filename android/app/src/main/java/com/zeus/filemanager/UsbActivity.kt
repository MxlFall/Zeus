package com.zeus.filemanager

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class UsbActivity : AppCompatActivity() {

    private lateinit var helper: UsbHelper
    private lateinit var listView: ListView
    private lateinit var statusText: TextView

    private var selectedDevice: android.hardware.usb.UsbDevice? = null
    private var mtpClient: MtpClient? = null

    private val permissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == UsbHelper.ACTION_USB_PERMISSION) {
                val device = intent.getParcelableExtra<android.hardware.usb.UsbDevice>(UsbManager.EXTRA_DEVICE)
                if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) && device != null) {
                    connectMtp(device)
                } else {
                    statusText.text = "Permissao USB negada."
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        helper = UsbHelper(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }

        val title = TextView(this).apply {
            text = "USB OTG"
            textSize = 20f
            setPadding(0, 0, 0, 8)
        }
        root.addView(title)

        statusText = TextView(this).apply {
            text = if (helper.isUsbHostSupported()) "USB Host disponivel" else "USB Host nao suportado"
            setPadding(0, 0, 0, 8)
        }
        root.addView(statusText)

        val refreshBtn = Button(this).apply { text = "Atualizar devices" }
        refreshBtn.setOnClickListener { refreshList() }
        root.addView(refreshBtn)

        listView = ListView(this)
        root.addView(listView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)

        val filter = IntentFilter(UsbHelper.ACTION_USB_PERMISSION)
        registerReceiver(permissionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)

        listView.setOnItemClickListener { _, _, position, _ ->
            val devices = helper.getRawDevices()
            if (position < devices.size) {
                val device = devices[position]
                selectedDevice = device
                if (helper.getDeviceInfo(device).hasPermission) {
                    connectMtp(device)
                } else {
                    statusText.text = "Solicitando permissao..."
                    helper.requestPermission(device)
                }
            }
        }

        refreshList()
    }

    override fun onDestroy() {
        super.onDestroy()
        mtpClient?.release()
        try { unregisterReceiver(permissionReceiver) } catch (e: Exception) {}
    }

    private fun refreshList() {
        val devices = helper.getConnectedDevices()
        val rawDevices = helper.getRawDevices()
        val items = if (devices.isEmpty()) {
            listOf("Nenhum device USB conectado")
        } else {
            devices.mapIndexed { i, info ->
                val raw = rawDevices.getOrNull(i)
                val type = raw?.let { helper.getDeviceType(it) } ?: ""
                val perm = if (info.hasPermission) "✓" else "🔒"
                "$perm ${info.manufacturer} ${info.product}\n   $type (VID:${info.vendorId.toString(16).uppercase()}, PID:${info.productId.toString(16).uppercase()})"
            }
        }
        listView.adapter = ArrayAdapter(this,
            android.R.layout.simple_list_item_1, items)
        statusText.text = "${devices.size} device(s) detectado(s)"
    }

    private fun connectMtp(device: android.hardware.usb.UsbDevice) {
        statusText.text = "Conectando via MTP..."
        val connection = helper.openDevice(device)
        if (connection == null) {
            statusText.text = "Erro ao abrir device USB."
            return
        }

        val client = MtpClient(connection, device)
        if (!client.isReady()) {
            statusText.text = "Device nao e MTP/PTP compativel."
            connection.close()
            return
        }

        if (!client.openSession()) {
            statusText.text = "Erro ao abrir sessao MTP."
            connection.close()
            return
        }

        mtpClient?.release()
        mtpClient = client

        // Lista objetos (arquivos/pastas) na raiz
        Thread {
            val handles = client.getObjectHandles()
            runOnUiThread {
                if (handles.isEmpty()) {
                    statusText.text = "Sessao MTP aberta. Nenhum arquivo na raiz."
                    listView.adapter = ArrayAdapter(this,
                        android.R.layout.simple_list_item_1, listOf("Pasta vazia ou erro ao listar"))
                } else {
                    val items = handles.mapNotNull { handle ->
                        client.getObjectInfo(handle)?.let { info ->
                            "📄 ${info.name} (${info.size} bytes)"
                        }
                    }
                    statusText.text = "MTP conectado: ${handles.size} item(ns)"
                    listView.adapter = ArrayAdapter(this,
                        android.R.layout.simple_list_item_1, items)
                }
            }
        }.start()
    }
}
