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
 *   book.json                  书籍元信息 + 章节列表
 *   chapters/<chapterId>.txt   章节正文
 *
 * 删除一律软删除（写 deletedAt），回收站里可恢复或彻底删除；
 * 所有写入走 .tmp + rename，避免半截文件。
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
            readAllIndexes()
                .filter { it.book.deletedAt == null }
                .map { normalize(it) }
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

    /**
     * 一次性导入整本小说：章节按传入顺序落盘，只写一次 book.json。
     * 传入空列表时退化为一部只有一章的空作品。
     */
    suspend fun importBook(title: String, chapters: List<ImportedChapter>): BookIndex =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val now = System.currentTimeMillis()
                val bookId = newId()
                chaptersDir(bookId).mkdirs()
                val source = chapters.ifEmpty { listOf(ImportedChapter(title = "", content = "")) }
                val metas = source.mapIndexed { position, chapter ->
                    val chapterId = newId()
                    writeTextAtomic(chapterFile(bookId, chapterId), chapter.content)
                    ChapterMeta(
                        id = chapterId,
                        bookId = bookId,
                        title = chapter.title.trim().ifBlank { chapterTitle(position + 1) },
                        order = position,
                        wordCount = countWords(chapter.content),
                        updatedAt = now,
                    )
                }
                val index = BookIndex(
                    book = BookMeta(
                        id = bookId,
                        title = title.trim().ifBlank { "未命名作品" },
                        createdAt = now,
                        updatedAt = now,
                        chapterCount = metas.size,
                        wordCount = metas.sumOf { it.wordCount },
                    ),
                    chapters = metas,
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

    /** 移入回收站。 */
    /**
     * 保存封面：原始字节落成书目录下的 cover.<ext>，再回写 book.json 的 coverFile。
     *
     * 旧封面（可能是另一种格式）在同一把锁内先删后写，书目录里不会残留多份封面；
     * 写盘仍走 .tmp + rename，避免中途被杀留下半张图。
     */
    suspend fun saveCover(bookId: String, bytes: ByteArray, extension: String): Boolean =
        withContext(Dispatchers.IO) {
            lock.withLock {
                if (bytes.isEmpty()) return@withLock false
                val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock false
                val dir = bookDir(bookId)
                if (!dir.isDirectory && !dir.mkdirs()) return@withLock false
                index.book.coverFile?.let { old -> File(dir, old).takeIf { it.isFile }?.delete() }
                val name = "cover.${sanitizeExtension(extension)}"
                val target = File(dir, name)
                val tmp = File(dir, "$name.tmp")
                val ok = runCatching {
                    tmp.outputStream().use { it.write(bytes) }
                    target.delete()
                    tmp.renameTo(target)
                }.getOrDefault(false)
                if (!ok) return@withLock false
                writeIndex(
                    bookId,
                    index.copy(
                        book = index.book.copy(
                            coverFile = name,
                            updatedAt = System.currentTimeMillis(),
                        ),
                    ),
                )
                true
            }
        }

    /** 移除封面：删掉文件并清空 book.json 里的记录。 */
    suspend fun clearCover(bookId: String): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock false
            index.book.coverFile?.let { old -> File(bookDir(bookId), old).takeIf { it.isFile }?.delete() }
            writeIndex(
                bookId,
                index.copy(
                    book = index.book.copy(
                        coverFile = null,
                        updatedAt = System.currentTimeMillis(),
                    ),
                ),
            )
            true
        }
    }

    /** 封面绝对路径；没有封面文件时返回 null，界面据此回退到默认卡片样式。 */
    fun coverPath(bookId: String, coverFile: String?): String? {
        val name = coverFile ?: return null
        val file = File(bookDir(bookId), name)
        return if (file.isFile) file.absolutePath else null
    }

    /** 扩展名只保留字母数字，避免把外部传入的字符串拼成异常文件名。 */
    private fun sanitizeExtension(raw: String): String {
        val cleaned = raw.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }
        return cleaned.ifEmpty { "img" }
    }

    /** 把作品移动到指定分组；groupId 为 null 表示移回未分组。 */
    suspend fun setGroup(bookId: String, groupId: String?): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock false
            writeIndex(bookId, normalizeIndex(index.copy(book = index.book.copy(groupId = groupId))))
            true
        }
    }

    /** 分组被删除时把组内作品统一移回未分组，返回受影响作品数。 */
    suspend fun clearGroup(groupId: String): Int = withContext(Dispatchers.IO) {
        lock.withLock {
            var moved = 0
            readAllIndexes().forEach { index ->
                if (index.book.groupId == groupId) {
                    writeIndex(
                        index.book.id,
                        normalizeIndex(index.copy(book = index.book.copy(groupId = null))),
                    )
                    moved++
                }
            }
            moved
        }
    }

    suspend fun trashBook(bookId: String): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock false
            val now = System.currentTimeMillis()
            writeIndex(bookId, index.copy(book = index.book.copy(deletedAt = now, updatedAt = now)))
            true
        }
    }

    suspend fun restoreBook(bookId: String): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock false
            val now = System.currentTimeMillis()
            writeIndex(bookId, index.copy(book = index.book.copy(deletedAt = null, updatedAt = now)))
            true
        }
    }

    /** 彻底删除作品及其全部章节文件。 */
    suspend fun purgeBook(bookId: String): Boolean = withContext(Dispatchers.IO) {
        lock.withLock { bookDir(bookId).deleteRecursively() }
    }

    suspend fun createChapter(bookId: String): BookIndex? = withContext(Dispatchers.IO) {
        lock.withLock {
            val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock null
            val now = System.currentTimeMillis()
            val alive = index.chapters.filter { it.deletedAt == null }
            val order = (alive.maxOfOrNull { it.order } ?: -1) + 1
            val chapter = ChapterMeta(
                id = newId(),
                bookId = bookId,
                title = chapterTitle(alive.size + 1),
                order = order,
                wordCount = 0,
                updatedAt = now,
            )
            writeTextAtomic(chapterFile(bookId, chapter.id), "")
            val updated = index.copy(
                book = index.book.copy(updatedAt = now),
                chapters = index.chapters + chapter,
            )
            writeIndex(bookId, normalizeIndex(updated))
            updated.copy(book = normalize(updated))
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

    /** 章节上移 / 下移一档，delta 只接受 -1 或 +1。 */
    suspend fun moveChapter(bookId: String, chapterId: String, delta: Int): BookIndex? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock null
                val alive = index.chapters.filter { it.deletedAt == null }.sortedBy { it.order }
                val from = alive.indexOfFirst { it.id == chapterId }
                val to = from + delta
                if (from < 0 || to !in alive.indices) return@withLock index
                val swapped = alive.toMutableList()
                val moved = swapped[from]
                swapped[from] = swapped[to]
                swapped[to] = moved
                val orderMap = swapped.mapIndexed { position, chapter -> chapter.id to position }.toMap()
                val updated = index.copy(
                    chapters = index.chapters.map { chapter ->
                        val newOrder = orderMap[chapter.id]
                        if (newOrder != null) chapter.copy(order = newOrder) else chapter
                    },
                    book = index.book.copy(updatedAt = System.currentTimeMillis()),
                )
                writeIndex(bookId, updated)
                updated
            }
        }

    /** 拖拽排序：把章节移动到 targetIndex（0 基，按现存章节顺序），其余章节顺序顺延。 */
    suspend fun moveChapterTo(bookId: String, chapterId: String, targetIndex: Int): BookIndex? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock null
                val alive = index.chapters.filter { it.deletedAt == null }.sortedBy { it.order }
                val from = alive.indexOfFirst { it.id == chapterId }
                if (from < 0) return@withLock index
                val to = targetIndex.coerceIn(0, alive.lastIndex)
                if (to == from) return@withLock index
                val reordered = alive.toMutableList()
                val moved = reordered.removeAt(from)
                reordered.add(to, moved)
                val orderMap = reordered.mapIndexed { position, chapter -> chapter.id to position }.toMap()
                val updated = index.copy(
                    chapters = index.chapters.map { chapter ->
                        val newOrder = orderMap[chapter.id]
                        if (newOrder != null) chapter.copy(order = newOrder) else chapter
                    },
                    book = index.book.copy(updatedAt = System.currentTimeMillis()),
                )
                writeIndex(bookId, updated)
                updated
            }
        }

    /** 章节移入回收站，正文文件保留以便恢复。 */
    suspend fun trashChapter(bookId: String, chapterId: String): BookIndex? = withContext(Dispatchers.IO) {
        lock.withLock {
            val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock null
            val now = System.currentTimeMillis()
            val updated = index.copy(
                chapters = index.chapters.map {
                    if (it.id == chapterId) it.copy(deletedAt = now) else it
                },
                book = index.book.copy(updatedAt = now),
            )
            writeIndex(bookId, normalizeIndex(updated))
            updated.copy(book = normalize(updated))
        }
    }

    suspend fun restoreChapter(bookId: String, chapterId: String): BookIndex? = withContext(Dispatchers.IO) {
        lock.withLock {
            val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock null
            val now = System.currentTimeMillis()
            val maxOrder = index.chapters.filter { it.deletedAt == null }.maxOfOrNull { it.order } ?: -1
            val updated = index.copy(
                chapters = index.chapters.map {
                    if (it.id == chapterId) it.copy(deletedAt = null, order = maxOrder + 1, updatedAt = now) else it
                },
                book = index.book.copy(updatedAt = now),
            )
            writeIndex(bookId, normalizeIndex(updated))
            updated.copy(book = normalize(updated))
        }
    }

    suspend fun purgeChapter(bookId: String, chapterId: String): BookIndex? = withContext(Dispatchers.IO) {
        lock.withLock {
            val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock null
            chapterFile(bookId, chapterId).delete()
            richFile(bookId, chapterId).delete()
            val updated = index.copy(
                chapters = index.chapters.filterNot { it.id == chapterId },
                book = index.book.copy(updatedAt = System.currentTimeMillis()),
            )
            writeIndex(bookId, normalizeIndex(updated))
            updated.copy(book = normalize(updated))
        }
    }

    suspend fun listTrash(): TrashData = withContext(Dispatchers.IO) {
        lock.withLock {
            val indexes = readAllIndexes()
            val books = indexes.mapNotNull { it.book }
                .filter { it.deletedAt != null }
                .sortedByDescending { it.deletedAt }
            val chapters = indexes.flatMap { index ->
                index.chapters
                    .filter { it.deletedAt != null }
                    .map { TrashChapter(index.book.id, index.book.title, it) }
            }.sortedByDescending { it.chapter.deletedAt }
            TrashData(books = books, chapters = chapters)
        }
    }

    /** 清空回收站：彻底删除所有已软删的作品与章节。 */
    suspend fun purgeAllTrash(): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            var ok = true
            readAllIndexes().forEach { index ->
                index.chapters.filter { it.deletedAt != null }.forEach { chapter ->
                    if (!chapterFile(index.book.id, chapter.id).delete()) ok = false
                    richFile(index.book.id, chapter.id).delete()
                }
                val kept = index.chapters.filter { it.deletedAt == null }
                if (index.book.deletedAt != null) {
                    bookDir(index.book.id).deleteRecursively()
                } else if (kept.size != index.chapters.size) {
                    writeIndex(index.book.id, normalizeIndex(index.copy(chapters = kept)))
                }
            }
            ok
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
                writeIndex(bookId, normalizeIndex(index.copy(chapters = chapters)))
                chapters
            }
        }

    private fun richFile(bookId: String, chapterId: String): File =
        File(chapterFile(bookId, chapterId).parentFile, "$chapterId.rich.json")

    /**
     * 读取章节正文与用户样式。
     *
     * 正文以 `.txt` 为唯一真源，样式放在同名 `.rich.json`；两边正文对不上、
     * 样式文件损坏或区间越界时自动降级成纯文本，绝不让编辑器因为样式数据崩掉。
     */
    suspend fun readRichBody(bookId: String, chapterId: String): RichBody = withContext(Dispatchers.IO) {
        lock.withLock {
            val textFile = chapterFile(bookId, chapterId)
            val text = if (textFile.exists()) runCatching { textFile.readText() }.getOrDefault("") else ""
            val raw = richFile(bookId, chapterId).takeIf { it.exists() }
                ?.let { runCatching { it.readText() }.getOrNull() }
            RichBodyCodec.decode(raw, text)
        }
    }

    /** 保存正文与样式并回写字数统计，返回最新章节列表。 */
    suspend fun saveRichBody(bookId: String, chapterId: String, body: RichBody): List<ChapterMeta>? =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val index = runCatching { readIndex(bookId) }.getOrNull() ?: return@withLock null
                val now = System.currentTimeMillis()
                writeTextAtomic(chapterFile(bookId, chapterId), body.text)
                val styleFile = richFile(bookId, chapterId)
                if (body.hasStyles) {
                    writeTextAtomic(styleFile, RichBodyCodec.encode(body))
                } else if (styleFile.exists()) {
                    styleFile.delete()
                }
                val words = countWords(body.text)
                val chapters = index.chapters.map {
                    if (it.id == chapterId) it.copy(wordCount = words, updatedAt = now) else it
                }
                writeIndex(bookId, normalizeIndex(index.copy(chapters = chapters)))
                chapters
            }
        }

    private fun readAllIndexes(): List<BookIndex> {
        root.mkdirs()
        return root.listFiles().orEmpty()
            .filter { it.isDirectory }
            .mapNotNull { dir -> runCatching { readIndex(dir.name) }.getOrNull() }
    }

    private fun readIndex(bookId: String): BookIndex {
        val file = indexFile(bookId)
        require(file.exists()) { "book.json missing: $bookId" }
        return json.decodeFromString(BookIndex.serializer(), file.readText())
    }

    /** 仅按存活章节重算统计后的展示信息。 */
    private fun normalize(index: BookIndex): BookMeta {
        val alive = index.chapters.filter { it.deletedAt == null }
        return index.book.copy(
            chapterCount = alive.size,
            wordCount = alive.sumOf { it.wordCount },
        )
    }

    /** 持久化前把书籍统计同步到存活章节。 */
    private fun normalizeIndex(index: BookIndex): BookIndex = index.copy(book = normalize(index))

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