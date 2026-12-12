package com.voicetyping.app.feature.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.voicetyping.app.data.update.UpdateInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val REPO_URL = "https://github.com/3131486530/VoiceTyping"
private const val RELEASES_URL = "$REPO_URL/releases"

/** 关于页：版本信息、更新检查、开源地址；新版本可在应用内多线路下载并直接安装。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    viewModel: UpdateViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(Unit) { viewModel.check(manual = false) }

    LaunchedEffect(state.message) {
        val text = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.consumeMessage()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("关于") },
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

            AboutCard {
                Column(Modifier.padding(16.dp)) {
                    Text("VoiceTyping", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "本地优先的安卓写作工具，作品数据保存在设备上。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
                InfoRow("当前版本", "v${state.currentVersion}")
                HorizontalDivider()
                InfoRow("应用包名", context.packageName)
            }

            GroupLabel("更新")
            AboutCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("自动检查更新", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = "打开书架时隔一段时间检查一次，有新版只提示不下载",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.autoCheck,
                        onCheckedChange = viewModel::setAutoCheck,
                    )
                }
                HorizontalDivider()
                InfoRow("上次检查", formatCheckTime(state.lastCheckAt))

                val result = state.result
                when {
                    state.pendingUpdate && result != null -> {
                        HorizontalDivider()
                        UpdateAvailableBlock(
                            info = result.latest,
                            downloading = state.downloading,
                            progress = state.progress,
                            source = state.downloadSource,
                            speed = state.downloadSpeed,
                            onDownload = { viewModel.downloadAndInstall() },
                            onIgnore = viewModel::ignoreLatest,
                        )
                    }

                    result != null && result.hasUpdate && result.latest.version == state.ignoredVersion -> {
                        HorizontalDivider()
                        Text(
                            text = "已忽略 v${result.latest.version}，发布新版本后会再次提醒。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }

                    result != null && !result.hasUpdate -> {
                        HorizontalDivider()
                        Text(
                            text = "当前已是最新版本。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                ) {
                    Button(
                        onClick = { viewModel.check(manual = true) },
                        enabled = !state.checking,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (state.checking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.size(8.dp))
                            Text("检查中")
                        } else {
                            Text("检查更新")
                        }
                    }
                }
            }

            GroupLabel("开源")
            AboutCard {
                LinkRow("项目仓库", REPO_URL) { openUrl(context, REPO_URL) }
                HorizontalDivider()
                LinkRow("发布页面", RELEASES_URL) { openUrl(context, RELEASES_URL) }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = "发现新版本后可在应用内直接下载并安装，签名固定，覆盖安装即可升级，不需要先卸载旧版本。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun UpdateAvailableBlock(
    info: UpdateInfo,
    downloading: Boolean,
    progress: Float,
    source: String,
    speed: Long,
    onDownload: () -> Unit,
    onIgnore: () -> Unit,
) {
    Column(Modifier.padding(16.dp)) {
        Text(
            text = "发现新版本 v${info.version}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        if (info.publishedAt.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "发布于 ${info.publishedAt.take(10)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (info.notes.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 240.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(text = info.notes, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onDownload,
                enabled = !downloading,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    when {
                        !downloading -> "下载并安装"
                        progress >= 0f -> "下载中 ${(progress * 100).toInt()}%"
                        else -> "下载中"
                    },
                )
            }
            TextButton(onClick = onIgnore) {
                Text("忽略此版本")
            }
        }
        if (downloading) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = buildString {
                    append("线路：")
                    append(source.ifBlank { "直连" })
                    if (speed > 0L) {
                        append(" · ")
                        append(formatSpeed(speed))
                    }
                    if (info.sha256.isNotBlank()) append(" · 校验已开启")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 把字节每秒格式化成 KB/s 或 MB/s，方便直观判断线路是否真的快。 */
private fun formatSpeed(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0L) return "测速中"
    val kilobytes = bytesPerSecond / 1024.0
    return if (kilobytes >= 1024.0) {
        String.format(Locale.US, "%.1f MB/s", kilobytes / 1024.0)
    } else {
        String.format(Locale.US, "%.0f KB/s", kilobytes)
    }
}

@Composable
private fun AboutCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column { content() }
    }
}

@Composable
private fun InfoRow(title: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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

private fun formatCheckTime(timestamp: Long): String {
    if (timestamp <= 0L) return "尚未检查"
    return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(timestamp))
}

private fun openUrl(context: Context, url: String) {
    if (url.isBlank()) return
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (error: Exception) {
        // 没有可用浏览器时只记录日志，页面本身已展示链接文本。
        Log.w("AboutScreen", "无法打开链接：$url", error)
    }
}