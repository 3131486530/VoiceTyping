package com.voicetyping.app.feature.writer

import com.voicetyping.app.feature.richtext.TextTint
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 单条高亮词条。[isRegex] 为真时 [keyword] 按正则解析。 */
data class HighlightItem(
    val keyword: String,
    val isRegex: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("keyword", keyword)
        if (isRegex) put("isRegex", true)
    }

    companion object {
        fun fromJson(json: JSONObject): HighlightItem = HighlightItem(
            keyword = json.optString("keyword", ""),
            isRegex = json.optBoolean("isRegex", false),
        )
    }
}

/** 一个分组 = 一种颜色 + 一本独立词库。 */
data class HighlightGroup(
    val id: String,
    val name: String = "",
    val colorHex: String = DEFAULT_COLOR,
    val items: List<HighlightItem> = emptyList(),
) {
    /** 空名回退显示 */
    val displayName: String
        get() = name.trim().ifEmpty { "未命名分组" }

    val wordCount: Int
        get() = items.size

    /** 词库文本：顿号分隔，正则词条带 re: 前缀 */
    val wordsText: String
        get() = items.joinToString("、") { if (it.isRegex) "re:${it.keyword}" else it.keyword }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        if (name.trim().isNotEmpty()) put("name", name.trim())
        put("colorHex", colorHex)
        put("items", JSONArray().apply { items.forEach { put(it.toJson()) } })
    }

    companion object {
        const val DEFAULT_COLOR = "#CF1818"

        /** 新建分组，自动生成稳定 id */
        fun create(
            name: String = "",
            colorHex: String = DEFAULT_COLOR,
            items: List<HighlightItem> = emptyList(),
        ): HighlightGroup = HighlightGroup(
            id = UUID.randomUUID().toString(),
            name = name,
            colorHex = normalizeHex(colorHex),
            items = normalizeItems(items),
        )

        fun fromJson(json: JSONObject, fallbackId: String): HighlightGroup {
            val color = normalizeHex(json.optString("colorHex", DEFAULT_COLOR))
            val items = mutableListOf<HighlightItem>()
            val raw = json.optJSONArray("items")
            if (raw != null) {
                for (i in 0 until raw.length()) {
                    val obj = raw.optJSONObject(i) ?: continue
                    items.add(HighlightItem.fromJson(obj))
                }
            }
            val rawId = json.optString("id", "").trim()
            return HighlightGroup(
                id = rawId.ifEmpty { fallbackId },
                name = json.optString("name", ""),
                colorHex = color,
                items = normalizeItems(items),
            )
        }

        /** 丢掉空词条并去重，保持首次出现顺序 */
        fun normalizeItems(source: List<HighlightItem>): List<HighlightItem> {
            val seen = mutableSetOf<String>()
            val result = mutableListOf<HighlightItem>()
            source.forEach { item ->
                val keyword = item.keyword.trim()
                if (keyword.isEmpty()) return@forEach
                val key = if (item.isRegex) "re:$keyword" else "kw:$keyword"
                if (seen.add(key)) result.add(HighlightItem(keyword, item.isRegex))
            }
            return result
        }

        /**
         * 把词库编辑框文本解析成词条：
         * 顿号、换行、中英文逗号与分号都视为分隔符，`re:` 前缀表示正则。
         */
        fun parseItems(text: String): List<HighlightItem> {
            val items = mutableListOf<HighlightItem>()
            text.split('、', '\n', '，', ';', '；').forEach { raw ->
                val token = raw.trim()
                if (token.isEmpty()) return@forEach
                if (token.startsWith("re:")) {
                    val pattern = token.removePrefix("re:").trim()
                    if (pattern.isNotEmpty()) items.add(HighlightItem(pattern, true))
                } else {
                    items.add(HighlightItem(token, false))
                }
            }
            return normalizeItems(items)
        }

        /** `#RGB` / `RGB` / `#RRGGBBAA` 统一成 `#RRGGBB`，非法值回退默认色 */
        fun normalizeHex(raw: String): String {
            var hex = raw.trim()
            if (hex.startsWith("#")) hex = hex.substring(1)
            hex = hex.uppercase()
            if (!Regex("^[0-9A-F]{6}([0-9A-F]{2})?$").matches(hex)) return DEFAULT_COLOR
            return "#" + hex.substring(0, 6)
        }
    }
}

