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
        get() = prefs.getBoolean(KEY_TITLE_LEFT_ALIGNED, true)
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

    /**
     * 段首缩进开关：只控制编辑器的段落样式，正文里不会写入任何空格。
     *
     * 与段落整理彻底解耦，避免"整理时塞全角空格、样式层又让位"导致缩进变成可删除字符。
     */
    var firstLineIndentStyle: Boolean
        get() = prefs.getBoolean(KEY_FIRST_LINE_INDENT, true)
        set(value) {
            prefs.edit().putBoolean(KEY_FIRST_LINE_INDENT, value).apply()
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

    /** 正文字间距，单位 sp，可为负值 */
    var letterSpacingSp: Float
        get() = prefs.getFloat(KEY_LETTER_SPACING, DEFAULT_LETTER_SPACING)
        set(value) {
            prefs.edit()
                .putFloat(KEY_LETTER_SPACING, value.coerceIn(MIN_LETTER_SPACING, MAX_LETTER_SPACING))
                .apply()
        }

    /** 正文顶边距，占编辑区高度的百分比 */
    var topMarginPercent: Float
        get() = prefs.getFloat(KEY_TOP_MARGIN, DEFAULT_TOP_MARGIN)
        set(value) {
            prefs.edit().putFloat(KEY_TOP_MARGIN, value.coerceIn(0f, 50f)).apply()
        }

    /** 正文左右边距，占编辑区宽度的百分比 */
    var horizontalMarginPercent: Float
        get() = prefs.getFloat(KEY_HORIZONTAL_MARGIN, DEFAULT_HORIZONTAL_MARGIN)
        set(value) {
            prefs.edit().putFloat(KEY_HORIZONTAL_MARGIN, value.coerceIn(0f, 40f)).apply()
        }

    /** 正文底边距，占编辑区高度的百分比 */
    var bottomMarginPercent: Float
        get() = prefs.getFloat(KEY_BOTTOM_MARGIN, DEFAULT_BOTTOM_MARGIN)
        set(value) {
            prefs.edit().putFloat(KEY_BOTTOM_MARGIN, value.coerceIn(0f, 100f)).apply()
        }

    /** 是否在正文顶部显示章节标题 */
    var showChapterTitle: Boolean
        get() = prefs.getBoolean(KEY_SHOW_TITLE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SHOW_TITLE, value).apply()
        }

    /** 章节标题顶边距，单位 dp */
    var chapterTitleTopMarginDp: Float
        get() = prefs.getFloat(KEY_TITLE_TOP_MARGIN, 0f)
        set(value) {
            prefs.edit().putFloat(KEY_TITLE_TOP_MARGIN, value.coerceIn(0f, 50f)).apply()
        }

    /** 滚动条是否常驻显示 */
    var scrollbarAlwaysVisible: Boolean
        get() = prefs.getBoolean(KEY_SCROLLBAR_ALWAYS, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SCROLLBAR_ALWAYS, value).apply()
        }

    /** 专注模式：淡化当前段落以外的正文 */
    var focusModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_FOCUS_MODE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_FOCUS_MODE, value).apply()
        }

    /** 句子首字加粗放大：每句第一个可见字符加粗并放大一档 */
    var sentenceLeadEnabled: Boolean
        get() = prefs.getBoolean(KEY_SENTENCE_LEAD, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SENTENCE_LEAD, value).apply()
        }

    /** 成对符号回车跳出：在引号括号中间按回车时，光标直接跳到右符号之后 */
    var pairJumpEnabled: Boolean
        get() = prefs.getBoolean(KEY_PAIR_JUMP, true)
        set(value) {
            prefs.edit().putBoolean(KEY_PAIR_JUMP, value).apply()
        }

    /** 快捷输入栏是否默认展开 */
    /** 自定义高亮配置（JSON，分组结构），解析失败按空配置处理 */
    var highlightConfigJson: String?
        get() = prefs.getString(KEY_HIGHLIGHT_CONFIG, null)
        set(value) {
            prefs.edit().putString(KEY_HIGHLIGHT_CONFIG, value).apply()
        }

    /** 是否启用对话高亮（自动匹配成对引号内的对话）。默认开启，用户仍可在面板里关掉。 */
    var dialogueHighlightEnabled: Boolean
        get() = prefs.getBoolean(KEY_DIALOGUE_HIGHLIGHT, true)
        set(value) {
            prefs.edit().putBoolean(KEY_DIALOGUE_HIGHLIGHT, value).apply()
        }

    /** 对话高亮颜色（#RRGGBB） */
    var dialogueHighlightColorHex: String
        get() = prefs.getString(KEY_DIALOGUE_COLOR, "#2E5C8A") ?: "#2E5C8A"
        set(value) {
            prefs.edit().putString(KEY_DIALOGUE_COLOR, value).apply()
        }

    /** 自动替换总开关，默认关闭 */
    var autoReplaceEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_REPLACE_ENABLED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_REPLACE_ENABLED, value).apply()
        }

    /** 自动替换规则列表的 JSON 文本 */
    var autoReplaceRulesJson: String?
        get() = prefs.getString(KEY_AUTO_REPLACE_RULES, null)
        set(value) {
            prefs.edit().apply {
                if (value == null) remove(KEY_AUTO_REPLACE_RULES) else putString(KEY_AUTO_REPLACE_RULES, value)
            }.apply()
        }

    var quickInputVisible: Boolean
        get() = prefs.getBoolean(KEY_QUICK_INPUT_VISIBLE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_QUICK_INPUT_VISIBLE, value).apply()
        }

    /**
     * 是否在写作页右上角显示性能浮层。
     *
     * 浮层给出帧峰值、掉帧数以及输入事务与输出变换的耗时，用来判断长章节卡顿
     * 究竟落在文本重排、状态重组还是输入事务上；默认关闭，不影响正常写作。
     */
    var perfOverlayEnabled: Boolean
        get() = prefs.getBoolean(KEY_PERF_OVERLAY, false)
        set(value) {
            prefs.edit().putBoolean(KEY_PERF_OVERLAY, value).apply()
        }

    // ---- 码字统计 ----

    /** 统计是否包含粘贴字数；关闭时只统计键盘输入 */
    var statsIncludePasteWords: Boolean
        get() = prefs.getBoolean(KEY_STATS_INCLUDE_PASTE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_STATS_INCLUDE_PASTE, value).apply()
        }

    /** 是否展示「今日章节字数」区块 */
    var statsChapterWordCountEnabled: Boolean
        get() = prefs.getBoolean(KEY_STATS_CHAPTER_WORDS, false)
        set(value) {
            prefs.edit().putBoolean(KEY_STATS_CHAPTER_WORDS, value).apply()
        }

    /** 空闲判定时间（秒）：两次输入间隔超过该值不再计入码字时长 */
    var statsIdleThresholdSeconds: Int
        get() = prefs.getInt(KEY_STATS_IDLE_THRESHOLD, DEFAULT_IDLE_THRESHOLD_SECONDS)
        set(value) {
            prefs.edit()
                .putInt(KEY_STATS_IDLE_THRESHOLD, value.coerceIn(MIN_IDLE_THRESHOLD_SECONDS, MAX_IDLE_THRESHOLD_SECONDS))
                .apply()
        }

    companion object {
        private const val KEY_STATS_INCLUDE_PASTE = "stats_include_paste_words"
        private const val KEY_STATS_CHAPTER_WORDS = "stats_chapter_word_count_enabled"
        private const val KEY_STATS_IDLE_THRESHOLD = "stats_idle_threshold_seconds"
        private const val KEY_FONT_SIZE = "font_size_sp"
        private const val KEY_QUICK_SYMBOLS = "quick_input_symbols"
        private const val KEY_PUNCTUATION_AUTO_COMPLETE = "punctuation_auto_complete"
        private const val KEY_LINE_HEIGHT = "line_height_scale"
        private const val KEY_TITLE_FONT_SIZE = "chapter_title_font_size"
        private const val KEY_TITLE_LEFT_ALIGNED = "chapter_title_left_aligned"
        private const val KEY_TITLE_COLOR = "chapter_title_color"
        private const val KEY_BREAK_ENABLED = "paragraph_break_enabled"
        private const val KEY_BREAK_MARKS = "paragraph_break_marks"
        private const val KEY_REFLOW_ENABLED = "paragraph_reflow_enabled"
        private const val KEY_FIRST_LINE_INDENT = "layout_first_line_indent"
        private const val KEY_BLANK_LINE = "paragraph_blank_line"
        private const val KEY_LETTER_SPACING = "letter_spacing_sp"
        private const val KEY_TOP_MARGIN = "layout_top_margin_percent"
        private const val KEY_HORIZONTAL_MARGIN = "layout_horizontal_margin_percent"
        private const val KEY_BOTTOM_MARGIN = "layout_bottom_margin_percent"
        private const val KEY_SHOW_TITLE = "layout_show_chapter_title"
        private const val KEY_TITLE_TOP_MARGIN = "layout_title_top_margin_dp"
        private const val KEY_SCROLLBAR_ALWAYS = "layout_scrollbar_always_visible"
        private const val KEY_FOCUS_MODE = "layout_focus_mode"
        private const val KEY_SENTENCE_LEAD = "layout_sentence_lead_bold"
        private const val KEY_PAIR_JUMP = "editor_pair_symbol_jump"
        private const val KEY_QUICK_INPUT_VISIBLE = "quick_input_visible"
        private const val KEY_PERF_OVERLAY = "editor_perf_overlay"
        private const val KEY_HIGHLIGHT_CONFIG = "custom_highlight_config"
        private const val KEY_DIALOGUE_HIGHLIGHT = "dialogue_highlight_enabled"
        private const val KEY_DIALOGUE_COLOR = "dialogue_highlight_color"
        private const val KEY_AUTO_REPLACE_ENABLED = "auto_replace_enabled"
        private const val KEY_AUTO_REPLACE_RULES = "auto_replace_rules"

        const val MIN_FONT_SIZE = 14f
        const val MAX_FONT_SIZE = 26f
        const val DEFAULT_FONT_SIZE = 18f

        const val MIN_LINE_HEIGHT = 1.0f
        const val MAX_LINE_HEIGHT = 3.0f
        const val DEFAULT_LINE_HEIGHT = 1.8f

        const val MIN_LETTER_SPACING = -2f
        const val MAX_LETTER_SPACING = 8f
        const val DEFAULT_LETTER_SPACING = 0.7f

        const val DEFAULT_TOP_MARGIN = 0f
        const val DEFAULT_HORIZONTAL_MARGIN = 6f
        const val DEFAULT_BOTTOM_MARGIN = 0f

        const val MIN_TITLE_FONT_SIZE = 12f
        const val MAX_TITLE_FONT_SIZE = 48f
        const val DEFAULT_TITLE_FONT_SIZE = 20f
        const val DEFAULT_TITLE_COLOR = 0

        const val DEFAULT_BREAK_MARKS = "。！？…；"

        const val MIN_IDLE_THRESHOLD_SECONDS = 1
        const val MAX_IDLE_THRESHOLD_SECONDS = 3600
        const val DEFAULT_IDLE_THRESHOLD_SECONDS = 30
    }
}