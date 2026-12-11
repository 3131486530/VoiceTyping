package com.voicetyping.app.feature.markdown

/** Markdown 行内片段，渲染层据此加粗／斜体／着色。 */
sealed interface MdSpan {
    val text: String

    data class Plain(override val text: String) : MdSpan
    data class Bold(override val text: String) : MdSpan
    data class Italic(override val text: String) : MdSpan
    data class Strike(override val text: String) : MdSpan
    data class Code(override val text: String) : MdSpan
    data class Link(override val text: String, val url: String) : MdSpan
}

/** Markdown 块级结构。 */
sealed interface MdBlock {
    data class Heading(val level: Int, val spans: List<MdSpan>) : MdBlock
    data class Paragraph(val spans: List<MdSpan>) : MdBlock
    data class Quote(val spans: List<MdSpan>, val depth: Int) : MdBlock
    data class Bullet(val marker: String, val indent: Int, val spans: List<MdSpan>) : MdBlock
    data class Ordered(val number: Int, val indent: Int, val spans: List<MdSpan>) : MdBlock
    data class Code(val language: String, val code: String) : MdBlock
    data object Divider : MdBlock
    data object Blank : MdBlock
}

/**
 * 轻量 Markdown 解析器：只覆盖写作场景常用的块级与行内语法，
 * 不追求完整 CommonMark 兼容，解析过程不抛异常、不递归，保证输入任意文本都能出结果。
 */
object MarkdownParser {

    private val headingRegex = Regex("^(#{1,6})[ \\t]+(.*)$")
    private val quoteRegex = Regex("^((>)+)[ \\t]?(.*)$")
    private val bulletRegex = Regex("^(\\s*)([-*+])[ \\t]+(.*)$")
    private val orderedRegex = Regex("^(\\s*)(\\d{1,9})[.)][ \\t]+(.*)$")

