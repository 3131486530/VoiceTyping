package com.voicetyping.app.feature.sync

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voicetyping.app.data.sync.CloudSyncConfig
import com.voicetyping.app.data.sync.CloudSyncConfigStore
import com.voicetyping.app.data.sync.SyncEngine
import com.voicetyping.app.data.sync.SyncPlan
import com.voicetyping.app.data.sync.SyncProgress
import com.voicetyping.app.data.sync.SyncReport
import com.voicetyping.app.data.sync.WebDavClient
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SyncUiState(
    val serverUrl: String = CloudSyncConfig.DEFAULT_SERVER,
    val username: String = "",
    val password: String = "",
    val remoteRoot: String = CloudSyncConfig.DEFAULT_ROOT,
    val wifiOnly: Boolean = true,
    val lastSyncAt: Long = 0L,
    val lastSummary: String = "",
    val busy: Boolean = false,
    val phase: String = "",
    val progress: SyncProgress? = null,
    val plan: SyncPlan? = null,
    val report: SyncReport? = null,
    val message: String? = null,
) {
    val configured: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank()
}

class SyncViewModel(app: Application) : AndroidViewModel(app) {

    private val configStore = CloudSyncConfigStore(app)
    private val engine = SyncEngine(app)

    private val _state = MutableStateFlow(
        configStore.config.let { config ->
            SyncUiState(
                serverUrl = config.serverUrl,
                username = config.username,
                password = config.password,
                remoteRoot = config.remoteRoot,
                wifiOnly = configStore.wifiOnly,
                lastSyncAt = configStore.lastSyncAt,
                lastSummary = configStore.lastSummary,
            )
        },
    )
    val state: StateFlow<SyncUiState> = _state.asStateFlow()

    private var job: Job? = null

    fun setServerUrl(value: String) = updateConfig { it.copy(serverUrl = value) }

    fun setUsername(value: String) = updateConfig { it.copy(username = value) }

    fun setPassword(value: String) = updateConfig { it.copy(password = value) }

    fun setRemoteRoot(value: String) = updateConfig { it.copy(remoteRoot = value) }

    fun setWifiOnly(value: Boolean) {
        configStore.wifiOnly = value
        _state.update { it.copy(wifiOnly = value) }
    }

    private fun updateConfig(transform: (SyncUiState) -> SyncUiState) {
        _state.update { current ->
            val next = transform(current).copy(plan = null, report = null, message = null)
            configStore.config = CloudSyncConfig(
                serverUrl = next.serverUrl,
                username = next.username,
                password = next.password,
                remoteRoot = next.remoteRoot,
            )
            next
        }
    }

    fun testConnection() {
        if (!startJob()) return
        val config = configStore.config
        if (!config.isReady) {
            finishWithMessage("请先填写服务器地址、账号与应用密码")
            return
        }
        job = viewModelScope.launch {
            _state.update { it.copy(busy = true, phase = "正在连接", message = null) }
            val result = runCatching { WebDavClient(config).ping() }
            _state.update {
                it.copy(
                    busy = false,
                    phase = "",
                    message = result.getOrElse { error -> error.message ?: "连接失败" },
                )
            }
        }
    }

    fun buildPlan() {
        if (!startJob()) return
        val config = configStore.config
        if (!config.isReady) {
            finishWithMessage("请先填写服务器地址、账号与应用密码")
            return
        }
        job = viewModelScope.launch {
            _state.update { it.copy(busy = true, report = null, message = null) }
            val result = runCatching {
                engine.plan(config) { progress ->
                    _state.update { it.copy(phase = progress.phase, progress = progress) }
                }
            }
            _state.update {
                it.copy(
                    busy = false,
                    phase = "",
                    progress = null,
                    plan = result.getOrNull() ?: it.plan,
                    message = result.exceptionOrNull()?.let { error ->
                        "扫描失败：${error.message ?: error.javaClass.simpleName}"
                    },
                )
            }
        }
    }

    fun execute() {
        if (!startJob()) return
        val config = configStore.config
        val plan = _state.value.plan ?: return
        if (!config.isReady) {
            finishWithMessage("请先填写服务器地址、账号与应用密码")
            return
        }
        job = viewModelScope.launch {
            _state.update { it.copy(busy = true, report = null, message = null) }
            val result = runCatching {
                engine.execute(config, plan) { progress ->
                    _state.update { it.copy(phase = progress.phase, progress = progress) }
                }
            }
            val report = result.getOrNull()
            if (report != null) {
                configStore.lastSyncAt = report.finishedAt
                configStore.lastSummary = report.summary
            }
            _state.update {
                it.copy(
                    busy = false,
                    phase = "",
                    progress = null,
                    plan = if (report == null) it.plan else null,
                    report = report ?: it.report,
                    lastSyncAt = configStore.lastSyncAt,
                    lastSummary = configStore.lastSummary,
                    message = result.exceptionOrNull()?.let { error ->
                        "同步失败：${error.message ?: error.javaClass.simpleName}"
                    },
                )
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.update { it.copy(busy = false, phase = "", progress = null, message = "已取消") }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun discardPlan() {
        _state.update { it.copy(plan = null) }
    }

    private fun startJob(): Boolean {
        if (_state.value.busy) return false
        job?.cancel()
        return true
    }

    private fun finishWithMessage(text: String) {
        _state.update { it.copy(busy = false, message = text) }
    }
}