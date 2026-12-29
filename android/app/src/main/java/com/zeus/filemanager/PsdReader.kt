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

    // ---------- Layers ----------

    data class PsdLayer(
        val name: String,
        val top: Int, val left: Int, val bottom: Int, val right: Int,
        val visible: Boolean,
        val opacity: Int,
        val bitmap: Bitmap? // renderizado (pode ser null se não suportado)
    )

    private data class ChannelInfo(val id: Int, val dataLength: Int)
    private data class LayerRecord(
        val top: Int, val left: Int, val bottom: Int, val right: Int,
        val channels: List<ChannelInfo>,
        val blendKey: String,
        val opacity: Int,
        val flags: Int
    )

    // Lê as layers do PSD. Retorna lista de layers com bitmap renderizado.
    fun readLayers(file: File): List<PsdLayer> {
        DataInputStream(FileInputStream(file)).use { dis ->
            // Pula header
            val signature = ByteArray(4); dis.readFully(signature)
            if (String(signature) != "8BPS") return emptyList()
            dis.readUnsignedShort(); dis.skipBytes(6)
            val channels = dis.readUnsignedShort()
            val height = dis.readInt()
            val width = dis.readInt()
            val depth = dis.readUnsignedShort()
            dis.readUnsignedShort() // mode
            if (depth != 8) return emptyList()

            // Pula Color Mode Data e Image Resources
            dis.skipBytes(dis.readInt())
            dis.skipBytes(dis.readInt())

            // Layer and Mask Information
            val layerMaskLen = dis.readInt()
            if (layerMaskLen <= 0) return emptyList()
            val layerMaskEnd = dis.available() // não confiável; usamos leitura sequencial

            // Layer info
            val layerInfoLen = dis.readInt()
            if (layerInfoLen <= 0) return emptyList()
            var layerCount = dis.readShort().toInt()
            val compositeIsFirst = layerCount < 0
            if (layerCount < 0) layerCount = -layerCount

            val records = mutableListOf<LayerRecord>()
            repeat(layerCount) {
                val top = dis.readInt()
                val left = dis.readInt()
                val bottom = dis.readInt()
                val right = dis.readInt()
                val numChannels = dis.readUnsignedShort()
                val chans = mutableListOf<ChannelInfo>()
                repeat(numChannels) {
                    val id = dis.readShort().toInt()
                    val len = dis.readInt()
                    chans.add(ChannelInfo(id, len))
                }
                val blendSig = ByteArray(4); dis.readFully(blendSig)
                val blendKey = ByteArray(4); dis.readFully(blendKey)
                val opacity = dis.readUnsignedByte()
                dis.readUnsignedByte() // clipping
                val flags = dis.readUnsignedByte()
                dis.readUnsignedByte() // filler
                val extraLen = dis.readInt()
                // Lê extra data (layer name etc.) — pulamos por agora
                if (extraLen > 0) dis.skipBytes(extraLen)
                val blend = String(blendKey)
                records.add(LayerRecord(top, left, bottom, right, chans, blend, opacity, flags))
            }

            // Channel image data: para cada layer, para cada channel
            val layers = mutableListOf<PsdLayer>()
            for (rec in records) {
                val w = rec.right - rec.left
                val h = rec.bottom - rec.top
                if (w <= 0 || h <= 0) { layers.add(PsdLayer("", rec.top, rec.left, rec.bottom, rec.right, false, rec.opacity, null)); continue }
                // Lê os dados de cada channel deste layer
                val channelPixels = Array(rec.channels.size) { ByteArray(w * h) }
                for (ci in rec.channels.indices) {
                    val compression = dis.readUnsignedShort()
                    if (compression == 0) {
                        dis.readFully(channelPixels[ci])
                    } else if (compression == 1) {
                        for (y in 0 until h) {
                            val compressedLen = dis.readUnsignedShort()
                            val compressed = ByteArray(compressedLen)
                            dis.readFully(compressed)
                            val row = packbitsDecode(compressed, w)
                            System.arraycopy(row, 0, channelPixels[ci], y * w, w)
                        }
                    } else {
                        // ZIP não suportado; pula os dados
                        break
                    }
                }
                // Monta bitmap do layer (RGB + alpha se houver)
                val bmp = if (w > 0 && h > 0) Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) else null
                if (bmp != null) {
                    val px = IntArray(w * h)
                    fun ch(idx: Int): ByteArray = if (idx < channelPixels.size) channelPixels[idx] else ByteArray(w * h)
                    // Mapeia channel IDs: -1=transparência, 0=red,1=green,2=blue
                    val rCh = rec.channels.indexOfFirst { it.id == 0 }
                    val gCh = rec.channels.indexOfFirst { it.id == 1 }
                    val bCh = rec.channels.indexOfFirst { it.id == 2 }
                    val aCh = rec.channels.indexOfFirst { it.id == -1 }
                    for (i in 0 until w * h) {
                        val r = if (rCh >= 0) ch(rCh)[i].toInt() and 0xFF else 0
                        val g = if (gCh >= 0) ch(gCh)[i].toInt() and 0xFF else 0
                        val b = if (bCh >= 0) ch(bCh)[i].toInt() and 0xFF else 0
                        val a = if (aCh >= 0) ch(aCh)[i].toInt() and 0xFF else 0xFF
                        px[i] = Color.argb(a, r, g, b)
                    }
                    bmp.setPixels(px, 0, w, 0, 0, w, h)
                }
                // Nome do layer: lê do extra data? Por simplicidade, usa blend key + índice
                val visible = (rec.flags and 0x02) != 0 || rec.flags == 0 // bit 1 = visível (aprox)
                layers.add(PsdLayer("Layer", rec.top, rec.left, rec.bottom, rec.right, visible, rec.opacity, bmp))
            }
            return layers
        }
    }

    // Compoe as layers VISÍVEIS em um Bitmap do tamanho do documento.
    // Respeita posição (left/top), opa e visibilidade. Não modifica o arquivo.
    // A ordem dos records no PSD é do topo para a base; compomos de baixo para cima.
    fun composeLayers(layers: List<PsdLayer>, canvasWidth: Int, canvasHeight: Int): Bitmap {
        val result = Bitmap.createBitmap(canvasWidth, canvasHeight, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(result)
        // Kompoe de baixo para cima: invertemos a ordem dos records.
        for (layer in layers.asReversed()) {
            if (!layer.visible) continue
            val bmp = layer.bitmap ?: continue
            val paint = android.graphics.Paint().apply { this.alpha = layer.opacity.coerceIn(0, 255) }
            canvas.drawBitmap(bmp, layer.left.toFloat(), layer.top.toFloat(), paint)
        }
        return result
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
