package com.voicetyping.app.feature.writer

import android.graphics.RectF
import android.graphics.Typeface
import android.text.Editable
import android.text.Layout
import android.text.Spanned
import android.text.TextPaint
import android.text.style.AlignmentSpan
import android.text.style.CharacterStyle
import android.text.style.MetricAffectingSpan
import android.widget.EditText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.voicetyping.app.data.RichBody
import com.voicetyping.app.data.RichParagraph
import com.voicetyping.app.data.RichSpan
import com.voicetyping.app.feature.richtext.FIRST_LINE_INDENT
import com.voicetyping.app.feature.richtext.stripFirstLineIndent
import com.voicetyping.app.feature.richtext.withFirstLineIndent
import com.voicetyping.app.feature.richtext.leadOffsetsOf
import kotlin.math.max
import kotlin.math.min

/**
 * 章节编辑器句柄：持有原生 EditText，向上提供正文、选区、用户样式读写能力。
 *
 * 换成原生 EditText 的原因：Compose 的 BasicTextField 只有一个 MultiParagraph，
 * 正文一变就整篇重排；原生 EditText 底下的 DynamicLayout 是增量重排，
 * 改一个字只重排受影响的段，长章节连续输入才跟得上手。
 *
 * 样式分两层，和原来的模型保持一致：
 * - 用户层（UserRichSpan）：用户点的加粗/斜体/颜色等，随正文一起落盘，编辑时由 Spannable
 *   自己跟着文本移动，不需要每次重算；
 * - 自动层（AutoLeadSpan / AutoTintSpan）：段首放大与高亮色块，只影响显示，不落盘，
 *   每次正文变化整体重建。
 */
class ChapterEditorHandle {
    internal var editor: EditText? = null
        private set

    /** 原生编辑器是否已挂上。Compose 侧要等它为 true 再回灌正文，否则整章恢复会落空。 */
    var attached by mutableStateOf(false)
        private set

    /**
     * 正文快照：普通字段，不做 Compose 快照。
     *
     * 连续输入时每个字都会刷新它，若它是 Compose state，读它的写作页每键整体重组一次，
     * 长章节下就是"每打一个字顿一下"。所以 Compose 侧请读 [composeText]，
     * 由 [commitSnapshot] 在停手后统一提交一次；落盘、整理等非 UI 逻辑读本字段，永远最新。
     */
    var text: String = ""
        private set

    /** 供 Compose 读取的正文快照：只在输入停顿（约 150ms）后随 [commitSnapshot] 更新。 */
    var composeText by mutableStateOf("")
        private set

    var selectionStart by mutableStateOf(0)
        private set
    var selectionEnd by mutableStateOf(0)
        private set
    var composing by mutableStateOf(false)
        private set

    val hasSelection: Boolean
        get() = selectionStart != selectionEnd

    val selectionMin: Int
        get() = min(selectionStart, selectionEnd)

    val selectionMax: Int
        get() = max(selectionStart, selectionEnd)

    /** 正文变更时置 true，外部改写后由调用方消费掉，避免把外部改写当成用户输入再回报一次。 */
    internal var suppressReport = false

    internal var previousText: String = ""

    /** 全章非空白字数：由 TextWatcher 拿到的局部差异加减维护，不再每键重数整章。同样不做 Compose 快照。 */
    var wordCount: Int = 0
        private set

    /** 供 Compose 读取的字数快照，随 [commitSnapshot] 更新。 */
    var composeWordCount by mutableIntStateOf(0)
        private set

    // ---- 自动排版层参数：段首放大与高亮词库，只在设置/词库变化时整体重建一次 ----
    private var autoLeadEnabled = false
    private var autoLeadScale = 1f
    private var autoGroups: List<HighlightGroup> = emptyList()
    private var autoCrossParagraph = false

    // 段级增量的前提是整章已经着色过一次。任何整篇替换都会把已铺好的 span 冲掉，
    // 这里用 seeded 记账，未铺满时先补一次全篇重建，避免退化成“只有光标那一段有高亮”。
    private var autoStyleSeeded = false

    // 长章节不做整章铺满：只维护"视口窗口"这一块 span。万字章节一次铺几千个 span
    // 会把主线程按住好几秒，点开章节就是黑屏卡死再被系统杀掉。改成滚到哪铺到哪，
    // 屏幕里的内容永远有色，span 总数也跟章节长度脱钩。
    private var visibleFrom = 0
    private var visibleTo = 0
    private var hasVisibleRange = false
    private var styledWindowFrom = -1
    private var styledWindowTo = -1
    private var styledWindowLength = -1

