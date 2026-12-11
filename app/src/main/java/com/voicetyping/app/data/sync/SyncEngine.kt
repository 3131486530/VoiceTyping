package com.voicetyping.app.data.sync

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 同步执行器：扫描 → 生成计划 → 按计划传输 → 回写基线。
 *
 * 所有读写都在 IO 线程，单文件失败不影响其余文件，失败项会进入报告。
 */
class SyncEngine(context: Context) {

    private val appContext = context.applicationContext
    private val indexer = WorkspaceIndexer(context)
    private val stateStore = SyncStateStore(context)

    suspend fun plan(
        config: CloudSyncConfig,
        onProgress: (SyncProgress) -> Unit = {},
    ): SyncPlan = withContext(Dispatchers.IO) {
        onProgress(SyncProgress("扫描本地书库", 0, 2))
        val local = indexer.scan()
        onProgress(SyncProgress("读取远端清单", 1, 2))
        val client = WebDavClient(config)
        val remote = client.listFiles()
        onProgress(SyncProgress("比对差异", 2, 2))
        SyncPlanner().buildPlan(local, remote, stateStore.load())
    }

    suspend fun execute(
        config: CloudSyncConfig,
        plan: SyncPlan,
        onProgress: (SyncProgress) -> Unit = {},
    ): SyncReport = withContext(Dispatchers.IO) {
        val client = WebDavClient(config)
        val baselines = stateStore.load().toMutableMap()
        val items = plan.actionable
        // 只要有文件会被远端内容覆盖，就先给整库留一份回滚点；纯上传不需要。
        if (items.any { it.action == SyncAction.DOWNLOAD || it.action == SyncAction.KEEP_BOTH }) {
            onProgress(SyncProgress("留存整库快照", 0, items.size))
            SnapshotStore(appContext).create(SnapshotReason.BEFORE_SYNC)
        }
        var uploaded = 0
        var downloaded = 0
        var conflicts = 0
        var skipped = plan.skipCount
        val failures = mutableListOf<String>()
        var done = 0
        onProgress(SyncProgress("准备同步", 0, items.size))

        for (item in items) {
            try {
                when (item.action) {
                    SyncAction.UPLOAD -> {
                        val file = indexer.fileOf(item.key)
                        if (!file.isFile) {
                            failures.add("${item.key}：本地文件已不存在")
                        } else {
                            client.upload(item.key, file)
                            baselines[item.key] = SyncBaseline(
                                key = item.key,
                                size = file.length(),
                                localModified = file.lastModified(),
                                remoteModified = System.currentTimeMillis(),
                            )
                            uploaded++
                        }
                    }

                    SyncAction.DOWNLOAD -> {
                        if (!indexer.isSafeKey(item.key)) {
                            failures.add("${item.key}：路径异常，已跳过")
                        } else {
                            val target = indexer.fileOf(item.key)
                            client.download(item.key, target)
                            baselines[item.key] = SyncBaseline(
                                key = item.key,
                                size = target.length(),
                                localModified = target.lastModified(),
                                remoteModified = item.remote?.modified ?: System.currentTimeMillis(),
                            )
                            downloaded++
                        }
                    }

                    SyncAction.KEEP_BOTH -> {
                        val remote = item.remote
                        if (remote == null || !indexer.isSafeKey(item.key)) {
                            failures.add("${item.key}：冲突处理失败，远端条目缺失")
                        } else {
                            val copyKey = conflictKeyFor(item.key)
                            client.download(remote.key, indexer.fileOf(copyKey))
                            conflicts++
                        }
                    }

                    SyncAction.SKIP -> Unit
                }
            } catch (e: Exception) {
                failures.add("${item.key}：${e.message ?: e.javaClass.simpleName}")
            }
            done++
            onProgress(SyncProgress("同步中 $done/${items.size}", done, items.size))
        }

        stateStore.save(baselines)
        SyncReport(
            uploaded = uploaded,
            downloaded = downloaded,
            conflicts = conflicts,
            skipped = skipped,
            failures = failures,
            finishedAt = System.currentTimeMillis(),
        )
    }

    /** 冲突副本命名：`名字 (冲突 yyyyMMdd-HHmmss).ext`，同一目录内生成。 */
    private fun conflictKeyFor(key: String): String {
        val dir = key.substringBeforeLast('/', "")
        val name = key.substringAfterLast('/')
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        var candidate = if (dir.isEmpty()) {
            "$base (冲突 $stamp)$ext"
        } else {
            "$dir/$base (冲突 $stamp)$ext"
        }
        var index = 1
        while (indexer.fileOf(candidate).exists()) {
            candidate = if (dir.isEmpty()) {
                "$base (冲突 $stamp-$index)$ext"
            } else {
                "$dir/$base (冲突 $stamp-$index)$ext"
            }
            index++
        }
        return candidate
    }

    /** 清理上次中断留下的临时文件，进入页面前调用。 */
    suspend fun cleanLeftovers(): Int = withContext(Dispatchers.IO) {
        indexer.cleanTempFiles()
    }
}