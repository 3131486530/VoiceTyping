package com.voicetyping.app.feature.reader

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.voicetyping.app.data.BookStore
import com.voicetyping.app.data.ChapterMeta
import com.voicetyping.app.data.RichBody
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 阅读页界面状态 */
data class ReaderUiState(
    val loading: Boolean = true,
    val bookTitle: String = "",
    val chapters: List<ChapterMeta> = emptyList(),
    val chapterIndex: Int = 0,
    val chapterTitle: String = "",
    val chapterId: String = "",
    val content: String = "",
    /** 当前章节的用户富文本样式，阅读模式按它还原写作页的加粗、对齐、字号缩放等样式 */
    val richBody: RichBody = RichBody(""),
    /** 首次进入或回到上次阅读的章节时恢复的页码，切章后归零 */
    val initialPage: Int = 0,
    val settings: ReaderSettings = ReaderSettings(),
    val message: String? = null,
)

/** 朗读状态：是否正在朗读、朗读页序号与句进度 */
data class ReaderTtsState(
    val speaking: Boolean = false,
    val speakingPage: Int = -1,
    val sentenceDone: Int = 0,
    val sentenceTotal: Int = 0,
)

/**
 * 阅读模式 ViewModel。
 *
 * 负责章节列表加载、当前章节正文读取、阅读偏好持久化、续读进度与朗读调度；
 * 分页由界面层按实际可用宽高计算，本类只按页序号发起朗读。
 */
class ReaderViewModel(
    application: Application,
    private val bookId: String,
    private val initialChapterId: String?,
) : AndroidViewModel(application) {

    private val store = BookStore(application)
    private val settingsStore = ReaderSettingsStore(application)
    private val progressStore = ReaderProgressStore(application)
    private val tts = ReaderTtsController(application)

    private val _state = MutableStateFlow(ReaderUiState(settings = settingsStore.load()))
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    private val _ttsState = MutableStateFlow(ReaderTtsState())
    val ttsState: StateFlow<ReaderTtsState> = _ttsState.asStateFlow()

    /** 语音引擎初始化状态，界面据此提示缺少语音包 */
    val ttsInit: StateFlow<TtsInit> = tts.init

    /** 朗读完一页后的通知，携带页序号，供界面自动翻到下一页 */
    private val _pageFinished = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val pageFinished: SharedFlow<Int> = _pageFinished.asSharedFlow()

    init {
        tts.onProgress = { done, total ->
            _ttsState.value = _ttsState.value.copy(sentenceDone = done, sentenceTotal = total)
        }
        tts.onFinished = {
            val page = _ttsState.value.speakingPage
            _ttsState.value = _ttsState.value.copy(speaking = false)
            if (page >= 0) _pageFinished.tryEmit(page)
        }
        load()
    }

    fun load() {
        viewModelScope.launch {
            val index = store.loadIndex(bookId)
            if (index == null) {
                _state.value = _state.value.copy(loading = false, message = "书籍不存在或已被删除")
                return@launch
            }
            val chapters = index.chapters.filter { it.deletedAt == null }.sortedBy { it.order }
            if (chapters.isEmpty()) {
                _state.value = _state.value.copy(
                    loading = false,
                    bookTitle = index.book.title,
                    chapters = emptyList(),
                    message = "这本书还没有章节",
                )
                return@launch
            }
            val savedChapterId = initialChapterId ?: progressStore.chapterId(bookId)
            val targetIndex = chapters.indexOfFirst { it.id == savedChapterId }.takeIf { it >= 0 } ?: 0
            _state.value = _state.value.copy(
                bookTitle = index.book.title,
                chapters = chapters,
                chapterIndex = targetIndex,
            )
            openChapter(targetIndex)
        }
    }

    fun openChapter(index: Int) {
        val current = _state.value
        val chapter = current.chapters.getOrNull(index) ?: return
        val sameChapter = current.chapters.getOrNull(current.chapterIndex)?.id == chapter.id
        val resumePage = if (sameChapter) progressStore.page(bookId) else 0
        viewModelScope.launch {
            stopSpeaking()
            val content = store.readContent(bookId, chapter.id)
            val richBody = runCatching { store.readRichBody(bookId, chapter.id) }
                .getOrElse { RichBody(content) }
            _state.value = _state.value.copy(
                loading = false,
                chapterIndex = index,
                chapterTitle = chapter.title,
                chapterId = chapter.id,
                content = content,
                richBody = richBody,
                initialPage = resumePage,
            )
            progressStore.save(bookId, chapter.id, resumePage)
        }
    }

    fun openChapterById(chapterId: String) {
        val index = _state.value.chapters.indexOfFirst { it.id == chapterId }
        if (index >= 0) openChapter(index) else stopSpeaking()
    }

    fun nextChapter(): Boolean {
        val current = _state.value
        if (current.chapterIndex + 1 >= current.chapters.size) return false
        openChapter(current.chapterIndex + 1)
        return true
    }

    fun previousChapter(): Boolean {
        val current = _state.value
        if (current.chapterIndex <= 0) return false
        openChapter(current.chapterIndex - 1)
        return true
    }

    /** 记录当前阅读位置，供下次进入时续读 */
    fun saveProgress(page: Int) {
        val current = _state.value
        val chapter = current.chapters.getOrNull(current.chapterIndex) ?: return
        progressStore.save(bookId, chapter.id, page)
    }

    fun updateSettings(settings: ReaderSettings) {
        settingsStore.save(settings)
        _state.value = _state.value.copy(settings = settings)
    }

    fun prepareSpeech() {
        tts.prepare()
    }

    /**
     * 重读当前章节正文与样式，不改变章节、页码与朗读状态。
     *
     * 从阅读页跳到写作页改完段落再返回时调用，让阅读页拿到最新正文。
     */
    fun reloadChapterContent() {
        val current = _state.value
        val chapter = current.chapters.getOrNull(current.chapterIndex) ?: return
        viewModelScope.launch {
            val content = store.readContent(bookId, chapter.id)
            val richBody = runCatching { store.readRichBody(bookId, chapter.id) }
                .getOrElse { RichBody(content) }
            if (content == current.content && richBody == current.richBody) return@launch
            _state.value = _state.value.copy(content = content, richBody = richBody)
        }
    }

    /** 朗读单个段落，不参与整页续读，读完不会自动翻页 */
    fun speakParagraph(text: String) {
        speakPage(text, -1)
    }

    /** 朗读指定页文本，[page] 为该页在当前章节中的序号 */
    fun speakPage(text: String, page: Int) {
        val current = _state.value
        if (text.isBlank()) return
        tts.prepare()
        _ttsState.value = ReaderTtsState(
            speaking = true,
            speakingPage = page,
            sentenceDone = 0,
            sentenceTotal = 0,
        )
        tts.speak(text, current.settings.speechRate)
    }

    fun stopSpeaking() {
        tts.stop()
        _ttsState.value = ReaderTtsState()
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }

    override fun onCleared() {
        tts.release()
        super.onCleared()
    }

    companion object {
        fun factory(bookId: String, chapterId: String?): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                ReaderViewModel(app, bookId, chapterId)
            }
        }
    }
}