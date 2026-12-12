package com.voicetyping.app.feature.writer.virtual

import com.voicetyping.app.data.RichParagraph
import com.voicetyping.app.data.RichSpan

/**
 * 行虚拟化内核的文本模型。
 *
 * 这里只存两样东西：正文本身，以及用户层的样式区间（RichSpan / RichParagraph）。
 * 不碰 Spannable、不碰 Editable：所有偏移都是绝对字符偏移，语义和落盘的 RichBody 完全一致，
 * 存读之间不需要任何换算。样式跟着文本一起被本类修好偏移，编辑时不用重算整章。
 */
internal class LineTextModel {
    private val builder = StringBuilder()
    private var textCache: String? = null

    private var lineStarts: IntArray = EMPTY_LINES
    private var linesDirty = false

    /** 用户层样式：随正文一起落盘的加粗/斜体/颜色/字号/下划线/删除线。 */
    val spans = ArrayList<RichSpan>(8)

    /** 段落对齐。 */
    val paragraphs = ArrayList<RichParagraph>(4)

    val length: Int get() = builder.length

    fun isEmpty(): Boolean = builder.length == 0

    /** 正文快照：一次编辑只拷贝一次，输入路径上别反复拿。 */
    val text: String
        get() = textCache ?: builder.toString().also { textCache = it }

    fun charAt(index: Int): Char = builder[index]

    fun subSequence(start: Int, end: Int): CharSequence {
        val s = start.coerceIn(0, builder.length)
        val e = end.coerceIn(s, builder.length)
        return builder.subSequence(s, e)
    }

    fun substring(start: Int, end: Int): String {
        val s = start.coerceIn(0, builder.length)
        val e = end.coerceIn(s, builder.length)
        return builder.substring(s, e)
    }

    // ---- 行索引 ----

    val lineCount: Int
        get() {
            ensureLines()
            return lineStarts.size
        }

    fun lineStart(line: Int): Int {
        ensureLines()
        if (lineStarts.isEmpty()) return 0
        return lineStarts[line.coerceIn(0, lineStarts.size - 1)]
    }

    /** 行尾（不含换行符）。 */
    fun lineEnd(line: Int): Int {
        ensureLines()
        if (lineStarts.isEmpty()) return 0
        val i = line.coerceIn(0, lineStarts.size - 1)
        return if (i + 1 < lineStarts.size) lineStarts[i + 1] - 1 else builder.length
    }

    fun lineText(line: Int): String {
        val s = lineStart(line)
        val e = lineEnd(line)
        return builder.substring(s, e)
    }

    /** 偏移落在第几行（二分，行数是段落数，量级几千，快）。 */
    fun lineOf(offset: Int): Int {
        ensureLines()
        if (lineStarts.isEmpty()) return 0
        val at = offset.coerceIn(0, builder.length)
        var lo = 0
        var hi = lineStarts.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (lineStarts[mid] <= at) lo = mid else hi = mid - 1
        }
        return lo
    }

    private fun ensureLines() {
        if (!linesDirty && lineStarts.isNotEmpty()) return
        if (builder.isEmpty()) {
            // 空文档也要有"一行"：光标得画得出来，点击也得落得下
            lineStarts = EMPTY_LINES
            linesDirty = false
            return
        }
        var count = 1
        for (i in 0 until builder.length) if (builder[i] == '\n') count++
        val arr = IntArray(count)
        var k = 1
        for (i in 0 until builder.length) if (builder[i] == '\n') arr[k++] = i + 1
        lineStarts = arr
        linesDirty = false
    }

    // ---- 编辑 ----

    fun replaceAll(raw: String) {
        builder.setLength(0)
        builder.append(raw)
        textCache = null
        linesDirty = true
        spans.clear()
        paragraphs.clear()
    }

    /** 只替换正文，保留样式（用于缩进归一这类整篇改写）。 */
    fun replaceBody(raw: String) {
        val old = length
        val removed = old
        builder.setLength(0)
        builder.append(raw)
        textCache = null
        linesDirty = true
        remapAll(0, removed, raw.length)
        textCache = null
    }

    /**
     * 替换 [start, end) 为 [raw]，样式区间跟着移动。
     * 返回实际影响前文长度（= end - start），调用方拿去维护字数增量。
     */
    fun replace(start: Int, end: Int, raw: String): Int {
        val s = start.coerceIn(0, builder.length)
        val e = end.coerceIn(s, builder.length)
        val removed = e - s
        if (removed == 0 && raw.isEmpty()) return 0
        if (removed > 0) builder.delete(s, e)
        if (raw.isNotEmpty()) builder.insert(s, raw)
        textCache = null
        if (removed > 0 || raw.contains('\n')) linesDirty = true
        remapAll(s, removed, raw.length)
        textCache = null
        return removed
    }

    private fun remapAll(editStart: Int, removed: Int, inserted: Int) {
        if (removed == 0 && inserted == 0) return
        var i = 0
        while (i < spans.size) {
            val span = spans[i]
            val ns = mapOffset(span.start, editStart, removed, inserted)
            val ne = mapOffset(span.end, editStart, removed, inserted)
            if (ne <= ns) {
                spans.removeAt(i)
            } else {
                spans[i] = span.copy(start = ns, end = ne)
                i++
            }
        }
        i = 0
        while (i < paragraphs.size) {
            val paragraph = paragraphs[i]
            val ns = mapOffset(paragraph.start, editStart, removed, inserted)
            val ne = mapOffset(paragraph.end, editStart, removed, inserted)
            if (ne <= ns) {
                paragraphs.removeAt(i)
            } else {
                paragraphs[i] = paragraph.copy(start = ns, end = ne)
                i++
            }
        }
    }

    private fun mapOffset(pos: Int, editStart: Int, removed: Int, inserted: Int): Int {
        val editEnd = editStart + removed
        return when {
            pos <= editStart -> pos
            pos >= editEnd -> pos - removed + inserted
            else -> editStart + if (inserted > 0) inserted else 0
        }
    }

    // ---- 样式读写 ----

    fun clearUserStyles() {
        spans.clear()
        paragraphs.clear()
    }

    fun spanAt(offset: Int): RichSpan? {
        for (span in spans) if (offset >= span.start && offset < span.end) return span
        return null
    }

    fun spansIn(from: Int, to: Int): List<RichSpan> {
        if (to <= from) return emptyList()
        return spans.filter { it.end > from && it.start < to }
    }

    fun paragraphAt(offset: Int): RichParagraph? {
        for (paragraph in paragraphs) if (offset >= paragraph.start && offset < paragraph.end) return paragraph
        return null
    }

    private companion object {
        /** 空文档时也保留一个行首，保证光标与点击有落点。 */
        val EMPTY_LINES = intArrayOf(0)
    }
}