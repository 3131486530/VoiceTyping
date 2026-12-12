package com.voicetyping.app.feature.writer

import android.content.Context
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.Layout
import android.text.TextWatcher
import android.util.TypedValue
import android.view.ActionMode
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.voicetyping.app.feature.richtext.TextTint

/**
 * 章节正文编辑区：AndroidView 包一个原生 EditText。
 *
 * 换成原生的唯一目的是排版性能：EditText 底下是 DynamicLayout，正文变化时只重排
 * 受影响的那一段；Compose 的 BasicTextField 只有一个 MultiParagraph，改一个字要重排全篇，
 * 长章节连续输入就卡在排版上，和样式计算、上报去抖都没关系。
 *
 * 为了不降体验，这里把原来 Compose 输入事务里做的事全部搬了过来：
 * 回车跳出符号对 / 有序列表接序 / 新行补段首缩进 / 自动替换 / 段首放大 / 高亮 / 用户样式。
 */
@Composable
internal fun NativeBodyEditor(
    handle: ChapterEditorHandle,
    fontSizeSp: Float,
    lineHeightScale: Float,
    letterSpacingSp: Float,
    textColorArgb: Int,
    cursorColorArgb: Int,
    pairSymbols: List<PunctuationSymbol>,
    pairJumpEnabled: Boolean,
    firstLineIndentEnabled: Boolean,
    autoReplaceEnabled: Boolean,
    replacementRules: List<TextReplacementRule>,
    leadOffsets: List<Int>,
    leadEnabled: Boolean,
    leadScale: Float,
    tints: List<TextTint>,
    onTextChanged: (String) -> Unit,
    onSelectionChanged: () -> Unit,
    onScrollChanged: (scrollY: Int, maxScroll: Int) -> Unit,
    onContentHeightChanged: () -> Unit,
    onFocusFirst: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 回调与最新参数走 rememberUpdatedState：TextWatcher 只装一次，但每次都要读最新值
    val currentOnTextChanged by rememberUpdatedState(onTextChanged)
    val currentOnSelectionChanged by rememberUpdatedState(onSelectionChanged)
    val currentOnScrollChanged by rememberUpdatedState(onScrollChanged)
    val currentOnContentHeightChanged by rememberUpdatedState(onContentHeightChanged)
    val currentSymbols by rememberUpdatedState(pairSymbols)
    val currentRules by rememberUpdatedState(replacementRules)
    val currentAutoReplace by rememberUpdatedState(autoReplaceEnabled)
    val currentPairJump by rememberUpdatedState(pairJumpEnabled)
    val currentIndent by rememberUpdatedState(firstLineIndentEnabled)
    val currentLeadOffsets by rememberUpdatedState(leadOffsets)
    val currentLeadEnabled by rememberUpdatedState(leadEnabled)
    val currentLeadScale by rememberUpdatedState(leadScale)
    val currentTints by rememberUpdatedState(tints)

    // 样式参数变了才重建自动层 span，避免每次重组都遍历一遍
    val styleKey = remember(leadOffsets, leadEnabled, leadScale, tints) {
        StyleKey(leadOffsets, leadEnabled, leadScale, tints)
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            ChapterEditText(context).apply {
                configureBase(
                    fontSizeSp = fontSizeSp,
                    lineHeightScale = lineHeightScale,
                    letterSpacingSp = letterSpacingSp,
                    textColorArgb = textColorArgb,
                    cursorColorArgb = cursorColorArgb,
                )
                handle.attach(this)
                setupWatcher(
                    onText = { currentOnTextChanged(it) },
                    handle = handle,
                    symbols = { currentSymbols },
                    pairJump = { currentPairJump },
                    indentEnabled = { currentIndent },
                    autoReplace = { currentAutoReplace },
                    rules = { currentRules },
                    refreshStyle = { view, editable ->
                        handle.syncFromEditor()
                        handle.refreshAutoStyle(
                            leadOffsets = currentLeadOffsets,
                            tints = currentTints,
                            leadEnabled = currentLeadEnabled,
                            leadScale = currentLeadScale,
                        )
                        view.invalidate()
                    },
                )
                selectionListener = {
                    handle.syncSelection()
                    currentOnSelectionChanged()
                }
                onScroll = { scrollY, maxScroll -> currentOnScrollChanged(scrollY, maxScroll) }
                onLayoutChanged = { currentOnContentHeightChanged() }
                post {
                    setSelection((text?.length ?: 0))
                    requestFocus()
                }
            }
        },
        update = { view ->
            // 排版参数（字号、行高、颜色、光标色）变化时就地刷新，不重建视图
            view.applyTypography(
                fontSizeSp = fontSizeSp,
                lineHeightScale = lineHeightScale,
                letterSpacingSp = letterSpacingSp,
                textColorArgb = textColorArgb,
                cursorColorArgb = cursorColorArgb,
            )
            val editable = view.text ?: return@AndroidView
            // 自动层只在参数真的变了时重建：输入路径上已经由 TextWatcher 重建过一次
            if (view.styleKey != styleKey) {
                view.styleKey = styleKey
                handle.syncFromEditor()
                handle.refreshAutoStyle(
                    leadOffsets = leadOffsets,
                    tints = tints,
                    leadEnabled = leadEnabled,
                    leadScale = leadScale,
                )
                view.invalidate()
            }
            if (editable.isEmpty()) {
                // 空章节一进来就补段首缩进，保证起笔不是顶格
                if (firstLineIndentEnabled && handle.text.isEmpty()) {
                    view.post { handle.ensureParagraphIndent() }
                }
            }
        },
    )

    DisposableEffect(handle) {
        onFocusFirst()
        onDispose { }
    }
}

