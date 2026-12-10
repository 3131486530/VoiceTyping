package com.voicetyping.app.data

import kotlinx.serialization.Serializable

/** 书籍元信息，对应 book.json 的 book 字段。 */
@Serializable
data class BookMeta(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val chapterCount: Int = 0,
    val wordCount: Int = 0,
)

/** 单章元信息，正文单独存放在 chapters/<chapterId>.txt。 */
@Serializable
data class ChapterMeta(
    val id: String,
    val bookId: String,
    val title: String,
    val order: Int,
    val wordCount: Int = 0,
    val updatedAt: Long = 0L,
)

/** book.json 的完整内容。 */
@Serializable
data class BookIndex(
    val book: BookMeta,
    val chapters: List<ChapterMeta> = emptyList(),
)

/** 统计正文有效字数：不计空白字符。 */
fun countWords(text: String): Int = text.count { !it.isWhitespace() }