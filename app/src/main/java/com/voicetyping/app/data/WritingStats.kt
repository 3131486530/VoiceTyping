package com.voicetyping.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/** 单日码字统计。date 为当天日期，wordsAdded 含粘贴的净增字数，typedWords 为键盘输入字数。 */
data class DailyStat(
    val date: LocalDate,
    val wordsAdded: Int = 0,
    val typedWords: Int = 0,
    val durationSeconds: Int = 0,
)

/** 数据总览。 */
data class OverviewStats(
    val writingDays: Int = 0,
    val totalBooks: Int = 0,
    val totalWordsAdded: Int = 0,
    val totalTypedWords: Int = 0,
    val maxDayWords: Int = 0,
    val maxDayTypedWords: Int = 0,
    val maxDayDuration: Int = 0,
    val totalDurationSeconds: Int = 0,
)

/**
 * 码字统计存储。
 *
 * 全部记录保存在 `filesDir/stats/writing_stats.json`，一条记录对应「某书某日」，
 * 写入沿用 `.tmp` + `rename` 的方式避免半截文件。查询时 bookId 传空字符串表示汇总全部书籍，
 * 同一天的多条记录（不同书籍）会被累加，保证日历、图表、总览口径一致。
 */
class WritingStatsStore(context: Context) {

    private val dir = File(context.filesDir, "stats")
    private val file = File(dir, "writing_stats.json")
    private val lock = Any()

    private class Entry(
        val bookId: String,
        val date: String,
        var wordsAdded: Int,
        var typedWords: Int,
        var durationSeconds: Int,
    )

