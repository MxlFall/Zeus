package com.zeus.filemanager

import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import java.io.File
import java.io.FileOutputStream

// Cliente SFTP usando JSch (SSH File Transfer Protocol).
// Suporta autenticação por senha ou chave privada.
class SftpClient(
    private val host: String,
    private val port: Int = 22,
    private val user: String,
    private val password: String? = null,
    private val privateKeyPath: String? = null,
    private val passphrase: String? = null
) {

    private var session: Session? = null
    private var channel: ChannelSftp? = null

    fun connect() {
        val jsch = JSch()
        if (privateKeyPath != null) {
            if (passphrase != null) jsch.addIdentity(privateKeyPath, passphrase)
            else jsch.addIdentity(privateKeyPath)
        }
        val sess = jsch.getSession(user, host, port)
        if (password != null) sess.setPassword(password)
        sess.setConfig("StrictHostKeyChecking", "no")
        sess.connect()
        session = sess
        val ch = sess.openChannel("sftp") as ChannelSftp
        ch.connect()
        channel = ch
    }

    fun disconnect() {
        channel?.disconnect()
        session?.disconnect()
        channel = null
        session = null
    }

    private fun ch(): ChannelSftp = channel ?: error("SFTP não conectado. Chame connect() primeiro.")

    fun listFiles(path: String = "."): List<String> {
        return try {
            ch().ls(path).map { entry ->
                entry.javaClass.getMethod("getFilename").invoke(entry) as String
            }
        } catch (e: SftpException) {
            error("Falha ao listar $path: ${e.message}")
        }
    }

    fun download(remotePath: String, localFile: File) {
        try {
            ch().get(remotePath, FileOutputStream(localFile))
        } catch (e: SftpException) {
            error("Falha ao baixar $remotePath: ${e.message}")
        }
    }

    fun upload(localFile: File, remotePath: String) {
        try {
            ch().put(localFile.absolutePath, remotePath)
        } catch (e: SftpException) {
            error("Falha ao enviar $remotePath: ${e.message}")
        }
    }

    fun makeDir(path: String) {
        try {
            ch().mkdir(path)
        } catch (e: SftpException) {
            error("Falha ao criar diretório $path: ${e.message}")
        }
    }

    fun delete(path: String) {
        try {
            ch().rm(path)
        } catch (e: SftpException) {
            error("Falha ao excluir $path: ${e.message}")
        }
    }

    fun rename(oldPath: String, newPath: String) {
        try {
            ch().rename(oldPath, newPath)
        } catch (e: SftpException) {
            error("Falha ao renomear $oldPath: ${e.message}")
        }
    }

    private fun error(msg: String): Nothing = throw Exception(msg)
}
