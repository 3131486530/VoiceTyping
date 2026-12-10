package com.voicetyping.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 一条章节历史备份记录 */
data class BackupRecord(
    val filePath: String,
    val dateTime: Long,
    val fileSize: Long,
) {
    val formattedTime: String
        get() = formatDate(dateTime, "yyyy-MM-dd HH:mm:ss")

    val formattedSize: String
        get() = when {
            fileSize < 1024L -> "$fileSize B"
            fileSize < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", fileSize / 1024.0)
            else -> String.format(Locale.US, "%.1f MB", fileSize / (1024.0 * 1024.0))
        }

    private fun formatDate(time: Long, pattern: String): String =
        SimpleDateFormat(pattern, Locale.CHINA).format(Date(time))
}

/**
 * 章节历史版本存储：filesDir/backups/<bookId>/<chapterId>/<yyyyMMdd_HHmmss>.txt
 *
 * 章节目录用 chapterId 而不是标题：章节重命名后历史版本仍然跟着章节走，
 * 不需要像标题式目录那样做目录迁移。
 */
class BackupStore(context: Context) {
    private val root = File(context.filesDir, "backups")
    private val prefs = context.getSharedPreferences("writer_settings", Context.MODE_PRIVATE)

    /** 自动备份总开关 */
    var autoBackupEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_BACKUP_ENABLED, DEFAULT_AUTO_BACKUP_ENABLED)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_BACKUP_ENABLED, value).apply()
        }

    /** 自动备份间隔（分钟） */
    var backupIntervalMinutes: Int
        get() = prefs.getInt(KEY_BACKUP_INTERVAL_MINUTES, DEFAULT_BACKUP_INTERVAL_MINUTES)
            .coerceIn(MIN_BACKUP_INTERVAL_MINUTES, MAX_BACKUP_INTERVAL_MINUTES)
        set(value) {
            val coerced = value.coerceIn(MIN_BACKUP_INTERVAL_MINUTES, MAX_BACKUP_INTERVAL_MINUTES)
            prefs.edit().putInt(KEY_BACKUP_INTERVAL_MINUTES, coerced).apply()
        }

    /** 历史版本保留天数，0 表示永久保留 */
    var historyRetentionDays: Int
        get() = prefs.getInt(KEY_HISTORY_RETENTION_DAYS, DEFAULT_HISTORY_RETENTION_DAYS)
            .coerceIn(0, MAX_HISTORY_RETENTION_DAYS)
        set(value) {
            val coerced = value.coerceIn(0, MAX_HISTORY_RETENTION_DAYS)
            prefs.edit().putInt(KEY_HISTORY_RETENTION_DAYS, coerced).apply()
        }

    private fun chapterDir(bookId: String, chapterId: String): File =
        File(File(root, bookId), chapterId)

    private fun backupFiles(bookId: String, chapterId: String): List<File> {
        val dir = chapterDir(bookId, chapterId)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(BACKUP_EXTENSION) }
            .sortedByDescending { it.name }
    }

    /**
     * 写入一份备份，内容与最近一份备份相同则不重复写。
     *
     * 返回是否真的产生了新备份。
     */
    suspend fun save(bookId: String, chapterId: String, content: String): Boolean =
        withContext(Dispatchers.IO) {
            if (content.isBlank()) return@withContext false
            val latest = readLatest(bookId, chapterId)
            if (latest == content) return@withContext false

            val dir = chapterDir(bookId, chapterId)
            if (!dir.exists() && !dir.mkdirs()) return@withContext false

            // 同一秒内两次备份时追加序号，避免相互覆盖
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            var target = File(dir, "$stamp$BACKUP_EXTENSION")
            var index = 1
            while (target.exists()) {
                target = File(dir, "${stamp}_$index$BACKUP_EXTENSION")
                index++
            }
            val temp = File(dir, "${target.name}.tmp")
            try {
                temp.writeText(content)
                if (!temp.renameTo(target)) {
                    temp.delete()
                    return@withContext false
                }
                true
            } catch (e: Exception) {
                temp.delete()
                false
            }
        }

    /** 读取指定章节最近一份备份内容，没有备份时返回 null */
    suspend fun readLatest(bookId: String, chapterId: String): String? =
        withContext(Dispatchers.IO) {
            val latest = backupFiles(bookId, chapterId).firstOrNull() ?: return@withContext null
            runCatching { latest.readText() }.getOrNull()
        }

    /** 列出指定章节的备份记录，按时间降序（最新的在前） */
    suspend fun list(bookId: String, chapterId: String): List<BackupRecord> =
        withContext(Dispatchers.IO) {
            backupFiles(bookId, chapterId).mapNotNull { file ->
                val time = parseTimestamp(timestampOf(file.name)) ?: return@mapNotNull null
                BackupRecord(filePath = file.path, dateTime = time, fileSize = file.length())
            }.sortedByDescending { it.dateTime }
        }

    suspend fun read(filePath: String): String? = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.isFile) return@withContext null
        runCatching { file.readText() }.getOrNull()
    }

    suspend fun delete(filePath: String): Boolean = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.isFile) return@withContext false
        val removed = runCatching { file.delete() }.getOrDefault(false)
        if (removed) {
            // 删掉没有备份文件的空目录，避免目录树越积越深
            var dir: File? = file.parentFile
            while (dir != null && dir != root && dir.isDirectory && dir.list()?.isEmpty() == true) {
                val parent: File? = dir.parentFile
                if (!dir.delete()) break
                dir = parent
            }
        }
        removed
    }

    /**
     * 按保留天数清理过期备份，0 表示永久保留。
     *
     * 返回删除的文件数。
     */
    suspend fun cleanupExpired(): Int = withContext(Dispatchers.IO) {
        val retentionDays = historyRetentionDays
        if (retentionDays <= 0) return@withContext 0
        val cutoff = System.currentTimeMillis() - retentionDays * 24L * 60L * 60L * 1000L
        var deleted = 0
        root.walkTopDown()
            .filter { it.isFile && it.name.endsWith(BACKUP_EXTENSION) }
            .forEach { file ->
                val time = parseTimestamp(timestampOf(file.name)) ?: return@forEach
                if (time < cutoff && runCatching { file.delete() }.getOrDefault(false)) deleted++
            }
        deleted
    }

    /** 删除某章节的全部备份，用于章节被彻底删除 */
    suspend fun deleteChapterBackups(bookId: String, chapterId: String) = withContext(Dispatchers.IO) {
        chapterDir(bookId, chapterId).deleteRecursively()
        Unit
    }

    private fun timestampOf(fileName: String): String =
        fileName.removeSuffix(BACKUP_EXTENSION)

    /**
     * 解析备份文件名里的时间戳（yyyyMMdd_HHmmss，同秒备份带 _数字 后缀）。
     *
     * 解析失败返回 null：手动改名或同步冲突副本的文件名不带合法时间戳，
     * 兜底成"当前时间"会让列表排序和过期清理全部失真。
     */
    private fun parseTimestamp(raw: String): Long? {
        val head = raw.take(15)
        if (head.length < 15 || head[8] != '_') return null
        val year = head.substring(0, 4).toIntOrNull() ?: return null
        val month = head.substring(4, 6).toIntOrNull() ?: return null
        val day = head.substring(6, 8).toIntOrNull() ?: return null
        val hour = head.substring(9, 11).toIntOrNull() ?: return null
        val minute = head.substring(11, 13).toIntOrNull() ?: return null
        val second = head.substring(13, 15).toIntOrNull() ?: return null
        if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) {
            return null
        }
        return runCatching {
            val calendar = java.util.Calendar.getInstance()
            calendar.isLenient = false
            calendar.set(year, month - 1, day, hour, minute, second)
            calendar.set(java.util.Calendar.MILLISECOND, 0)
            calendar.timeInMillis
        }.getOrNull()
    }

    companion object {
        const val BACKUP_EXTENSION = ".txt"
        const val KEY_AUTO_BACKUP_ENABLED = "auto_backup_enabled"
        const val KEY_BACKUP_INTERVAL_MINUTES = "backup_interval_minutes"
        const val KEY_HISTORY_RETENTION_DAYS = "history_retention_days"
        const val DEFAULT_AUTO_BACKUP_ENABLED = true
        const val DEFAULT_BACKUP_INTERVAL_MINUTES = 10
        const val MIN_BACKUP_INTERVAL_MINUTES = 1
        const val MAX_BACKUP_INTERVAL_MINUTES = 120
        const val DEFAULT_HISTORY_RETENTION_DAYS = 30
        const val MAX_HISTORY_RETENTION_DAYS = 3650
    }
}