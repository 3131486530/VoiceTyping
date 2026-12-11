package com.voicetyping.app.data.sync

import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class WebDavException(
    val statusCode: Int,
    message: String,
) : IOException(message)

/**
 * 极简 WebDAV 客户端，只用 HttpURLConnection，不引入第三方网络库。
 *
 * 支持 PROPFIND / MKCOL / PUT / GET / DELETE，Basic 认证，路径按段做百分号编码。
 */
class WebDavClient(private val config: CloudSyncConfig) {

    private val baseUrl: String = config.serverUrl.trim().trimEnd('/')

    private val rootSegments: List<String> =
        config.remoteRoot.split('/').map { it.trim() }.filter { it.isNotEmpty() }

    private val rootPath: String
        get() = if (rootSegments.isEmpty()) "/" else "/" + rootSegments.joinToString("/")

    /** 拼接远端绝对路径（未编码）。 */
    fun pathOf(key: String): String {
        val trimmed = key.trim('/')
        return if (trimmed.isEmpty()) rootPath else "$rootPath/$trimmed"
    }

    private fun urlOf(path: String): String {
        val encoded = path.split('/')
            .filter { it.isNotEmpty() }
            .joinToString("/") { encodeSegment(it) }
        return "$baseUrl/$encoded"
    }

    /** 百分号编码，只保留 RFC 3986 未保留字符，兼容 minSdk 26 且不依赖弃用 API。 */
    private fun encodeSegment(segment: String): String {
        val builder = StringBuilder()
        for (byte in segment.toByteArray(Charsets.UTF_8)) {
            val value = byte.toInt() and 0xFF
            val char = value.toChar()
            if (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' ||
                char == '-' || char == '_' || char == '.' || char == '~'
            ) {
                builder.append(char)
            } else {
                builder.append('%')
                    .append(HEX[(value shr 4) and 0x0F])
                    .append(HEX[value and 0x0F])
            }
        }
        return builder.toString()
    }

    private fun decodeHref(href: String): String {
        if (!href.contains('%')) return href
        val bytes = java.io.ByteArrayOutputStream()
        var index = 0
        while (index < href.length) {
            val char = href[index]
            if (char == '%' && index + 2 < href.length) {
                val hex = href.substring(index + 1, index + 3).toIntOrNull(16)
                if (hex != null) {
                    bytes.write(hex)
                    index += 3
                    continue
                }
            }
            bytes.write(char.toString().toByteArray(Charsets.UTF_8))
            index++
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }

    suspend fun ping(): String = withContext(Dispatchers.IO) {
        try {
            propfindRaw(rootPath, "0")
        } catch (e: WebDavException) {
            if (e.statusCode == HttpURLConnection.HTTP_NOT_FOUND) {
                ensureDirectories(rootPath)
            } else {
                throw e
            }
        }
        "连接成功，远端目录 $rootPath 可用"
    }

    suspend fun listFiles(): List<RemoteSyncFile> = withContext(Dispatchers.IO) {
        val body = propfindRaw(rootPath, "infinity")
        val entries = parseMultiStatus(body)
        val rootAbsolute = absolutePathOf(rootPath)
        entries.mapNotNull { entry ->
            if (entry.isDirectory) return@mapNotNull null
            val absolute = entry.href.substringAfter("://", entry.href).substringAfter('/', "")
            val relative = when {
                absolute.startsWith(rootAbsolute.trimStart('/')) ->
                    absolute.removePrefix(rootAbsolute.trimStart('/'))
                entry.href.startsWith(rootPath) -> entry.href.removePrefix(rootPath)
                else -> ""
            }
            val key = relative.trim('/')
            if (key.isEmpty()) {
                null
            } else {
                RemoteSyncFile(key = key, size = entry.size, modified = entry.modified)
            }
        }.sortedBy { it.key }
    }

    private fun absolutePathOf(path: String): String =
        baseUrl.substringAfter("://", baseUrl).substringAfter('/', "").let { prefix ->
            if (prefix.isEmpty()) path else "/$prefix$path"
        }

    suspend fun upload(key: String, source: File): Unit = withContext(Dispatchers.IO) {
        val target = pathOf(key)
        ensureParent(target)
        var attempt = 0
        while (true) {
            try {
                putFile(target, source)
                return@withContext
            } catch (e: WebDavException) {
                if (!shouldRetry(e.statusCode) || attempt >= MAX_RETRY) throw e
            } catch (e: IOException) {
                if (attempt >= MAX_RETRY) throw e
            }
            attempt++
            delay(RETRY_DELAY_MS * attempt)
        }
    }

    suspend fun download(key: String, target: File): Unit = withContext(Dispatchers.IO) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.part")
        var attempt = 0
        while (true) {
            try {
                getToFile(pathOf(key), tmp)
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                return@withContext
            } catch (e: WebDavException) {
                if (!shouldRetry(e.statusCode) || attempt >= MAX_RETRY) throw e
            } catch (e: IOException) {
                if (attempt >= MAX_RETRY) throw e
            }
            attempt++
            delay(RETRY_DELAY_MS * attempt)
        }
    }