    internal fun attach(view: EditText) {
        editor = view
        attached = true
        // 新挂上的 EditText 里没有任何自动层 span，必须重新铺一次全章
        autoStyleSeeded = false
        hasVisibleRange = false
        val body = view.text?.toString().orEmpty()
        text = body
        previousText = body
        resetWordCount(body)
        selectionStart = view.selectionStart.coerceAtLeast(0)
        selectionEnd = view.selectionEnd.coerceAtLeast(0)
        composing = false
    }

    internal fun detach(view: EditText) {
        if (editor === view) {
            editor = null
            attached = false
        }
    }

    /** 由 TextWatcher 调用：把编辑器当前状态同步到 Compose 可读的快照上。 */
    internal fun syncFromEditor() {
        val view = editor ?: return
        val body = view.text?.toString().orEmpty()
        // 普通字段，赋值不再触发 Compose 重组；比较省掉也没意义，直接覆盖
        text = body
        val start = view.selectionStart
        val end = view.selectionEnd
        if (start >= 0 && start != selectionStart) selectionStart = start
        if (end >= 0 && end != selectionEnd) selectionEnd = end
    }

    /**
     * 把输入期维护的正文/字数快照提交给 Compose。
     *
     * 只在输入停顿、切章、外部改写等时机调用，避免每键都触发写作页重组。
     */
    internal fun commitSnapshot() {
        if (composeText != text) composeText = text
        if (composeWordCount != wordCount) composeWordCount = wordCount
    }

    internal fun syncSelection() {
        val view = editor ?: return
        val start = view.selectionStart
        val end = view.selectionEnd
        if (start >= 0) selectionStart = start
        if (end >= 0) selectionEnd = end
    }

    internal fun setComposing(value: Boolean) {
        if (composing != value) composing = value
    }

    // ---- 基础编辑操作 ----

    fun setSelection(start: Int, end: Int = start) {
        val view = editor ?: return
        val length = view.text?.length ?: 0
        val s = start.coerceIn(0, length)
        val e = end.coerceIn(0, length)
        view.setSelection(min(s, e), max(s, e))
        syncSelection()
    }

    /** 整篇替换，光标落到指定位置。整理段落、切章恢复都走这里。 */
    fun replaceAll(raw: String, caret: Int = raw.length) {
        val view = editor ?: return
        val editable = view.text ?: return
        suppressReport = true
        editable.replace(0, editable.length, raw)
        autoStyleSeeded = false
        hasVisibleRange = false
        clearUserSpans(editable)
        view.setSelection(caret.coerceIn(0, editable.length))
        previousText = raw
        text = raw
        resetWordCount(raw)
        refreshAutoStyleAll()
        syncSelection()
        suppressReport = false
    }

    /** 在光标处插入文本，[caretOffset] 是插入后光标相对插入起点的位置。 */
    fun insertAtCursor(raw: String, caretOffset: Int = raw.length) {
        val view = editor ?: return
        val editable = view.text ?: return
        var s = view.selectionStart
        var e = view.selectionEnd
        if (s < 0 || e < 0) return
        if (s > e) {
            val tmp = s
            s = e
            e = tmp
        }
        val start = s.coerceIn(0, editable.length)
        val end = e.coerceIn(start, editable.length)
        editable.replace(start, end, raw)
        view.setSelection((start + caretOffset).coerceIn(start, start + raw.length))
        syncSelection()
    }

    fun replaceRange(start: Int, end: Int, raw: String, caret: Int = start + raw.length) {
        val view = editor ?: return
        val editable = view.text ?: return
        val s = start.coerceIn(0, editable.length)
        val t = end.coerceIn(s, editable.length)
        editable.replace(s, t, raw)
        view.setSelection(caret.coerceIn(0, editable.length))
        syncSelection()
    }

    fun selectedText(): String {
        val view = editor ?: return ""
        val editable = view.text ?: return ""
        val s = selectionMin.coerceIn(0, editable.length)
        val t = selectionMax.coerceIn(s, editable.length)
        return editable.subSequence(s, t).toString()
    }

    // ---- 富文本读写 ----

    fun restoreRichBody(body: RichBody, baseFontSizeSp: Float) {
        val view = editor ?: return
        val editable = view.text ?: return
        val safe = body.sanitize()
        suppressReport = true
        editable.replace(0, editable.length, safe.text)
        autoStyleSeeded = false
        hasVisibleRange = false
        clearUserSpans(editable)
        val length = editable.length
        for (span in safe.spans) {
            if (span.start < 0 || span.end > length || span.end <= span.start) continue
            editable.setSpan(
                UserRichSpan(span.copy(start = span.start, end = span.end)),
                span.start,
                span.end,
                Spanned.SPAN_EXCLUSIVE_INCLUSIVE,
            )
        }
        for (paragraph in safe.paragraphs) {
            if (paragraph.start < 0 || paragraph.end > length || paragraph.end <= paragraph.start) continue
            editable.setSpan(
                AlignmentSpan.Standard(alignmentOf(paragraph.align)),
                paragraph.start,
                paragraph.end,
                Spanned.SPAN_EXCLUSIVE_INCLUSIVE,
            )
        }
        view.setSelection(length)
        previousText = safe.text
        resetWordCount(safe.text)
        refreshAutoStyleAll()
        text = safe.text
        selectionStart = length
        selectionEnd = length
        view.invalidate()
        suppressReport = false
    }

