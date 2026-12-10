package com.voicetyping.app.feature.writer

/**
 * 在 [text] 中查找 [query] 的全部出现位置（不重叠，从左到右）。
 *
 * [caseSensitive] 为 false 时按忽略大小写匹配，但返回的下标始终对应原文位置，
 * 供编辑器设置选区与替换使用。
 */
fun findMatches(text: String, query: String, caseSensitive: Boolean): List<IntRange> {
    if (query.isEmpty() || text.isEmpty()) return emptyList()
    val result = ArrayList<IntRange>()
    val haystack = if (caseSensitive) text else text.lowercase()
    val needle = if (caseSensitive) query else query.lowercase()
    if (needle.isEmpty()) return emptyList()
    var from = 0
    while (true) {
        val index = haystack.indexOf(needle, from)
        if (index < 0) break
        result.add(index until index + needle.length)
        from = index + needle.length
    }
    return result
}