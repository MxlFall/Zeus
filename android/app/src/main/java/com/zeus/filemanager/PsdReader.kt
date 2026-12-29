package com.zeus.filemanager

import android.graphics.Bitmap
import android.graphics.Color
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream

// Parser PSD básico: lê a imagem composta (flattened) de um arquivo PSD.
// Suporta RGB 8 bits/canal com compression raw (0) ou RLE PackBits (1).
// NÃO lê layers — apenas a imagem composta no final do arquivo.
class PsdReader {

    data class PsdInfo(val width: Int, val height: Int, val channels: Int, val depth: Int, val mode: Int)

    fun readInfo(file: File): PsdInfo {
        DataInputStream(FileInputStream(file)).use { dis ->
            val signature = ByteArray(4); dis.readFully(signature)
            if (String(signature) != "8BPS") error("Não é um arquivo PSD (magic 8BPS esperado)")
            val version = dis.readUnsignedShort()
            dis.skipBytes(6) // reserved
            val channels = dis.readUnsignedShort()
            val height = dis.readInt()
            val width = dis.readInt()
            val depth = dis.readUnsignedShort()
            val mode = dis.readUnsignedShort()
            return PsdInfo(width, height, channels, depth, mode)
        }
    }

    // Lê a imagem composta e retorna um Bitmap ARGB.
    fun readComposite(file: File): Bitmap? {
        DataInputStream(FileInputStream(file)).use { dis ->
            // Header
            val signature = ByteArray(4); dis.readFully(signature)
            if (String(signature) != "8BPS") return null
            dis.readUnsignedShort() // version
            dis.skipBytes(6)
            val channels = dis.readUnsignedShort()
            val height = dis.readInt()
            val width = dis.readInt()
            val depth = dis.readUnsignedShort()
            val mode = dis.readUnsignedShort()
            if (depth != 8) return null // só 8 bits/canal
            if (mode != 3 && channels < 3) return null // RGB esperado

            // Pula Color Mode Data
            val colorModeLen = dis.readInt(); dis.skipBytes(colorModeLen)
            // Pula Image Resources
            val resLen = dis.readInt(); dis.skipBytes(resLen)
            // Pula Layer and Mask Info
            val layerLen = dis.readInt(); dis.skipBytes(layerLen)

            // Image Data
            val compression = dis.readUnsignedShort()
            val pixelsPerChannel = width * height
            val channelData = Array(channels) { ByteArray(pixelsPerChannel) }

            if (compression == 0) {
                // Raw: dados planares (canal por canal)
                for (c in 0 until channels) {
                    dis.readFully(channelData[c])
                }
            } else if (compression == 1) {
                // RLE PackBits: para cada canal, height linhas, cada uma com
                // 2-byte compressed length seguido dos dados comprimidos.
                for (c in 0 until channels) {
                    for (y in 0 until height) {
                        val compressedLen = dis.readUnsignedShort()
                        val compressed = ByteArray(compressedLen)
                        dis.readFully(compressed)
                        val row = packbitsDecode(compressed, width)
                        System.arraycopy(row, 0, channelData[c], y * width, width)
                    }
                }
            } else {
                return null // ZIP não suportado nesta versão básica
            }

            // Monta o Bitmap ARGB a partir dos canais planar
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(width * height)
            for (i in 0 until pixelsPerChannel) {
                val r = channelData[0][i].toInt() and 0xFF
                val g = if (channels > 1) channelData[1][i].toInt() and 0xFF else r
                val b = if (channels > 2) channelData[2][i].toInt() and 0xFF else r
                val a = if (channels > 3) channelData[3][i].toInt() and 0xFF else 0xFF
                pixels[i] = Color.argb(a, r, g, b)
            }
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
            return bitmap
        }
    }

    // Decodifica PackBits RLE para uma linha de largura width.
    private fun packbitsDecode(compressed: ByteArray, width: Int): ByteArray {
        val out = ByteArray(width)
        var src = 0
        var dst = 0
        while (src < compressed.size && dst < width) {
            val n = compressed[src].toInt() and 0xFF
            src++
            when {
                n in 0..127 -> {
                    val count = n + 1
                    for (i in 0 until count) {
                        if (src < compressed.size && dst < width) {
                            out[dst++] = compressed[src++]
                        }
                    }
                }
                n in 129..255 -> {
                    val count = 257 - n
                    if (src < compressed.size) {
                        val value = compressed[src++]
                        for (i in 0 until count) {
                            if (dst < width) out[dst++] = value
                        }
                    }
                }
                else -> { /* 128 = noop */ }
            }
        }
        return out
    }
}
