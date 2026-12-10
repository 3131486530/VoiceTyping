package com.voicetyping.app.feature.writer

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.voicetyping.app.data.BackupRecord
import com.voicetyping.app.data.BackupStore
import com.voicetyping.app.data.BookStore
import com.voicetyping.app.data.ChapterMeta
import com.voicetyping.app.data.ChapterWordCountStore
import com.voicetyping.app.data.WritingStatsStore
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
    private val statsStore = WritingStatsStore(app)
    private val chapterWordStore = ChapterWordCountStore(app)
    private val backupStore = BackupStore(app)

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

    private val _history = MutableStateFlow<List<BackupRecord>>(emptyList())
    val history: StateFlow<List<BackupRecord>> = _history.asStateFlow()

    private val _historyLoading = MutableStateFlow(false)
    val historyLoading: StateFlow<Boolean> = _historyLoading.asStateFlow()

    private val _autoBackupEnabled = MutableStateFlow(backupStore.autoBackupEnabled)
    val autoBackupEnabled: StateFlow<Boolean> = _autoBackupEnabled.asStateFlow()

    private val _previewPath = MutableStateFlow<String?>(null)
    val previewPath: StateFlow<String?> = _previewPath.asStateFlow()

    private val _previewContent = MutableStateFlow<String?>(null)
    val previewContent: StateFlow<String?> = _previewContent.asStateFlow()

    private val _fontSizeSp = MutableStateFlow(settings.fontSizeSp)
    val fontSizeSp: StateFlow<Float> = _fontSizeSp.asStateFlow()

    private val _lineHeightScale = MutableStateFlow(settings.lineHeightScale)
    val lineHeightScale: StateFlow<Float> = _lineHeightScale.asStateFlow()

    private var saveJob: Job? = null
    private var backupJob: Job? = null
    private var lastSavedText: String = ""

    /** 待落盘的键盘输入字数与码字时长，保存成功时一并写入统计 */
    private var pendingTypedChars = 0
    private var pendingDurationMillis = 0L
    private var lastInputAt = 0L

    init {
        load()
        startBackupLoop()
        viewModelScope.launch {
            try {
                backupStore.cleanupExpired()
            } catch (ignored: Exception) {
                // 清理失败不影响写作，下次启动再试
            }
        }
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
            val previousChapterId = _currentChapterId.value
            if (previousChapterId != null && previousChapterId != chapterId) {
                // 切章前把旧章节的最终内容落盘，并留一份历史版本
                savePending()
                backupIfChanged(previousChapterId, _text.value)
            }
            val content = runCatching { store.readContent(bookId, chapterId) }.getOrDefault("")
            lastSavedText = content
            _text.value = content
            _currentChapterId.value = chapterId
            _saveState.value = SaveState.SAVED
        }
    }

    fun onTextChange(value: String) {
        val previous = _text.value
        _text.value = value
        trackTyping(previous, value)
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

    /**
     * 记录输入节奏：长度增加 1..64 视为键盘输入（更长的插入按粘贴处理），
     * 两次输入间隔不超过空闲判定时间才计入码字时长。
     */
    private fun trackTyping(previous: String, current: String) {
        val now = SystemClock.elapsedRealtime()
        val inserted = current.length - previous.length
        if (inserted in 1..64) pendingTypedChars += inserted
        if (lastInputAt > 0L) {
            val gap = now - lastInputAt
            val limit = settings.statsIdleThresholdSeconds * 1000L
            if (gap in 1..limit) pendingDurationMillis += gap
        }
        lastInputAt = now
    }

    /** 把本次保存产生的字数增量与时长写入统计与今日章节字数。 */
    private fun recordStats(value: String) {
        val chapterId = _currentChapterId.value ?: return
        val totalDelta = countWords(value) - countWords(lastSavedText)
        val typed = pendingTypedChars
        val seconds = (pendingDurationMillis / 1000L).toInt()
        pendingTypedChars = 0
        pendingDurationMillis -= seconds * 1000L
        if (totalDelta == 0 && typed == 0 && seconds == 0) return
        runCatching {
            statsStore.recordWordsAdded(bookId, totalDelta, typed)
            statsStore.addDuration(bookId, seconds)
            val title = _chapters.value.firstOrNull { it.id == chapterId }?.title.orEmpty()
            chapterWordStore.record(chapterId, title, totalDelta)
        }.onFailure { /* 统计写入失败不影响正文保存 */ }
    }

    fun flushNow() {
        saveJob?.cancel()
        saveJob = null
        viewModelScope.launch { savePending() }
    }

    /** 把待保存的正文写入磁盘，供切章、返回书架等时机复用 */
    private suspend fun savePending() {
        val current = _text.value
        if (current == lastSavedText) return
        persist(current)
    }

    private suspend fun persist(value: String, countStats: Boolean = true) {
        val chapterId = _currentChapterId.value ?: return
        _saveState.value = SaveState.SAVING
        val chapters = runCatching { store.saveContent(bookId, chapterId, value) }.getOrNull()
        if (chapters == null) {
            _saveState.value = SaveState.FAILED
            _message.value = "保存失败，请检查存储空间"
            return
        }
        if (countStats) recordStats(value)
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

    // ---- 历史版本 ----

    /** 刷新当前章节的历史版本列表 */
    fun refreshHistory() {
        val chapterId = _currentChapterId.value ?: return
        viewModelScope.launch {
            _historyLoading.value = true
            _history.value = runCatching { backupStore.list(bookId, chapterId) }.getOrDefault(emptyList())
            _historyLoading.value = false
        }
    }

    /**
     * 用某份备份替换当前章节正文。
     *
     * 恢复前的正文会先存一份备份，避免恢复本身成为不可逆操作；
     * 恢复不计入码字统计，否则回滚会把当日字数带成负数。
     */
    fun restoreBackup(record: BackupRecord) {
        val chapterId = _currentChapterId.value ?: return
        viewModelScope.launch {
            val content = backupStore.read(record.filePath)
            if (content == null) {
                _message.value = "备份文件已丢失或无法读取，无法恢复"
                refreshHistory()
                return@launch
            }
            saveJob?.cancel()
            saveJob = null
            if (_text.value.isNotBlank() && _text.value != content) {
                try {
                    backupStore.save(bookId, chapterId, _text.value)
                } catch (ignored: Exception) {
                    // 备份失败不影响正文保存
                }
            }
            _text.value = content
            _saveState.value = SaveState.EDITING
            persist(content, countStats = false)
            if (_saveState.value == SaveState.FAILED) {
                _message.value = "恢复历史版本失败：保存失败，请检查存储空间"
            }
            _previewPath.value = null
            _previewContent.value = null
            _history.value = runCatching { backupStore.list(bookId, chapterId) }.getOrDefault(emptyList())
        }
    }

    /** 展开或收起某份备份的正文预览，同一份再点一次即收起 */
    fun togglePreview(record: BackupRecord) {
        if (_previewPath.value == record.filePath) {
            _previewPath.value = null
            _previewContent.value = null
            return
        }
        _previewPath.value = record.filePath
        _previewContent.value = null
        viewModelScope.launch {
            val content = backupStore.read(record.filePath)
            if (_previewPath.value == record.filePath) {
                _previewContent.value = content
            }
        }
    }

    fun deleteBackup(record: BackupRecord) {
        val chapterId = _currentChapterId.value ?: return
        viewModelScope.launch {
            val removed = backupStore.delete(record.filePath)
            if (!removed) {
                _message.value = "删除备份失败，文件可能已被占用或已不存在"
            }
            _history.value = runCatching { backupStore.list(bookId, chapterId) }.getOrDefault(emptyList())
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        backupStore.autoBackupEnabled = enabled
        _autoBackupEnabled.value = enabled
        if (!enabled) return
        val chapterId = _currentChapterId.value ?: return
        viewModelScope.launch { backupIfChanged(chapterId, _text.value) }
    }

    private fun startBackupLoop() {
        backupJob?.cancel()
        backupJob = viewModelScope.launch {
            while (true) {
                delay(backupStore.backupIntervalMinutes * 60_000L)
                if (!backupStore.autoBackupEnabled) continue
                val chapterId = _currentChapterId.value ?: continue
                // 正文还在保存中就先跳过这一轮，避免备份到半截内容
                if (_saveState.value != SaveState.SAVED) continue
                backupIfChanged(chapterId, _text.value)
            }
        }
    }

    private suspend fun backupIfChanged(chapterId: String, content: String) {
        if (content.isBlank()) return
        if (!backupStore.autoBackupEnabled) return
        try {
            backupStore.save(bookId, chapterId, content)
        } catch (ignored: Exception) {
            // 备份失败不影响正文保存
        }
    }

    override fun onCleared() {
        backupJob?.cancel()
        super.onCleared()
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
