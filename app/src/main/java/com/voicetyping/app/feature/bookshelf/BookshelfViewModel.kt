package com.voicetyping.app.feature.bookshelf

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voicetyping.app.BuildConfig
import com.voicetyping.app.data.BookMeta
import com.voicetyping.app.data.BookStore
import com.voicetyping.app.data.update.UpdateChecker
import com.voicetyping.app.data.update.UpdateException
import com.voicetyping.app.data.update.UpdateInfo
import com.voicetyping.app.data.update.UpdateStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 静默检查间隔：同一天内多次进出书架不重复请求。 */
private const val SILENT_CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L

class BookshelfViewModel(app: Application) : AndroidViewModel(app) {

    private val store = BookStore(app)
    private val updateStore = UpdateStore(app)
    private val updateChecker = UpdateChecker()

    private val _books = MutableStateFlow<List<BookMeta>>(emptyList())
    val books: StateFlow<List<BookMeta>> = _books.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** 后台检查到的新版本；用户忽略过的版本不再出现。 */
    private val _updateAvailable = MutableStateFlow<UpdateInfo?>(null)
    val updateAvailable: StateFlow<UpdateInfo?> = _updateAvailable.asStateFlow()

    /** 进入书架时的静默检查：受开关与时间间隔约束，失败不打扰用户。 */
    fun checkUpdateSilently() {
        if (!updateStore.shouldCheckSilently(System.currentTimeMillis(), SILENT_CHECK_INTERVAL_MS)) {
            return
        }
        viewModelScope.launch {
            try {
                val result = updateChecker.check(BuildConfig.VERSION_NAME)
                updateStore.markChecked(System.currentTimeMillis())
                val latest = result.latest
                if (result.hasUpdate && latest.version != updateStore.ignoredVersion) {
                    _updateAvailable.value = latest
                }
            } catch (error: UpdateException) {
                Log.d("Bookshelf", "更新检查失败：${error.message}")
            } catch (error: Exception) {
                Log.d("Bookshelf", "更新检查异常：${error.message}")
            }
        }
    }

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