package com.voicetyping.app.feature.writer

import android.graphics.RectF
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.voicetyping.app.data.RichBody
import com.voicetyping.app.data.RichParagraph
import com.voicetyping.app.data.RichSpan
import com.voicetyping.app.feature.richtext.FIRST_LINE_INDENT
import com.voicetyping.app.feature.writer.virtual.LineVirtualEditorView
import kotlin.math.max
import kotlin.math.min

/**
 * 章节编辑器句柄：向上提供正文、选区、用户样式读写能力，向下挂在行虚拟化内核上。
 *
 * 内核（[LineVirtualEditorView]）按段落切行、只排可见行，单次输入的成本与章节长度无关；
 * 本类只做三件事：把内核状态翻译成 Compose 可读的快照、维护字数与落盘用的富文本、
 * 以及输入增强（智能回车、自动替换、段首缩进）。
 *
 * 样式分两层，语义和以前一致：
 * - 用户层（[RichSpan] / [RichParagraph]）：用户主动点的加粗/颜色/对齐，随正文落盘，
 *   偏移由内核在每次编辑时跟着正文一起修正，不需要重建整章；
 * - 自动层（句首放大、对话高亮）：只影响显示，落盘里没有它们，退格也删不掉。
 */
class ChapterEditorHandle {
    internal var editor: LineVirtualEditorView? = null
        private set

    /** 内核是否已挂上。Compose 侧要等它为 true 再回灌正文，否则整章恢复会落空。 */
    var attached by mutableStateOf(false)
        private set

    /**
     * 正文快照：读内核里那份缓存，编辑后失效、下次读取时重建。
     * Compose 侧请读 [composeText]，由 [commitSnapshot] 在停手后统一提交，避免每键整体重组。
     */
    val text: String
        get() = editor?.model?.text ?: ""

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

    internal var suppressReport = false

    internal var previousText: String = ""

    /** 全章非空白字数：输入路径上靠局部差异加减，只有输入增强改过正文时才整篇重算。 */
    var wordCount: Int = 0
        private set

    var composeWordCount by mutableIntStateOf(0)
        private set

    // ---- 内核回调，供 Compose 侧挂载 ----
    internal var onScroll: ((scrollY: Int, maxScroll: Int) -> Unit)? = null
    internal var onContentHeight: (() -> Unit)? = null
    internal var onText: ((String) -> Unit)? = null
    internal var onSelection: (() -> Unit)? = null

    // ---- 自动排版层参数：段首放大与高亮词库 ----
    private var autoLeadEnabled = false
    private var autoLeadScale = 1f
    private var autoGroups: List<HighlightGroup> = emptyList()

    // ---- 输入增强参数：符号对、自动替换规则、段首缩进开关 ----
    internal var pairSymbols: List<PunctuationSymbol> = emptyList()
    internal var pairJumpEnabled = false
    internal var firstLineIndentEnabled = false
    internal var autoReplaceRules: List<TextReplacementRule> = emptyList()

    /** 输入增强过程中会再改一次正文，用它挡住回调递归。 */
    private var enhancing = false

    internal fun attach(view: LineVirtualEditorView) {
        editor = view
        attached = true
        view.onSelectionChanged = {
            syncSelection()
            updateComposing()
            onSelection?.invoke()
        }
        view.onTextChanged = { start, removedLength, insertedLength, removedText, insertedText ->
            onUserTextChanged(start, removedLength, insertedLength, removedText, insertedText)
        }
        view.onScrollChanged = { scrollY, maxScroll -> onScroll?.invoke(scrollY, maxScroll) }
        view.onContentHeightChanged = { onContentHeight?.invoke() }
        view.setAutoStyleParams(autoLeadEnabled, autoLeadScale, autoGroups)
        val body = view.model.text
        previousText = body
        resetWordCount(body)
        selectionStart = view.caret
        selectionEnd = view.caret
        composing = false
    }

    internal fun detach(view: LineVirtualEditorView) {
        if (editor === view) {
            view.onTextChanged = null
            view.onSelectionChanged = null
            view.onScrollChanged = null
            view.onContentHeightChanged = null
            editor = null
            attached = false
        }
    }

