package com.voicetyping.app.feature.writer

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import org.json.JSONArray
import org.json.JSONObject

/** 一条正文自动替换规则：输入 [trigger] 后自动改写为 [replacement]。 */
data class TextReplacementRule(
    val trigger: String,
    val replacement: String,
    val enabled: Boolean = true,
) {
    /** 真正能生效的规则：开启、两端非空且不同于原文本 */
    val isEffective: Boolean
        get() = enabled && trigger.isNotEmpty() && replacement.isNotEmpty() && trigger != replacement

    fun toJson(): JSONObject = JSONObject().apply {
        put("trigger", trigger)
        put("replacement", replacement)
        put("enabled", enabled)
    }

    companion object {
        fun fromJson(json: JSONObject): TextReplacementRule = TextReplacementRule(
            trigger = json.optString("trigger", ""),
            replacement = json.optString("replacement", ""),
            enabled = json.optBoolean("enabled", true),
        )

        /** 解析规则数组，脏数据逐条跳过，整段不可解析时按空列表处理 */
        fun parseList(raw: String?): List<TextReplacementRule> {
            if (raw.isNullOrBlank()) return emptyList()
            val array = try {
                JSONArray(raw)
            } catch (_: Throwable) {
                return emptyList()
            }
            val result = mutableListOf<TextReplacementRule>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val rule = fromJson(obj)
                if (rule.trigger.isEmpty() || rule.replacement.isEmpty()) continue
                result.add(rule)
            }
            return result
        }

        fun toJsonString(rules: List<TextReplacementRule>): String =
            JSONArray().apply { rules.forEach { put(it.toJson()) } }.toString()
    }
}

/**
 * 自动替换引擎。
 *
 * 只在"刚敲入的文本正好停在光标前"时判定命中：取光标前最长匹配的触发词，
 * 把原文本整体改写为替换文本，光标落到替换文本之后。
 */
object AutoReplacer {
    /** 单次输入串长度上限，粘贴大段文本不参与判定，避免整段内容被误替换 */
    private const val MAX_INSERTED_LENGTH = 64

    fun applyIfMatched(
        state: TextFieldState,
        previous: String,
        rules: List<TextReplacementRule>,
    ): Boolean {
        val effective = rules.filter { it.isEffective }
        if (effective.isEmpty()) return false
        val selection = state.selection
        if (!selection.collapsed) return false
        val cursor = selection.start
        val current = state.text.toString()
        if (cursor > current.length) return false

        // 只在纯插入场景生效：撤销、删除、整段替换都不触发
        val inserted = current.length - previous.length
        if (inserted <= 0 || inserted > MAX_INSERTED_LENGTH) return false
        val insertedStart = cursor - inserted
        if (insertedStart < 0) return false
        if (!current.regionMatches(0, previous, 0, insertedStart)) return false
        if (!current.regionMatches(cursor, previous, insertedStart, previous.length - insertedStart)) return false

        // 多条命中时取最长触发词，短触发词不覆盖长触发词
        var matched: TextReplacementRule? = null
        var matchedLength = 0
        for (candidate in effective) {
            val length = candidate.trigger.length
            if (length <= matchedLength || length > cursor) continue
            val candidateStart = cursor - length
            if (!current.startsWith(candidate.trigger, candidateStart)) continue
            // 触发词不跨行，避免把上一行的结尾连同本行一起改写
            if (current.substring(candidateStart, cursor).contains('\n')) continue
            matched = candidate
            matchedLength = length
        }
        val rule = matched ?: return false
        val start = cursor - rule.trigger.length
        state.edit {
            replace(start, cursor, rule.replacement)
            selection = TextRange(start + rule.replacement.length)
        }
        return true
    }
}