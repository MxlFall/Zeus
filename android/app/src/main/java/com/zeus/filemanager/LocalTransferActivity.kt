package com.zeus.filemanager

import android.bluetooth.BluetoothDevice
import android.net.wifi.p2p.WifiP2pDevice
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

// Interface de transferência local: Wi-Fi Direct e Bluetooth P2P.
// Mostra estados e erros de forma limpa.
class LocalTransferActivity : AppCompatActivity() {

    private lateinit var manager: LocalTransferManager
    private lateinit var statusTv: TextView
    private lateinit var deviceList: ListView
    private val wifiDevices = mutableListOf<WifiP2pDevice>()
    private val btDevices = mutableListOf<BluetoothDevice>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        manager = LocalTransferManager(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
        }
        val title = TextView(this).apply { text = "📡 Transferência Local"; textSize = 20f; setPadding(0,0,0,12) }
        statusTv = TextView(this).apply { text = "Estado: IDLE"; setPadding(0,0,0,12) }

        val btnWifi = Button(this).apply { text = "Descobrir Wi-Fi Direct" }
        val btnBt = Button(this).apply { text = "Listar Bluetooth" }
        deviceList = ListView(this)

        root.addView(title); root.addView(statusTv)
        root.addView(btnWifi); root.addView(btnBt)
        root.addView(deviceList, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        manager.setListener { state, err ->
            statusTv.text = "Estado: $state" + (err?.let { " — $it" } ?: "")
        }

        btnWifi.setOnClickListener {
            if (!manager.canUseWifi()) {
                toast("Permissão de devices próximos necessária")
                return@setOnClickListener
            }
            manager.startWifiDiscovery()
            toast("Descobrindo devices Wi-Fi Direct...")
        }
        btnBt.setOnClickListener {
            btDevices.clear(); btDevices.addAll(manager.getBondedDevices())
            deviceList.adapter = ArrayAdapter(this,
                android.R.layout.simple_list_item_1,
                btDevices.map { it.name ?: it.address })
            toast("${btDevices.size} device(s) Bluetooth emparelhado(s)")
        }

        deviceList.setOnItemClickListener { _, _, pos, _ ->
            if (pos < btDevices.size) {
                manager.connectBluetooth(btDevices[pos])
                toast("Conectando ao Bluetooth...")
            }
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
