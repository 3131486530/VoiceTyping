package com.voicetyping.app.data.update

/** 一次更新检查命中的发布信息。 */
data class UpdateInfo(
    val version: String,
    val tagName: String,
    val title: String,
    val notes: String,
    val pageUrl: String,
    val downloadUrl: String,
    val publishedAt: String,
    /** 发布方给出的 SHA-256，非空时下载完成后会校验，走加速线路也能确认包没被改。 */
    val sha256: String = "",
)

/** 更新检查结果：当前版本、远端最新版本与是否存在更新。 */
data class UpdateCheckResult(
    val currentVersion: String,
    val latest: UpdateInfo,
    val hasUpdate: Boolean,
)

class UpdateException(message: String) : Exception(message)

/** 仓库还没有任何发布版本。 */
class ReleaseNotFoundException : Exception("未找到发布版本")

/** 版本号归一化与比较，只认数字段，忽略 v 前缀与预发布后缀。 */
object VersionComparator {

    /** 去掉 v/V 前缀、-beta 之类的后缀与多余空白，只留可比较的数字段。 */
    fun normalize(raw: String): String {
        var version = raw.trim()
        if (version.startsWith("v") || version.startsWith("V")) version = version.substring(1)
        val cut = version.indexOfFirst { it == '-' || it == '+' }
        if (cut >= 0) version = version.substring(0, cut)
        return version.trim()
    }

    /** a 比 b 新返回正数，相同返回 0，更旧返回负数。缺失段按 0 处理。 */
    fun compare(a: String, b: String): Int {
        val left = segmentsOf(normalize(a))
        val right = segmentsOf(normalize(b))
        val size = maxOf(left.size, right.size)
        for (index in 0 until size) {
            val l = left.getOrElse(index) { 0 }
            val r = right.getOrElse(index) { 0 }
            if (l != r) return if (l > r) 1 else -1
        }
        return 0
    }

    /** 两个版本是否同一版本，忽略前导零与缺省段。 */
    fun sameVersion(a: String, b: String): Boolean = compare(a, b) == 0

    private fun segmentsOf(version: String): List<Int> =
        version.split('.').map { segment ->
            val digits = segment.takeWhile { it.isDigit() }
            digits.toIntOrNull() ?: 0
        }
}