    /** 内核状态已自带快照，这里只负责同步选区。 */
    internal fun syncFromEditor() {
        syncSelection()
    }

    internal fun commitSnapshot() {
        val body = text
        if (composeText != body) composeText = body
        if (composeWordCount != wordCount) composeWordCount = wordCount
        updateComposing()
    }

    internal fun syncSelection() {
        val view = editor ?: return
        val start = view.caret
        val end = view.selectionAnchor
        if (start != selectionStart) selectionStart = start
        if (end != selectionEnd) selectionEnd = end
    }

    private fun updateComposing() {
        val view = editor ?: return
        val value = view.isComposing
        if (composing != value) composing = value
    }

    internal fun setComposing(value: Boolean) {
        if (composing != value) composing = value
    }

    // ---- 基础编辑操作 ----

    fun setSelection(start: Int, end: Int = start) {
        val view = editor ?: return
        view.selectRange(start, end)
        syncSelection()
    }

    /** 整篇替换，光标落到指定位置。整理段落、切章恢复都走这里。 */
    fun replaceAll(raw: String, caret: Int = raw.length) {
        val view = editor ?: return
        suppressReport = true
        view.setText(raw)
        view.model.clearUserStyles()
        view.setSelectionTo(caret.coerceIn(0, raw.length))
        view.refreshLayout()
        previousText = raw
        resetWordCount(raw)
        syncSelection()
        suppressReport = false
    }

    /** 在光标处插入文本，[caretOffset] 是插入后光标相对插入起点的位置。 */
    fun insertAtCursor(raw: String, caretOffset: Int = raw.length) {
        val view = editor ?: return
        if (hasSelection) {
            view.replaceRange(selectionMin, selectionMax, raw, selectionMin + caretOffset)
        } else {
            view.replaceRange(view.caret, view.caret, raw, view.caret + caretOffset)
        }
        resetWordCount(view.model.text)
        syncSelection()
    }

    fun replaceRange(start: Int, end: Int, raw: String, caret: Int = start + raw.length) {
        val view = editor ?: return
        view.replaceRange(start, end, raw, caret)
        resetWordCount(view.model.text)
        syncSelection()
    }

    fun selectedText(): String {
        val view = editor ?: return ""
        if (!hasSelection) return ""
        return view.model.substring(selectionMin, selectionMax)
    }

    // ---- 富文本读写 ----

    fun restoreRichBody(body: RichBody, baseFontSizeSp: Float) {
        val view = editor ?: return
        val safe = body.sanitize()
        suppressReport = true
        view.setText(safe.text)
        val model = view.model
        model.spans.clear()
        model.paragraphs.clear()
        val length = model.length
        for (span in safe.spans) {
            if (span.start < 0 || span.end > length || span.end <= span.start) continue
            model.spans.add(span)
        }
        for (paragraph in safe.paragraphs) {
            if (paragraph.start < 0 || paragraph.end > length || paragraph.end <= paragraph.start) continue
            model.paragraphs.add(paragraph)
        }
        view.setSelectionTo(length)
        view.refreshLayout()
        previousText = safe.text
        resetWordCount(safe.text)
        selectionStart = length
        selectionEnd = length
        suppressReport = false
    }

    fun collectRichBody(baseFontSizeSp: Float): RichBody {
        val view = editor ?: return RichBody(text)
        val model = view.model
        val value = model.text
        if (value.isEmpty()) return RichBody("")
        val length = model.length
        val spans = model.spans.mapNotNull { span ->
            if (span.start < 0 || span.end > length || span.end <= span.start) null else span
        }.filter {
            it.bold || it.italic || it.underline || it.strike || it.colorArgb != 0 || it.sizeScale != 1f
        }
        val paragraphs = model.paragraphs.mapNotNull { paragraph ->
            if (paragraph.start < 0 || paragraph.end > length || paragraph.end <= paragraph.start) {
                null
            } else {
                paragraph
            }
        }
        return RichBody(value, spans, paragraphs).sanitize()
    }

