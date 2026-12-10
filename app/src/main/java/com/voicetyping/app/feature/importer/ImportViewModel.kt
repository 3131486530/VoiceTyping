package com.voicetyping.app.feature.importer

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voicetyping.app.data.ImportedChapter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 导入页状态：选中文件后的预览信息与错误提示。 */
data class ImportUiState(
    val loading: Boolean = false,
    val saving: Boolean = false,
    val fileName: String? = null,
    val suggestedTitle: String = "",
    val chapterCount: Int = 0,
    val totalWords: Int = 0,
    val charsetName: String = "",
    val splitByHeading: Boolean = false,
    val error: String? = null,
    val importedBookId: String? = null,
) {
    val hasPreview: Boolean get() = fileName != null && chapterCount > 0
}

class ImportViewModel(app: Application) : AndroidViewModel(app) {

    private val importer = TxtNovelImporter(app)

    private val _state = MutableStateFlow(ImportUiState())
    val state: StateFlow<ImportUiState> = _state.asStateFlow()

    private var pending: List<ImportedChapter> = emptyList()

    fun load(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val loaded = importer.load(uri)
                pending = loaded.novel.chapters
                _state.update {
                    it.copy(
                        loading = false,
                        fileName = loaded.fileName,
                        suggestedTitle = loaded.suggestedTitle,
                        chapterCount = loaded.novel.chapterCount,
                        totalWords = loaded.novel.totalWords,
                        charsetName = loaded.novel.charsetName,
                        splitByHeading = loaded.novel.splitByHeading,
                        error = null,
                    )
                }
            } catch (e: Exception) {
                pending = emptyList()
                _state.update {
                    it.copy(
                        loading = false,
                        fileName = null,
                        chapterCount = 0,
                        totalWords = 0,
                        error = e.message ?: "读取文件失败",
                    )
                }
            }
        }
    }

    fun save(title: String) {
        if (pending.isEmpty()) {
            _state.update { it.copy(error = "请先选择一个 TXT 文件") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            try {
                val index = importer.save(title, pending)
                pending = emptyList()
                _state.update { it.copy(saving = false, importedBookId = index.book.id) }
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, error = e.message ?: "导入失败") }
            }
        }
    }
}