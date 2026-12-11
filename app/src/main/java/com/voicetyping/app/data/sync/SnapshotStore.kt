package com.voicetyping.app.data.sync

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private val SNAPSHOT_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** 快照触发原因，同时作为文件名后缀与清单字段。 */
object SnapshotReason {
    const val BEFORE_SYNC = "before-sync"
    const val BEFORE_RESTORE = "before-restore"
    const val MANUAL = "manual"

    fun label(reason: String): String = when (reason) {
        BEFORE_SYNC -> "同步前自动"
        BEFORE_RESTORE -> "回滚前自动"
        else -> "手动创建"
    }
}

/** 一份整库快照的元信息，全部由文件名与文件属性推导，不额外维护索引。 */
data class SnapshotInfo(
    val name: String,
    val createdAt: Long,
    val bytes: Long,
    val reason: String,
) {
    val displayTime: String
        get() = SNAPSHOT_TIME_FORMAT.format(Instant.ofEpochMilli(createdAt).atZone(ZoneId.systemDefault()))

    val reasonLabel: String
        get() = SnapshotReason.label(reason)
}

@Serializable
data class SnapshotManifest(
    val createdAt: Long,
    val reason: String,
    val fileCount: Int,
    val totalBytes: Long,
)

/** 整库快照的打包、列举与保留策略；快照放在 sync/snapshots，不会被书库扫描或上传。 */
class SnapshotStore(context: Context) {

    private val appContext = context.applicationContext
    private val libraryDir = File(appContext.filesDir, LIBRARY_DIR)
    private val snapshotDir = File(File(appContext.filesDir, SYNC_DIR), SNAPSHOT_DIR)

    fun list(): List<SnapshotInfo> {
        val files = snapshotDir.listFiles() ?: return emptyList()
        return files.asSequence()
            .filter { it.isFile && it.name.endsWith(SUFFIX) }
            .mapNotNull { toInfo(it) }
            .sortedByDescending { it.createdAt }
            .toList()
    }

    fun latest(): SnapshotInfo? = list().firstOrNull()

    fun totalBytes(): Long = list().sumOf { it.bytes }

    /** 对当前书库打一份快照；书库为空时返回 null。 */
    fun create(reason: String): SnapshotInfo? {
        val files = collectLibraryFiles()
        if (files.isEmpty()) return null
        snapshotDir.mkdirs()
        val target = uniqueTarget(reason)
        val now = System.currentTimeMillis()
        val manifest = SnapshotManifest(
            createdAt = now,
            reason = reason,
            fileCount = files.size,
            totalBytes = files.sumOf { it.length() },
        )
        val ok = runCatching {
            ZipOutputStream(target.outputStream().buffered()).use { zip ->
                zip.setLevel(Deflater.DEFAULT_COMPRESSION)
                zip.putNextEntry(ZipEntry(MANIFEST_NAME))
                zip.write(Json.encodeToString(manifest).toByteArray())
                zip.closeEntry()
                files.forEach { file ->
                    val rel = file.relativeTo(libraryDir).invariantSeparatorsPath
                    zip.putNextEntry(ZipEntry(rel))
                    file.inputStream().buffered().use { input -> input.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }.isSuccess
        if (!ok) {
            target.delete()
            return null
        }
        prune()
        return toInfo(target)
    }

    fun delete(name: String): Boolean {
        if (name.contains('/') || name.contains('\\') || name.contains("..")) return false
        return File(snapshotDir, name).delete()
    }

    /** 保留策略：最近 5 份 + 7 天内每天 1 份 + 目录总量不超过 200 MB。 */
    fun prune(): Int {
        val all = list()
        if (all.isEmpty()) return 0
        val keep = mutableSetOf<String>()
        all.take(KEEP_RECENT).forEach { keep += it.name }
        val cutoff = System.currentTimeMillis() - KEEP_DAYS * DAY_MS
        val days = mutableSetOf<String>()
        all.filter { it.createdAt >= cutoff }.forEach { info ->
            val day = DAY_FORMAT.format(Instant.ofEpochMilli(info.createdAt).atZone(ZoneId.systemDefault()))
            if (days.add(day)) keep += info.name
        }
        var removed = 0
        all.filter { it.name !in keep }.forEach { info ->
            if (File(snapshotDir, info.name).delete()) removed++
        }
        var remaining = list()
        var total = remaining.sumOf { it.bytes }
        for (info in remaining.sortedBy { it.createdAt }) {
            if (total <= MAX_BYTES || remaining.size <= 1) break
            if (File(snapshotDir, info.name).delete()) {
                total -= info.bytes
                removed++
                remaining = remaining.filterNot { it.name == info.name }
            }
        }
        return removed
    }

    /** 清理上次打包中断留下的半成品。 */
    fun cleanLeftovers(): Int {
        val files = snapshotDir.listFiles() ?: return 0
        var removed = 0
        files.filter { it.isFile && !it.name.endsWith(SUFFIX) }.forEach { if (it.delete()) removed++ }
        return removed
    }

    private fun collectLibraryFiles(): List<File> {
        if (!libraryDir.isDirectory) return emptyList()
        return libraryDir.walkTopDown()
            .onEnter { it == libraryDir || (it.name != RESTORE_DIR && it.name != SNAPSHOT_DIR) }
            .filter { it.isFile && shouldInclude(it) }
            .toList()
    }

    private fun shouldInclude(file: File): Boolean {
        val name = file.name
        return !name.startsWith(".") && !name.endsWith(".part") && !name.endsWith(".tmp") && name != BASELINE_FILE
    }

    private fun uniqueTarget(reason: String): File {
        val stamp = FILE_STAMP.format(Instant.ofEpochMilli(System.currentTimeMillis()).atZone(ZoneId.systemDefault()))
        var candidate = File(snapshotDir, "$stamp-$reason$SUFFIX")
        var index = 2
        while (candidate.exists()) {
            candidate = File(snapshotDir, "$stamp-$reason-$index$SUFFIX")
            index++
        }
        return candidate
    }

    private fun toInfo(file: File): SnapshotInfo? {
        if (!file.isFile) return null
        val base = file.name.removeSuffix(SUFFIX)
        val parts = base.split('-')
        val reason = if (parts.size > 2) parts.drop(2).joinToString("-") else SnapshotReason.MANUAL
        return SnapshotInfo(
            name = file.name,
            createdAt = parseCreatedAt(base, file),
            bytes = file.length(),
            reason = reason,
        )
    }

    private fun parseCreatedAt(base: String, file: File): Long {
        if (base.length < 15) return file.lastModified()
        return runCatching {
            LocalDateTime.parse(base.take(15), FILE_STAMP).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrElse { file.lastModified() }
    }

    companion object {
        const val LIBRARY_DIR = "library"
        const val SYNC_DIR = "sync"
        const val SNAPSHOT_DIR = "snapshots"
        const val RESTORE_DIR = ".restore"
        const val BASELINE_FILE = "baseline.json"
        const val MANIFEST_NAME = "manifest.json"
        const val SUFFIX = ".zip"

        private const val KEEP_RECENT = 5
        private const val KEEP_DAYS = 7L
        private const val DAY_MS = 24L * 60L * 60L * 1000L
        private const val MAX_BYTES = 200L * 1024L * 1024L

        private val FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
        private val DAY_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd")
    }
}