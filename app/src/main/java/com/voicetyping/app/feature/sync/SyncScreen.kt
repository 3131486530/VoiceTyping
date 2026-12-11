package com.voicetyping.app.feature.sync

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.voicetyping.app.data.sync.SyncAction
import com.voicetyping.app.data.sync.SyncPlanItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncScreen(
    onBack: () -> Unit,
    viewModel: SyncViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    // Compose 1.10 起 VisualTransformation 方案整体标记弃用，密码框的新替代品
    // BasicSecureTextField 尚无 Material 外框，这里沿用旧方案并局部抑制告警。
    @Suppress("DEPRECATION")
    val passwordMask = remember { PasswordVisualTransformation() }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("云同步") },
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
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            StatusCard(state)
            Spacer(Modifier.height(16.dp))
            GroupLabel("自动同步")
            SyncAutomationPanel()
            Spacer(Modifier.height(16.dp))
            GroupLabel("WebDAV 连接")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = state.serverUrl,
                        onValueChange = viewModel::setServerUrl,
                        label = { Text("服务器地址") },
                        singleLine = true,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = state.username,
                        onValueChange = viewModel::setUsername,
                        label = { Text("账号") },
                        singleLine = true,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = state.password,
                        onValueChange = viewModel::setPassword,
                        label = { Text("应用密码") },
                        singleLine = true,
                        enabled = !state.busy,
                        visualTransformation = passwordMask,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = state.remoteRoot,
                        onValueChange = viewModel::setRemoteRoot,
                        label = { Text("远端目录") },
                        singleLine = true,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("仅 Wi-Fi 同步", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "移动网络下同步会消耗流量",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.wifiOnly,
                            onCheckedChange = viewModel::setWifiOnly,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = viewModel::testConnection,
                        enabled = !state.busy && state.configured,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Cloud, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(text = "测试连接", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            GroupLabel("同步")
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "比较本地书库与远端目录，仅传输有变化的文件",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = viewModel::buildPlan,
                            enabled = !state.busy && state.configured,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("预览差异")
                        }
                        Button(
                            onClick = viewModel::execute,
                            enabled = !state.busy && state.plan != null && !(state.plan?.isEmpty ?: true),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("开始同步")
                        }
                    }
                    if (state.busy) {
                        Spacer(Modifier.height(16.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = state.phase.ifBlank { "处理中" },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        val progress = state.progress
                        if (progress != null && progress.total > 0) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { progress.fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = viewModel::cancel) {
                            Text("取消")
                        }
                    }
                }
            }

            val plan = state.plan
            if (plan != null && !state.busy) {
                Spacer(Modifier.height(16.dp))
                GroupLabel("待同步项")
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(text = plan.headline, style = MaterialTheme.typography.titleSmall)
                        if (plan.isEmpty) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "本地与远端内容一致。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Spacer(Modifier.height(8.dp))
                            plan.actionable.take(MAX_PLAN_ROWS).forEach { item ->
                                PlanRow(item)
                            }
                            if (plan.actionable.size > MAX_PLAN_ROWS) {
                                Text(
                                    text = "另有 ${plan.actionable.size - MAX_PLAN_ROWS} 项未展开",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = viewModel::discardPlan) {
                            Text("收起")
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            GroupLabel("本地快照")
            SnapshotPanel()

            val report = state.report
            if (report != null) {
                Spacer(Modifier.height(16.dp))
                GroupLabel("上次同步结果")
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = if (report.isSuccess) "同步完成" else "同步完成，部分文件失败",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (report.isSuccess) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = report.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = formatTime(report.finishedAt),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = "坚果云用户需在网页版「账户信息 → 安全选项」添加应用密码，不能直接使用登录密码。" +
                    "同步不会把本地删除传播到远端；两端都修改过时保留一份「冲突」副本，不覆盖任何一方。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StatusCard(state: SyncUiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = "云端备份", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (state.lastSyncAt > 0) {
                    "上次同步：${formatTime(state.lastSyncAt)}"
                } else {
                    "尚未同步"
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (state.lastSummary.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = state.lastSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (state.configured) "已配置连接" else "未配置连接",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PlanRow(item: SyncPlanItem) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = item.action.label,
                style = MaterialTheme.typography.labelMedium,
                color = when (item.action) {
                    SyncAction.UPLOAD -> MaterialTheme.colorScheme.primary
                    SyncAction.DOWNLOAD -> MaterialTheme.colorScheme.tertiary
                    SyncAction.KEEP_BOTH -> MaterialTheme.colorScheme.error
                    SyncAction.SKIP -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = item.key,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
            )
        }
        if (item.reason.isNotBlank()) {
            Text(
                text = item.reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(top = 6.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        )
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}

private fun formatTime(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))

private const val MAX_PLAN_ROWS = 12