/** 整体配置：启用开关 + 分组列表。 */
data class HighlightConfig(
    val enabled: Boolean = false,
    val groups: List<HighlightGroup> = emptyList(),
) {
    val wordCount: Int
        get() = groups.sumOf { it.wordCount }

    fun toJsonString(): String = JSONObject().apply {
        put("enabled", enabled)
        put("groups", JSONArray().apply { groups.forEach { put(it.toJson()) } })
        // 兼容旧版扁平结构，回退旧版本时高亮不丢
        put("items", JSONArray().apply {
            groups.forEach { group ->
                group.items.forEach { item ->
                    put(JSONObject().apply {
                        put("keyword", item.keyword)
                        if (item.isRegex) put("isRegex", true)
                    })
                }
            }
        })
    }.toString()

    companion object {
        val empty = HighlightConfig()

        fun parse(raw: String?): HighlightConfig {
            if (raw.isNullOrBlank()) return empty
            return try {
                fromJson(JSONObject(raw))
            } catch (_: Throwable) {
                empty
            }
        }

        fun fromJson(json: JSONObject): HighlightConfig {
            val enabled = json.optBoolean("enabled", false)
            val groups = mutableListOf<HighlightGroup>()
            val rawGroups = json.optJSONArray("groups")
            if (rawGroups != null) {
                for (i in 0 until rawGroups.length()) {
                    val obj = rawGroups.optJSONObject(i) ?: continue
                    groups.add(HighlightGroup.fromJson(obj, "group_$i"))
                }
            }
            if (groups.isEmpty()) groups.addAll(migrateLegacy(json.optJSONArray("items")))
            return HighlightConfig(enabled = enabled, groups = groups)
        }

        /** 旧版扁平词条按颜色聚合成分组 */
        private fun migrateLegacy(raw: JSONArray?): List<HighlightGroup> {
            if (raw == null) return emptyList()
            val order = mutableListOf<String>()
            val grouped = mutableMapOf<String, MutableList<HighlightItem>>()
            for (i in 0 until raw.length()) {
                val obj = raw.optJSONObject(i) ?: continue
                val item = HighlightItem.fromJson(obj)
                if (item.keyword.trim().isEmpty()) continue
                val color = HighlightGroup.normalizeHex(obj.optString("colorHex", HighlightGroup.DEFAULT_COLOR))
                if (!grouped.containsKey(color)) {
                    order.add(color)
                    grouped[color] = mutableListOf()
                }
                grouped[color]?.add(item)
            }
            return order.mapIndexed { index, color ->
                val items = grouped[color].orEmpty()
                HighlightGroup(
                    id = "legacy_${index}_${color.removePrefix("#")}",
                    name = "分组 ${index + 1}",
                    colorHex = color,
                    items = HighlightGroup.normalizeItems(items),
                )
            }
        }

        /** 对话高亮分组：匹配成对引号内的对话 */
        fun dialogueGroup(colorHex: String): HighlightGroup = HighlightGroup(
            id = "dialogue",
            name = "对话高亮",
            colorHex = HighlightGroup.normalizeHex(colorHex),
            items = listOf(HighlightItem(DIALOGUE_PATTERN, true)),
        )

        private const val DIALOGUE_PATTERN =
            "[「][^「」\\n]*[」]|[『][^『』\\n]*[』]|[“][^“”\\n]*[”]|[\"][^\"\\n]*[\"]"
    }
}

/** 一条命中区间，颜色取自所属分组。 */
data class HighlightRange(
    val start: Int,
    val end: Int,
    val colorHex: String,
)

/** 高亮匹配引擎：字面量与正则两种模式，命中区间做重叠合并。 */
object HighlightMatcher {
    /** 单次渲染最多着色条数，防止 `.*` 之类表达式拖慢绘制 */
    const val MAX_RANGES = 600

    private const val MAX_MATCHES_PER_PATTERN = 400

