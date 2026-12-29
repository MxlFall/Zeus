package com.zeus.filemanager

import java.io.File

// Helper para operações com acesso root (requer que o dispositivo esteja root e
// que um binário 'su' esteja disponível no PATH ou em /system/bin).
// Não inclui uma biblioteca de root; usa 'su' via ProcessBuilder.
object RootHelper {

    fun isRootAvailable(): Boolean {
        return try {
            val su = File("/system/bin/su")
            su.exists() || runCmd("which su").isNotEmpty()
        } catch (e: Exception) { false }
    }

    // Executa um comando como root e retorna a saída.
    fun runRoot(cmd: String): String {
        val process = ProcessBuilder("su", "-c", cmd).start()
        val output = process.inputStream.bufferedReader().readText()
        val error = process.errorStream.bufferedReader().readText()
        val code = process.waitFor()
        if (code != 0) error("Root command falhou ($code): $error")
        return output
    }

    // Lista arquivos de um diretório como root.
    fun listRoot(dir: String): List<String> {
        return runRoot("ls -1 '$dir'").lines().filter { it.isNotBlank() }
    }

    // Copia um arquivo como root.
    fun copyRoot(src: String, dest: String) {
        runRoot("cp '$src' '$dest'")
    }

    private fun runCmd(cmd: String): String {
        return try {
            ProcessBuilder("/system/bin/sh", "-c", cmd).start()
                .inputStream.bufferedReader().readText().trim()
        } catch (e: Exception) { "" }
    }
}
