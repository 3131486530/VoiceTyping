package com.voicetyping.app.feature.richtext

import androidx.compose.foundation.text.input.ExpandPolicy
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
        val scale = style.fontSize.value.takeIf { it > 0f }?.div(baseFontSizeSp) ?: 1f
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
            align = alignNameOf(range.item.textAlign),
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

/** 把一条 SpanStyle 叠加进合成结果：同一属性后者覆盖前者。 */
private fun RichSpan.mergeWith(style: SpanStyle, baseFontSizeSp: Float): RichSpan {
    val weight = style.fontWeight
    val decoration = style.textDecoration
    val size = style.fontSize.value.takeIf { it > 0f }?.div(baseFontSizeSp)
    return copy(
        bold = bold || (weight != null && weight.weight >= BOLD_WEIGHT),
        italic = italic || style.fontStyle == FontStyle.Italic,
        underline = underline || decoration?.contains(TextDecoration.Underline) == true,
        strike = strike || decoration?.contains(TextDecoration.LineThrough) == true,
        colorArgb = if (style.color == Color.Unspecified) colorArgb else argbOf(style.color),
        sizeScale = size ?: sizeScale,
    )
}

/** 选区当前生效的合并样式，供弹窗显示按钮状态。 */
fun TextFieldState.currentSelectionSpan(baseFontSizeSp: Float): RichSpan {
    val sel = selection
    if (sel.collapsed) return RichSpan(0, 0)
    return textStyles.getSpanStyles(sel)
        .sortedBy { it.start }
        .fold(RichSpan(0, 0)) { acc, range -> acc.mergeWith(range.item, baseFontSizeSp) }
}

/**
 * 对选区统一套一次样式变换：先抹掉旧 span，再写回合成结果。
 *
 * 这样同一段文字无论点多少次加粗 / 换多少次颜色，落盘永远只有一条 span，
 * 不会出现层层叠加、越存越肥的情况。
 */
fun TextFieldState.applySelectionSpan(baseFontSizeSp: Float, transform: (RichSpan) -> RichSpan) {
    val sel = selection
    if (sel.collapsed) return
    val next = transform(currentSelectionSpan(baseFontSizeSp))
    val hasAny = next.bold || next.italic || next.underline || next.strike ||
        next.colorArgb != 0 || next.sizeScale != 1f
    val style = next.toSpanStyle(baseFontSizeSp)
    edit {
        getSpanStyles(sel).forEach { removeStyle(it) }
        if (hasAny) {
            // InsideOnly：样式止步于选区末尾，在选中的字后面接着写不会再沿用粗体/颜色
            addStyle(
                spanStyle = style,
                range = sel,
                expandPolicy = ExpandPolicy.InsideOnly,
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
