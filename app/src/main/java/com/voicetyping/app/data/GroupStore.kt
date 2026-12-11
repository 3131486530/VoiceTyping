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
 * 书架分组：filesDir/library/groups.json。
 * 书籍与分组的关联记在 book.json 的 book.groupId 上，删组只清关联，不动作品正文。
 * 写入同样走 .tmp + rename，避免半截文件。
 */
class GroupStore(context: Context) {

    private val file = File(File(context.filesDir, "library"), "groups.json")
    private val lock = Mutex()
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun list(): List<BookGroup> = withContext(Dispatchers.IO) {
        lock.withLock { read() }
    }

    /** 新建分组；名称为空或与现有分组重名时返回 null。 */
    suspend fun create(name: String): BookGroup? = withContext(Dispatchers.IO) {
        lock.withLock {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return@withLock null
            val current = read()
            if (current.any { it.name == trimmed }) return@withLock null
            val group = BookGroup(
                id = newId(),
                name = trimmed,
                createdAt = System.currentTimeMillis(),
            )
            write(current + group)
            group
        }
    }

    suspend fun rename(groupId: String, name: String): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return@withLock false
            val current = read()
            if (current.none { it.id == groupId }) return@withLock false
            if (current.any { it.id != groupId && it.name == trimmed }) return@withLock false
            write(current.map { if (it.id == groupId) it.copy(name = trimmed) else it })
            true
        }
    }

    suspend fun remove(groupId: String): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val current = read()
            if (current.none { it.id == groupId }) return@withLock false
            write(current.filterNot { it.id == groupId })
            true
        }
    }

    private fun read(): List<BookGroup> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(GroupIndex.serializer(), file.readText()).groups
        }.getOrElse { emptyList() }.sortedBy { it.createdAt }
    }

    private fun write(groups: List<BookGroup>) {
        file.parentFile?.mkdirs()
        val text = json.encodeToString(GroupIndex.serializer(), GroupIndex(groups))
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(text)
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            file.writeText(text)
            tmp.delete()
        }
    }

    private fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(8)
}
