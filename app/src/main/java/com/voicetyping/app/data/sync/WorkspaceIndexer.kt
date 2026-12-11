package com.voicetyping.app.data.sync

import android.content.Context
import java.io.File

/**
 * 本地书库索引：把 filesDir/library 下的全部正文、大纲、白板文件映射成逻辑键。
 *
 * 逻辑键即相对书库根目录的路径（'/' 分隔），远端保持同样结构，
 * 因此同步过程不依赖任何中心化索引文件，单文件即可独立上传下载。
 */
class WorkspaceIndexer(context: Context) {

    private val root: File = File(context.filesDir, LIBRARY_DIR)

    fun scan(): List<LocalSyncFile> {
        if (!root.isDirectory) return emptyList()
        val result = mutableListOf<LocalSyncFile>()
        root.walkTopDown()
            .onEnter { it.name != SYNC_DIR }
            .filter { it.isFile && shouldInclude(it) }
            .forEach { file ->
                val key = file.relativeTo(root).path.replace(File.separatorChar, '/')
                result.add(LocalSyncFile(key = key, size = file.length(), modified = file.lastModified()))
            }
        return result.sortedBy { it.key }
    }

    fun fileOf(key: String): File = File(root, key)

    /** 清理上次同步中断留下的 .part 半成品。 */
    fun cleanTempFiles(): Int {
        if (!root.isDirectory) return 0
        var removed = 0
        root.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".part") }
            .forEach { if (it.delete()) removed++ }
        return removed
    }

    /** 判断 key 是否落在书库内，避免远端返回异常路径时写到目录外。 */
    fun isSafeKey(key: String): Boolean {
        if (key.isBlank() || key.startsWith("/") || key.contains("..")) return false
        if (key.contains('\\')) return false
        return true
    }

    private fun shouldInclude(file: File): Boolean {
        val name = file.name
        if (name.startsWith(".")) return false
        if (name.endsWith(".part") || name.endsWith(".tmp")) return false
        if (name == "baseline.json") return false
        return true
    }

    companion object {
        private const val LIBRARY_DIR = "library"
        private const val SYNC_DIR = "sync"
    }
}