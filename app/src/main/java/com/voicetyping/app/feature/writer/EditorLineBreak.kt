package com.voicetyping.app.feature.writer

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.text.TextRange

/** 有序列表行前缀：缩进 + 序号 + 分隔符 + 空白 + 正文。 */
private val orderedLineRegex = Regex("^(\\s*)(\\d{1,9})([.)])(\\s+)(.*)$")

/**
 * 回车增强：在输入事务里接管软键盘提交的换行符。
 *
 * 处理两件事：
 * 1. 成对符号中间按回车 → 不换行，光标直接跳到右符号右侧（"跳出"引号、括号）；
 * 2. 有序列表行内按回车 → 新行自动接续序号（空项回车则退出列表）。
 *
 * 其余情况返回 false，交回输入框默认的换行行为。
 *
 * @param before 本次输入前的正文，用于定位刚刚插入的换行符位置
 * @param symbols 快捷输入的成对符号，用于识别光标两侧的符号对
 */
internal fun TextFieldBuffer.applySmartLineBreak(
    before: String,
    symbols: List<PunctuationSymbol>,
): Boolean {
    val after = asCharSequence().toString()
    if (after.length != before.length + 1) return false

    var head = 0
    while (head < before.length && before[head] == after[head]) head++
    var tail = 0
    while (tail < before.length - head &&
        before[before.length - 1 - tail] == after[after.length - 1 - tail]
    ) {
        tail++
    }
    val insertedStart = head
    val insertedEnd = after.length - tail
    if (insertedEnd - insertedStart != 1) return false
    if (after[insertedStart] != '\n') return false

    val breakAt = insertedStart

    // 1) 成对符号跳出：光标两侧分别是开符号与闭符号，回车只把光标挪到右符号之后。
    val closing = closingSymbolAt(before, breakAt, symbols)
    if (closing != null) {
        replace(breakAt, breakAt + 1, "")
        selection = TextRange((breakAt + closing.length).coerceAtMost(length))
        return true
    }

    // 2) 有序列表接续：沿用当前行的缩进与分隔符，序号加一。
    val lineStart = if (breakAt == 0) 0 else before.lastIndexOf('\n', breakAt - 1) + 1
    val lineText = before.substring(lineStart, breakAt)
    val match = orderedLineRegex.matchEntire(lineText) ?: return false
    val indent = match.groupValues[1]
    val delimiter = match.groupValues[3]
    val gap = match.groupValues[4]
    val content = match.groupValues[5]

    if (content.isBlank()) {
        // 空列表项再回车：去掉前缀退出列表，只留下换行，避免序号无限叠加。
        replace(lineStart, breakAt, "")
        selection = TextRange((lineStart + 1).coerceAtMost(length))
        return true
    }

    val next = (match.groupValues[2].toLongOrNull() ?: return false) + 1L
    val inserted = "\n" + indent + next + delimiter + gap
    replace(breakAt, breakAt + 1, inserted)
    selection = TextRange((breakAt + inserted.length).coerceAtMost(length))
    return true
}

/** 光标位置 [caret] 左侧正好是开符号、右侧正好是同组闭符号时，返回闭符号。 */
private fun closingSymbolAt(
    text: String,
    caret: Int,
    symbols: List<PunctuationSymbol>,
): String? {
    if (caret <= 0 || caret > text.length) return null
    for (symbol in symbols) {
        val close = symbol.closing ?: continue
        val open = symbol.symbol
        if (open.isEmpty() || close.isEmpty()) continue
        if (caret < open.length) continue
        if (!text.startsWith(open, caret - open.length)) continue
        if (!text.startsWith(close, caret)) continue
        return close
    }
    return null
}