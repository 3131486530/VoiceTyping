package com.voicetyping.app.feature.richtext

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.voicetyping.app.data.RichSpan
import kotlin.math.roundToInt

// 两行布局：第一行字形与剪贴板，第二行字号与颜色。
private const val POPUP_GAP_PX = 8
private const val BUTTON_SIZE_DP = 32f
private const val ICON_SIZE_DP = 18f
private const val SWATCH_SIZE_DP = 20f

private val formatColors = listOf(
    0xFFE53935.toInt(),
    0xFF1E88E5.toInt(),
    0xFF43A047.toInt(),
    0xFFFB8C00.toInt(),
    0xFF8E24AA.toInt(),
)

/**
 * 选区浮动格式条：选中一段正文后浮在选区上方，只改用户样式，不往正文里塞任何标记。
 *
 * 选区一旦收起就自动隐藏（state.selection 变化驱动），弹窗本身不抢焦点，
 * 否则键盘收起、选区丢失，用户点按钮时选中范围已经没了。
 * 系统自带的文本菜单由 NoSystemTextMenu 关掉，这里独占选区上方那一条位置。
 */
@Composable
fun SelectionFormatPopup(
    state: TextFieldState,
    layoutResult: TextLayoutResult?,
    baseFontSizeSp: Float,
    visible: Boolean,
    contentOffsetX: Dp = 0.dp,
    contentOffsetY: Dp = 0.dp,
    scrollOffsetPx: Int = 0,
    onStylesChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    val selection = state.selection
    if (selection.collapsed) return
    val layout = layoutResult
    val textLength = layout?.layoutInput?.text?.length ?: state.text.length
    val current = state.currentSelectionSpan(baseFontSizeSp)
    val activeTint = MaterialTheme.colorScheme.primary
    val idleTint = MaterialTheme.colorScheme.onSurfaceVariant
    // 改样式不一定会改文本，改完主动上报一次，否则样式要等下次输入才落盘。
    val apply: ((RichSpan) -> RichSpan) -> Unit = { transform ->
        state.applySelectionSpan(baseFontSizeSp, transform)
        onStylesChanged()
    }
    if (textLength == 0) return

    val context = LocalContext.current
    val clipboard = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val anchor = (selection.min).coerceIn(0, textLength - 1)
    val box = layout?.let { runCatching { it.getBoundingBox(anchor) }.getOrNull() }
    // 排版坐标是"文本内容坐标"，外面还套着左右留白、上留白和滚动了多少，要一起算进来。
    val offsetXPx = with(density) { contentOffsetX.roundToPx() }
    val offsetYPx = with(density) { contentOffsetY.roundToPx() }
    // 位置在 PopupPositionProvider 里算：能拿到弹窗实测宽高和窗口边界，
    // 不靠估算常量，工具栏的底边就正好压在选区首行上沿。
    val positionProvider = remember(anchor, box, offsetXPx, offsetYPx, scrollOffsetPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val popupWidth = popupContentSize.width
                val popupHeight = popupContentSize.height
                val maxX = (windowSize.width - popupWidth).coerceAtLeast(0)
                val maxY = (windowSize.height - popupHeight).coerceAtLeast(0)
                val bounds = box
                if (bounds == null) {
                    // 拿不到排版结果时（例如正文刚被整篇替换）退化为屏幕中部的固定位置，功能不降级
                    return IntOffset(
                        (maxX / 2).coerceAtLeast(0),
                        ((windowSize.height * 0.45f).roundToInt()).coerceIn(0, maxY),
                    )
                }
                val contentLeft = anchorBounds.left + offsetXPx + bounds.left.roundToInt()
                val contentTop = anchorBounds.top + offsetYPx + bounds.top.roundToInt() - scrollOffsetPx
                val contentBottom = anchorBounds.top + offsetYPx + bounds.bottom.roundToInt() - scrollOffsetPx
                val x = (contentLeft - popupWidth / 3).coerceIn(0, maxX)
                // 工具栏整条贴在选区上方，上方顶到屏幕外才翻到选区下方
                val above = contentTop - popupHeight - POPUP_GAP_PX
                val y = if (above > 0) above else contentBottom + POPUP_GAP_PX
                return IntOffset(x, y.coerceIn(0, maxY))
            }
        }
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false),
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    IconButton(
                        onClick = { apply { it.copy(bold = !it.bold) } },
                        modifier = Modifier.size(BUTTON_SIZE_DP.dp),
                    ) {
                        Icon(
                            Icons.Filled.FormatBold,
                            contentDescription = "加粗",
                            modifier = Modifier.size(ICON_SIZE_DP.dp),
                            tint = if (current.bold) activeTint else idleTint,
                        )
                    }
                    IconButton(
                        onClick = { apply { it.copy(italic = !it.italic) } },
                        modifier = Modifier.size(BUTTON_SIZE_DP.dp),
                    ) {
                        Icon(
                            Icons.Filled.FormatItalic,
                            contentDescription = "斜体",
                            modifier = Modifier.size(ICON_SIZE_DP.dp),
                            tint = if (current.italic) activeTint else idleTint,
                        )
                    }
                    IconButton(
                        onClick = { apply { it.copy(underline = !it.underline) } },
                        modifier = Modifier.size(BUTTON_SIZE_DP.dp),
                    ) {
                        Icon(
                            Icons.Filled.FormatUnderlined,
                            contentDescription = "下划线",
                            modifier = Modifier.size(ICON_SIZE_DP.dp),
                            tint = if (current.underline) activeTint else idleTint,
                        )
                    }
                    IconButton(
                        onClick = { apply { it.copy(strike = !it.strike) } },
                        modifier = Modifier.size(BUTTON_SIZE_DP.dp),
                    ) {
                        Icon(
                            Icons.Filled.FormatStrikethrough,
                            contentDescription = "删除线",
                            modifier = Modifier.size(ICON_SIZE_DP.dp),
                            tint = if (current.strike) activeTint else idleTint,
                        )
                    }
                    TextButton(
                        onClick = {
                            state.clearSelectionStyles()
                            onStylesChanged()
                        },
                        modifier = Modifier.height(BUTTON_SIZE_DP.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("清除", style = MaterialTheme.typography.labelMedium)
                    }
                    // 系统文本菜单已经关掉，复制粘贴在这里补上，选中态就能直接用
                    TextButton(
                        onClick = {
                            val current = state.selection
                            val copied = state.text.toString()
                                .substring(
                                    current.min.coerceIn(0, state.text.length),
                                    current.max.coerceIn(0, state.text.length),
                                )
                            clipboard?.setPrimaryClip(ClipData.newPlainText("正文", copied))
                        },
                        modifier = Modifier.height(BUTTON_SIZE_DP.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("复制", style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(
                        onClick = {
                            val pasted = clipboard?.primaryClip
                                ?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)
                                ?.coerceToText(context)
                                ?.toString()
                            if (!pasted.isNullOrEmpty()) {
                                val current = state.selection
                                state.edit {
                                    replace(current.min, current.max, pasted)
                                }
                                onStylesChanged()
                            }
                        },
                        modifier = Modifier.height(BUTTON_SIZE_DP.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("粘贴", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    TextButton(
                        onClick = {
                            apply {
                                it.copy(sizeScale = (it.sizeScale - 0.12f).coerceIn(0.75f, 2.5f))
                            }
                        },
                        modifier = Modifier.height(BUTTON_SIZE_DP.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("A-", style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(
                        onClick = {
                            apply {
                                it.copy(sizeScale = (it.sizeScale + 0.12f).coerceIn(0.75f, 2.5f))
                            }
                        },
                        modifier = Modifier.height(BUTTON_SIZE_DP.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("A+", style = MaterialTheme.typography.labelMedium)
                    }
                    for (argb in formatColors) {
                        Box(
                            modifier = Modifier
                                .size(SWATCH_SIZE_DP.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .clickable { apply { it.copy(colorArgb = argb) } },
                        )
                    }
                }
            }
        }
    }
}
