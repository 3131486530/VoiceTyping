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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import java.util.Locale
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

/**
 * 正文排版设置快照，字段与 [SettingsStore] 一一对应。
 * 界面改动后整体回写，编辑器按快照重新排版。
 */
data class LayoutOptions(
    val letterSpacingSp: Float = SettingsStore.DEFAULT_LETTER_SPACING,
    val topMarginPercent: Float = SettingsStore.DEFAULT_TOP_MARGIN,
    val horizontalMarginPercent: Float = SettingsStore.DEFAULT_HORIZONTAL_MARGIN,
    val bottomMarginPercent: Float = SettingsStore.DEFAULT_BOTTOM_MARGIN,
    val showChapterTitle: Boolean = true,
    val chapterTitleTopMarginDp: Float = 0f,
    val chapterTitleFontSizeSp: Float = SettingsStore.DEFAULT_TITLE_FONT_SIZE,
    val chapterTitleLeftAligned: Boolean = false,
    val chapterTitleColorArgb: Int = SettingsStore.DEFAULT_TITLE_COLOR,
    val scrollbarAlwaysVisible: Boolean = false,
    val focusModeEnabled: Boolean = false,
    val sentenceLeadEnabled: Boolean = false,
    val pairJumpEnabled: Boolean = true,
    val firstLineIndentEnabled: Boolean = true,
    val fullWidthSpaceIndentEnabled: Boolean = false,
    val autoBlankLineEnabled: Boolean = false,
    val quickInputVisible: Boolean = true,
) {
    /** 写回偏好，界面每次改动都会调用。 */
    fun saveTo(store: SettingsStore) {
        store.letterSpacingSp = letterSpacingSp
        store.topMarginPercent = topMarginPercent
        store.horizontalMarginPercent = horizontalMarginPercent
        store.bottomMarginPercent = bottomMarginPercent
        store.showChapterTitle = showChapterTitle
        store.chapterTitleTopMarginDp = chapterTitleTopMarginDp
        store.chapterTitleFontSize = chapterTitleFontSizeSp
        store.chapterTitleLeftAligned = chapterTitleLeftAligned
        store.chapterTitleColor = chapterTitleColorArgb
        store.scrollbarAlwaysVisible = scrollbarAlwaysVisible
        store.focusModeEnabled = focusModeEnabled
        store.sentenceLeadEnabled = sentenceLeadEnabled
        store.pairJumpEnabled = pairJumpEnabled
        store.paragraphCharIndent = firstLineIndentEnabled
        store.fullWidthSpaceIndentEnabled = fullWidthSpaceIndentEnabled
        store.paragraphBlankLine = autoBlankLineEnabled
        store.quickInputVisible = quickInputVisible
    }

    companion object {
        /** 从偏好读取当前排版。 */
        fun load(store: SettingsStore) = LayoutOptions(
            letterSpacingSp = store.letterSpacingSp,
            topMarginPercent = store.topMarginPercent,
            horizontalMarginPercent = store.horizontalMarginPercent,
            bottomMarginPercent = store.bottomMarginPercent,
            showChapterTitle = store.showChapterTitle,
            chapterTitleTopMarginDp = store.chapterTitleTopMarginDp,
            chapterTitleFontSizeSp = store.chapterTitleFontSize,
            chapterTitleLeftAligned = store.chapterTitleLeftAligned,
            chapterTitleColorArgb = store.chapterTitleColor,
            scrollbarAlwaysVisible = store.scrollbarAlwaysVisible,
            focusModeEnabled = store.focusModeEnabled,
            sentenceLeadEnabled = store.sentenceLeadEnabled,
            pairJumpEnabled = store.pairJumpEnabled,
            firstLineIndentEnabled = store.paragraphCharIndent,
            fullWidthSpaceIndentEnabled = store.fullWidthSpaceIndentEnabled,
            autoBlankLineEnabled = store.paragraphBlankLine,
            quickInputVisible = store.quickInputVisible,
        )
    }
}

