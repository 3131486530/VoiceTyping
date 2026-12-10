package com.voicetyping.app.feature.writer

/** 段落整理规则：断行方式与排版方式，对应旧项目段落整理卡片上的各个开关。 */
data class ParagraphFormatOptions(
    /** 是否在句末标点后换行 */
    val breakEnabled: Boolean,
    /** 句末标点集合，每个字符视为一种标点 */
    val breakMarks: String,
    /** 是否忽略原有换行、把整篇当作一段重新断句 */
    val reflow: Boolean,
    /** 是否用两个全角空格实现首行缩进 */
    val useCharIndent: Boolean,
    /** 段落之间是否插入空行 */
    val blankLineBetween: Boolean,
) {
    companion object {
        fun fromSettings(store: com.voicetyping.app.data.SettingsStore) = ParagraphFormatOptions(
            breakEnabled = store.paragraphBreakEnabled,
            breakMarks = store.paragraphBreakMarks,
            reflow = store.paragraphReflowEnabled,
            useCharIndent = store.paragraphCharIndent,
            blankLineBetween = store.paragraphBlankLine,
        )
    }
}

/** 整理结果：新正文与整理前光标在新正文中的位置。 */
data class ParagraphFormatOutput(val text: String, val cursorOffset: Int)

/**
 * 段落整理：按句末标点断句、统一首行缩进与段落间空行。
 *
 * 规则与旧项目 `paragraph_formatter.dart` 一致：行首空白不进入正文、
 * 连续断行标点与紧随的收尾符号留在同一行、整理后光标停在原处。
 */
object ParagraphFormatter {

    val BREAK_MARK_OPTIONS = listOf("。", "！", "？", "…", "；", "”", "）", "】", "》", "」", "』")

    private const val BREAK_CLOSERS = "”’」』）】》"
    private const val INDENT = "\u3000\u3000"

    fun formatText(text: String, options: ParagraphFormatOptions): String =
        format(text, options, -1).text

    fun format(
        text: String,
        options: ParagraphFormatOptions,
        cursorOffset: Int = -1,
    ): ParagraphFormatOutput {
        val lines = breakIntoLines(text, options)
        val buffer = StringBuilder()
        val sourceOfChar = ArrayList<Int>()

        fun write(chunk: String, sourceOffset: Int) {
            buffer.append(chunk)
            repeat(chunk.length) { sourceOfChar.add(sourceOffset) }
        }

        lines.forEachIndexed { index, line ->
            if (index > 0) {
                write(if (options.blankLineBetween) "\n\n" else "\n", line.start)
            }
            if (options.useCharIndent) write(INDENT, line.start)
            line.text.forEachIndexed { i, char -> write(char.toString(), line.sources[i]) }
        }

        val formatted = buffer.toString()
        if (cursorOffset < 0) return ParagraphFormatOutput(formatted, formatted.length)

        val target = cursorOffset.coerceIn(0, text.length)
        var caret = 0
        for (i in sourceOfChar.indices) {
            if (sourceOfChar[i] > target) break
            caret = i + 1
        }
        return ParagraphFormatOutput(formatted, caret)
    }

    private class Line(val text: String, val sources: List<Int>, val start: Int)

    private fun breakIntoLines(text: String, options: ParagraphFormatOptions): List<Line> {
        val lines = ArrayList<Line>()
        val current = StringBuilder()
        val currentSources = ArrayList<Int>()
        var lineStart = 0
        var blank = true

        fun flush(nextStart: Int) {
            if (!blank) {
                lines.add(Line(current.toString(), currentSources.toList(), lineStart))
            }
            current.setLength(0)
            currentSources.clear()
            blank = true
            lineStart = nextStart
        }

        val breaking = options.breakEnabled && options.breakMarks.isNotEmpty()
        var index = 0
        while (index < text.length) {
            val char = text[index]

            if (char == '\n') {
                index++
                // 整篇重排时原有换行不作为分界，直接丢弃
                if (options.reflow) continue
                flush(index)
                continue
            }

            // 行首空白（含全角空格）不写入正文
            if (blank && isBlankSpace(char)) {
                index++
                lineStart = index
                continue
            }

            current.append(char)
            currentSources.add(index)
            if (!isBlankSpace(char)) blank = false
            index++

            if (!breaking || !options.breakMarks.contains(char)) continue

            // 吸收连续的断行标点（如「……」「？！」）
            while (index < text.length &&
                text[index] != '\n' &&
                options.breakMarks.contains(text[index])
            ) {
                current.append(text[index])
                currentSources.add(index)
                index++
            }
            // 吸收紧随其后的收尾符号，避免出现以引号开头的孤立行
            while (index < text.length && BREAK_CLOSERS.contains(text[index])) {
                current.append(text[index])
                currentSources.add(index)
                index++
            }
            flush(index)
        }

        flush(index)
        return lines
    }

    private fun isBlankSpace(char: Char): Boolean = char == '\u3000' || char.isWhitespace()
}