    fun currentSelectionSpan(baseFontSizeSp: Float): RichSpan {
        val view = editor ?: return RichSpan(0, 0)
        if (!hasSelection) return RichSpan(0, 0)
        val s = selectionMin.coerceIn(0, view.model.length)
        val t = selectionMax.coerceIn(s, view.model.length)
        if (t <= s) return RichSpan(0, 0)
        var acc = RichSpan(0, 0)
        for (span in view.model.spansIn(s, t).sortedBy { it.start }) {
            acc = acc.mergeWith(span)
        }
        return acc
    }

    /**
     * 给选区套一次样式变换：先抹掉选区内的旧用户样式，再写回合并结果。
     * 同一段文字点多少次加粗、换多少次颜色，落盘永远只有一条 span。
     */
    fun applySelectionSpan(baseFontSizeSp: Float, transform: (RichSpan) -> RichSpan) {
        val view = editor ?: return
        if (!hasSelection) return
        val model = view.model
        val s = selectionMin.coerceIn(0, model.length)
        val t = selectionMax.coerceIn(s, model.length)
        if (t <= s) return
        val next = transform(currentSelectionSpan(baseFontSizeSp))
        model.spans.removeAll { it.end > s && it.start < t }
        val hasAny = next.bold || next.italic || next.underline || next.strike ||
            next.colorArgb != 0 || next.sizeScale != 1f
        if (hasAny) {
            model.spans.add(next.copy(start = s, end = t))
            model.spans.sortBy { it.start }
        }
        view.refreshLayout()
    }

    fun clearSelectionStyles() {
        val view = editor ?: return
        if (!hasSelection) return
        val model = view.model
        val s = selectionMin.coerceIn(0, model.length)
        val t = selectionMax.coerceIn(s, model.length)
        if (t <= s) return
        model.spans.removeAll { it.end > s && it.start < t }
        model.paragraphs.removeAll { it.end > s && it.start < t }
        view.refreshLayout()
    }

    // ---- 自动排版层：内核按行实时着色，这里只负责把参数递下去 ----

    internal fun setAutoStyleParams(
        leadEnabled: Boolean,
        leadScale: Float,
        groups: List<HighlightGroup>,
    ): Boolean {
        val changed = autoLeadEnabled != leadEnabled ||
            autoLeadScale != leadScale ||
            autoGroups != groups
        if (!changed) return false
        autoLeadEnabled = leadEnabled
        autoLeadScale = leadScale
        autoGroups = groups
        HighlightMatcher.clearParagraphCache()
        editor?.setAutoStyleParams(leadEnabled, leadScale, groups)
        return true
    }

    internal fun needsAutoStyleSeed(): Boolean = false

    internal fun refreshAutoStyleAll() {
        HighlightMatcher.clearParagraphCache()
        editor?.setAutoStyleParams(autoLeadEnabled, autoLeadScale, autoGroups)
        editor?.refreshLayout()
    }

    internal fun refreshAutoStyleAround(anchor: Int) {
        // 内核只重排被改到的那一行，这里不需要做任何窗口记账
    }

    internal fun onVisibleRangeChanged(from: Int, to: Int) {
        // 内核按视口现排现画，滚动不再需要补着色窗口
    }

    internal fun refreshAutoStyleWindow() {
        // 同上：没有窗口概念
    }

    // ---- 字数增量 ----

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

    // ---- 输入路径：字数、回车增强、自动替换 ----

    /**
     * 内核每次用户输入后回调到这里。
     *
     * 只有"插入一个换行"和"插入一个字符"两种情形需要再动一次正文（回车接序、自动替换），
     * 其余情况就是加减字数，不做任何全文扫描。
     */
    private fun onUserTextChanged(
        start: Int,
        removedLength: Int,
        insertedLength: Int,
        removedText: String,
        insertedText: String,
    ) {
        val view = editor ?: return
        if (enhancing) return
        syncSelection()
        updateComposing()
        applyWordDelta(removedText, insertedText)
        if (removedLength == 0 && insertedLength > 0) {
            enhancing = true
            var touched = false
            try {
                if (insertedText == "\n" || insertedText == "\r\n" || insertedText == "\r") {
                    touched = applySmartEnter(start, insertedText)
                } else if (insertedLength == 1) {
                    touched = applyAutoReplace()
                }
            } catch (_: Throwable) {
                // 输入增强只是顺手做的好事，出错也只是这次没补缩进/没接序，正文必须留在原地
            } finally {
                enhancing = false
                if (touched) resetWordCount(view.model.text)
                syncSelection()
                updateComposing()
            }
        }
        onText?.invoke(view.model.text)
    }

