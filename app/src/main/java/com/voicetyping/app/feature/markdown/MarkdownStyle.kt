package com.voicetyping.app.feature.markdown

import androidx.compose.foundation.text.input.TextFieldBuffer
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
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/** 实时渲染要用的颜色，全部由调用方按主题传入，样式层不直接读 MaterialTheme。 */
data class MdPalette(
    val accent: Color,
    val muted: Color,
    val codeBackground: Color,
)

/**
 * 正文外部的文字着色区间（对话高亮、自定义高亮）。
 *
 * 高亮以"文字颜色"呈现而非底色标注，因此直接作为字符级 span 叠在 Markdown 样式之后，
 * 后添加的 span 优先级更高，能覆盖标题等等级色。
 */
data class MdTextTint(
    val start: Int,
    val end: Int,
    val color: Color,
)

/** 一次解析得到的样式集合，可交给 TextFieldState（编辑态）或 AnnotatedString（展示态）。 */
data class MdStyledText(
    val spans: List<AnnotatedString.Range<SpanStyle>> = emptyList(),
    val paragraphs: List<AnnotatedString.Range<ParagraphStyle>> = emptyList(),
)

/** 句子首字相对正文字号的放大倍数：落在常规行距之内，不会撑开行高。 */
const val SENTENCE_LEAD_SCALE = 1.12f

/** 行内标记符号与标点：紧跟句首时只作标记或标点，不算句子首字，不参与放大。 */
private val LEAD_SKIP_CHARS = setOf(
    '*', '_', '~', '`', '[', ']', '(', ')', '#', '-', '+', '>', '|', '\\', '"', '“', '‘',
    // 连续标点的后一个（如"！？""……"）同样不放大，否则同一处标点大小不一
    '。', '，', '、', '！', '？', '；', '：', '…', '”', '’', '』', '」', '》', '）', '】',
    ',', '.', '!', '?', ';', ':', '—', '～',
)

/** 构造句子首字样式。开关关闭时返回 null，样式层随即整段跳过，不产生额外 span。 */
fun sentenceLeadStyle(enabled: Boolean, fontSizeSp: Float): SpanStyle? {
    if (!enabled) return null
    return SpanStyle(
        fontWeight = FontWeight.Bold,
        fontSize = (fontSizeSp * SENTENCE_LEAD_SCALE).sp,
    )
}

/**
 * Markdown 实时渲染：把正文里的标记解析成字符级／段落级样式，直接写进 TextFieldState。
 *
 * 正文始终以 Markdown 原文保存，样式只是渲染结果，因此不存在"隐藏格式状态需要回写"的问题：
 * 用户在编辑器里看到的就是加粗、斜体、删除线、等宽代码、标题配色与淡化后的标记符号。
 */
object MarkdownStyler {

    /** 超长章节不做逐字符解析，避免输入时掉帧。高亮着色复用同一上限，保证两者的降级时机一致。 */
    const val MAX_STYLED_LENGTH = 60000

    fun style(
        text: String,
        palette: MdPalette,
        tints: List<MdTextTint> = emptyList(),
        lead: SpanStyle? = null,
        indent: TextUnit? = null,
    ): MdStyledText {
        if (text.isEmpty() || text.length > MAX_STYLED_LENGTH) return MdStyledText()
        val builder = StyleBuilder(text, palette, lead, indent)
        builder.walk()
        if (tints.isEmpty()) return MdStyledText(builder.spans, builder.paragraphs)
        val spans = builder.spans.toMutableList()
        val markers = builder.sortedMarkerRanges()
        for (tint in tints) {
            val start = tint.start.coerceIn(0, text.length)
            val end = tint.end.coerceIn(start, text.length)
            if (end <= start) continue
            appendTint(spans, start, end, tint.color, markers)
        }
        return MdStyledText(spans, builder.paragraphs)
    }

