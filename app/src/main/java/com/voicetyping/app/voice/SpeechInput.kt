package com.voicetyping.app.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** 语音输入状态。 */
enum class SpeechStatus {
    IDLE,
    LISTENING,
}

/**
 * 包一层系统 SpeechRecognizer：按住按钮连续听写，识别到的成句结果回调给上层插入正文。
 *
 * 识别服务在部分机型上是缺失的（尤其是无 Google 服务的国行设备），此时
 * [SpeechRecognizer.isRecognitionAvailable] 返回 false，用 [errorMessage] 提示用户。
 */
@Stable
class SpeechInputController internal constructor(
    context: Context,
    private val onFinalResult: (String) -> Unit,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var restartScheduled = false
    private var consecutiveErrors = 0
    private var listening = false

    var status by mutableStateOf(SpeechStatus.IDLE)
        private set

    var partialText by mutableStateOf("")
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    fun clearError() {
        errorMessage = null
    }

    fun toggle() {
        if (listening) stop() else start()
    }

    fun start() {
        if (listening) return
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            errorMessage = "当前设备没有可用的语音识别服务，请先在系统设置里安装语音输入服务"
            return
        }
        listening = true
        consecutiveErrors = 0
        partialText = ""
        errorMessage = null
        status = SpeechStatus.LISTENING
        listen()
    }

    fun stop() {
        listening = false
        restartScheduled = false
        mainHandler.removeCallbacksAndMessages(null)
        status = SpeechStatus.IDLE
        partialText = ""
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
            // 识别器可能已失效，忽略
        }
    }

    fun release() {
        listening = false
        restartScheduled = false
        mainHandler.removeCallbacksAndMessages(null)
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
            // 识别器可能已失效，忽略
        }
        recognizer = null
        status = SpeechStatus.IDLE
        partialText = ""
    }

    private fun listen() {
        val recognizer = ensureRecognizer()
        runCatching { recognizer.startListening(buildIntent()) }
            .onFailure {
                listening = false
                status = SpeechStatus.IDLE
                errorMessage = "语音识别启动失败：${it.message ?: "未知错误"}"
            }
    }

    private fun scheduleRestart() {
        if (!listening || restartScheduled) return
        restartScheduled = true
        mainHandler.postDelayed({
            restartScheduled = false
            if (listening) listen()
        }, RESTART_DELAY_MS)
    }

    private fun ensureRecognizer(): SpeechRecognizer {
        recognizer?.let { return it }
        val created = SpeechRecognizer.createSpeechRecognizer(appContext)
        created.setRecognitionListener(recognitionListener)
        recognizer = created
        return created
    }

    private fun buildIntent(): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, LANGUAGE)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
        }

    private fun firstResult(results: Bundle?): String =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            partialText = ""
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) = Unit

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() = Unit

        override fun onError(error: Int) {
            if (!listening) return
            val transient = error == SpeechRecognizer.ERROR_NO_MATCH ||
                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            if (transient && consecutiveErrors < MAX_CONSECUTIVE_ERRORS) {
                consecutiveErrors += 1
                scheduleRestart()
                return
            }
            listening = false
            status = SpeechStatus.IDLE
            partialText = ""
            errorMessage = describeError(error)
        }

        override fun onResults(results: Bundle?) {
            val text = firstResult(results).trim()
            consecutiveErrors = 0
            partialText = ""
            if (text.isNotEmpty()) {
                onFinalResult(text)
            }
            if (listening) scheduleRestart() else status = SpeechStatus.IDLE
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = firstResult(partialResults).trim()
            if (text.isNotEmpty()) partialText = text
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun describeError(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "麦克风读取失败，请检查是否被其他应用占用"
        SpeechRecognizer.ERROR_CLIENT -> "语音识别客户端异常，请重试"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "没有麦克风权限，无法语音输入"
        SpeechRecognizer.ERROR_NETWORK -> "网络异常，语音识别需要联网"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "网络超时，请稍后重试"
        SpeechRecognizer.ERROR_NO_MATCH -> "没有听清，请再说一次"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "语音识别正忙，请稍后再试"
        SpeechRecognizer.ERROR_SERVER -> "识别服务无响应，请稍后重试"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "没有检测到声音，已停止"
        else -> "语音识别失败（错误码 $error）"
    }

    private companion object {
        const val LANGUAGE = "zh-CN"
        const val RESTART_DELAY_MS = 250L
        const val MAX_CONSECUTIVE_ERRORS = 3
    }
}

/** 在 Compose 中持有 [SpeechInputController]，随组合销毁释放系统识别器。 */
@Composable
fun rememberSpeechInput(onFinalResult: (String) -> Unit): SpeechInputController {
    val context = LocalContext.current
    val latestResult by rememberUpdatedState(onFinalResult)
    val controller = remember(context) {
        SpeechInputController(context) { text -> latestResult(text) }
    }
    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    return controller
}