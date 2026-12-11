package com.voicetyping.app.feature.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.voicetyping.app.data.RichBody
import com.voicetyping.app.feature.richtext.TextTint
import com.voicetyping.app.feature.richtext.richAlignOf
import com.voicetyping.app.feature.richtext.toSpanStyle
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

/** 空段落占位文本，保证空行仍然占据一行高度 */
private const val READER_BLANK_LINE = " "

/** 句首首字放大倍数，与写作页 [com.voicetyping.app.feature.richtext] 的排版保持一致 */
const val READER_LEAD_SCALE = 1.24f

/** 段落显示时的段首缩进：空段落与已有段首空白的段落不再叠加 */
fun paragraphPrefix(paragraph: String, indentPrefix: String): String =
    if (paragraph.isEmpty() || paragraph.first().isWhitespace()) "" else indentPrefix

/**
 * 阅读模式整章样式上下文：把用户富文本样式、自动排版与高亮合成为段落 [AnnotatedString]。
 *
 * 分页测量与页内渲染共用同一份结果，样式参与测量，切块与行高口径一致，
 * 不会出现叠加样式后页末半行被裁掉或错位。
 */
class ReaderStyle(
    private val paragraphs: List<String>,
    private val richBody: RichBody,
    private val tints: Map<Int, List<TextTint>>,
    private val baseFontSizeSp: Float,
    private val leadEnabled: Boolean,
) {
    /** 每段首字符在整章正文里的偏移，用于把整章级别样式区间映射到段内 */
    private val offsets: IntArray = IntArray(paragraphs.size).also { array ->
        var cursor = 0
        paragraphs.forEachIndexed { index, paragraph ->
            array[index] = cursor
            cursor += paragraph.length + 1
        }
    }

    private val leadSize = (baseFontSizeSp * READER_LEAD_SCALE).sp

    /** 段落首字符在整章正文中的偏移，长按编辑时用来定位光标 */
    fun offsetOf(index: Int): Int = offsets.getOrElse(index) { 0 }

    /** 段落完整显示文本（含段首缩进），分页测量与页内渲染的唯一来源 */
    fun paragraph(index: Int, indentPrefix: String): AnnotatedString {
        val raw = paragraphs.getOrElse(index) { "" }
        val text = if (raw.isEmpty()) READER_BLANK_LINE else raw
        val prefix = paragraphPrefix(raw, indentPrefix)
        val paragraphStart = offsets.getOrElse(index) { 0 }
        val paragraphEnd = paragraphStart + raw.length
        val bodyOffset = prefix.length
        return buildAnnotatedString {
            append(prefix)
            append(text)
            // 1) 用户主动设置的字符样式：加粗、斜体、下划线、删除线、颜色、字号缩放
            for (span in richBody.spans) {
                if (span.end <= paragraphStart || span.start >= paragraphEnd) continue
                val spanStart = bodyOffset + (span.start.coerceAtLeast(paragraphStart) - paragraphStart)
                val spanEnd = bodyOffset + (span.end.coerceAtMost(paragraphEnd) - paragraphStart)
                if (spanEnd > spanStart) addStyle(span.toSpanStyle(baseFontSizeSp), spanStart, spanEnd)
            }
            // 2) 高亮词库与对话高亮
            for (tint in tints[index].orEmpty()) {
                val tintStart = (bodyOffset + tint.start).coerceIn(0, length)
                val tintEnd = (bodyOffset + tint.end).coerceIn(tintStart, length)
                if (tintEnd > tintStart) addStyle(SpanStyle(color = tint.color), tintStart, tintEnd)
            }
            // 3) 句首首字放大：与写作页同一套断句规则，标点后的首个文字也算句首
            if (leadEnabled) {
                var atSentenceStart = true
                for (cursor in text.indices) {
                    if (text[cursor].isLetterOrDigit()) {
                        if (atSentenceStart) {
                            addStyle(
                                SpanStyle(fontWeight = FontWeight.SemiBold, fontSize = leadSize),
                                bodyOffset + cursor,
                                bodyOffset + cursor + 1,
                            )
                            atSentenceStart = false
                        }
                    } else {
                        atSentenceStart = true
                    }
                }
            }
            // 4) 用户设置的段落对齐
            val align = richBody.paragraphs
                .firstOrNull { it.start <= paragraphStart && it.end >= paragraphEnd }
                ?.align
            if (align != null) {
                addStyle(ParagraphStyle(textAlign = richAlignOf(align)), 0, length)
            }
        }
    }

    /** 取页内块对应的显示文本，块偏移自动加上段首缩进 */
    fun blockText(index: Int, block: ReaderBlock, indentPrefix: String): AnnotatedString {
        val styled = paragraph(index, indentPrefix)
        val raw = paragraphs.getOrElse(index) { "" }
        val prefixLength = paragraphPrefix(raw, indentPrefix).length
        val textLength = if (raw.isEmpty()) READER_BLANK_LINE.length else raw.length
        val start = (prefixLength + block.start.coerceIn(0, textLength)).coerceIn(0, styled.length)
        val end = (prefixLength + block.end.coerceIn(0, textLength)).coerceIn(start, styled.length)
        return styled.subSequence(start, end)
    }
}