    // ---- 段首缩进（真实字符，和旧行为保持一致） ----

    fun normalizeFirstLineIndent(enabled: Boolean): Boolean {
        val view = editor ?: return false
        val model = view.model
        if (model.isEmpty()) return false
        var changed = false
        // 从最后一段往前改，前面的偏移不受影响，样式区间也就不会飘
        for (line in model.lineCount - 1 downTo 0) {
            val start = model.lineStart(line)
            val end = model.lineEnd(line)
            if (end <= start) continue
            val raw = model.substring(start, end)
            val trimmed = raw.trimStart(' ', '\u3000', '\t')
            if (trimmed.isEmpty()) continue
            val want = if (enabled) FIRST_LINE_INDENT + trimmed else trimmed
            if (want != raw) {
                view.replaceRangeSilent(start, end, want)
                changed = true
            }
        }
        if (changed) {
            view.refreshLayout()
            resetWordCount(model.text)
            syncSelection()
        }
        return changed
    }

    fun paragraphIndentMissing(indent: String = FIRST_LINE_INDENT): Boolean {
        val view = editor ?: return false
        if (hasSelection) return false
        val model = view.model
        val body = model.text
        var start = view.caret.coerceIn(0, body.length)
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
        val model = view.model
        val body = model.text
        var start = view.caret.coerceIn(0, body.length)
        while (start > 0 && body[start - 1] != '\n') start--
        if (body.startsWith(indent, start)) return
        var blankEnd = start
        while (blankEnd < body.length && (body[blankEnd] == ' ' || body[blankEnd] == '\u3000' || body[blankEnd] == '\t')) {
            blankEnd++
        }
        // 空段不补缩进：光标停在刚回车出来的空行上时不硬塞两个全角空格，
        // 否则用户退格删缩进会立刻被补回来，手感上像删不掉
        if (blankEnd >= body.length || body[blankEnd] == '\n') return
        view.replaceRangeSilent(start, blankEnd, indent)
        resetWordCount(model.text)
        syncSelection()
    }

    // ---- 回车增强 ----

