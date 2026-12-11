package com.voicetyping.app.feature.update

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voicetyping.app.BuildConfig
import com.voicetyping.app.data.update.UpdateCheckResult
import com.voicetyping.app.data.update.UpdateChecker
import com.voicetyping.app.data.update.UpdateException
import com.voicetyping.app.data.update.UpdateStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UpdateUiState(
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val autoCheck: Boolean = true,
    val lastCheckAt: Long = 0L,
    val checking: Boolean = false,
    val result: UpdateCheckResult? = null,
    val ignoredVersion: String = "",
    val message: String? = null,
) {
    /** 远端版本比本地新且用户没有忽略过它，才值得展示更新卡片。 */
    val pendingUpdate: Boolean
        get() {
            val current = result ?: return false
            return current.hasUpdate &&
                !current.latest.version.isBlank() &&
                current.latest.version != ignoredVersion
        }
}

class UpdateViewModel(app: Application) : AndroidViewModel(app) {

    private val checker = UpdateChecker()
    private val store = UpdateStore(app)

    private val _state = MutableStateFlow(
        UpdateUiState(
            autoCheck = store.autoCheck,
            lastCheckAt = store.lastCheckAt,
            ignoredVersion = store.ignoredVersion,
        ),
    )
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    /** 手动检查或进入页面时的检查；检查失败只提示，不改变已有结果。 */
    fun check(manual: Boolean = true) {
        if (_state.value.checking) return
        _state.update { it.copy(checking = true, message = null) }
        viewModelScope.launch {
            try {
                val result = checker.check(_state.value.currentVersion)
                store.markChecked(System.currentTimeMillis())
                _state.update {
                    it.copy(
                        checking = false,
                        result = result,
                        lastCheckAt = store.lastCheckAt,
                        message = if (manual && !result.hasUpdate) "已是最新版本" else null,
                    )
                }
            } catch (error: UpdateException) {
                _state.update {
                    it.copy(checking = false, message = error.message ?: "检查失败，请稍后重试")
                }
            } catch (error: Exception) {
                _state.update { it.copy(checking = false, message = error.message ?: "检查失败，请稍后重试") }
            }
        }
    }

    fun setAutoCheck(enabled: Boolean) {
        store.autoCheck = enabled
        _state.update { it.copy(autoCheck = enabled) }
    }

    fun ignoreLatest() {
        val latest = _state.value.result?.latest ?: return
        store.ignoredVersion = latest.version
        _state.update { it.copy(ignoredVersion = latest.version, message = "已忽略 ${latest.version} 的提示") }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }
}