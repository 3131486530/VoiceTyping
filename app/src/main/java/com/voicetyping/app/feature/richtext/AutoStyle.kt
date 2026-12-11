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
    val indentEnabled: Boolean = false,
    val leadEnabled: Boolean = false,
    val tints: List<TextTint> = emptyList(),
)

/** 句末标点：这些字符之后重新起句，下一个可见字符按句首处理。 */
private const val SENTENCE_END = "。！？!?；;…"

/** 段首缩进就是两个全角空格，只存在于渲染层，正文里一个都没有。 */
private const val INDENT = "\u3000\u3000"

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
        val originalLength = length
        if (originalLength == 0) return@OutputTransformation

        // 1) 段首缩进。从后往前插，前面还没处理的段落索引就不会被撑开的长度带偏。
        val indentPoints = ArrayList<Int>()
        if (config.indentEnabled) {
            val starts = ArrayList<Int>()
            var start = 0
            while (start < originalLength) {
                var end = start
                while (end < originalLength && charAt(end) != '\n') end++
                // 纯空白行不缩进：空行本来就该是空的；
                // 段首自己已经带了空格（老正文里遗留的全角空格）也不再加，避免叠成四字缩进
                if (end > start && !isBlankRange(start, end) && !isSpace(charAt(start))) {
                    starts.add(start)
                }
                start = end + 1
            }
            for (index in starts.indices.reversed()) {
                replace(starts[index], starts[index], INDENT)
            }
            indentPoints.addAll(starts)
        }

        // 原索引 → 插入缩进后的索引：缩进字符总在原文位置之前，所以按"插入点 <= index"累计。
        fun mapped(index: Int): Int {
            var offset = 0
            for (point in indentPoints) {
                if (point <= index) offset += INDENT.length
            }
            return (index + offset).coerceIn(0, length)
        }

        // 2) 句首首字加粗放大。段落结构没变（缩进不是换行），直接在变换后的正文上扫描。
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

        // 3) 高亮区间按偏移映射过来
        for (tint in config.tints) {
            val start = mapped(tint.start)
            val end = mapped(tint.end)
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

/** 纯空白段不需要缩进：段里只有空格、全角空格、制表符时视为空行。 */
private fun isSpace(char: Char): Boolean = char == ' ' || char == '\u3000' || char == '\t'

private fun TextFieldBuffer.isBlankRange(start: Int, end: Int): Boolean {
    var index = start
    while (index < end) {
        val char = charAt(index)
        if (!isSpace(char)) return false
        index++
    }
    return true
}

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