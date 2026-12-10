package com.voicetyping.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** 单个章节的今日字数记录。 */
data class ChapterWordCountItem(
    val chapterId: String,
    val title: String,
    val words: Int,
)

/**
 * 今日章节字数存储。
 *
 * 只保存「当天」各章节的净增字数：数据带日期标记，跨天首次读写时整体清空，
 * 因此不会产生历史累计。数据量很小，使用 SharedPreferences 以 JSON 形式持久化。
 */
class ChapterWordCountStore(context: Context) {

    private val prefs = context.getSharedPreferences("chapter_word_count", Context.MODE_PRIVATE)
    private val lock = Any()

    /** 读取有效记录；日期不是今天时清空并返回空列表。 */
    private fun loadToday(): MutableList<ChapterWordCountItem> {
        val today = LocalDate.now().toString()
        val savedDate = prefs.getString(KEY_DATE, "").orEmpty()
        if (savedDate != today) {
            prefs.edit().clear().apply()
            return mutableListOf()
        }
        val text = prefs.getString(KEY_ITEMS, null).orEmpty()
        if (text.isBlank()) return mutableListOf()
        val array = runCatching { JSONArray(text) }.getOrNull() ?: return mutableListOf()
        val items = mutableListOf<ChapterWordCountItem>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("chapterId")
            if (id.isEmpty()) continue
            items.add(
                ChapterWordCountItem(
                    chapterId = id,
                    title = obj.optString("title"),
                    words = obj.optInt("words"),
                )
            )
        }
        return items
    }

    private fun saveToday(items: List<ChapterWordCountItem>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("chapterId", item.chapterId)
                    .put("title", item.title)
                    .put("words", item.words)
            )
        }
        prefs.edit()
            .putString(KEY_DATE, LocalDate.now().toString())
            .putString(KEY_ITEMS, array.toString())
            .apply()
    }

    /** 记录章节字数增量，标题变化时同步刷新快照。 */
    fun record(chapterId: String, title: String, delta: Int) {
        if (chapterId.isEmpty() || (delta == 0 && title.isEmpty())) return
        synchronized(lock) {
            val items = loadToday()
            val index = items.indexOfFirst { it.chapterId == chapterId }
            if (index >= 0) {
                val old = items[index]
                items[index] = old.copy(
                    title = title.ifEmpty { old.title },
                    words = old.words + delta,
                )
            } else {
                items.add(ChapterWordCountItem(chapterId, title, delta))
            }
            saveToday(items)
        }
    }

    /** 今日有字数变动的章节，按字数降序。 */
    fun items(): List<ChapterWordCountItem> {
        synchronized(lock) {
            return loadToday().filter { it.words != 0 }.sortedByDescending { it.words }
        }
    }

    /** 今日章节字数合计。 */
    fun total(): Int {
        synchronized(lock) {
            return loadToday().sumOf { it.words }
        }
    }

    private companion object {
        const val KEY_DATE = "date"
        const val KEY_ITEMS = "items"
    }
}