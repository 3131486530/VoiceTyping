package com.voicetyping.app.data.sync

/**
 * 三方比对计划器：本地现状 + 远端清单 + 上次基线。
 *
 * 决策只看「相对基线是否改变」，不看谁的时间戳更晚，避免设备时间不同步导致误覆盖：
 * - 仅本地有：上传
 * - 仅远端有且无基线：下载（新设备首次拉取）
 * - 仅远端有但有基线：本地已删除，保留远端，不传播删除
 * - 两端都有且都与基线一致：跳过
 * - 仅一端相对基线改变：单向传输
 * - 两端都改变：保留双份，绝不覆盖
 */
class SyncPlanner {

    fun buildPlan(
        localFiles: List<LocalSyncFile>,
        remoteFiles: List<RemoteSyncFile>,
        baselines: Map<String, SyncBaseline>,
    ): SyncPlan {
        val localMap = localFiles.associateBy { it.key }
        val remoteMap = remoteFiles.associateBy { it.key }
        val keys = (localMap.keys + remoteMap.keys + baselines.keys).sorted()

        val items = keys.mapNotNull { key ->
            decide(key, localMap[key], remoteMap[key], baselines[key])
        }
        return SyncPlan(items)
    }

    private fun decide(
        key: String,
        local: LocalSyncFile?,
        remote: RemoteSyncFile?,
        baseline: SyncBaseline?,
    ): SyncPlanItem? {
        if (local == null && remote == null) return null

        if (local != null && remote == null) {
            return SyncPlanItem(key, SyncAction.UPLOAD, local, null, "仅本地存在")
        }

        if (local == null && remote != null) {
            return if (baseline == null) {
                SyncPlanItem(key, SyncAction.DOWNLOAD, null, remote, "仅远端存在")
            } else {
                SyncPlanItem(key, SyncAction.SKIP, null, remote, "本地已删除，保留远端副本")
            }
        }

        if (local == null || remote == null) return null

        val sameSize = local.size == remote.size
        if (baseline == null) {
            if (sameSize && isClose(local.modified, remote.modified)) {
                return SyncPlanItem(key, SyncAction.SKIP, local, remote, "两端一致")
            }
            return SyncPlanItem(key, SyncAction.KEEP_BOTH, local, remote, "无同步基线且内容不同")
        }

        val localChanged = local.size != baseline.size || local.modified > baseline.localModified
        val remoteChanged = remote.size != baseline.size || remote.modified > baseline.remoteModified

        return when {
            !localChanged && !remoteChanged ->
                SyncPlanItem(key, SyncAction.SKIP, local, remote, "两端均未变化")

            localChanged && !remoteChanged ->
                SyncPlanItem(key, SyncAction.UPLOAD, local, remote, "仅本地修改")

            !localChanged && remoteChanged ->
                SyncPlanItem(key, SyncAction.DOWNLOAD, local, remote, "仅远端修改")

            else ->
                SyncPlanItem(key, SyncAction.KEEP_BOTH, local, remote, "两端都有修改")
        }
    }

    /** 文件系统时间戳精度为秒，容差一秒内视为同一时刻。 */
    private fun isClose(a: Long, b: Long): Boolean = kotlin.math.abs(a - b) <= 1000L
}