package com.voicetyping.app.feature.writer.virtual

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.MetricAffectingSpan
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.OverScroller
import androidx.compose.ui.graphics.toArgb
import com.voicetyping.app.data.RichSpan
import com.voicetyping.app.feature.richtext.leadOffsetsOf
import com.voicetyping.app.feature.writer.HighlightGroup
import com.voicetyping.app.feature.writer.HighlightMatcher
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 行虚拟化编辑器内核：自己持有正文、自己排版、自己吃输入法事件。
 *
 * 为什么不用 EditText：EditText 底下是一整篇的 DynamicLayout，正文越长，每次改字要动的
 * 排版状态越多，长章节里就是每个字都顿一下。这里按"段落"（一个换行一段）切成独立行，
 * 每行一个 StaticLayout，只排、只画屏幕里看得见的那十几行，单次输入的成本和章节长度无关。
 *
 * 输入法通道走 [BaseInputConnection]：组词（拼音串）、上屏、退格、回车、选区全部自己接。
 * 光标、选区、滚动也自己画自己滚，所以不再依赖 Span 数量、也不再受 Editable 拖累。
 */
internal class LineVirtualEditorView(context: Context) : View(context) {

    val model = LineTextModel()

    // ---- 排版参数 ----
    private var textSizePx = 48f
    private var lineHeightMultiplier = 1.4f
    private var letterSpacingEm = 0f
    private var defaultTextColor = 0xFF222222.toInt()
    private var caretColor = 0xFF2A6BFF.toInt()
    private var leadEnabled = false
    private var leadScale = 1.15f
    private var highlightGroups: List<HighlightGroup> = emptyList()

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT
        isSubpixelText = true
    }
    private val caretPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val selectionPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val composingPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    // ---- 光标与选区 ----
    var caret = 0
        private set
    var selectionAnchor = 0
        private set
    var composingStart = -1
        private set
    var composingEnd = -1
        private set

    val hasSelection: Boolean get() = caret != selectionAnchor

    // ---- 滚动 ----
    private var scrollOffset = 0f
    private val scroller = OverScroller(context)
    private var velocityTracker: VelocityTracker? = null
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val minFlingVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity
    private val maxFlingVelocity = ViewConfiguration.get(context).scaledMaximumFlingVelocity

    // ---- 行缓存：key 是行号，编辑后整体作废 ----
    private class Row(val layout: StaticLayout, val width: Int)

    private val rows = HashMap<Int, Row>()
    private var tops = FloatArray(0)
    private var topsDirty = true
    private var lastWidth = 0

    // ---- 回调 ----
    var onTextChanged: ((start: Int, removedLength: Int, insertedLength: Int, removedText: String, insertedText: String) -> Unit)? = null
    var onSelectionChanged: (() -> Unit)? = null
    var onScrollChanged: ((scrollY: Int, maxScroll: Int) -> Unit)? = null
    var onContentHeightChanged: (() -> Unit)? = null

    /** 挡住"编辑增强再次改正文"引发的重入。 */
    var enhancing = false

    private var caretVisible = true
    private var lastCaretBlinkAt = 0L
    private var selectingByTouch = false
    private var draggingScroll = false
    // 选区手柄：0 没在拖，1 拖起点，2 拖终点。没有它就只能长按整词，
    // 手指想精调一个字的边界完全没处下手。
    private var draggingHandle = 0
    private var dragAccum = 0f
    private var lastTapAt = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f
    private val handleRadius = 6.5f * resources.displayMetrics.density
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var downX = 0f
    private var downY = 0f
    private var lastTouchY = 0f
    private var longPressPosted = false

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        isClickable = true
        setBackgroundColor(0x00000000)
        caretPaint.style = Paint.Style.FILL
        selectionPaint.style = Paint.Style.FILL
        composingPaint.style = Paint.Style.STROKE
        composingPaint.strokeWidth = 2f * resources.displayMetrics.density
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
    }

    // ---- 排版参数入口 ----

    fun applyTypography(
        fontSizeSp: Float,
        lineHeightScale: Float,
        letterSpacingSp: Float,
        textColorArgb: Int,
        cursorColorArgb: Int,
    ) {
        val density = resources.displayMetrics.scaledDensity
        val sizePx = fontSizeSp * density
        var changed = false
        if (abs(textSizePx - sizePx) > 0.01f) {
            textSizePx = sizePx
            changed = true
        }
        val multiplier = lineHeightScale.coerceIn(0.8f, 3.0f)
        if (abs(lineHeightMultiplier - multiplier) > 0.001f) {
            lineHeightMultiplier = multiplier
            changed = true
        }
        val em = if (fontSizeSp > 0f) letterSpacingSp / fontSizeSp else 0f
        if (abs(letterSpacingEm - em) > 0.0001f) {
            letterSpacingEm = em
            changed = true
        }
        if (defaultTextColor != textColorArgb) {
            defaultTextColor = textColorArgb
            changed = true
        }
        caretColor = cursorColorArgb
        caretPaint.color = cursorColorArgb
        selectionPaint.color = (cursorColorArgb and 0x00FFFFFF) or 0x33000000
        composingPaint.color = cursorColorArgb
        if (changed) {
            rows.clear()
            topsDirty = true
            invalidate()
        }
    }

    fun setAutoStyleParams(lead: Boolean, scale: Float, groups: List<HighlightGroup>) {
        val changed = leadEnabled != lead || abs(leadScale - scale) > 0.001f || highlightGroups != groups
        leadEnabled = lead
        leadScale = scale
        highlightGroups = groups
        if (changed) {
            rows.clear()
            topsDirty = true
            invalidate()
        }
    }

    // ---- 尺寸与行高 ----

    private val contentWidth: Int
        get() = (width - paddingLeft - paddingRight).coerceAtLeast(1)

    private val contentHeight: Int
        get() = (height - paddingTop - paddingBottom).coerceAtLeast(0)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != lastWidth) {
            lastWidth = w
            rows.clear()
            topsDirty = true
        }
        clampScroll()
        onContentHeightChanged?.invoke()
        onScrollChanged?.invoke(scrollOffset.toInt(), maxScroll())
    }

    private fun lineHeightPx(): Float = textSizePx * lineHeightMultiplier

    private fun rowHeight(line: Int): Float {
        rows[line]?.let { return it.layout.height.toFloat().coerceAtLeast(lineHeightPx()) }
        // 没排过的行按字数估算：够给滚动条和定位用，排到它就自动精确化
        val count = model.lineEnd(line) - model.lineStart(line)
        if (count <= 0) return lineHeightPx()
        val charWidth = max(textSizePx * (1f + letterSpacingEm), 1f)
        val perLine = max(1, (contentWidth / charWidth).toInt())
        val visualLines = ceil(count.toFloat() / perLine).toInt().coerceAtLeast(1)
        return lineHeightPx() * visualLines
    }

    private fun ensureTops(): Int {
        val count = model.lineCount
        if (!topsDirty && tops.size == count + 1) return count
        if (tops.size != count + 1) tops = FloatArray(count + 1)
        var y = 0f
        for (i in 0 until count) {
            tops[i] = y
            y += rowHeight(i)
        }
        tops[count] = y
        topsDirty = false
        return count
    }

    private fun totalHeight(): Float {
        ensureTops()
        return if (tops.isEmpty()) 0f else tops[tops.size - 1]
    }

    fun maxScroll(): Int = (totalHeight() - contentHeight).roundToInt().coerceAtLeast(0)

    private fun clampScroll() {
        val maxValue = maxScroll().toFloat()
        if (scrollOffset > maxValue) scrollOffset = maxValue
        if (scrollOffset < 0f) scrollOffset = 0f
    }

    // ---- 行排版 ----

    private fun layoutFor(line: Int): StaticLayout {
        rows[line]?.let { if (it.width == contentWidth) return it.layout }
        val start = model.lineStart(line)
        val end = model.lineEnd(line)
        val raw = model.substring(start, end)
        val spannable = buildLineContent(raw, start, end)
        val align = when (model.paragraphAt(if (start < model.length) start else (model.length - 1).coerceAtLeast(0))?.align) {
            "center" -> Layout.Alignment.ALIGN_CENTER
            "end" -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_NORMAL
        }
        textPaint.textSize = textSizePx
        textPaint.letterSpacing = letterSpacingEm
        textPaint.color = defaultTextColor
        textPaint.typeface = Typeface.DEFAULT
        val layout = StaticLayout.Builder
            .obtain(spannable, 0, spannable.length, textPaint, contentWidth)
            .setAlignment(align)
            .setIncludePad(false)
            .setLineSpacing(0f, lineHeightMultiplier)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .build()
        rows[line] = Row(layout, contentWidth)
        topsDirty = true
        return layout
    }

    /** 把这一行的正文裹成带样式的 CharSequence：用户样式 + 句首放大 + 对话高亮。 */
    private fun buildLineContent(raw: String, absStart: Int, absEnd: Int): CharSequence {
        val spannable = SpannableString(raw)
        if (model.spans.isNotEmpty() && raw.isNotEmpty()) {
            for (span in model.spans) {
                if (span.end <= absStart || span.start >= absEnd) continue
                val s = (max(span.start, absStart) - absStart).coerceIn(0, raw.length)
                val e = (min(span.end, absEnd) - absStart).coerceIn(s, raw.length)
                if (e > s) spannable.setSpan(UserStyleSpan(span), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        if (raw.isEmpty()) return spannable
        if (leadEnabled && abs(leadScale - 1f) > 0.001f) {
            for (head in leadOffsetsOf(raw)) {
                if (head in raw.indices) {
                    spannable.setSpan(LeadScaleSpan(leadScale), head, head + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        if (highlightGroups.isNotEmpty()) {
            val tints = HighlightMatcher.findTints(raw, highlightGroups)
            for (tint in tints) {
                val s = tint.start.coerceIn(0, raw.length)
                val e = tint.end.coerceIn(s, raw.length)
                if (e > s) spannable.setSpan(TintColorSpan(tint.color.toArgb()), s, e, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return spannable
    }

    // ---- 绘制 ----

    override fun onDraw(canvas: Canvas) {
        val count = ensureTops()
        if (count == 0) return
        val top = scrollOffset
        val bottom = scrollOffset + contentHeight
        var line = lineForY(top)
        canvas.save()
        canvas.translate(paddingLeft.toFloat(), paddingTop.toFloat() - scrollOffset)
        var guard = 0
        while (line < count && guard < 400) {
            if (tops[line] > bottom) break
            val layout = layoutFor(line)
            canvas.save()
            canvas.translate(0f, tops[line])
            layout.draw(canvas)
            canvas.restore()
            line++
            guard++
        }
        canvas.restore()
        drawSelection(canvas)
        drawComposing(canvas)
        drawCaret(canvas)
        drawHandles(canvas)
    }

    private fun lineForY(y: Float): Int {
        val count = model.lineCount
        if (count <= 0) return 0
        if (y <= 0f) return 0
        var lo = 0
        var hi = count - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (tops[mid] <= y) lo = mid else hi = mid - 1
        }
        return lo
    }

    /** 选区包络（view 坐标），浮层定位用它算中点，不再只认起点。 */
    fun selectionBoundsInView(): RectF? {
        if (!hasSelection || model.isEmpty()) return null
        val from = min(caret, selectionAnchor)
        val to = max(caret, selectionAnchor)
        val a = caretRect(from) ?: return null
        val b = caretRect(to) ?: return null
        return RectF(
            min(a.left, b.left),
            min(a.top, b.top),
            max(a.right, b.right),
            max(a.bottom, b.bottom),
        )
    }

    private fun drawHandles(canvas: Canvas) {
        if (!hasSelection) return
        drawHandle(canvas, min(caret, selectionAnchor))
        drawHandle(canvas, max(caret, selectionAnchor))
    }

    private fun drawHandle(canvas: Canvas, offset: Int) {
        val rect = caretRect(offset) ?: return
        if (rect.bottom < -handleRadius * 4f || rect.top > height + handleRadius * 4f) return
        val cx = rect.left
        val cy = rect.bottom
        val r = handleRadius
        // 竖杆压在行底，圆柄落在行底之下，跟系统选区柄的位置感一致
        canvas.drawRoundRect(cx - r * 0.28f, cy - r * 1.7f, cx + r * 0.28f, cy, r * 0.28f, r * 0.28f, handlePaint)
        canvas.drawCircle(cx, cy + r * 0.95f, r, handlePaint)
    }

    private fun hitHandle(x: Float, y: Float): Int {
        if (!hasSelection) return 0
        val from = min(caret, selectionAnchor)
        val to = max(caret, selectionAnchor)
        val slop = handleRadius * 2.4f
        fun hitAt(offset: Int): Boolean {
            val rect = caretRect(offset) ?: return false
            return x >= rect.left - slop && x <= rect.right + slop &&
                y >= rect.bottom - slop && y <= rect.bottom + slop * 2.4f
        }
        if (hitAt(from)) return 1
        if (hitAt(to)) return 2
        return 0
    }

    private fun scrollStep(): Int = (lineHeightPx() * 0.6f).roundToInt().coerceAtLeast(6)

    private fun drawSelection(canvas: Canvas) {
        // 选区铺色：逐行取与 [from,to] 的交集，交给 Layout 算字形路径
        if (!hasSelection) return
        val from = min(caret, selectionAnchor)
        val to = max(caret, selectionAnchor)
        val path = Path()
        val startLine = model.lineOf(from)
        val endLine = model.lineOf(to)
        for (line in startLine..endLine) {
            val lineStart = model.lineStart(line)
            val lineEnd = model.lineEnd(line)
            val s = (max(from, lineStart) - lineStart).coerceIn(0, lineEnd - lineStart)
            val e = (min(to, lineEnd) - lineStart).coerceIn(s, lineEnd - lineStart)
            val layout = layoutFor(line)
            canvas.save()
            canvas.translate(paddingLeft.toFloat(), paddingTop + tops[line] - scrollOffset)
            if (e > s) {
                layout.getSelectionPath(s, e, path)
                canvas.drawPath(path, selectionPaint)
            } else {
                // 空段落也要看得见选区：给一整行高度画一条
                val y = layout.getLineTop(0).toFloat()
                canvas.drawRect(0f, y, 2f, y + layout.getLineBottom(0), selectionPaint)
            }
            canvas.restore()
        }
    }

    private fun drawComposing(canvas: Canvas) {
        if (composingStart < 0 || composingEnd <= composingStart) return
        val startLine = model.lineOf(composingStart)
        val endLine = model.lineOf(composingEnd)
        for (line in startLine..endLine) {
            val lineStart = model.lineStart(line)
            val lineEnd = model.lineEnd(line)
            val s = (max(composingStart, lineStart) - lineStart).coerceIn(0, lineEnd - lineStart)
            val e = (min(composingEnd, lineEnd) - lineStart).coerceIn(s, lineEnd - lineStart)
            if (e <= s) continue
            val layout = layoutFor(line)
            val path = Path()
            layout.getSelectionPath(s, e, path)
            canvas.save()
            canvas.translate(paddingLeft.toFloat(), paddingTop + tops[line] - scrollOffset)
            canvas.drawPath(path, composingPaint)
            canvas.restore()
        }
    }

    private fun drawCaret(canvas: Canvas) {
        if (!isFocused || !caretVisible || hasSelection) return
        val rect = caretRect(caret) ?: return
        canvas.drawRect(rect, caretPaint)
    }

    private fun caretRect(offset: Int): RectF? {
        val count = model.lineCount
        if (count <= 0) return null
        val line = model.lineOf(offset)
        val layout = layoutFor(line)
        val lineStart = model.lineStart(line)
        val local = (offset - lineStart).coerceIn(0, layout.text.length)
        val visual = layout.getLineForOffset(local)
        val x = layout.getPrimaryHorizontal(local)
        val y = paddingTop + tops[line] - scrollOffset + layout.getLineTop(visual)
        val h = (layout.getLineBottom(visual) - layout.getLineTop(visual)).toFloat()
        val w = 2f * resources.displayMetrics.density
        return RectF(paddingLeft + x, y, paddingLeft + x + w, y + h)
    }

    // ---- 编辑入口 ----

    fun setText(raw: String) {
        model.replaceAll(raw)
        rows.clear()
        topsDirty = true
        caret = 0
        selectionAnchor = 0
        composingStart = -1
        composingEnd = -1
        scrollOffset = 0f
        invalidate()
        onSelectionChanged?.invoke()
        onContentHeightChanged?.invoke()
    }

    /** 所有正文改动都走这里：模型 → 行缓存 → 光标 → 通知。 */
    fun replaceRange(start: Int, end: Int, inserted: String, newCaret: Int, fromUser: Boolean = true) {
        val s = start.coerceIn(0, model.length)
        val e = end.coerceIn(s, model.length)
        val removedText = if (e > s) model.substring(s, e) else ""
        val removed = model.replace(s, e, inserted)
        rows.clear()
        topsDirty = true
        caret = newCaret.coerceIn(0, model.length)
        selectionAnchor = caret
        if (composingStart >= 0) {
            composingStart = -1
            composingEnd = -1
        }
        invalidate()
        if (fromUser) {
            onSelectionChanged?.invoke()
            onTextChanged?.invoke(s, removed, inserted.length, removedText, inserted)
        }
        ensureCaretVisible()
    }

    /**
     * 静默改写：编辑增强（缩进归一、智能回车接序）用。
     * 光标按编辑位置自己映射，不回调、不惊动上层，避免"改一次正文回报一次"的连环触发。
     */
    fun replaceRangeSilent(start: Int, end: Int, inserted: String) {
        val s = start.coerceIn(0, model.length)
        val e = end.coerceIn(s, model.length)
        if (s == e && inserted.isEmpty()) return
        val removed = e - s
        val oldCaret = caret
        val oldAnchor = selectionAnchor
        model.replace(s, e, inserted)
        rows.clear()
        topsDirty = true
        caret = mapCaret(oldCaret, s, removed, inserted.length)
        selectionAnchor = mapCaret(oldAnchor, s, removed, inserted.length)
        invalidate()
    }

    private fun mapCaret(pos: Int, editStart: Int, removed: Int, inserted: Int): Int {
        val editEnd = editStart + removed
        val mapped = when {
            pos <= editStart -> pos
            pos >= editEnd -> pos - removed + inserted
            else -> editStart + inserted
        }
        return mapped.coerceIn(0, model.length)
    }

    /** 外部批量改了样式或正文后，让行缓存整体作废并重绘。 */
    fun refreshLayout() {
        rows.clear()
        topsDirty = true
        caret = caret.coerceIn(0, model.length)
        selectionAnchor = selectionAnchor.coerceIn(0, model.length)
        invalidate()
        onContentHeightChanged?.invoke()
    }

    fun moveCaret(offset: Int, extend: Boolean = false) {
        val next = offset.coerceIn(0, model.length)
        caret = next
        if (!extend) selectionAnchor = next
        ensureCaretVisible()
        invalidate()
        restartCaretBlink()
        onSelectionChanged?.invoke()
    }

    fun selectRange(start: Int, end: Int) {
        val s = start.coerceIn(0, model.length)
        val t = end.coerceIn(0, model.length)
        caret = t
        selectionAnchor = s
        ensureCaretVisible()
        invalidate()
        onSelectionChanged?.invoke()
    }

    /** 只放光标、不通知上层（整篇回灌时用，避免回灌过程中再触发一次回报）。 */
    fun setSelectionTo(offset: Int) {
        val next = offset.coerceIn(0, model.length)
        caret = next
        selectionAnchor = next
        invalidate()
    }

    // ---- 滚动 ----

    fun scrollBy(dy: Int) {
        val next = (scrollOffset + dy).coerceIn(0f, maxScroll().toFloat())
        if (next != scrollOffset) {
            scrollOffset = next
            invalidate()
            onScrollChanged?.invoke(scrollOffset.toInt(), maxScroll())
        }
    }

    fun scrollToOffset(offset: Int, anchorRatio: Float = 0.33f) {
        if (model.isEmpty()) return
        val line = model.lineOf(offset.coerceIn(0, model.length))
        layoutFor(line)
        topsDirty = true
        ensureTops()
        val local = (offset - model.lineStart(line)).coerceIn(0, model.lineEnd(line) - model.lineStart(line))
        val layout = layoutFor(line)
        val y = tops[line] + layout.getLineTop(layout.getLineForOffset(local))
        scrollOffset = (y - contentHeight * anchorRatio).coerceIn(0f, maxScroll().toFloat())
        invalidate()
        onScrollChanged?.invoke(scrollOffset.toInt(), maxScroll())
    }

    private fun ensureCaretVisible() {
        val rect = caretRect(caret) ?: return
        val top = rect.top - paddingTop
        val bottom = rect.bottom - paddingTop
        val viewHeight = contentHeight.toFloat()
        if (top < scrollOffset) {
            scrollOffset = max(0f, top - lineHeightPx() * 0.5f)
        } else if (bottom > scrollOffset + viewHeight) {
            scrollOffset = (bottom - viewHeight + lineHeightPx() * 0.5f).coerceAtMost(maxScroll().toFloat())
        }
        onScrollChanged?.invoke(scrollOffset.toInt(), maxScroll())
    }

    fun caretRectInView(offset: Int = caret): RectF? = caretRect(offset)

    /**
     * 段落 [startOffset, endOffset) 在视口里的上下边界（view 坐标）。
     * 写作页用它给"当前段落"画一条清晰的带子，省得再去问一个根本不存在的全局 Layout。
     */
    fun paragraphBoundsInView(startOffset: Int, endOffset: Int): RectF? {
        if (model.isEmpty()) return null
        val count = ensureTops()
        if (count <= 0) return null
        val start = startOffset.coerceIn(0, model.length)
        val end = max(start, endOffset.coerceIn(0, model.length))
        val firstLine = model.lineOf(start).coerceIn(0, count - 1)
        val lastLine = model.lineOf(if (end > start) end - 1 else start).coerceIn(firstLine, count - 1)
        if (lastLine + 1 >= tops.size) return null
        val top = tops[firstLine] + paddingTop - scrollOffset
        val bottom = tops[lastLine + 1] + paddingTop - scrollOffset
        return RectF(0f, top, width.toFloat(), bottom)
    }

    private fun restartCaretBlink() {
        caretVisible = true
        lastCaretBlinkAt = System.currentTimeMillis()
        removeCallbacks(caretBlink)
        postDelayed(caretBlink, CARET_BLINK_MS)
    }

    private val caretBlink = object : Runnable {
        override fun run() {
            if (!isFocused) return
            // 系统键盘在组词时不要闪：闪了看着像丢字
            if (composingStart >= 0) {
                caretVisible = true
            } else {
                caretVisible = !caretVisible
            }
            invalidate()
            postDelayed(this, CARET_BLINK_MS)
        }
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        if (gainFocus) restartCaretBlink() else removeCallbacks(caretBlink)
        invalidate()
    }

    // ---- 触摸 ----

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                draggingHandle = hitHandle(event.x, event.y)
                dragAccum = 0f
                if (draggingHandle != 0) {
                    // 手柄优先：落点在手柄上就不该再触发长按或移动光标
                    lastTouchY = event.y
                    removeCallbacks(longPressRunnable)
                    longPressPosted = false
                    scroller.forceFinished(true)
                    lastTapAt = 0L
                    return true
                }
                lastTouchY = event.y
                selectingByTouch = false
                draggingScroll = false
                scroller.forceFinished(true)
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().also { it.addMovement(event) }
                longPressPosted = true
                postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout().toLong())
                if (!isFocused) requestFocus()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                if (draggingHandle != 0) {
                    val offset = offsetAt(event.x, event.y)
                    // 只动被拖的那一端，另一端钉住：这才是"精调边界"该有的手感
                    if (draggingHandle == 1) {
                        if (caret <= selectionAnchor) caret = offset else selectionAnchor = offset
                    } else {
                        if (caret >= selectionAnchor) caret = offset else selectionAnchor = offset
                    }
                    val edge = handleRadius * 4f
                    if (event.y < edge) scrollBy(-scrollStep())
                    if (event.y > height - edge) scrollBy(scrollStep())
                    invalidate()
                    onSelectionChanged?.invoke()
                    lastTouchY = event.y
                    return true
                }
                val dy = event.y - lastTouchY
                val dx = abs(event.x - downX)
                val movedY = abs(event.y - downY)
                if (selectingByTouch) {
                    val offset = offsetAt(event.x, event.y)
                    caret = offset
                    invalidate()
                    onSelectionChanged?.invoke()
                    lastTouchY = event.y
                    return true
                }
                if (!draggingScroll && (movedY > touchSlop || dx > touchSlop)) {
                    cancelLongPressIfPending()
                    draggingScroll = true
                    // 越过 slop 的那一帧不吃累积位移，否则手指一抬就"跳"一段
                    lastTouchY = event.y
                    dragAccum = 0f
                }
                if (draggingScroll) {
                    // 累积浮点位移再取整：慢速拖动时单帧不足 1px，直接 roundToInt 会被舍成 0，手感发滞
                    dragAccum += -dy
                    val step = dragAccum.roundToInt()
                    if (step != 0) {
                        dragAccum -= step
                        scrollBy(step)
                    }
                    lastTouchY = event.y
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                cancelLongPressIfPending()
                if (draggingHandle != 0) {
                    draggingHandle = 0
                    velocityTracker?.recycle()
                    velocityTracker = null
                    return true
                }
                velocityTracker?.let {
                    it.addMovement(event)
                    it.computeCurrentVelocity(1000, maxFlingVelocity.toFloat())
                    val vy = it.yVelocity
                    if (!draggingScroll && !selectingByTouch && abs(vy) > minFlingVelocity) {
                        scroller.fling(0, scrollOffset.roundToInt(), 0, (-vy).roundToInt(), 0, 0, 0, maxScroll())
                        postInvalidateOnAnimation()
                    }
                }
                if (!draggingScroll && !selectingByTouch) {
                    val offset = offsetAt(event.x, event.y)
                    val now = System.currentTimeMillis()
                    val doubleTap = now - lastTapAt <= ViewConfiguration.getDoubleTapTimeout() &&
                        abs(event.x - lastTapX) <= touchSlop * 2f &&
                        abs(event.y - lastTapY) <= touchSlop * 2f
                    lastTapAt = now
                    lastTapX = event.x
                    lastTapY = event.y
                    if (doubleTap && !model.isEmpty()) {
                        val word = wordRangeAt(offset)
                        selectionAnchor = word.first
                        caret = word.second
                        lastTapAt = 0L
                        invalidate()
                        onSelectionChanged?.invoke()
                    } else {
                        moveCaret(offset)
                        showKeyboard()
                    }
                }
                selectingByTouch = false
                draggingScroll = false
                velocityTracker?.recycle()
                velocityTracker = null
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelLongPressIfPending()
                draggingHandle = 0
                selectingByTouch = false
                draggingScroll = false
                velocityTracker?.recycle()
                velocityTracker = null
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private val longPressRunnable = Runnable {
        if (downY < 0) return@Runnable
        longPressPosted = false
        selectingByTouch = true
        val offset = offsetAt(downX, downY)
        selectionAnchor = offset
        val word = wordRangeAt(offset)
        caret = word.second
        selectionAnchor = word.first
        invalidate()
        onSelectionChanged?.invoke()
    }

    private fun cancelLongPressIfPending() {
        if (longPressPosted) {
            longPressPosted = false
            removeCallbacks(longPressRunnable)
        }
    }

    private fun wordRangeAt(offset: Int): Pair<Int, Int> {
        if (model.isEmpty()) return 0 to 0
        val at = offset.coerceIn(0, model.length - 1)
        val lineStart = model.lineStart(model.lineOf(at))
        val lineEnd = model.lineEnd(model.lineOf(at))
        var s = at
        var e = at
        while (s > lineStart && !isSplitChar(model.charAt(s - 1))) s--
        while (e < lineEnd && !isSplitChar(model.charAt(e))) e++
        if (s == e) e = (s + 1).coerceAtMost(lineEnd)
        return s to e
    }

    private fun isSplitChar(ch: Char): Boolean =
        ch.isWhitespace() || ch == '，' || ch == '。' || ch == '！' || ch == '？' || ch == '、' ||
            ch == '；' || ch == '：' || ch == '”' || ch == '“' || ch == '）' || ch == '（'

    private fun offsetAt(x: Float, y: Float): Int {
        val count = model.lineCount
        if (count <= 0) return 0
        val contentY = y - paddingTop + scrollOffset
        val line = lineForY(contentY)
        val layout = layoutFor(line)
        val localY = (contentY - tops[line]).coerceAtLeast(0f)
        val visual = layout.getLineForVertical(localY.toInt())
        val localX = (x - paddingLeft).coerceAtLeast(0f)
        val local = layout.getOffsetForHorizontal(visual, localX)
        return (model.lineStart(line) + local).coerceIn(0, model.length)
    }

    private fun showKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(this, 0)
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollOffset = scroller.currY.toFloat().coerceIn(0f, maxScroll().toFloat())
            invalidate()
            onScrollChanged?.invoke(scrollOffset.toInt(), maxScroll())
            postInvalidateOnAnimation()
        }
    }

    // ---- 输入法通道 ----

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = android.text.InputType.TYPE_CLASS_TEXT or
            android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        outAttrs.initialSelStart = caret
        outAttrs.initialSelEnd = caret
        outAttrs.initialCapsMode = 0
        return EditorInputConnection()
    }

    /**
     * 自己实现输入连接：组词串、上屏、退格、回车、选区全部经手，
     * 这样中文输入法每个拼音字母都不会触发一次全篇排版。
     */
    private inner class EditorInputConnection : BaseInputConnection(this@LineVirtualEditorView, false) {

        override fun getEditable(): android.text.Editable? = null

        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            val value = text?.toString().orEmpty()
            val (start, end) = replaceTarget()
            // newCursorPosition 是相对提交文本尾部的偏移（1 表示就在文本后面）
            val base = start + value.length
            val shift = newCursorPosition - 1
            val nextCaret = (base + shift).coerceIn(start, base)
            replaceRange(start, end, value, nextCaret)
            finishComposingInternal()
            return true
        }

        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
            val value = text?.toString().orEmpty()
            val start: Int
            val end: Int
            if (composingStart >= 0 && composingEnd >= composingStart) {
                start = composingStart
                end = composingEnd
            } else if (hasSelection) {
                start = min(caret, selectionAnchor)
                end = max(caret, selectionAnchor)
            } else {
                start = caret
                end = caret
            }
            val nextCaret = (start + value.length).coerceIn(0, model.length)
            replaceRange(start, end, value, nextCaret, fromUser = true)
            if (value.isEmpty()) {
                finishComposingInternal()
            } else {
                composingStart = start
                composingEnd = start + value.length
            }
            invalidate()
            return true
        }

        override fun finishComposingText(): Boolean {
            finishComposingInternal()
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            if (composingStart >= 0) {
                // 组词中退格：先退组词串本身，别去动正文
                val value = model.substring(composingStart, composingEnd)
                if (value.isNotEmpty()) {
                    val next = value.dropLast(1)
                    if (next.isEmpty()) {
                        replaceRange(composingStart, composingEnd, "", composingStart)
                        finishComposingInternal()
                    } else {
                        replaceRange(composingStart, composingEnd, next, composingStart + next.length)
                        composingEnd = composingStart + next.length
                    }
                    return true
                }
            }
            val from = (caret - beforeLength).coerceIn(0, model.length)
            val to = (caret + afterLength).coerceIn(from, model.length)
            if (from == to) return true
            replaceRange(from, to, "", from)
            return true
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action != KeyEvent.ACTION_DOWN) return true
            when (event.keyCode) {
                KeyEvent.KEYCODE_DEL -> {
                    if (hasSelection) {
                        val from = min(caret, selectionAnchor)
                        val to = max(caret, selectionAnchor)
                        replaceRange(from, to, "", from)
                    } else if (caret > 0) {
                        replaceRange(caret - 1, caret, "", caret - 1)
                    }
                    return true
                }
                KeyEvent.KEYCODE_FORWARD_DEL -> {
                    if (caret < model.length) replaceRange(caret, caret + 1, "", caret)
                    return true
                }
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                    val from = if (hasSelection) min(caret, selectionAnchor) else caret
                    val to = if (hasSelection) max(caret, selectionAnchor) else caret
                    replaceRange(from, to, "\n", from + 1)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    moveCaret((caret - 1).coerceAtLeast(0), event.isShiftPressed)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    moveCaret((caret + 1).coerceAtMost(model.length), event.isShiftPressed)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    moveCaret(caretAfterVerticalMove(-1), event.isShiftPressed)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    moveCaret(caretAfterVerticalMove(1), event.isShiftPressed)
                    return true
                }
                else -> {
                    val ch = event.unicodeChar
                    if (ch != 0) {
                        val text = ch.toChar().toString()
                        // 交给系统事件链，避免和输入法重复上屏
                        return super.sendKeyEvent(event)
                    }
                }
            }
            return super.sendKeyEvent(event)
        }

        override fun getTextBeforeCursor(length: Int, flags: Int): CharSequence {
            if (hasSelection) return ""
            val from = (caret - length).coerceAtLeast(0)
            return model.substring(from, caret)
        }

        override fun getTextAfterCursor(length: Int, flags: Int): CharSequence {
            if (hasSelection) return ""
            val to = (caret + length).coerceAtMost(model.length)
            return model.substring(caret, to)
        }

        override fun getSelectedText(flags: Int): CharSequence? {
            if (!hasSelection) return null
            val from = min(caret, selectionAnchor)
            val to = max(caret, selectionAnchor)
            return model.substring(from, to)
        }

        override fun getCursorCapsMode(reqModes: Int): Int = 0

        override fun setSelection(start: Int, end: Int): Boolean {
            selectRange(start, end)
            return true
        }

        override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): android.view.inputmethod.SurroundingText? {
            val from = (caret - beforeLength).coerceAtLeast(0)
            val to = (caret + afterLength).coerceAtMost(model.length)
            return android.view.inputmethod.SurroundingText(
                model.substring(from, to),
                caret - from,
                caret - from,
                from,
            )
        }

        override fun beginBatchEdit(): Boolean = true

        override fun endBatchEdit(): Boolean = true

        private fun replaceTarget(): Pair<Int, Int> {
            if (hasSelection) {
                val from = min(caret, selectionAnchor)
                val to = max(caret, selectionAnchor)
                return from to to
            }
            if (composingStart >= 0 && composingEnd >= composingStart) return composingStart to composingEnd
            return caret to caret
        }
    }

    private fun finishComposingInternal() {
        if (composingStart >= 0 || composingEnd >= 0) {
            composingStart = -1
            composingEnd = -1
            invalidate()
        }
    }

    private fun caretAfterVerticalMove(direction: Int): Int {
        val rect = caretRect(caret) ?: return caret
        val targetY = if (direction < 0) rect.top - 1f else rect.bottom + 1f
        return offsetAt(rect.left + 1f, targetY - paddingTop + scrollOffset)
    }

    /** 组词状态给句柄用：写作页据此判断要不要把"停手落盘"往后推。 */
    val isComposing: Boolean get() = composingStart >= 0 && composingEnd > composingStart

    // ---- 样式 span ----

    private class UserStyleSpan(private val rich: RichSpan) : MetricAffectingSpan() {
        override fun updateDrawState(tp: TextPaint) = applyTo(tp)

        override fun updateMeasureState(tp: TextPaint) = applyTo(tp)

        private fun applyTo(tp: TextPaint) {
            var typeface: Typeface? = tp.typeface
            if (rich.bold && typeface?.isBold != true) typeface = Typeface.create(typeface, Typeface.BOLD)
            if (rich.italic && typeface?.isItalic != true) typeface = Typeface.create(typeface, Typeface.ITALIC)
            tp.typeface = typeface
            if (rich.underline) tp.isUnderlineText = true
            if (rich.strike) tp.isStrikeThruText = true
            if (rich.colorArgb != 0) tp.color = rich.colorArgb
            if (rich.sizeScale != 1f) tp.textSize = tp.textSize * rich.sizeScale
        }
    }

    private class LeadScaleSpan(private val scale: Float) : MetricAffectingSpan() {
        override fun updateDrawState(tp: TextPaint) {
            tp.textSize = tp.textSize * scale
        }

        override fun updateMeasureState(tp: TextPaint) {
            tp.textSize = tp.textSize * scale
        }
    }

    private class TintColorSpan(private val color: Int) : CharacterStyle() {
        override fun updateDrawState(tp: TextPaint) {
            tp.color = color
        }
    }

    private companion object {
        const val CARET_BLINK_MS = 520L
    }
}