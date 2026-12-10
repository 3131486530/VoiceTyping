package com.voicetyping.app.data

import android.content.Context

/**
 * 敏感词词库与标红设置的本地存储。
 *
 * 词库为全局数据（所有书籍共用），词条按输入顺序保存；标红开关与颜色为本机偏好。
 */
class SensitiveWordStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    /** 当前词库，已去空白、去重并保持顺序。 */
    var words: List<String>
        get() = splitWords(prefs.getString(KEY_WORDS, "").orEmpty())
        set(value) {
            prefs.edit().putString(KEY_WORDS, value.joinToString("\n")).apply()
        }

    /** 是否在正文中标出敏感词命中。 */
    var enabled: Boolean
        get() = prefs.getBoolean(KEY_ENABLED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_ENABLED, value).apply()
        }

    /** 标红颜色，空串表示跟随主题错误色。 */
    var colorHex: String
        get() = prefs.getString(KEY_COLOR, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_COLOR, value.trim().uppercase()).apply()
        }

    companion object {
        private const val PREF_NAME = "sensitive_words"
        private const val KEY_WORDS = "words"
        private const val KEY_ENABLED = "highlight_enabled"
        private const val KEY_COLOR = "highlight_color"

        /** 词条分隔符：换行、空白、顿号、中英文逗号与分号。 */
        private val SEPARATORS = Regex("[\\s、，,；;]+")

        /** 把一段文本拆成词条列表，去空白、去重并保持顺序。 */
        fun splitWords(raw: String): List<String> = normalize(raw.split(SEPARATORS))

        /** 规范化词条列表，去空白、去重并保持顺序。 */
        fun normalize(words: List<String>): List<String> {
            val seen = LinkedHashSet<String>()
            for (word in words) {
                val trimmed = word.trim()
                if (trimmed.isNotEmpty()) seen.add(trimmed)
            }
            return seen.toList()
        }
    }
}
