package com.voicetyping.app.feature.richtext

import androidx.compose.foundation.text.input.ExpandPolicy
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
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
    /** 整章所有句首字符的全文偏移，升序。由 leadOffsetsOf 在正文变化时预算一次。 */
    val leadOffsets: List<Int> = emptyList(),
    /**
     * 输入进行中（两次按键间隔小于空闲阈值）为 true，此时不产生任何装饰 span。
     *
     * 长章节里句首与色块 span 加起来上千个，每个都会切断文本 run，整章重排因此
     * 从纯文本成本涨到十几毫秒，这是两千字以上打字掉帧的直接来源。输入期间退化成
     * 纯文本重排，收手后再一次性补齐装饰，视觉上只是样式晚到一瞬。
     */
    val typing: Boolean = false,
    /** 句首放大用的固定行高（sp），0 表示跟随正文；写死之后放大字号不会撑高行，输入与收手切换不跳行。 */
    val lineHeightSp: Float = 0f,
)

/**
 * 句首放大只认真的文字：汉字、字母、数字。
 * 其余一切字符——句号、逗号、顿号、冒号、分号、感叹号、问号、省略号、破折号、
 * 引号、括号、书名号、各种空白——都当作断句符号。
 * 于是逗号后面的那句首字同样会放大，不再只有每段第一句生效。
 */
private fun isLeadText(c: Char): Boolean = c.isLetterOrDigit()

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
        // 输入进行中只输出纯文本，一个 span 都不加：整章重排走最便宜的纯文本路径。
        if (config.typing) return@OutputTransformation
        if (length > 0) {
            val leadStyle = if (config.leadEnabled && config.leadOffsets.isNotEmpty()) {
                SpanStyle(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (config.fontSizeSp * LEAD_SCALE).sp,
                    lineHeight = if (config.lineHeightSp > 0f) {
                        config.lineHeightSp.sp
                    } else {
                        TextUnit.Unspecified
                    },
                )
            } else {
                null
            }
            val leads = if (leadStyle == null) emptyList() else config.leadOffsets
            val tints = config.tints
            var li = 0
            var ti = 0
            while (li < leads.size || ti < tints.size) {
                val leadAt = if (li < leads.size) leads[li] else Int.MAX_VALUE
                val tintStart = if (ti < tints.size) tints[ti].start else Int.MAX_VALUE
                if (leadAt <= tintStart) {
                    if (leadStyle != null && leadAt >= 0 && leadAt < length) {
                        addStyle(leadStyle, TextRange(leadAt, leadAt + 1), ExpandPolicy.InsideOnly)
                    }
                    li += 1
                } else {
                    val tint = tints[ti]
                    val from = tint.start.coerceIn(0, length)
                    val to = tint.end.coerceIn(0, length)
                    if (from < to) {
                        addStyle(SpanStyle(color = tint.color), TextRange(from, to), ExpandPolicy.InsideOnly)
                    }
                    ti += 1
                }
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

/** 句首放大的标记数量上限：极端章节里几百上千个 span 会拖慢文本布局，截断不影响可读性。 */
private const val MAX_LEAD_OFFSETS = 2_000

/**
 * 预算整章所有句首字符的全文偏移，升序返回。
 *
 * 这件事原先在输出变换里做：每次布局都要逐字扫全章，还要为每段拼一个 StringBuilder 去查缓存。
 * 提到组合层之后，正文变一次只算一次，输出变换退化成纯 addStyle；
 * 句首本身仍按段落缓存（[SentenceHeadCache]），改一个字只重算那一段。
 */
fun leadOffsetsOf(text: String): List<Int> {
    if (text.isEmpty()) return emptyList()
    val out = ArrayList<Int>(64)
    var lineStart = 0
    while (lineStart < text.length && out.size < MAX_LEAD_OFFSETS) {
        var lineEnd = text.indexOf('\n', lineStart)
        if (lineEnd < 0) lineEnd = text.length
        if (lineEnd > lineStart) {
            val heads = SentenceHeadCache.headsOf(text.substring(lineStart, lineEnd))
            for (head in heads) {
                if (out.size >= MAX_LEAD_OFFSETS) break
                out.add(lineStart + head)
            }
        }
        if (lineEnd >= text.length) break
        lineStart = lineEnd + 1
    }
    return out
}
