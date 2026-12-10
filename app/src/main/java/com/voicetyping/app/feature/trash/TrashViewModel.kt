package com.voicetyping.app.feature.trash

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voicetyping.app.data.BookStore
import com.voicetyping.app.data.TrashData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TrashViewModel(app: Application) : AndroidViewModel(app) {

    private val store = BookStore(app)

    private val _trash = MutableStateFlow(TrashData())
    val trash: StateFlow<TrashData> = _trash.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            _trash.value = runCatching { store.listTrash() }.getOrElse { TrashData() }
            _loading.value = false
        }
    }

    fun restoreBook(bookId: String) {
        viewModelScope.launch {
            val ok = runCatching { store.restoreBook(bookId) }.getOrDefault(false)
            _message.value = if (ok) "已恢复到书架" else "恢复失败"
            refresh()
        }
    }

    fun purgeBook(bookId: String) {
        viewModelScope.launch {
            val ok = runCatching { store.purgeBook(bookId) }.getOrDefault(false)
            _message.value = if (ok) "已彻底删除" else "删除失败"
            refresh()
        }
    }

    fun restoreChapter(bookId: String, chapterId: String) {
        viewModelScope.launch {
            val index = runCatching { store.restoreChapter(bookId, chapterId) }.getOrNull()
            _message.value = if (index != null) "章节已恢复" else "恢复失败"
            refresh()
        }
    }

    fun purgeChapter(bookId: String, chapterId: String) {
        viewModelScope.launch {
            val index = runCatching { store.purgeChapter(bookId, chapterId) }.getOrNull()
            _message.value = if (index != null) "已彻底删除" else "删除失败"
            refresh()
        }
    }

    fun purgeAll() {
        viewModelScope.launch {
            val cleared = runCatching { store.purgeAllTrash() }.isSuccess
            _message.value = if (cleared) "回收站已清空" else "清空失败"
            refresh()
        }
    }

    fun consumeMessage() {
        _message.value = null
    }
}