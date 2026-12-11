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
 * @param pairJump 成对符号跳出开关，关闭后回车一律按普通换行处理
 */
internal fun TextFieldBuffer.applySmartLineBreak(
    before: String,
    symbols: List<PunctuationSymbol>,
    pairJump: Boolean = true,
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

    // 1) 成对符号跳出：回车不落进符号里，直接把光标挪到右符号之后。
    //    符号中间夹着内容时同样能跳出，否则在引号里写完一句再回车就会卡在符号内。
    val jump = if (pairJump) pairJumpTarget(before, breakAt, symbols) else null
    if (jump != null) {
        replace(breakAt, breakAt + 1, "")
        selection = TextRange(jump.coerceAtMost(length))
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

/**
 * 计算回车后光标该跳到哪；不需要跳出时返回 null。
 *
 * 只要光标位于某对符号内部就算命中，中间夹着自己刚写的正文也一样，
 * 这样才能在引号、括号里写完一句后正常退出。同时要求区间内不跨换行、
 * 不出现反向符号，避免把跨段落的引号误判成一对，回车时把光标弹到很远的地方。
 */
private fun pairJumpTarget(
    text: String,
    caret: Int,
    symbols: List<PunctuationSymbol>,
): Int? {
    if (caret <= 0 || caret > text.length) return null
    for (symbol in symbols) {
        val close = symbol.closing ?: continue
        val open = symbol.symbol
        if (open.isEmpty() || close.isEmpty()) continue

        val openStart = text.lastIndexOf(open, caret - 1)
        if (openStart < 0) continue
        val openEnd = openStart + open.length
        if (openEnd > caret) continue
        val inside = text.substring(openEnd, caret)
        if ('\n' in inside || close in inside) continue

        val closeStart = text.indexOf(close, caret)
        if (closeStart < 0) continue
        val tail = text.substring(caret, closeStart)
        if ('\n' in tail || open in tail) continue
        return closeStart + close.length
    }
    return null
}