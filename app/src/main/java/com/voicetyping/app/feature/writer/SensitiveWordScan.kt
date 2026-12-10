package com.voicetyping.app.feature.writer

/** 章节内的单行敏感词命中。 */
data class SensitiveWordHit(
    val lineNumber: Int,
    val lineContent: String,
    val matchCount: Int,
    val startOffset: Int,
    val firstMatchOffset: Int,
)

/** 单个章节的敏感词扫描结果。 */
data class SensitiveWordResult(
    val chapterId: String,
    val title: String,
    val order: Int,
    val totalMatches: Int,
    val hits: List<SensitiveWordHit>,
)

/** 统计一行文本中的敏感词命中次数（不区分大小写）。 */
fun countSensitiveWordsInLine(line: String, words: List<String>): Int {
    if (line.isEmpty()) return 0
    val lowerLine = line.lowercase()
    var total = 0
    for (word in words) {
        val keyword = word.lowercase()
        if (keyword.isEmpty()) continue
        var start = 0
        while (true) {
            val index = lowerLine.indexOf(keyword, start)
            if (index < 0) break
            total++
            start = index + keyword.length
        }
    }
    return total
}

/** 统计整段文本中的敏感词命中总数。 */
fun countSensitiveWords(text: String, words: List<String>): Int {
    if (text.isEmpty() || words.isEmpty()) return 0
    return text.split('\n').sumOf { countSensitiveWordsInLine(it, words) }
}

/**
 * 扫描一段章节内容，返回命中行列表。
 *
 * 行号从 1 开始，[SensitiveWordHit.startOffset] 为该行在整篇内容中的字符偏移，
 * 与编辑器文本保持一致，供跳转定位使用。
 */
fun scanSensitiveContent(content: String, words: List<String>): List<SensitiveWordHit> {
    if (content.isEmpty() || words.isEmpty()) return emptyList()
    val lines = content.split('\n')
    val hits = ArrayList<SensitiveWordHit>()
    var lineStart = 0
    for (index in lines.indices) {
        val line = lines[index]
        val count = countSensitiveWordsInLine(line, words)
        if (count > 0) {
            hits.add(
                SensitiveWordHit(
                    lineNumber = index + 1,
                    lineContent = line,
                    matchCount = count,
                    startOffset = lineStart,
                    firstMatchOffset = lineStart + firstMatchIndexInLine(line, words),
                )
            )
        }
        lineStart += line.length + 1
    }
    return hits
}

/** 行内首个（位置最靠前）命中的起始下标，无命中返回 0。 */
fun firstMatchIndexInLine(line: String, words: List<String>): Int {
    if (line.isEmpty()) return 0
    val lowerLine = line.lowercase()
    var best = -1
    for (word in words) {
        val keyword = word.lowercase()
        if (keyword.isEmpty()) continue
        val index = lowerLine.indexOf(keyword)
        if (index >= 0 && (best < 0 || index < best)) best = index
    }
    return if (best < 0) 0 else best
}

/**
 * 收集文本中全部命中区间并合并重叠部分，按起始位置升序返回。
 */
fun sensitiveWordRanges(text: String, words: List<String>): List<IntRange> {
    if (text.isEmpty() || words.isEmpty()) return emptyList()
    val lowerText = text.lowercase()
    val ranges = ArrayList<IntRange>()
    for (word in words) {
        val keyword = word.lowercase()
        if (keyword.isEmpty()) continue
        var start = 0
        while (true) {
            val index = lowerText.indexOf(keyword, start)
            if (index < 0) break
            ranges.add(index until index + keyword.length)
            start = index + keyword.length
        }
    }
    if (ranges.isEmpty()) return emptyList()
    ranges.sortWith(compareBy({ it.first }, { -it.last }))
    val merged = ArrayList<IntRange>()
    for (range in ranges) {
        val last = merged.lastOrNull()
        if (last != null && range.first <= last.last) {
            if (range.last > last.last) merged[merged.size - 1] = last.first..range.last
        } else {
            merged.add(range)
        }
    }
    return merged
}
