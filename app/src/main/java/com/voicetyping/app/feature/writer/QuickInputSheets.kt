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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextOverflow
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

/** 快捷短语面板：点选短语回传完整内容，由调用方插入正文；底部提供管理入口 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickPhraseSheet(
    phrases: List<QuickPhrase>,
    onPick: (QuickPhrase) -> Unit,
    onManage: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Text(
                text = "点击短语即可插入正文",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
            )
            if (phrases.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "还没有快捷短语，点击下方「管理短语」添加",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(phrases) { phrase ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(phrase) }
                                .padding(horizontal = 20.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = phrase.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (phrase.displayText.isNotEmpty() && phrase.content != phrase.displayText) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = phrase.content,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            TextButton(
                onClick = onManage,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("管理短语")
            }
        }
    }
}

/** 快捷短语管理弹窗：增删改短语，点「保存」后回传最新列表 */
@Composable
fun QuickPhraseManagerDialog(
    phrases: List<QuickPhrase>,
    onSave: (List<QuickPhrase>) -> Unit,
    onDismiss: () -> Unit,
) {
    var working by remember { mutableStateOf(phrases) }
    var editing by remember { mutableStateOf<QuickPhrase?>(null) }
    var adding by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("管理短语") },
        text = {
            Column {
                if (working.isEmpty()) {
                    Text(
                        text = "还没有快捷短语，先添加一条。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                        items(working) { phrase ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = phrase.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (phrase.content != phrase.displayText) {
                                        Text(
                                            text = phrase.content,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                IconButton(onClick = { editing = phrase }) {
                                    Icon(
                                        Icons.Outlined.Edit,
                                        contentDescription = "编辑短语",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(onClick = {
                                    working = working.filterNot { it == phrase }
                                }) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "删除短语",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = { adding = true }) { Text("新增短语") }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(working) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )

    if (adding) {
        QuickPhraseEditDialog(
            initial = null,
            onConfirm = { phrase ->
                working = working + phrase
                adding = false
            },
            onDismiss = { adding = false },
        )
    }
    val target = editing
    if (target != null) {
        QuickPhraseEditDialog(
            initial = target,
            onConfirm = { phrase ->
                working = working.map { if (it == target) phrase else it }
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

/** 单条短语的编辑弹窗：显示文本可选，完整内容必填 */
@Composable
private fun QuickPhraseEditDialog(
    initial: QuickPhrase?,
    onConfirm: (QuickPhrase) -> Unit,
    onDismiss: () -> Unit,
) {
    var displayText by remember { mutableStateOf(initial?.displayText ?: "") }
    var content by remember { mutableStateOf(initial?.content ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新增短语" else "编辑短语") },
        text = {
            Column {
                OutlinedTextField(
                    value = displayText,
                    onValueChange = { displayText = it },
                    label = { Text("显示文本（可留空）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("完整内容") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 96.dp),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = content.isNotEmpty(),
                onClick = {
                    onConfirm(
                        QuickPhrase(
                            content = content,
                            displayText = displayText.ifEmpty { content },
                        ),
                    )
                },
            ) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}