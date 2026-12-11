package com.voicetyping.app.feature.outline

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.filled.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.voicetyping.app.data.OutlineRow

private fun headingLabel(level: Int): String = when (level) {
    1 -> "H1 大标题"
    2 -> "H2 中标题"
    3 -> "H3 小标题"
    else -> "正文"
}

/**
 * 大纲页：树形大纲编辑，节点文本、层级、标题级别、备注自动保存。
 * 支持折叠展开、升降级、上下移动、新建同级/子级、删除。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutlineScreen(bookId: String, onBack: () -> Unit, onOpenBoards: () -> Unit = {}) {
    val viewModel: OutlineViewModel = viewModel(factory = OutlineViewModel.factory(bookId))
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    var actionRow by remember { mutableStateOf<OutlineRow?>(null) }
    var noteRow by remember { mutableStateOf<OutlineRow?>(null) }
    var focusTarget by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) viewModel.flushNow()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.consumeMessage()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("大纲") },
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.flushNow()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        viewModel.flushNow()
                        onOpenBoards()
                    }) {
                        Icon(Icons.Filled.AccountTree, contentDescription = "白板与关系图")
                    }
                    IconButton(onClick = { focusTarget = viewModel.addTopLevel() }) {
                        Icon(Icons.Filled.Add, contentDescription = "新建大纲节点")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 120.dp),
                ) {
                    items(rows, key = { it.node.id }) { row ->
                        OutlineNodeRow(
                            row = row,
                            focusTarget = focusTarget,
                            onFocusHandled = { focusTarget = null },
                            onTextChange = { viewModel.onTextChange(row.node.id, it) },
                            onToggle = { viewModel.toggleExpanded(row.node.id) },
                            onAction = { actionRow = row },
                            onEnter = { focusTarget = viewModel.addSibling(row.node.id) },
                        )
                    }
                }
            }
        }
    }

    actionRow?.let { row ->
        ModalBottomSheet(onDismissRequest = { actionRow = null }) {
            Column(modifier = Modifier.navigationBarsPadding()) {
                Text(
                    text = row.node.text.ifBlank { "空节点" },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                )
                HorizontalDivider()
                NodeActionItem("新建同级节点", Icons.Filled.Add) {
                    actionRow = null
                    focusTarget = viewModel.addSibling(row.node.id)
                }
                NodeActionItem("新建子级节点", Icons.Filled.AccountTree) {
                    actionRow = null
                    focusTarget = viewModel.addChild(row.node.id)
                }
                NodeActionItem("上移", Icons.Filled.ArrowUpward) {
                    actionRow = null
                    viewModel.moveUp(row.node.id)
                }
                NodeActionItem("下移", Icons.Filled.ArrowDownward) {
                    actionRow = null
                    viewModel.moveDown(row.node.id)
                }
                NodeActionItem("降一级", Icons.AutoMirrored.Filled.FormatIndentIncrease) {
                    actionRow = null
                    viewModel.indent(row.node.id)
                }
                NodeActionItem("升一级", Icons.AutoMirrored.Filled.FormatIndentDecrease) {
                    actionRow = null
                    viewModel.outdent(row.node.id)
                }
                NodeActionItem("标题级别：${headingLabel(row.node.headingLevel)}", Icons.Filled.FormatSize) {
                    actionRow = null
                    viewModel.cycleHeading(row.node.id)
                }
                NodeActionItem("备注", Icons.Filled.EditNote) {
                    actionRow = null
                    noteRow = row
                }
                NodeActionItem("删除节点", Icons.Filled.Delete, danger = true) {
                    actionRow = null
                    viewModel.deleteNode(row.node.id)
                }
            }
        }
    }

    noteRow?.let { row ->
        val noteState = rememberTextFieldState(row.node.note)
        AlertDialog(
            onDismissRequest = { noteRow = null },
            title = { Text("节点备注") },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 108.dp)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .padding(12.dp),
                ) {
                    BasicTextField(
                        state = noteState,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 4, maxHeightInLines = 10),
                        decorator = TextFieldDecorator { innerTextField ->
                            if (noteState.text.isEmpty()) {
                                Text(
                                    text = "备注只保存在大纲里，不写入正文",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            innerTextField()
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setNote(row.node.id, noteState.text.toString().trim())
                    noteRow = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { noteRow = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun NodeActionItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}

@Composable
private fun OutlineNodeRow(
    row: OutlineRow,
    focusTarget: String?,
    onFocusHandled: () -> Unit,
    onTextChange: (String) -> Unit,
    onToggle: () -> Unit,
    onAction: () -> Unit,
    onEnter: () -> Unit,
) {
    val node = row.node
    val fieldState = remember(node.id) { TextFieldState(node.text) }
    val focusRequester = remember(node.id) { FocusRequester() }
    var lastReported by remember(node.id) { mutableStateOf(node.text) }

    val fontSize = when (node.headingLevel) {
        1 -> 21f
        2 -> 19f
        3 -> 17f
        else -> 16f
    }
    val weight = when (node.headingLevel) {
        1 -> FontWeight.Bold
        2 -> FontWeight.SemiBold
        3 -> FontWeight.Medium
        else -> FontWeight.Normal
    }
    val textStyle = TextStyle(
        fontSize = fontSize.sp,
        lineHeight = (fontSize * 1.45f).sp,
        fontWeight = weight,
        color = MaterialTheme.colorScheme.onSurface,
    )

    LaunchedEffect(node.text) {
        if (node.text != lastReported) {
            fieldState.setTextAndPlaceCursorAtEnd(node.text)
            lastReported = node.text
        }
    }

    LaunchedEffect(fieldState) {
        snapshotFlow { fieldState.text.toString() }.collect { value ->
            lastReported = value
            if (value != node.text) onTextChange(value)
        }
    }

    LaunchedEffect(focusTarget) {
        if (focusTarget == node.id) {
            focusRequester.requestFocus()
            onFocusHandled()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (10 + row.depth * 18).dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (row.hasChildren) {
            IconButton(onClick = onToggle, modifier = Modifier.size(26.dp)) {
                Icon(
                    imageVector = if (node.expanded) Icons.Filled.ExpandMore else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = if (node.expanded) "折叠" else "展开",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Spacer(modifier = Modifier.size(26.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            BasicTextField(
                state = fieldState,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                textStyle = textStyle,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                onKeyboardAction = { onEnter() },
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = 20),
                decorator = TextFieldDecorator { innerTextField ->
                    if (fieldState.text.isEmpty()) {
                        Text(
                            text = "输入大纲内容",
                            style = textStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        )
                    }
                    innerTextField()
                },
            )
            if (node.note.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = node.note,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        IconButton(onClick = onAction, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Filled.DragHandle,
                contentDescription = "节点操作",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}