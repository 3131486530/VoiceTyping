package com.voicetyping.app.data

import kotlinx.serialization.Serializable

/** 书籍元信息，对应 book.json 的 book 字段。deletedAt 非空表示已在回收站。 */
@Serializable
data class BookMeta(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val chapterCount: Int = 0,
    val wordCount: Int = 0,
    val deletedAt: Long? = null,
    /** 所属分组 id；null 表示未分组。 */
    val groupId: String? = null,
    /** 封面文件名（位于本书目录下，含扩展名，如 cover.gif）；null 表示未设置封面。 */
    val coverFile: String? = null,
)

/** 书架分组。书籍通过 BookMeta.groupId 关联，删组不动作品数据。 */
@Serializable
data class BookGroup(
    val id: String,
    val name: String,
    val createdAt: Long = 0L,
)

/** groups.json 的内容。 */
@Serializable
data class GroupIndex(
    val groups: List<BookGroup> = emptyList(),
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
    val deletedAt: Long? = null,
)

/** book.json 的完整内容。 */
@Serializable
data class BookIndex(
    val book: BookMeta,
    val chapters: List<ChapterMeta> = emptyList(),
)

/** 回收站里的章节条目，附带所属作品名便于展示。 */
data class TrashChapter(
    val bookId: String,
    val bookTitle: String,
    val chapter: ChapterMeta,
)

/** 回收站快照。 */
data class TrashData(
    val books: List<BookMeta> = emptyList(),
    val chapters: List<TrashChapter> = emptyList(),
) {
    val isEmpty: Boolean get() = books.isEmpty() && chapters.isEmpty()

    val count: Int get() = books.size + chapters.size
}

/** 导入时的一章：标题与正文，只在内存中流转，不落 JSON。 */
data class ImportedChapter(
    val title: String,
    val content: String,
)

/** 统计正文有效字数：不计空白字符。 */
fun countWords(text: String): Int = text.count { !it.isWhitespace() }