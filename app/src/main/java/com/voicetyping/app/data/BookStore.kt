package com.voicetyping.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * 纯文件书库：filesDir/library/<bookId>/
 *   book.json              书籍元信息 + 章节列表
 *   chapters/<chapterId>.txt  章节正文
 *
 * 不依赖数据库与注解处理器，写入统一走 .tmp + rename，避免半截文件。
 */
class BookStore(context: Context) {

    private val root: File = File(context.filesDir, "library")
    private val lock = Mutex()
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun bookDir(bookId: String): File = File(root, bookId)
    private fun indexFile(bookId: String): File = File(bookDir(bookId), "book.json")
    private fun chaptersDir(bookId: String): File = File(bookDir(bookId), "chapters")
    private fun chapterFile(bookId: String, chapterId: String): File = File(chaptersDir(bookId), "$chapterId.txt")

    suspend fun listBooks(): List<BookMeta> = withContext(Dispatchers.IO) {
        lock.withLock {
            root.mkdirs()
            root.listFiles().orEmpty()
                .filter { it.isDirectory }
                .mapNotNull { dir -> runCatching { readIndex(dir.name) }.getOrNull()?.book }
                .sortedByDescending { it.updatedAt }
        }
    }

    suspend fun loadIndex(bookId: String): BookIndex? = withContext(Dispatchers.IO) {
        lock.withLock { runCatching { readIndex(bookId) }.getOrNull() }
    }

    suspend fun createBook(title: String): BookIndex = withContext(Dispatchers.IO) {
        lock.withLock {
            val now = System.currentTimeMillis()
            val bookId = newId()
            chaptersDir(bookId).mkdirs()
            val chapter = ChapterMeta(
                id = newId(),
                bookId = bookId,
                title = chapterTitle(1),
                order = 0,
                wordCount = 0,
                updatedAt = now,
            )
            writeTextAtomic(chapterFile(bookId, chapter.id), "")
            val index = BookIndex(
                book = BookMeta(
                    id = bookId,
                    title = title.trim().ifBlank { "未命名作品" },
                    createdAt = now,
                    updatedAt = now,
                    chapterCount = 1,
                    wordCount = 0,
                ),
                chapters = listOf(chapter),
            )
            writeIndex(bookId, index)
            index
        }
    }

    suspend fun renameBook(bookId: String, title: String): BookIndex? = withContext(Dispatchers.IO) {
        lock.withLock {
            val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock null
            val updated = index.copy(
                book = index.book.copy(
                    title = title.trim().ifBlank { "未命名作品" },
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            writeIndex(bookId, updated)
            updated
        }
    }

    suspend fun deleteBook(bookId: String): Boolean = withContext(Dispatchers.IO) {
        lock.withLock { bookDir(bookId).deleteRecursively() }
    }

    suspend fun createChapter(bookId: String): BookIndex? = withContext(Dispatchers.IO) {
        lock.withLock {
            val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock null
            val now = System.currentTimeMillis()
            val order = (index.chapters.maxOfOrNull { it.order } ?: -1) + 1
            val chapter = ChapterMeta(
                id = newId(),
                bookId = bookId,
                title = chapterTitle(order + 1),
                order = order,
                wordCount = 0,
                updatedAt = now,
            )
            writeTextAtomic(chapterFile(bookId, chapter.id), "")
            val updated = index.copy(
                book = index.book.copy(
                    chapterCount = index.chapters.size + 1,
                    updatedAt = now,
                ),
                chapters = index.chapters + chapter,
            )
            writeIndex(bookId, updated)
            updated
        }
    }

    suspend fun renameChapter(bookId: String, chapterId: String, title: String): BookIndex? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock null
                val updated = index.copy(
                    chapters = index.chapters.map {
                        if (it.id == chapterId) {
                            it.copy(title = title.trim().ifBlank { it.title }, updatedAt = System.currentTimeMillis())
                        } else {
                            it
                        }
                    },
                    book = index.book.copy(updatedAt = System.currentTimeMillis()),
                )
                writeIndex(bookId, updated)
                updated
            }
        }

    suspend fun deleteChapter(bookId: String, chapterId: String): BookIndex? = withContext(Dispatchers.IO) {
        lock.withLock {
            val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock null
            chapterFile(bookId, chapterId).delete()
            val chapters = index.chapters.filterNot { it.id == chapterId }
            val updated = index.copy(
                book = index.book.copy(
                    chapterCount = chapters.size,
                    wordCount = chapters.sumOf { it.wordCount },
                    updatedAt = System.currentTimeMillis(),
                ),
                chapters = chapters,
            )
            writeIndex(bookId, updated)
            updated
        }
    }

    suspend fun readContent(bookId: String, chapterId: String): String = withContext(Dispatchers.IO) {
        lock.withLock {
            val file = chapterFile(bookId, chapterId)
            if (file.exists()) runCatching { file.readText() }.getOrDefault("") else ""
        }
    }

    /** 保存正文并回写字数统计，返回最新章节列表。 */
    suspend fun saveContent(bookId: String, chapterId: String, text: String): List<ChapterMeta>? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock null
                val now = System.currentTimeMillis()
                writeTextAtomic(chapterFile(bookId, chapterId), text)
                val words = countWords(text)
                val chapters = index.chapters.map {
                    if (it.id == chapterId) it.copy(wordCount = words, updatedAt = now) else it
                }
                writeIndex(
                    bookId,
                    index.copy(
                        book = index.book.copy(
                            chapterCount = chapters.size,
                            wordCount = chapters.sumOf { it.wordCount },
                            updatedAt = now,
                        ),
                        chapters = chapters,
                    ),
                )
                chapters
            }
        }

    private fun readIndex(bookId: String): BookIndex {
        val file = indexFile(bookId)
        require(file.exists()) { "book.json missing: $bookId" }
        return json.decodeFromString(BookIndex.serializer(), file.readText())
    }

    private fun writeIndex(bookId: String, index: BookIndex) {
        writeTextAtomic(indexFile(bookId), json.encodeToString(BookIndex.serializer(), index))
    }

    private fun writeTextAtomic(target: File, text: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(text)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            target.writeText(text)
            tmp.delete()
        }
    }

    private fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(12)
}

private const val CN_DIGITS = "零一二三四五六七八九"

private fun chapterTitle(number: Int): String = "第${cnNumber(number)}章"

private fun cnNumber(value: Int): String {
    if (value <= 0) return CN_DIGITS[0].toString()
    if (value < 10) return CN_DIGITS[value].toString()
    if (value < 100) {
        val tens = value / 10
        val ones = value % 10
        val head = if (tens == 1) "十" else CN_DIGITS[tens].toString() + "十"
        return if (ones == 0) head else head + CN_DIGITS[ones].toString()
    }
    return value.toString()
}