internal data class StyleKey(
    val leadOffsets: List<Int>,
    val leadEnabled: Boolean,
    val leadScale: Float,
    val tints: List<TextTint>,
)

/** 原生编辑框：把选区、滚动、布局变化回调出去，供 Compose 侧画浮层与滚动条。 */
internal class ChapterEditText(context: Context) : EditText(context) {
    var selectionListener: (() -> Unit)? = null
    var onScroll: ((scrollY: Int, maxScroll: Int) -> Unit)? = null
    var onLayoutChanged: (() -> Unit)? = null
    var styleKey: StyleKey? = null

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        selectionListener?.invoke()
    }

    override fun onScrollChanged(horiz: Int, vert: Int, oldHoriz: Int, oldVert: Int) {
        super.onScrollChanged(horiz, vert, oldHoriz, oldVert)
        onScroll?.invoke(vert, computeMaxScroll())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        onLayoutChanged?.invoke()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) onLayoutChanged?.invoke()
    }

    fun computeMaxScroll(): Int {
        val l = layout ?: return 0
        return (l.height + paddingTop + paddingBottom - height).coerceAtLeast(0)
    }
}

private fun EditText.configureBase(
    fontSizeSp: Float,
    lineHeightScale: Float,
    letterSpacingSp: Float,
    textColorArgb: Int,
    cursorColorArgb: Int,
) {
    background = null
    includeFontPadding = false
    gravity = Gravity.TOP or Gravity.START
    inputType = InputType.TYPE_CLASS_TEXT or
        InputType.TYPE_TEXT_FLAG_MULTI_LINE or
        InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI
    setSingleLine(false)
    isVerticalScrollBarEnabled = false
    isHorizontalScrollBarEnabled = false
    isScrollbarFadingEnabled = true
    // 中文正文逐字可断行：SIMPLE 策略断行结果一致，但省掉整套断词分析
    breakStrategy = Layout.BREAK_STRATEGY_SIMPLE
    hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
    setPadding(0, 0, 0, 0)
    importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
    // 系统选择菜单由自定义格式条代替，这里不让两套菜单同时浮在选区上
    customSelectionActionModeCallback = object : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode?, menu: Menu?): Boolean = false
        override fun onPrepareActionMode(mode: ActionMode?, menu: Menu?): Boolean = false
        override fun onActionItemClicked(mode: ActionMode?, item: MenuItem?): Boolean = false
        override fun onDestroyActionMode(mode: ActionMode?) = Unit
    }
    applyTypography(fontSizeSp, lineHeightScale, letterSpacingSp, textColorArgb, cursorColorArgb)
}

private fun EditText.applyTypography(
    fontSizeSp: Float,
    lineHeightScale: Float,
    letterSpacingSp: Float,
    textColorArgb: Int,
    cursorColorArgb: Int,
) {
    val sizePx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        fontSizeSp,
        resources.displayMetrics,
    )
    if (kotlin.math.abs(textSize - sizePx) > 0.01f) setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp)
    val extra = 0f
    val multiplier = lineHeightScale.coerceIn(0.8f, 3.0f)
    if (kotlin.math.abs(lineSpacingMultiplier - multiplier) > 0.001f || lineSpacingExtra != extra) {
        setLineSpacing(extra, multiplier)
    }
    val letterEm = if (fontSizeSp > 0f) letterSpacingSp / fontSizeSp else 0f
    if (kotlin.math.abs(letterSpacing - letterEm) > 0.0001f) setLetterSpacing(letterEm)
    if (currentTextColor != textColorArgb) setTextColor(textColorArgb)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        textCursorDrawable?.setTint(cursorColorArgb)
        highlightColor = (cursorColorArgb and 0x00FFFFFF) or 0x33000000
    }
}

/**
 * 装一次 TextWatcher，之后所有编辑增强都在这里落地。
 *
 * 顺序和 Compose 版一致：回车增强（符号对跳出 / 列表接序 / 补缩进）先做，
 * 自动替换后做，最后刷新自动层样式并向上报一次正文。
 * handling 用来挡住自己改写正文时引发的重入。
 */
private fun EditText.setupWatcher(
    onText: (String) -> Unit,
    handle: ChapterEditorHandle,
    symbols: () -> List<PunctuationSymbol>,
    pairJump: () -> Boolean,
    indentEnabled: () -> Boolean,
    autoReplace: () -> Boolean,
    rules: () -> List<TextReplacementRule>,
    refreshStyle: (EditText, Editable) -> Unit,
) {
    val handler = HandlerFlag()
    addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            val editable = s as? Editable ?: return
            val composingStart = BaseInputConnection.getComposingSpanStart(editable)
            val composingEnd = BaseInputConnection.getComposingSpanEnd(editable)
            handle.setComposing(
                composingStart != -1 && composingEnd != -1 && composingStart != composingEnd,
            )
        }

        override fun afterTextChanged(s: Editable?) {
            val editable = s ?: return
            if (handle.suppressReport) {
                handle.syncFromEditor()
                refreshStyle(this@setupWatcher, editable)
                return
            }
            if (handler.busy) return
            handler.busy = true
            try {
                val before = handle.previousText
                if (before != editable.toString()) {
                    // 回车增强：只有长度变化 1~2 才可能是回车，其余按键直接跳过
                    val entered = handle.applySmartEnter(
                        before = before,
                        symbols = symbols(),
                        pairJump = pairJump(),
                        indentEnabled = indentEnabled(),
                    )
                    if (!entered && autoReplace()) {
                        handle.applyAutoReplace(before, rules())
                    }
                }
                handle.syncFromEditor()
                refreshStyle(this@setupWatcher, editable)
                handle.previousText = editable.toString()
            } finally {
                handler.busy = false
            }
            onText(handle.text)
        }
    })
}

private class HandlerFlag {
    var busy: Boolean = false
}