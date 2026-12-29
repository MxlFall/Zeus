package com.zeus.filemanager

import android.graphics.Bitmap
import android.graphics.Color
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Leitor de arquivos .tga (Truevision TGA).
 * Suporta formatos: uncompressed true-color, RLE true-color, grayscale.
 */
object TgaReader {

    data class TgaInfo(
        val width: Int,
        val height: Int,
        val bitsPerPixel: Int,
        val imageType: Int,
        val hasAlpha: Boolean
    )

    fun readInfo(file: File): TgaInfo? {
        return try {
            val bytes = file.readBytes()
            if (bytes.size < 18) return null

            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

            val idLength = buffer.get().toInt() and 0xFF
            val colorMapType = buffer.get().toInt() and 0xFF
            val imageType = buffer.get().toInt() and 0xFF

            // Color map spec (5 bytes)
            buffer.get Short@ // first index
            buffer.getShort()
            buffer.get() // length
            buffer.get() // size

            // Image spec
            val xOrigin = buffer.getShort()
            val yOrigin = buffer.getShort()
            val width = buffer.getShort().toInt() and 0xFFFF
            val height = buffer.getShort().toInt() and 0xFFFF
            val bitsPerPixel = buffer.get().toInt() and 0xFF
            val descriptor = buffer.get().toInt() and 0xFF

            if (width <= 0 || height <= 0) return null

            TgaInfo(
                width = width,
                height = height,
                bitsPerPixel = bitsPerPixel,
                imageType = imageType,
                hasAlpha = (descriptor and 0x0F) > 0
            )
        } catch (e: Exception) {
            null
        }
    }

    fun loadBitmap(file: File): Bitmap? {
        val info = readInfo(file) ?: return null
        return try {
            val bytes = file.readBytes()
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

            // Skip header (18 bytes) + ID field
            val idLength = bytes[0].toInt() and 0xFF
            buffer.position(18 + idLength)

            val width = info.width
            val height = info.height
            val bpp = info.bitsPerPixel
            val pixelCount = width * height

            val pixels = IntArray(pixelCount)

            when (info.imageType) {
                2 -> { // Uncompressed true-color
                    readUncompressedTrueColor(buffer, pixels, width, height, bpp)
                }
                10 -> { // RLE true-color
                    readRleTrueColor(buffer, pixels, width, height, bpp)
                }
                3 -> { // Uncompressed grayscale
                    readUncompressedGrayscale(buffer, pixels, width, height, bpp)
                }
                11 -> { // RLE grayscale
                    readRleGrayscale(buffer, pixels, width, height, bpp)
                }
                else -> return null
            }

            Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        } catch (e: Exception) {
            null
        }
    }

    private fun readUncompressedTrueColor(
        buffer: ByteBuffer,
        pixels: IntArray,
        width: Int,
        height: Int,
        bpp: Int
    ) {
        val bytesPerPixel = bpp / 8
        for (i in pixels.indices) {
            val b = buffer.get().toInt() and 0xFF
            val g = buffer.get().toInt() and 0xFF
            val r = buffer.get().toInt() and 0xFF
            val a = if (bytesPerPixel == 4) buffer.get().toInt() and 0xFF else 0xFF
            pixels[i] = Color.argb(a, r, g, b)
        }
    }

    private fun readRleTrueColor(
        buffer: ByteBuffer,
        pixels: IntArray,
        width: Int,
        height: Int,
        bpp: Int
    ) {
        val bytesPerPixel = bpp / 8
        var pos = 0
        val total = width * height

        while (pos < total && buffer.hasRemaining()) {
            val packetHeader = buffer.get().toInt() and 0xFF
            val count = (packetHeader and 0x7F) + 1
            val isRle = (packetHeader and 0x80) != 0

            if (isRle) {
                // RLE packet: read one pixel, repeat count times
                val b = buffer.get().toInt() and 0xFF
                val g = buffer.get().toInt() and 0xFF
                val r = buffer.get().toInt() and 0xFF
                val a = if (bytesPerPixel == 4) buffer.get().toInt() and 0xFF else 0xFF
                val color = Color.argb(a, r, g, b)
                for (j in 0 until count) {
                    if (pos < total) pixels[pos++] = color
                }
            } else {
                // Raw packet: read count pixels
                for (j in 0 until count) {
                    if (pos < total && buffer.hasRemaining()) {
                        val b = buffer.get().toInt() and 0xFF
                        val g = buffer.get().toInt() and 0xFF
                        val r = buffer.get().toInt() and 0xFF
                        val a = if (bytesPerPixel == 4) buffer.get().toInt() and 0xFF else 0xFF
                        pixels[pos++] = Color.argb(a, r, g, b)
                    }
                }
            }
        }
    }

    private fun readUncompressedGrayscale(
        buffer: ByteBuffer,
        pixels: IntArray,
        width: Int,
        height: Int,
        bpp: Int
    ) {
        for (i in pixels.indices) {
            val gray = buffer.get().toInt() and 0xFF
            pixels[i] = Color.rgb(gray, gray, gray)
        }
    }

    private fun readRleGrayscale(
        buffer: ByteBuffer,
        pixels: IntArray,
        width: Int,
        height: Int,
        bpp: Int
    ) {
        var pos = 0
        val total = width * height

        while (pos < total && buffer.hasRemaining()) {
            val packetHeader = buffer.get().toInt() and 0xFF
            val count = (packetHeader and 0x7F) + 1
            val isRle = (packetHeader and 0x80) != 0

            if (isRle) {
                val gray = buffer.get().toInt() and 0xFF
                val color = Color.rgb(gray, gray, gray)
                for (j in 0 until count) {
                    if (pos < total) pixels[pos++] = color
                }
            } else {
                for (j in 0 until count) {
                    if (pos < total && buffer.hasRemaining()) {
                        val gray = buffer.get().toInt() and 0xFF
                        pixels[pos++] = Color.rgb(gray, gray, gray)
                    }
                }
            }
        }
    }

    fun isTgaFile(file: File): Boolean {
        return try {
            val info = readInfo(file)
            info != null && info.imageType in listOf(2, 3, 10, 11)
        } catch (e: Exception) {
            false
        }
    }
}
