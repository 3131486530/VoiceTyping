package com.voicetyping.app.data

import android.content.Context

/** 排版偏好，落在 SharedPreferences，读写都是同步的轻量操作。 */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("writer_settings", Context.MODE_PRIVATE)

    var fontSizeSp: Float
        get() = prefs.getFloat(KEY_FONT_SIZE, DEFAULT_FONT_SIZE)
        set(value) {
            prefs.edit().putFloat(KEY_FONT_SIZE, value.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE)).apply()
        }

    var lineHeightScale: Float
        get() = prefs.getFloat(KEY_LINE_HEIGHT, DEFAULT_LINE_HEIGHT)
        set(value) {
            prefs.edit().putFloat(KEY_LINE_HEIGHT, value.coerceIn(MIN_LINE_HEIGHT, MAX_LINE_HEIGHT)).apply()
        }

    // ---- 章节标题格式 ----

    var chapterTitleFontSize: Float
        get() = prefs.getFloat(KEY_TITLE_FONT_SIZE, DEFAULT_TITLE_FONT_SIZE)
        set(value) {
            prefs.edit()
                .putFloat(
                    KEY_TITLE_FONT_SIZE,
                    value.coerceIn(MIN_TITLE_FONT_SIZE, MAX_TITLE_FONT_SIZE),
                )
                .apply()
        }

    /** 是否左对齐；false 表示居中 */
    var chapterTitleLeftAligned: Boolean
        get() = prefs.getBoolean(KEY_TITLE_LEFT_ALIGNED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_TITLE_LEFT_ALIGNED, value).apply()
        }

    /** 章节标题颜色，#00000000 表示跟随主题 */
    var chapterTitleColor: Int
        get() = prefs.getInt(KEY_TITLE_COLOR, DEFAULT_TITLE_COLOR)
        set(value) {
            prefs.edit().putInt(KEY_TITLE_COLOR, value).apply()
        }

    fun resetChapterTitleFormat() {
        prefs.edit()
            .remove(KEY_TITLE_FONT_SIZE)
            .remove(KEY_TITLE_LEFT_ALIGNED)
            .remove(KEY_TITLE_COLOR)
            .apply()
    }

    // ---- 段落整理 ----

    var paragraphBreakEnabled: Boolean
        get() = prefs.getBoolean(KEY_BREAK_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_BREAK_ENABLED, value).apply()
        }

    var paragraphBreakMarks: String
        get() = prefs.getString(KEY_BREAK_MARKS, DEFAULT_BREAK_MARKS) ?: DEFAULT_BREAK_MARKS
        set(value) {
            prefs.edit().putString(KEY_BREAK_MARKS, value).apply()
        }

    var paragraphReflowEnabled: Boolean
        get() = prefs.getBoolean(KEY_REFLOW_ENABLED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_REFLOW_ENABLED, value).apply()
        }

    var paragraphCharIndent: Boolean
        get() = prefs.getBoolean(KEY_CHAR_INDENT, false)
        set(value) {
            prefs.edit().putBoolean(KEY_CHAR_INDENT, value).apply()
        }

    var paragraphBlankLine: Boolean
        get() = prefs.getBoolean(KEY_BLANK_LINE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_BLANK_LINE, value).apply()
        }

    // ---- 快捷输入栏 ----

    /** 自定义符号列表文本，null 表示沿用默认符号表 */
    var quickInputSymbolsText: String?
        get() = prefs.getString(KEY_QUICK_SYMBOLS, null)
        set(value) {
            prefs.edit().apply {
                if (value == null) remove(KEY_QUICK_SYMBOLS) else putString(KEY_QUICK_SYMBOLS, value)
            }.apply()
        }

    /** 标点自动补全：成对符号一次插入左右两个符号 */
    var punctuationAutoComplete: Boolean
        get() = prefs.getBoolean(KEY_PUNCTUATION_AUTO_COMPLETE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PUNCTUATION_AUTO_COMPLETE, value).apply()
        }

    /** 快捷短语列表的 JSON 文本 */
    var quickPhrasesJson: String?
        get() = prefs.getString(KEY_QUICK_PHRASES, null)
        set(value) {
            prefs.edit().apply {
                if (value == null) remove(KEY_QUICK_PHRASES) else putString(KEY_QUICK_PHRASES, value)
            }.apply()
        }

    companion object {
        private const val KEY_FONT_SIZE = "font_size_sp"
        private const val KEY_QUICK_SYMBOLS = "quick_input_symbols"
        private const val KEY_PUNCTUATION_AUTO_COMPLETE = "punctuation_auto_complete"
        private const val KEY_QUICK_PHRASES = "quick_phrases"
        private const val KEY_LINE_HEIGHT = "line_height_scale"
        private const val KEY_TITLE_FONT_SIZE = "chapter_title_font_size"
        private const val KEY_TITLE_LEFT_ALIGNED = "chapter_title_left_aligned"
        private const val KEY_TITLE_COLOR = "chapter_title_color"
        private const val KEY_BREAK_ENABLED = "paragraph_break_enabled"
        private const val KEY_BREAK_MARKS = "paragraph_break_marks"
        private const val KEY_REFLOW_ENABLED = "paragraph_reflow_enabled"
        private const val KEY_CHAR_INDENT = "paragraph_char_indent"
        private const val KEY_BLANK_LINE = "paragraph_blank_line"

        const val MIN_FONT_SIZE = 14f
        const val MAX_FONT_SIZE = 26f
        const val DEFAULT_FONT_SIZE = 18f

        const val MIN_LINE_HEIGHT = 1.2f
        const val MAX_LINE_HEIGHT = 2.2f
        const val DEFAULT_LINE_HEIGHT = 1.6f

        const val MIN_TITLE_FONT_SIZE = 12f
        const val MAX_TITLE_FONT_SIZE = 48f
        const val DEFAULT_TITLE_FONT_SIZE = 20f
        const val DEFAULT_TITLE_COLOR = 0

        const val DEFAULT_BREAK_MARKS = "。！？…；"
    }
}