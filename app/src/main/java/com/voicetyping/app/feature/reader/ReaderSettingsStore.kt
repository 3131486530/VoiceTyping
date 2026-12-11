package com.voicetyping.app.feature.reader

import android.content.Context

/**
 * 阅读模式背景主题。
 *
 * 三档预设分别覆盖纸黄、纯白与夜间，正文颜色随背景一并切换，
 * 避免夜间使用白色文字对比度过高。
 */
enum class ReaderTheme(val backgroundArgb: Long, val textArgb: Long, val secondaryArgb: Long) {
    Paper(0xFFF6F0E2, 0xFF3B3229, 0xFF8A7F70),
    White(0xFFFFFFFF, 0xFF1F1F1F, 0xFF7A7A7A),
    Night(0xFF121212, 0xFF9E9890, 0xFF6B655E),
    ;

    companion object {
        fun fromIndex(index: Int): ReaderTheme = entries.getOrElse(index) { Paper }
    }
}

/** 阅读模式偏好（字号、行距、主题、章节标题、段首缩进、朗读语速） */
data class ReaderSettings(
    val fontSizeSp: Float = 18f,
    val lineHeightScale: Float = 1.8f,
    val theme: ReaderTheme = ReaderTheme.Paper,
    val showChapterTitle: Boolean = true,
    val firstLineIndent: Boolean = true,
    val speechRate: Float = 1.0f,
)

/** 阅读偏好的本地存储，独立于写作设置，避免两种排版互相干扰 */
class ReaderSettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("reader_settings", Context.MODE_PRIVATE)

    fun load(): ReaderSettings = ReaderSettings(
        fontSizeSp = prefs.getFloat(KEY_FONT_SIZE, DEFAULT_FONT_SIZE).coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE),
        lineHeightScale = prefs.getFloat(KEY_LINE_HEIGHT, DEFAULT_LINE_HEIGHT).coerceIn(MIN_LINE_HEIGHT, MAX_LINE_HEIGHT),
        theme = ReaderTheme.fromIndex(prefs.getInt(KEY_THEME, 0)),
        showChapterTitle = prefs.getBoolean(KEY_SHOW_TITLE, true),
        firstLineIndent = prefs.getBoolean(KEY_INDENT, true),
        speechRate = prefs.getFloat(KEY_SPEECH_RATE, DEFAULT_SPEECH_RATE).coerceIn(MIN_SPEECH_RATE, MAX_SPEECH_RATE),
    )

    fun save(settings: ReaderSettings) {
        prefs.edit()
            .putFloat(KEY_FONT_SIZE, settings.fontSizeSp.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE))
            .putFloat(KEY_LINE_HEIGHT, settings.lineHeightScale.coerceIn(MIN_LINE_HEIGHT, MAX_LINE_HEIGHT))
            .putInt(KEY_THEME, settings.theme.ordinal)
            .putBoolean(KEY_SHOW_TITLE, settings.showChapterTitle)
            .putBoolean(KEY_INDENT, settings.firstLineIndent)
            .putFloat(KEY_SPEECH_RATE, settings.speechRate.coerceIn(MIN_SPEECH_RATE, MAX_SPEECH_RATE))
            .apply()
    }

    companion object {
        const val MIN_FONT_SIZE = 12f
        const val MAX_FONT_SIZE = 32f
        const val DEFAULT_FONT_SIZE = 18f
        const val MIN_LINE_HEIGHT = 1.2f
        const val MAX_LINE_HEIGHT = 2.6f
        const val DEFAULT_LINE_HEIGHT = 1.8f
        const val MIN_SPEECH_RATE = 0.5f
        const val MAX_SPEECH_RATE = 2.0f
        const val DEFAULT_SPEECH_RATE = 1.0f

        private const val KEY_FONT_SIZE = "reader_font_size"
        private const val KEY_LINE_HEIGHT = "reader_line_height"
        private const val KEY_THEME = "reader_theme"
        private const val KEY_SHOW_TITLE = "reader_show_title"
        private const val KEY_INDENT = "reader_indent"
        private const val KEY_SPEECH_RATE = "reader_speech_rate"
    }
}

/** 记录每本书最后阅读的章节与页码，下次进入阅读模式直接续读 */
class ReaderProgressStore(context: Context) {

    private val prefs = context.getSharedPreferences("reader_progress", Context.MODE_PRIVATE)

    fun save(bookId: String, chapterId: String, page: Int) {
        prefs.edit()
            .putString(chapterKey(bookId), chapterId)
            .putInt(pageKey(bookId), page.coerceAtLeast(0))
            .apply()
    }

    fun chapterId(bookId: String): String? = prefs.getString(chapterKey(bookId), null)

    fun page(bookId: String): Int = prefs.getInt(pageKey(bookId), 0)

    private fun chapterKey(bookId: String): String = "chapter_$bookId"

    private fun pageKey(bookId: String): String = "page_$bookId"
}