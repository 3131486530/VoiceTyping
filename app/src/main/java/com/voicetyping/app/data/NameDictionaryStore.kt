package com.voicetyping.app.data

import android.content.Context

/**
 * 取名词典与当前选中词典的持久化。
 *
 * 词条量不大，整体以一段 JSON 数组存在 SharedPreferences 里，列表顺序就是词典顺序，
 * 新建、重命名、排序、删除都整体回写，避免多处维护顺序索引。
 */
class NameDictionaryStore(context: Context) {
    private val prefs = context.getSharedPreferences("name_dictionaries", Context.MODE_PRIVATE)

    /** 全部词典，顺序即展示顺序 */
    fun load(): List<NameDictionary> =
        NameDictionary.parseList(prefs.getString(KEY_DICTIONARIES, null))

    /** 整体回写词典列表 */
    fun save(dictionaries: List<NameDictionary>) {
        prefs.edit()
            .putString(KEY_DICTIONARIES, NameDictionary.toJsonArray(dictionaries))
            .apply()
    }

    /** 上次选中的词典 ID；为空或已失效时由调用方回退到第一册 */
    var selectedId: String
        get() = prefs.getString(KEY_SELECTED_ID, "").orEmpty()
        set(value) {
            prefs.edit().putString(KEY_SELECTED_ID, value).apply()
        }

    private companion object {
        const val KEY_DICTIONARIES = "dictionaries"
        const val KEY_SELECTED_ID = "selected_id"
    }
}