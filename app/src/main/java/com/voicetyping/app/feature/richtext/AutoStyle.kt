package com.voicetyping.app.feature.richtext

import androidx.compose.foundation.text.input.ExpandPolicy
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** 段首缩进用的两个全角空格：真实字符，落盘、导出、阅读器都按字符算。 */
const val FIRST_LINE_INDENT = "\u3000\u3000"

private fun isIndentBlank(c: Char): Boolean = c == ' ' || c == '\u3000' || c == '\t'

/**
 * 逐段补段首缩进：空行跳过。段首已有的空白（半角空格、单个全角空格、制表符）
 * 一律规范成恰好两个全角空格——旧逻辑遇到"首字符是空白就跳过"，
 * 于是首段只要带一个空格就永远补不上缩进，看起来像第一段没缩进。
 */
fun String.withFirstLineIndent(): String {
    if (isEmpty()) return this
    val sb = StringBuilder(length + 16)
    var i = 0
    while (true) {
        val nl = indexOf('\n', i)
        val end = if (nl < 0) length else nl
        var contentStart = i
        while (contentStart < end && isIndentBlank(this[contentStart])) contentStart++
        if (contentStart < end) {
            sb.append(FIRST_LINE_INDENT)
            sb.append(this, contentStart, end)
        } else {
            sb.append(this, i, end)
        }
        if (nl < 0) break
        sb.append('\n')
        i = nl + 1
    }
    return sb.toString()
}

/** 摘掉段首那一组缩进，开关关掉时用。 */
fun String.stripFirstLineIndent(): String {
    if (isEmpty()) return this
    val sb = StringBuilder(length)
    var i = 0
    while (true) {
        val nl = indexOf('\n', i)
        val end = if (nl < 0) length else nl
        if (startsWith(FIRST_LINE_INDENT, i) && end >= i + FIRST_LINE_INDENT.length) {
            sb.append(this, i + FIRST_LINE_INDENT.length, end)
        } else {
            sb.append(this, i, end)
        }
        if (nl < 0) break
        sb.append('\n')
        i = nl + 1
    }
    return sb.toString()
}

/**
 * 让整篇正文的段首缩进与开关一致。缩进是真实字符，光标、换行、行高都按字符算，
 * 所以光标一定落在缩进之后，退格也只能删到正文，不会再出现"显示缩进但光标在段首"。
 */
fun TextFieldState.normalizeFirstLineIndent(enabled: Boolean): Boolean {
    val current = text.toString()
    val target = if (enabled) current.withFirstLineIndent() else current.stripFirstLineIndent()
    if (target == current) return false
    val caret = selection.start
    edit {
        replace(0, length, target)
        selection = TextRange(caret.coerceIn(0, length))
    }
    return true
}

/**
 * 回车后给新段落补上缩进。只在本次变更真正插入了换行时动手，
 * 已经有缩进的段落一律跳过（粘贴带缩进的文本不会叠）。
 */
fun TextFieldBuffer.applyFirstLineIndentAfterEnter(before: String, indent: String = FIRST_LINE_INDENT): Boolean {
    if (indent.isEmpty()) return false
    val now = asCharSequence().toString()
    if (now.length <= before.length || now.indexOf('\n') < 0) return false
    var common = 0
    val min = minOf(before.length, now.length)
    while (common < min && before[common] == now[common]) common++
    val insertPoints = ArrayList<Int>(2)
    var i = common
    while (i < now.length) {
        if (now[i] == '\n') {
            val start = i + 1
            val hasIndent = start + indent.length <= now.length &&
                now.regionMatches(start, indent, 0, indent.length)
            if (!hasIndent) insertPoints.add(start)
        }
        i++
    }
    if (insertPoints.isEmpty()) return false
    val sel = selection
    var shift = 0
    for (pos in insertPoints.asReversed()) {
        replace(pos, pos, indent)
        if (sel.collapsed && sel.start >= pos) shift += indent.length
    }
    if (sel.collapsed) {
        selection = TextRange((sel.start + shift).coerceIn(0, length))
    }
    return true
}

/** 一段需要着色的区间（对话高亮、自定义词库），只参与显示层渲染。 */
class TextTint(val start: Int, val end: Int, val color: Color)

data class AutoStyleConfig(
    val fontSizeSp: Float = 16f,
    val leadEnabled: Boolean = true,
    val tints: List<TextTint> = emptyList(),
)

/**
 * 句首放大只认真的文字：汉字、字母、数字。
 * 其余一切字符——句号、逗号、顿号、冒号、分号、感叹号、问号、省略号、破折号、
 * 引号、括号、书名号、各种空白——都当作断句符号。
 * 于是逗号后面的那句首字同样会放大，不再只有每段第一句生效。
 */
private fun isLeadText(c: Char): Boolean = c.isLetterOrDigit()

private const val LEAD_SCALE = 1.24f

