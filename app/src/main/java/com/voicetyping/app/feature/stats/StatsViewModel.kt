package com.voicetyping.app.feature.stats

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voicetyping.app.data.BookMeta
import com.voicetyping.app.data.BookStore
import com.voicetyping.app.data.ChapterWordCountItem
import com.voicetyping.app.data.ChapterWordCountStore
import com.voicetyping.app.data.DailyStat
import com.voicetyping.app.data.OverviewStats
import com.voicetyping.app.data.SettingsStore
import com.voicetyping.app.data.WritingStatsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** 创作趋势区间：本周（周一到今天）/ 本月（月初到今天）。 */
enum class ChartRangeMode { WEEK, MONTH }

data class StatsUiState(
    val loading: Boolean = true,
    val books: List<BookMeta> = emptyList(),
    val selectedBookId: String = "",
    val selectedDate: LocalDate = LocalDate.now(),
    val calendarMonth: YearMonth = YearMonth.now(),
    val rangeMode: ChartRangeMode = ChartRangeMode.WEEK,
    val includePasteWords: Boolean = true,
    val chapterWordCountEnabled: Boolean = false,
    val idleThresholdSeconds: Int = SettingsStore.DEFAULT_IDLE_THRESHOLD_SECONDS,
    val selectedDateStat: DailyStat = DailyStat(LocalDate.now()),
    val consecutiveDays: Int = 0,
    val calendarStats: List<DailyStat> = emptyList(),
    val chartStats: List<DailyStat> = emptyList(),
    val overview: OverviewStats = OverviewStats(),
    val chapterItems: List<ChapterWordCountItem> = emptyList(),
    val chapterTotal: Int = 0,
)

class StatsViewModel(app: Application) : AndroidViewModel(app) {

    private val statsStore = WritingStatsStore(app)
    private val chapterWordStore = ChapterWordCountStore(app)
    private val bookStore = BookStore(app)
    private val settings = SettingsStore(app)

    private val _state = MutableStateFlow(
        StatsUiState(
            selectedDate = LocalDate.now(),
            calendarMonth = YearMonth.now(),
            includePasteWords = settings.statsIncludePasteWords,
            chapterWordCountEnabled = settings.statsChapterWordCountEnabled,
            idleThresholdSeconds = settings.statsIdleThresholdSeconds,
        )
    )
    val state: StateFlow<StatsUiState> = _state.asStateFlow()

    fun refresh() {
        _state.value = _state.value.copy(loading = true)
        viewModelScope.launch {
            val snapshot = withContext(Dispatchers.IO) { loadSnapshot(_state.value) }
            _state.value = snapshot
        }
    }

    fun setSelectedBook(bookId: String) {
        _state.value = _state.value.copy(selectedBookId = bookId, loading = true)
        refresh()
    }

    fun setSelectedDate(date: LocalDate) {
        _state.value = _state.value.copy(selectedDate = date, loading = true)
        refresh()
    }

    fun backToToday() {
        val today = LocalDate.now()
        _state.value = _state.value.copy(
            selectedDate = today,
            calendarMonth = YearMonth.from(today),
            loading = true,
        )
        refresh()
    }

    fun changeCalendarMonth(delta: Long) {
        val month = _state.value.calendarMonth.plusMonths(delta)
        _state.value = _state.value.copy(calendarMonth = month, loading = true)
        refresh()
    }

    fun setRangeMode(mode: ChartRangeMode) {
        _state.value = _state.value.copy(rangeMode = mode, loading = true)
        refresh()
    }

    fun setIncludePasteWords(value: Boolean) {
        settings.statsIncludePasteWords = value
        _state.value = _state.value.copy(includePasteWords = value, loading = true)
        refresh()
    }

    fun setChapterWordCountEnabled(value: Boolean) {
        settings.statsChapterWordCountEnabled = value
        _state.value = _state.value.copy(chapterWordCountEnabled = value, loading = true)
        refresh()
    }

    fun setIdleThresholdSeconds(seconds: Int) {
        val coerced = seconds.coerceIn(
            SettingsStore.MIN_IDLE_THRESHOLD_SECONDS,
            SettingsStore.MAX_IDLE_THRESHOLD_SECONDS,
        )
        settings.statsIdleThresholdSeconds = coerced
        _state.value = _state.value.copy(idleThresholdSeconds = coerced)
    }

    private suspend fun loadSnapshot(current: StatsUiState): StatsUiState {
        val books = runCatching {
            bookStore.listBooks().sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())

        // 选中的书籍可能已被移入回收站，此时回落到「全部书籍」
        val bookId = current.selectedBookId.takeIf { id -> books.any { it.id == id } } ?: ""

        val selectedStat = runCatching { statsStore.dailyStat(bookId, current.selectedDate) }
            .getOrDefault(DailyStat(current.selectedDate))
        val streak = runCatching { statsStore.consecutiveDays(bookId) }.getOrDefault(0)
        val calendar = runCatching { statsStore.monthlyStats(bookId, current.calendarMonth) }
            .getOrDefault(emptyList())
        val overview = runCatching { statsStore.overview(bookId) }.getOrDefault(OverviewStats())
        val chapterItems = if (current.chapterWordCountEnabled) {
            runCatching { chapterWordStore.items() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        return current.copy(
            loading = false,
            books = books,
            selectedBookId = bookId,
            selectedDateStat = selectedStat,
            consecutiveDays = streak,
            calendarStats = calendar,
            chartStats = chartStats(bookId, current.rangeMode),
            overview = overview,
            chapterItems = chapterItems,
            chapterTotal = chapterItems.sumOf { it.words },
        )
    }

    /** 本周从周一计到今天，本月从月初计到今天。 */
    private fun chartStats(bookId: String, mode: ChartRangeMode): List<DailyStat> {
        val today = LocalDate.now()
        val start = when (mode) {
            ChartRangeMode.WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            ChartRangeMode.MONTH -> today.withDayOfMonth(1)
        }
        return runCatching { statsStore.dailyStatsForRange(bookId, start, today) }
            .getOrDefault(emptyList())
    }
}