    /**
     * 追加一段高亮着色，但跳过 Markdown 标记符号所占的字符。
     *
     * 高亮 span 追加在 Markdown 样式之后、优先级更高；若不避让，`**对话**` 里的星号会从
     * 淡化灰变成高亮色，看上去就像高亮把 Markdown 渲染改坏了。标记区间已按起点升序。
     */
    private fun appendTint(
        spans: MutableList<AnnotatedString.Range<SpanStyle>>,
        start: Int,
        end: Int,
        color: Color,
        markers: List<IntRange>,
    ) {
        val tint = SpanStyle(color = color)
        var cursor = start
        for (marker in markers) {
            if (marker.last < cursor) continue
            if (marker.first >= end) break
            if (marker.first > cursor) spans += AnnotatedString.Range(tint, cursor, marker.first)
            cursor = marker.last + 1
            if (cursor >= end) return
        }
        if (cursor < end) spans += AnnotatedString.Range(tint, cursor, end)
    }

    /** 程序化改写正文后的兜底入口：一次事务内重建样式。 */
    fun applyTo(state: TextFieldState, palette: MdPalette) {
        state.edit { applyMarkdownStyles(palette) }
    }

    private class StyleBuilder(
        private val text: String,
        private val palette: MdPalette,
        private val leadStyle: SpanStyle? = null,
        private val firstLineIndent: TextUnit? = null,
    ) {
        val spans = mutableListOf<AnnotatedString.Range<SpanStyle>>()
        val paragraphs = mutableListOf<AnnotatedString.Range<ParagraphStyle>>()

        private val markerStyle = SpanStyle(color = palette.muted)

        /**
         * 分隔线（--- / *** / ___）单独成行时，整行加删除线并拉大字距，
         * 视觉上是一条横贯的线，而不是三个不起眼的短横。
         */
        private val dividerStyle = SpanStyle(
            color = palette.muted,
            textDecoration = TextDecoration.LineThrough,
            letterSpacing = 12.sp,
        )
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

        /** 已写入的标记符号区间（`**`、`#`、`-` 等），高亮着色时避让这些字符。 */
        private val markerRanges = mutableListOf<IntRange>()
        private var markersSorted = true

        /** 标记区间按文档顺序产生，只有少数情况会乱序，需要时再排一次。 */
        fun sortedMarkerRanges(): List<IntRange> {
            if (!markersSorted) {
                markerRanges.sortBy { it.first }
                markersSorted = true
            }
            return markerRanges
        }

        fun span(start: Int, end: Int, style: SpanStyle) {
            val from = start.coerceIn(0, text.length)
            val to = end.coerceIn(from, text.length)
            if (to <= from) return
            spans.add(AnnotatedString.Range(style, from, to))
            if (style === markerStyle || style === dividerStyle) {
                if (markerRanges.isNotEmpty() && from < markerRanges.last().first) markersSorted = false
                markerRanges.add(from until to)
            }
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
                if (contentStart > lineStart) span(lineStart, contentStart, markerStyle)
                span(contentStart, lineEnd, dividerStyle)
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
                leadSentence(bodyStart, lineEnd)
                inline(bodyStart, lineEnd)
                return
            }

            val bullet = bulletPrefix(trimmed)
            if (bullet != null) {
                val bulletChar = contentStart + bullet.first
                span(bulletChar, bulletChar + 1, listMarkerStyle)
                span(bulletChar + 1, contentStart + bullet.second, markerStyle)
                leadSentence(contentStart + bullet.second, lineEnd)
                inline(contentStart + bullet.second, lineEnd)
                return
            }

            val ordered = orderedPrefix(trimmed)
            if (ordered != null) {
                span(contentStart, contentStart + ordered.first - 1, listMarkerStyle)
                span(contentStart + ordered.first - 1, contentStart + ordered.second, markerStyle)
                leadSentence(contentStart + ordered.second, lineEnd)
                inline(contentStart + ordered.second, lineEnd)
                return
            }

            applyFirstLineIndent(lineStart, lineEnd, alreadyIndented = indent > 0)
            leadSentence(contentStart, lineEnd)
            inline(contentStart, lineEnd)
        }

