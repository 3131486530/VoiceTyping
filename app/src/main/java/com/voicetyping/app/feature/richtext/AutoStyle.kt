package com.voicetyping.app.feature.richtext

import androidx.compose.foundation.text.input.ExpandPolicy
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.sp

/** 一段需要着色的区间（对话高亮、自定义词库），只参与显示层渲染。 */
class TextTint(val start: Int, val end: Int, val color: Color)

data class AutoStyleConfig(
    val fontSizeSp: Float = 16f,
    val indentEnabled: Boolean = false,
    val leadEnabled: Boolean = false,
    val tints: List<TextTint> = emptyList(),
)

/** 句末标点：这些字符之后重新起句，下一个可见字符按句首处理。 */
private const val SENTENCE_END = "。！？!?；;…"

/**
 * 把自动排版放到渲染层：缩进、句首首字放大、高亮全部在这里生成，不写进 TextFieldState。
 *
 * 这么做有两个直接好处：
 * 1. 缩进是 ParagraphStyle 而不是两个全角空格，退格删段首字符不会再吃掉缩进；
 * 2. 自动样式不参与 state，落盘时不会被当成用户样式存下来，切章后也能重新算出来。
 *
 * 每次显示都会重建，所以不需要 removeStyle；范围严格限定在段落内部（不含换行符），
 * 相邻段落区间不重叠，避免 ParagraphStyle 重叠抛异常。
 */
fun autoOutputTransformation(config: AutoStyleConfig): OutputTransformation {
    return OutputTransformation {
        val total = length
        if (total == 0) return@OutputTransformation
        val indent = if (config.indentEnabled) (config.fontSizeSp * 2f).sp else null
        val leadSize = (config.fontSizeSp * LEAD_SCALE).sp

        var paragraphStart = 0
        while (paragraphStart <= total) {
            var paragraphEnd = paragraphStart
            while (paragraphEnd < total && charAt(paragraphEnd) != '\n') paragraphEnd++
            if (paragraphEnd > paragraphStart) {
                val range = TextRange(paragraphStart, paragraphEnd)
                if (indent != null && !isBlankRange(paragraphStart, paragraphEnd)) {
                    addStyle(
                        paragraphStyle = ParagraphStyle(textIndent = TextIndent(firstLine = indent)),
                        range = range,
                        expandPolicy = ExpandPolicy.InsideOnly,
                    )
                }
                if (config.leadEnabled) {
                    applySentenceLead(paragraphStart, paragraphEnd, leadSize.value.sp)
                }
            }
            paragraphStart = paragraphEnd + 1
        }

        for (tint in config.tints) {
            val start = tint.start.coerceIn(0, total)
            val end = tint.end.coerceIn(0, total)
            if (start < end) {
                addStyle(
                    spanStyle = SpanStyle(color = tint.color),
                    range = TextRange(start, end),
                    expandPolicy = ExpandPolicy.InsideOnly,
                )
            }
        }
    }
}

private const val LEAD_SCALE = 1.24f

/** 纯空白行不缩进：空行本来就该是空的，缩进只会把它顶出一段视觉留白。 */
private fun androidx.compose.foundation.text.input.TextFieldBuffer.isBlankRange(start: Int, end: Int): Boolean {
    var index = start
    while (index < end) {
        val char = charAt(index)
        if (char != ' ' && char != '\u3000' && char != '\t') return false
        index++
    }
    return true
}

/** 每句第一个可见字符加粗放大；空白字符不参与，标点本身也不放大。 */
private fun androidx.compose.foundation.text.input.TextFieldBuffer.applySentenceLead(
    start: Int,
    end: Int,
    size: androidx.compose.ui.unit.TextUnit,
) {
    var index = start
    var atSentenceStart = true
    while (index < end) {
        val char = charAt(index)
        if (char == ' ' || char == '\u3000' || char == '\t') {
            index++
            continue
        }
        if (atSentenceStart) {
            addStyle(
                spanStyle = SpanStyle(fontWeight = FontWeight.SemiBold, fontSize = size),
                range = TextRange(index, index + 1),
                expandPolicy = ExpandPolicy.InsideOnly,
            )
            atSentenceStart = false
        }
        if (SENTENCE_END.indexOf(char) >= 0) atSentenceStart = true
        index++
    }
}