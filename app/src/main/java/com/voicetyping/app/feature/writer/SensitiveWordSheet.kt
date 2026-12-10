package com.voicetyping.app.feature.writer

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.voicetyping.app.data.SensitiveWordStore

/** 单个章节最多展示的命中行数。 */
private const val MAX_VISIBLE_LINES = 5

/** 可选标红颜色，空串表示跟随主题错误色。 */
private val COLOR_PRESETS = listOf("", "#D32F2F", "#F57C00", "#C2185B", "#7B1FA2", "#1976D2")

/**
 * 敏感词检测面板：扫描全部章节，按章节列出命中行，可跳转定位。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SensitiveWordSheet(
    scanning: Boolean,
    results: List<SensitiveWordResult>,
    words: List<String>,
    enabled: Boolean,
    colorHex: String,
    onEnabledChange: (Boolean) -> Unit,
    onColorChange: (String) -> Unit,
    onEditWords: () -> Unit,
    onRescan: () -> Unit,
    onJump: (SensitiveWordResult, SensitiveWordHit) -> Unit,
    onDismiss: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val accent = accentColor(colorHex)
    val wordCount = words.size

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        ) {
            Text("敏感词检测", style = MaterialTheme.typography.titleMedium)
            Text(
                "扫描全部章节并定位敏感词",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))

            // 工具栏：标红开关、标红颜色、编辑词库、重新扫描
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = enabled, onCheckedChange = onEnabledChange)
                Spacer(Modifier.width(6.dp))
                Text(
                    "启用",
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Icon(
                    imageVector = Icons.Outlined.Palette,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(4.dp))
                for (preset in COLOR_PRESETS) {
                    ColorDot(
                        color = if (preset.isEmpty()) colorScheme.error else (colorOf(preset) ?: colorScheme.error),
                        selected = preset.equals(colorHex, ignoreCase = true),
                        onClick = { onColorChange(preset) },
                    )
                }
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = onEditWords) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("编辑词库")
                }
                IconButton(onClick = onRescan, enabled = !scanning) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "重新扫描",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // 汇总：章节数、命中处数、词条数
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (scanning) {
                        "正在扫描…"
                    } else {
                        "共 ${results.size} 个章节 / ${results.sumOf { it.totalMatches }} 处"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "$wordCount 个词条",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(Modifier.height(4.dp))

            Box(modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 420.dp)) {
                when {
                    scanning -> CenterHint("正在扫描全部章节…", accent, showProgress = true)
                    words.isEmpty() -> CenterHint("敏感词库为空，请先编辑词库", accent)
                    results.isEmpty() -> CenterHint("未发现敏感词", accent, verified = true)
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    ) {
                        items(results, key = { it.chapterId }) { result ->
                            ResultGroup(
                                result = result,
                                accent = accent,
                                words = words,
                                onJump = onJump,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 标红颜色圆点。 */
@Composable
private fun ColorDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(horizontal = 2.dp, vertical = 6.dp)
            .size(18.dp)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                shape = CircleShape,
            )
            .padding(4.dp)
            .background(color, CircleShape)
            .clickable(onClick = onClick),
    )
}

/** 空状态与扫描中提示。 */
@Composable
private fun CenterHint(
    text: String,
    accent: Color,
    showProgress: Boolean = false,
    verified: Boolean = false,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when {
            showProgress -> CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.dp,
                color = accent,
            )
            verified -> Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            )
            else -> Icon(
                imageVector = Icons.Outlined.TextFields,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        )
    }
}

/** 单个章节的结果分组：章节标题行 + 前若干条命中行。 */
@Composable
private fun ResultGroup(
    result: SensitiveWordResult,
    accent: Color,
    words: List<String>,
    onJump: (SensitiveWordResult, SensitiveWordHit) -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val firstHit = result.hits.firstOrNull()

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Surface(
            color = colorScheme.surfaceContainerHighest.copy(alpha = 0.3f),
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = firstHit != null) {
                    if (firstHit != null) onJump(result, firstHit)
                },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = accent,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = result.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .background(accent.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        "${result.totalMatches}",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        result.hits.take(MAX_VISIBLE_LINES).forEach { hit ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp)
                    .clickable { onJump(result, hit) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "L${hit.lineNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.width(34.dp),
                )
                Text(
                    text = highlightedLine(hit.lineContent, accent, words),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (result.hits.size > MAX_VISIBLE_LINES) {
            Text(
                text = "还有 ${result.hits.size - MAX_VISIBLE_LINES} 处命中...",
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
            )
        }
    }
}

/** 把命中行内的词条标注为标红并加删除线。 */
@Composable
private fun highlightedLine(line: String, accent: Color, words: List<String>): AnnotatedString {
    val style = SpanStyle(
        color = accent,
        fontWeight = FontWeight.SemiBold,
        textDecoration = TextDecoration.LineThrough,
    )
    val ranges = remember(line, accent, words) { sensitiveWordRanges(line, words) }
    if (ranges.isEmpty()) return AnnotatedString(line)
    return buildAnnotatedString {
        append(line)
        for (range in ranges) {
            addStyle(style, range.first, range.last + 1)
        }
    }
}

/** 词库编辑对话框：一行一个词条或多词条用顿号分隔。 */
@Composable
fun SensitiveWordEditorDialog(
    initialWords: List<String>,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
) {
    var draft by remember {
        mutableStateOf(initialWords.joinToString("、"))
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑敏感词库") },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                placeholder = { Text("用「、」分隔词条") },
                textStyle = MaterialTheme.typography.bodyMedium,
                minLines = 6,
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(SensitiveWordStore.splitWords(draft)) }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

/** 主题内的标红颜色：#RRGGBB 或空串（跟随主题错误色）。 */
@Composable
fun accentColor(colorHex: String): Color {
    if (colorHex.isBlank()) return MaterialTheme.colorScheme.error
    return colorOf(colorHex) ?: MaterialTheme.colorScheme.error
}

/** 解析 #RRGGBB 字符串，非法返回 null。 */
fun colorOf(colorHex: String): Color? {
    val hex = colorHex.trim().removePrefix("#")
    if (hex.length != 6) return null
    val value = hex.toLongOrNull(16) ?: return null
    return Color(0xFF000000L or value)
}
