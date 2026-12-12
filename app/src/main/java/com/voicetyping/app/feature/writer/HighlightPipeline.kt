package com.voicetyping.app.feature.writer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.voicetyping.app.feature.richtext.TextTint

/** 超过这个长度不再着色：整章扫描的代价大于收益，也避免长按/输入时的长帧。 */
internal const val EDITOR_MAX_TINT_LENGTH = 200_000

/**
 * 编辑器高亮着色管线。
 *
 * 这段历史走过三版：先是组合期同步扫全章；再改成防抖 + 后台线程；再改成按视口开窗只算可见段落。
 * 窗口那版在长文本上出了两个问题，所以退回来了：
 *
 * 1. 窗口要等 `TextLayoutResult` 才能算出来，粘贴整篇对话时布局还没就绪，窗口退化成一个点，
 *    首屏文字整块没颜色；等布局好了、滚动一动才补上——这就是"前面几段没高亮、后面正常、
 *    重进章节又好了"的成因（重进时先读到底再布局，窗口一次算对）。
 * 2. 窗口变化会重建 `OutputTransformation`，重建又触发重新布局，重新布局再改窗口，
 *    在粘贴大段文本这种一次位移几千字的情况下会连着转好几圈，字数越多越明显。
 *
 * 现在回到整章着色，但成本靠两处压住：段落级缓存（改一段只重算一段）、正则编译缓存，
 * 以及输出变换里"先收集排序、再一次性写入"（见 autoOutputTransformation）。
 * 少了线程切换和窗口这套反馈环，着色在组合期同步算完，打字就是跟手出颜色。
 */
@Composable
fun rememberEditorTints(
    text: String,
    groups: List<HighlightGroup>,
    maxLength: Int = EDITOR_MAX_TINT_LENGTH,
): List<TextTint> {
    // 词库或配色变了，段落缓存整体失效
    LaunchedEffect(groups) {
        HighlightMatcher.clearParagraphCache()
    }

    return remember(text, groups, maxLength) {
        if (groups.isEmpty() || text.isEmpty() || text.length > maxLength) {
            emptyList()
        } else {
            HighlightMatcher.findTints(text, groups)
        }
    }
}