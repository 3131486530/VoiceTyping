package com.voicetyping.app.data.update

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** 一条下载线路：prefix 为空表示直连 GitHub，其余是代理前缀，拼在原链接前面。 */
private data class DownloadSource(val prefix: String, val label: String)

/**
 * 候选线路，直连排第一，其余是公共加速前缀。
 * 加速站只转发 /releases/download/... 的标准链接，遇到签名长链会 403，所以链接由 UpdateChecker 统一拼标准格式。
 */
private val DOWNLOAD_SOURCES = listOf(
    DownloadSource("", "直连"),
    DownloadSource("https://gh-proxy.com/", "gh-proxy"),
    DownloadSource("https://ghfast.top/", "ghfast"),
    DownloadSource("https://gh.llkk.cc/", "llkk"),
    DownloadSource("https://ghproxy.net/", "ghproxy"),
    DownloadSource("https://ghp.ci/", "ghp"),
)

/**
 * 应用内下载安装包。
 *
 * GitHub 直连在国内经常只有几十 KB/s 甚至直接超时，所以这里分三步走：
 * 1. 先对所有线路并行做小片段测速，按速度从快到慢排序；
 * 2. 依次尝试，单条线路中途失败时保留已下载片段，换下一条线路用 Range 续传，不从头再来；
 * 3. 记住上次成功的线路，下次直接优先用它，省掉测速时间。
 */
class ApkDownloader(private val context: Context) {

    /** 最近一次成功下载所用线路的前缀，空字符串表示直连。 */
    var lastUsedMirror: String = ""
        private set

    /** 已下载且体积合理（可选校验哈希）的安装包，可直接安装。 */
    fun cachedApk(version: String, expectedSha256: String = ""): File? {
        val file = apkFile(version)
        if (!file.isFile || file.length() <= MIN_VALID_BYTES) return null
        if (expectedSha256.isNotBlank() && !sha256Matches(file, expectedSha256)) {
            file.delete()
            return null
        }
        return file
    }

