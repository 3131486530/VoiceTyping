package com.voicetyping.app.feature.sync

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.voicetyping.app.data.sync.CloudSyncConfigStore
import com.voicetyping.app.data.sync.RestoreEngine
import com.voicetyping.app.data.sync.SnapshotInfo
import com.voicetyping.app.data.sync.SnapshotReason
import com.voicetyping.app.data.sync.SnapshotStore
import com.voicetyping.app.data.sync.SyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val STAMP_FORMAT = DateTimeFormatter.ofPattern("MM-dd HH:mm")

/** 后台自动同步开关与上次检查时间。 */
@Composable
fun SyncAutomationPanel() {
    val context = LocalContext.current
    val store = remember(context) { CloudSyncConfigStore(context) }
    var autoSync by remember { mutableStateOf(store.autoSync) }
    var lastCheck by remember { mutableLongStateOf(store.lastCheckAt) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "后台自动同步", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "写作停顿、切到后台、定时兜底时自动同步；已开启「仅 Wi-Fi」时只在不计费网络执行",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = autoSync,
                    onCheckedChange = { checked ->
                        autoSync = checked
                        store.autoSync = checked
                        SyncScheduler.applySettings(context, checked)
                        lastCheck = store.lastCheckAt
                    },
                )
            }
            if (autoSync) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "上次后台检查：" + if (lastCheck <= 0L) "尚未执行" else formatStamp(lastCheck),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 本地整库快照的创建、列举与回滚入口。 */
@Composable
fun SnapshotPanel() {
    val context = LocalContext.current
    val store = remember(context) { SnapshotStore(context) }
    val restorer = remember(context) { RestoreEngine(context) }
    val scope = rememberCoroutineScope()
    var snapshots by remember { mutableStateOf<List<SnapshotInfo>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<SnapshotInfo?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
        snapshots = withContext(Dispatchers.IO) { store.list() }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = "本地快照", style = MaterialTheme.typography.titleSmall)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "同步前会自动留存整库快照，可整体回滚到某个时间点；保留最近 5 份与 7 天内每日 1 份，总量不超过 200 MB",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        note = null
                        scope.launch {
                            val created = withContext(Dispatchers.IO) { store.create(SnapshotReason.MANUAL) }
                            note = if (created == null) "书库为空，未创建快照" else "已创建快照 ${created.displayTime}"
                            snapshots = withContext(Dispatchers.IO) { store.list() }
                            busy = false
                        }
                    },
                ) {
                    Text(text = "立即创建快照")
                }
                TextButton(
                    enabled = !busy && snapshots.isNotEmpty(),
                    onClick = { pending = snapshots.firstOrNull() },
                ) {
                    Text(text = "回滚到最近快照")
                }
            }
            if (busy) {
                Text(
                    text = "处理中，请稍候…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (snapshots.isEmpty()) {
                Text(
                    text = "暂无快照",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                snapshots.take(6).forEach { info ->
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = info.displayTime, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = info.reasonLabel + " · " + formatBytes(info.bytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(enabled = !busy, onClick = { pending = info }) {
                            Text(text = "恢复")
                        }
                    }
                }
            }
            note?.let { text ->
                Spacer(modifier = Modifier.height(6.dp))
                Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }

    pending?.let { info ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(text = "恢复到该快照？") },
            text = {
                Text(
                    text = "将把本地书库恢复到 ${info.displayTime} 的状态。当前内容会先自动另存一份快照，云端文件不会被删除，下次同步会重新比对。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pending = null
                        busy = true
                        note = null
                        scope.launch {
                            val report = restorer.restore(info)
                            note = if (report.failures.isEmpty()) {
                                report.summary
                            } else {
                                report.summary + "：" + report.failures.take(2).joinToString("；")
                            }
                            snapshots = withContext(Dispatchers.IO) { store.list() }
                            busy = false
                        }
                    },
                ) {
                    Text(text = "恢复")
                }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) {
                    Text(text = "取消")
                }
            },
        )
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun formatStamp(millis: Long): String =
    STAMP_FORMAT.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))