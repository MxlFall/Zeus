package com.zeus.filemanager

import java.io.File
import java.util.concurrent.TimeUnit

// Helper para operações com acesso root (requer dispositivo root e binário 'su').
// ESTRITAMENTE OPCIONAL E ISOLADO:
//  - A verificação de root NUNCA bloqueia o app (executa com timeout).
//  - Operações root executam em thread separada e NUNCA lançam exceção para o
//    chamador — retornam um resultado com erro, preservando o app principal.
//  - Se root não estiver disponível, o app continua funcionando normalmente.
object RootHelper {

    data class RootResult(val success: Boolean, val output: String, val error: String? = null)

    // Verificação de root com timeout (não bloqueia).
    fun isRootAvailable(timeoutMs: Long = 1500): Boolean {
        return try {
            val su = File("/system/bin/su")
            if (su.exists()) return true
            // Tenta 'which su' com timeout
            val process = ProcessBuilder("/system/bin/sh", "-c", "which su").start()
            val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
            if (!finished) { process.destroy(); return false }
            process.inputStream.bufferedReader().readText().trim().isNotEmpty()
        } catch (e: Exception) { false }
    }

    // Executa um comando como root em thread separada. NUNCA lança exceção.
    // Retorna RootResult com sucesso/erro. Use em thread de background.
    fun runRootAsync(cmd: String, onResult: (RootResult) -> Unit) {
        Thread {
            val result = try {
                val process = ProcessBuilder("su", "-c", cmd).start()
                val output = process.inputStream.bufferedReader().readText()
                val error = process.errorStream.bufferedReader().readText()
                val code = process.waitFor()
                if (code == 0) RootResult(true, output)
                else RootResult(false, output, error.ifEmpty { "Exit code $code" })
            } catch (e: Exception) {
                RootResult(false, "", e.message)
            }
            onResult(result)
        }.start()
    }

    // Lista arquivos de um diretório como root (assíncrono, não bloqueia).
    fun listRootAsync(dir: String, onResult: (RootResult) -> Unit) {
        runRootAsync("ls -1 '$dir'", onResult)
    }

    // Copia um arquivo como root (assíncrono, não bloqueia).
    fun copyRootAsync(src: String, dest: String, onResult: (RootResult) -> Unit) {
        runRootAsync("cp '$src' '$dest'", onResult)
    }
}
