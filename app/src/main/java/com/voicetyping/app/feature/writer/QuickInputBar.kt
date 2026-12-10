package com.voicetyping.app.feature.writer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/**
 * 快捷输入栏。
 *
 * 常驻在正文下方：左侧横向滚动的标点按键点按即插入光标处，
 * 右侧三个入口分别打开符号面板、快捷短语面板与段落整理，替代顶栏菜单里的深层入口。
 */
@Composable
fun QuickInputBar(
    symbols: List<PunctuationSymbol>,
    onInsertSymbol: (PunctuationSymbol) -> Unit,
    onOpenSymbols: () -> Unit,
    onOpenPhrases: () -> Unit,
    onFormatParagraph: () -> Unit,
) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val display = PunctuationSymbols.displayKeys(symbols)
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(display) { symbol ->
                BarKey(symbol = symbol, onClick = { onInsertSymbol(symbol) })
            }
        }
        TextButton(onClick = onOpenSymbols) { Text("符号") }
        TextButton(onClick = onOpenPhrases) { Text("短语") }
        TextButton(onClick = onFormatParagraph) { Text("整理") }
    }
}

/** 快捷输入栏上的单个标点按键 */
@Composable
private fun BarKey(
    symbol: PunctuationSymbol,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val label = if (symbol.isPairStart) "${symbol.symbol}${symbol.closing}" else symbol.symbol
    Box(
        modifier = Modifier
            .width(40.dp)
            .height(36.dp)
            .clip(shape)
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}