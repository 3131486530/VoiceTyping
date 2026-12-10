package com.voicetyping.app.feature.writer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/** 符号面板每行展示的按键数量 */
private const val SYMBOL_COLUMNS = 6

/**
 * 符号面板：按当前符号列表展示按键，点选后回传符号本身由调用方插入正文。
 *
 * 成对符号在开启标点自动补全时一次插入左右两个符号，未开启时只插入起始符号，
 * 因此面板底部保留「编辑符号」入口，供用户按文本自定义符号表。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickSymbolSheet(
    symbols: List<PunctuationSymbol>,
    autoComplete: Boolean,
    onToggleAutoComplete: (Boolean) -> Unit,
    onPick: (PunctuationSymbol) -> Unit,
    onEditSymbols: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "成对符号会按「标点自动补全」设置补全另一半",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = autoComplete, onCheckedChange = onToggleAutoComplete)
            }
            Spacer(Modifier.height(12.dp))
            val display = PunctuationSymbols.displayKeys(symbols)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                display.chunked(SYMBOL_COLUMNS).forEach { rowSymbols ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowSymbols.forEach { symbol ->
                            SymbolKey(
                                symbol = symbol,
                                onClick = { onPick(symbol) },
                            )
                        }
                    }
                }
            }
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            TextButton(
                onClick = onEditSymbols,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("编辑符号")
            }
        }
    }
}

/** 单个符号按键，宽度与高度对齐旧项目的快捷输入栏按键 */
@Composable
private fun SymbolKey(
    symbol: PunctuationSymbol,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val label = if (symbol.isPairStart) "${symbol.symbol}${symbol.closing}" else symbol.symbol
    Box(
        modifier = Modifier
            .width(44.dp)
            .height(40.dp)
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

/**
 * 编辑符号列表弹窗。
 *
 * 文本格式与源码写法一致：每行一个符号并用单引号包裹，成对符号追加 `closing: '结束符号'`。
 * 保存时按 [PunctuationSymbols.parseSymbolList] 解析，空文本或无效内容会退回默认符号表。
 */
@Composable
fun SymbolEditorDialog(
    initialText: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑符号") },
        text = {
            Column {
                Text(
                    text = "每行一个符号并用单引号包裹，成对符号在逗号后追加 closing: '结束符号'。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp),
                    textStyle = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
