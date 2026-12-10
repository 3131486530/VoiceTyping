package com.voicetyping.app.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 字数展示：1 万以下原样，以上折算为万字。 */
fun formatWordCount(words: Int): String {
    if (words < 10_000) return "$words 字"
    val wan = words / 10_000f
    return if (wan >= 100f) {
        "${wan.toInt()} 万字"
    } else {
        String.format(Locale.CHINA, "%.1f 万字", wan)
    }
}

/** 最近更新时间的友好展示。 */
fun formatUpdatedAt(timestamp: Long, now: Long = System.currentTimeMillis()): String {
    if (timestamp <= 0L) return "尚未编辑"
    val diff = now - timestamp
    return when {
        diff < 60_000L -> "刚刚"
        diff < 3_600_000L -> "${diff / 60_000L} 分钟前"
        diff < 86_400_000L -> "${diff / 3_600_000L} 小时前"
        diff < 7 * 86_400_000L -> "${diff / 86_400_000L} 天前"
        else -> SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(timestamp))
    }
}