    fun collectRichBody(baseFontSizeSp: Float): RichBody {
        val view = editor
        val editable = view?.text ?: return RichBody(text)
        val value = editable.toString()
        if (value.isEmpty()) return RichBody("")
        val length = editable.length
        val spans = editable.getSpans(0, length, UserRichSpan::class.java).mapNotNull { span ->
            val start = editable.getSpanStart(span)
            val end = editable.getSpanEnd(span)
            if (start < 0 || end > length || end <= start) {
                null
            } else {
                span.rich.copy(start = start, end = end)
            }
        }.filter {
            it.bold || it.italic || it.underline || it.strike || it.colorArgb != 0 || it.sizeScale != 1f
        }
        val paragraphs = editable.getSpans(0, length, AlignmentSpan::class.java).mapNotNull { span ->
            val start = editable.getSpanStart(span)
            val end = editable.getSpanEnd(span)
            if (start < 0 || end > length || end <= start) {
                null
            } else {
                RichParagraph(start = start, end = end, align = alignNameOf(span.alignment))
            }
        }
        return RichBody(value, spans, paragraphs).sanitize()
    }

    fun currentSelectionSpan(baseFontSizeSp: Float): RichSpan {
        val view = editor ?: return RichSpan(0, 0)
        val editable = view.text ?: return RichSpan(0, 0)
        if (!hasSelection) return RichSpan(0, 0)
        val s = selectionMin.coerceIn(0, editable.length)
        val t = selectionMax.coerceIn(s, editable.length)
        if (t <= s) return RichSpan(0, 0)
        val found = editable.getSpans(s, t, UserRichSpan::class.java)
            .sortedBy { editable.getSpanStart(it) }
        var acc = RichSpan(0, 0)
        for (span in found) {
            acc = acc.mergeWith(span.rich)
        }
        return acc
    }

    /**
     * 给选区套一次样式变换：先抹掉选区内的旧用户样式，再写回合并结果。
     * 同一段文字点多少次加粗、换多少次颜色，落盘永远只有一条 span。
     */
    fun applySelectionSpan(baseFontSizeSp: Float, transform: (RichSpan) -> RichSpan) {
        val view = editor ?: return
        val editable = view.text ?: return
        if (!hasSelection) return
        val s = selectionMin.coerceIn(0, editable.length)
        val t = selectionMax.coerceIn(s, editable.length)
        if (t <= s) return
        val next = transform(currentSelectionSpan(baseFontSizeSp))
        editable.getSpans(s, t, UserRichSpan::class.java).forEach { editable.removeSpan(it) }
        val hasAny = next.bold || next.italic || next.underline || next.strike ||
            next.colorArgb != 0 || next.sizeScale != 1f
        if (hasAny) {
            editable.setSpan(
                UserRichSpan(next.copy(start = s, end = t)),
                s,
                t,
                Spanned.SPAN_EXCLUSIVE_INCLUSIVE,
            )
        }
        previousText = editable.toString()
        text = previousText
        view.invalidate()
    }

    fun clearSelectionStyles() {
        val view = editor ?: return
        val editable = view.text ?: return
        if (!hasSelection) return
        val s = selectionMin.coerceIn(0, editable.length)
        val t = selectionMax.coerceIn(s, editable.length)
        if (t <= s) return
        editable.getSpans(s, t, UserRichSpan::class.java).forEach { editable.removeSpan(it) }
        editable.getSpans(s, t, AlignmentSpan::class.java).forEach { editable.removeSpan(it) }
        view.invalidate()
    }

    private fun clearUserSpans(editable: Editable) {
        if (editable.isEmpty()) return
        editable.getSpans(0, editable.length, UserRichSpan::class.java)
            .forEach { editable.removeSpan(it) }
        editable.getSpans(0, editable.length, AlignmentSpan::class.java)
            .forEach { editable.removeSpan(it) }
    }

    // ---- 自动排版层（只影响显示） ----

