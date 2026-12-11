package com.voicetyping.app.data.sync

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream

data class RestoreReport(
    val restored: Int,
    val failures: List<String>,
    val safetySnapshot: String?,
) {
    val summary: String
        get() = if (failures.isEmpty()) {
            "已恢复 $restored 个文件"
        } else {
            "已恢复 $restored 个文件，${failures.size} 个失败"
        }
}

/** 从整库快照恢复本地书库：先给当前状态留一份安全快照，逐文件原子替换，不删除快照外的文件。 */
class RestoreEngine(context: Context) {

    private val appContext = context.applicationContext
    private val libraryDir = File(appContext.filesDir, SnapshotStore.LIBRARY_DIR)
    private val syncDir = File(appContext.filesDir, SnapshotStore.SYNC_DIR)
    private val snapshotDir = File(syncDir, SnapshotStore.SNAPSHOT_DIR)
    private val store = SnapshotStore(appContext)

    suspend fun restore(info: SnapshotInfo): RestoreReport = withContext(Dispatchers.IO) {
        val source = File(snapshotDir, info.name)
        if (!source.isFile) {
            return@withContext RestoreReport(0, listOf("快照文件不存在"), null)
        }
        val safety = store.create(SnapshotReason.BEFORE_RESTORE)
        if (!libraryDir.isDirectory) libraryDir.mkdirs()
        var restored = 0
        val failures = mutableListOf<String>()
        runCatching {
            ZipInputStream(source.inputStream().buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name != SnapshotStore.MANIFEST_NAME) {
                        if (restoreOne(entry.name, zip, failures)) restored++
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }.onFailure { failures.add("读取快照失败：${it.message ?: it.javaClass.simpleName}") }
        // 回滚后本地基线与远端已不可信，清空交给下次预览重新做三方比对，避免误判覆盖。
        runCatching { File(syncDir, SnapshotStore.BASELINE_FILE).delete() }
        store.cleanLeftovers()
        RestoreReport(restored, failures, safety?.name)
    }

    private fun restoreOne(entryName: String, zip: ZipInputStream, failures: MutableList<String>): Boolean {
        if (!isSafe(entryName)) {
            failures.add("$entryName：路径异常，已跳过")
            return false
        }
        val target = File(libraryDir, entryName)
        return runCatching {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, target.name + ".part")
            tmp.outputStream().buffered().use { output -> zip.copyTo(output) }
            if (!tmp.renameTo(target)) {
                tmp.delete()
                throw IOException("无法写入目标文件")
            }
        }.onFailure { failures.add("$entryName：${it.message ?: "写入失败"}") }.isSuccess
    }

    private fun isSafe(entryName: String): Boolean {
        if (entryName.isBlank()) return false
        if (entryName.startsWith("/")) return false
        if (entryName.contains("..")) return false
        if (entryName.contains('\\')) return false
        val base = libraryDir.canonicalPath + File.separator
        return File(libraryDir, entryName).canonicalPath.startsWith(base)
    }
}