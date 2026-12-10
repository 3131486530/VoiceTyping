package com.voicetyping.app.feature.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.voicetyping.app.data.DailyStat
import com.voicetyping.app.data.OverviewStats
import com.voicetyping.app.ui.formatDurationAxis
import com.voicetyping.app.ui.formatDurationText
import com.voicetyping.app.ui.formatStatWordCount
import com.voicetyping.app.ui.formatStatWordCountShort
import java.time.LocalDate

/** 码字统计页：书籍筛选 + 今日数据 + 码字日历 + 创作趋势 + 数据总览。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    onBack: () -> Unit,
    viewModel: StatsViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showSettings by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.refresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("码字统计") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (state.loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp).padding(end = 4.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Outlined.Tune, contentDescription = "统计设置")
                    }
                    IconButton(onClick = viewModel::refresh) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                BookFilterRow(
                    books = state.books.map { it.id to it.title },
                    selectedBookId = state.selectedBookId,
                    onSelect = viewModel::setSelectedBook,
                )
            }
            item {
                TodayStatsCard(
                    stat = state.selectedDateStat,
                    consecutiveDays = state.consecutiveDays,
                    includePasteWords = state.includePasteWords,
                )
            }
            if (state.chapterWordCountEnabled) {
                item {
                    TodayChapterWordCountCard(
                        total = state.chapterTotal,
                        items = state.chapterItems.map { it.title.ifBlank { "未命名章节" } to it.words },
                    )
                }
            }
            item {
                WritingCalendar(
                    month = state.calendarMonth,
                    stats = state.calendarStats,
                    selectedDate = state.selectedDate,
                    includePasteWords = state.includePasteWords,
                    onSelect = viewModel::setSelectedDate,
                    onPreviousMonth = { viewModel.changeCalendarMonth(-1) },
                    onNextMonth = { viewModel.changeCalendarMonth(1) },
                    onBackToToday = viewModel::backToToday,
                )
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "创作趋势",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(12.dp))
                    FilterChip(
                        selected = state.rangeMode == ChartRangeMode.WEEK,
                        onClick = { viewModel.setRangeMode(ChartRangeMode.WEEK) },
                        label = { Text("本周") },
                        colors = FilterChipDefaults.filterChipColors(),
                    )
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = state.rangeMode == ChartRangeMode.MONTH,
                        onClick = { viewModel.setRangeMode(ChartRangeMode.MONTH) },
                        label = { Text("本月") },
                        colors = FilterChipDefaults.filterChipColors(),
                    )
                }
            }
            item {
                StatsChartCard(
                    title = "创作字数统计",
                    icon = Icons.Outlined.Insights,
                    stats = state.chartStats,
                    color = MaterialTheme.colorScheme.primary,
                    valueOf = { if (state.includePasteWords) it.wordsAdded else it.typedWords },
                    axisFormatter = { formatStatWordCountShort(it) },
                    summary = wordSummary(state.chartStats, state.includePasteWords),
                )
            }
            item {
                StatsChartCard(
                    title = "创作时长统计",
                    icon = Icons.Outlined.Timeline,
                    stats = state.chartStats,
                    color = MaterialTheme.colorScheme.tertiary,
                    valueOf = { it.durationSeconds },
                    axisFormatter = { formatDurationAxis(it) },
                    summary = durationSummary(state.chartStats),
                )
            }
            item {
                OverviewCard(
                    stats = state.overview,
                    includePasteWords = state.includePasteWords,
                )
            }
        }
    }

    if (showSettings) {
        StatsSettingsDialog(
            includePasteWords = state.includePasteWords,
            chapterWordCountEnabled = state.chapterWordCountEnabled,
            idleThresholdSeconds = state.idleThresholdSeconds,
            onIncludePasteWordsChange = viewModel::setIncludePasteWords,
            onChapterWordCountChange = viewModel::setChapterWordCountEnabled,
            onIdleThresholdChange = viewModel::setIdleThresholdSeconds,
            onDismiss = { showSettings = false },
        )
    }
}

/** 书籍筛选下拉：默认「全部书籍」，选中后所有区块联动。 */
@Composable
private fun BookFilterRow(
    books: List<Pair<String, String>>,
    selectedBookId: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedTitle = books.firstOrNull { it.first == selectedBookId }?.second

    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = selectedTitle ?: "全部书籍",
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.Outlined.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("全部书籍") },
                trailingIcon = {
                    if (selectedBookId.isEmpty()) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                },
                onClick = {
                    expanded = false
                    onSelect("")
                },
            )
            books.forEach { (id, title) ->
                DropdownMenuItem(
                    text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = {
                        if (id == selectedBookId) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(id)
                    },
                )
            }
        }
    }
}

