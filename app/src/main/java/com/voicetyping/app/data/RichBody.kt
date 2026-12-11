package com.voicetyping.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 章节正文的富文本载体：纯文本 + 用户主动设置的字符样式 / 段落样式。
 *
 * 自动排版（段首缩进、句首首字放大、对话高亮）不写进这里，它们在渲染层实时生成，
 * 因此退格删不掉、也不会随正文一起落盘。
 */
@Serializable
data class RichSpan(
    val start: Int,
    val end: Int,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    /** 0 表示未指定颜色；否则是 ARGB */
    val colorArgb: Int = 0,
    /** 相对正文字号的倍数，1f 表示未缩放 */
    val sizeScale: Float = 1f,
)

@Serializable
data class RichParagraph(
    val start: Int,
    val end: Int,
    /** start / center / end */
    val align: String = "start",
)

@Serializable
data class RichBody(
    val text: String = "",
    val spans: List<RichSpan> = emptyList(),
    val paragraphs: List<RichParagraph> = emptyList(),
) {
    val hasStyles: Boolean get() = spans.isNotEmpty() || paragraphs.isNotEmpty()

    /**
     * 长度校验：越界、折叠、反向的区间一律丢弃。
     *
     * 落盘文件可能被外部工具改过，或正文在别的设备上被截断过，这里不做兜底的话
     * addStyle 会直接抛 IllegalArgumentException 把编辑器打崩。
     */
    fun sanitize(): RichBody {
        val limit = text.length
        val safeSpans = spans.asSequence()
            .filter { it.start >= 0 && it.end <= limit && it.start < it.end }
            .map {
                it.copy(sizeScale = it.sizeScale.coerceIn(MIN_SIZE_SCALE, MAX_SIZE_SCALE))
            }
            .distinct()
            .toList()
        val safeParagraphs = paragraphs.asSequence()
            .filter { it.start >= 0 && it.end <= limit && it.start < it.end }
            .filter { it.align in ALIGNS }
            .distinct()
            .toList()
        return RichBody(text = text, spans = safeSpans, paragraphs = safeParagraphs)
    }

    companion object {
        const val MIN_SIZE_SCALE = 0.5f
        const val MAX_SIZE_SCALE = 3f
        private val ALIGNS = setOf("start", "center", "end")
    }
}

/**
 * 章节富文本的落盘编解码。
 *
 * 落盘结构与纯文本正文分开存放（`<chapterId>.txt` + `<chapterId>.rich.json`）：
 * 阅读器、导出、字数统计、云同步都只认纯文本，不会被样式结构影响。
 * 读取时若样式文件损坏、正文对不上或区间非法，一律降级为纯文本而不是抛错。
 */
object RichBodyCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun encode(body: RichBody): String =
        json.encodeToString(RichBody.serializer(), body.sanitize())

    /** 把已落盘的样式合并到当前正文；任何不一致都降级成不带样式的纯文本。 */
    fun decode(raw: String?, text: String): RichBody {
        if (raw.isNullOrBlank()) return RichBody(text)
        val parsed = runCatching {
            json.decodeFromString(RichBody.serializer(), raw)
        }.getOrNull() ?: return RichBody(text)
        if (parsed.text != text) return RichBody(text)
        return parsed.sanitize()
    }
}