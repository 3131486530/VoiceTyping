package com.voicetyping.app.feature.markdown

import androidx.compose.ui.text.TextRange

/** 富文本工具条支持的操作。 */
enum class MdAction {
    Bold,
    Italic,
    Strike,
    InlineCode,
    Heading1,
    Heading2,
    Heading3,
    Quote,
    BulletList,
    OrderedList,
    CodeBlock,
    Link,
    Divider,
}

data class MdEditResult(val text: String, val selection: TextRange)

/**
 * Markdown 编辑操作：全部作用于纯文本，不存在隐藏格式状态。
 *
 * 插入标记时不写占位文字，只在标记之间留下光标，用户直接输入即可；
 * 行前缀类操作保持光标在原来的字符位置，不会甩到行尾。
 */
object MarkdownEditor {

    val anyLinePrefix = Regex("^(\\s*)(#{1,6}\\s+|>\\s?|[-*+]\\s+|\\d{1,9}[.)]\\s+)")

    fun apply(text: String, selection: TextRange, action: MdAction): MdEditResult {
        val start = selection.min.coerceIn(0, text.length)
        val end = selection.max.coerceIn(0, text.length)
        return when (action) {
            MdAction.Bold -> wrapInline(text, start, end, "**")
            MdAction.Italic -> wrapInline(text, start, end, "*")
            MdAction.Strike -> wrapInline(text, start, end, "~~")
            MdAction.InlineCode -> wrapInline(text, start, end, "`")
            MdAction.Heading1 -> toggleLinePrefix(text, start, end, "# ")
            MdAction.Heading2 -> toggleLinePrefix(text, start, end, "## ")
            MdAction.Heading3 -> toggleLinePrefix(text, start, end, "### ")
            MdAction.Quote -> toggleLinePrefix(text, start, end, "> ")
            MdAction.BulletList -> toggleLinePrefix(text, start, end, "- ")
            MdAction.OrderedList -> toggleLinePrefix(text, start, end, "1. ")
            MdAction.CodeBlock -> wrapBlock(text, start, end, "```\n", "\n```")
            MdAction.Link -> insertLink(text, start, end)
            MdAction.Divider -> insertDivider(text, start, end)
        }
    }

    /** 行内标记：有选区就包住选区，无选区就只留一对空标记、光标居中。 */
    private fun wrapInline(text: String, start: Int, end: Int, marker: String): MdEditResult {
        val selected = text.substring(start, end)
        val newText = buildString {
            append(text, 0, start)
            append(marker)
            append(selected)
            append(marker)
            append(text, end, text.length)
        }
        val caret = if (selected.isEmpty()) {
            start + marker.length
        } else {
            start + marker.length + selected.length + marker.length
        }
        return MdEditResult(newText, TextRange(caret))
    }

    /** 块级包裹：整块独立成行，光标落在开标记之后，中间不写占位文字。 */
    private fun wrapBlock(
        text: String,
        start: Int,
        end: Int,
        open: String,
        close: String,
    ): MdEditResult {
        val selected = text.substring(start, end)
        val lead = if (start == 0 || text[start - 1] == '\n') "" else "\n"
        val tail = if (end == text.length || text[end] == '\n') "" else "\n"
        val newText = buildString {
            append(text, 0, start)
            append(lead)
            append(open)
            append(selected)
            append(close)
            append(tail)
            append(text, end, text.length)
        }
        val caret = start + lead.length + open.length + selected.length
        return MdEditResult(newText, TextRange(caret))
    }

    /** 链接：只插 `[]()`，光标落在方括号里。 */
    private fun insertLink(text: String, start: Int, end: Int): MdEditResult {
        val selected = text.substring(start, end)
        val newText = buildString {
            append(text, 0, start)
            append('[')
            append(selected)
            append("]()")
            append(text, end, text.length)
        }
        val caret = if (selected.isEmpty()) {
            start + 1
        } else {
            start + selected.length + 3
        }
        return MdEditResult(newText, TextRange(caret))
    }

    private fun insertDivider(text: String, start: Int, end: Int): MdEditResult {
        val lead = if (start == 0 || text[start - 1] == '\n') "" else "\n"
        val tail = if (end == text.length || text[end] == '\n') "" else "\n"
        val snippet = lead + "---" + tail
        val newText = buildString {
            append(text, 0, start)
            append(snippet)
            append(text, end, text.length)
        }
        val caret = start + snippet.length
        return MdEditResult(newText, TextRange(caret))
    }

    /**
     * 行前缀切换：作用于选区覆盖的每一行。
     * 所有行已带同类前缀时统一去掉，否则先剥离旧前缀再统一加上目标前缀，避免 `#` 与 `- ` 叠加。
     * 光标按行内相对位置映射，加/去前缀后仍停在原来的字符旁，不会跳到行尾或下一行。
     */
    private fun toggleLinePrefix(text: String, start: Int, end: Int, prefix: String): MdEditResult {
        val lineStart = if (start == 0) 0 else text.lastIndexOf('\n', start - 1) + 1
        val searchFrom = if (end > start) end - 1 else end
        val newline = text.indexOf('\n', searchFrom.coerceIn(0, text.length))
        val blockEnd = if (newline < 0) text.length else newline
        val safeBlockEnd = blockEnd.coerceAtLeast(lineStart)
        val block = text.substring(lineStart, safeBlockEnd)
        val lines = block.split('\n')
        val family = familyOf(prefix)
        // 全空行时 all{} 会因空集合返回 true，导致在空行上点标题毫无反应，这里先取出非空行再判定。
        val meaningful = lines.filter { it.isNotBlank() }
        val allPrefixed = meaningful.isNotEmpty() && meaningful.all { line -> family.containsMatchIn(line) }
        val rewrittenLines = lines.map { line ->
            when {
                // 多行选区里的空行保持原样；整块都是空行时则按目标前缀补齐，否则工具条点了没反应。
                line.isBlank() && meaningful.isNotEmpty() -> line
                allPrefixed -> line.replaceFirst(anyLinePrefix, "$1")
                else -> prefix + line.replaceFirst(anyLinePrefix, "$1")
            }
        }
        val rewritten = rewrittenLines.joinToString(separator = "\n")
        val newText = buildString {
            append(text, 0, lineStart)
            append(rewritten)
            append(text, safeBlockEnd, text.length)
        }
        val anchor = if (end > start) end else start
        return MdEditResult(newText, TextRange(mapOffset(anchor, lineStart, block, lines, rewrittenLines)))
    }

    /** 把原文偏移映射成改写后的偏移：同一行内平移前缀差值，跨行按每行长度累计。 */
    private fun mapOffset(
        offset: Int,
        lineStart: Int,
        block: String,
        lines: List<String>,
        rewrittenLines: List<String>,
    ): Int {
        val inBlock = (offset - lineStart).coerceIn(0, block.length)
        var consumed = 0
        var mapped = lineStart
        for (i in lines.indices) {
            val originalLength = lines[i].length
            val newLength = rewrittenLines[i].length
            if (inBlock <= consumed + originalLength) {
                val local = inBlock - consumed
                return mapped + (local + (newLength - originalLength)).coerceIn(0, newLength)
            }
            consumed += originalLength + 1
            mapped += newLength + 1
        }
        return mapped
    }

    private fun familyOf(prefix: String): Regex = when {
        prefix.startsWith("#") -> Regex("^\\s*#{1,6}\\s+")
        prefix.startsWith(">") -> Regex("^\\s*>\\s*")
        prefix.startsWith("-") -> Regex("^\\s*[-*+]\\s+")
        else -> Regex("^\\s*\\d{1,9}[.)]\\s+")
    }
}