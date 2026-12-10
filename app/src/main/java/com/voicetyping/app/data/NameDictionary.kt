package com.voicetyping.app.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * 一册取名词典。
 *
 * 章节式词典：一册词典就是一个词条池，编辑时一行一条，生成时直接从池中抽取整条词条，
 * 不再做字词拼接。[id] 只在词典之间做区分，[name] 为空时统一展示为「未命名词典」。
 */
data class NameDictionary(
    val id: String,
    val name: String,
    val entries: List<String>,
) {
    /** 展示用名称，空名回退到默认名 */
    val displayName: String get() = name.ifBlank { FALLBACK_NAME }

    fun toJson(): JSONObject = JSONObject().apply {
        put(KEY_ID, id)
        put(KEY_NAME, name)
        put(KEY_ENTRIES, JSONArray(entries))
    }

    companion object {
        /** 空名词典的默认名称 */
        const val FALLBACK_NAME = "未命名词典"

        private const val KEY_ID = "id"
        private const val KEY_NAME = "name"
        private const val KEY_ENTRIES = "entries"

        /** 从 JSON 还原，缺少 id 的条目按坏数据处理返回 null */
        fun fromJson(json: JSONObject): NameDictionary? {
            val id = json.optString(KEY_ID).trim()
            if (id.isEmpty()) return null
            val array = json.optJSONArray(KEY_ENTRIES) ?: JSONArray()
            val entries = buildList {
                for (index in 0 until array.length()) {
                    val entry = array.optString(index).trim()
                    if (entry.isNotEmpty()) add(entry)
                }
            }
            return NameDictionary(
                id = id,
                name = json.optString(KEY_NAME).trim(),
                entries = entries.distinct(),
            )
        }

        /** 解析持久化的词典数组，坏数据逐条跳过 */
        fun parseList(raw: String?): List<NameDictionary> {
            if (raw.isNullOrBlank()) return emptyList()
            val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
            return buildList {
                for (index in 0 until array.length()) {
                    val json = array.optJSONObject(index) ?: continue
                    val dictionary = fromJson(json) ?: continue
                    add(dictionary)
                }
            }
        }

        /** 序列化为持久化用的 JSON 数组文本，列表顺序即展示顺序 */
        fun toJsonArray(dictionaries: List<NameDictionary>): String {
            val array = JSONArray()
            dictionaries.forEach { array.put(it.toJson()) }
            return array.toString()
        }
    }
}