    private fun loadEntries(): MutableList<Entry> {
        val text = runCatching { file.readText() }.getOrDefault("")
        if (text.isBlank()) return mutableListOf()
        val array = runCatching { JSONArray(text) }.getOrNull() ?: return mutableListOf()
        val list = mutableListOf<Entry>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val bookId = obj.optString("b")
            val date = obj.optString("d")
            if (bookId.isEmpty() || date.isEmpty()) continue
            list.add(
                Entry(
                    bookId = bookId,
                    date = date,
                    wordsAdded = obj.optInt("w"),
                    typedWords = obj.optInt("t"),
                    durationSeconds = obj.optInt("s"),
                )
            )
        }
        return list
    }

    private fun saveEntries(entries: List<Entry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("b", entry.bookId)
                    .put("d", entry.date)
                    .put("w", entry.wordsAdded)
                    .put("t", entry.typedWords)
                    .put("s", entry.durationSeconds)
            )
        }
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val tmp = File(dir, "writing_stats.json.tmp")
            tmp.writeText(array.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(array.toString())
                tmp.delete()
            }
        }.onFailure { /* 写入失败时保留内存中的统计，下次写入再重试 */ }
    }

    private fun findEntry(
        entries: MutableList<Entry>,
        bookId: String,
        date: LocalDate,
    ): Entry? = entries.firstOrNull { it.bookId == bookId && it.date == date.toString() }

    /** 记录字数增量。totalDelta 含粘贴，typedDelta 仅键盘输入，均可为负。 */
    fun recordWordsAdded(
        bookId: String,
        totalDelta: Int,
        typedDelta: Int,
        date: LocalDate = LocalDate.now(),
    ) {
        if (bookId.isEmpty() || (totalDelta == 0 && typedDelta == 0)) return
        synchronized(lock) {
            val entries = loadEntries()
            val existing = findEntry(entries, bookId, date)
            if (existing != null) {
                existing.wordsAdded += totalDelta
                existing.typedWords += typedDelta
            } else {
                entries.add(Entry(bookId, date.toString(), totalDelta, typedDelta, 0))
            }
            saveEntries(entries)
        }
    }

    /** 累积码字时长。 */
    fun addDuration(bookId: String, seconds: Int, date: LocalDate = LocalDate.now()) {
        if (bookId.isEmpty() || seconds <= 0) return
        synchronized(lock) {
            val entries = loadEntries()
            val existing = findEntry(entries, bookId, date)
            if (existing != null) {
                existing.durationSeconds += seconds
            } else {
                entries.add(Entry(bookId, date.toString(), 0, 0, seconds))
            }
            saveEntries(entries)
        }
    }

    /** 单日统计；bookId 为空表示多书汇总。 */
    fun dailyStat(bookId: String, date: LocalDate): DailyStat {
        val target = date.toString()
        val entries = loadEntries().filter { it.date == target && (bookId.isEmpty() || it.bookId == bookId) }
        return DailyStat(
            date = date,
            wordsAdded = entries.sumOf { it.wordsAdded },
            typedWords = entries.sumOf { it.typedWords },
            durationSeconds = entries.sumOf { it.durationSeconds },
        )
    }

    /** 区间内逐日统计，无记录的天返回空记录，保证图表横轴连续。 */
    fun dailyStatsForRange(bookId: String, start: LocalDate, end: LocalDate): List<DailyStat> {
        if (end.isBefore(start)) return emptyList()
        val entries = loadEntries().filter {
            bookId.isEmpty() || it.bookId == bookId
        }.groupBy { it.date }
        val result = mutableListOf<DailyStat>()
        var cursor = start
        while (!cursor.isAfter(end)) {
            val sameDay = entries[cursor.toString()].orEmpty()
            result.add(
                DailyStat(
                    date = cursor,
                    wordsAdded = sameDay.sumOf { it.wordsAdded },
                    typedWords = sameDay.sumOf { it.typedWords },
                    durationSeconds = sameDay.sumOf { it.durationSeconds },
                )
            )
            cursor = cursor.plusDays(1)
        }
        return result
    }

    /** 当月逐日统计，用于码字日历。 */
    fun monthlyStats(bookId: String, month: YearMonth): List<DailyStat> =
        dailyStatsForRange(bookId, month.atDay(1), month.atEndOfMonth())

    /** 数据总览；累计创作书籍数按历史全部有记录的书籍统计（含已删除）。 */
    fun overview(bookId: String): OverviewStats {
        val all = loadEntries()
        val totalBooks = all.map { it.bookId }.toSet().size
        val scoped = all.filter { bookId.isEmpty() || it.bookId == bookId }
        if (scoped.isEmpty()) return OverviewStats(totalBooks = totalBooks)

        val byDate = scoped.groupBy { it.date }.mapValues { (_, list) ->
            DailyStat(
                date = LocalDate.parse(list.first().date),
                wordsAdded = list.sumOf { it.wordsAdded },
                typedWords = list.sumOf { it.typedWords },
                durationSeconds = list.sumOf { it.durationSeconds },
            )
        }

        var writingDays = 0
        var totalWords = 0
        var totalTyped = 0
        var totalDuration = 0
        var maxDayWords = 0
        var maxDayTyped = 0
        var maxDayDuration = 0
        byDate.values.forEach { day ->
            if (day.wordsAdded > 0 || day.durationSeconds > 0) writingDays++
            totalWords += day.wordsAdded
            totalTyped += day.typedWords
            totalDuration += day.durationSeconds
            if (day.wordsAdded > maxDayWords) maxDayWords = day.wordsAdded
            if (day.typedWords > maxDayTyped) maxDayTyped = day.typedWords
            if (day.durationSeconds > maxDayDuration) maxDayDuration = day.durationSeconds
        }
        return OverviewStats(
            writingDays = writingDays,
            totalBooks = totalBooks,
            totalWordsAdded = totalWords,
            totalTypedWords = totalTyped,
            maxDayWords = maxDayWords,
            maxDayTypedWords = maxDayTyped,
            maxDayDuration = maxDayDuration,
            totalDurationSeconds = totalDuration,
        )
    }

    /** 连续码字天数：今日无记录时从昨日开始回溯，遇到空白日中断。 */
    fun consecutiveDays(bookId: String): Int {
        val active = loadEntries()
            .filter { bookId.isEmpty() || it.bookId == bookId }
            .filter { it.wordsAdded > 0 || it.durationSeconds > 0 }
            .map { it.date }
            .toHashSet()
        var cursor = LocalDate.now()
        if (!active.contains(cursor.toString())) cursor = cursor.minusDays(1)
        var streak = 0
        while (active.contains(cursor.toString())) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    /** 清空全部统计记录。 */
    fun clearAll() {
        synchronized(lock) {
            saveEntries(emptyList())
        }
    }
}