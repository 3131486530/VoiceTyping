package com.voicetyping.app.feature.tools

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.automirrored.outlined.HelpCenter
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.voicetyping.app.feature.namegen.NameGenSheet
import kotlinx.coroutines.launch

/**
 * 工具聚合页
 *
 * 把不常驻底栏的全局功能集中到一处：云同步、回收站、码字统计、
 * 随机取名、设置、帮助与关于，避免首页顶栏堆叠过多图标。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsScreen(
    onBack: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var namingVisible by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("工具") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "云同步、回收站与更多实用功能",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            ToolTile(
                icon = Icons.Outlined.Cloud,
                title = "云同步",
                subtitle = "通过 WebDAV 备份与恢复创作数据",
                onClick = onOpenSync,
            )
            ToolSpacer()
            ToolTile(
                icon = Icons.Outlined.DeleteOutline,
                title = "回收站",
                subtitle = "查看并恢复已删除的作品与章节",
                onClick = onOpenTrash,
            )
            ToolSpacer()
            ToolTile(
                icon = Icons.Outlined.Insights,
                title = "码字统计",
                subtitle = "回看每日与每部作品的码字进度",
                onClick = onOpenStats,
            )
            ToolSpacer()
            ToolTile(
                icon = Icons.Outlined.Casino,
                title = "随机取名",
                subtitle = "按词库组合生成人名，点选即可复制",
                onClick = { namingVisible = true },
            )
            ToolSpacer()
            ToolTile(
                icon = Icons.Outlined.Settings,
                title = "设置",
                subtitle = "写作、排版与数据相关选项",
                onClick = onOpenSettings,
            )
            ToolSpacer()
            ToolTile(
                icon = Icons.AutoMirrored.Outlined.HelpCenter,
                title = "帮助",
                subtitle = "使用指南与常见问题解答",
                onClick = onOpenHelp,
            )
            ToolSpacer()
            ToolTile(
                icon = Icons.Outlined.Info,
                title = "关于",
                subtitle = "版本信息、开源许可与问题反馈",
                onClick = onOpenAbout,
            )
            Spacer(Modifier.height(32.dp))
        }
    }

    if (namingVisible) {
        NameGenSheet(
            onDismiss = { namingVisible = false },
            onPick = { name ->
                namingVisible = false
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                if (clipboard == null) {
                    scope.launch { snackbarHostState.showSnackbar("当前设备不支持复制") }
                } else {
                    clipboard.setPrimaryClip(ClipData.newPlainText("取名结果", name))
                    scope.launch { snackbarHostState.showSnackbar("已复制：$name") }
                }
            },
        )
    }
}

@Composable
private fun ToolSpacer() {
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun ToolTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}