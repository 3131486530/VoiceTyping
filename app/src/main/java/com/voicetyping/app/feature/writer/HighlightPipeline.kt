package com.voicetyping.app.feature.writer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.voicetyping.app.feature.richtext.TextTint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** 超过这个长度不再着色：整章扫描的代价大于收益，也避免长按/输入时的长帧。 */
internal const val EDITOR_MAX_TINT_LENGTH = 200_000

/** 连续输入时合并成一帧，避免每个按键都跑一遍词库匹配。 */
private const val TINT_DEBOUNCE_MS = 60L

/**
 * 编辑器高亮着色管线。
 *
 * 之前是 `remember(text) { findRanges(...) }`：每次文本变化都在组合期同步跑完整词库扫描，
 * 正文越长、词条越多，单帧耗时越高，中文输入法每个候选变化都会触发一次。
 *
 * 现在分四步收敛成本：
 * 1. 输入法组词期间（composition 非空）不重算，沿用上一次结果 —— 组词时文字在抖动，
 *    着色本来也不稳定，省掉这段时间的全部扫描；
 * 2. 60ms 防抖，连续快速输入只算最后一次；
 * 3. 计算挪到 Dispatchers.Default，不阻塞组合与测量；
 * 4. 按段落做结果缓存，改一段只重算一段（见 [HighlightMatcher.findTints]）。
 */
@Composable
fun rememberEditorTints(
    text: String,
    groups: List<HighlightGroup>,
    composing: Boolean,
    maxLength: Int = EDITOR_MAX_TINT_LENGTH,
): List<TextTint> {
    var tints by remember { mutableStateOf(emptyList<TextTint>()) }

    // 词库或配色变了，段落缓存整体失效
    LaunchedEffect(groups) {
        HighlightMatcher.clearParagraphCache()
    }

    LaunchedEffect(text, groups, composing, maxLength) {
        if (groups.isEmpty() || text.isEmpty() || text.length > maxLength) {
            tints = emptyList()
            return@LaunchedEffect
        }
        if (composing) return@LaunchedEffect
        delay(TINT_DEBOUNCE_MS)
        tints = withContext(Dispatchers.Default) {
            HighlightMatcher.findTints(text, groups)
        }
    }

    return tints
}