package com.voicetyping.app.feature.writer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.voicetyping.app.feature.richtext.TextTint

/** 超过这个长度不再着色：整章扫描的代价大于收益，也避免长按/输入时的长帧。 */
internal const val EDITOR_MAX_TINT_LENGTH = 200_000

/** 视口之外的余量：滚动时下一屏通常已经在样式里，不会出现"滚过去才上色"。 */
internal const val EDITOR_TINT_WINDOW_MARGIN = 1_200

/** 窗口挪动超过这么多字符才重建输出变换，避免每帧都触发一次重新布局。 */
internal const val EDITOR_TINT_WINDOW_SHIFT = 600

/**
 * 编辑器高亮着色管线。
 *
 * 历史问题：先是 `remember(text) { findRanges(...) }` 在组合期同步扫全章；
 * 后来改成防抖 60ms + 后台线程，字数一多仍然能看出"打字停顿一下才上色"——
 * 因为真正的问题不是时机，而是**每次都要把整章重新过一遍**：
 * 十万字章节，一次全量扫描就是几毫秒到十几毫秒，防抖只是让这件事发生得晚一点。
 *
 * 现在的做法是把成本压到与字数无关：
 * 1. 只计算视口附近 [window] 覆盖的段落，视口外的内容滚到时再算；
 * 2. 段落级缓存命中即直接复用，输入一次只重算光标所在的那一段；
 * 3. 因为单次成本已经很小，同步在组合期算完即可 —— 少一层线程切换，
 *    也就没有"文字先变、颜色后到"的那一帧，观感上着色是跟手即时出现的。
 */
@Composable
fun rememberEditorTints(
    text: String,
    groups: List<HighlightGroup>,
    window: IntRange,
    maxLength: Int = EDITOR_MAX_TINT_LENGTH,
): List<TextTint> {
    // 词库或配色变了，段落缓存整体失效
    LaunchedEffect(groups) {
        HighlightMatcher.clearParagraphCache()
    }

    return remember(text, groups, window.first, window.last, maxLength) {
        if (groups.isEmpty() || text.isEmpty() || text.length > maxLength) {
            emptyList()
        } else {
            HighlightMatcher.findTints(text, groups, window)
        }
    }
}