/** 今日/选中日数据卡片：字数、时长、速度、连续天数。 */
@Composable
private fun TodayStatsCard(
    stat: DailyStat,
    consecutiveDays: Int,
    includePasteWords: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val today = LocalDate.now()
    val isTodaySelected = stat.date == today
    val words = if (includePasteWords) stat.wordsAdded else stat.typedWords
    val hours = stat.durationSeconds / 3600f
    val speed = if (hours > 0f) (stat.typedWords / hours).toInt() else 0

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Insights,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isTodaySelected) "今日数据" else "${stat.date.monthValue}月${stat.date.dayOfMonth}日数据",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row {
                Icon(
                    Icons.Outlined.TextFields,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(26.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "码字字数",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Text(
                        text = formatStatWordCount(words),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary,
                    )
                    val note = wordCountNote(stat, isTodaySelected, includePasteWords)
                    if (note.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = note,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
            MetricRow(
                label = "码字时长",
                value = formatDurationText(stat.durationSeconds),
                icon = Icons.Outlined.Timer,
            )
            MetricRow(
                label = "码字速度",
                value = if (stat.durationSeconds > 0) "$speed 字/时" else "—",
                icon = Icons.Outlined.Speed,
            )
            MetricRow(
                label = if (isTodaySelected) "连续码字" else "当前连续",
                value = "$consecutiveDays 天",
                icon = Icons.Outlined.LocalFireDepartment,
            )
        }
    }
}

@Composable
private fun MetricRow(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** 今日章节字数卡片：只展示当天有字数变动的章节。 */
@Composable
private fun TodayChapterWordCountCard(total: Int, items: List<Pair<String, Int>>) {
    val colors = MaterialTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.CalendarMonth,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("今日章节字数", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatStatWordCount(total),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                )
            }
            if (items.isEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "今天还没有章节字数变化",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                Spacer(Modifier.height(6.dp))
                items.forEach { (title, words) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = formatStatWordCount(words),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** 数据总览：累计创作数据，两列网格。 */
@Composable
private fun OverviewCard(stats: OverviewStats, includePasteWords: Boolean) {
    val colors = MaterialTheme.colorScheme
    val totalWords = if (includePasteWords) stats.totalWordsAdded else stats.totalTypedWords
    val dailyAverage = if (stats.writingDays > 0) totalWords / stats.writingDays else 0
    val items = listOf(
        Triple("创作天数", "${stats.writingDays} 天", Icons.Outlined.CalendarMonth),
        Triple("累计创作", "${stats.totalBooks} 本", Icons.Outlined.DataUsage),
        Triple("累计字数", formatStatWordCount(totalWords), Icons.Outlined.TextFields),
        Triple("累计时长", formatDurationText(stats.totalDurationSeconds), Icons.Outlined.Schedule),
        Triple("单日最高码字", formatStatWordCount(stats.maxDayWords), Icons.AutoMirrored.Outlined.TrendingUp),
        Triple("单日最高时长", formatDurationText(stats.maxDayDuration), Icons.Outlined.Timer),
        Triple("日均字数", formatStatWordCount(dailyAverage), Icons.Outlined.Equalizer),
    )

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.DataUsage,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("数据总览", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            items.chunked(2).forEach { rowItems ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    rowItems.forEach { (label, value, icon) ->
                        Column(
                            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = value,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                    if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (stats.writingDays == 0 && stats.totalWordsAdded == 0 && stats.totalDurationSeconds == 0) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "开始码字后，这里会自动累积创作天数、累计字数与累计时长",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.outline,
                )
            }
        }
    }
}

/** 字数构成说明：区分键盘输入与粘贴，并解释为空或已排除粘贴的情况。 */
private fun wordCountNote(stat: DailyStat, isTodaySelected: Boolean, includePasteWords: Boolean): String {
    if (stat.wordsAdded == 0 && stat.typedWords == 0) {
        return if (isTodaySelected) "今天还没有码字记录" else "这一天没有码字记录"
    }
    if (stat.wordsAdded < 0) {
        val deleted = formatStatWordCountShort(-stat.wordsAdded)
        return if (isTodaySelected) "今日删减多于新增，净减 $deleted 字" else "这一天删减多于新增，净减 $deleted 字"
    }
    if (!includePasteWords) return "已排除粘贴字数，仅统计键盘输入"
    val pasteWords = stat.wordsAdded - stat.typedWords
    return if (pasteWords > 0) {
        "键盘输入 ${formatStatWordCountShort(stat.typedWords)} 字 · 粘贴 $pasteWords 字"
    } else {
        "全部为键盘输入"
    }
}

/** 区间字数摘要：合计、日均、峰值、有效天数。 */
private fun wordSummary(stats: List<DailyStat>, includePasteWords: Boolean): String {
    if (stats.isEmpty()) return ""
    var total = 0
    var peak = 0
    var activeDays = 0
    stats.forEach { stat ->
        val value = if (includePasteWords) stat.wordsAdded else stat.typedWords
        total += value
        if (value > 0) activeDays++
        if (value > peak) peak = value
    }
    if (total == 0) return ""
    return "合计 ${formatStatWordCount(total)}" +
        " · 日均 ${formatStatWordCount(total / stats.size)}" +
        " · 最高 ${formatStatWordCount(peak)}" +
        " · 有效 $activeDays 天"
}

/** 区间时长摘要：合计、日均、最长单日。 */
private fun durationSummary(stats: List<DailyStat>): String {
    if (stats.isEmpty()) return ""
    var total = 0
    var peak = 0
    stats.forEach { stat ->
        total += stat.durationSeconds
        if (stat.durationSeconds > peak) peak = stat.durationSeconds
    }
    if (total == 0) return ""
    return "合计 ${formatDurationText(total)}" +
        " · 日均 ${formatDurationText(total / stats.size)}" +
        " · 最长 ${formatDurationText(peak)}"
}