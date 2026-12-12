package com.voicetyping.app.feature.writer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.voicetyping.app.feature.writer.virtual.LineVirtualEditorView

/**
 * 章节正文编辑区：AndroidView 包一层行虚拟化内核。
 *
 * 为什么不再是 EditText：EditText 底下的一整篇 DynamicLayout 会随正文长度线性变重，
 * 十万字章节里每敲一个字都要动一遍全局排版状态，怎么削常数都救不回来。
 * 这里换成按段落切行的自绘内核（[LineVirtualEditorView]），只排、只画屏幕里那十几行，
 * 单次输入成本与章节长度脱钩。
 *
 * 原来 Compose 输入事务里做的事（回车跳出符号对 / 列表接序 / 新行补缩进 / 自动替换 /
 * 段首放大 / 高亮 / 用户样式）全部搬进内核与句柄，行为保持不变。
 */
@Composable
internal fun NativeBodyEditor(
    handle: ChapterEditorHandle,
    fontSizeSp: Float,
    lineHeightScale: Float,
    letterSpacingSp: Float,
    textColorArgb: Int,
    cursorColorArgb: Int,
    pairSymbols: List<PunctuationSymbol>,
    pairJumpEnabled: Boolean,
    firstLineIndentEnabled: Boolean,
    autoReplaceEnabled: Boolean,
    replacementRules: List<TextReplacementRule>,
    leadEnabled: Boolean,
    leadScale: Float,
    highlightGroups: List<HighlightGroup>,
    onTextChanged: (String) -> Unit,
    onSelectionChanged: () -> Unit,
    onScrollChanged: (scrollY: Int, maxScroll: Int) -> Unit,
    onContentHeightChanged: () -> Unit,
    onFocusFirst: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnTextChanged by rememberUpdatedState(onTextChanged)
    val currentOnSelectionChanged by rememberUpdatedState(onSelectionChanged)
    val currentOnScrollChanged by rememberUpdatedState(onScrollChanged)
    val currentOnContentHeightChanged by rememberUpdatedState(onContentHeightChanged)
    val currentOnFocusFirst by rememberUpdatedState(onFocusFirst)

    // 增强参数递给句柄：内核回调时直接读最新值，不用把闭包塞进内核
    SideEffect {
        handle.pairSymbols = pairSymbols
        handle.pairJumpEnabled = pairJumpEnabled
        handle.firstLineIndentEnabled = firstLineIndentEnabled
        handle.autoReplaceRules = if (autoReplaceEnabled) replacementRules else emptyList()
        handle.onText = { value -> currentOnTextChanged(value) }
        handle.onSelection = { currentOnSelectionChanged() }
    }

    val styleKey = remember(leadEnabled, leadScale, highlightGroups) {
        StyleKey(leadEnabled, leadScale, highlightGroups)
    }
    val appliedKey = remember { arrayOfNulls<StyleKey>(1) }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            LineVirtualEditorView(context).apply {
                applyTypography(
                    fontSizeSp = fontSizeSp,
                    lineHeightScale = lineHeightScale,
                    letterSpacingSp = letterSpacingSp,
                    textColorArgb = textColorArgb,
                    cursorColorArgb = cursorColorArgb,
                )
                handle.onScroll = { scrollY, maxScroll -> currentOnScrollChanged(scrollY, maxScroll) }
                handle.onContentHeight = { currentOnContentHeightChanged() }
                handle.attach(this)
                handle.setAutoStyleParams(leadEnabled, leadScale, highlightGroups)
                appliedKey[0] = styleKey
                post { requestFocus() }
            }
        },
        update = { view ->
            view.applyTypography(
                fontSizeSp = fontSizeSp,
                lineHeightScale = lineHeightScale,
                letterSpacingSp = letterSpacingSp,
                textColorArgb = textColorArgb,
                cursorColorArgb = cursorColorArgb,
            )
            // 自动层只在参数真的变了时重排：输入路径上内核自己按行现算
            if (appliedKey[0] != styleKey) {
                appliedKey[0] = styleKey
                handle.setAutoStyleParams(styleKey.leadEnabled, styleKey.leadScale, styleKey.groups)
            }
        },
    )

    DisposableEffect(handle) {
        currentOnFocusFirst()
        onDispose { }
    }
}

internal data class StyleKey(
    val leadEnabled: Boolean,
    val leadScale: Float,
    val groups: List<HighlightGroup>,
)