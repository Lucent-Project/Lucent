package com.lucent.app.data

import com.lucent.app.network.SharedHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.buffer

object CloudPasswordCodec {

    private val LOCAL_PREFIXES = listOf("k1:", "p1:", "v1:", "d1:")

    fun encodeLocal(password: String): String =
        if (password.isEmpty()) "" else LocalSecrets.encrypt(password)

    fun decodeLocal(stored: String): String {
        if (stored.isEmpty()) return ""
        if (LOCAL_PREFIXES.any { stored.startsWith(it) }) {
            return runCatching { LocalSecrets.decrypt(stored) }.getOrDefault("")
        }
        return runCatching { CryptoUtil.decrypt(stored) }.getOrDefault("")
    }

    fun encodeForBackup(stored: String): String {
        val plain = decodeLocal(stored)
        if (plain.isEmpty()) return ""
        return "p1:" + CryptoUtil.encrypt(plain)
    }

    fun decodeFromBackup(value: String): String {
        val plain = decodeLocal(value)
        return encodeLocal(plain)
    }
}

object CloudSync {

    val PRESETS: List<Pair<String, String>> = listOf(
        "Nutstore" to "https://dav.jianguoyun.com/dav/",
        "Nextcloud" to "https://cloud.example.com/remote.php/dav/files/",
        "Koofr" to "https://app.koofr.eu/dav/",
        "Custom" to ""
    )

    data class Config(
        val url: String,
        val user: String,
        val password: String,
        val folder: String
    )

    private val client by lazy {
        SharedHttp.client(connectSeconds = 15L, readSeconds = 120L, writeSeconds = 120L)
    }

    private val octetStream = "application/octet-stream".toMediaType()

    private class FileRequestBody(private val path: Path, private val type: MediaType) : RequestBody() {
        override fun contentType(): MediaType = type
        override fun contentLength(): Long = FileSystem.SYSTEM.metadataOrNull(path)?.size ?: -1L
        override fun writeTo(sink: BufferedSink) {
            FileSystem.SYSTEM.source(path).use { source -> sink.writeAll(source) }
        }
    }

    fun folderUrl(config: Config, extra: String = ""): String {
        var base = config.url.trim()
        if (base.isBlank()) return ""
        if (!base.endsWith("/")) base += "/"
        val folder = config.folder.trim().trim('/')
        val path = if (folder.isEmpty()) "" else folder + "/"
        return base + path + extra
    }

    private fun request(config: Config, url: String, method: String): Request.Builder =
        Request.Builder()
            .url(url)
            .method(method, null)
            .header("Authorization", Credentials.basic(config.user, config.password))

    suspend fun test(config: Config): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = folderUrl(config)
            require(url.isNotBlank()) { "empty URL" }
            val req = request(config, url, "PROPFIND")
                .header("Depth", "0")
                .build()
            client.newCall(req).execute().use { resp ->
                when {
                    resp.code == 207 || resp.code == 200 -> "Connected — ${url}"
                    resp.code == 401 -> throw IOException("Authentication failed (401). Use the account's app password, not the login password.")
                    resp.code == 404 -> "Connected, but the folder is missing — it will be created on first backup."
                    else -> throw IOException("Server answered HTTP ${resp.code}")
                }
            }
        }
    }

    suspend fun ensureFolder(config: Config): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val url = folderUrl(config)
            require(url.isNotBlank()) { "empty URL" }
            val req = request(config, url, "MKCOL").build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 405 || resp.code == 201 || resp.code == 200 || resp.code == 301 || resp.code == 302) return@use
                if (resp.code == 401) throw IOException("Authentication failed (401)")
                if (resp.code in 400..499) throw IOException("Server refused to create the folder (HTTP ${resp.code})")
            }
        }
    }

    suspend fun upload(config: Config, name: String, bytes: ByteArray): Result<Unit> =
        put(config, name, bytes.toRequestBody(octetStream))

    suspend fun uploadFile(config: Config, name: String, file: Path): Result<Unit> =
        put(config, name, FileRequestBody(file, octetStream))

    private suspend fun put(config: Config, name: String, body: RequestBody): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureFolder(config).getOrThrow()
            val req = request(config, folderUrl(config, name), "PUT")
                .put(body)
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 401) throw IOException("Authentication failed (401)")
                if (resp.code !in 200..299) throw IOException("Upload failed (HTTP ${resp.code})")
            }
        }
    }

    suspend fun list(config: Config, keepExtension: String = ".lcb"): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = request(config, folderUrl(config), "PROPFIND")
                .header("Depth", "1")
                .build()
            val body = client.newCall(req).execute().use { resp ->
                if (resp.code == 401) throw IOException("Authentication failed (401)")
                if (resp.code !in 200..299) throw IOException("List failed (HTTP ${resp.code})")
                resp.body?.string() ?: ""
            }
            regexHrefs(body)
                .map { href -> href.trimEnd('/').substringAfterLast('/') }
                .filter { it.isNotBlank() && it.endsWith(keepExtension) }
                .distinct()
        }
    }

    suspend fun download(config: Config, name: String): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val req = request(config, folderUrl(config, name), "GET").build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 401) throw IOException("Authentication failed (401)")
                if (resp.code !in 200..299) throw IOException("Download failed (HTTP ${resp.code})")
                resp.body?.bytes() ?: throw IOException("Empty response")
            }
        }
    }

    suspend fun downloadToPath(config: Config, name: String, target: Path): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val req = request(config, folderUrl(config, name), "GET").build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 401) throw IOException("Authentication failed (401)")
                if (resp.code !in 200..299) throw IOException("Download failed (HTTP ${resp.code})")
                val body = resp.body ?: throw IOException("Empty response")
                target.parent?.let { FileSystem.SYSTEM.createDirectories(it) }
                FileSystem.SYSTEM.sink(target).buffer().use { sink -> sink.writeAll(body.source()) }
            }
        }
    }

    private val hrefRegex = Regex("<(?:D:|d:)?href[^>]*>([^<]+)</(?:D:|d:)?href>")

    private fun regexHrefs(body: String): List<String> = hrefRegex.findAll(body).map { it.groupValues[1] }.toList()
}
