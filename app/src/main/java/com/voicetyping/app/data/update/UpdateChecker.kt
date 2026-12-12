package com.voicetyping.app.data.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private const val OWNER = "3131486530"
private const val REPO = "VoiceTyping"
private const val RELEASES_PAGE = "https://github.com/$OWNER/$REPO/releases"
private const val DOWNLOAD_BASE = "https://github.com/$OWNER/$REPO/releases/download"
private const val LATEST_PATH = "/repos/$OWNER/$REPO/releases/latest"
private const val LIST_PATH = "/repos/$OWNER/$REPO/releases?per_page=5"
private const val USER_AGENT = "VoiceTyping-Android"

/** 接口主站，后面那个是社区镜像，只在主站连不上时兜底，读的都是公开信息。 */
private val API_HOSTS = listOf("https://api.github.com", "https://api.kkgithub.com")

private val HEX_64 = Regex("^[a-fA-F0-9]{64}$")
private val BODY_SHA256 = Regex("""(?i)sha-?256\s*[:：]\s*([a-fA-F0-9]{64})""")

@Serializable
private data class ReleaseAssetDto(
    val name: String = "",
    @SerialName("browser_download_url") val downloadUrl: String = "",
    val digest: String = "",
)

@Serializable
private data class ReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("published_at") val publishedAt: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<ReleaseAssetDto> = emptyList(),
)

private val RELEASE_LIST_SERIALIZER = ListSerializer(ReleaseDto.serializer())

/**
 * 更新检查：只读 GitHub Releases，用 HttpURLConnection 直连，不引第三方网络库。
 *
 * 只负责比对版本、取回发布说明与安装包地址，不下载安装包。
 * 安装包地址固定拼成 /releases/download/标签/文件名的标准链接，方便下载器套加速前缀。
 */
class UpdateChecker {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    suspend fun check(currentVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        val release = fetchLatestRelease()
        if (release.draft) throw UpdateException("暂无发布版本")
        val tag = release.tagName.ifBlank { release.name }
        val latestVersion = VersionComparator.normalize(tag)
        if (latestVersion.isEmpty() || latestVersion.firstOrNull()?.isDigit() != true) {
            throw UpdateException("未获取到有效版本号")
        }
        val apk = release.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
        val info = UpdateInfo(
            version = latestVersion,
            tagName = tag,
            title = release.name.ifBlank { "v$latestVersion" },
            notes = release.body.trim(),
            pageUrl = release.htmlUrl.ifBlank { RELEASES_PAGE },
            downloadUrl = apkDownloadUrl(tag, apk),
            publishedAt = release.publishedAt,
            sha256 = apkSha256(apk, release.body),
        )
        UpdateCheckResult(
            currentVersion = VersionComparator.normalize(currentVersion),
            latest = info,
            hasUpdate = VersionComparator.compare(latestVersion, currentVersion) > 0,
        )
    }

    /**
     * 拼 GitHub 标准下载链接。
     *
     * 接口返回的 browser_download_url 有时是带时效签名的长链
     * （release-assets.githubusercontent.com/...?sp=r&sv=...），
     * 套加速前缀会直接 403；标准链接才能被镜像站正常转发。
     */
    private fun apkDownloadUrl(tag: String, apk: ReleaseAssetDto?): String {
        if (apk == null) return ""
        if (tag.isBlank() || apk.name.isBlank()) return apk.downloadUrl
        return "$DOWNLOAD_BASE/${encodeSegment(tag)}/${encodeSegment(apk.name)}"
    }

    private fun encodeSegment(raw: String): String =
        URLEncoder.encode(raw, "UTF-8").replace("+", "%20")

    /** 优先用资产自带的 digest，其次读发布说明里的 SHA256 行，都没有就不校验。 */
    private fun apkSha256(apk: ReleaseAssetDto?, body: String): String {
        val digest = apk?.digest.orEmpty()
        if (digest.startsWith("sha256:", ignoreCase = true)) {
            val hex = digest.substringAfter(':').trim()
            if (HEX_64.matches(hex)) return hex.lowercase()
        }
        val match = BODY_SHA256.find(body) ?: return ""
        return match.groupValues[1].lowercase()
    }

    private fun fetchLatestRelease(): ReleaseDto = try {
        json.decodeFromString(ReleaseDto.serializer(), readBody(LATEST_PATH))
    } catch (missing: ReleaseNotFoundException) {
        // 没有 latest 时退回到列表接口取最新一个已发布版本。
        val releases = json.decodeFromString(RELEASE_LIST_SERIALIZER, readBody(LIST_PATH))
        releases.firstOrNull { !it.draft && !it.prerelease && it.publishedAt.isNotBlank() }
            ?: releases.firstOrNull { !it.draft && !it.prerelease }
            ?: throw ReleaseNotFoundException()
    }

    /** 依次尝试各接口线路，全部失败才把最后一次错误抛上去。 */
    private fun readBody(path: String): String {
        var lastError: UpdateException = UpdateException("网络不可用，请稍后重试")
        for (host in API_HOSTS) {
            try {
                return readBodyFrom(host + path)
            } catch (missing: ReleaseNotFoundException) {
                throw missing
            } catch (error: UpdateException) {
                lastError = error
            }
        }
        throw lastError
    }

    private fun readBodyFrom(url: String): String {
        var connection: HttpURLConnection? = null
        try {
            val http = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", USER_AGENT)
            }
            connection = http
            val code = http.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) throw ReleaseNotFoundException()
            if (code !in 200..299) throw UpdateException("请求失败（$code）")
            return http.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (error: UpdateException) {
            throw error
        } catch (error: IOException) {
            throw UpdateException("网络不可用，请稍后重试")
        } finally {
            connection?.disconnect()
        }
    }
}
