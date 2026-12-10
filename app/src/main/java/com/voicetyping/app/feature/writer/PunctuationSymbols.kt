package com.voicetyping.app.feature.writer

/**
 * 快捷输入栏的标点符号按键。
 *
 * [symbol] 为按键显示与插入的符号，[closing] 为该符号成对时的结束符号（不成对时为 null）。
 */
data class PunctuationSymbol(
    val symbol: String,
    val closing: String? = null,
) {
    /** 是否成对符号的起始符号 */
    val isPairStart: Boolean get() = closing != null
}

/**
 * 正文标点符号表。
 *
 * 快捷输入栏的按键、以及编辑器自动补全使用的成对符号统一由此提供，保证两处的标点集合始终一致。
 * 用户可在设置中以文本形式自定义符号列表，文本与源码中的写法一致：
 * 每行一个符号并用单引号包裹，成对符号在逗号后追加 `closing: '结束符号'`。
 */
object PunctuationSymbols {

    /** 解析符号列表文本时匹配单引号包裹内容的正则 */
    private val QUOTED_TOKEN = Regex("'([^']*)'")

    /** 默认的快捷输入栏按键顺序 */
    val quickInputKeys: List<PunctuationSymbol> = listOf(
        PunctuationSymbol("、"),
        PunctuationSymbol("……"),
        PunctuationSymbol("“", closing = "”"),
        PunctuationSymbol("”"),
        PunctuationSymbol("「", closing = "」"),
        PunctuationSymbol("」"),
        PunctuationSymbol("《", closing = "》"),
        PunctuationSymbol("》"),
        PunctuationSymbol("（", closing = "）"),
        PunctuationSymbol("）"),
        PunctuationSymbol("【", closing = "】"),
        PunctuationSymbol("】"),
    )

    /** 历史版本的默认快捷输入栏按键顺序，仅用于识别沿用旧默认值的设置并自动升级 */
    val legacyQuickInputKeys: List<PunctuationSymbol> = listOf(
        PunctuationSymbol("，"),
        PunctuationSymbol("。"),
        PunctuationSymbol("？"),
        PunctuationSymbol("！"),
        PunctuationSymbol("、"),
        PunctuationSymbol("："),
        PunctuationSymbol("；"),
        PunctuationSymbol("“", closing = "”"),
        PunctuationSymbol("”"),
        PunctuationSymbol("‘", closing = "’"),
        PunctuationSymbol("’"),
        PunctuationSymbol("「", closing = "」"),
        PunctuationSymbol("」"),
        PunctuationSymbol("（", closing = "）"),
        PunctuationSymbol("）"),
        PunctuationSymbol("《", closing = "》"),
        PunctuationSymbol("》"),
        PunctuationSymbol("【", closing = "】"),
        PunctuationSymbol("】"),
        PunctuationSymbol("……"),
        PunctuationSymbol("——"),
        PunctuationSymbol("·"),
    )

    /**
     * 快捷输入栏实际展示的按键。
     *
     * 开启标点自动补全时，成对符号一次插入左右两个符号，结束符号不必单独占据按键位，
     * 因此剔掉结束符号、只保留起始符号；若用户只写了结束符号而没有配对的起始符号，
     * 则原样保留，仍可点按插入单个符号。
     */
    fun displayKeys(symbols: List<PunctuationSymbol>): List<PunctuationSymbol> {
        val pairClosings = symbols.filter { it.isPairStart }.mapNotNull { it.closing }.toSet()
        return symbols.filter { it.isPairStart || it.symbol !in pairClosings }
    }

    /** 判断符号列表文本是否仍为历史版本的默认值 */
    fun isLegacyDefaultText(text: String?): Boolean {
        if (text == null) return false
        return normalizeSymbolText(text) == normalizeSymbolText(formatSymbolList(legacyQuickInputKeys))
    }

    /** 归一化符号列表文本，忽略行首尾空白与空行 */
    private fun normalizeSymbolText(text: String): String =
        text.split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")

    /** 将符号列表格式化为可编辑文本，与源码中的书写格式保持一致 */
    fun formatSymbolList(symbols: List<PunctuationSymbol>): String =
        symbols.joinToString("\n") { symbol ->
            val head = "'${symbol.symbol}'"
            val closing = symbol.closing
            if (closing == null) head else "$head, closing: '$closing'"
        }

    /**
     * 解析符号列表文本。
     *
     * 逐行读取单引号中的内容：第一个是按键符号，第二个（存在时）为成对符号的结束符号。
     * 空行与不含符号的行会被跳过；文本为空、没有任何有效符号、或仍是历史版本默认值时
     * 返回默认符号列表。
     */
    fun parseSymbolList(text: String?): List<PunctuationSymbol> {
        if (text == null || isLegacyDefaultText(text)) return quickInputKeys
        val symbols = mutableListOf<PunctuationSymbol>()
        for (line in text.split('\n')) {
            val tokens = QUOTED_TOKEN.findAll(line)
                .map { it.groupValues[1] }
                .filter { it.isNotEmpty() }
                .toList()
            if (tokens.isEmpty()) continue
            symbols.add(PunctuationSymbol(tokens[0], closing = tokens.getOrNull(1)))
        }
        return if (symbols.isEmpty()) quickInputKeys else symbols
    }

    /** 从设置中的文本读出实际生效的符号列表 */
    fun fromSettingsText(text: String?): List<PunctuationSymbol> = parseSymbolList(text)
}