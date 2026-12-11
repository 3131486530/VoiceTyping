package com.voicetyping.app.feature.writer

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.text.TextRange

/** 有序列表行前缀：缩进 + 序号 + 分隔符 + 空白 + 正文。 */
private val orderedLineRegex = Regex("^(\\s*)(\\d{1,9})([.)])(\\s+)(.*)$")

/** Markdown 的成对标记，与快捷输入栏的标点共用同一套回车跳出逻辑。
 *
 * 顺序只影响可读性：匹配时统一按符号长度从长到短尝试，`**` 永远先于 `*`。
 * 单字符标记（`*`、`_`）另加同族边界校验，避免把 `**粗体**` 里的单星当成斜体开符号。
 */
internal val markdownPairSymbols: List<PunctuationSymbol> = listOf(
    PunctuationSymbol("**", closing = "**"),
    PunctuationSymbol("__", closing = "__"),
    PunctuationSymbol("~~", closing = "~~"),
    PunctuationSymbol("`", closing = "`"),
    PunctuationSymbol("*", closing = "*"),
    PunctuationSymbol("_", closing = "_"),
    PunctuationSymbol("[", closing = "]"),
)

/** 回车增强：在输入事务里接管软键盘提交的换行符。处理两件事：
 * 1. 成对符号（引号、括号、Markdown 标记）中间按回车 → 不换行，光标直接跳到右符号右侧；
 * 2. 有序列表行内按回车 → 新行自动接续序号（空项回车则退出列表）。
 * 其余情况返回 false，交回输入框默认的换行行为。
 */
internal fun TextFieldBuffer.applySmartLineBreak(before: String, symbols: List<PunctuationSymbol>, pairJump: Boolean = true): Boolean {
    val after = asCharSequence().toString()
    val delta = after.length - before.length
    // 软键盘回车有的输入法提交 "\n"，有的提交 "\r\n"，两者都要接住；
    // 之前只认长度差 1，遇到回车换行双字符就漏过，正文里留下两个换行，视觉上跳两行。
    if (delta !in 1..2) return false
    var head = 0; while(head < before.length && before[head] == after[head]) head++
    var tail = 0; while(tail < before.length - head && before[before.length - 1 - tail] == after[after.length - 1 - tail]) { tail++ }
    val insertedStart = head; val insertedEnd = after.length - tail
    val insertedPiece = after.substring(insertedStart, insertedEnd)
    if (insertedPiece != "\n" && insertedPiece != "\r\n" && insertedPiece != "\r") return false
    // 双字符换行归一成单个换行，保证一次回车只前进一行
    if (insertedPiece.length > 1) replace(insertedStart, insertedEnd, "\n")
    val breakAt = insertedStart
    val jump = if (pairJump) pairJumpTarget(before, breakAt, symbols) else null
    if (jump != null) { replace(breakAt, breakAt + 1, ""); selection = TextRange(jump.coerceAtMost(length)); return true }
    val lineStart = if (breakAt == 0) 0 else before.lastIndexOf('\n', breakAt - 1) + 1
    val lineText = before.substring(lineStart, breakAt)
    val match = orderedLineRegex.matchEntire(lineText) ?: return false
    val indent = match.groupValues[1]; val delimiter = match.groupValues[3]; val gap = match.groupValues[4]; val content = match.groupValues[5]
    if (content.isBlank()) { replace(lineStart, breakAt, ""); selection = TextRange((lineStart + 1).coerceAtMost(length)); return true }
    val next = (match.groupValues[2].toLongOrNull() ?: return false) + 1L
    val inserted = "\n" + indent + next + delimiter + gap
    replace(breakAt, breakAt + 1, inserted)
    selection = TextRange((breakAt + inserted.length).coerceAtMost(length))
    return true
}

/** 计算回车后光标该跳到哪；不需要跳出时返回 null。
 *
 * 只要光标位于某对符号内部就算命中，中间夹着自己刚写的正文也一样，这样才能在引号、括号、
 * 加粗里写完一句后正常退出。长标记优先匹配，防止 `**` 被单字符 `*` 抢先拆开。
 */
private fun pairJumpTarget(text: String, caret: Int, symbols: List<PunctuationSymbol>): Int? {
    if (caret <= 0 || caret > text.length) return null
    val ordered = symbols.filter { !it.symbol.isEmpty() && !it.closing.isNullOrEmpty() }
        .sortedByDescending { it.symbol.length }
    for (symbol in ordered) {
        val open = symbol.symbol
        val close = symbol.closing ?: continue
        val openStart = text.lastIndexOf(open, caret - 1)
        if (openStart < 0) continue
        val openEnd = openStart + open.length
        if (openEnd > caret) continue
        // 单字符开符号若紧贴同类字符，说明它属于更长的标记（如 `**` 的第一个星），不参与配对
        if (open.length == 1 && hasSameNeighbor(text, openStart, open[0])) continue
        val inside = text.substring(openEnd, caret)
        if ('\n' in inside || close in inside) continue
        val closeStart = text.indexOf(close, caret)
        if (closeStart < 0) continue
        val tail = text.substring(caret, closeStart)
        if ('\n' in tail || open in tail) continue
        // 单字符闭符号同理：紧贴同类字符时属于更长的标记，继续向后找真正的闭符号
        if (close.length == 1 && hasSameNeighbor(text, closeStart, close[0])) continue
        return closeStart + close.length
    }
    return null
}

/** 指定位置左右是否紧邻同一字符，用来识别"这个符号其实是双符号的一半"。 */
private fun hasSameNeighbor(text: String, index: Int, ch: Char): Boolean {
    val before = if (index > 0) text[index - 1] else null
    val after = if (index + 1 < text.length) text[index + 1] else null
    return before == ch || after == ch
}