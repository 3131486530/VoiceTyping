package com.voicetyping.app.feature.board

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.voicetyping.app.data.BoardOps
import com.voicetyping.app.data.BoardStore
import com.voicetyping.app.data.BoardSummary
import com.voicetyping.app.data.OutlineStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 白板列表：新建空白白板、按大纲生成、重命名、删除 */
class BoardListViewModel(
    app: Application,
    private val bookId: String,
) : AndroidViewModel(app) {

    private val store = BoardStore(app)
    private val outlineStore = OutlineStore(app)

    private val _items = MutableStateFlow<List<BoardSummary>>(emptyList())
    val items: StateFlow<List<BoardSummary>> = _items.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            _items.value = store.list(bookId)
            _loading.value = false
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun createBlank(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val doc = BoardOps.emptyDocument()
            if (store.save(bookId, doc)) {
                onCreated(doc.id)
            } else {
                _message.value = "创建失败，请检查存储空间"
            }
        }
    }

    fun createFromOutline(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val outline = outlineStore.load(bookId)
            if (outline.nodes.isEmpty()) {
                _message.value = "大纲还是空的，先写几条再来生成"
                return@launch
            }
            val doc = BoardOps.emptyDocument().let { base ->
                BoardLayout.fromOutline(
                    outline = outline,
                    title = "大纲白板 " + base.title.removePrefix("白板 "),
                    docId = base.id,
                    fontSizeSp = 14f,
                )
            }
            if (store.save(bookId, doc)) {
                onCreated(doc.id)
            } else {
                _message.value = "生成失败，请检查存储空间"
            }
        }
    }

    fun rename(id: String, title: String) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val doc = store.load(bookId, id) ?: return@launch
            if (store.save(bookId, doc.copy(title = trimmed))) refresh()
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            if (store.delete(bookId, id)) {
                refresh()
            } else {
                _message.value = "删除失败"
            }
        }
    }

    companion object {
        fun factory(bookId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                BoardListViewModel(app, bookId)
            }
        }
    }
}