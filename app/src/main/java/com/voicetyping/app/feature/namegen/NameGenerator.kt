package com.voicetyping.app.feature.namegen

import com.voicetyping.app.data.NameDictionary
import kotlin.random.Random

/**
 * 取名词条的解析与抽取。
 *
 * 词典是纯词条池，生成即从池中随机取整条词条；解析规则与编辑页提示保持一致：
 * 顿号为主，兼容换行与逗号，去空词条并去重且保持原有顺序。
 */
object NameGenerator {
    /** 每批生成的条数上限；结果区一行一个名字 */
    const val BATCH_COUNT = 3

    /** 词条分隔符：顿号、中英文逗号与换行 */
    private val SEPARATORS = Regex("[\\r\\n、，,]+")

    /** 把编辑框里的词条文本切成去重后的列表 */
    fun parseEntries(text: String): List<String> {
        val result = LinkedHashSet<String>()
        for (raw in text.split(SEPARATORS)) {
            val entry = raw.trim()
            if (entry.isNotEmpty()) result.add(entry)
        }
        return result.toList()
    }

    /**
     * 从词典词条池随机抽取 [count] 条，不足时返回全部词条。
     *
     * 洗牌后取前若干条，既保证同一批内不重复，也避免多次调用总是取到相同前缀。
     */
    fun pick(
        dictionary: NameDictionary,
        count: Int = BATCH_COUNT,
        random: Random = Random.Default,
    ): List<String> {
        if (count <= 0 || dictionary.entries.isEmpty()) return emptyList()
        return dictionary.entries.shuffled(random).take(count)
    }
}