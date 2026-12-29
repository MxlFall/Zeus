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
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

// Gerenciador de transferência local P2P:
//  - Wi-Fi Direct (WiFiP2pManager): descoberta de peers e conexão; transferência
//    via socket TCP entre os devices na rede local.
//  - Bluetooth P2P (BluetoothAdapter/BluetoothSocket): descoberta de devices e
//    conexão para envio de arquivos.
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
        state = s; errorMessage = err
        handler.post { listener?.invoke(s, err) }
    }

    // ================= WI-FI DIRECT =================
    private val wifiManager = context.getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
    private val wifiChannel = wifiManager.initialize(context, context.mainLooper, null)

    private val wifiCallback = object : WifiP2pManager.ActionListener {
        override fun onSuccess() { setState(State.DISCOVERING) }
        override fun onFailure(reason: Int) { setState(State.ERROR, "Wi-Fi Direct falha: $reason") }
    }

    fun startWifiDiscovery() {
        if (!hasWifiPermission()) { setState(State.ERROR, "Permissão NEARBY_WIFI_DEVICES necessária"); return }
        wifiManager.requestPeers(wifiChannel, object : WifiP2pManager.PeerListListener {
            override fun onPeersAvailable(peers: android.net.wifi.p2p.WifiP2pDeviceList) {
                // Peers encontrados; o usuário seleciona um para conectar.
                setState(State.DISCOVERING)
            }
        })
        wifiManager.discoverPeers(wifiChannel, wifiCallback)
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

    // Envia arquivo via socket TCP para o device conectado (IP obtido após conexão).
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
    private val btUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB") // SPP

    fun btEnabled(): Boolean = btAdapter?.isEnabled == true

    fun getBondedDevices(): List<BluetoothDevice> =
        if (hasBluetoothPermission()) btAdapter?.bondedDevices?.toList() ?: emptyList() else emptyList()

    fun connectBluetooth(device: BluetoothDevice) {
        if (!hasBluetoothPermission()) { setState(State.ERROR, "Permissão BLUETOOTH_CONNECT necessária"); return }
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
        val socket = btSocket ?: run { setState(State.ERROR, "Bluetooth não conectado"); return }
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
        try { btSocket?.close() } catch (e: Exception) {}
        btSocket = null
        connectedDeviceName = null
        setState(State.IDLE)
    }

    // ---------- Permissões (públicas para a UI) ----------
    fun canUseWifi(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES)
            == PackageManager.PERMISSION_GRANTED
    }

    fun canUseBluetooth(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val connect = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT)
            == PackageManager.PERMISSION_GRANTED
        val scan = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN)
            == PackageManager.PERMISSION_GRANTED
        return connect && scan
    }

    private fun hasWifiPermission(): Boolean = canUseWifi()
    private fun hasBluetoothPermission(): Boolean = canUseBluetooth()
}
