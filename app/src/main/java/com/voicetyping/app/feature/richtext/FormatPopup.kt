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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.voicetyping.app.data.RichSpan
import kotlin.math.roundToInt

// 两行布局：第一行字形与剪贴板，第二行字号与颜色。按钮压到 28dp，整体比单行矮一半、窄一截。
private const val POPUP_HEIGHT_DP = 68f
private const val POPUP_ESTIMATED_WIDTH_DP = 204f
private const val BUTTON_SIZE_DP = 28f
private const val ICON_SIZE_DP = 15f
private const val SWATCH_SIZE_DP = 18f
// 选区两端的选中手柄会伸到行外，工具栏必须再往上让开这么高，否则会被水滴压住
private const val HANDLE_CLEARANCE_DP = 34f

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
    val popupHeightPx = with(density) { POPUP_HEIGHT_DP.dp.roundToPx() }
    val handleClearancePx = with(density) { HANDLE_CLEARANCE_DP.dp.roundToPx() }
    val popupWidthPx = with(density) { POPUP_ESTIMATED_WIDTH_DP.dp.roundToPx() }
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.roundToPx() }
    // 拿不到排版结果时（例如正文刚被整篇替换）退化为屏幕中部的固定位置，功能不降级。
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.roundToPx() }
    val x = if (box != null) {
        (box.left.roundToInt() - popupWidthPx / 3)
            .coerceIn(0, (screenWidthPx - popupWidthPx).coerceAtLeast(0))
    } else {
        ((screenWidthPx - popupWidthPx) / 2).coerceAtLeast(0)
    }
    val y = if (box != null) {
        val above = (box.top - popupHeightPx - handleClearancePx).roundToInt()
        // 上方放不下就翻到选区下方，同样让开手柄高度
        if (above > 0) above else (box.bottom + handleClearancePx).roundToInt()
    } else {
        (screenHeightPx * 0.45f).roundToInt()
    }

    Popup(
        alignment = Alignment.TopStart,
        offset = IntOffset(x, y),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 6.dp,
            shadowElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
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
                        contentPadding = PaddingValues(horizontal = 6.dp),
                    ) {
                        Text("清除", style = MaterialTheme.typography.labelSmall)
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
                        contentPadding = PaddingValues(horizontal = 6.dp),
                    ) {
                        Text("复制", style = MaterialTheme.typography.labelSmall)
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
                        contentPadding = PaddingValues(horizontal = 6.dp),
                    ) {
                        Text("粘贴", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    TextButton(
                        onClick = {
                            apply {
                                it.copy(sizeScale = (it.sizeScale - 0.12f).coerceIn(0.75f, 2.5f))
                            }
                        },
                        modifier = Modifier.height(BUTTON_SIZE_DP.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp),
                    ) {
                        Text("A-", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(
                        onClick = {
                            apply {
                                it.copy(sizeScale = (it.sizeScale + 0.12f).coerceIn(0.75f, 2.5f))
                            }
                        },
                        modifier = Modifier.height(BUTTON_SIZE_DP.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp),
                    ) {
                        Text("A+", style = MaterialTheme.typography.labelSmall)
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