    /**
     * 软键盘回车：先接住符号对跳出与有序列表接序，再补段首缩进。
     * 全程在内核里就地改写，不碰整章正文。
     */
    private fun applySmartEnter(breakAt: Int, inserted: String): Boolean {
        val view = editor ?: return false
        val model = view.model
        var at = breakAt.coerceIn(0, model.length)
        var changed = false
        if (inserted.length > 1) {
            // \r\n 归一成单个换行，否则每按一次回车会跳两行
            view.replaceRangeSilent(at, at + inserted.length, "\n")
            changed = true
        }
        if (at >= model.length || model.charAt(at) != '\n') {
            return changed
        }
        if (pairJumpEnabled && pairSymbols.isNotEmpty()) {
            val prevLine = if (at == 0) 0 else model.lineOf(at - 1)
            val headStart = model.lineStart(prevLine)
            val head = if (at > headStart) model.substring(headStart, at) else ""
            val nextLine = model.lineOf((at + 1).coerceAtMost(model.length))
            val nextStart = model.lineStart(nextLine)
            val nextEnd = model.lineEnd(nextLine)
            val back = if (nextEnd > nextStart) model.substring(nextStart, nextEnd) else ""
            val joined = head + back
            val caretInJoined = head.length
            val jump = pairJumpTarget(joined, caretInJoined, pairSymbols)
            if (jump != null) {
                view.replaceRangeSilent(at, at + 1, "")
                view.moveCaret((headStart + jump).coerceIn(0, model.length))
                return true
            }
        }
        val prevLine = if (at == 0) 0 else model.lineOf(at - 1)
        val lineStart = model.lineStart(prevLine)
        val lineText = model.substring(lineStart, at)
        val match = orderedLineRegex.matchEntire(lineText)
        if (match != null) {
            val indent = match.groupValues[1]
            val delimiter = match.groupValues[3]
            val gap = match.groupValues[4]
            val content = match.groupValues[5]
            if (content.isBlank()) {
                // 空序号行：回车等于结束列表，把序号前缀整段删掉
                view.replaceRangeSilent(lineStart, at + 1, "")
                view.moveCaret(lineStart.coerceIn(0, model.length))
                return true
            }
            val number = match.groupValues[2].toLongOrNull()
            if (number != null) {
                val insertedNext = "\n" + indent + (number + 1L) + delimiter + gap
                view.replaceRangeSilent(at, at + 1, insertedNext)
                view.moveCaret((at + insertedNext.length).coerceIn(0, model.length))
                return true
            }
        }
        if (firstLineIndentEnabled) {
            val caret = view.caret
            view.replaceRangeSilent(caret, caret, FIRST_LINE_INDENT)
            view.moveCaret((caret + FIRST_LINE_INDENT.length).coerceIn(0, model.length))
            return true
        }
        return changed
    }

    // ---- 自动替换 ----

    private fun applyAutoReplace(): Boolean {
        val view = editor ?: return false
        if (autoReplaceRules.isEmpty()) return false
        if (hasSelection) return false
        val model = view.model
        val cursor = view.caret
        if (cursor <= 0 || cursor > model.length) return false
        var matched: TextReplacementRule? = null
        var matchedLength = 0
        for (rule in autoReplaceRules) {
            if (!rule.isEffective) continue
            val trigger = rule.trigger
            if (trigger.length <= matchedLength || trigger.length > cursor) continue
            if (trigger.contains('\n')) continue
            val start = cursor - trigger.length
            if (model.substring(start, cursor) != trigger) continue
            matched = rule
            matchedLength = trigger.length
        }
        val rule = matched ?: return false
        val start = cursor - rule.trigger.length
        view.replaceRangeSilent(start, cursor, rule.replacement)
        view.moveCaret((start + rule.replacement.length).coerceIn(0, model.length))
        return true
    }

    // ---- 选区锚点（浮动格式条定位用） ----

    /** 选区首字符的矩形，坐标相对编辑器视图（已扣除滚动）。 */
    fun selectionAnchorRect(): RectF? {
        val view = editor ?: return null
        val bounds = view.selectionBoundsInView() ?: return null
        // 浮层挂在选区上方正中：挂左端会让长选区里的工具条越看越偏
        val midX = (bounds.left + bounds.right) / 2f
        return RectF(midX, bounds.top, midX, bounds.top)
    }

    /** 把指定段落滚到可见位置，跳转定位用。 */
    fun scrollToOffset(offset: Int) {
        editor?.scrollToOffset(offset)
    }

    internal companion object {
        const val AUTO_FULL_STYLE_LIMIT = 4_000
        const val AUTO_WINDOW_MARGIN = 1_200
    }
}

/** 有序列表行前缀：缩进 + 序号 + 分隔符 + 空白 + 正文。 */
private val orderedLineRegex = Regex("^(\\s*)(\\d{1,9})([.)])(\\s+)(.*)$")

/** 计算回车后光标该跳到哪；不需要跳出时返回 null。 */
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

/** 同一属性后者覆盖前者，和 Compose 版的 mergeWith 一致。 */
private fun RichSpan.mergeWith(other: RichSpan): RichSpan = copy(
    bold = bold || other.bold,
    italic = italic || other.italic,
    underline = underline || other.underline,
    strike = strike || other.strike,
    colorArgb = if (other.colorArgb != 0) other.colorArgb else colorArgb,
    sizeScale = if (other.sizeScale != 1f) other.sizeScale else sizeScale,
)