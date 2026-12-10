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
/** 统计页字数展示：十万以内直出原值，超过十万折算万字。 */
fun formatStatWordCount(words: Int): String {
    val abs = kotlin.math.abs(words)
    if (abs < 100_000) return "$words 字"
    val wan = words / 10_000f
    return if (abs >= 1_000_000) {
        String.format(Locale.CHINA, "%.0f 万字", wan)
    } else {
        String.format(Locale.CHINA, "%.1f 万字", wan)
    }
}

/** 统计页坐标轴/摘要用的短字数，不带单位后缀中的空格。 */
fun formatStatWordCountShort(words: Int): String {
    val abs = kotlin.math.abs(words)
    if (abs < 100_000) return words.toString()
    val wan = words / 10_000f
    return if (abs >= 1_000_000) {
        String.format(Locale.CHINA, "%.0f 万", wan)
    } else {
        String.format(Locale.CHINA, "%.1f 万", wan)
    }
}

/** 统计时长：秒 -> 「X 时 Y 分」/「Y 分」/「不足 1 分」。 */
fun formatDurationText(seconds: Int): String {
    if (seconds <= 0) return "0 分"
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        hours > 0 -> "$hours 时 $minutes 分"
        minutes == 0 -> "不足 1 分"
        else -> "$minutes 分"
    }
}

/** 图表纵轴时长刻度：秒 / 分 / 时，短时长不会退化成重复的 0。 */
fun formatDurationAxis(seconds: Int): String = when {
    seconds <= 0 -> "0"
    seconds >= 3600 -> String.format(Locale.CHINA, "%.1fh", seconds / 3600f)
    seconds < 60 -> "${seconds}s"
    else -> "${seconds / 60}m"
}

/** 时长提示：不足 1 分钟保留秒。 */
fun formatDurationTooltip(seconds: Int): String =
    if (seconds < 60) "$seconds 秒" else formatDurationText(seconds)
