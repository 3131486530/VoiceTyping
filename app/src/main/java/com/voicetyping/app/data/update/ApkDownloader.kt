package com.voicetyping.app.data.update

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * 应用内下载安装包：直连 GitHub 资源地址，写入应用私有外部目录，边下边回报进度。
 * 失败时清掉半成品，保证下次重试不会拿到残缺文件。
 */
class ApkDownloader(private val context: Context) {

    /** 已下载且体积合理的安装包，可直接安装。 */
    fun cachedApk(version: String): File? {
        val file = apkFile(version)
        return if (file.isFile && file.length() > MIN_VALID_BYTES) file else null
    }

    suspend fun download(
        url: String,
        version: String,
        onProgress: (Float, Long, Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        if (url.isBlank()) throw UpdateException("该版本没有可下载的安装包")
        val target = apkFile(version)
        val temp = File(target.parentFile, target.name + ".part")
        listOf(target, temp).forEach { if (it.exists()) it.delete() }

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = connection.responseCode
            if (code !in 200..299) throw UpdateException("下载失败（$code）")
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var written = 0L
                    var reported = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        written += read
                        if (written - reported >= 256 * 1024) {
                            reported = written
                            onProgress(if (total > 0) written.toFloat() / total else -1f, written, total)
                        }
                    }
                    output.flush()
                }
            }
            if (temp.length() <= MIN_VALID_BYTES) throw UpdateException("下载的安装包不完整")
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            onProgress(1f, target.length(), target.length())
            target
        } catch (error: UpdateException) {
            temp.delete()
            throw error
        } catch (error: IOException) {
            temp.delete()
            throw UpdateException("下载中断，请稍后重试")
        } finally {
            connection?.disconnect()
        }
    }

    private fun apkFile(version: String): File {
        val root = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(root, "update").apply { mkdirs() }
        return File(dir, "voicetyping-" + version.ifBlank { "latest" } + ".apk")
    }

    private companion object {
        const val USER_AGENT = "VoiceTyping-Android"
        const val MIN_VALID_BYTES = 64L * 1024L
    }
}
