package com.voicetyping.app.feature.writer

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.voicetyping.app.data.BookStore
import com.voicetyping.app.data.ChapterMeta
import com.voicetyping.app.data.ChapterWordCountStore
import com.voicetyping.app.data.RichBody
import com.voicetyping.app.data.RichSpan
import com.voicetyping.app.data.WritingStatsStore
import com.voicetyping.app.data.SettingsStore
import com.voicetyping.app.data.countWords
import com.voicetyping.app.data.sync.SyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class SaveState { SAVED, EDITING, SAVING, FAILED }

class WriterViewModel(
    app: Application,
    private val bookId: String,
    /** 指定要打开的章节，为空时打开第一章；阅读页长按编辑时按段落所属章节进入 */
    private val initialChapterId: String? = null,
) : AndroidViewModel(app) {

    private val store = BookStore(app)
    private val settings = SettingsStore(app)
    private val statsStore = WritingStatsStore(app)
    private val chapterWordStore = ChapterWordCountStore(app)

    private val _bookTitle = MutableStateFlow("")
    val bookTitle: StateFlow<String> = _bookTitle.asStateFlow()

    private val _chapters = MutableStateFlow<List<ChapterMeta>>(emptyList())
    val chapters: StateFlow<List<ChapterMeta>> = _chapters.asStateFlow()

    private val _currentChapterId = MutableStateFlow<String?>(null)
    val currentChapterId: StateFlow<String?> = _currentChapterId.asStateFlow()

    private val _text = MutableStateFlow("")
    val text: StateFlow<String> = _text.asStateFlow()

    /** 当前章节的富文本快照（正文 + 用户样式），保存与切章都以它为准。 */
    private val _richBody = MutableStateFlow(RichBody(""))
    val richBody: StateFlow<RichBody> = _richBody.asStateFlow()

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
    private var lastSavedSpans: List<RichSpan> = emptyList()

    /** 待落盘的键盘输入字数与码字时长，保存成功时一并写入统计 */
    private var pendingTypedChars = 0
    private var pendingDurationMillis = 0L
    private var lastInputAt = 0L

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
            val target = initialChapterId
                ?.let { id -> alive.firstOrNull { it.id == id } }
                ?: alive.firstOrNull()
            target?.let { if (_currentChapterId.value == null) openChapter(it.id) }
        }
    }

    fun openChapter(chapterId: String) {
        viewModelScope.launch {
            val previousChapterId = _currentChapterId.value
            if (previousChapterId != null && previousChapterId != chapterId) {
                // 切章前把旧章节的最终内容落盘
                savePending()
            }
            val loaded = runCatching { store.readRichBody(bookId, chapterId) }
                .getOrDefault(RichBody(""))
            val content = normalizeBody(loaded.text)
            // 正文归一化改过字符就得丢弃样式区间，宁可退化纯文本也不能错位。
            val body = if (content == loaded.text) loaded else RichBody(content)
            lastSavedText = content
            _text.value = content
            _richBody.value = body
            _currentChapterId.value = chapterId
            _saveState.value = SaveState.SAVED
        }
    }

    /** 正文与样式一起提交；只改样式（加粗、改色）也会触发自动保存。 */
    fun onBodyChange(body: RichBody) {
        val previous = _text.value
        _text.value = body.text
        _richBody.value = body
        trackTyping(previous, body.text)
        if (body.text == lastSavedText && body.spans == lastSavedSpans) {
            _saveState.value = SaveState.SAVED
            return
        }
        _saveState.value = SaveState.EDITING
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(AUTO_SAVE_DELAY_MS)
            persist(body)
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
        val body = _richBody.value
        if (body.text == lastSavedText && body.spans == lastSavedSpans) return
        persist(body)
    }

    private suspend fun persist(body: RichBody, countStats: Boolean = true) {
        val chapterId = _currentChapterId.value ?: return
        _saveState.value = SaveState.SAVING
        val chapters = runCatching { store.saveRichBody(bookId, chapterId, body) }.getOrNull()
        if (chapters == null) {
            _saveState.value = SaveState.FAILED
            _message.value = "保存失败，请检查存储空间"
            return
        }
        if (countStats) recordStats(body.text)
        lastSavedText = body.text
        lastSavedSpans = body.spans
        _chapters.value = chapters.filter { it.deletedAt == null }.sortedBy { it.order }
        _saveState.value = SaveState.SAVED
        // 连续写作时该请求会被同名替换，只在停笔后统一触发一次后台同步。
        SyncScheduler.scheduleAfterEdit(getApplication<Application>())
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

    /** 拖拽排序：移动到 targetIndex（0 基）。 */
    fun moveChapterTo(chapterId: String, targetIndex: Int) {
        viewModelScope.launch {
            flushNow()
            val index = runCatching { store.moveChapterTo(bookId, chapterId, targetIndex) }.getOrNull()
            if (index == null) {
                _message.value = "调整章节顺序失败"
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
                    lastSavedSpans = emptyList()
                    _text.value = ""
                    _richBody.value = RichBody("")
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

    /**
     * 正文归一：把 Windows 换行统一成 \n，并剥掉行首的全角空格。
     *
     * 旧版本曾用两个全角空格表达段首缩进，这些字符留在正文里就变成"可以被退格删掉、
     * 删掉后再也回不来"的假缩进；换行里残留的 \r 还会让编辑器 buffer 与外部文本长期
     * 不相等，触发整篇替换把光标顶到文末，表现成回车或输入后跳到下面某一行。
     */
    private fun normalizeBody(raw: String): String {
        if (raw.isEmpty()) return raw
        val unified = raw.replace("\r\n", "\n").replace('\r', '\n')
        if (!unified.contains('\u3000')) return unified
        return unified.split('\n').joinToString("\n") { line ->
            var i = 0
            while (i < line.length && line[i] == '\u3000') i++
            if (i == 0) line else line.substring(i)
        }
    }

    /**
     * 扫描全书章节，返回命中敏感词的章节结果。
     *
     * 无词库时直接返回空列表；单章读取失败会被跳过，不影响其余章节。
     */
    suspend fun scanSensitiveWords(words: List<String>): List<SensitiveWordResult> {
        if (words.isEmpty()) return emptyList()
        val targets = _chapters.value.filter { it.deletedAt == null }.sortedBy { it.order }
        return withContext(Dispatchers.IO) {
            targets.mapNotNull { chapter ->
                val content = runCatching { store.readContent(bookId, chapter.id) }
                    .getOrNull()
                    .orEmpty()
                if (content.isEmpty()) return@mapNotNull null
                val hits = scanSensitiveContent(content, words)
                if (hits.isEmpty()) {
                    null
                } else {
                    SensitiveWordResult(
                        chapterId = chapter.id,
                        title = chapter.title,
                        order = chapter.order,
                        totalMatches = hits.sumOf { it.matchCount },
                        hits = hits,
                    )
                }
            }
        }
    }

    companion object {
        private const val AUTO_SAVE_DELAY_MS = 600L

        fun factory(
            bookId: String,
            chapterId: String? = null,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                WriterViewModel(app, bookId, chapterId)
            }
        }
    }
}
