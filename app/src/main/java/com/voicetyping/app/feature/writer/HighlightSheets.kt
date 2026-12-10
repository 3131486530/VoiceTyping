package com.voicetyping.app.feature.writer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** 高亮可选颜色 */
private val highlightColorOptions = listOf(
    "#CF1818",
    "#E08A1E",
    "#2E7D32",
    "#1E88E5",
    "#6A4C93",
    "#C2185B",
    "#5B4636",
    "#1B1B1B",
)

/** 把 `#RRGGBB` 解析成 Compose 颜色，失败时回退默认高亮色 */
fun parseHighlightColor(hex: String): Color = try {
    Color(android.graphics.Color.parseColor(HighlightGroup.normalizeHex(hex)))
} catch (_: Throwable) {
    Color(android.graphics.Color.parseColor(HighlightGroup.DEFAULT_COLOR))
}

/**
 * 自定义高亮设置卡片：对话高亮开关、高亮分组管理。
 * 分组改动即时保存，编辑词库走 [HighlightGroupDialog]。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HighlightFormatSheet(
    config: HighlightConfig,
    dialogueEnabled: Boolean,
    dialogueColorHex: String,
    onConfigChange: (HighlightConfig) -> Unit,
    onDialogueChange: (Boolean, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var editingGroup by remember { mutableStateOf<HighlightGroup?>(null) }
    var creatingGroup by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        ) {
            Text("自定义高亮", style = MaterialTheme.typography.titleMedium)
            Text(
                "词库命中后按分组颜色着色，只影响当前设备的阅读显示",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()

            HighlightGroupLabel("对话高亮")
            HighlightSwitchRow(
                label = "高亮成对引号内对话",
                checked = dialogueEnabled,
                onCheckedChange = { onDialogueChange(it, dialogueColorHex) },
            )
            Text(
                "自动匹配「」『』“”与半角双引号包裹的对话",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (dialogueEnabled) {
                Spacer(Modifier.height(8.dp))
                HighlightColorRow(
                    selected = dialogueColorHex,
                    onSelect = { onDialogueChange(dialogueEnabled, it) },
                )
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            HighlightGroupLabel("自定义规则")
            HighlightSwitchRow(
                label = "启用自定义高亮",
                checked = config.enabled,
                onCheckedChange = { onConfigChange(config.copy(enabled = it)) },
            )
            Text(
                "共 ${config.groups.size} 个分组、${config.wordCount} 条词库",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (config.groups.isEmpty()) {
                Text(
                    "还没有分组，新增一个就能开始标记人名、地名或特定句式",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            }

            config.groups.forEachIndexed { index, group ->
                HighlightGroupRow(
                    group = group,
                    canMoveUp = index > 0,
                    canMoveDown = index < config.groups.lastIndex,
                    onEdit = { editingGroup = group },
                    onMoveUp = { onConfigChange(config.copy(groups = config.groups.moved(index, -1))) },
                    onMoveDown = { onConfigChange(config.copy(groups = config.groups.moved(index, 1))) },
                    onDelete = {
                        onConfigChange(
                            config.copy(
                                groups = config.groups.filterNot { it.id == group.id },
                            ),
                        )
                    },
                )
            }

            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { creatingGroup = true }) { Text("新增分组") }
            }
            Text(
                "词条用顿号或换行分隔；以 re: 开头按正则匹配，例如 re:第[0-9]+章",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (creatingGroup) {
        HighlightGroupDialog(
            initial = null,
            onConfirm = { group ->
                onConfigChange(config.copy(groups = config.groups + group, enabled = true))
                creatingGroup = false
            },
            onDismiss = { creatingGroup = false },
        )
    }

    editingGroup?.let { group ->
        HighlightGroupDialog(
            initial = group,
            onConfirm = { updated ->
                onConfigChange(
                    config.copy(
                        groups = config.groups.map { if (it.id == updated.id) updated else it },
                    ),
                )
                editingGroup = null
            },
            onDismiss = { editingGroup = null },
        )
    }
}

/** 分组编辑对话框：名称、颜色、词库。 */
@Composable
fun HighlightGroupDialog(
    initial: HighlightGroup?,
    onConfirm: (HighlightGroup) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var colorHex by remember { mutableStateOf(initial?.colorHex ?: HighlightGroup.DEFAULT_COLOR) }
    var wordsText by remember { mutableStateOf(initial?.wordsText.orEmpty()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initial == null) "新增高亮分组" else "编辑高亮分组")
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("分组名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Text("高亮颜色", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                HighlightColorRow(selected = colorHex, onSelect = { colorHex = it })
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = wordsText,
                    onValueChange = {
                        wordsText = it
                        errorText = null
                    },
                    label = { Text("词库") },
                    placeholder = { Text("张三、李四、re:第[0-9]+章") },
                    minLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp),
                )
                Text(
                    "顿号或换行分隔，re: 前缀表示正则",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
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
                    val items = HighlightGroup.parseItems(wordsText)
                    val invalid = HighlightMatcher.invalidRegexCount(items)
                    if (initial == null && name.isBlank() && items.isEmpty()) {
                        errorText = "填个名称或至少一条词库"
                        return@TextButton
                    }
                    if (invalid > 0) {
                        errorText = "有 $invalid 条正则语法不合法，请修正后再保存"
                        return@TextButton
                    }
                    val base = initial ?: HighlightGroup.create()
                    onConfirm(
                        base.copy(
                            name = name,
                            colorHex = HighlightGroup.normalizeHex(colorHex),
                            items = items,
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
private fun HighlightGroupRow(
    group: HighlightGroup,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEdit: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(parseHighlightColor(group.colorHex)),
            )
            Spacer(Modifier.size(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(group.displayName, style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${group.colorHex} · ${group.wordCount} 条",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            TextButton(onClick = onEdit) { Text("编辑") }
        }
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onMoveUp, enabled = canMoveUp) { Text("上移") }
            TextButton(onClick = onMoveDown, enabled = canMoveDown) { Text("下移") }
            TextButton(onClick = onDelete) { Text("删除") }
        }
        HorizontalDivider()
    }
}

@Composable
private fun HighlightColorRow(
    selected: String,
    onSelect: (String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        highlightColorOptions.forEach { hex ->
            val isSelected = HighlightGroup.normalizeHex(selected) == hex
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(parseHighlightColor(hex))
                    .border(
                        BorderStroke(
                            width = if (isSelected) 3.dp else 1.dp,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                        ),
                        CircleShape,
                    )
                    .clickable { onSelect(hex) },
            )
        }
    }
}

@Composable
private fun HighlightGroupLabel(text: String) {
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

@Composable
private fun HighlightSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** 分组顺序调整，越界时原样返回 */
private fun List<HighlightGroup>.moved(index: Int, delta: Int): List<HighlightGroup> {
    val target = index + delta
    if (index !in indices || target !in indices) return this
    val result = toMutableList()
    val item = result.removeAt(index)
    result.add(target, item)
    return result
}