    /**
     * 自动层参数（句首放大开关/倍率、高亮词库）变化：整体重建一次。
     * 只发生在改设置、换词库、切章这类低频动作上，不在输入路径里。
     */
    internal fun setAutoStyleParams(
        leadEnabled: Boolean,
        leadScale: Float,
        groups: List<HighlightGroup>,
    ): Boolean {
        val changed = autoLeadEnabled != leadEnabled ||
            autoLeadScale != leadScale ||
            autoGroups != groups
        if (!changed) {
            // 参数没变，但整章可能还没着色过（词库比正文晚到、整篇替换后失种），补一次
            if (!autoStyleSeeded) refreshAutoStyleAll()
            return false
        }
        autoLeadEnabled = leadEnabled
        autoLeadScale = leadScale
        autoGroups = groups
        // 词条里带换行时会跨段匹配，段级增量算不准，这种词库退化成整体重建
        autoCrossParagraph = groups.any { group ->
            group.items.any { it.keyword.contains('\n') }
        }
        // 词库或配色换了，段落缓存里的旧结果一律作废：否则新词条要等那段文字被改动
        // 才显色，看上去就是"有的段落怎么都不亮"
        HighlightMatcher.clearParagraphCache()
        resetStyleWindow()
        refreshAutoStyleAll()
        return true
    }

    /** 整章重建自动层：初次挂载、切章、改设置、换词库时用。 */
    internal fun needsAutoStyleSeed(): Boolean = !autoStyleSeeded

    internal fun refreshAutoStyleAll() {
        val view = editor ?: return
        val editable = view.text ?: return
        if (editable.isEmpty()) return
        val length = editable.length
        autoStyleSeeded = false
        clearAutoSpans(editable, 0, length)
        if (length > AUTO_FULL_STYLE_LIMIT) {
            // 长章：整篇铺满是主线程几千次 setSpan，进章节就卡死。这里只铺视口窗口，
            // 剩下的交给滚动回调按屏补。
            resetStyleWindow()
            refreshAutoStyleWindow()
            return
        }
        styleParagraphsIn(editable, 0, length)
        autoStyleSeeded = true
        styledWindowFrom = 0
        styledWindowTo = length
        styledWindowLength = length
    }

    /** 把 [from, to) 按段落切开逐段着色，段落之间互不影响。 */
    private fun styleParagraphsIn(editable: Editable, from: Int, to: Int) {
        if (to <= from) return
        var start = from
        while (start <= to) {
            val end = paragraphEnd(editable, start)
            applyAutoStyleIn(editable, start, min(end, to))
            if (end >= to) break
            start = end + 1
        }
    }

    /**
     * 只重建改动附近那几段的自动层 —— 输入路径上走的就是这里。
     *
     * 一个字符的改动只可能影响所在段落（插入/删除换行时波及相邻两段），
     * 所以成本是一段的长度，和整章是一万字还是一百万字无关。
     * 之前是每键把全篇 span 拆掉重建，段落越多越慢，长章节里那种"顿"就出在这。
     */
    internal fun refreshAutoStyleAround(anchor: Int) {
        val view = editor ?: return
        val editable = view.text ?: return
        if (editable.isEmpty()) return
        val length = editable.length
        if (autoCrossParagraph || length <= AUTO_FULL_STYLE_LIMIT) {
            // 短章每键整章重铺：成本就是段落数（几百次 setSpan），换来的是"整篇一定有色"，
            // 不再依赖任何"铺过没铺过"的记账，少一条状态就少一处"只有光标段有色"的坑。
            refreshAutoStyleAll()
            return
        }
        // 长章：改动那一小段立刻重建，其余靠视口窗口，单键成本与章节长度无关
        val at = anchor.coerceIn(0, length)
        val head = if (at == 0) 0 else paragraphStart(editable, at - 1)
        val from = if (head > 0) paragraphStart(editable, head - 1) else 0
        val tail = paragraphEnd(editable, at)
        val to = if (tail < length) paragraphEnd(editable, tail + 1) else length
        clearAutoSpans(editable, from, to)
        styleParagraphsIn(editable, from, to)
        if (styledWindowFrom < 0 || styledWindowLength != length ||
            at < styledWindowFrom || at > styledWindowTo
        ) {
            refreshAutoStyleWindow()
        }
    }

    /** 视图滚动/布局后由 ChapterEditText 回调：视口变了就补一次着色窗口。 */
    internal fun onVisibleRangeChanged(from: Int, to: Int) {
        if (to <= from) return
        if (hasVisibleRange && from == visibleFrom && to == visibleTo) return
        visibleFrom = from
        visibleTo = to
        hasVisibleRange = true
        val length = editor?.text?.length ?: return
        if (length > AUTO_FULL_STYLE_LIMIT) refreshAutoStyleWindow()
    }

