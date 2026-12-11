package com.voicetyping.app.feature.richtext

import androidx.compose.foundation.text.input.ExpandPolicy
import androidx.compose.foundation.text.input.paragraphStyle
import androidx.compose.foundation.text.input.spanStyle
import androidx.compose.foundation.text.input.textRange
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.voicetyping.app.data.RichBody
import com.voicetyping.app.data.RichParagraph
import com.voicetyping.app.data.RichSpan

/** 用户层样式的读写：state 里只放用户自己点的格式，自动排版永远不进这里。 */

private const val BOLD_WEIGHT = 600

fun RichSpan.toSpanStyle(baseFontSizeSp: Float): SpanStyle = SpanStyle(
    fontWeight = if (bold) FontWeight.Bold else null,
    fontStyle = if (italic) FontStyle.Italic else null,
    textDecoration = when {
        underline && strike -> TextDecoration.combine(
            listOf(TextDecoration.Underline, TextDecoration.LineThrough),
        )

        underline -> TextDecoration.Underline
        strike -> TextDecoration.LineThrough
        else -> null
    },
    color = if (colorArgb != 0) Color(colorArgb) else Color.Unspecified,
    fontSize = if (sizeScale != 1f) (baseFontSizeSp * sizeScale).sp else TextUnit.Unspecified,
)

fun richAlignOf(align: String): TextAlign = when (align) {
    "center" -> TextAlign.Center
    "end" -> TextAlign.End
    else -> TextAlign.Start
}

fun alignNameOf(align: TextAlign): String = when (align) {
    TextAlign.Center -> "center"
    TextAlign.End -> "end"
    else -> "start"
}

/**
 * 把落盘的富文本写回输入框：正文与样式在同一个 edit 事务里提交，
 * 不会先渲染一帧无样式正文再补样式。
 */
fun TextFieldState.restoreRichBody(body: RichBody, baseFontSizeSp: Float) {
    val safe = body.sanitize()
    edit {
        replace(0, length, safe.text)
        selection = TextRange(safe.text.length)
        for (span in safe.spans) {
            addStyle(
                spanStyle = span.toSpanStyle(baseFontSizeSp),
                range = TextRange(span.start, span.end),
                expandPolicy = ExpandPolicy.InsideOnly,
            )
        }
        for (paragraph in safe.paragraphs) {
            addStyle(
                paragraphStyle = androidx.compose.ui.text.ParagraphStyle(
                    textAlign = richAlignOf(paragraph.align),
                ),
                range = TextRange(paragraph.start, paragraph.end),
                expandPolicy = ExpandPolicy.InsideOnly,
            )
        }
    }
}

/** 从 state 导出当前正文与用户样式，供落盘使用。 */
fun TextFieldState.collectRichBody(baseFontSizeSp: Float): RichBody {
    val value = text.toString()
    if (value.isEmpty()) return RichBody("")
    val full = TextRange(0, value.length)
    val spans = textStyles.getSpanStyles(full).map { range ->
        val style = range.item
        val fontWeight = style.fontWeight
        val decoration = style.textDecoration
        val scale = style.fontSize?.value?.takeIf { it > 0f }?.div(baseFontSizeSp) ?: 1f
        RichSpan(
            start = range.start,
            end = range.end,
            bold = fontWeight != null && fontWeight.weight >= BOLD_WEIGHT,
            italic = style.fontStyle == FontStyle.Italic,
            underline = decoration?.contains(TextDecoration.Underline) == true,
            strike = decoration?.contains(TextDecoration.LineThrough) == true,
            colorArgb = if (style.color == Color.Unspecified) 0 else argbOf(style.color),
            sizeScale = scale,
        )
    }.filter { it.end <= value.length && it.start >= 0 && it.start < it.end }
        .filter { it.bold || it.italic || it.underline || it.strike || it.colorArgb != 0 || it.sizeScale != 1f }

    val paragraphs = textStyles.getParagraphStyles(full).map { range ->
        RichParagraph(
            start = range.start,
            end = range.end,
            align = alignNameOf(range.item.textAlign ?: TextAlign.Start),
        )
    }.filter { it.end <= value.length && it.start >= 0 && it.start < it.end }

    return RichBody(value, spans, paragraphs).sanitize()
}

/** Color 内部是 ulong 打包，直接取 ARGB 整数需要拆通道。 */
private fun argbOf(color: Color): Int {
    val a = (color.alpha * 255).toInt()
    val r = (color.red * 255).toInt()
    val g = (color.green * 255).toInt()
    val b = (color.blue * 255).toInt()
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}

/** 选中区间的开关式样式：命中则整体去掉，否则补上。 */
fun TextFieldState.toggleSpan(
    same: (SpanStyle) -> Boolean,
    style: () -> SpanStyle,
) {
    edit {
        if (selection.collapsed) return@edit
        val existing = getSpanStyles(selection).filter { same(it.spanStyle) }
        if (existing.isNotEmpty()) {
            existing.forEach { removeStyle(it) }
        } else {
            addStyle(
                spanStyle = style(),
                range = selection,
                expandPolicy = ExpandPolicy.AtEnd,
            )
        }
    }
}

/** 选区字号整体放大 / 缩小一档，基于当前生效的倍数继续叠加。 */
fun TextFieldState.scaleSelectionFontSize(baseFontSizeSp: Float, delta: Float) {
    edit {
        if (selection.collapsed) return@edit
        val current = getSpanStyles(selection)
            .mapNotNull { it.spanStyle.fontSize?.value }
            .lastOrNull()
            ?.div(baseFontSizeSp)
            ?: 1f
        val next = (current + delta).coerceIn(0.75f, 2.5f)
        addStyle(
            spanStyle = SpanStyle(fontSize = (baseFontSizeSp * next).sp),
            range = selection,
            expandPolicy = ExpandPolicy.AtEnd,
        )
    }
}

/** 选区着色；colorArgb 为 0 表示清除颜色。 */
fun TextFieldState.tintSelection(colorArgb: Int) {
    edit {
        if (selection.collapsed) return@edit
        if (colorArgb == 0) {
            getSpanStyles(selection)
                .filter { it.spanStyle.color != Color.Unspecified }
                .forEach { removeStyle(it) }
        } else {
            addStyle(
                spanStyle = SpanStyle(color = Color(colorArgb)),
                range = selection,
                expandPolicy = ExpandPolicy.AtEnd,
            )
        }
    }
}

/** 清掉选中区间的全部用户样式，回到纯自动排版。 */
fun TextFieldState.clearSelectionStyles() {
    edit {
        if (selection.collapsed) return@edit
        getSpanStyles(selection).forEach { removeStyle(it) }
        getParagraphStyles(selection).forEach { removeStyle(it) }
    }
}