    /** 解析整篇正文为块列表。 */
    fun parse(text: String): List<MdBlock> {
        if (text.isEmpty()) return emptyList()
        val lines = text.split('\n')
        val blocks = mutableListOf<MdBlock>()
        var index = 0
        while (index < lines.size) {
            val raw = lines[index]
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) {
                blocks.add(MdBlock.Blank)
                index++
                continue
            }
            val fence = fenceOf(trimmed)
            if (fence != null) {
                val language = trimmed.removePrefix(fence).trim()
                val body = StringBuilder()
                index++
                while (index < lines.size && fenceOf(lines[index].trim()) == null) {
                    if (body.isNotEmpty()) body.append('\n')
                    body.append(lines[index])
                    index++
                }
                // 跳过结束围栏
                if (index < lines.size) index++
                blocks.add(MdBlock.Code(language, body.toString()))
                continue
            }
            if (isDivider(trimmed)) {
                blocks.add(MdBlock.Divider)
                index++
                continue
            }
            val heading = headingRegex.find(raw)
            if (heading != null) {
                blocks.add(MdBlock.Heading(heading.groupValues[1].length, parseInline(heading.groupValues[2])))
                index++
                continue
            }
            val quote = quoteRegex.find(raw)
            if (quote != null) {
                blocks.add(MdBlock.Quote(parseInline(quote.groupValues[3]), quote.groupValues[2].length))
                index++
                continue
            }
            val bullet = bulletRegex.find(raw)
            if (bullet != null) {
                blocks.add(
                    MdBlock.Bullet(
                        marker = bullet.groupValues[2],
                        indent = indentLevel(bullet.groupValues[1]),
                        spans = parseInline(bullet.groupValues[3]),
                    ),
                )
                index++
                continue
            }
            val ordered = orderedRegex.find(raw)
            if (ordered != null) {
                blocks.add(
                    MdBlock.Ordered(
                        number = ordered.groupValues[2].toIntOrNull() ?: 1,
                        indent = indentLevel(ordered.groupValues[1]),
                        spans = parseInline(ordered.groupValues[3]),
                    ),
                )
                index++
                continue
            }
            blocks.add(MdBlock.Paragraph(parseInline(trimmed)))
            index++
        }
        return blocks
    }

    /** 解析单行内联语法；标记未闭合时按普通文本处理，不吞字符。 */
    fun parseInline(text: String): List<MdSpan> {
        if (text.isEmpty()) return emptyList()
        val spans = mutableListOf<MdSpan>()
        val plain = StringBuilder()
        fun flushPlain() {
            if (plain.isNotEmpty()) {
                spans.add(MdSpan.Plain(plain.toString()))
                plain.setLength(0)
            }
        }
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                plain.append(text[i + 1])
                i += 2
                continue
            }
            if (c == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flushPlain()
                    spans.add(MdSpan.Code(text.substring(i + 1, end)))
                    i = end + 1
                    continue
                }
            }
            if ((c == '*' || c == '_' || c == '~') && i + 1 < text.length && text[i + 1] == c) {
                val delimiter = if (c == '~') "~~" else if (c == '*') "**" else "__"
                val end = text.indexOf(delimiter, i + 2)
                if (end > i + 2) {
                    val body = text.substring(i + 2, end)
                    flushPlain()
                    spans.add(
                        when (c) {
                            '~' -> MdSpan.Strike(body)
                            '*' -> MdSpan.Bold(body)
                            else -> MdSpan.Bold(body)
                        },
                    )
                    i = end + 2
                    continue
                }
            }
            if (c == '*' || c == '_') {
                val end = text.indexOf(c, i + 1)
                if (end > i + 1) {
                    flushPlain()
                    spans.add(MdSpan.Italic(text.substring(i + 1, end)))
                    i = end + 1
                    continue
                }
            }
            if (c == '[') {
                val close = text.indexOf(']', i + 1)
                if (close > i) {
                    val open = close + 1
                    if (open < text.length && text[open] == '(') {
                        val urlEnd = text.indexOf(')', open)
                        if (urlEnd > open + 1) {
                            flushPlain()
                            spans.add(
                                MdSpan.Link(
                                    text = text.substring(i + 1, close),
                                    url = text.substring(open + 1, urlEnd),
                                ),
                            )
                            i = urlEnd + 1
                            continue
                        }
                    }
                }
            }
            plain.append(c)
            i++
        }
        flushPlain()
        return spans
    }

    /** 渲染前的纯文本化：去掉标记符号，用于导出、朗读、字数口径统一。 */
    fun toPlainText(text: String): String {
        val blocks = parse(text)
        if (blocks.isEmpty()) return ""
        val builder = StringBuilder()
        blocks.forEachIndexed { index, block ->
            if (index > 0) builder.append('\n')
            when (block) {
                is MdBlock.Heading -> builder.append(plainOf(block.spans))
                is MdBlock.Paragraph -> builder.append(plainOf(block.spans))
                is MdBlock.Quote -> builder.append(plainOf(block.spans))
                is MdBlock.Bullet -> builder.append("• ").append(plainOf(block.spans))
                is MdBlock.Ordered -> builder.append(block.number).append(". ").append(plainOf(block.spans))
                is MdBlock.Code -> builder.append(block.code)
                MdBlock.Divider -> builder.append("———")
                MdBlock.Blank -> Unit
            }
        }
        return builder.toString()
    }

    private fun plainOf(spans: List<MdSpan>): String = spans.joinToString(separator = "") { it.text }

    private fun fenceOf(trimmed: String): String? = when {
        trimmed.startsWith("```") -> "```"
        trimmed.startsWith("~~~") -> "~~~"
        else -> null
    }

    private fun isDivider(trimmed: String): Boolean {
        if (trimmed.length < 3) return false
        val first = trimmed[0]
        if (first != '-' && first != '*' && first != '_') return false
        return trimmed.all { it == first || it == ' ' }
    }

    private fun indentLevel(spaces: String): Int = (spaces.length / 2).coerceAtMost(6)
}