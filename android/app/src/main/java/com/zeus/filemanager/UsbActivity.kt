package com.zeus.filemanager

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class UsbActivity : AppCompatActivity() {

    private lateinit var helper: UsbHelper
    private lateinit var deviceTabsLayout: LinearLayout
    private lateinit var fileListView: ListView
    private lateinit var statusText: TextView

    // Mapa de device -> cliente MTP ativo
    private val mtpClients = mutableMapOf<String, MtpClient>()
    // Device atualmente selecionado (aba ativa)
    private var activeDeviceName: String? = null
    // Devices conhecidos
    private val knownDevices = mutableMapOf<String, UsbDevice>()

    private val permissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == UsbHelper.ACTION_USB_PERMISSION) {
                val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
                if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false) && device != null) {
                    connectMtp(device)
                } else {
                    statusText.text = "Permissao USB negada: ${device?.deviceName}"
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        helper = UsbHelper(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(8, 8, 8, 8)
        }

        val title = TextView(this).apply {
            text = "USB OTG — Multi-device"
            textSize = 18f
            setPadding(8, 0, 0, 8)
        }
        root.addView(title)

        statusText = TextView(this).apply {
            text = if (helper.isUsbHostSupported()) "USB Host disponivel" else "USB Host nao suportado"
            textSize = 12f
            setPadding(8, 0, 0, 8)
        }
        root.addView(statusText)

        val refreshBtn = Button(this).apply { text = "Atualizar devices" }
        refreshBtn.setOnClickListener { refreshDevices() }
        root.addView(refreshBtn)

        // Barra de abas (horizontal, scrollable)
        val tabsScroll = HorizontalScrollView(this)
        deviceTabsLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tabsScroll.addView(deviceTabsLayout)
        root.addView(tabsScroll)

        fileListView = ListView(this)
        root.addView(fileListView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)

        val filter = IntentFilter(UsbHelper.ACTION_USB_PERMISSION)
        registerReceiver(permissionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)

        fileListView.setOnItemClickListener { _, _, position, _ ->
            // Placeholder: DOWNLOAD de arquivo seria implementado aqui
            statusText.text = "Download de item $position (em desenvolvimento)"
        }

        refreshDevices()
    }

    override fun onDestroy() {
        super.onDestroy()
        mtpClients.values.forEach { it.release() }
        mtpClients.clear()
        try { unregisterReceiver(permissionReceiver) } catch (e: Exception) {}
    }

    private fun refreshDevices() {
        val rawDevices = helper.getRawDevices()
        knownDevices.clear()
        rawDevices.forEach { knownDevices[it.deviceName] = it }

        rebuildTabs()
        statusText.text = "${rawDevices.size} device(s) USB detectado(s). Toque em um device para conectar."

        // Remove abas de devices que desconectaram
        val connectedNames = rawDevices.map { it.deviceName }.toSet()
        val toRemove = mtpClients.keys.filter { it !in connectedNames }
        toRemove.forEach { name ->
            mtpClients[name]?.release()
            mtpClients.remove(name)
        }
        if (activeDeviceName !in connectedNames) {
            activeDeviceName = connectedNames.firstOrNull()
        }
        updateFileList()
    }

    private fun rebuildTabs() {
        deviceTabsLayout.removeAllViews()
        val devices = helper.getRawDevices()
        if (devices.isEmpty()) {
            val emptyTab = TextView(this).apply {
                text = "Nenhum device"
                setPadding(16, 8, 16, 8)
                textSize = 12f
            }
            deviceTabsLayout.addView(emptyTab)
            return
        }

        devices.forEach { device ->
            val info = helper.getDeviceInfo(device)
            val isActive = device.deviceName == activeDeviceName
            val isConnected = mtpClients.containsKey(device.deviceName)

            val tab = Button(this).apply {
                val typeIcon = when {
                    helper.isMtpDevice(device) -> "MTP"
                    helper.isMassStorage(device) -> "USB"
                    else -> "HID"
                }
                val permIcon = if (info.hasPermission) "✓" else "🔒"
                val connIcon = if (isConnected) "●" else "○"
                text = "$connIcon$permIcon $typeIcon\n${info.product.ifEmpty { info.manufacturer }.ifEmpty { "Device" }}"
                textSize = 10f
                setPadding(8, 4, 8, 4)
                setBackgroundColor(if (isActive) Color.parseColor("#3F51B5") else Color.parseColor("#E0E0E0"))
                setTextColor(if (isActive) Color.WHITE else Color.BLACK)
                setOnClickListener {
                    activeDeviceName = device.deviceName
                    rebuildTabs()
                    if (isConnected) {
                        updateFileList()
                    } else if (info.hasPermission) {
                        connectMtp(device)
                    } else {
                        statusText.text = "Solicitando permissao para ${info.product}..."
                        helper.requestPermission(device)
                    }
                }
            }
            deviceTabsLayout.addView(tab)
        }
    }

    private fun connectMtp(device: UsbDevice) {
        if (mtpClients.containsKey(device.deviceName)) return

        statusText.text = "Conectando MTP: ${device.productName ?: device.deviceName}..."
        val connection = helper.openDevice(device)
        if (connection == null) {
            statusText.text = "Erro ao abrir ${device.deviceName}"
            return
        }

        val client = MtpClient(connection, device)
        if (!client.isReady() || !client.openSession()) {
            statusText.text = "Device ${device.deviceName} nao e MTP compativel."
            connection.close()
            return
        }

        mtpClients[device.deviceName] = client
        activeDeviceName = device.deviceName
        rebuildTabs()
        loadFiles(client)
    }

    private fun loadFiles(client: MtpClient) {
        Thread {
            val handles = client.getObjectHandles()
            runOnUiThread {
                if (handles.isEmpty()) {
                    fileListView.adapter = ArrayAdapter(this,
                        android.R.layout.simple_list_item_1, listOf("Pasta vazia"))
                    statusText.text = "MTP conectado. Nenhum arquivo na raiz."
                } else {
                    val items = handles.mapNotNull { handle ->
                        client.getObjectInfo(handle)?.let { info ->
                            val icon = if (info.format == 0x3001) "📁" else "📄"
                            "$icon ${info.name} (${info.size} B)"
                        }
                    }
                    fileListView.adapter = ArrayAdapter(this,
                        android.R.layout.simple_list_item_1, items)
                    statusText.text = "${handles.size} item(ns). Device: ${activeDeviceName}"
                }
            }
        }.start()
    }

    private fun updateFileList() {
        val name = activeDeviceName ?: run {
            fileListView.adapter = null
            return
        }
        val client = mtpClients[name] ?: run {
            fileListView.adapter = ArrayAdapter(this,
                android.R.layout.simple_list_item_1,
                listOf("Toque na aba do device para conectar MTP"))
            return
        }
        loadFiles(client)
    }
}