    /**
     * 只给视口附近的段落上色，窗口前后各多铺一屏，滚动时不至于看到没颜色的地带。
     * 短章直接退化成一整篇，和 refreshAutoStyleAll 是同一条路径。
     */
    internal fun refreshAutoStyleWindow() {
        val view = editor ?: return
        val editable = view.text ?: return
        if (editable.isEmpty()) return
        val length = editable.length
        if (length <= AUTO_FULL_STYLE_LIMIT) {
            refreshAutoStyleAll()
            return
        }
        // 视口仍落在已铺好的窗口里就直接走开：每键都会被 update 兜底调到这里，
        // 不能每次都把段落扫一遍去算窗口边界
        if (hasVisibleRange && styledWindowFrom >= 0 && length == styledWindowLength &&
            visibleFrom >= styledWindowFrom && visibleTo <= styledWindowTo
        ) {
            autoStyleSeeded = true
            return
        }
        val anchorFrom: Int
        val anchorTo: Int
        if (hasVisibleRange) {
            anchorFrom = visibleFrom
            anchorTo = visibleTo
        } else {
            // 布局还没好（刚进章节/刚粘贴）：先按光标那一段铺，等 onLayout 回调再补首屏
            val caret = selectionStart.coerceIn(0, length)
            anchorFrom = caret
            anchorTo = caret
        }
        val from = windowStart(editable, anchorFrom)
        val to = windowEnd(editable, anchorTo)
        if (from == styledWindowFrom && to == styledWindowTo && length == styledWindowLength) {
            autoStyleSeeded = true
            return
        }
        clearAutoSpans(editable, from, to)
        styleParagraphsIn(editable, from, to)
        // 已经滑出视口的旧 span 全部丢掉，否则一路滚下去 Editable 里会堆上万条 span
        clearAutoSpans(editable, 0, from)
        clearAutoSpans(editable, to, length)
        styledWindowFrom = from
        styledWindowTo = to
        styledWindowLength = length
        // 窗口铺完就算"这一版正文已经着过色"，别让 update 兜底每帧再重铺一遍
        autoStyleSeeded = true
    }

    private fun windowStart(text: CharSequence, offset: Int): Int {
        val raw = (offset.coerceIn(0, text.length) - AUTO_WINDOW_MARGIN).coerceAtLeast(0)
        return if (raw == 0) 0 else paragraphStart(text, raw)
    }

    private fun windowEnd(text: CharSequence, offset: Int): Int {
        val raw = (offset.coerceIn(0, text.length) + AUTO_WINDOW_MARGIN).coerceAtMost(text.length)
        return paragraphEnd(text, raw)
    }

    private fun resetStyleWindow() {
        styledWindowFrom = -1
        styledWindowTo = -1
        styledWindowLength = -1
    }

    private fun clearAutoSpans(editable: Editable, start: Int, end: Int) {
        if (end <= start) return
        editable.getSpans(start, end, AutoLeadSpan::class.java).forEach { editable.removeSpan(it) }
        editable.getSpans(start, end, AutoTintSpan::class.java).forEach { editable.removeSpan(it) }
    }

