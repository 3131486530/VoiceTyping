package com.voicetyping.app.data.sync

/** 云同步连接配置，落地在 SharedPreferences。 */
data class CloudSyncConfig(
    val serverUrl: String = DEFAULT_SERVER,
    val username: String = "",
    val password: String = "",
    val remoteRoot: String = DEFAULT_ROOT,
) {
    val isReady: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()

    /** 供界面展示的连接摘要，不含口令。 */
    val summary: String
        get() = if (username.isBlank()) {
            "未配置"
        } else {
            "$username @ ${hostOf(serverUrl)}"
        }

    companion object {
        const val DEFAULT_SERVER = "https://dav.jianguoyun.com/dav"
        const val DEFAULT_ROOT = "/QuickWrite"

        fun hostOf(url: String): String =
            url.substringAfter("://", url).substringBefore('/').ifBlank { url }
    }
}

/** 本地待同步文件。key 为相对书库根目录的路径，统一使用 '/' 分隔。 */
data class LocalSyncFile(
    val key: String,
    val size: Long,
    val modified: Long,
)

/** 远端文件条目。key 含义与 [LocalSyncFile] 一致。 */
data class RemoteSyncFile(
    val key: String,
    val size: Long,
    val modified: Long,
)

/** 上次同步基线，用于三方比对。 */
data class SyncBaseline(
    val key: String,
    val size: Long,
    val localModified: Long,
    val remoteModified: Long,
)

enum class SyncAction {
    UPLOAD,
    DOWNLOAD,
    KEEP_BOTH,
    SKIP,
    ;

    val label: String
        get() = when (this) {
            UPLOAD -> "上传"
            DOWNLOAD -> "下载"
            KEEP_BOTH -> "保留双份"
            SKIP -> "跳过"
        }
}

data class SyncPlanItem(
    val key: String,
    val action: SyncAction,
    val local: LocalSyncFile? = null,
    val remote: RemoteSyncFile? = null,
    val reason: String = "",
)

data class SyncPlan(
    val items: List<SyncPlanItem> = emptyList(),
) {
    val uploadCount: Int get() = items.count { it.action == SyncAction.UPLOAD }
    val downloadCount: Int get() = items.count { it.action == SyncAction.DOWNLOAD }
    val conflictCount: Int get() = items.count { it.action == SyncAction.KEEP_BOTH }
    val skipCount: Int get() = items.count { it.action == SyncAction.SKIP }

    /** 需要真正读写的条目，跳过项不计入工作量。 */
    val actionable: List<SyncPlanItem> get() = items.filter { it.action != SyncAction.SKIP }

    val isEmpty: Boolean get() = actionable.isEmpty()

    val headline: String
        get() = if (isEmpty) {
            "已是最新状态，无需同步"
        } else {
            "待上传 $uploadCount · 待下载 $downloadCount · 冲突 $conflictCount"
        }
}

data class SyncProgress(
    val phase: String = "",
    val done: Int = 0,
    val total: Int = 0,
) {
    val fraction: Float
        get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
}

data class SyncReport(
    val uploaded: Int = 0,
    val downloaded: Int = 0,
    val conflicts: Int = 0,
    val skipped: Int = 0,
    val failures: List<String> = emptyList(),
    val finishedAt: Long = 0L,
) {
    val isSuccess: Boolean get() = failures.isEmpty()

    val summary: String
        get() = buildString {
            append("上传 $uploaded · 下载 $downloaded · 冲突副本 $conflicts")
            if (skipped > 0) append(" · 跳过 $skipped")
            if (failures.isNotEmpty()) append("\n失败 ${failures.size} 项：${failures.take(3).joinToString("；")}")
        }
}