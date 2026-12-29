package com.zeus.filemanager

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Parsers de modelos 3D: OBJ, STL, PLY.
 * Extraem vertices e faces para renderizacao.
 */
object Model3DParser {

    data class Mesh(
        val vertices: FloatArray,      // XYZ por vertex
        val normals: FloatArray?,      // XYZ por vertex (opcional)
        val faces: IntArray,           // indices de vertices (3 por face)
        val vertexCount: Int,
        val faceCount: Int
    )

    // ============ OBJ ============

    fun parseObj(file: File): Mesh? {
        return try {
            val vertices = mutableListOf<Float>()
            val normals = mutableListOf<Float>()
            val faces = mutableListOf<Int>()
            var normalIndex = 0

            file.forEachLine { line ->
                val trimmed = line.trim()
                when {
                    trimmed.startsWith("v ") -> {
                        val parts = trimmed.split(Regex("\\s+"))
                        if (parts.size >= 4) {
                            vertices.add(parts[1].toFloat())
                            vertices.add(parts[2].toFloat())
                            vertices.add(parts[3].toFloat())
                        }
                    }
                    trimmed.startsWith("vn ") -> {
                        val parts = trimmed.split(Regex("\\s+"))
                        if (parts.size >= 4) {
                            normals.add(parts[1].toFloat())
                            normals.add(parts[2].toFloat())
                            normals.add(parts[3].toFloat())
                        }
                    }
                    trimmed.startsWith("f ") -> {
                        val parts = trimmed.split(Regex("\\s+"))
                        // Face pode ter 3+ vertices; triangulamos em leque
                        val indices = parts.drop(1).mapNotNull { token ->
                            // token pode ser "v", "v/vt", "v//vn", "v/vt/vn"
                            val vIndex = token.split("/")[0].toIntOrNull() ?: return@mapNotNull null
                            // OBJ usa 1-based index; convertemos para 0-based
                            if (vIndex > 0) vIndex - 1 else vertices.size / 3 + vIndex
                        }
                        for (i in 1 until indices.size - 1) {
                            faces.add(indices[0])
                            faces.add(indices[i])
                            faces.add(indices[i + 1])
                        }
                    }
                }
            }

            if (vertices.isEmpty() || faces.isEmpty()) return null
            Mesh(
                vertices = vertices.toFloatArray(),
                normals = if (normals.isEmpty()) null else normals.toFloatArray(),
                faces = faces.toIntArray(),
                vertexCount = vertices.size / 3,
                faceCount = faces.size / 3
            )
        } catch (e: Exception) {
            null
        }
    }

    // ============ STL ============

    fun parseStl(file: File): Mesh? {
        val bytes = file.readBytes()
        if (bytes.size < 84) return null

        // Detecta ASCII vs binário: binário tem 80 bytes header + 4 bytes count + 50*count bytes
        val isBinary = run {
            if (bytes.size < 84) return@run false
            val count = ByteBuffer.wrap(bytes, 80, 4).order(ByteOrder.LITTLE_ENDIAN).int
            84 + count * 50 == bytes.size
        }

        return if (isBinary) parseStlBinary(bytes) else parseStlAscii(String(bytes, Charsets.US_ASCII))
    }

    private fun parseStlBinary(bytes: ByteArray): Mesh? {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(80)
        val triangleCount = buffer.int
        if (triangleCount <= 0 || triangleCount > 10_000_000) return null

        val vertices = FloatArray(triangleCount * 9) // 3 vertices * 3 coords
        val faces = IntArray(triangleCount * 3)

        for (i in 0 until triangleCount) {
            buffer.position(84 + i * 50 + 12) // pular normal (12 bytes)
            for (v in 0 until 3) {
                vertices[i * 9 + v * 3] = buffer.float
                vertices[i * 9 + v * 3 + 1] = buffer.float
                vertices[i * 9 + v * 3 + 2] = buffer.float
            }
            buffer.getShort() // attribute byte count
            faces[i * 3] = i * 3
            faces[i * 3 + 1] = i * 3 + 1
            faces[i * 3 + 2] = i * 3 + 2
        }

        return Mesh(
            vertices = vertices,
            normals = null,
            faces = faces,
            vertexCount = triangleCount * 3,
            faceCount = triangleCount
        )
    }