/** 一条待写的显示样式；按起点排好序再写，避免区间表反复重排。 */
private class PendingSpan(val start: Int, val end: Int, val style: SpanStyle)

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
        if (length > 0) {
            val spans = ArrayList<PendingSpan>(config.tints.size + 64)

            // 1) 句首首字放大：逐段取缓存好的句首相对位置，平移到全文偏移。
            //    关闭该样式时整块跳过：这段扫描本来是 O(全章字数)，每帧白跑一次纯浪费。
            if (config.leadEnabled) {
                val leadStyle = SpanStyle(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (config.fontSizeSp * LEAD_SCALE).sp,
                )
                var paragraphStart = 0
                while (paragraphStart < length) {
                    var paragraphEnd = paragraphStart
                    while (paragraphEnd < length && charAt(paragraphEnd) != '\n') paragraphEnd++
                    if (paragraphEnd > paragraphStart) {
                        val builder = StringBuilder(paragraphEnd - paragraphStart)
                        var index = paragraphStart
                        while (index < paragraphEnd) {
                            builder.append(charAt(index))
                            index++
                        }
                        val paragraph = builder.toString()
                        for (head in SentenceHeadCache.headsOf(paragraph)) {
                            val at = paragraphStart + head
                            spans.add(PendingSpan(at, at + 1, leadStyle))
                        }
                    }
                    paragraphStart = paragraphEnd + 1
                }
            }

            // 2) 高亮区间原样落到显示层，不做偏移映射。
            for (tint in config.tints) {
                val tintStart = tint.start.coerceIn(0, length)
                val tintEnd = tint.end.coerceIn(0, length)
                if (tintStart < tintEnd) {
                    spans.add(PendingSpan(tintStart, tintEnd, SpanStyle(color = tint.color)))
                }
            }

            // 3) 统一按起点升序写入。
            //    区间表每次 addStyle 都要按位置重排，乱序插入时后写入的区间会把前面插好的
            //    区间切开甚至吞掉——表现就是"开头几段没颜色、后面段落正常，重进又好了"。
            //    先排序再顺序写，位置单调递增，样式一条都不会丢。
            spans.sortWith(compareBy<PendingSpan> { it.start }.thenBy { it.end })
            for (span in spans) {
                addStyle(
                    spanStyle = span.style,
                    range = TextRange(span.start, span.end),
                    expandPolicy = ExpandPolicy.InsideOnly,
                )
            }
        }
    }
}

/** 光标所在段是否缺缩进（空段落也算缺：段首就该缩进，光标直接落在缩进之后）。 */
fun TextFieldState.paragraphIndentMissing(indent: String = FIRST_LINE_INDENT): Boolean {
    val sel = selection
    if (!sel.collapsed) return false
    val t = text
    var start = sel.start.coerceIn(0, t.length)
    while (start > 0 && t[start - 1] != '\n') start--
    var blankEnd = start
    while (blankEnd < t.length && isIndentBlank(t[blankEnd])) blankEnd++
    if (blankEnd - start == indent.length && t.length >= start + indent.length) {
        return t.subSequence(start, start + indent.length).toString() != indent
    }
    return true
}

/**
 * 就地给光标所在段补上缩进。新章节第一段、回车产生的空段都没有"正文内容"，
 * 也走不到 [applyFirstLineIndentAfterEnter]，这里统一兜住：不管段里有字没字，
 * 只要段首不是恰好一组缩进就补齐，光标跟着落到缩进之后，一进章节就是缩进起笔。
 */
fun TextFieldBuffer.ensureParagraphIndent(indent: String = FIRST_LINE_INDENT): Boolean {
    if (indent.isEmpty()) return false
    val sel = selection
    if (!sel.collapsed) return false
    val text = asCharSequence()
    var start = sel.start.coerceIn(0, length)
    while (start > 0 && text[start - 1] != '\n') start--
    var blankEnd = start
    while (blankEnd < length && isIndentBlank(text[blankEnd])) blankEnd++
    if (blankEnd - start == indent.length && text.length >= start + indent.length &&
        text.subSequence(start, start + indent.length).toString() == indent
    ) {
        return false
    }
    replace(start, blankEnd, indent)
    val caret = (sel.start - (blankEnd - start) + indent.length).coerceIn(0, length)
    selection = TextRange(caret)
    return true
}

/**
 * 段落内句首相对位置的缓存。
 *
 * 输出变换每次布局都要重跑，逐字扫全章找句首这件事不该跟着章节变长而变贵：
 * 段落文本没变就直接复用上次的句首位置，粘贴大段、滚动、改一个字都只算真正变化的那段。
 */
private object SentenceHeadCache {
    private const val MAX_ENTRIES = 512

    private val cache = object : LinkedHashMap<String, IntArray>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, IntArray>) =
            size > MAX_ENTRIES
    }

    /** 断句点之后的第一个文字才算句首；标点、符号、空白一律断句。 */
    fun headsOf(paragraph: String): IntArray {
        synchronized(cache) { cache[paragraph] }?.let { return it }
        val heads = ArrayList<Int>(8)
        var atSentenceStart = true
        for (index in paragraph.indices) {
            if (isLeadText(paragraph[index])) {
                if (atSentenceStart) {
                    heads.add(index)
                    atSentenceStart = false
                }
            } else {
                atSentenceStart = true
            }
        }
        val result = heads.toIntArray()
        synchronized(cache) { cache[paragraph] = result }
        return result
    }
}