package com.voicetyping.app.feature.markdown

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

/** 工具条上的一格：显示文字 + 对应动作。 */
private data class MdToolEntry(
    val action: MdAction,
    val label: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strike: Boolean = false,
)

private val mdToolEntries = listOf(
    MdToolEntry(MdAction.Bold, "B", bold = true),
    MdToolEntry(MdAction.Italic, "I", italic = true),
    MdToolEntry(MdAction.Strike, "S", strike = true),
    MdToolEntry(MdAction.Heading1, "H1"),
    MdToolEntry(MdAction.Heading2, "H2"),
    MdToolEntry(MdAction.Heading3, "H3"),
    MdToolEntry(MdAction.OrderedList, "有序"),
    MdToolEntry(MdAction.Divider, "分隔"),
)

/**
 * 把一次格式操作直接落到输入框：改写正文 + 恢复选区 + 重算样式。
 *
 * 三件事必须在同一个 edit 事务里完成，否则文本先提交、样式下一帧再补，点完按钮会先看到一帧纯文本，
 * 视觉上就是"样式慢半拍、屏幕刷新一下"。
 */
fun applyMdAction(
    state: TextFieldState,
    action: MdAction,
    palette: MdPalette,
    tintProvider: (String) -> List<MdTextTint> = { emptyList() },
    leadStyle: SpanStyle? = null,
) {
    val current = state.text.toString()
    val result = MarkdownEditor.apply(current, state.selection, action)
    val newText = result.text
    val newSelection = TextRange(
        result.selection.start.coerceIn(0, newText.length),
        result.selection.end.coerceIn(0, newText.length),
    )
    state.edit {
        if (newText != current) replace(0, length, newText)
        selection = newSelection
        applyMarkdownStyles(palette, tintProvider(newText), leadStyle)
    }
}

/** 编辑页常驻的格式工具条：选中文字点按钮即完成加粗／斜体等，正文实时变样。 */
@Composable
fun MarkdownToolbar(
    state: TextFieldState,
    palette: MdPalette,
    modifier: Modifier = Modifier,
    tintProvider: (String) -> List<MdTextTint> = { emptyList() },
    leadStyle: SpanStyle? = null,
) {
    val scrollState = rememberScrollState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        mdToolEntries.forEach { entry ->
            Surface(
                onClick = { applyMdAction(state, entry.action, palette, tintProvider, leadStyle) },
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Text(
                    text = entry.label,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (entry.bold) FontWeight.Bold else FontWeight.Medium,
                        fontStyle = if (entry.italic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = if (entry.strike) TextDecoration.LineThrough else null,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}