/**
 * 排版设置卡片：文字、标题、段落、布局、显示与快捷输入栏开关。
 * 所有控件即时生效，改动即保存。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayoutFormatSheet(
    fontSizeSp: Float,
    lineHeightScale: Float,
    layout: LayoutOptions,
    onFontSizeChange: (Float) -> Unit,
    onLineHeightChange: (Float) -> Unit,
    onLayoutChange: (LayoutOptions) -> Unit,
    onResetTitleFormat: () -> Unit,
    onDismiss: () -> Unit,
) {
    fun update(block: (LayoutOptions) -> LayoutOptions) = onLayoutChange(block(layout))

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            Text("排版设置", style = MaterialTheme.typography.titleMedium)
            Text(
                "改动即时生效，只影响当前设备的显示",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()

            GroupLabel("文字")
            SliderRow(
                label = "字号",
                valueLabel = "${fontSizeSp.roundToInt()}",
                value = fontSizeSp,
                range = SettingsStore.MIN_FONT_SIZE..SettingsStore.MAX_FONT_SIZE,
                steps = 11,
                onValueChange = onFontSizeChange,
            )
            SliderRow(
                label = "字间距",
                valueLabel = String.format(Locale.US, "%.1f", layout.letterSpacingSp),
                value = layout.letterSpacingSp,
                range = SettingsStore.MIN_LETTER_SPACING..SettingsStore.MAX_LETTER_SPACING,
                steps = 19,
                onValueChange = { value ->
                    update { it.copy(letterSpacingSp = value) }
                },
            )
            SwitchRow(
                label = "句子首字加粗放大",
                checked = layout.sentenceLeadEnabled,
                onCheckedChange = { value ->
                    update { it.copy(sentenceLeadEnabled = value) }
                },
            )
            Text(
                "每句第一个字加粗并放大一档，逗号顿号等分句处同样另起一句；标题与代码块不受影响",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            SwitchRow(
                label = "成对符号回车跳出",
                checked = layout.pairJumpEnabled,
                onCheckedChange = { value ->
                    update { it.copy(pairJumpEnabled = value) }
                },
            )
            Text(
                "在引号、括号中间按回车时不换行，光标直接跳到右符号之后；符号里写了内容也能跳出",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )

            GroupLabel("标题")
            SwitchRow(
                label = "显示章节标题",
                checked = layout.showChapterTitle,
                onCheckedChange = { value -> update { it.copy(showChapterTitle = value) } },
            )
            if (layout.showChapterTitle) {
                SliderRow(
                    label = "标题顶边距",
                    valueLabel = "${layout.chapterTitleTopMarginDp.roundToInt()} dp",
                    value = layout.chapterTitleTopMarginDp,
                    range = 0f..50f,
                    steps = 49,
                    onValueChange = { value ->
                        update { it.copy(chapterTitleTopMarginDp = value) }
                    },
                )
            }
            SliderRow(
                label = "标题字号",
                valueLabel = "${layout.chapterTitleFontSizeSp.roundToInt()}",
                value = layout.chapterTitleFontSizeSp,
                range = SettingsStore.MIN_TITLE_FONT_SIZE..SettingsStore.MAX_TITLE_FONT_SIZE,
                steps = 35,
                onValueChange = { value ->
                    update { it.copy(chapterTitleFontSizeSp = value) }
                },
            )
            Text(
                "标题对齐",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !layout.chapterTitleLeftAligned,
                    onClick = { update { it.copy(chapterTitleLeftAligned = false) } },
                    label = { Text("居中") },
                )
                FilterChip(
                    selected = layout.chapterTitleLeftAligned,
                    onClick = { update { it.copy(chapterTitleLeftAligned = true) } },
                    label = { Text("向左") },
                )
            }
            Text(
                "标题颜色",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                titleColorOptions.forEach { option ->
                    val selected = option == layout.chapterTitleColorArgb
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
                            .clickable {
                                update { it.copy(chapterTitleColorArgb = option) }
                            },
                    )
                }
            }
            Text(
                "首个色块为跟随主题",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onResetTitleFormat) { Text("恢复默认标题格式") }
            }

            Divider()
            GroupLabel("段落")
            SliderRow(
                label = "行间距",
                valueLabel = String.format(Locale.US, "%.1f 倍", lineHeightScale),
                value = lineHeightScale,
                range = SettingsStore.MIN_LINE_HEIGHT..SettingsStore.MAX_LINE_HEIGHT,
                steps = 19,
                onValueChange = onLineHeightChange,
            )
            SwitchRow(
                label = "首行缩进",
                checked = layout.firstLineIndentEnabled,
                onCheckedChange = { value ->
                    update { it.copy(firstLineIndentEnabled = value) }
                },
            )
            SwitchRow(
                label = "使用空格缩进",
                checked = layout.fullWidthSpaceIndentEnabled,
                enabled = layout.firstLineIndentEnabled,
                onCheckedChange = { value ->
                    update { it.copy(fullWidthSpaceIndentEnabled = value) }
                },
            )
            Text(
                "打开后整理正文时用全角空格缩进，关闭用制表符",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            SwitchRow(
                label = "自动空行",
                checked = layout.autoBlankLineEnabled,
                onCheckedChange = { value ->
                    update { it.copy(autoBlankLineEnabled = value) }
                },
            )

            Divider()
            GroupLabel("布局")
            SwitchRow(
                label = "滚动条常驻",
                checked = layout.scrollbarAlwaysVisible,
                onCheckedChange = { value ->
                    update { it.copy(scrollbarAlwaysVisible = value) }
                },
            )
            SliderRow(
                label = "顶边距",
                valueLabel = "${layout.topMarginPercent.roundToInt()}%",
                value = layout.topMarginPercent,
                range = 0f..50f,
                steps = 49,
                onValueChange = { value -> update { it.copy(topMarginPercent = value) } },
            )
            SliderRow(
                label = "左右边距",
                valueLabel = String.format(
                    Locale.US,
                    "%.1f%%",
                    layout.horizontalMarginPercent,
                ),
                value = layout.horizontalMarginPercent,
                range = 0f..40f,
                steps = 39,
                onValueChange = { value -> update { it.copy(horizontalMarginPercent = value) } },
            )
            SliderRow(
                label = "底边距",
                valueLabel = "${layout.bottomMarginPercent.roundToInt()}%",
                value = layout.bottomMarginPercent,
                range = 0f..100f,
                steps = 49,
                onValueChange = { value -> update { it.copy(bottomMarginPercent = value) } },
            )

            Divider()
            GroupLabel("显示")
            SwitchRow(
                label = "专注模式",
                checked = layout.focusModeEnabled,
                onCheckedChange = { value ->
                    update { it.copy(focusModeEnabled = value) }
                },
            )
            Text(
                "只保留当前段落清晰，其余正文淡化",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Divider()
            GroupLabel("输入")
            SwitchRow(
                label = "符号栏默认展开",
                checked = layout.quickInputVisible,
                onCheckedChange = { value ->
                    update { it.copy(quickInputVisible = value) }
                },
            )
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text("完成")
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
            Button(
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
private fun GroupLabel(text: String) {
    Row(
        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 3.dp, height = 14.dp)
                .background(MaterialTheme.colorScheme.primary),
        )
        Text(text, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun Divider() {
    Spacer(Modifier.height(12.dp))
    HorizontalDivider()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                valueLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        val safeValue = value.coerceIn(range.start, range.endInclusive)
        val sliderState = rememberSliderState(
            value = safeValue,
            steps = steps,
            trackRange = range,
        )
        LaunchedEffect(safeValue) {
            if (sliderState.value != safeValue) sliderState.value = safeValue
        }
        Slider(state = sliderState, onValueChange = onValueChange)
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}