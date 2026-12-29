package com.zeus.filemanager

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/**
 * Leitor de arquivos .ipv (IBIS Paint X).
 * Extrai a imagem composite (PNG) embarcada no arquivo.
 * Suporta visualizacao basica; layers completos requerem reverse engineering adicional.
 */
object IpvReader {

    private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val IEND_CHUNK = byteArrayOf(0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte())

    data class IpvInfo(
        val width: Int,
        val height: Int,
        val appName: String,
        val version: String,
        val deviceName: String,
        val pngOffset: Int,
        val pngSize: Int
    )

    fun readInfo(file: File): IpvInfo? {
        return try {
            val bytes = file.readBytes()
            if (bytes.size < 300) return null

            // Header: width/height at offset 16-23 (big-endian)
            val width = ((bytes[16].toInt() and 0xFF) shl 24) or
                    ((bytes[17].toInt() and 0xFF) shl 16) or
                    ((bytes[18].toInt() and 0xFF) shl 8) or
                    (bytes[19].toInt() and 0xFF)
            val height = ((bytes[20].toInt() and 0xFF) shl 24) or
                    ((bytes[21].toInt() and 0xFF) shl 16) or
                    ((bytes[22].toInt() and 0xFF) shl 8) or
                    (bytes[23].toInt() and 0xFF)

            // Extract length-prefixed strings
            fun readString(offset: Int): Pair<String, Int> {
                if (offset + 2 > bytes.size) return "" to offset
                val len = ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
                if (len <= 0 || len > 100 || offset + 2 + len > bytes.size) return "" to offset
                val str = String(bytes, offset + 2, len, Charsets.UTF_8)
                return str to (offset + 2 + len)
            }

            // Navigate to known string positions
            var off = 24
            val magic = readString(off); off = magic.second + 1 // skip null byte
            // Skip some header fields
            off = 61
            val appName = readString(off); off = appName.second
            val version = readString(off); off = version.second
            val deviceName = readString(off)

            // Find PNG signature
            var pngOffset = -1
            for (i in 0..bytes.size - 8) {
                if (PNG_SIGNATURE.indices.all { bytes[i + it] == PNG_SIGNATURE[it] }) {
                    pngOffset = i
                    break
                }
            }
            if (pngOffset < 0) return null

            // Find IEND
            var pngEnd = -1
            for (i in bytes.size - 8 downTo pngOffset) {
                if (IEND_CHUNK.indices.all { bytes[i + it] == IEND_CHUNK[it] }) {
                    pngEnd = i + 8
                    break
                }
            }
            if (pngEnd < 0) return null

            IpvInfo(
                width = width,
                height = height,
                appName = appName.first,
                version = version.first,
                deviceName = deviceName.first,
                pngOffset = pngOffset,
                pngSize = pngEnd - pngOffset
            )
        } catch (e: Exception) {
            null
        }
    }

    fun extractPng(file: File): Bitmap? {
        val info = readInfo(file) ?: return null
        return try {
            val bytes = file.readBytes()
            val pngData = bytes.copyOfRange(info.pngOffset, info.pngOffset + info.pngSize)
            BitmapFactory.decodeByteArray(pngData, 0, pngData.size)
        } catch (e: Exception) {
            null
        }
    }

    fun isIpvFile(file: File): Boolean {
        return try {
            val header = ByteArray(8)
            file.inputStream().use { it.read(header) }
            // Check for known magic or "LXP17LO4OP" string nearby
            val bytes = file.readBytes()
            if (bytes.size < 40) return false
            val magicStr = String(bytes, 24, minOf(10, bytes.size - 24), Charsets.US_ASCII)
            magicStr.contains("LXP") || magicStr.contains("LO4")
        } catch (e: Exception) {
            false
        }
    }
}
