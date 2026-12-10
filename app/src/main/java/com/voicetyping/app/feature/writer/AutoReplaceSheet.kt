package com.voicetyping.app.feature.writer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * 自动替换设置卡片：总开关 + 规则列表。
 * 规则改动即时保存，编辑与删除走各自的对话框。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoReplaceSheet(
    enabled: Boolean,
    rules: List<TextReplacementRule>,
    onEnabledChange: (Boolean) -> Unit,
    onRulesChange: (List<TextReplacementRule>) -> Unit,
    onDismiss: () -> Unit,
) {
    var editingIndex by remember { mutableStateOf(-1) }
    var creatingRule by remember { mutableStateOf(false) }
    var deletingIndex by remember { mutableStateOf(-1) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            Text("自动替换", style = MaterialTheme.typography.titleMedium)
            Text(
                "输入原文本后自动替换为指定内容",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()

            AutoReplaceLabel("总开关")
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("启用自动替换", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = enabled, onCheckedChange = onEnabledChange)
            }
            Text(
                if (enabled) "输入命中触发词时立即改写正文" else "关闭后规则保留，但输入不再改写",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            AutoReplaceLabel("替换规则")
            Text(
                "共 ${rules.size} 条，已启用 ${rules.count { it.enabled }} 条",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (rules.isEmpty()) {
                Text(
                    "还没有替换规则",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Text(
                    "添加后，输入原文本会自动替换为指定内容",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            rules.forEachIndexed { index, rule ->
                AutoReplaceRuleRow(
                    rule = rule,
                    onToggle = { checked ->
                        onRulesChange(
                            rules.toMutableList().also { it[index] = rule.copy(enabled = checked) },
                        )
                    },
                    onEdit = { editingIndex = index },
                    onDelete = { deletingIndex = index },
                )
            }

            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { creatingRule = true }) { Text("新增规则") }
            }
            Text(
                "触发词按字面匹配，多条命中时取最长的一条；替换文本不能留空",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (creatingRule) {
        AutoReplaceRuleDialog(
            initial = null,
            onConfirm = { rule ->
                onRulesChange(rules + rule)
                creatingRule = false
            },
            onDismiss = { creatingRule = false },
        )
    }

    if (editingIndex in rules.indices) {
        val origin = rules[editingIndex]
        AutoReplaceRuleDialog(
            initial = origin,
            onConfirm = { rule ->
                onRulesChange(rules.toMutableList().also { it[editingIndex] = rule })
                editingIndex = -1
            },
            onDismiss = { editingIndex = -1 },
        )
    }

    if (deletingIndex in rules.indices) {
        val rule = rules[deletingIndex]
        AlertDialog(
            onDismissRequest = { deletingIndex = -1 },
            title = { Text("删除规则") },
            text = { Text("确定删除「${rule.trigger}」的替换规则吗？") },
            confirmButton = {
                TextButton(onClick = {
                    onRulesChange(rules.filterIndexed { index, _ -> index != deletingIndex })
                    deletingIndex = -1
                }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingIndex = -1 }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun AutoReplaceRuleRow(
    rule: TextReplacementRule,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val contentColor = if (rule.enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = rule.trigger,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (rule.enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Text(
                text = rule.replacement,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Switch(checked = rule.enabled, onCheckedChange = onToggle)
        TextButton(onClick = onEdit) { Text("修改") }
        TextButton(onClick = onDelete) { Text("删除") }
    }
    HorizontalDivider()
}

/** 替换规则编辑对话框：原文本与替换文本均为必填，且不能相同。 */
@Composable
private fun AutoReplaceRuleDialog(
    initial: TextReplacementRule?,
    onConfirm: (TextReplacementRule) -> Unit,
    onDismiss: () -> Unit,
) {
    var trigger by remember { mutableStateOf(initial?.trigger.orEmpty()) }
    var replacement by remember { mutableStateOf(initial?.replacement.orEmpty()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新增规则" else "修改规则") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = trigger,
                    onValueChange = {
                        trigger = it
                        errorText = null
                    },
                    label = { Text("原文本") },
                    placeholder = { Text("输入时要被替换的文字") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = replacement,
                    onValueChange = {
                        replacement = it
                        errorText = null
                    },
                    label = { Text("替换文本") },
                    placeholder = { Text("自动改写成的文字") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorText?.let { text ->
                    Text(
                        text,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (trigger.trim().isEmpty()) {
                        errorText = "请输入原文本"
                        return@TextButton
                    }
                    if (replacement.trim().isEmpty()) {
                        errorText = "请输入替换文本，不能留空"
                        return@TextButton
                    }
                    if (replacement == trigger) {
                        errorText = "替换文本不能与原文本相同"
                        return@TextButton
                    }
                    onConfirm(
                        TextReplacementRule(
                            trigger = trigger,
                            replacement = replacement,
                            enabled = initial?.enabled ?: true,
                        ),
                    )
                },
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun AutoReplaceLabel(text: String) {
    Row(
        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 3.dp, height = 14.dp)
                .background(MaterialTheme.colorScheme.primary),
        )
        Text(text, style = MaterialTheme.typography.titleSmall)
    }
}