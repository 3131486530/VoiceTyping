package com.voicetyping.app.feature.importer

import com.voicetyping.app.data.ImportedChapter
import com.voicetyping.app.data.countWords
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** 解码 + 分章后的结果，供导入页预览。 */
data class ParsedNovel(
    val chapters: List<ImportedChapter>,
    val charsetName: String,
    val splitByHeading: Boolean,
    val totalWords: Int,
) {
    val chapterCount: Int get() = chapters.size
}

/**
 * 纯文本小说解析：
 * 1. 按 BOM / UTF-8 严格校验 / GB18030 兜底解码，避免中文小说乱码；
 * 2. 按「第X章」「序章」「番外」等标题行切分章节；
 * 3. 识别不到章节标题时，整本作为一章导入。
 */
object TxtNovelParser {

    /** 单本上限，防止超大文件把内存打满。 */
    const val MAX_FILE_BYTES: Long = 64L * 1024 * 1024

    /** 分章上限，超出部分并入最后一章。 */
    private const val MAX_CHAPTERS = 4000

    private const val MAX_HEADING_LENGTH = 40

    private val headingPatterns = listOf(
        Regex("^第[0-9０-９零〇一二三四五六七八九十百千万两]{1,12}[章回节卷集篇幕]"),
        Regex("^卷[0-9０-９零〇一二三四五六七八九十百千两]{1,6}"),
        Regex("^(序章|序言|序幕|楔子|引子|前言|后记|尾声|终章|结局|番外)"),
        Regex("^(Chapter|CHAPTER)\\s*[0-9]{1,4}"),
    )

    private val headingTailBlocked = charArrayOf('。', '，', '、', '；', '”', '』', '）', ')')

    private val blankLine = Regex("\n{3,}")

    /** 严格解码结果，失败返回 null。 */
    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? = try {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(java.nio.ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }

    /** 返回正文与所用编码名。 */
    fun decode(bytes: ByteArray): Pair<String, String> {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            val body = bytes.copyOfRange(3, bytes.size)
            return (decodeStrict(body, Charsets.UTF_8) ?: String(body, Charsets.UTF_8)) to "UTF-8 BOM"
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            val body = bytes.copyOfRange(2, bytes.size)
            return String(body, Charsets.UTF_16LE) to "UTF-16LE"
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            val body = bytes.copyOfRange(2, bytes.size)
            return String(body, Charsets.UTF_16BE) to "UTF-16BE"
        }
        decodeStrict(bytes, Charsets.UTF_8)?.let { return it to "UTF-8" }
        val gb18030 = Charset.forName("GB18030")
        decodeStrict(bytes, gb18030)?.let { return it to "GB18030" }
        return String(bytes, Charsets.UTF_8) to "UTF-8"
    }

    fun isHeading(line: String): Boolean {
        val text = line.trim()
        if (text.length !in 1..MAX_HEADING_LENGTH) return false
        if (text.last() in headingTailBlocked) return false
        if (text.contains('。')) return false
        return headingPatterns.any { it.containsMatchIn(text) }
    }

    fun parse(text: String, fallbackTitle: String): ParsedNovel {
        val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
        val lines = normalized.split('\n')
        val headings = lines.indices.filter { isHeading(lines[it]) }

        if (headings.size < 2) {
            val content = blankLine.replace(normalized.trim(), "\n\n")
            val single = listOf(ImportedChapter(title = fallbackTitle.trim(), content = content))
            return ParsedNovel(
                chapters = single,
                charsetName = "",
                splitByHeading = false,
                totalWords = countWords(content),
            )
        }

        val chapters = ArrayList<ImportedChapter>(minOf(headings.size + 1, MAX_CHAPTERS))
        val preface = lines.subList(0, headings.first()).joinToString("\n").trim()
        if (countWords(preface) >= 20) {
            chapters += ImportedChapter(title = "序章", content = blankLine.replace(preface, "\n\n"))
        }
        headings.forEachIndexed { index, start ->
            if (chapters.size >= MAX_CHAPTERS) return@forEachIndexed
            val end = if (index + 1 < headings.size) headings[index + 1] else lines.size
            val title = lines[start].trim().take(MAX_HEADING_LENGTH)
            val body = lines.subList(start + 1, end).joinToString("\n").trim()
            chapters += ImportedChapter(title = title, content = blankLine.replace(body, "\n\n"))
        }
        return ParsedNovel(
            chapters = chapters,
            charsetName = "",
            splitByHeading = true,
            totalWords = chapters.sumOf { countWords(it.content) },
        )
    }
}