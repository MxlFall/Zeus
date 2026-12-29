package com.zeus.filemanager

import android.content.Context
import android.net.wifi.WifiManager
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * Gerenciador Cast/TV via DLNA/SSDP.
 * Descobre TVs na rede local e permite transmissao de midia
 * mediante URL HTTP servida pelo FileTransferServer local.
 *
 * Nao requer Google Cast SDK — funciona com smart TVs compativeis
 * com DLNA/UPnP ou que abram URLs HTTP no browser.
 */
class CastManager(private val context: Context) {

    enum class CastState { IDLE, DISCOVERING, FOUND, CONNECTED, ERROR }
    var state: CastState = CastState.IDLE
        private set
    var errorMessage: String? = null
        private set

    data class CastDevice(
        val name: String,
        val address: String,
        val location: String,
        val deviceType: String
    )

    private val discoveredDevices = mutableListOf<CastDevice>()

    fun getDiscoveredDevices(): List<CastDevice> = discoveredDevices.toList()

    /**
     * Descobre TVs/DLNA devices na rede local via SSDP M-SEARCH.
     * Executa em thread separado (chamador deve usar callback ou poll).
     */
    fun startDiscovery(onDeviceFound: (CastDevice) -> Unit, timeoutMs: Int = 5000) {
        state = CastState.DISCOVERING
        discoveredDevices.clear()
        errorMessage = null

        Thread {
            try {
                val socket = DatagramSocket()
                socket.soTimeout = 1000
                val address = InetAddress.getByName("239.255.255.250")
                val port = 1900

                val searchMsg = """
                    M-SEARCH * HTTP/1.1
                    HOST: 239.255.255.250:1900
                    MAN: "ssdp:discover"
                    MX: 3
                    ST: urn:schemas-upnp-org:device:MediaServer:1
                    
                """.trimIndent()

                val packet = DatagramPacket(
                    searchMsg.toByteArray(),
                    searchMsg.length,
                    address,
                    port
                )
                socket.send(packet)

                val deadline = System.currentTimeMillis() + timeoutMs
                val buffer = ByteArray(8192)

                while (System.currentTimeMillis() < deadline) {
                    try {
                        val response = DatagramPacket(buffer, buffer.size)
                        socket.receive(response)
                        val responseStr = String(response.data, 0, response.length)
                        val device = parseSsdpResponse(responseStr, response.address.hostAddress)
                        if (device != null && discoveredDevices.none { it.address == device.address }) {
                            discoveredDevices.add(device)
                            onDeviceFound(device)
                        }
                    } catch (e: java.net.SocketTimeoutException) {
                        // Timeout normal, continua loop
                    }
                }
                socket.close()

                state = if (discoveredDevices.isEmpty()) CastState.IDLE else CastState.FOUND
                if (discoveredDevices.isEmpty()) {
                    errorMessage = "Nenhuma TV DLNA encontrada na rede."
                }
            } catch (e: Exception) {
                state = CastState.ERROR
                errorMessage = "Erro na descoberta: ${e.message}"
            }
        }.start()
    }

    private fun parseSsdpResponse(response: String, address: String): CastDevice? {
        if (!response.startsWith("HTTP/1.1 200")) return null
        val lines = response.lines()
        var location = ""
        var server = ""
        var deviceType = ""
        for (line in lines) {
            when {
                line.startsWith("LOCATION:", ignoreCase = true) -> location = line.substringAfter(':').trim()
                line.startsWith("SERVER:", ignoreCase = true) -> server = line.substringAfter(':').trim()
            }
        }
        if (location.isEmpty()) return null
        val name = server.ifEmpty { "DLNA Device" }
        return CastDevice(name, address, location, deviceType)
    }

    /**
     * Gera URL local para transmissao de um arquivo.
     * O arquivo precisa estar servindo via FileTransferServer.
     */
    fun getCastUrl(filePath: String, serverPort: Int = 8080): String {
        val wifiManager = context.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val ip = wifiManager.connectionInfo.ipAddress
        val ipString = String.format(
            "%d.%d.%d.%d",
            ip and 0xFF, (ip shr 8) and 0xFF, (ip shr 16) and 0xFF, (ip shr 24) and 0xFF
        )
        return "http://$ipString:$serverPort$filePath"
    }

    fun connect(device: CastDevice) {
        state = CastState.CONNECTED
        errorMessage = null
    }

    /**
     * Inicia transmissao: retorna URL que a TV deve acessar.
     * O chamador deve garantir que o FileTransferServer esteja rodando.
     */
    fun castMedia(filePath: String): String {
        return getCastUrl(filePath)
    }

    fun disconnect() {
        state = CastState.IDLE
        errorMessage = null
    }
}
