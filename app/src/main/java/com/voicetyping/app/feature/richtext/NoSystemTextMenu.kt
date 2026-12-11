package com.voicetyping.app.feature.richtext

import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuDropdownProvider
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus

/**
 * 屏蔽系统自带的文本选择菜单（复制 / 全选那条浮条）。
 *
 * 编辑器自己有一条跟随选区的格式工具栏，系统菜单会跟它叠在同一个位置互相遮挡，
 * 所以这里把两个 Provider 都换成"什么都不显示"的空实现：选中文字只剩我们自己的工具栏。
 * 复制粘贴仍可用——输入框的长按粘贴走的是系统剪贴板服务，不依赖这个菜单。
 */
@Composable
fun NoSystemTextMenu(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalTextContextMenuToolbarProvider provides SilentTextContextMenu,
        LocalTextContextMenuDropdownProvider provides SilentTextContextMenu,
        LocalTextToolbar provides SilentTextToolbar,
        content = content,
    )
}

private object SilentTextContextMenu : TextContextMenuProvider {
    override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) = Unit
}

@Suppress("DEPRECATION")
private object SilentTextToolbar : TextToolbar {
    override val status: TextToolbarStatus = TextToolbarStatus.Hidden

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) = Unit

    override fun hide() = Unit
}