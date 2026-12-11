package com.voicetyping.app.feature.reader

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 语音引擎初始化状态 */
enum class TtsInit { Idle, Initializing, Ready, Failed }

/**
 * 阅读模式朗读控制器。
 *
 * 依赖系统 TextToSpeech 引擎，按句切分后逐句入队朗读，
 * 通过 [onProgress] 与 [onFinished] 把进度回传给页面，用于高亮句子与自动翻页。
 */
class ReaderTtsController(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var engine: TextToSpeech? = null
    private var sentences: List<String> = emptyList()

    /** 引擎尚未就绪时暂存待朗读文本，初始化完成后自动开播 */
    private var pendingText: String? = null

    /** 与待朗读文本配套的语速 */
    private var pendingRate: Float = 1.0f

    private val _init = MutableStateFlow(TtsInit.Idle)
    val init: StateFlow<TtsInit> = _init.asStateFlow()

    /** 朗读进度回调：已读完句数、总句数（主线程） */
    var onProgress: ((done: Int, total: Int) -> Unit)? = null

    /** 整段朗读结束回调（主线程） */
    var onFinished: (() -> Unit)? = null

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            val index = utteranceId?.removePrefix(UTTERANCE_PREFIX)?.toIntOrNull() ?: return
            if (index >= sentences.size - 1) {
                mainHandler.post { onFinished?.invoke() }
            } else {
                val done = index + 1
                val total = sentences.size
                mainHandler.post { onProgress?.invoke(done, total) }
            }
        }

        /** 旧版回调为抽象方法，必须实现；内部统一转交新回调处理 */
        @Suppress("OVERRIDE_DEPRECATION")
        override fun onError(utteranceId: String?) {
            onError(utteranceId, TextToSpeech.ERROR)
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            mainHandler.post { onFinished?.invoke() }
        }
    }

    fun prepare() {
        if (engine != null) return
        _init.value = TtsInit.Initializing
        engine = TextToSpeech(appContext) { status ->
            val tts = engine
            if (status == TextToSpeech.SUCCESS && tts != null) {
                val language = tts.setLanguage(Locale.CHINA)
                if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
                    pendingText = null
                    _init.value = TtsInit.Failed
                } else {
                    tts.setOnUtteranceProgressListener(listener)
                    _init.value = TtsInit.Ready
                    val waiting = pendingText
                    if (waiting != null) {
                        pendingText = null
                        speak(waiting, pendingRate)
                    }
                }
            } else {
                pendingText = null
                _init.value = TtsInit.Failed
            }
        }
    }

    /** 从 [text] 的第一句开始朗读；[speechRate] 为 0.5~2.0 倍速 */
    fun speak(text: String, speechRate: Float) {
        val rate = speechRate.coerceIn(0.5f, 2.0f)
        if (_init.value != TtsInit.Ready) {
            pendingText = text
            pendingRate = rate
            prepare()
            return
        }
        val tts = engine ?: return
        tts.stop()
        tts.setSpeechRate(rate)
        sentences = splitSentences(text)
        if (sentences.isEmpty()) {
            onFinished?.invoke()
            return
        }
        sentences.forEachIndexed { index, sentence ->
            val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            tts.speak(sentence, mode, null, UTTERANCE_PREFIX + index)
        }
    }

    fun stop() {
        pendingText = null
        sentences = emptyList()
        engine?.stop()
    }

    fun release() {
        sentences = emptyList()
        engine?.stop()
        engine?.shutdown()
        engine = null
        _init.value = TtsInit.Idle
    }

    /** 按中文句读与换行切句，超长句按逗号继续拆分，避免单次朗读过长 */
    private fun splitSentences(text: String): List<String> {
        val result = ArrayList<String>()
        val buffer = StringBuilder()
        for (ch in text) {
            if (ch == '\n') {
                appendSentence(result, buffer)
                continue
            }
            buffer.append(ch)
            if (ch in BREAK_CHARS) appendSentence(result, buffer)
        }
        appendSentence(result, buffer)
        return result
    }

    private fun appendSentence(result: MutableList<String>, buffer: StringBuilder) {
        val sentence = buffer.toString().trim()
        buffer.setLength(0)
        if (sentence.isEmpty()) return
        if (sentence.length <= MAX_SENTENCE_LENGTH) {
            result.add(sentence)
            return
        }
        var start = 0
        while (start < sentence.length) {
            val end = (start + MAX_SENTENCE_LENGTH).coerceAtMost(sentence.length)
            result.add(sentence.substring(start, end))
            start = end
        }
    }

    companion object {
        private const val UTTERANCE_PREFIX = "reader-"
        private const val MAX_SENTENCE_LENGTH = 200
        private val BREAK_CHARS = charArrayOf('。', '！', '？', '；', '…')
    }
}