    private fun shouldRetry(code: Int): Boolean =
        code >= 500 || code == 429 || code == 408

    private fun ensureParent(path: String) {
        val parent = path.substringBeforeLast('/', "")
        if (parent.isNotEmpty() && parent != "/") ensureDirectories(parent)
    }

    private fun ensureDirectories(path: String) {
        if (rootSegments.isEmpty()) return
        var current = ""
        for (segment in path.split('/').filter { it.isNotEmpty() }) {
            current = "$current/$segment"
            val code = request("MKCOL", current, null, null)
            if (code == 201 || code == 200 || code == 204 || code == 405) continue
            if (code == 409) continue
            throw WebDavException(code, "创建目录 $current 失败（$code）")
        }
    }

    private fun putFile(path: String, source: File) {
        val connection = open("PUT", path)
        try {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/octet-stream")
            val length = source.length()
            if (length > 0) connection.setFixedLengthStreamingMode(length)
            connection.connect()
            source.inputStream().use { input ->
                connection.outputStream.use { output -> input.copyTo(output, BUFFER_SIZE) }
            }
            val code = connection.responseCode
            if (code !in 200..299) throw WebDavException(code, "上传失败（$code）")
        } finally {
            connection.disconnect()
        }
    }

    private fun getToFile(path: String, target: File) {
        val connection = open("GET", path)
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw WebDavException(code, "下载失败（$code）")
            connection.inputStream.use { input ->
                target.outputStream().use { output -> input.copyTo(output, BUFFER_SIZE) }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun propfindRaw(path: String, depth: String): String {
        val body = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:">
  <d:prop>
    <d:getcontentlength/>
    <d:getlastmodified/>
    <d:resourcetype/>
  </d:prop>
</d:propfind>""".toByteArray(Charsets.UTF_8)
        val connection = open("PROPFIND", path)
        try {
            connection.setRequestProperty("Depth", depth)
            connection.setRequestProperty("Content-Type", "application/xml; charset=utf-8")
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(body.size)
            connection.connect()
            connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            if (code != 207 && code != 200) throw WebDavException(code, "列目录失败（$code）")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun request(
        method: String,
        path: String,
        headers: Map<String, String>?,
        body: ByteArray?,
    ): Int {
        val connection = open(method, path)
        return try {
            headers?.forEach { (k, v) -> connection.setRequestProperty(k, v) }
            if (body != null) {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
            }
            connection.connect()
            if (body != null) connection.outputStream.use { it.write(body) }
            connection.responseCode
        } finally {
            connection.disconnect()
        }
    }

    private fun open(method: String, path: String): HttpURLConnection {
        val connection = URL(urlOf(path)).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = CONNECT_TIMEOUT_MS
        connection.readTimeout = READ_TIMEOUT_MS
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Authorization", "Basic ${basicToken()}")
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept", "*/*")
        return connection
    }

    private fun basicToken(): String {
        val raw = "${config.username}:${config.password}"
        return android.util.Base64.encodeToString(raw.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
    }

    private data class Entry(
        val href: String,
        val isDirectory: Boolean,
        val size: Long,
        val modified: Long,
    )

    private fun parseMultiStatus(xml: String): List<Entry> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(xml.reader())
        val entries = mutableListOf<Entry>()
        var href: String? = null
        var isDirectory = false
        var size = 0L
        var modified = 0L
        var inResponse = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "response" -> {
                        inResponse = true
                        href = null
                        isDirectory = false
                        size = 0L
                        modified = 0L
                    }
                    "href" -> if (inResponse) href = parser.nextText().trim()
                    "collection" -> if (inResponse) isDirectory = true
                    "getcontentlength" -> if (inResponse) {
                        size = parser.nextText().trim().toLongOrNull() ?: 0L
                    }
                    "getlastmodified" -> if (inResponse) {
                        modified = parseHttpDate(parser.nextText().trim())
                    }
                }
            } else if (event == XmlPullParser.END_TAG && parser.name == "response") {
                val raw = href
                if (!raw.isNullOrBlank()) {
                    entries.add(Entry(decodeHref(raw), isDirectory, size, modified))
                }
                inResponse = false
            }
            event = parser.next()
        }
        return entries
    }

    private fun parseHttpDate(value: String): Long {
        val formats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm:ss Z",
        )
        for (pattern in formats) {
            try {
                return java.text.SimpleDateFormat(pattern, java.util.Locale.US)
                    .parse(value)
                    ?.time ?: continue
            } catch (_: java.text.ParseException) {
                continue
            }
        }
        return 0L
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val BUFFER_SIZE = 32 * 1024
        private const val MAX_RETRY = 2
        private const val RETRY_DELAY_MS = 800L
        private const val USER_AGENT = "VoiceTyping-Android-WebDAV/1.0"
        private val HEX = "0123456789ABCDEF".toCharArray()
    }
}