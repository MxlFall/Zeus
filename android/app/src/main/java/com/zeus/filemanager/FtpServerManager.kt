package com.zeus.filemanager

import android.content.Context
import org.apache.ftpserver.FtpServer
import org.apache.ftpserver.FtpServerFactory
import org.apache.ftpserver.listener.ListenerFactory
import org.apache.ftpserver.usermanager.PropertiesUserManagerFactory
import org.apache.ftpserver.usermanager.impl.BaseUser
import org.apache.ftpserver.ftplet.Authority
import org.apache.ftpserver.usermanager.impl.WritePermission
import java.io.File

// Servidor FTP embedded (RS FTP Server) usando Apache FtpServer.
// Compartilha um diretório do dispositivo via FTP na rede local.
// REQUER: dependency Apache FtpServer e permissões de rede (INTERNET).
class FtpServerManager {

    private var server: FtpServer? = null
    var isRunning: Boolean = false
        private set
    var port: Int = 2121
        private set
    var errorMessage: String? = null
        private set

    // Inicia o servidor FTP com um usuário e diretório root.
    fun start(rootDir: File, username: String = "zeus", password: String = "zeus", port: Int = 2121) {
        stop()
        try {
            rootDir.mkdirs()
            val userManagerFactory = PropertiesUserManagerFactory()
            val userManager = userManagerFactory.createUserManager()

            val user = BaseUser()
            user.name = username
            user.password = password
            user.homeDirectory = rootDir.absolutePath
            user.authorities = listOf<Authority>(WritePermission()) // leitura/escrita/exclusão
            user.maxLoginAttempts = 0
            userManager.save(user)

            val listenerFactory = ListenerFactory()
            listenerFactory.port = port
            val serverFactory = FtpServerFactory()
            serverFactory.userManager = userManager
            serverFactory.addListener("default", listenerFactory.createListener())

            server = serverFactory.createServer()
            server.start()
            this.port = port
            isRunning = true
            errorMessage = null
        } catch (e: Exception) {
            isRunning = false
            errorMessage = e.message
        }
    }

    fun stop() {
        try { server?.stop() } catch (e: Exception) {}
        server = null
        isRunning = false
    }
}
