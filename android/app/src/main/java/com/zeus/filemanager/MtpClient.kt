package com.zeus.filemanager

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Cliente MTP/PTP basico para listar e baixar arquivos de devices USB.
 * Implementa os operations essential: OpenSession, GetObjectHandles,
 * GetObjectInfo, GetObject, CloseSession.
 */
class MtpClient(private val connection: UsbDeviceConnection, private val device: UsbDevice) {

    data class MtpObjectInfo(
        val handle: Int,
        val format: Int,
        val protectionStatus: Int,
        val size: Long,
        val name: String
    )

    private var transactionId = 1
    private var sessionOpen = false

    private var bulkIn: UsbEndpoint? = null
    private var bulkOut: UsbEndpoint? = null

    init {
        // Encontra endpoints bulk das interfaces MTP/PTP
        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            if (intf.interfaceClass == 0x06 && intf.interfaceSubclass == 0x01) {
                if (!connection.claimInterface(intf, true)) continue
                for (e in 0 until intf.endpointCount) {
                    val ep = intf.getEndpoint(e)
                    when {
                        ep.direction == android.hardware.usb.UsbConstants.USB_DIR_IN && bulkIn == null -> bulkIn = ep
                        ep.direction == android.hardware.usb.UsbConstants.USB_DIR_OUT && bulkOut == null -> bulkOut = ep
                    }
                }
            }
        }
    }

    fun isReady(): Boolean = bulkIn != null && bulkOut != null

    fun openSession(): Boolean {
        if (!isReady()) return false
        val params = longArrayOf(1L) // MTP version
        val response = sendCommand(0x1001, params) // OpenSession
        sessionOpen = response != null && response.isNotEmpty()
        return sessionOpen
    }

    fun closeSession() {
        if (sessionOpen) {
            sendCommand(0x1002, longArrayOf()) // CloseSession
            sessionOpen = false
        }
    }

    fun getObjectHandles(format: Int = -1): List<Int> {
        if (!sessionOpen) return emptyList()
        // GetObjectHandles: format (0xFFFFFFFF = todos), parent (0xFFFFFFFF = raiz)
        val params = longArrayOf(format.toLong() and 0xFFFFFFFFL, 0xFFFFFFFFL)
        val response = sendCommand(0x1007, params) ?: return emptyList()
        return parseObjectHandles(response)
    }

    fun getObjectInfo(handle: Int): MtpObjectInfo? {
        if (!sessionOpen) return null
        val response = sendCommand(0x1008, longArrayOf(handle.toLong())) ?: return null
        return parseObjectInfo(handle, response)
    }

    fun getObject(handle: Int): ByteArray? {
        if (!sessionOpen) return null
        // GetObject: inicia a transferencia e recebe os dados
        val initResponse = sendCommand(0x1009, longArrayOf(handle.toLong())) ?: return null
        if (initResponse.isEmpty()) return null

        // Lê os dados do objeto via bulk In
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16384)
        while (true) {
            val received = connection.bulkTransfer(bulkIn, buffer, buffer.size, 5000)
            if (received <= 0) break
            output.write(buffer, 0, received)
            // Verifica se é o final (container de dados seguido de container de resposta)
            if (received < buffer.size) break
        }
        return output.toByteArray()
    }

    private fun sendCommand(code: Int, params: LongArray): ByteArray? {
        val paramsBytes = params.flatMap { long ->
            // Params são 4 bytes cada (uint32)
            listOf(
                (long and 0xFF).toByte(),
                ((long shr 8) and 0xFF).toByte(),
                ((long shr 16) and 0xFF).toByte(),
                ((long shr 24) and 0xFF).toByte()
            )
        }.toByteArray()

        val totalLength = 12 + paramsBytes.size
        val buffer = ByteBuffer.allocate(totalLength).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(totalLength)
        buffer.putShort(1) // Operation container
        buffer.putShort(code.toShort())
        buffer.putInt(transactionId)
        buffer.put(paramsBytes)
        transactionId++

        val written = connection.bulkTransfer(bulkOut, buffer.array(), totalLength, 5000)
        if (written < 0) return null

        // Lê a resposta
        val responseBuffer = ByteArray(4096)
        val received = connection.bulkTransfer(bulkIn, responseBuffer, responseBuffer.size, 5000)
        if (received < 12) return null

        return responseBuffer.copyOf(received)
    }

    private fun parseObjectHandles(data: ByteArray): List<Int> {
        if (data.size < 16) return emptyList()
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(12) // pula header
        val handles = mutableListOf<Int>()
        while (buffer.remaining() >= 4) {
            handles.add(buffer.int)
        }
        return handles
    }

    private fun parseObjectInfo(handle: Int, data: ByteArray): MtpObjectInfo? {
        if (data.size < 12) return null
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(12) // pula header da resposta
        // Dataset: storageId(4), objectFormat(2), protectionStatus(2), objectSize(4...8)
        // Simplificado: lê os campos basicos
        try {
            buffer.getInt() // storageId
            val format = buffer.short.toInt() and 0xFFFF
            buffer.getShort() // protectionStatus
            val size = buffer.int.toLong() and 0xFFFFFFFFL
            // Nama é string UTF-16 com length prefix
            val nameLen = buffer.get().toInt() and 0xFF
            val nameBytes = ByteArray(nameLen * 2)
            buffer.get(nameBytes)
            val name = String(nameBytes, Charsets.UTF_16LE).trim('\u0000')
            return MtpObjectInfo(handle, format, 0, size, name)
        } catch (e: Exception) {
            return null
        }
    }

    fun release() {
        closeSession()
    }
}
