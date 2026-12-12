package com.voicetyping.app.feature.update

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voicetyping.app.BuildConfig
import com.voicetyping.app.data.update.ApkDownloader
import com.voicetyping.app.data.update.ApkInstaller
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
    val downloading: Boolean = false,
    /** 0f..1f 为下载进度，-1f 表示服务端未给出总长度。 */
    val progress: Float = 0f,
    /** 当前使用的下载线路名，空字符串表示直连。 */
    val downloadSource: String = "",
    /** 当前下载速度，单位字节每秒，0 表示还没测出来。 */
    val downloadSpeed: Long = 0L,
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
    private val downloader = ApkDownloader(app)
    private val installer = ApkInstaller(app)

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

    /**
     * 应用内下载并安装最新版本：
     * 已下载完整包就直接唤起安装器；没有「安装未知应用」权限时先引导授权；否则先下载再安装。
     */
    fun downloadAndInstall() {
        val latest = _state.value.result?.latest ?: return
        if (_state.value.downloading) return

        val cached = downloader.cachedApk(latest.version, latest.sha256)
        if (cached != null && installer.canInstall()) {
            launchInstaller(cached)
            return
        }
        if (!installer.canInstall()) {
            _state.update {
                it.copy(message = "请先允许「安装未知应用」，返回后再点一次下载并安装")
            }
            runCatching { installer.openInstallPermissionSettings() }
                .onFailure {
                    _state.update { state ->
                        state.copy(message = "无法打开系统设置，请手动允许本应用安装未知应用")
                    }
                }
            return
        }
        if (latest.downloadUrl.isBlank()) {
            _state.update { it.copy(message = "该版本没有可下载的安装包，可到发布页面手动下载") }
            return
        }

        _state.update {
            it.copy(
                downloading = true,
                progress = 0f,
                downloadSpeed = 0L,
                downloadSource = "",
                message = null,
            )
        }
        viewModelScope.launch {
            try {
                val apk = downloader.download(
                    url = latest.downloadUrl,
                    version = latest.version,
                    expectedSha256 = latest.sha256,
                    preferredMirror = store.preferredMirror,
                ) { progress, _, _, speed ->
                    _state.update { it.copy(progress = progress, downloadSpeed = speed) }
                }
                store.preferredMirror = downloader.lastUsedMirror
                _state.update {
                    it.copy(
                        downloading = false,
                        progress = 1f,
                        downloadSpeed = 0L,
                        downloadSource = downloader.lastUsedMirror,
                    )
                }
                launchInstaller(apk)
            } catch (error: UpdateException) {
                _state.update {
                    it.copy(
                        downloading = false,
                        progress = 0f,
                        downloadSpeed = 0L,
                        message = error.message ?: "下载失败，请稍后重试",
                    )
                }
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        downloading = false,
                        progress = 0f,
                        downloadSpeed = 0L,
                        message = "下载失败，请稍后重试",
                    )
                }
            }
        }
    }

    private fun launchInstaller(apk: java.io.File) {
        runCatching { installer.install(apk) }
            .onFailure {
                _state.update { state ->
                    state.copy(message = "安装包已保存到应用目录，可到文件管理里手动安装")
                }
            }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }
}