        /**
         * 首行缩进用段落样式表达，不往正文里塞空格，正文与导出文本都保持干净。
         *
         * 行首本身已有空白（全角空格缩进或用户手敲空格）时不叠加，两种习惯可以共存，
         * 不会出现缩进四格或者双倍缩进。
         */
        private fun applyFirstLineIndent(lineStart: Int, lineEnd: Int, alreadyIndented: Boolean) {
            val unit = firstLineIndent ?: return
            if (alreadyIndented || unit.value <= 0f) return
            // 空行与纯空白行不套缩进样式：空段落带 TextIndent 会让空行自身也变成"有格式的行"，
            // 回车后视觉上像多跳了一行，再输入又落进带缩进的段落。
            if (lineEnd <= lineStart) return
            if (text.subSequence(lineStart, lineEnd).isBlank()) return
            paragraph(lineStart, lineEnd, ParagraphStyle(textIndent = TextIndent(firstLine = unit)))
        }

        /**
         * 句子首字：每句第一个可见字符加粗放大。
         *
         * 行内标记符号（强调、代码、链接的 `*`、`` ` ``、`[` 等）不算句子首字，跳过不消费，
         * 保证放大的落点是真正的内容字；句末标点后重新进入"待取首字"状态。
         */
        private fun leadSentence(from: Int, to: Int) {
            val style = leadStyle ?: return
            var index = from
            var expectStart = true
            while (index < to) {
                val ch = text[index]
                if (expectStart) {
                    // 标点本身不放大；逗号顿号这类分句标点也在此跳过，不会占掉"首字"名额
                    if (ch.isWhitespace() || ch in LEAD_SKIP_CHARS || isClauseBoundary(ch, index, to)) {
                        index++
                        continue
                    }
                    span(index, index + 1, style)
                    expectStart = false
                }
                if (isClauseBoundary(ch, index, to)) expectStart = true
                index++
            }
        }

        /**
         * 分句边界：标点之后另起一句，下一句的第一个字要重新加粗放大。
         *
         * 逗号、顿号、分号、冒号都算在内，所以"你好，世界！"里的"你"和"世"都是首字；
         * 右引号、右括号收尾同样视为边界，保证"他说："后面引号内的字也能放大。
         */
        private fun isClauseBoundary(ch: Char, index: Int, lineEnd: Int): Boolean = when (ch) {
            '。', '，', '、', '！', '？', '；', '：', '…',
            '!', '?', ',', ';', ':',
            '”', '’', '』', '」', '》', '）', '】' -> true
            // 英文句点只有位于行尾或后面跟空白时才当句末，避免把 3.14 这类数字拆开
            '.' -> index + 1 >= lineEnd || text[index + 1].isWhitespace()
            else -> false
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
         * 标题层次只用字重、文字颜色（强调色）与字间距表达，**不改字号、不设段落行高、不铺底色**。
         *
         * 原因：输入框的 textStyle 已有固定 lineHeight（字号 × 行距倍数），
         * 一旦标题字号超过这个行高，字形会整体向下挤压，光标位置视觉上跑到下一行；
         * 段落行高则会在段末留出整行空白，回车后同样表现为多空一行。
         * 标题用正文字体颜色 + 字重/字距表达层次：强调色、底色都是"标注色"，
         * 会把标题内容染成编辑器色，这里一律不引入。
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
            return SpanStyle(
                fontWeight = weight,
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

/**
 * 把样式写进一个正在编辑的 TextFieldBuffer。
 *
 * 关键点：样式必须和文本改动落在同一个 edit 事务里。分两次事务提交会先渲染出一帧"纯文本"，
 * 下一帧才补上样式——视觉上就是闪一下、刷新一下，点完格式按钮也要等一个协程调度周期才见效。
 */
fun TextFieldBuffer.applyMarkdownStyles(
    palette: MdPalette,
    tints: List<MdTextTint> = emptyList(),
    lead: SpanStyle? = null,
    indent: TextUnit? = null,
) {
    val full = TextRange(0, length)
    getSpanStyles(full).forEach { removeStyle(it) }
    getParagraphStyles(full).forEach { removeStyle(it) }
    if (length == 0) return
    val styled = MarkdownStyler.style(asCharSequence().toString(), palette, tints, lead, indent)
    for (span in styled.spans) addStyle(span.item, span.start, span.end)
    for (paragraph in styled.paragraphs) addStyle(paragraph.item, paragraph.start, paragraph.end)
}
