package com.voicetyping.app.feature.markdown

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp

/** 实时渲染要用的颜色，全部由调用方按主题传入，样式层不直接读 MaterialTheme。 */
data class MdPalette(
    val accent: Color,
    val muted: Color,
    val codeBackground: Color,
)

/** 一次解析得到的样式集合，可交给 TextFieldState（编辑态）或 AnnotatedString（展示态）。 */
data class MdStyledText(
    val spans: List<AnnotatedString.Range<SpanStyle>> = emptyList(),
    val paragraphs: List<AnnotatedString.Range<ParagraphStyle>> = emptyList(),
)

/**
 * Markdown 实时渲染：把正文里的标记解析成字符级／段落级样式，直接写进 TextFieldState。
 *
 * 正文始终以 Markdown 原文保存，样式只是渲染结果，因此不存在"隐藏格式状态需要回写"的问题：
 * 用户在编辑器里看到的就是加粗、斜体、删除线、等宽代码、标题配色与淡化后的标记符号。
 */
object MarkdownStyler {

    /** 超长章节不做逐字符解析，避免输入时掉帧。 */
    private const val MAX_STYLED_LENGTH = 60000

    fun style(text: String, palette: MdPalette): MdStyledText {
        if (text.isEmpty() || text.length > MAX_STYLED_LENGTH) return MdStyledText()
        val builder = StyleBuilder(text, palette)
        builder.walk()
        return MdStyledText(builder.spans, builder.paragraphs)
    }

    /**
     * 把样式写回输入框。
     *
     * 不做"全清再重铺"：那样每输入一个字都会先出现一帧无样式文本，视觉上就是闪一下。
     * 这里先算出目标样式集合与当前样式的差集，只增删真正变化的片段；
     * 集合完全一致时直接返回，连一次 edit 都不触发，避免无谓的重排与重绘。
     * 只改样式不动文本，因此不会触发文本变更回调，也不会移动光标。
     */
    fun applyTo(state: TextFieldState, styled: MdStyledText) {
        state.edit {
            if (length == 0) return@edit
            val full = TextRange(0, length)

            val existingSpans = getSpanStyles(full)
            val wantedSpans = styled.spans

            // getSpanStyles 返回的是 TrackedRange，范围要经 range 取；目标样式是普通 Range。
            val existingKeys = existingSpans.mapTo(HashSet()) {
                Triple(it.range.start, it.range.end, it.item)
            }
            val wantedKeys = wantedSpans.mapTo(HashSet()) {
                Triple(it.start, it.end, it.item)
            }
            if (existingKeys == wantedKeys && existingSpans.size == wantedSpans.size) {
                return@edit
            }

            existingSpans
                .filter { Triple(it.range.start, it.range.end, it.item) !in wantedKeys }
                .forEach { removeStyle(it) }

            wantedSpans
                .filter { Triple(it.start, it.end, it.item) !in existingKeys }
                .forEach { addStyle(it.item, it.start, it.end) }

            // 段落样式当前不再产生，仍清理历史残留，避免旧版本写入的样式一直留着。
            getParagraphStyles(full).forEach { removeStyle(it) }
        }
    }

