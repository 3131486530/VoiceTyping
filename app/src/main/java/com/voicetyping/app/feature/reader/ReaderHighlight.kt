package com.voicetyping.app.feature.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.voicetyping.app.feature.richtext.TextTint
import com.voicetyping.app.feature.writer.HighlightConfig
import com.voicetyping.app.feature.writer.HighlightGroup
import com.voicetyping.app.feature.writer.HighlightMatcher
import com.voicetyping.app.feature.writer.parseHighlightColor

/**
 * 阅读模式复用写作页的高亮样式。
 *
 * 与章节编辑器共用同一套分组、词库与匹配规则（含对话高亮），
 * 只叠加颜色 span，不改字号与字重，正文行的宽度和高度与分页测量保持一致，
 * 因此翻页的分页结果不会因为高亮而错位。
 */
object ReaderHighlight {

    /** 空段落占位文本，与 ReaderPaginator 内部常量保持一致 */
    private const val BLANK_LINE = " "

    /** 单章参与着色的最大字符数，超出后跳过着色，避免超长章节拖慢翻页 */
    private const val MAX_HIGHLIGHT_LENGTH = 200_000

    /** 组合高亮分组：自定义分组 + 对话高亮，口径与写作页一致 */
    fun buildGroups(
        config: HighlightConfig,
        dialogueEnabled: Boolean,
        dialogueColorHex: String,
    ): List<HighlightGroup> = buildList {
        if (config.enabled) addAll(config.groups)
        if (dialogueEnabled) add(HighlightConfig.dialogueGroup(dialogueColorHex))
    }

    /** 逐段算好命中区间并解析成颜色，供渲染时按块裁剪 */
    fun paragraphTints(
        paragraphs: List<String>,
        groups: List<HighlightGroup>,
    ): Map<Int, List<TextTint>> {
        if (groups.isEmpty() || paragraphs.isEmpty()) return emptyMap()
        if (paragraphs.sumOf { it.length } > MAX_HIGHLIGHT_LENGTH) return emptyMap()
        val result = HashMap<Int, List<TextTint>>()
        paragraphs.forEachIndexed { index, paragraph ->
            if (paragraph.isEmpty()) return@forEachIndexed
            val ranges = HighlightMatcher.findRanges(paragraph, groups)
            if (ranges.isEmpty()) return@forEachIndexed
            result[index] = ranges.map { TextTint(it.start, it.end, parseHighlightColor(it.colorHex)) }
        }
        return result
    }

    /**
     * 渲染一个页内文本块。
     *
     * 文本口径与 [ReaderPaginator.blockText] 完全一致（含段首缩进与空段占位），
     * 额外把段落内的命中区间换算到块内偏移后着色。
     */
    fun styledBlockText(
        paragraph: String,
        block: ReaderBlock,
        indentPrefix: String,
        tints: List<TextTint>,
    ): AnnotatedString {
        val text = if (paragraph.isEmpty()) BLANK_LINE else paragraph
        val start = block.start.coerceIn(0, text.length)
        val end = block.end.coerceIn(start, text.length)
        val prefix = if (block.start == 0 && paragraph.firstOrNull()?.isWhitespace() != true) {
            indentPrefix
        } else {
            ""
        }
        val body = text.substring(start, end)
        return buildAnnotatedString {
            append(prefix)
            val bodyOffset = length
            append(body)
            tints.forEach { tint ->
                val styleStart = (bodyOffset + tint.start - start).coerceIn(0, length)
                val styleEnd = (bodyOffset + tint.end - start).coerceIn(styleStart, length)
                if (styleEnd > styleStart) {
                    addStyle(SpanStyle(color = tint.color), styleStart, styleEnd)
                }
            }
        }
    }
}