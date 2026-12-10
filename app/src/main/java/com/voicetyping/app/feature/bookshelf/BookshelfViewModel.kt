package com.voicetyping.app.feature.bookshelf

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voicetyping.app.data.BookMeta
import com.voicetyping.app.data.BookStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BookshelfViewModel(app: Application) : AndroidViewModel(app) {

    private val store = BookStore(app)

    private val _books = MutableStateFlow<List<BookMeta>>(emptyList())
    val books: StateFlow<List<BookMeta>> = _books.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            _books.value = runCatching { store.listBooks() }.getOrElse {
                _message.value = "书库读取失败"
                emptyList()
            }
            _loading.value = false
        }
    }

    fun createBook(title: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val index = runCatching { store.createBook(title) }.getOrNull()
            if (index == null) {
                _message.value = "新建作品失败"
                return@launch
            }
            _books.value = runCatching { store.listBooks() }.getOrElse { _books.value }
            onCreated(index.book.id)
        }
    }

    fun renameBook(bookId: String, title: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            runCatching { store.renameBook(bookId, title) }
                .onSuccess { _books.value = store.listBooks() }
                .onFailure { _message.value = "重命名失败" }
        }
    }

    fun trashBook(bookId: String) {
        viewModelScope.launch {
            val ok = runCatching { store.trashBook(bookId) }.getOrDefault(false)
            if (ok) {
                _books.value = runCatching { store.listBooks() }.getOrElse { _books.value }
                _message.value = "已移入回收站"
            } else {
                _message.value = "移入回收站失败"
            }
        }
    }

    fun consumeMessage() {
        _message.value = null
    }
}