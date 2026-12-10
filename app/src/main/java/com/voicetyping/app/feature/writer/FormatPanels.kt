package com.voicetyping.app.feature.writer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.voicetyping.app.data.SettingsStore
import kotlin.math.roundToInt

/** 章节标题可选颜色，第一个为跟随主题。 */
private val titleColorOptions = listOf(
    0,
    0xFF1B1B1B.toInt(),
    0xFF5B4636.toInt(),
    0xFF8C6D46.toInt(),
    0xFF2E5C8A.toInt(),
    0xFF3F7A5A.toInt(),
    0xFFA03A3A.toInt(),
    0xFF6A4C93.toInt(),
)

/** 章节标题格式面板：字号、对齐、颜色与恢复默认。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterTitleFormatSheet(
    fontSizeSp: Float,
    leftAligned: Boolean,
    colorArgb: Int,
    onFontSizeChange: (Float) -> Unit,
    onAlignChange: (Boolean) -> Unit,
    onColorChange: (Int) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("章节标题格式", style = MaterialTheme.typography.titleMedium)
            Text(
                "设置只影响当前作品的章节标题，正文排版不受影响",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("字体大小", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${fontSizeSp.roundToInt()}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            val sliderState = rememberSliderState(
                value = fontSizeSp,
                steps = 35,
                trackRange = SettingsStore.MIN_TITLE_FONT_SIZE..SettingsStore.MAX_TITLE_FONT_SIZE,
            )
            LaunchedEffect(fontSizeSp) {
                if (sliderState.value != fontSizeSp) sliderState.value = fontSizeSp
            }
            Slider(state = sliderState, onValueChange = onFontSizeChange)
            Spacer(Modifier.height(4.dp))
            HorizontalDivider()

            Text(
                "对齐",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !leftAligned,
                    onClick = { onAlignChange(false) },
                    label = { Text("居中") },
                )
                FilterChip(
                    selected = leftAligned,
                    onClick = { onAlignChange(true) },
                    label = { Text("向左") },
                )
            }
            Spacer(Modifier.height(4.dp))
            HorizontalDivider()

            Text(
                "颜色",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                titleColorOptions.forEach { option ->
                    val selected = option == colorArgb
                    val fill = if (option == 0) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        Color(option)
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(fill)
                            .border(
                                BorderStroke(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                                CircleShape,
                            )
                            .clickable { onColorChange(option) },
                    )
                }
            }
            Text(
                "首个色块为跟随主题",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(4.dp))
            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onReset) { Text("恢复默认设置") }
            }
        }
    }
}

/** 段落整理面板：断行规则、段落排版与立即整理。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ParagraphFormatSheet(
    store: SettingsStore,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
) {
    var breakEnabled by remember { mutableStateOf(store.paragraphBreakEnabled) }
    var marks by remember { mutableStateOf(store.paragraphBreakMarks) }
    var reflow by remember { mutableStateOf(store.paragraphReflowEnabled) }
    var charIndent by remember { mutableStateOf(store.paragraphCharIndent) }
    var blankLine by remember { mutableStateOf(store.paragraphBlankLine) }
    var customMark by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("段落整理", style = MaterialTheme.typography.titleMedium)
            Text(
                "把语音码字堆在一起的正文按句末标点断开，并统一段落排版",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()

            Text(
                "断行规则",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
            )
            SwitchRow(
                label = "句末标点后换行",
                checked = breakEnabled,
                onCheckedChange = {
                    breakEnabled = it
                    store.paragraphBreakEnabled = it
                },
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ParagraphFormatter.BREAK_MARK_OPTIONS.take(5).forEach { mark ->
                        FilterChip(
                            selected = marks.contains(mark),
                            onClick = {
                                val next = if (marks.contains(mark)) {
                                    marks.replace(mark, "")
                                } else {
                                    marks + mark
                                }
                                marks = next
                                store.paragraphBreakMarks = next
                            },
                            label = { Text(mark) },
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ParagraphFormatter.BREAK_MARK_OPTIONS.drop(5).forEach { mark ->
                    FilterChip(
                        selected = marks.contains(mark),
                        onClick = {
                            val next = if (marks.contains(mark)) {
                                marks.replace(mark, "")
                            } else {
                                marks + mark
                            }
                            marks = next
                            store.paragraphBreakMarks = next
                        },
                        label = { Text(mark) },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = customMark,
                    onValueChange = { input ->
                        customMark = input.filterNot { it.isWhitespace() }
                    },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("自定义断行符号") },
                    placeholder = { Text("如 ，、") },
                )
                TextButton(
                    onClick = {
                        val chars = customMark
                            .filterNot { it.isWhitespace() }
                            .filterNot { marks.contains(it) }
                        if (chars.isNotEmpty()) {
                            marks = marks + chars
                            store.paragraphBreakMarks = marks
                        }
                        customMark = ""
                    },
                ) { Text("添加") }
            }
            Spacer(Modifier.height(6.dp))
            SwitchRow(
                label = "忽略原有换行，整篇重排",
                checked = reflow,
                onCheckedChange = {
                    reflow = it
                    store.paragraphReflowEnabled = it
                },
            )
            Spacer(Modifier.height(4.dp))
            HorizontalDivider()

            Text(
                "段落排版",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
            )
            SwitchRow(
                label = "段首缩进两个字符",
                checked = charIndent,
                onCheckedChange = {
                    charIndent = it
                    store.paragraphCharIndent = it
                },
            )
            Spacer(Modifier.height(6.dp))
            SwitchRow(
                label = "段落之间空一行",
                checked = blankLine,
                onCheckedChange = {
                    blankLine = it
                    store.paragraphBlankLine = it
                },
            )
            Spacer(Modifier.height(10.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))
            FilledButton(
                onClick = onApply,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("立即整理当前正文") }
            Text(
                "规则会保存，整理后光标留在原处",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}