package com.zeus.filemanager

import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPFile
import java.io.File
import java.io.FileOutputStream

// Cliente FTP/SFTP básico usando Apache Commons Net.
// Suporta FTP e FTPS (explícito). SFTP requer biblioteca adicional (JSch).
class FtpClient(
    private val host: String,
    private val port: Int = 21,
    private val user: String = "anonymous",
    private val password: String = "",
    private val useFtps: Boolean = false
) {

    private val client = if (useFtps) {
        org.apache.commons.net.ftp.FTPSClient().apply {
            // FTPS explícito (AUTH TLS)
        }
    } else FTPClient()

    fun connect() {
        client.connect(host, port)
        if (!client.login(user, password)) {
            val msg = client.replyString
            client.disconnect()
            error("Falha no login FTP: $msg")
        }
        client.enterLocalPassiveMode()
    }

    fun disconnect() {
        if (client.isConnected) client.disconnect()
    }

    fun listFiles(path: String = "/"): List<FTPFile> {
        return client.listFiles(path).toList()
    }

    fun download(remotePath: String, localFile: File) {
        FileOutputStream(localFile).use { output ->
            if (!client.retrieveFile(remotePath, output)) {
                error("Falha ao baixar $remotePath: ${client.replyString}")
            }
        }
    }

    fun upload(localFile: File, remotePath: String) {
        localFile.inputStream().use { input ->
            if (!client.storeFile(remotePath, input)) {
                error("Falha ao enviar $remotePath: ${client.replyString}")
            }
        }
    }

    fun makeDir(path: String) {
        if (!client.makeDirectory(path)) error("Falha ao criar diretório $path")
    }

    fun deleteFile(path: String) {
        if (!client.deleteFile(path)) error("Falha ao excluir $path")
    }

    companion object {
        fun error(msg: String): Nothing = throw Exception(msg)
    }
}