    private fun parseStlAscii(content: String): Mesh? {
        val vertices = mutableListOf<Float>()
        val faces = mutableListOf<Int>()
        var vertexCount = 0

        content.lines().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("vertex ")) {
                val parts = trimmed.split(Regex("\\s+"))
                if (parts.size >= 4) {
                    vertices.add(parts[1].toFloat())
                    vertices.add(parts[2].toFloat())
                    vertices.add(parts[3].toFloat())
                    if (vertexCount % 3 == 2) {
                        faces.add(vertexCount - 2)
                        faces.add(vertexCount - 1)
                        faces.add(vertexCount)
                    }
                    vertexCount++
                }
            }
        }

        if (vertices.isEmpty() || faces.isEmpty()) return null
        return Mesh(
            vertices = vertices.toFloatArray(),
            normals = null,
            faces = faces.toIntArray(),
            vertexCount = vertexCount,
            faceCount = faces.size / 3
        )
    }

    // ============ PLY ============

    fun parsePly(file: File): Mesh? {
        return try {
            val bytes = file.readBytes()
            val headerEnd = findPlyHeaderEnd(bytes) ?: return null
            val header = String(bytes, 0, headerEnd, Charsets.US_ASCII)

            val isBinary = header.contains("format binary")
            val vertexCount = Regex("element vertex (\\d+)").find(header)?.groupValues?.get(1)?.toInt() ?: return null
            val faceCount = Regex("element face (\\d+)").find(header)?.groupValues?.get(1)?.toInt() ?: 0

            if (!isBinary) {
                parsePlyAscii(String(bytes, headerEnd, bytes.size - headerEnd, Charsets.US_ASCII), vertexCount, faceCount)
            } else {
                parsePlyBinary(bytes, headerEnd, header, vertexCount, faceCount)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun findPlyHeaderEnd(bytes: ByteArray): Int? {
        for (i in 0..bytes.size - 7) {
            if (bytes[i] == 'e'.code.toByte() && bytes[i + 1] == 'n'.code.toByte() &&
                bytes[i + 2] == 'd'.code.toByte() && bytes[i + 3] == 'h'.code.toByte() &&
                bytes[i + 4] == 'e'.code.toByte() && bytes[i + 5] == 'r'.code.toByte()) {
                // Encontra o próximo \n
                for (j in i..minOf(i + 20, bytes.size - 1)) {
                    if (bytes[j] == '\n'.code.toByte()) return j + 1
                }
            }
        }
        return null
    }

    private fun parsePlyAscii(content: String, vertexCount: Int, faceCount: Int): Mesh? {
        val lines = content.lines().filter { it.isNotBlank() }
        if (lines.size < vertexCount) return null

        val vertices = FloatArray(vertexCount * 3)
        for (i in 0 until vertexCount) {
            val parts = lines[i].trim().split(Regex("\\s+"))
            if (parts.size >= 3) {
                vertices[i * 3] = parts[0].toFloat()
                vertices[i * 3 + 1] = parts[1].toFloat()
                vertices[i * 3 + 2] = parts[2].toFloat()
            }
        }

        val faces = mutableListOf<Int>()
        for (i in vertexCount until minOf(vertexCount + faceCount, lines.size)) {
            val parts = lines[i].trim().split(Regex("\\s+"))
            if (parts.isNotEmpty()) {
                val n = parts[0].toInt()
                for (j in 1..n) {
                    if (j < parts.size) faces.add(parts[j].toInt())
                }
                // Triangula em leque se n > 3
                for (j in 2 until n) {
                    faces.add(faces[faces.size - n])
                    faces.add(faces[faces.size - 1])
                    faces.add(faces[faces.size - n + j - 1])
                }
            }
        }

        if (vertices.isEmpty() || faces.isEmpty()) return null
        return Mesh(
            vertices = vertices,
            normals = null,
            faces = faces.toIntArray(),
            vertexCount = vertexCount,
            faceCount = faces.size / 3
        )
    }

    private fun parsePlyBinary(bytes: ByteArray, headerEnd: Int, header: String, vertexCount: Int, faceCount: Int): Mesh? {
        // PLY binário é complexo (varia conforme properties). Implementação básica para float x,y,z.
        val isLittleEndian = header.contains("binary_little_endian")
        val order = if (isLittleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
        val buffer = ByteBuffer.wrap(bytes, headerEnd, bytes.size - headerEnd).order(order)

        val vertices = FloatArray(vertexCount * 3)
        for (i in 0 until vertexCount) {
            vertices[i * 3] = buffer.float
            vertices[i * 3 + 1] = buffer.float
            vertices[i * 3 + 2] = buffer.float
            // Pula outras properties se houver (normal, cor, etc) - simplificado
        }

        // Faces: lê count e indices (assumindo uchar count + int indices)
        val faces = mutableListOf<Int>()
        repeat(faceCount) {
            if (!buffer.hasRemaining()) return@repeat
            val n = buffer.get().toInt() and 0xFF
            val indices = IntArray(n)
            repeat(n) { indices[it] = buffer.int }
            for (j in 1 until n - 1) {
                faces.add(indices[0]); faces.add(indices[j]); faces.add(indices[j + 1])
            }
        }

        if (vertices.isEmpty() || faces.isEmpty()) return null
        return Mesh(
            vertices = vertices,
            normals = null,
            faces = faces.toIntArray(),
            vertexCount = vertexCount,
            faceCount = faces.size / 3
        )
    }

    // ============ Dispatch ============

    fun parse(file: File): Mesh? {
        val ext = file.extension.lowercase()
        return when (ext) {
            "obj" -> parseObj(file)
            "stl" -> parseStl(file)
            "ply" -> parsePly(file)
            else -> null
        }
    }

    fun isSupported(file: File): Boolean {
        return file.extension.lowercase() in setOf("obj", "stl", "ply", "glb", "gltf", "fbx")
    }
}
