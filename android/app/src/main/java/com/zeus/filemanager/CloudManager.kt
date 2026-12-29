package com.zeus.filemanager

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

// Cliente Cloud via WebDAV (funciona com Nextcloud, ownCloud, Synology,
// servidor próprio etc.). Usa OkHttp para métodos WebDAV (PROPFIND, MKCOL).
data class CloudEntry(val name: String, val isDirectory: Boolean, val size: Long)

class CloudManager(
    private val baseUrl: String,   // ex: https://servidor.com/dav/files/usuario/
    private val username: String,
    private val password: String
) {
    private val client = OkHttpClient()
    private val auth = okhttp3.Credentials.basic(username, password)

    private fun url(path: String): String {
        val base = baseUrl.trimEnd('/')
        val p = path.trimStart('/')
        return "$base/$p"
    }

    private fun request(method: String, path: String, body: okhttp3.RequestBody? = null): okhttp3.Response {
        val reqBuilder = Request.Builder()
            .url(url(path))
            .header("Authorization", auth)
            .method(method, body)
        return client.newCall(reqBuilder.build()).execute()
    }

    // Lista o conteúdo de um diretório WebDAV (PROPFIND Depth:1).
    fun list(remotePath: String = ""): List<CloudEntry> {
        val body = """
            <?xml version="1.0" encoding="utf-8"?>
            <d:propfind xmlns:d="DAV:">
              <d:prop>
                <d:displayname/>
                <d:getcontentlength/>
                <d:resourcetype/>
              </d:prop>
            </d:propfind>
        """.trimIndent().toRequestBody("application/xml".toMediaType())

        val req = Request.Builder()
            .url(url(remotePath))
            .header("Authorization", auth)
            .header("Depth", "1")
            .method("PROPFIND", body)
            .build()
        val resp = client.newCall(req).execute()
        resp.use {
            if (!it.isSuccessful) error("Falha ao listar (HTTP ${it.code})")
            val xml = it.body?.string() ?: return emptyList()
            return parsePropfind(xml, remotePath)
        }
    }

    private fun parsePropfind(xml: String, basePath: String): List<CloudEntry> {
        val entries = mutableListOf<CloudEntry>()
        // Parsing simples de responses WebDAV (multistatus)
        val responseRegex = Regex("<d:response>(.*?)</d:response>", RegexOption.DOT_MATCHES_ALL)
        for (match in responseRegex.findAll(xml)) {
            val block = match.groupValues[1]
            val hrefMatch = Regex("<d:href>(.*?)</d:href>").find(block)
            val href = hrefMatch?.groupValues?.get(1) ?: continue
            val name = href.trimEnd('/').substringAfterLast('/')
            if (name.isEmpty() || href.endsWith(basePath.trimEnd('/') + "/") && name == basePath.substringAfterLast('/')) continue
            val isDir = block.contains("<d:collection")
            val sizeMatch = Regex("<d:getcontentlength>(.*?)</d:getcontentlength>").find(block)
            val size = sizeMatch?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            entries.add(CloudEntry(name, isDir, size))
        }
        return entries
    }

    fun download(remotePath: String, localFile: File) {
        val resp = request("GET", remotePath)
        resp.use {
            if (!it.isSuccessful) error("Falha ao baixar (HTTP ${it.code})")
            it.body?.byteStream()?.use { input ->
                localFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
    }

    fun upload(localFile: File, remotePath: String) {
        val body = localFile.readBytes().toRequestBody("application/octet-stream".toMediaType())
        val resp = request("PUT", remotePath, body)
        resp.use {
            if (!it.isSuccessful) error("Falha ao enviar (HTTP ${it.code})")
        }
    }

    fun makeDir(remotePath: String) {
        val resp = request("MKCOL", remotePath)
        resp.use {
            if (!it.isSuccessful && it.code != 405) error("Falha ao criar diretório (HTTP ${it.code})")
        }
    }

    private fun error(msg: String): Nothing = throw Exception(msg)
}
