package com.voicetyping.app.data.sync

import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.sync.Mutex
import java.util.concurrent.TimeUnit

/** 进程内同步互斥：前台手动同步与后台任务不会同时写基线与文件。 */
object SyncGate {
    private val mutex = Mutex()

    fun tryAcquire(): Boolean = mutex.tryLock()

    fun release() {
        if (mutex.isLocked) mutex.unlock()
    }
}

/** 后台同步任务：只在 App 不在前台、且配置完整时执行；失败按指数退避重试。 */
class SyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val store = CloudSyncConfigStore(applicationContext)
        if (!store.autoSync) return Result.success()
        val config = store.config
        if (!config.isReady) return Result.success()
        // App 在前台时完全交给用户手动同步，避免与 UI 并发操作同一批文件。
        if (ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            return Result.success()
        }
        val now = System.currentTimeMillis()
        if (runAttemptCount == 0 && now - store.lastCheckAt < MIN_INTERVAL_MS) return Result.success()
        if (!SyncGate.tryAcquire()) return Result.retry()
        return try {
            val engine = SyncEngine(applicationContext)
            val plan = engine.plan(config)
            if (plan.actionable.isEmpty()) {
                store.lastCheckAt = System.currentTimeMillis()
                store.lastSummary = "无变更，无需传输"
                Result.success()
            } else {
                val report = engine.execute(config, plan)
                store.lastCheckAt = report.finishedAt
                store.lastSyncAt = report.finishedAt
                store.lastSummary = report.summary
                if (report.failures.isEmpty() || runAttemptCount >= MAX_RETRY) Result.success() else Result.retry()
            }
        } catch (error: Exception) {
            store.lastSummary = "后台同步失败：${error.message ?: error.javaClass.simpleName}"
            if (runAttemptCount >= MAX_RETRY) Result.failure() else Result.retry()
        } finally {
            SyncGate.release()
        }
    }

    companion object {
        private const val MIN_INTERVAL_MS = 5L * 60L * 1000L
        private const val MAX_RETRY = 3
    }
}

/** 后台同步调度：写作停顿后防抖、退到后台补一次、30 分钟周期兜底。 */
object SyncScheduler {

    private const val WORK_DEBOUNCE = "cloud-sync-debounce"
    private const val WORK_BACKGROUND = "cloud-sync-background"
    private const val WORK_PERIODIC = "cloud-sync-periodic"
    private const val PERIOD_MINUTES = 30L

    fun applySettings(context: Context, enabled: Boolean) {
        val app = context.applicationContext
        if (enabled) {
            ensurePeriodic(app)
            return
        }
        val manager = WorkManager.getInstance(app)
        manager.cancelUniqueWork(WORK_DEBOUNCE)
        manager.cancelUniqueWork(WORK_BACKGROUND)
        manager.cancelUniqueWork(WORK_PERIODIC)
    }

    fun ensurePeriodic(context: Context) {
        val app = context.applicationContext
        if (!CloudSyncConfigStore(app).autoSync) return
        val request = PeriodicWorkRequestBuilder<SyncWorker>(PERIOD_MINUTES, TimeUnit.MINUTES)
            .setConstraints(constraints(app))
            .build()
        WorkManager.getInstance(app)
            .enqueueUniquePeriodicWork(WORK_PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** 章节保存后延迟 60 秒执行，连续写作只会跑最后一趟。 */
    fun scheduleAfterEdit(context: Context) {
        enqueueOneShot(context, WORK_DEBOUNCE, 60L, ExistingWorkPolicy.REPLACE)
    }

    /** 退到后台后补一次，提前到 15 秒，与防抖任务合并。 */
    fun scheduleAfterBackground(context: Context) {
        enqueueOneShot(context, WORK_BACKGROUND, 15L, ExistingWorkPolicy.REPLACE)
    }

    private fun enqueueOneShot(context: Context, name: String, delaySeconds: Long, policy: ExistingWorkPolicy) {
        val app = context.applicationContext
        if (!CloudSyncConfigStore(app).autoSync) return
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setConstraints(constraints(app))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork(name, policy, request)
    }

    private fun constraints(context: Context): Constraints {
        val wifiOnly = CloudSyncConfigStore(context).wifiOnly
        return Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
    }
}

/** 在 Activity 启动时注册进程级生命周期观察者，负责后台触发与周期任务兜底。 */
object SyncLifecycleBinder {

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val app = context.applicationContext
        SyncScheduler.ensurePeriodic(app)
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    SyncScheduler.scheduleAfterBackground(app)
                }
            },
        )
    }
}