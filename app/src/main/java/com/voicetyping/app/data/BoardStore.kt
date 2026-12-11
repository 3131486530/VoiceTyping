package com.voicetyping.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 白板文档存储。
 *
 * 路径：filesDir/library/<bookId>/boards/<docId>.qwboard
 * 写入走 .tmp 再改名，避免半截文件；读取时损坏文件直接跳过，不影响列表。
 */
class BoardStore(context: Context) {

    private val root = File(context.filesDir, "library")
    private val lock = Mutex()
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun dirOf(bookId: String): File = File(File(root, bookId), "boards")

    private fun fileOf(bookId: String, docId: String): File =
        File(dirOf(bookId), "$docId.$SUFFIX")

    suspend fun list(bookId: String): List<BoardSummary> = withContext(Dispatchers.IO) {
        lock.withLock {
            val dir = dirOf(bookId)
            if (!dir.isDirectory) return@withLock emptyList()
            dir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".$SUFFIX") }
                ?.mapNotNull { file ->
                    runCatching { json.decodeFromString(BoardDocument.serializer(), file.readText()) }
                        .getOrNull()
                        ?.let {
                            BoardSummary(
                                id = it.id,
                                title = it.title.ifBlank { "未命名白板" },
                                nodeCount = it.nodes.size,
                                updatedAt = it.updatedAt,
                            )
                        }
                }
                ?.sortedByDescending { it.updatedAt }
                ?: emptyList()
        }
    }

    suspend fun load(bookId: String, docId: String): BoardDocument? = withContext(Dispatchers.IO) {
        lock.withLock {
            val file = fileOf(bookId, docId)
            if (!file.isFile) return@withLock null
            runCatching { json.decodeFromString(BoardDocument.serializer(), file.readText()) }
                .getOrNull()
        }
    }

    suspend fun save(bookId: String, doc: BoardDocument): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val target = fileOf(bookId, doc.id)
            val text = json.encodeToString(
                BoardDocument.serializer(),
                doc.copy(updatedAt = System.currentTimeMillis()),
            )
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(text)
            if (target.exists() && !target.delete()) {
                tmp.delete()
                return@withLock false
            }
            tmp.renameTo(target)
        }
    }

    suspend fun delete(bookId: String, docId: String): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val file = fileOf(bookId, docId)
            File(file.parentFile, "${file.name}.tmp").delete()
            !file.exists() || file.delete()
        }
    }

    companion object {
        private const val SUFFIX = "qwboard"
    }
}