package com.voicetyping.app.feature.writer

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.voicetyping.app.data.BookStore
import com.voicetyping.app.data.ChapterMeta
import com.voicetyping.app.data.SettingsStore
import com.voicetyping.app.data.countWords
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class SaveState { SAVED, EDITING, SAVING, FAILED }

class WriterViewModel(app: Application, private val bookId: String) : AndroidViewModel(app) {

    private val store = BookStore(app)
    private val settings = SettingsStore(app)

    private val _bookTitle = MutableStateFlow("")
    val bookTitle: StateFlow<String> = _bookTitle.asStateFlow()

    private val _chapters = MutableStateFlow<List<ChapterMeta>>(emptyList())
    val chapters: StateFlow<List<ChapterMeta>> = _chapters.asStateFlow()

    private val _currentChapterId = MutableStateFlow<String?>(null)
    val currentChapterId: StateFlow<String?> = _currentChapterId.asStateFlow()

    private val _text = MutableStateFlow("")
    val text: StateFlow<String> = _text.asStateFlow()

    private val _saveState = MutableStateFlow(SaveState.SAVED)
    val saveState: StateFlow<SaveState> = _saveState.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _fontSizeSp = MutableStateFlow(settings.fontSizeSp)
    val fontSizeSp: StateFlow<Float> = _fontSizeSp.asStateFlow()

    private val _lineHeightScale = MutableStateFlow(settings.lineHeightScale)
    val lineHeightScale: StateFlow<Float> = _lineHeightScale.asStateFlow()

    private var saveJob: Job? = null
    private var lastSavedText: String = ""

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            val index = store.loadIndex(bookId)
            if (index == null || index.book.deletedAt != null) {
                _message.value = "作品读取失败"
                _loading.value = false
                return@launch
            }
            _bookTitle.value = index.book.title
            val alive = index.chapters.filter { it.deletedAt == null }.sortedBy { it.order }
            _chapters.value = alive
            _loading.value = false
            alive.firstOrNull()?.let { if (_currentChapterId.value == null) openChapter(it.id) }
        }
    }

    fun openChapter(chapterId: String) {
        viewModelScope.launch {
            flushNow()
            val content = runCatching { store.readContent(bookId, chapterId) }.getOrDefault("")
            lastSavedText = content
            _text.value = content
            _currentChapterId.value = chapterId
            _saveState.value = SaveState.SAVED
        }
    }

    fun onTextChange(value: String) {
        _text.value = value
        if (value == lastSavedText) {
            _saveState.value = SaveState.SAVED
            return
        }
        _saveState.value = SaveState.EDITING
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(AUTO_SAVE_DELAY_MS)
            persist(value)
        }
    }

    fun flushNow() {
        saveJob?.cancel()
        saveJob = null
        val current = _text.value
        if (current == lastSavedText) return
        viewModelScope.launch { persist(current) }
    }

    private suspend fun persist(value: String) {
        val chapterId = _currentChapterId.value ?: return
        _saveState.value = SaveState.SAVING
        val chapters = runCatching { store.saveContent(bookId, chapterId, value) }.getOrNull()
        if (chapters == null) {
            _saveState.value = SaveState.FAILED
            _message.value = "保存失败，请检查存储空间"
            return
        }
        lastSavedText = value
        _chapters.value = chapters.filter { it.deletedAt == null }.sortedBy { it.order }
        _saveState.value = SaveState.SAVED
    }

    fun createChapter(onCreated: (String) -> Unit) {
        viewModelScope.launch {
            flushNow()
            val index = runCatching { store.createChapter(bookId) }.getOrNull()
            if (index == null) {
                _message.value = "新建章节失败"
                return@launch
            }
            val alive = index.chapters.filter { it.deletedAt == null }.sortedBy { it.order }
            _chapters.value = alive
            val created = alive.maxByOrNull { it.order }
            if (created != null) onCreated(created.id)
        }
    }

    fun renameChapter(chapterId: String, title: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            val index = runCatching { store.renameChapter(bookId, chapterId, title) }.getOrNull()
            if (index == null) {
                _message.value = "重命名失败"
            } else {
                _chapters.value = index.chapters.filter { it.deletedAt == null }.sortedBy { it.order }
                _bookTitle.value = index.book.title
            }
        }
    }

    /** delta 仅支持 -1（上移）/ +1（下移）。 */
    fun moveChapter(chapterId: String, delta: Int) {
        viewModelScope.launch {
            flushNow()
            val index = runCatching { store.moveChapter(bookId, chapterId, delta) }.getOrNull()
            if (index == null) {
                _message.value = if (delta < 0) "已经是第一章" else "已经是最后一章"
                return@launch
            }
            _chapters.value = index.chapters.filter { it.deletedAt == null }.sortedBy { it.order }
        }
    }

    fun trashChapter(chapterId: String) {
        viewModelScope.launch {
            saveJob?.cancel()
            saveJob = null
            val index = runCatching { store.trashChapter(bookId, chapterId) }.getOrNull()
            if (index == null) {
                _message.value = "移入回收站失败"
                return@launch
            }
            val alive = index.chapters.filter { it.deletedAt == null }.sortedBy { it.order }
            _chapters.value = alive
            _message.value = "已移入回收站"
            if (_currentChapterId.value == chapterId) {
                val next = alive.firstOrNull()
                if (next == null) {
                    _currentChapterId.value = null
                    lastSavedText = ""
                    _text.value = ""
                    _saveState.value = SaveState.SAVED
                } else {
                    openChapter(next.id)
                }
            }
        }
    }

    fun setFontSize(value: Float) {
        val coerced = value.coerceIn(SettingsStore.MIN_FONT_SIZE, SettingsStore.MAX_FONT_SIZE)
        settings.fontSizeSp = coerced
        _fontSizeSp.value = coerced
    }

    fun setLineHeight(value: Float) {
        val coerced = value.coerceIn(SettingsStore.MIN_LINE_HEIGHT, SettingsStore.MAX_LINE_HEIGHT)
        settings.lineHeightScale = coerced
        _lineHeightScale.value = coerced
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun currentWordCount(): Int = countWords(_text.value)

    companion object {
        private const val AUTO_SAVE_DELAY_MS = 600L

        fun factory(bookId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                WriterViewModel(app, bookId)
            }
        }
    }
}
