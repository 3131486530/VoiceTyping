package com.voicetyping.app.feature.writer

import org.json.JSONArray
import org.json.JSONObject

/**
 * 快捷短语。
 *
 * 一条短语包含两段文本：点击后键入正文的完整内容 [content]，
 * 以及显示在快捷短语列表中用于辨认的简短文本 [displayText]。
 */
data class QuickPhrase(
    val content: String,
    val displayText: String,
) {
    /** 列表与按钮上实际展示的文本，显示文本为空时退回完整内容 */
    val label: String get() = displayText.ifEmpty { content }

    fun toJson(): JSONObject = JSONObject().apply {
        put("content", content)
        put("displayText", displayText)
    }

    companion object {
        /** 从 JSON 对象创建；字段缺失或类型异常时按空文本处理，保证列表始终有可显示的文本 */
        fun fromJson(json: JSONObject): QuickPhrase {
            val content = json.optString("content", "")
            val rawDisplay = json.optString("displayText", "")
            return QuickPhrase(
                content = content,
                displayText = rawDisplay.ifEmpty { content },
            )
        }
    }
}

/** 快捷短语的 JSON 存取，格式与旧项目 settings 中的 quickPhrases 一致 */
object QuickPhrases {

    fun parse(json: String?): List<QuickPhrase> {
        if (json.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val result = mutableListOf<QuickPhrase>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val phrase = QuickPhrase.fromJson(item)
            if (phrase.content.isEmpty()) continue
            result.add(phrase)
        }
        return result
    }

    fun toJson(phrases: List<QuickPhrase>): String {
        val array = JSONArray()
        for (phrase in phrases) array.put(phrase.toJson())
        return array.toString()
    }
}