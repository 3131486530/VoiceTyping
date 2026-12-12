package com.voicetyping.app.feature.richtext

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.RectF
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.voicetyping.app.data.RichSpan
import com.voicetyping.app.feature.writer.ChapterEditorHandle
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
 * 选区浮动格式条（原生编辑框版）。
 *
 * 和 Compose 版功能一一对应，只是样式读写走 [ChapterEditorHandle]，
 * 锚点改用原生 Layout 算出来的选区矩形。弹窗不抢焦点，否则键盘一收，
 * 选区就没了，用户点按钮时选中范围已经丢了。
 */
@Composable
fun NativeSelectionFormatPopup(
    handle: ChapterEditorHandle,
    anchor: RectF?,
    baseFontSizeSp: Float,
    visible: Boolean,
    contentOffsetX: Dp = 0.dp,
    contentOffsetY: Dp = 0.dp,
    onStylesChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    if (!handle.hasSelection) return
    val current = handle.currentSelectionSpan(baseFontSizeSp)
    val activeTint = MaterialTheme.colorScheme.primary
    val idleTint = MaterialTheme.colorScheme.onSurfaceVariant
    val apply: ((RichSpan) -> RichSpan) -> Unit = { transform ->
        handle.applySelectionSpan(baseFontSizeSp, transform)
        onStylesChanged()
    }

    val context = LocalContext.current
    val clipboard = remember(context) {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    }
    val density = LocalDensity.current
    val offsetXPx = with(density) { contentOffsetX.roundToPx() }
    val offsetYPx = with(density) { contentOffsetY.roundToPx() }

    val positionProvider = remember(anchor, offsetXPx, offsetYPx) {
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
                val box = anchor
                if (box == null) {
                    // 拿不到排版结果时退化为屏幕中部固定位置，功能不降级
                    return IntOffset(
                        (maxX / 2).coerceAtLeast(0),
                        ((windowSize.height * 0.45f).roundToInt()).coerceIn(0, maxY),
                    )
                }
                // 横向挂在选区中点正上方：挂左端时工具条整条往右铺，长选区里越看越偏
                val contentCenterX = anchorBounds.left + offsetXPx + (box.left + box.right) / 2f
                val contentTop = anchorBounds.top + offsetYPx + box.top.roundToInt()
                val contentBottom = anchorBounds.top + offsetYPx + box.bottom.roundToInt()
                val x = (contentCenterX - popupWidth / 2f).roundToInt().coerceIn(0, maxX)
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
                            handle.clearSelectionStyles()
                            onStylesChanged()
                        },
                        modifier = Modifier.height(BUTTON_SIZE_DP.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("清除", style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(
                        onClick = {
                            val copied = handle.selectedText()
                            if (copied.isNotEmpty()) {
                                clipboard?.setPrimaryClip(ClipData.newPlainText("正文", copied))
                            }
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
                                handle.replaceRange(
                                    handle.selectionMin,
                                    handle.selectionMax,
                                    pasted,
                                )
                                onStylesChanged()
                            }
                        },
                        modifier = Modifier.height(BUTTON_SIZE_DP.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("粘贴", style = MaterialTheme.typography.labelMedium)
                    }
                    // 系统文本菜单已关掉，全选在这里补上
                    TextButton(
                        onClick = {
                            handle.setSelection(0, handle.text.length)
                        },
                        modifier = Modifier.height(BUTTON_SIZE_DP.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("全选", style = MaterialTheme.typography.labelMedium)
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