    /** 正则编译缓存：同一条正则每帧都被重新编译是这个模块最大的隐性开销 */
    private val regexCache = object : LinkedHashMap<String, Regex>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Regex>) = size > 64
    }

    /**
     * 段落级着色缓存：key 是段落原文，value 是段内相对偏移的着色区间。
     * 改一段只重算一段，其余段落直接命中缓存。
     */
    private val paragraphCache = object : LinkedHashMap<String, List<TextTint>>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<TextTint>>) =
            size > 2048
    }

    /** 词库或配色变化后调用，避免旧配色残留在缓存里 */
    fun clearParagraphCache() {
        synchronized(paragraphCache) { paragraphCache.clear() }
        synchronized(regexCache) { regexCache.clear() }
    }

    private fun regexOf(pattern: String): Regex? {
        synchronized(regexCache) {
            regexCache[pattern]?.let { return it }
        }
        val compiled = try {
            Regex(pattern, RegexOption.MULTILINE)
        } catch (_: Throwable) {
            return null
        }
        synchronized(regexCache) { regexCache[pattern] = compiled }
        return compiled
    }

    fun isValidRegex(pattern: String): Boolean = try {
        // 编译一次即校验语法，返回其 pattern 以满足"使用返回值"的编译约束
        Regex(pattern, RegexOption.MULTILINE).pattern.isNotEmpty()
    } catch (_: Throwable) {
        false
    }

    /** 统计词库中语法非法的正则条数，保存前提示用 */
    fun invalidRegexCount(items: List<HighlightItem>): Int =
        items.count { it.isRegex && !isValidRegex(it.keyword) }

    /**
     * 段落增量版本：先按换行切段，段内匹配并缓存，再把段内偏移平移成全文偏移。
     * 段落之间互不影响，所以"改一段只算一段"。
     *
     * 只要词库里存在跨行词条（含换行符）或含换行的正则，分段就不可靠，
     * 此时退回整篇匹配，保证结果与原来完全一致。
     */
    fun findTints(
        text: String,
        groups: List<HighlightGroup>,
        window: IntRange = IntRange(0, Int.MAX_VALUE),
    ): List<TextTint> {
        if (text.isEmpty() || groups.isEmpty()) return emptyList()
        val crossesParagraph = groups.any { group ->
            group.items.any { it.keyword.contains('\n') }
        }
        // 窗口两端对齐到段落边界：半段被切开会让着色在段落中间断掉
        val winEnd = window.last.coerceIn(0, text.length)
        if (crossesParagraph) {
            return findRanges(text, groups)
                .filter { it.end > window.first.coerceIn(0, text.length) && it.start < winEnd }
                .map { range ->
                    TextTint(range.start, range.end, parseHighlightColor(range.colorHex))
                }
        }
        val out = ArrayList<TextTint>()
        var lineStart = window.first.coerceIn(0, text.length)
        while (lineStart > 0 && text[lineStart - 1] != '\n') lineStart--
        while (lineStart < winEnd) {
            if (out.size >= MAX_RANGES) break
            var lineEnd = text.indexOf('\n', lineStart)
            if (lineEnd < 0) lineEnd = text.length
            if (lineEnd > lineStart) {
                val line = text.substring(lineStart, lineEnd)
                val lineTints = cachedLineTints(line, groups)
                for (tint in lineTints) {
                    if (out.size >= MAX_RANGES) break
                    out.add(TextTint(tint.start + lineStart, tint.end + lineStart, tint.color))
                }
            }
            if (lineEnd >= text.length) break
            lineStart = lineEnd + 1
        }
        return out
    }

    private fun cachedLineTints(line: String, groups: List<HighlightGroup>): List<TextTint> {
        synchronized(paragraphCache) { paragraphCache[line] }?.let { return it }
        val computed = findRanges(line, groups).map { range ->
            TextTint(range.start, range.end, parseHighlightColor(range.colorHex))
        }
        synchronized(paragraphCache) { paragraphCache[line] = computed }
        return computed
    }

    fun findRanges(text: String, groups: List<HighlightGroup>): List<HighlightRange> {
        if (text.isEmpty() || groups.isEmpty()) return emptyList()
        val ranges = mutableListOf<HighlightRange>()
        for (group in groups) {
            for (item in group.items) {
                if (ranges.size >= MAX_RANGES) break
                val keyword = item.keyword
                if (keyword.isEmpty()) continue
                if (item.isRegex) {
                    collectRegex(text, keyword, group.colorHex, ranges)
                } else {
                    collectLiteral(text, keyword, group.colorHex, ranges)
                }
            }
        }
        return merge(ranges)
    }

    private fun collectLiteral(
        text: String,
        keyword: String,
        colorHex: String,
        out: MutableList<HighlightRange>,
    ) {
        var index = text.indexOf(keyword)
        var scanned = 0
        while (index >= 0 && scanned < MAX_MATCHES_PER_PATTERN && out.size < MAX_RANGES) {
            out.add(HighlightRange(index, index + keyword.length, colorHex))
            scanned++
            index = text.indexOf(keyword, index + keyword.length)
        }
    }

    private fun collectRegex(
        text: String,
        pattern: String,
        colorHex: String,
        out: MutableList<HighlightRange>,
    ) {
        val regex = regexOf(pattern) ?: return
        var scanned = 0
        regex.findAll(text).forEach { match ->
            if (scanned >= MAX_MATCHES_PER_PATTERN || out.size >= MAX_RANGES) return@forEach
            scanned++
            var start = match.range.first
            var end = match.range.last + 1
            if (end <= start) return@forEach
            if (match.groupValues.size > 1) {
                val inner = match.groupValues[1]
                if (inner.isNotEmpty()) {
                    val innerStart = text.indexOf(inner, start)
                    if (innerStart in start until end && innerStart + inner.length <= end) {
                        start = innerStart
                        end = innerStart + inner.length
                    }
                }
            }
            out.add(HighlightRange(start, end, colorHex))
        }
    }

    /** 按起点排序并丢弃与已选区间重叠的命中，先出现的分组优先 */
    private fun merge(ranges: List<HighlightRange>): List<HighlightRange> {
        if (ranges.isEmpty()) return emptyList()
        val sorted = ranges.sortedWith(compareBy({ it.start }, { it.end }))
        val result = mutableListOf<HighlightRange>()
        var lastEnd = -1
        sorted.forEach { range ->
            if (range.start >= lastEnd) {
                result.add(range)
                lastEnd = range.end
            }
        }
        return result
    }
}