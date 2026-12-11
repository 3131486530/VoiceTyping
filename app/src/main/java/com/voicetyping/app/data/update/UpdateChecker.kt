package com.voicetyping.app.data.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val OWNER = "3131486530"
private const val REPO = "VoiceTyping"
private const val LATEST_URL = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
private const val LIST_URL = "https://api.github.com/repos/$OWNER/$REPO/releases?per_page=5"
private const val RELEASES_PAGE = "https://github.com/$OWNER/$REPO/releases"
private const val USER_AGENT = "VoiceTyping-Android"

@Serializable
private data class ReleaseAssetDto(
    val name: String = "",
    @SerialName("browser_download_url") val downloadUrl: String = "",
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

/**
 * 更新检查：只读 GitHub Releases，用 HttpURLConnection 直连，不引第三方网络库。
 *
 * 只负责比对版本与取回发布说明，不下载安装包；安装包由用户在浏览器中自行下载。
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
            downloadUrl = apk?.downloadUrl.orEmpty(),
            publishedAt = release.publishedAt,
        )
        UpdateCheckResult(
            currentVersion = VersionComparator.normalize(currentVersion),
            latest = info,
            hasUpdate = VersionComparator.compare(latestVersion, currentVersion) > 0,
        )
    }

    /** 先取 latest 端点；仓库没有 latest 标记时退回发布列表取最新一条。 */
    private fun fetchLatestRelease(): ReleaseDto {
        try {
            return json.decodeFromString(ReleaseDto.serializer(), readBody(LATEST_URL))
        } catch (missing: ReleaseNotFoundException) {
            // 没有 latest 发布时继续走列表接口。
        }
        val listBody = readBody(LIST_URL)
        val releases = json.decodeFromString(
            kotlinx.serialization.builtins.ListSerializer(ReleaseDto.serializer()),
            listBody,
        )
        val published = releases
            .filter { !it.draft }
            .maxWithOrNull { left, right ->
                VersionComparator.compare(
                    left.tagName.ifBlank { left.name },
                    right.tagName.ifBlank { right.name },
                )
            }
        return published ?: throw UpdateException("暂无发布版本")
    }

    private fun readBody(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            val code = connection.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) throw ReleaseNotFoundException()
            if (code !in 200..299) throw UpdateException("请求失败（$code）")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (error: UpdateException) {
            throw error
        } catch (error: IOException) {
            throw UpdateException("网络不可用，请稍后重试")
        } finally {
            connection.disconnect()
        }
    }
}