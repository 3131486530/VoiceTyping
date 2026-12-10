package com.voicetyping.app.feature.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.voicetyping.app.BuildConfig
import com.voicetyping.app.data.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 设置页展示的轻量偏好项。 */
data class SettingsUiState(
    val punctuationAutoComplete: Boolean = true,
    val quickInputVisible: Boolean = true,
    val focusMode: Boolean = false,
    val statsIncludePaste: Boolean = true,
    val statsChapterWords: Boolean = false,
    val appVersion: String = "",
)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {

    private val store = SettingsStore(app)

    private val _state = MutableStateFlow(
        SettingsUiState(
            punctuationAutoComplete = store.punctuationAutoComplete,
            quickInputVisible = store.quickInputVisible,
            focusMode = store.focusModeEnabled,
            statsIncludePaste = store.statsIncludePasteWords,
            statsChapterWords = store.statsChapterWordCountEnabled,
            appVersion = BuildConfig.VERSION_NAME,
        ),
    )
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    fun setPunctuationAutoComplete(enabled: Boolean) {
        store.punctuationAutoComplete = enabled
        _state.update { it.copy(punctuationAutoComplete = enabled) }
    }

    fun setQuickInputVisible(visible: Boolean) {
        store.quickInputVisible = visible
        _state.update { it.copy(quickInputVisible = visible) }
    }

    fun setFocusMode(enabled: Boolean) {
        store.focusModeEnabled = enabled
        _state.update { it.copy(focusMode = enabled) }
    }

    fun setStatsIncludePaste(enabled: Boolean) {
        store.statsIncludePasteWords = enabled
        _state.update { it.copy(statsIncludePaste = enabled) }
    }

    fun setStatsChapterWords(enabled: Boolean) {
        store.statsChapterWordCountEnabled = enabled
        _state.update { it.copy(statsChapterWords = enabled) }
    }
}