package com.zeus.filemanager

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.io.File
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

// Gerenciador de transferência local P2P (Wi-Fi Direct e Bluetooth).
// Mantém estados limpos e tratamento de erro.
class LocalTransferManager(private val context: Context) {

    enum class State { IDLE, DISCOVERING, CONNECTED, TRANSFERRING, ERROR }
    var state: State = State.IDLE
        private set
    var errorMessage: String? = null
        private set
    var connectedDeviceName: String? = null
        private set

    private val handler = Handler(Looper.getMainLooper())
    private var listener: ((State, String?) -> Unit)? = null
    fun setListener(l: (State, String?) -> Unit) { listener = l }

    private fun setState(s: State, err: String? = null) {
        state = s
        errorMessage = err
        handler.post { listener?.invoke(s, err) }
    }

    // ================= WI-FI DIRECT =================
    private val wifiManager by lazy {
        context.getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
    }
    private val wifiChannel by lazy {
        wifiManager.initialize(context, context.mainLooper, null)
    }

    private val wifiActionListener = object : WifiP2pManager.ActionListener {
        override fun onSuccess() { setState(State.DISCOVERING) }
        override fun onFailure(reason: Int) { setState(State.ERROR, "Wi-Fi Direct falha: $reason") }
    }

    fun startWifiDiscovery() {
        if (!canUseWifi()) { setState(State.ERROR, "Permissão NEARBY_WIFI_DEVICES necessária"); return }
        wifiManager.discoverPeers(wifiChannel, wifiActionListener)
    }

    fun requestPeers() {
        wifiManager.requestPeers(wifiChannel, WifiP2pManager.PeerListListener { peers ->
            setState(State.DISCOVERING)
        })
    }

    fun connectWifiDevice(device: android.net.wifi.p2p.WifiP2pDevice) {
        val config = WifiP2pConfig().apply { deviceAddress = device.deviceAddress }
        wifiManager.connect(wifiChannel, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                connectedDeviceName = device.deviceName
                setState(State.CONNECTED)
            }
            override fun onFailure(reason: Int) { setState(State.ERROR, "Conexão Wi-Fi falha: $reason") }
        })
    }

    fun sendFileWifi(file: File, hostAddress: String, port: Int = 8988) {
        setState(State.TRANSFERRING)
        Thread {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(hostAddress, port), 5000)
                    val out: OutputStream = socket.getOutputStream()
                    file.inputStream().use { it.copyTo(out) }
                    out.flush()
                }
                setState(State.CONNECTED)
            } catch (e: Exception) {
                setState(State.ERROR, "Envio Wi-Fi falhou: ${e.message}")
            }
        }.start()
    }

    // ============ BLUETOOTH P2P ============
    private val btAdapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    private var btSocket: BluetoothSocket? = null
    private val btUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    fun btEnabled(): Boolean = btAdapter?.isEnabled == true

    fun getBondedDevices(): List<BluetoothDevice> {
        if (!canUseBluetooth()) return emptyList()
        return btAdapter?.bondedDevices?.toList() ?: emptyList()
    }

    fun connectBluetooth(device: BluetoothDevice) {
        if (!canUseBluetooth()) { setState(State.ERROR, "Permissão Bluetooth necessária"); return }
        try {
            btSocket?.close()
            val socket = device.createRfcommSocketToServiceRecord(btUuid)
            btAdapter?.cancelDiscovery()
            socket.connect()
            btSocket = socket
            connectedDeviceName = device.name
            setState(State.CONNECTED)
        } catch (e: Exception) {
            setState(State.ERROR, "Conexão Bluetooth falhou: ${e.message}")
        }
    }

    fun sendFileBluetooth(file: File) {
        val socket = btSocket
        if (socket == null) { setState(State.ERROR, "Bluetooth não conectado"); return }
        setState(State.TRANSFERRING)
        Thread {
            try {
                val out = socket.outputStream
                file.inputStream().use { it.copyTo(out) }
                out.flush()
                setState(State.CONNECTED)
            } catch (e: Exception) {
                setState(State.ERROR, "Envio Bluetooth falhou: ${e.message}")
            }
        }.start()
    }

    fun disconnect() {
        try { btSocket?.close() } catch (e: Exception) { }
        btSocket = null
        connectedDeviceName = null
        setState(State.IDLE)
    }

    // ---------- Permissões ----------
    fun canUseWifi(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        val r = ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES)
        return r == PackageManager.PERMISSION_GRANTED
    }

    fun canUseBluetooth(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val c = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT)
        val s = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN)
        return c == PackageManager.PERMISSION_GRANTED && s == PackageManager.PERMISSION_GRANTED
    }
}
