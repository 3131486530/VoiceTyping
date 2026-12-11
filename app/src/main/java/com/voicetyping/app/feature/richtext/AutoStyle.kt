package com.voicetyping.app.feature.richtext

import androidx.compose.foundation.text.input.ExpandPolicy
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** 一段需要着色的区间（对话高亮、自定义词库），只参与显示层渲染。 */
class TextTint(val start: Int, val end: Int, val color: Color)

data class AutoStyleConfig(
    val fontSizeSp: Float = 16f,
    val leadEnabled: Boolean = false,
    val tints: List<TextTint> = emptyList(),
)

/** 句末标点：这些字符之后重新起句，下一个可见字符按句首处理。 */
private const val SENTENCE_END = "。！？!?；;…"

private const val LEAD_SCALE = 1.24f

/**
 * 把自动排版放到渲染层：段首缩进、句首首字放大、高亮全部在这里生成，不写进 TextFieldState。
 *
 * 缩进为什么不用 `ParagraphStyle(textIndent = ...)`：段落级缩进只改排版不改字符，
 * 而光标位置、换行测量、空段落行高都按字符算，两者一旦不同步就会出现
 * "光标停在没缩进的位置""输入后才缩进""回车跳到第三行"这类错位。
 * 这里改成往渲染层插两个全角空格：布局里真的多出两个字符宽，
 * 光标、换行、行高全部走同一条计算路径，视觉和落点天然一致；
 * 而正文里没有这两个字符，所以退格删不掉、也不会落盘。
 */
fun autoOutputTransformation(config: AutoStyleConfig): OutputTransformation {
    return OutputTransformation {
        // 段首缩进不在这里做：它改由正文样式的 ParagraphStyle(textIndent) 承担。
        // 渲染层插字符那套会让光标落在插入点之前，回车后的新段光标始终追不上缩进，
        // 退格还会把虚拟缩进"删"掉，所以整块撤掉了。

        // 1) 句首首字加粗放大，直接在正文上扫描。
        val leadSize = (config.fontSizeSp * LEAD_SCALE).sp
        var paragraphStart = 0
        while (paragraphStart < length) {
            var paragraphEnd = paragraphStart
            while (paragraphEnd < length && charAt(paragraphEnd) != '\n') paragraphEnd++
            if (paragraphEnd > paragraphStart && config.leadEnabled) {
                applySentenceLead(paragraphStart, paragraphEnd, leadSize)
            }
            paragraphStart = paragraphEnd + 1
        }

        // 2) 高亮区间原样落到显示层，不做偏移映射。
        for (tint in config.tints) {
            val tintStart = tint.start.coerceIn(0, length)
            val tintEnd = tint.end.coerceIn(0, length)
            if (tintStart < tintEnd) {
                addStyle(
                    spanStyle = SpanStyle(color = tint.color),
                    range = TextRange(tintStart, tintEnd),
                    expandPolicy = ExpandPolicy.InsideOnly,
                )
            }
        }
    }
}

/** 纯空白段不需要缩进：段里只有空格、全角空格、制表符时视为空行。 */
private fun isSpace(char: Char): Boolean = char == ' ' || char == '\u3000' || char == '\t'

/** 每句第一个可见字符加粗放大；空白字符不参与，标点本身也不放大。 */
private fun TextFieldBuffer.applySentenceLead(start: Int, end: Int, size: TextUnit) {
    var index = start
    var atSentenceStart = true
    while (index < end) {
        val char = charAt(index)
        if (isSpace(char)) {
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