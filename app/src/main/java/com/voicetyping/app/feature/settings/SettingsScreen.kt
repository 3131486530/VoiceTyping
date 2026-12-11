package com.voicetyping.app.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenAbout: () -> Unit,
    viewModel: SettingsViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(8.dp))

            GroupLabel("作品与数据")
            SettingsCard {
                ActionRow(
                    icon = Icons.Outlined.FileDownload,
                    title = "导入 TXT 小说",
                    subtitle = "从本地文本文件按章节建立作品",
                    onClick = onOpenImport,
                    showDivider = true,
                )
                ActionRow(
                    icon = Icons.Outlined.Cloud,
                    title = "云同步",
                    subtitle = "用 WebDAV 备份与恢复书库",
                    onClick = onOpenSync,
                    showDivider = true,
                )
                ActionRow(
                    icon = Icons.Outlined.DeleteOutline,
                    title = "回收站",
                    subtitle = "恢复或彻底删除作品与章节",
                    onClick = onOpenTrash,
                    showDivider = false,
                )
            }

            GroupLabel("输入")
            SettingsCard {
                SwitchRow(
                    title = "标点自动补全",
                    subtitle = "成对符号一次插入左右两个",
                    checked = state.punctuationAutoComplete,
                    onCheckedChange = viewModel::setPunctuationAutoComplete,
                    showDivider = true,
                )
                SwitchRow(
                    title = "快捷输入栏默认展开",
                    subtitle = "进入写作页时显示自定义符号栏",
                    checked = state.quickInputVisible,
                    onCheckedChange = viewModel::setQuickInputVisible,
                    showDivider = false,
                )
            }

            GroupLabel("写作")
            SettingsCard {
                SwitchRow(
                    title = "专注模式",
                    subtitle = "淡化当前段落以外的正文",
                    checked = state.focusMode,
                    onCheckedChange = viewModel::setFocusMode,
                    showDivider = false,
                )
            }

            GroupLabel("码字统计")
            SettingsCard {
                SwitchRow(
                    title = "统计包含粘贴字数",
                    subtitle = "关闭后只统计键盘输入",
                    checked = state.statsIncludePaste,
                    onCheckedChange = viewModel::setStatsIncludePaste,
                    showDivider = true,
                )
                SwitchRow(
                    title = "显示今日章节字数",
                    subtitle = "在统计页展示章节维度数据",
                    checked = state.statsChapterWords,
                    onCheckedChange = viewModel::setStatsChapterWords,
                    showDivider = false,
                )
            }

            GroupLabel("关于")
            SettingsCard {
                ActionRow(
                    icon = null,
                    title = "版本",
                    subtitle = null,
                    trailingText = state.appVersion,
                    onClick = null,
                    showDivider = true,
                )
                ActionRow(
                    icon = Icons.Outlined.Info,
                    title = "关于与更新",
                    subtitle = "检查新版本、查看发布说明与开源地址",
                    onClick = onOpenAbout,
                    showDivider = false,
                )
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "字号、行距、页边距等排版选项在写作页的排版面板中调整。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column { content() }
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector?,
    title: String,
    subtitle: String?,
    onClick: (() -> Unit)?,
    showDivider: Boolean,
    trailingText: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(onClick?.let { callback -> Modifier.clickable(onClick = callback) } ?: Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailingText != null) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onClick != null) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (showDivider) {
        HorizontalDivider(
            modifier = Modifier.padding(start = 16.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    showDivider: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
    if (showDivider) {
        HorizontalDivider(
            modifier = Modifier.padding(start = 16.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
    }
}