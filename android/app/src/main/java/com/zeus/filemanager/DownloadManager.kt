package com.zeus.filemanager

import android.content.Context

// Gerenciador de downloads: registra arquivos baixados/compartilhados e
// permite listá-los para gerenciamento futuro.
class DownloadManager(private val context: Context) {

    data class DownloadEntry(val name: String, val path: String, val timestamp: Long)

    private fun prefs() = context.getSharedPreferences("zeus_downloads", Context.MODE_PRIVATE)

    fun recordDownload(name: String, path: String) {
        val json = prefs().getString("entries", "") ?: ""
        val entries = parse(json).toMutableList()
        entries.removeAll { it.path == path }
        entries.add(0, DownloadEntry(name, path, System.currentTimeMillis()))
        prefs().edit().putString("entries", encode(entries.take(100))).apply()
    }

    fun getDownloads(): List<DownloadEntry> = parse(prefs().getString("entries", "") ?: "")

    fun clearDownloads() { prefs().edit().remove("entries").apply() }

    // Serialização simples (name|path|timestamp;...)
    private fun encode(entries: List<DownloadEntry>): String =
        entries.joinToString(";") { "${it.name}|${it.path}|${it.timestamp}" }

    private fun parse(raw: String): List<DownloadEntry> {
        if (raw.isBlank()) return emptyList()
        return raw.split(";").mapNotNull { item ->
            val parts = item.split("|")
            if (parts.size == 3) DownloadEntry(parts[0], parts[1], parts[2].toLongOrNull() ?: 0)
            else null
        }
    }
}
