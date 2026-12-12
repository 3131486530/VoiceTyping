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
import java.io.File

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
    leadEnabled: Boolean,
    leadScale: Float,
    highlightGroups: List<HighlightGroup>,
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
    // 样式参数变了才重建自动层 span。注意这里**不含正文**：正文变化由 TextWatcher
    // 按段落增量重建，不再让 Compose 每键重算整章的高亮与句首放大。
    val styleKey = remember(leadEnabled, leadScale, highlightGroups) {
        StyleKey(leadEnabled, leadScale, highlightGroups)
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
                    refreshStyle = { view, changeStart ->
                        handle.syncFromEditor()
                        // 着色只是视觉层：它抛异常绝不能带走输入事务，否则整屏直接闪退
                        safelyStyle(view) {
                            handle.refreshAutoStyleAround(view.selectionStart.takeIf { it >= 0 } ?: changeStart)
                        }
                        view.invalidate()
                    },
                )
                selectionListener = {
                    handle.syncSelection()
                    currentOnSelectionChanged()
                }
                onScroll = { scrollY, maxScroll -> currentOnScrollChanged(scrollY, maxScroll) }
                onLayoutChanged = { currentOnContentHeightChanged() }
                // 视口变了就补一次高亮窗口：长章节只给看得见的地方上色
                onVisibleRange = { from, to -> handle.onVisibleRangeChanged(from, to) }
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
                safelyStyle(view) {
                    handle.setAutoStyleParams(
                        leadEnabled = styleKey.leadEnabled,
                        leadScale = styleKey.leadScale,
                        groups = styleKey.groups,
                    )
                }
                view.invalidate()
            }
            // 词库/正文到位顺序不确定，没铺满就先补一次（长章节这里只会补视口窗口）
            if (!editable.isEmpty() && handle.needsAutoStyleSeed()) {
                safelyStyle(view) { handle.refreshAutoStyleWindow() }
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
    val leadEnabled: Boolean,
    val leadScale: Float,
    val groups: List<HighlightGroup>,
)

/** 原生编辑框：把选区、滚动、布局变化回调出去，供 Compose 侧画浮层与滚动条。 */
internal class ChapterEditText(context: Context) : EditText(context) {
    var selectionListener: (() -> Unit)? = null
    var onScroll: ((scrollY: Int, maxScroll: Int) -> Unit)? = null
    var onLayoutChanged: (() -> Unit)? = null
    var onVisibleRange: ((from: Int, to: Int) -> Unit)? = null
    var styleKey: StyleKey? = null

    // 滚动/布局回调都在绘制流程里，直接改 span 会撞上正在进行的排版；
    // 统一 post 到下一帧执行，并用开关合并连续滚动产生的重复请求
    private var visiblePending = false

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        selectionListener?.invoke()
    }

    override fun onScrollChanged(horiz: Int, vert: Int, oldHoriz: Int, oldVert: Int) {
        super.onScrollChanged(horiz, vert, oldHoriz, oldVert)
        onScroll?.invoke(vert, computeMaxScroll())
        scheduleVisibleRange()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        onLayoutChanged?.invoke()
        scheduleVisibleRange()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) onLayoutChanged?.invoke()
        scheduleVisibleRange()
    }

    private fun scheduleVisibleRange() {
        if (onVisibleRange == null || visiblePending) return
        visiblePending = true
        post {
            visiblePending = false
            notifyVisibleRange()
        }
    }

    private fun notifyVisibleRange() {
        val l = layout ?: return
        if (l.lineCount <= 0 || width <= 0) return
        val top = scrollY.coerceAtLeast(0)
        val bottom = (scrollY + height).coerceAtLeast(top)
        val first = l.getLineForVertical(top).coerceIn(0, l.lineCount - 1)
        val last = l.getLineForVertical(bottom).coerceIn(first, l.lineCount - 1)
        onVisibleRange?.invoke(l.getLineStart(first), l.getLineEnd(last))
    }

    fun computeMaxScroll(): Int {
        val l = layout ?: return 0
        return (l.height + paddingTop + paddingBottom - height).coerceAtLeast(0)
    }

    // 同类失败只落一次盘：真出问题时第一次的堆栈就够用，反复写盘反而拖慢输入
    private var styleFailureLogged = false

    fun reportStyleFailure(error: Throwable) {
        if (styleFailureLogged) return
        styleFailureLogged = true
        try {
            val dir = context.getExternalFilesDir(null) ?: context.filesDir
            File(dir, "style_error.log").appendText(
                "=== ${System.currentTimeMillis()} ===\n${error.stackTraceToString()}\n",
            )
        } catch (_: Throwable) {
            // 写不进去就算了，不能因为记日志再崩一次
        }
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
    refreshStyle: (EditText, Int) -> Unit,
) {
    val handler = HandlerFlag()
    // 本次改动删掉/加上的那几十个字符，用来给字数做加减、给自动替换做范围判断。
    // 以前这里每键都要把整章正文 toString 出来和上一版比 diff，十万字就是十万元素的拷贝和比对，
    // 中文输入法每个拼音字母都要走一遍，长章节那种"每个字都顿一下"主要就出在这。
    var removedPiece: CharSequence = ""
    var changeStart = 0
    var changeCount = 0
    addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            removedPiece = if (s != null && count > 0) {
                s.subSequence(start, start + count).toString()
            } else {
                ""
            }
        }

        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            val editable = s as? Editable ?: return
            changeStart = start
            changeCount = count
            val added = if (count > 0) editable.subSequence(start, start + count) else ""
            handle.applyWordDelta(removedPiece, added)
            removedPiece = ""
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
                refreshStyle(this@setupWatcher, changeStart)
                return
            }
            if (handler.busy) return
            handler.busy = true
            try {
                // 回车增强：只有插入 1~2 个字符才可能是换行，其余按键直接跳过
                val entered = handle.applySmartEnter(
                    changeStart = changeStart,
                    changeCount = changeCount,
                    symbols = symbols(),
                    pairJump = pairJump(),
                    indentEnabled = indentEnabled(),
                )
                if (!entered && autoReplace()) {
                    handle.applyAutoReplace(
                        changeStart = changeStart,
                        changeCount = changeCount,
                        rules = rules(),
                    )
                }
                handle.syncFromEditor()
                refreshStyle(this@setupWatcher, changeStart)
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

/**
 * 着色是视觉层，任何失败都只该表现为"这一段没颜色"，不该让 TextView 的输入事务抛出去。
 * 以前长章节一进来主线程被几千次 setSpan 拖住，最终就是书架里点章节直接闪退。
 * 失败堆栈落盘一份，方便下次出问题直接定位，而不是只能靠现象猜。
 */
private fun safelyStyle(view: EditText, block: () -> Unit) {
    try {
        block()
    } catch (t: Throwable) {
        try {
            (view as? ChapterEditText)?.reportStyleFailure(t)
        } catch (_: Throwable) {
            // 连落盘都失败也无所谓：正文没坏，只是这段没上色
        }
    }
}