    private fun applyAutoStyleIn(editable: Editable, start: Int, end: Int) {
        if (end <= start) return
        val paragraphText = editable.subSequence(start, end).toString()
        if (paragraphText.isEmpty()) return
        if (autoLeadEnabled && autoLeadScale != 1f) {
            for (head in leadOffsetsOf(paragraphText)) {
                val at = start + head
                if (at < 0 || at >= editable.length) continue
                editable.setSpan(
                    AutoLeadSpan(autoLeadScale),
                    at,
                    at + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }
        if (autoGroups.isEmpty()) return
        for (tint in HighlightMatcher.findTints(paragraphText, autoGroups)) {
            val s = start + tint.start
            val e = start + tint.end
            if (s < 0 || e > editable.length || e <= s) continue
            editable.setSpan(
                AutoTintSpan(tint.color.toArgb()),
                s,
                e,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
    }

    private fun paragraphStart(text: CharSequence, offset: Int): Int {
        if (text.isEmpty()) return 0
        var i = offset.coerceIn(0, text.length - 1)
        while (i >= 0 && text[i] != '\n') i--
        return i + 1
    }

    private fun paragraphEnd(text: CharSequence, offset: Int): Int {
        if (text.isEmpty()) return 0
        var i = offset.coerceIn(0, text.length)
        while (i < text.length && text[i] != '\n') i++
        return i
    }

    // ---- 字数增量（只在改动的那几个字符上做加减） ----

    internal fun applyWordDelta(removed: CharSequence?, added: CharSequence?) {
        var next = wordCount
        if (removed != null && removed.isNotEmpty()) next -= countNonSpace(removed)
        if (added != null && added.isNotEmpty()) next += countNonSpace(added)
        wordCount = next.coerceAtLeast(0)
    }

    internal fun resetWordCount(body: String) {
        wordCount = countNonSpace(body)
    }

    private fun countNonSpace(text: CharSequence): Int {
        var n = 0
        for (i in 0 until text.length) if (!text[i].isWhitespace()) n++
        return n
    }

    private fun regionMatches(text: CharSequence, start: Int, target: String): Boolean {
        if (start < 0 || start + target.length > text.length) return false
        for (i in target.indices) if (text[start + i] != target[i]) return false
        return true
    }

    // ---- 段首缩进（真实字符，和旧行为保持一致） ----

    fun normalizeFirstLineIndent(enabled: Boolean): Boolean {
        val view = editor ?: return false
        val editable = view.text ?: return false
        val current = editable.toString()
        val target = if (enabled) current.withFirstLineIndent() else current.stripFirstLineIndent()
        if (target == current) return false
        val caret = selectionStart
        suppressReport = true
        editable.replace(0, editable.length, target)
        autoStyleSeeded = false
        hasVisibleRange = false
        view.setSelection(caret.coerceIn(0, editable.length))
        previousText = target
        text = target
        resetWordCount(target)
        refreshAutoStyleAll()
        syncSelection()
        suppressReport = false
        return true
    }

    fun paragraphIndentMissing(indent: String = FIRST_LINE_INDENT): Boolean {
        val view = editor ?: return false
        val editable = view.text ?: return false
        if (hasSelection) return false
        val body = editable.toString()
        var start = selectionStart.coerceIn(0, body.length)
        while (start > 0 && body[start - 1] != '\n') start--
        var blankEnd = start
        while (blankEnd < body.length && (body[blankEnd] == ' ' || body[blankEnd] == '\u3000' || body[blankEnd] == '\t')) {
            blankEnd++
        }
        if (blankEnd >= body.length || body[blankEnd] == '\n') return false
        return !body.startsWith(indent, start)
    }

    /** 只给光标所在段补缩进，不动其他段落。 */
    fun ensureParagraphIndent(indent: String = FIRST_LINE_INDENT) {
        val view = editor ?: return
        val editable = view.text ?: return
        val body = editable.toString()
        var start = selectionStart.coerceIn(0, body.length)
        while (start > 0 && body[start - 1] != '\n') start--
        if (body.startsWith(indent, start)) return
        var blankEnd = start
        while (blankEnd < body.length && (body[blankEnd] == ' ' || body[blankEnd] == '\u3000' || body[blankEnd] == '\t')) {
            blankEnd++
        }
        // 空段不补缩进：光标停在刚回车出来的空行上时不硬塞两个全角空格，
        // 否则用户退格删缩进会立刻被补回来，手感上像删不掉
        if (blankEnd >= body.length || body[blankEnd] == '\n') return
        val caret = selectionStart
        suppressReport = true
        editable.replace(start, blankEnd, indent)
        val next = (caret + indent.length - (blankEnd - start)).coerceIn(0, editable.length)
        view.setSelection(next)
        previousText = editable.toString()
        text = previousText
        syncSelection()
        suppressReport = false
    }

    // ---- 回车增强 ----

    /**
     * 软键盘回车：先接住符号对跳出与有序列表接序，再补段首缩进。
     * 原生 EditText 没有输入事务，这里在 TextWatcher 里改写，改完把 after 归位。
     */
    internal fun applySmartEnter(
        changeStart: Int,
        changeCount: Int,
        symbols: List<PunctuationSymbol>,
        pairJump: Boolean,
        indentEnabled: Boolean,
    ): Boolean {
        val view = editor ?: return false
        val editable = view.text ?: return false
        if (changeCount !in 1..2 || changeStart < 0) return false
        if (changeStart + changeCount > editable.length) return false
        // 插入内容直接从编辑器里取那两个字符，不再整章 toString 再逐字对 diff
        val insertedPiece = editable.subSequence(changeStart, changeStart + changeCount).toString()
        if (insertedPiece != "\n" && insertedPiece != "\r\n" && insertedPiece != "\r") return false
        var changed = false
        if (insertedPiece.length > 1) {
            editable.replace(changeStart, changeStart + insertedPiece.length, "\n")
            changed = true
        }
        val breakAt = changeStart
        val jump = if (pairJump) {
            // 只看换行所在那一行：括注跨行本来就不跳出，窗口取一段就够，不必整章参与
            val from = if (breakAt == 0) 0 else paragraphStart(editable, breakAt - 1)
            val to = paragraphEnd(editable, min(breakAt + 1, editable.length))
            val head = editable.subSequence(from, breakAt).toString()
            val back = editable.subSequence(min(breakAt + 1, to), to).toString()
            pairJumpTarget(head + back, breakAt - from, symbols)?.let { from + it }
        } else {
            null
        }
        if (jump != null) {
            editable.replace(breakAt, min(breakAt + 1, editable.length), "")
            view.setSelection(jump.coerceAtMost(editable.length))
            finishEnter()
            return true
        }
        val lineStart = if (breakAt == 0) 0 else paragraphStart(editable, breakAt - 1)
        val lineText = editable.subSequence(lineStart, breakAt).toString()
        val match = orderedLineRegex.matchEntire(lineText)
        if (match != null) {
            val indent = match.groupValues[1]
            val delimiter = match.groupValues[3]
            val gap = match.groupValues[4]
            val content = match.groupValues[5]
            if (content.isBlank()) {
                editable.replace(lineStart, min(breakAt, editable.length), "")
                view.setSelection((lineStart + 1).coerceAtMost(editable.length))
                finishEnter()
                return true
            }
            val number = match.groupValues[2].toLongOrNull()
            if (number != null) {
                val inserted = "\n" + indent + (number + 1L) + delimiter + gap
                val end = min(breakAt + 1, editable.length)
                editable.replace(breakAt, end, inserted)
                view.setSelection((breakAt + inserted.length).coerceAtMost(editable.length))
                finishEnter()
                return true
            }
        }
        // 新行补段首缩进：光标所在段若还是空的，就地补两个全角空格
        if (indentEnabled) {
            val caret = view.selectionStart
            if (caret in 0..editable.length) {
                editable.insert(caret, FIRST_LINE_INDENT)
                view.setSelection((caret + FIRST_LINE_INDENT.length).coerceAtMost(editable.length))
            }
        }
        if (!changed && !indentEnabled) return false
        finishEnter()
        return true
    }

    private fun finishEnter() {
        // 正文快照由随后的 syncFromEditor 统一更新，这里不再整章拷贝一次
        syncSelection()
    }

    // ---- 自动替换 ----

    internal fun applyAutoReplace(
        changeStart: Int,
        changeCount: Int,
        rules: List<TextReplacementRule>,
    ): Boolean {
        val view = editor ?: return false
        val editable = view.text ?: return false
        if (rules.isEmpty()) return false
        if (hasSelection) return false
        val cursor = view.selectionStart
        if (cursor < 0 || cursor > editable.length) return false
        // watcher 已经告诉我这次是"在光标前插入 changeCount 个字符"，等价于原来的整篇 diff，
        // 但不用为此拷贝、比对十万字的正文
        if (changeCount <= 0 || changeCount > MAX_INSERTED_LENGTH) return false
        if (changeStart < 0 || changeStart + changeCount != cursor) return false
        var matched: TextReplacementRule? = null
        var matchedLength = 0
        for (candidate in rules) {
            if (!candidate.isEffective) continue
            val trigger = candidate.trigger
            val length = trigger.length
            if (length <= matchedLength || length > cursor) continue
            if (trigger.contains('\n')) continue
            val start = cursor - length
            if (!regionMatches(editable, start, trigger)) continue
            matched = candidate
            matchedLength = length
        }
        val rule = matched ?: return false
        val start = cursor - rule.trigger.length
        editable.replace(start, cursor, rule.replacement)
        view.setSelection((start + rule.replacement.length).coerceIn(0, editable.length))
        syncSelection()
        return true
    }

    // ---- 选区锚点（浮动格式条定位用） ----

    /**
     * 选区首字符的矩形，坐标相对 EditText 自身（已扣除滚动），
     * 外层再加上 AndroidView 在 Box 里的偏移就是屏幕位置。
     */
    fun selectionAnchorRect(): RectF? {
        val view = editor ?: return null
        val layout: Layout = view.layout ?: return null
        val editable = view.text ?: return null
        if (!hasSelection || editable.isEmpty()) return null
        val index = selectionMin.coerceIn(0, editable.length - 1)
        val line = layout.getLineForOffset(index)
        val path = android.graphics.Path()
        layout.getSelectionPath(index, index + 1, path)
        val bounds = RectF()
        path.computeBounds(bounds, true)
        val left = if (bounds.isEmpty) layout.getPrimaryHorizontal(index) else bounds.left
        val right = if (bounds.isEmpty) left + 1f else bounds.right
        val top = layout.getLineTop(line).toFloat()
        val bottom = layout.getLineBottom(line).toFloat()
        return RectF(
            view.paddingLeft + left,
            view.paddingTop + top - view.scrollY,
            view.paddingLeft + right,
            view.paddingTop + bottom - view.scrollY,
        )
    }

    /** 把指定段落滚到可见位置，跳转定位用。 */
    fun scrollToOffset(offset: Int) {
        val view = editor ?: return
        val layout: Layout = view.layout ?: return
        val editable = view.text ?: return
        if (editable.isEmpty()) return
        val index = offset.coerceIn(0, editable.length - 1)
        val line = layout.getLineForOffset(index)
        val y = layout.getLineTop(line)
        view.scrollTo(0, (y - view.height / 3).coerceAtLeast(0))
    }

    internal companion object {
        // 正文不超过这个长度时整章铺满着色：几百段、几千次 setSpan 还在可接受范围，
        // 好处是无论从哪条路径进来，整篇都一定有颜色。
        const val AUTO_FULL_STYLE_LIMIT = 4_000

        // 长章节的着色窗口比视口前后各多铺这么多字符，约一屏有余，滚动时不留空白地带
        const val AUTO_WINDOW_MARGIN = 1_200

        private const val MAX_INSERTED_LENGTH = 64
    }
}

/** 用户层样式：一条 span 完整表达一段 RichSpan，读写都是一对一。 */
internal class UserRichSpan(val rich: RichSpan) : MetricAffectingSpan() {
    override fun updateDrawState(tp: TextPaint) {
        applyTo(tp)
    }

    override fun updateMeasureState(tp: TextPaint) {
        applyTo(tp)
    }

    private fun applyTo(tp: TextPaint) {
        var typeface: Typeface? = tp.typeface
        if (rich.bold && typeface?.isBold != true) {
            typeface = Typeface.create(typeface, Typeface.BOLD)
        }
        if (rich.italic && typeface?.isItalic != true) {
            typeface = Typeface.create(typeface, Typeface.ITALIC)
        }
        tp.typeface = typeface
        if (rich.underline) tp.isUnderlineText = true
        if (rich.strike) tp.isStrikeThruText = true
        if (rich.colorArgb != 0) tp.color = rich.colorArgb
        if (rich.sizeScale != 1f) tp.textSize = tp.textSize * rich.sizeScale
    }
}

/** 自动层：段首放大。只改显示，不参与落盘。 */
internal class AutoLeadSpan(private val scale: Float) : MetricAffectingSpan() {
    override fun updateDrawState(tp: TextPaint) {
        tp.textSize = tp.textSize * scale
    }

    override fun updateMeasureState(tp: TextPaint) {
        tp.textSize = tp.textSize * scale
    }
}

/** 自动层：高亮色块。 */
internal class AutoTintSpan(private val color: Int) : CharacterStyle() {
    override fun updateDrawState(tp: TextPaint) {
        tp.color = color
    }
}

/** 有序列表行前缀：缩进 + 序号 + 分隔符 + 空白 + 正文。 */
private val orderedLineRegex = Regex("^(\\s*)(\\d{1,9})([.)])(\\s+)(.*)$")

/** 计算回车后光标该跳到哪；不需要跳出时返回 null。和 Compose 版保持同一套判定。 */
private fun pairJumpTarget(text: String, caret: Int, symbols: List<PunctuationSymbol>): Int? {
    if (caret <= 0 || caret > text.length) return null
    val ordered = symbols.filter { it.symbol.isNotEmpty() && !it.closing.isNullOrEmpty() }
        .sortedByDescending { it.symbol.length }
    for (symbol in ordered) {
        val open = symbol.symbol
        val close = symbol.closing ?: continue
        val openStart = text.lastIndexOf(open, caret - 1)
        if (openStart < 0) continue
        val openEnd = openStart + open.length
        if (openEnd > caret) continue
        if (open.length == 1 && hasSameNeighbor(text, openStart, open[0])) continue
        val inside = text.substring(openEnd, caret)
        if ('\n' in inside || close in inside) continue
        val closeStart = text.indexOf(close, caret)
        if (closeStart < 0) continue
        val tail = text.substring(caret, closeStart)
        if ('\n' in tail || open in tail) continue
        if (close.length == 1 && hasSameNeighbor(text, closeStart, close[0])) continue
        return closeStart + close.length
    }
    return null
}

private fun hasSameNeighbor(text: String, index: Int, ch: Char): Boolean {
    val before = if (index > 0) text[index - 1] else null
    val after = if (index + 1 < text.length) text[index + 1] else null
    return before == ch || after == ch
}

private fun alignmentOf(align: String): Layout.Alignment = when (align) {
    "center" -> Layout.Alignment.ALIGN_CENTER
    "end" -> Layout.Alignment.ALIGN_OPPOSITE
    else -> Layout.Alignment.ALIGN_NORMAL
}

private fun alignNameOf(alignment: Layout.Alignment): String = when (alignment) {
    Layout.Alignment.ALIGN_CENTER -> "center"
    Layout.Alignment.ALIGN_OPPOSITE -> "end"
    else -> "start"
}

/** 同一属性后者覆盖前者，和 Compose 版的 mergeWith 一致。 */
private fun RichSpan.mergeWith(other: RichSpan): RichSpan = copy(
    bold = bold || other.bold,
    italic = italic || other.italic,
    underline = underline || other.underline,
    strike = strike || other.strike,
    colorArgb = if (other.colorArgb != 0) other.colorArgb else colorArgb,
    sizeScale = if (other.sizeScale != 1f) other.sizeScale else sizeScale,
)

/** RichSpan 里颜色是 ARGB 整数，这里避免 Compose Color 与 Android Int 混用。 */
internal fun RichSpan.colorOrZero(): Int = colorArgb

internal fun argbOf(color: Color): Int = color.toArgb()