    suspend fun download(
        url: String,
        version: String,
        expectedSha256: String = "",
        preferredMirror: String = "",
        onProgress: (Float, Long, Long, Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        if (url.isBlank()) throw UpdateException("该版本没有可下载的安装包")
        val target = apkFile(version)
        val temp = File(target.parentFile, target.name + ".part")
        if (target.exists()) target.delete()

        val ordered = orderedSources(preferredMirror)
        val ranked = rankSources(ordered, url)
        // 测速全部失败时仍按原顺序硬着头皮试一遍，慢网络下测速本身也会超时。
        val attempts = if (ranked.isEmpty()) ordered else ranked

        var lastError = "下载失败，请稍后重试"
        for (source in attempts) {
            try {
                val file = fetch(source, url, temp, target, expectedSha256, onProgress)
                lastUsedMirror = source.prefix
                return@withContext file
            } catch (error: UpdateException) {
                lastError = error.message.orEmpty().ifBlank { lastError }
            }
        }
        temp.delete()
        throw UpdateException(lastError)
    }

    private fun orderedSources(preferredMirror: String): List<DownloadSource> {
        if (preferredMirror.isBlank()) return DOWNLOAD_SOURCES
        val hit = DOWNLOAD_SOURCES.firstOrNull { it.prefix == preferredMirror } ?: return DOWNLOAD_SOURCES
        return listOf(hit) + DOWNLOAD_SOURCES.filter { it.prefix != hit.prefix }
    }

    /** 并行测速，只保留测通的线路，按速度从快到慢排序。 */
    private suspend fun rankSources(
        sources: List<DownloadSource>,
        url: String,
    ): List<DownloadSource> = coroutineScope {
        val probed = sources.map { source ->
            async(Dispatchers.IO) { source to probe(source.prefix + url) }
        }.awaitAll()
        probed
            .mapNotNull { (source, speed) -> speed?.let { source to it } }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    /** 读一小段数据估算速度，单位字节每秒；连不上或返回错误码返回 null。 */
    private fun probe(url: String): Long? {
        var connection: HttpURLConnection? = null
        return try {
            val http = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = PROBE_CONNECT_TIMEOUT_MS
                readTimeout = PROBE_READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Range", "bytes=0-" + (PROBE_BYTES - 1))
            }
            connection = http
            val code = http.responseCode
            if (code !in 200..299) {
                null
            } else {
                val started = System.currentTimeMillis()
                var read = 0L
                http.inputStream.use { input ->
                    val buffer = ByteArray(8 * 1024)
                    while (read < PROBE_BYTES) {
                        val count = input.read(buffer)
                        if (count <= 0) break
                        read += count
                    }
                }
                val cost = (System.currentTimeMillis() - started).coerceAtLeast(1L)
                if (read <= 0L) null else read * 1000L / cost
            }
        } catch (error: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun fetch(
        source: DownloadSource,
        url: String,
        temp: File,
        target: File,
        expectedSha256: String,
        onProgress: (Float, Long, Long, Long) -> Unit,
    ): File {
        var connection: HttpURLConnection? = null
        try {
            val existing = if (temp.isFile) temp.length() else 0L
            val http = (URL(source.prefix + url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", USER_AGENT)
                if (existing > 0L) setRequestProperty("Range", "bytes=" + existing + "-")
            }
            connection = http
            val code = http.responseCode
            if (code !in 200..299) throw UpdateException("下载失败（" + source.label + " $code）")
            val resumed = if (code == HttpURLConnection.HTTP_PARTIAL) existing else 0L
            if (resumed == 0L && temp.exists()) temp.delete()
            val total = totalBytes(http, resumed)

            var written = resumed
            var windowBytes = resumed
            var windowStart = System.currentTimeMillis()
            http.inputStream.use { input ->
                FileOutputStream(temp, resumed > 0L).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count <= 0) break
                        output.write(buffer, 0, count)
                        written += count
                        val now = System.currentTimeMillis()
                        if (now - windowStart >= PROGRESS_WINDOW_MS) {
                            val cost = (now - windowStart).coerceAtLeast(1L)
                            val speed = (written - windowBytes) * 1000L / cost
                            windowBytes = written
                            windowStart = now
                            val ratio = if (total > 0L) (written.toFloat() / total).coerceIn(0f, 1f) else -1f
                            onProgress(ratio, written, total, speed)
                        }
                    }
                    output.flush()
                }
            }

            if (written <= MIN_VALID_BYTES) throw UpdateException("下载的安装包不完整，请重试")
            if (total > 0L && written < total) {
                throw UpdateException("下载中断，正在换线路续传")
            }
            if (expectedSha256.isNotBlank() && !sha256Matches(temp, expectedSha256)) {
                temp.delete()
                throw UpdateException("安装包校验失败，请稍后重试")
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            onProgress(1f, target.length(), target.length(), 0L)
            return target
        } catch (error: UpdateException) {
            throw error
        } catch (error: IOException) {
            // 保留已下载片段，下一条线路接着续传。
            throw UpdateException("下载中断，正在换线路续传")
        } finally {
            connection?.disconnect()
        }
    }

    /** 优先用 Content-Range 里的总大小，没有就把本次长度加上已续传的部分。 */
    private fun totalBytes(connection: HttpURLConnection, resumed: Long): Long {
        val range = connection.getHeaderField("Content-Range")
        if (!range.isNullOrBlank()) {
            val slash = range.lastIndexOf('/')
            if (slash >= 0) {
                val value = range.substring(slash + 1).trim().toLongOrNull()
                if (value != null && value > 0L) return value
            }
        }
        val length = connection.contentLengthLong
        return if (length > 0L) length + resumed else 0L
    }

    private fun sha256Matches(file: File, expected: String): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count <= 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actual = digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xFF) }
        return actual.equals(expected.trim(), ignoreCase = true)
    }

    private fun apkFile(version: String): File {
        val root = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(root, "update").apply { mkdirs() }
        return File(dir, "voicetyping-" + version.ifBlank { "latest" } + ".apk")
    }

    private companion object {
        const val USER_AGENT = "VoiceTyping-Android"
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
        const val PROBE_CONNECT_TIMEOUT_MS = 6_000
        const val PROBE_READ_TIMEOUT_MS = 8_000
        const val PROBE_BYTES = 32L * 1024L
        const val PROGRESS_WINDOW_MS = 500L
        const val MIN_VALID_BYTES = 64L * 1024L
    }
}
