package com.voicetyping.app.feature.writer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * 自动替换设置卡片：总开关 + 规则列表，改动即时保存。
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
    val colorScheme = MaterialTheme.colorScheme

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        ) {
            Text("自动替换", style = MaterialTheme.typography.titleMedium)
            Text(
                "输入原文本后自动替换为指定内容",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))

            // 总开关：关闭后规则保留，但输入不再改写
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Repeat,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    "启用自动替换",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = enabled, onCheckedChange = onEnabledChange)
            }
            HorizontalDivider()

            if (rules.isEmpty()) {
                AutoReplaceEmptyState()
            } else {
                rules.forEachIndexed { index, rule ->
                    AutoReplaceRuleTile(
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
            }

            Spacer(Modifier.height(12.dp))
            FilledButton(
                onClick = { creatingRule = true },
                modifier = Modifier.fillMaxWidth().height(42.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text("新增规则")
            }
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
        AutoReplaceRuleDialog(
            initial = rules[editingIndex],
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
                    Text("删除", color = colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingIndex = -1 }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun AutoReplaceEmptyState() {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Filled.Repeat,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "还没有替换规则",
            style = MaterialTheme.typography.bodyMedium,
            color = colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "添加后，输入原文本会自动替换为指定内容",
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )
    }
}

/** 单条规则：上行原文本，下行替换文本，右侧开关与修改、删除按钮。 */
@Composable
private fun AutoReplaceRuleTile(
    rule: TextReplacementRule,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val triggerColor = if (rule.enabled) colorScheme.onSurface else colorScheme.onSurfaceVariant
    val contentColor = if (rule.enabled) {
        colorScheme.onSurfaceVariant
    } else {
        colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .background(
                color = colorScheme.surfaceContainerHighest.copy(alpha = 0.4f),
                shape = RoundedCornerShape(10.dp),
            )
            .padding(start = 12.dp, top = 10.dp, end = 4.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = rule.trigger,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = triggerColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = contentColor,
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    // 替换文本必填，历史遗留的留空规则已失效
                    text = if (rule.replacement.isEmpty()) {
                        "（未填写替换内容，已失效）"
                    } else {
                        rule.replacement
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.size(4.dp))
        Switch(checked = rule.enabled, onCheckedChange = onToggle)
        IconButton(onClick = onEdit) {
            Icon(
                imageVector = Icons.Outlined.Edit,
                contentDescription = "修改",
                modifier = Modifier.size(18.dp),
                tint = colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "删除",
                modifier = Modifier.size(18.dp),
                tint = colorScheme.error,
            )
        }
    }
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
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // 原文本与替换文本均必填，且不能相同；保存时保留用户输入的原始字符
    fun submit() {
        when {
            trigger.trim().isEmpty() -> errorMessage = "请输入原文本"
            replacement.trim().isEmpty() -> errorMessage = "请输入替换文本，不能留空"
            replacement == trigger -> errorMessage = "替换文本不能与原文本相同"
            else -> onConfirm(
                TextReplacementRule(
                    trigger = trigger,
                    replacement = replacement,
                    // 修改时保留原有启用状态
                    enabled = initial?.enabled ?: true,
                ),
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新增规则" else "修改规则") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                AutoReplaceFieldLabel("原文本")
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = trigger,
                    onValueChange = {
                        trigger = it
                        if (errorMessage != null) errorMessage = null
                    },
                    placeholder = { Text("输入需要被替换的文本") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
                AutoReplaceFieldLabel("替换为")
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = replacement,
                    onValueChange = {
                        replacement = it
                        if (errorMessage != null) errorMessage = null
                    },
                    placeholder = { Text("输入替换后的文本（必填）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                errorMessage?.let { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            FilledButton(onClick = { submit() }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun AutoReplaceFieldLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}