    private class StyleBuilder(
        private val text: String,
        private val palette: MdPalette,
    ) {
        val spans = mutableListOf<AnnotatedString.Range<SpanStyle>>()
        val paragraphs = mutableListOf<AnnotatedString.Range<ParagraphStyle>>()

        private val markerStyle = SpanStyle(color = palette.muted)
        private val boldStyle = SpanStyle(fontWeight = FontWeight.Bold)
        private val italicStyle = SpanStyle(fontStyle = FontStyle.Italic)
        private val strikeStyle = SpanStyle(textDecoration = TextDecoration.LineThrough)
        private val codeStyle = SpanStyle(
            fontFamily = FontFamily.Monospace,
            color = palette.accent,
            background = palette.codeBackground,
        )
        private val blockCodeStyle = SpanStyle(fontFamily = FontFamily.Monospace, color = palette.accent)
        private val linkStyle = SpanStyle(color = palette.accent, textDecoration = TextDecoration.Underline)
        private val quoteStyle = SpanStyle(color = palette.muted)
        private val listMarkerStyle = SpanStyle(color = palette.accent, fontWeight = FontWeight.Bold)

        private var openFence: String? = null

        fun span(start: Int, end: Int, style: SpanStyle) {
            val from = start.coerceIn(0, text.length)
            val to = end.coerceIn(from, text.length)
            if (to > from) spans.add(AnnotatedString.Range(style, from, to))
        }

        fun paragraph(start: Int, end: Int, style: ParagraphStyle) {
            val from = start.coerceIn(0, text.length)
            val to = end.coerceIn(from, text.length)
            if (to > from) paragraphs.add(AnnotatedString.Range(style, from, to))
        }

        fun walk() {
            var lineStart = 0
            while (lineStart <= text.length) {
                val newline = text.indexOf('\n', lineStart)
                val lineEnd = if (newline < 0) text.length else newline
                styleLine(lineStart, lineEnd)
                if (newline < 0) break
                lineStart = newline + 1
            }
        }

        private fun styleLine(lineStart: Int, lineEnd: Int) {
            val line = text.substring(lineStart, lineEnd)
            val trimmed = line.trimStart()
            if (trimmed.isEmpty()) return
            val indent = line.length - trimmed.length
            val contentStart = lineStart + indent

            // 代码围栏：开合两种都淡化整行，围栏内按等宽字渲染。
            val fence = when {
                trimmed.startsWith("```") -> "```"
                trimmed.startsWith("~~~") -> "~~~"
                else -> null
            }
            if (fence != null) {
                span(lineStart, lineEnd, markerStyle)
                openFence = if (openFence == null) fence else null
                return
            }
            if (openFence != null) {
                span(contentStart, lineEnd, blockCodeStyle)
                return
            }

            if (isDivider(trimmed)) {
                span(lineStart, lineEnd, markerStyle)
                return
            }

            val heading = headingPrefix(trimmed)
            if (heading != null) {
                val markerEnd = contentStart + heading.first
                span(contentStart, markerEnd, markerStyle)
                span(markerEnd, lineEnd, headingStyle(heading.second))
                inline(markerEnd, lineEnd)
                return
            }

            val quoteDepthEnd = quotePrefixEnd(trimmed)
            if (quoteDepthEnd > 0) {
                val bodyStart = contentStart + quoteDepthEnd
                span(contentStart, bodyStart, markerStyle)
                span(bodyStart, lineEnd, quoteStyle)
                inline(bodyStart, lineEnd)
                return
            }

            val bullet = bulletPrefix(trimmed)
            if (bullet != null) {
                val bulletChar = contentStart + bullet.first
                span(bulletChar, bulletChar + 1, listMarkerStyle)
                span(bulletChar + 1, contentStart + bullet.second, markerStyle)
                inline(contentStart + bullet.second, lineEnd)
                return
            }

            val ordered = orderedPrefix(trimmed)
            if (ordered != null) {
                span(contentStart, contentStart + ordered.first - 1, listMarkerStyle)
                span(contentStart + ordered.first - 1, contentStart + ordered.second, markerStyle)
                inline(contentStart + ordered.second, lineEnd)
                return
            }

            inline(contentStart, lineEnd)
        }

        /** 行内语法：标记本身淡化显示，内容套上对应样式。 */
        private fun inline(from: Int, to: Int) {
            var i = from
            while (i < to) {
                val ch = text[i]
                if (ch == '\\' && i + 1 < to) {
                    i += 2
                    continue
                }
                if (ch == '`') {
                    val close = indexOfChar('`', i + 1, to)
                    if (close > i + 1) {
                        span(i, i + 1, markerStyle)
                        span(i + 1, close, codeStyle)
                        span(close, close + 1, markerStyle)
                        i = close + 1
                        continue
                    }
                }
                if ((ch == '*' || ch == '_' || ch == '~') && i + 1 < to && text[i + 1] == ch) {
                    val delimiter = when (ch) {
                        '~' -> "~~"
                        '*' -> "**"
                        else -> "__"
                    }
                    val close = indexOfString(delimiter, i + 2, to)
                    if (close > i + 2) {
                        span(i, i + 2, markerStyle)
                        span(i + 2, close, if (ch == '~') strikeStyle else boldStyle)
                        span(close, close + 2, markerStyle)
                        i = close + 2
                        continue
                    }
                }
                if (ch == '*' || ch == '_') {
                    val close = indexOfChar(ch, i + 1, to)
                    if (close > i + 1) {
                        span(i, i + 1, markerStyle)
                        span(i + 1, close, italicStyle)
                        span(close, close + 1, markerStyle)
                        i = close + 1
                        continue
                    }
                }
                if (ch == '[') {
                    val close = indexOfChar(']', i + 1, to)
                    if (close > i) {
                        val open = close + 1
                        if (open < to && text[open] == '(') {
                            val urlEnd = indexOfChar(')', open + 1, to)
                            if (urlEnd > open + 1) {
                                span(i, i + 1, markerStyle)
                                span(i + 1, close, linkStyle)
                                span(close, urlEnd + 1, markerStyle)
                                i = urlEnd + 1
                                continue
                            }
                        }
                    }
                }
                i++
            }
        }

        /**
         * 标题层次只用字重、颜色、字间距与淡背景表达，**不改字号、不设段落行高**。
         *
         * 原因：输入框的 textStyle 已有固定 lineHeight（字号 × 行距倍数），
         * 一旦标题字号超过这个行高，字形会整体向下挤压，光标位置视觉上跑到下一行；
         * 段落行高则会在段末留出整行空白，回车后同样表现为多空一行。
         * 背景色只影响字符范围底色，不参与行高计算，因此可以安全地用来区分层级。
         */
        private fun headingStyle(level: Int): SpanStyle {
            val spacing = when {
                level <= 1 -> 0.6.sp
                level == 2 -> 0.4.sp
                else -> 0.2.sp
            }
            val weight = when {
                level <= 1 -> FontWeight.Black
                level == 2 -> FontWeight.Bold
                else -> FontWeight.SemiBold
            }
            val emphasis = when {
                level <= 1 -> 1f
                level == 2 -> 0.88f
                else -> 0.76f
            }
            val tint = when {
                level <= 1 -> 0.12f
                level == 2 -> 0.08f
                else -> 0.05f
            }
            return SpanStyle(
                fontWeight = weight,
                color = palette.accent.copy(alpha = emphasis),
                background = palette.accent.copy(alpha = tint),
                letterSpacing = spacing,
            )
        }

        /** 返回 (标记长度, 级别)；不是标题行时返回 null。 */
        private fun headingPrefix(trimmed: String): Pair<Int, Int>? {
            var count = 0
            while (count < trimmed.length && count < 6 && trimmed[count] == '#') count++
            if (count == 0 || count >= trimmed.length) return null
            if (trimmed[count] != ' ' && trimmed[count] != '\t') return null
            var p = count
            while (p < trimmed.length && (trimmed[p] == ' ' || trimmed[p] == '\t')) p++
            return p to count
        }

        /** 返回引用标记（含空格）的结束位置，0 表示不是引用行。 */
        private fun quotePrefixEnd(trimmed: String): Int {
            var p = 0
            while (p < trimmed.length && trimmed[p] == '>') {
                p++
                if (p < trimmed.length && trimmed[p] == ' ') p++
            }
            return p
        }

        /** 返回 (标记字符所在下标, 前缀长度)。 */
        private fun bulletPrefix(trimmed: String): Pair<Int, Int>? {
            var p = 0
            while (p < trimmed.length && (trimmed[p] == ' ' || trimmed[p] == '\t')) p++
            if (p >= trimmed.length) return null
            if (trimmed[p] != '-' && trimmed[p] != '*' && trimmed[p] != '+') return null
            if (p + 1 >= trimmed.length) return null
            if (trimmed[p + 1] != ' ' && trimmed[p + 1] != '\t') return null
            var end = p + 1
            while (end < trimmed.length && (trimmed[end] == ' ' || trimmed[end] == '\t')) end++
            return p to end
        }

        /** 返回 (数字部分长度, 前缀长度)。 */
        private fun orderedPrefix(trimmed: String): Pair<Int, Int>? {
            var p = 0
            while (p < trimmed.length && (trimmed[p] == ' ' || trimmed[p] == '\t')) p++
            val digitsStart = p
            while (p < trimmed.length && trimmed[p].isDigit() && p - digitsStart < 9) p++
            if (p == digitsStart || p >= trimmed.length) return null
            if (trimmed[p] != '.' && trimmed[p] != ')') return null
            val digitLen = p - digitsStart
            p++
            if (p >= trimmed.length) return null
            if (trimmed[p] != ' ' && trimmed[p] != '\t') return null
            while (p < trimmed.length && (trimmed[p] == ' ' || trimmed[p] == '\t')) p++
            return digitLen to p
        }

        private fun isDivider(trimmed: String): Boolean {
            if (trimmed.length < 3) return false
            val first = trimmed[0]
            if (first != '-' && first != '*' && first != '_') return false
            return trimmed.all { it == first || it == ' ' || it == '\t' }
        }

        private fun indexOfChar(target: Char, from: Int, to: Int): Int {
            var i = from
            while (i < to) {
                if (text[i] == target) return i
                i++
            }
            return -1
        }

        private fun indexOfString(target: String, from: Int, to: Int): Int {
            if (target.length == 1) return indexOfChar(target[0], from, to)
            var i = from
            while (i + target.length <= to) {
                if (text.regionMatches(i, target, 0, target.length)) return i
                i++
            }
            return -1
        }
    }
}

/** 把 Markdown 正文转成带样式的字符串，供只读场景（如分享、导出预览）复用。 */
fun String.toMarkdownAnnotatedString(palette: MdPalette): AnnotatedString {
    val styled = MarkdownStyler.style(this, palette)
    return AnnotatedString(
        text = this,
        spanStyles = styled.spans,
        paragraphStyles = styled.paragraphs,
    )
}
