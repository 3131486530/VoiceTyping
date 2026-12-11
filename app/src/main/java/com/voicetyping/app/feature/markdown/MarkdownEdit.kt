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

/** 一次编辑的结果：新正文与编辑后的选区。 */
data class MdEditResult(val text: String, val selection: TextRange)

/**
 * Markdown 富文本编辑：所有操作都是对纯文本的插入／包裹／行前缀切换，
 * 正文本身始终是合法 Markdown，不存在需要回写的隐藏格式状态。
 */
object MarkdownEditor {

    private val anyLinePrefix = Regex("^(\\s*)(#{1,6}\\s+|>\\s?|[-*+]\\s+|\\d{1,9}[.)]\\s+)")

    fun apply(text: String, selection: TextRange, action: MdAction): MdEditResult {
        val start = selection.min.coerceIn(0, text.length)
        val end = selection.max.coerceIn(0, text.length)
        return when (action) {
            MdAction.Bold -> wrapInline(text, start, end, "**", "粗体")
            MdAction.Italic -> wrapInline(text, start, end, "*", "斜体")
            MdAction.Strike -> wrapInline(text, start, end, "~~", "删除线")
            MdAction.InlineCode -> wrapInline(text, start, end, "`", "代码")
            MdAction.Heading1 -> toggleLinePrefix(text, start, end, "# ")
            MdAction.Heading2 -> toggleLinePrefix(text, start, end, "## ")
            MdAction.Heading3 -> toggleLinePrefix(text, start, end, "### ")
            MdAction.Quote -> toggleLinePrefix(text, start, end, "> ")
            MdAction.BulletList -> toggleLinePrefix(text, start, end, "- ")
            MdAction.OrderedList -> toggleLinePrefix(text, start, end, "1. ")
            MdAction.CodeBlock -> wrapBlock(text, start, end, "```\n", "\n```", "代码块")
            MdAction.Link -> insertLink(text, start, end)
            MdAction.Divider -> insertDivider(text, start, end)
        }
    }

    /** 行内包裹：有选区包住选中文字并把光标留在末尾，无选区插入成对标记并把光标放到中间。 */
    private fun wrapInline(text: String, start: Int, end: Int, marker: String, placeholder: String): MdEditResult {
        val selected = text.substring(start, end)
        val body = selected.ifEmpty { placeholder }
        val newText = buildString {
            append(text, 0, start)
            append(marker)
            append(body)
            append(marker)
            append(text, end, text.length)
        }
        val target = if (selected.isEmpty()) {
            TextRange(start + marker.length, start + marker.length + body.length)
        } else {
            TextRange(start + marker.length + body.length + marker.length)
        }
        return MdEditResult(newText, target)
    }

    /** 块级包裹：整块独立成行，光标落在块内第一行。 */
    private fun wrapBlock(
        text: String,
        start: Int,
        end: Int,
        open: String,
        close: String,
        placeholder: String,
    ): MdEditResult {
        val selected = text.substring(start, end)
        val body = selected.ifEmpty { placeholder }
        val lead = if (start == 0 || text[start - 1] == '\n') "" else "\n"
        val tail = if (end == text.length || text[end] == '\n') "" else "\n"
        val newText = buildString {
            append(text, 0, start)
            append(lead)
            append(open)
            append(body)
            append(close)
            append(tail)
            append(text, end, text.length)
        }
        val caret = start + lead.length + open.length + body.length
        return MdEditResult(newText, TextRange(caret))
    }

    /** 链接：选中文字当标题，光标跳到链接地址；无选区插入占位标题并选中它方便直接改写。 */
    private fun insertLink(text: String, start: Int, end: Int): MdEditResult {
        val selected = text.substring(start, end)
        val title = selected.ifEmpty { "链接文字" }
        val url = "https://"
        val newText = buildString {
            append(text, 0, start)
            append('[')
            append(title)
            append("](")
            append(url)
            append(')')
            append(text, end, text.length)
        }
        val urlStart = start + 1 + title.length + 2
        return if (selected.isEmpty()) {
            MdEditResult(newText, TextRange(start + 1, start + 1 + title.length))
        } else {
            MdEditResult(newText, TextRange(urlStart, urlStart + url.length))
        }
    }

    private fun insertDivider(text: String, start: Int, end: Int): MdEditResult {
        val lead = if (start == 0 || text[start - 1] == '\n') "" else "\n"
        val tail = if (end == text.length || text[end] == '\n') "" else "\n"
        val snippet = "$lead---$tail"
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
     */
    private fun toggleLinePrefix(text: String, start: Int, end: Int, prefix: String): MdEditResult {
        val lineStart = if (start == 0) 0 else text.lastIndexOf('\n', start - 1) + 1
        val searchFrom = if (end > start) end - 1 else end
        val newline = text.indexOf('\n', searchFrom.coerceIn(0, text.length))
        val blockEnd = if (newline < 0) text.length else newline
        val block = text.substring(lineStart, blockEnd.coerceAtLeast(lineStart))
        val lines = block.split('\n')
        val family = familyOf(prefix)
        val allPrefixed = lines.filter { it.isNotBlank() }.all { line -> family.containsMatchIn(line) }
        val rewritten = lines.map { line ->
            when {
                line.isBlank() -> line
                allPrefixed -> line.replaceFirst(anyLinePrefix, "$1")
                else -> prefix + line.replaceFirst(anyLinePrefix, "$1")
            }
        }.joinToString(separator = "\n")
        val newText = buildString {
            append(text, 0, lineStart)
            append(rewritten)
            append(text, blockEnd.coerceAtLeast(lineStart), text.length)
        }
        val caret = lineStart + rewritten.length
        return MdEditResult(newText, TextRange(caret))
    }

    private fun familyOf(prefix: String): Regex = when {
        prefix.startsWith("#") -> Regex("^\\s*#{1,6}\\s+")
        prefix.startsWith(">") -> Regex("^\\s*>\\s*")
        prefix.startsWith("-") -> Regex("^\\s*[-*+]\\s+")
        else -> Regex("^\\s*\\d{1,9}[.)]\\s+")
    }
}