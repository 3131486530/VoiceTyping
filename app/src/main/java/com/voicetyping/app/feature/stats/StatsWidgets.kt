package com.voicetyping.app.feature.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.voicetyping.app.data.DailyStat
import com.voicetyping.app.ui.formatStatWordCountShort
import java.time.LocalDate
import java.time.YearMonth

private val WEEKDAY_LABELS = listOf("一", "二", "三", "四", "五", "六", "日")

/** 码字日历：按月展示每日字数，选中日期联动今日数据卡片。 */
@Composable
fun WritingCalendar(
    month: YearMonth,
    stats: List<DailyStat>,
    selectedDate: LocalDate,
    includePasteWords: Boolean,
    onSelect: (LocalDate) -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onBackToToday: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val byDate = remember(stats) { stats.associateBy { it.date } }
    val today = LocalDate.now()

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${month.year} 年 ${month.monthValue} 月",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onPreviousMonth, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Outlined.ChevronLeft, contentDescription = "上个月", modifier = Modifier.size(20.dp))
                }
                TextButton(onClick = onBackToToday) { Text("今天") }
                IconButton(onClick = onNextMonth, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Outlined.ChevronRight, contentDescription = "下个月", modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                WEEKDAY_LABELS.forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))

            val firstDay = month.atDay(1)
            val offset = firstDay.dayOfWeek.value - 1
            val days = month.lengthOfMonth()
            val cellCount = offset + days
            val rows = (cellCount + 6) / 7
            var dayCounter = 1
            repeat(rows) { row ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    repeat(7) { column ->
                        val index = row * 7 + column
                        if (index < offset || dayCounter > days) {
                            Box(modifier = Modifier.weight(1f).height(46.dp))
                        } else {
                            val date = month.atDay(dayCounter)
                            dayCounter++
                            val stat = byDate[date]
                            val words = when {
                                stat == null -> 0
                                includePasteWords -> stat.wordsAdded
                                else -> stat.typedWords
                            }
                            CalendarCell(
                                date = date,
                                words = words,
                                isSelected = date == selectedDate,
                                isToday = date == today,
                                onClick = { onSelect(date) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarCell(
    date: LocalDate,
    words: Int,
    isSelected: Boolean,
    isToday: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    val background = when {
        isSelected -> colors.primary
        words > 0 -> colors.primaryContainer.copy(alpha = 0.45f)
        else -> Color.Transparent
    }
    val border = if (isToday && !isSelected) BorderStroke(1.dp, colors.primary) else null
    val textColor = if (isSelected) colors.onPrimary else colors.onSurface
    Box(
        modifier = modifier
            .height(46.dp)
            .padding(2.dp)
            .background(background, shape)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = textColor,
            )
            if (words > 0) {
                Text(
                    text = formatStatWordCountShort(words),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) colors.onPrimary else colors.primary,
                )
            }
        }
    }
}

/** 趋势图卡片：标题 + 折线图 + 区间摘要。 */
@Composable
fun StatsChartCard(
    title: String,
    icon: ImageVector,
    stats: List<DailyStat>,
    color: Color,
    valueOf: (DailyStat) -> Int,
    axisFormatter: (Int) -> String,
    summary: String,
) {
    val colors = MaterialTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            val values = stats.map(valueOf)
            val maxValue = values.maxOrNull() ?: 0
            if (stats.isEmpty() || maxValue <= 0) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "还没有码字记录",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth().height(120.dp)) {
                    Column(
                        modifier = Modifier.width(44.dp).fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(axisFormatter(maxValue), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        Text(axisFormatter(maxValue / 2), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        Text(axisFormatter(0), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    androidx.compose.foundation.Canvas(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        val gridColor = colors.outlineVariant.copy(alpha = 0.5f)
                        listOf(0f, 0.5f, 1f).forEach { ratio ->
                            val y = size.height * ratio
                            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                        }
                        if (values.size == 1) {
                            val x = size.width / 2f
                            val y = size.height * (1f - values[0].toFloat() / maxValue)
                            drawCircle(color, radius = 4f, center = Offset(x, y))
                        } else {
                            val stepX = size.width / (values.size - 1)
                            val points = values.mapIndexed { index, value ->
                                Offset(
                                    x = stepX * index,
                                    y = size.height * (1f - value.toFloat() / maxValue),
                                )
                            }
                            val linePath = Path().apply {
                                moveTo(points.first().x, points.first().y)
                                points.drop(1).forEach { lineTo(it.x, it.y) }
                            }
                            val areaPath = Path().apply {
                                moveTo(points.first().x, size.height)
                                points.forEach { lineTo(it.x, it.y) }
                                lineTo(points.last().x, size.height)
                                close()
                            }
                            drawPath(
                                path = areaPath,
                                brush = Brush.verticalGradient(
                                    listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0.02f)),
                                ),
                            )
                            drawPath(
                                path = linePath,
                                color = color,
                                style = Stroke(width = 2f, cap = StrokeCap.Round),
                            )
                            points.forEach { point ->
                                drawCircle(color, radius = 2.5f, center = point)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    val labels = listOf(
                        stats.first(),
                        stats[stats.size / 2],
                        stats.last(),
                    )
                    labels.forEachIndexed { index, stat ->
                        val alignment = when (index) {
                            0 -> TextAlign.Start
                            1 -> TextAlign.Center
                            else -> TextAlign.End
                        }
                        Text(
                            text = "${stat.date.monthValue}/${stat.date.dayOfMonth}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            textAlign = alignment,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            if (summary.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

/** 统计设置弹窗：粘贴字数、章节字数与空闲判定时间。 */
@Composable
fun StatsSettingsDialog(
    includePasteWords: Boolean,
    chapterWordCountEnabled: Boolean,
    idleThresholdSeconds: Int,
    onIncludePasteWordsChange: (Boolean) -> Unit,
    onChapterWordCountChange: (Boolean) -> Unit,
    onIdleThresholdChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("统计设置") },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        },
        text = {
            Column {
                SettingSwitchRow(
                    title = "包含粘贴字数",
                    description = "关闭后只统计键盘输入，粘贴进来的字数不再计入",
                    checked = includePasteWords,
                    onCheckedChange = onIncludePasteWordsChange,
                )
                SettingDivider()
                SettingSwitchRow(
                    title = "章节字数",
                    description = "在统计页展示今日各章节的字数变化",
                    checked = chapterWordCountEnabled,
                    onCheckedChange = onChapterWordCountChange,
                )
                SettingDivider()
                IdleThresholdRow(
                    seconds = idleThresholdSeconds,
                    onChange = onIdleThresholdChange,
                )
            }
        },
    )
}

@Composable
private fun SettingSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 0.dp),
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
    )
}

@Composable
private fun IdleThresholdRow(seconds: Int, onChange: (Int) -> Unit) {
    var text by remember(seconds) { mutableStateOf(seconds.toString()) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text("空闲判定时间", style = MaterialTheme.typography.bodyMedium)
            Text(
                text = "两次输入间隔超过该值不再计入码字时长",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedTextField(
            value = text,
            onValueChange = { value ->
                val digits = value.filter { it.isDigit() }.take(4)
                text = digits
                val parsed = digits.toIntOrNull()
                if (parsed != null && parsed in 1..3600) onChange(parsed)
            },
            singleLine = true,
            suffix = { Text("秒") },
            textStyle = MaterialTheme.typography.bodyMedium,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
                .width(96.dp)
                .onFocusChanged { focusState ->
                    if (!focusState.isFocused) {
                        val parsed = text.toIntOrNull()?.coerceIn(1, 3600) ?: 30
                        text = parsed.toString()
                        onChange(parsed)
                    }
                },
        )
    }
}