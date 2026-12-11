package com.voicetyping.app.feature.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints

/**
 * 页内文本块。
 *
 * [start] / [end] 为块在所属段落内的字符区间（UTF-16，不含 end），
 * 普通段落整段一个块，超出整页高度的超长段落按行拆成多个块。
 */
data class ReaderBlock(
    val paragraphIndex: Int,
    val start: Int,
    val end: Int,
    val heightPx: Int,
)

/** 一页的内容切片，[hasTitle] 表示本页顶部是否渲染章节标题 */
data class ReaderPage(
    val blocks: List<ReaderBlock>,
    val hasTitle: Boolean,
)

/**
 * 阅读模式正文分页器。
 *
 * 按 [TextMeasurer] 实测高度切页，而非按字数估算，页末不会出现半行被裁掉；
 * 单段比一整页还高时按行继续切块，保证极端长段也能完整显示。
 */
object ReaderPaginator {

    /** 空段落占位文本，保证空行仍然占据一行高度 */
    private const val BLANK_LINE = " "

    /** 全角空格缩进，与写作页排版保持一致 */
    private const val INDENT = "\u3000\u3000"

    fun paginate(
        measurer: TextMeasurer,
        chapterTitle: String,
        content: String,
        bodyStyle: TextStyle,
        titleStyle: TextStyle,
        showTitle: Boolean,
        firstLineIndent: Boolean,
        paragraphGapPx: Int,
        widthPx: Int,
        heightPx: Int,
        /**
         * 段落样式化文本（含段首缩进）。
         *
         * 传入后分页按带样式的文本实测：字号缩放、加粗、句首放大都会影响行宽行高，
         * 只在渲染层加样式而测量用纯文本，页末就会出现半行被裁掉。
         */
        styledParagraph: ((paragraphIndex: Int, indentPrefix: String) -> AnnotatedString)? = null,
    ): List<ReaderPage> {
        if (widthPx <= 0 || heightPx <= 0) return emptyList()

        val paragraphs = content.split('\n')
        var lastParagraph = paragraphs.size - 1
        // 尾部空段落不参与分页，否则正文刚好占满一页时会多出一张只有标题的空白页
        while (lastParagraph > 0 && paragraphs[lastParagraph].isBlank()) lastParagraph--

        val indentPrefix = if (firstLineIndent) INDENT else ""
        val titleShown = showTitle && chapterTitle.isNotBlank()
        val titleHeight = if (titleShown) {
            measureHeight(measurer, AnnotatedString(chapterTitle), titleStyle, widthPx) + paragraphGapPx
        } else {
            0
        }

        val pages = ArrayList<ReaderPage>()
        var blocks = ArrayList<ReaderBlock>()
        var used = titleHeight

        fun flush() {
            pages.add(ReaderPage(blocks, titleShown))
            blocks = ArrayList()
            used = titleHeight
        }

        for (index in 0..lastParagraph) {
            val raw = paragraphs[index]
            val text = if (raw.isEmpty()) BLANK_LINE else raw
            // 正文里已经带段首全角空格（编辑器写入的真实缩进）时不再叠加
            val prefix = paragraphPrefix(raw, indentPrefix)
            val measured = styledParagraph?.invoke(index, indentPrefix) ?: AnnotatedString(prefix + text)
            val layout = measurer.measure(
                text = measured,
                style = bodyStyle,
                constraints = Constraints(maxWidth = widthPx),
            )
            val wholeHeight = layout.size.height + paragraphGapPx

            if (used + wholeHeight <= heightPx) {
                blocks.add(ReaderBlock(index, 0, text.length, wholeHeight))
                used += wholeHeight
                continue
            }
            if (blocks.isNotEmpty()) {
                flush()
                if (used + wholeHeight <= heightPx) {
                    blocks.add(ReaderBlock(index, 0, text.length, wholeHeight))
                    used += wholeHeight
                    continue
                }
            }

            // 整段比一页还高：按行切块
            val lineCount = layout.lineCount
            var line = 0
            while (line < lineCount) {
                var accumulated = 0
                var endLine = line
                while (endLine < lineCount) {
                    val lineHeight = lineHeightOf(layout, endLine)
                    val isLastLine = endLine == lineCount - 1
                    val add = lineHeight + if (isLastLine) paragraphGapPx else 0
                    if (used + accumulated + add > heightPx) break
                    accumulated += add
                    endLine++
                }
                if (endLine == line) {
                    if (blocks.isNotEmpty()) {
                        flush()
                        continue
                    }
                    // 空页也放不下一行：强制放一行，避免死循环
                    endLine = line + 1
                    val forced = lineHeightOf(layout, line) +
                        if (line == lineCount - 1) paragraphGapPx else 0
                    accumulated = forced
                }

                val blockStart = if (line == 0) 0 else (layout.getLineStart(line) - prefix.length).coerceIn(0, text.length)
                val blockEnd = if (endLine >= lineCount) {
                    text.length
                } else {
                    (layout.getLineStart(endLine) - prefix.length).coerceIn(0, text.length)
                }
                blocks.add(ReaderBlock(index, blockStart, blockEnd.coerceAtLeast(blockStart), accumulated))
                used += accumulated
                line = endLine
                if (line < lineCount) flush()
            }
        }

        if (blocks.isNotEmpty() || pages.isEmpty()) flush()
        return pages
    }

    /** 取块在页面上的实际渲染文本，块起始于段落首字符时补上段首缩进 */
    fun blockText(paragraph: String, block: ReaderBlock, indentPrefix: String): String {
        val text = if (paragraph.isEmpty()) BLANK_LINE else paragraph
        val start = block.start.coerceIn(0, text.length)
        val end = block.end.coerceIn(start, text.length)
        val prefix = if (block.start == 0) paragraphPrefix(paragraph, indentPrefix) else ""
        return prefix + text.substring(start, end)
    }

    private fun measureHeight(
        measurer: TextMeasurer,
        text: AnnotatedString,
        style: TextStyle,
        widthPx: Int,
    ): Int = measurer.measure(
        text = text,
        style = style,
        constraints = Constraints(maxWidth = widthPx),
    ).size.height

    private fun lineHeightOf(layout: androidx.compose.ui.text.TextLayoutResult, line: Int): Int =
        (layout.getLineBottom(line) - layout.getLineTop(line)).toInt()
}