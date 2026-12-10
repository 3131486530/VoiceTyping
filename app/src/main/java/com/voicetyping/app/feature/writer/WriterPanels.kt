package com.voicetyping.app.feature.writer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * 写作台查找替换条。
 *
 * 状态全部由调用方持有，本组件只负责展示与回调，匹配逻辑见 [findMatches]。
 */
@Composable
fun FindReplaceBar(
    query: String,
    onQueryChange: (String) -> Unit,
    replaceText: String,
    onReplaceTextChange: (String) -> Unit,
    caseSensitive: Boolean,
    onToggleCaseSensitive: () -> Unit,
    matchLabel: String,
    noMatch: Boolean,
    showReplace: Boolean,
    onToggleReplace: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onReplaceOne: () -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, tonalElevation = 2.dp) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall,
                    label = { Text("查找", style = MaterialTheme.typography.labelSmall) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onNext() }),
                )
                if (query.isNotEmpty()) {
                    Text(
                        text = matchLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (noMatch) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
                IconButton(onClick = onPrevious, enabled = !noMatch) {
                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "上一个")
                }
                IconButton(onClick = onNext, enabled = !noMatch) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "下一个")
                }
                TextButton(onClick = onToggleCaseSensitive) {
                    Text(
                        text = "Aa",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (caseSensitive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                TextButton(onClick = onToggleReplace) {
                    Text(if (showReplace) "收起" else "替换", style = MaterialTheme.typography.labelMedium)
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭查找")
                }
            }
            if (showReplace) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    OutlinedTextField(
                        value = replaceText,
                        onValueChange = onReplaceTextChange,
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        label = { Text("替换为", style = MaterialTheme.typography.labelSmall) },
                    )
                    TextButton(onClick = onReplaceOne, enabled = !noMatch) {
                        Text("替换", style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(onClick = onReplaceAll, enabled = !noMatch) {
                        Text("替换全部", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

/** 写作台字数浮窗：本章字数、全书字数与本次输入速度，点击可在四个角落之间切换。 */
@Composable
fun WordCountOverlay(
    wordCount: Int,
    bookWordCount: Int,
    wordsPerMinute: Int,
    modifier: Modifier = Modifier,
    onCycleCorner: () -> Unit,
) {
    Surface(
        modifier = modifier.clickable(onClick = onCycleCorner),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        tonalElevation = 3.dp,
        shadowElevation = 2.dp,
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = "字数",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                text = "$wordCount 字",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                text = "全书 $bookWordCount 字",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.width(96.dp),
            )
            Text(
                text = "$wordsPerMinute 字/分",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}