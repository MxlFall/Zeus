package com.zeus.filemanager

import android.content.Context
import java.io.File
import java.net.ServerSocket
import java.net.Socket

// File Transfer Station: servidor HTTP simples (ServerSocket, sem dependencies)
// que compartilha arquivos de um diretório via rede local.
// Endpoints:
//   GET /                  -> lista de arquivos (HTML)
//   GET /file?name=X       ->.download do arquivo X
class FileTransferServer(private val context: Context) {

    private var serverSocket: ServerSocket? = null
    private var running = false
    private var thread: Thread? = null

    var port: Int = 8080
        private set
    var isRunning: Boolean = false
        private set
    var errorMessage: String? = null
        private set

    fun start(rootDir: File, port: Int = 8080) {
        stop()
        try {
            rootDir.mkdirs()
            serverSocket = ServerSocket(port)
            this.port = port
            running = true
            isRunning = true
            errorMessage = null
            thread = Thread {
                while (running) {
                    try {
                        val socket = serverSocket?.accept() ?: break
                        handleClient(socket, rootDir)
                    } catch (e: Exception) {
                        if (running) errorMessage = e.message
                    }
                }
            }.apply { isDaemon = true; start() }
        } catch (e: Exception) {
            isRunning = false
            errorMessage = e.message
        }
    }

    private fun handleClient(socket: Socket, rootDir: File) {
        socket.use { s ->
            val reader = s.getInputStream().bufferedReader()
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0) ?: return
            val path = parts.getOrNull(1) ?: return

            if (method == "GET" && path == "/") {
                val listing = buildListing(rootDir)
                respond(s, 200, "text/html", listing)
            } else if (method == "GET" && path.startsWith("/file")) {
                val name = path.substringAfter("name=", "")
                val file = File(rootDir, name).takeIf { it.exists() && it.isFile }
                if (file != null) respondFile(s, file) else respond(s, 404, "text/plain", "Not found")
            } else {
                respond(s, 404, "text/plain", "Not found")
            }
        }
    }

    private fun buildListing(rootDir: File): String {
        val files: Array<File> = rootDir.listFiles()?.sortedBy { it.name }?.toTypedArray() ?: emptyArray()
        val items = files.joinToString("") { f ->
            if (f.isDirectory) "<li>📁 ${f.name}/</li>"
            else "<li>📄 <a href='/file?name=${f.name}'>${f.name}</a> (${f.length()} bytes)</li>"
        }
        return "<!DOCTYPE html><html><head><meta charset='utf-8'><title>Zeus Transfer</title></head>" +
            "<body><h1>Zeus — File Transfer</h1><ul>$items</ul></body></html>"
    }

    private fun respondFile(socket: Socket, file: File) {
        val out = socket.getOutputStream()
        out.write("HTTP/1.1 200 OK\r\n".toByteArray())
        out.write("Content-Length: ${file.length()}\r\n".toByteArray())
        out.write("Content-Type: application/octet-stream\r\n\r\n".toByteArray())
        out.flush()
        file.inputStream().use { it.copyTo(out) }
        out.flush()
    }

    private fun respond(socket: Socket, code: Int, contentType: String, body: String) {
        val out = socket.getOutputStream()
        val bytes = body.toByteArray()
        out.write("HTTP/1.1 $code OK\r\n".toByteArray())
        out.write("Content-Type: $contentType; charset=utf-8\r\n".toByteArray())
        out.write("Content-Length: ${bytes.size}\r\n\r\n".toByteArray())
        out.write(bytes)
        out.flush()
    }

    fun stop() {
        running = false
        isRunning = false
        try { serverSocket?.close() } catch (e: Exception) { }
        serverSocket = null
        thread?.interrupt()
        thread = null
    }
}
