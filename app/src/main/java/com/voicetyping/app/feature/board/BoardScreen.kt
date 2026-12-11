package com.voicetyping.app.feature.board

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.voicetyping.app.data.BoardDocument
import com.voicetyping.app.data.BoardEdge
import com.voicetyping.app.data.BoardNode
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private const val MIN_SCALE = 0.35f
private const val MAX_SCALE = 2.5f
private const val GRID_STEP = 80f
private const val FIT_MARGIN = 64f

/**
 * 白板画布页。
 *
 * 单指拖动节点，空白处拖动平移，双指缩放；点击空白取消选中，长按节点弹出操作。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardScreen(
    bookId: String,
    docId: String,
    onBack: () -> Unit,
    viewModel: BoardViewModel = viewModel(factory = BoardViewModel.factory(bookId, docId)),
) {
    val doc by viewModel.doc.collectAsStateWithLifecycle()
    val selectedId by viewModel.selectedId.collectAsStateWithLifecycle()
    val linkFrom by viewModel.linkFrom.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val settings = viewModel.settings

    val fontSizeSp = settings.fontSizeSp
    val showGrid = settings.showGrid
    val showEdgeLabel = settings.showEdgeLabel
    val showArrow = settings.showArrow

    var scale by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var fitted by remember { mutableStateOf(false) }

    var showMenu by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var renameInput by remember { mutableStateOf("") }
    var menuTarget by remember { mutableStateOf<BoardNode?>(null) }
    var editTextTarget by remember { mutableStateOf<BoardNode?>(null) }
    var editTextInput by remember { mutableStateOf("") }
    var detailTarget by remember { mutableStateOf<BoardNode?>(null) }
    var detailInput by remember { mutableStateOf("") }
    var edgeLabelTarget by remember { mutableStateOf<BoardEdge?>(null) }
    var edgeLabelInput by remember { mutableStateOf("") }

    val snackbarHostState = remember { SnackbarHostState() }
    val density = LocalDensity.current

    fun fitTo(active: BoardDocument) {
        if (active.nodes.isEmpty() || viewport.width == 0 || viewport.height == 0) return
        val minX = active.nodes.minOf { it.x }
        val minY = active.nodes.minOf { it.y }
        val maxX = active.nodes.maxOf { it.x + it.width }
        val maxY = active.nodes.maxOf { it.y + it.height }
        val contentWidth = (maxX - minX).coerceAtLeast(1f)
        val contentHeight = (maxY - minY).coerceAtLeast(1f)
        val ratio = min(
            (viewport.width - FIT_MARGIN * 2f).coerceAtLeast(120f) / contentWidth,
            (viewport.height - FIT_MARGIN * 2f).coerceAtLeast(120f) / contentHeight,
        ).coerceIn(MIN_SCALE, 1.2f)
        val centerX = (minX + maxX) / 2f
        val centerY = (minY + maxY) / 2f
        scale = ratio
        pan = Offset(
            viewport.width / 2f - centerX * ratio,
            viewport.height / 2f - centerY * ratio,
        )
    }

    LaunchedEffect(doc?.id, viewport) {
        val active = doc ?: return@LaunchedEffect
        if (fitted || viewport.width == 0) return@LaunchedEffect
        fitTo(active)
        fitted = true
    }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.consumeMessage()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column(
                        modifier = Modifier.pointerInput(doc?.title) {
                            detectTapGestures {
                                renameInput = doc?.title.orEmpty()
                                showRename = true
                            }
                        },
                    ) {
                        Text(
                            text = doc?.title.orEmpty().ifBlank { "白板" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "拖动节点 · 双指缩放 · 长按更多",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.persistNow()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        val cx = (viewport.width / 2f - pan.x) / scale
                        val cy = (viewport.height / 2f - pan.y) / scale
                        viewModel.addNode(cx - 75f, cy - 18f)
                    }) {
                        Icon(Icons.Filled.Add, contentDescription = "新建节点")
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("适配屏幕") },
                                onClick = {
                                    showMenu = false
                                    doc?.let { fitTo(it) }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("自动排列") },
                                onClick = {
                                    showMenu = false
                                    viewModel.autoArrange()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("按大纲重新生成") },
                                onClick = {
                                    showMenu = false
                                    viewModel.rebuildFromOutline()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("重命名白板") },
                                onClick = {
                                    showMenu = false
                                    renameInput = doc?.title.orEmpty()
                                    showRename = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("白板设置") },
                                onClick = {
                                    showMenu = false
                                    showSettings = true
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.surface)
                .onSizeChanged { viewport = it },
        ) {
            val active = doc
            if (loading || active == null) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                val edgeColor = MaterialTheme.colorScheme.outline

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(doc?.id) {
                            detectTapGestures(onTap = { viewModel.select(null) })
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, panChange, zoomChange, _ ->
                                val next = (scale * zoomChange).coerceIn(MIN_SCALE, MAX_SCALE)
                                val factor = next / scale
                                val focus = Offset(viewport.width / 2f, viewport.height / 2f)
                                pan = focus - (focus - pan) * factor + panChange
                                scale = next
                            }
                        },
                ) {
                    if (showGrid) {
                        val step = GRID_STEP * scale
                        if (step >= 12f) {
                            val dotRadius = 1.2.dp.toPx()
                            var x = pan.x % step
                            while (x < size.width) {
                                var y = pan.y % step
                                while (y < size.height) {
                                    drawCircle(color = gridColor, radius = dotRadius, center = Offset(x, y))
                                    y += step
                                }
                                x += step
                            }
                        }
                    }

                    val byId = active.nodes.associateBy { it.id }
                    active.edges.forEach { edge ->
                        val from = byId[edge.fromId]
                        val to = byId[edge.toId]
                        if (from != null && to != null) {
                            val fromCenter = Offset(
                                from.x * scale + pan.x + from.width * scale / 2f,
                                from.y * scale + pan.y + from.height * scale / 2f,
                            )
                            val toCenter = Offset(
                                to.x * scale + pan.x + to.width * scale / 2f,
                                to.y * scale + pan.y + to.height * scale / 2f,
                            )
                            val dirX = toCenter.x - fromCenter.x
                            val dirY = toCenter.y - fromCenter.y
                            val length = kotlin.math.sqrt(dirX * dirX + dirY * dirY)
                            if (length > 0.5f) {
                                val ux = dirX / length
                                val uy = dirY / length
                                val start = boundaryPoint(from, ux, uy, scale, pan)
                                val end = boundaryPoint(to, -ux, -uy, scale, pan)
                                drawLine(
                                    color = edgeColor,
                                    start = start,
                                    end = end,
                                    strokeWidth = 1.6.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                                if (showArrow) {
                                    val arrow = 12f * scale
                                    val spread = 0.42f
                                    val backX = end.x - ux * arrow
                                    val backY = end.y - uy * arrow
                                    val perpX = -uy * arrow * spread
                                    val perpY = ux * arrow * spread
                                    drawLine(
                                        color = edgeColor,
                                        start = end,
                                        end = Offset(backX + perpX, backY + perpY),
                                        strokeWidth = 1.6.dp.toPx(),
                                        cap = StrokeCap.Round,
                                    )
                                    drawLine(
                                        color = edgeColor,
                                        start = end,
                                        end = Offset(backX - perpX, backY - perpY),
                                        strokeWidth = 1.6.dp.toPx(),
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }
                        }
                    }
                }

                // 连线说明
                if (showEdgeLabel) {
                    val byId = active.nodes.associateBy { it.id }
                    active.edges.forEach { edge ->
                        if (edge.label.isNotBlank()) {
                            val from = byId[edge.fromId]
                            val to = byId[edge.toId]
                            if (from != null && to != null) {
                                val midX = (from.x + from.width / 2f + to.x + to.width / 2f) / 2f * scale + pan.x
                                val midY = (from.y + from.height / 2f + to.y + to.height / 2f) / 2f * scale + pan.y
                                Box(
                                    modifier = Modifier
                                        .offsetPx(midX - 18f, midY - 9f, density)
                                        .background(
                                            MaterialTheme.colorScheme.surfaceVariant,
                                            RoundedCornerShape(4.dp),
                                        )
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = edge.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                // 节点
                active.nodes.forEach { node ->
                    BoardNodeCard(
                        node = node,
                        scale = scale,
                        fontSizeSp = fontSizeSp,
                        selected = node.id == selectedId,
                        linkSource = node.id == linkFrom,
                        onClick = {
                            if (linkFrom != null) {
                                viewModel.completeLink(node.id)
                            } else {
                                viewModel.select(node.id)
                            }
                        },
                        onLongClick = {
                            viewModel.select(node.id)
                            menuTarget = node
                        },
                        onDrag = { dx, dy -> viewModel.moveNode(node.id, dx, dy) },
                        modifier = Modifier.offsetPx(
                            node.x * scale + pan.x,
                            node.y * scale + pan.y,
                            density,
                        ),
                    )
                }

                if (linkFrom != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(12.dp)
                            .background(
                                MaterialTheme.colorScheme.tertiaryContainer,
                                RoundedCornerShape(10.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "连线模式：点击目标节点完成连线",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { viewModel.cancelLink() }) { Text("取消") }
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(12.dp)
                        .background(
                            MaterialTheme.colorScheme.surfaceContainerHigh,
                            RoundedCornerShape(16.dp),
                        )
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BarAction(Icons.Outlined.CenterFocusStrong, "适配") { doc?.let { fitTo(it) } }
                    BarAction(Icons.Outlined.AccountTree, "排列") { viewModel.autoArrange() }
                    BarAction(Icons.Outlined.Link, "连线") { viewModel.startLink() }
                    BarAction(Icons.Outlined.CropFree, "区域") {
                        val id = selectedId
                        if (id == null) viewModel.notify("先选中一个节点") else viewModel.toggleArea(id)
                    }
                    BarAction(Icons.Outlined.Info, "详情") {
                        val node = selectedId?.let { active.node(it) }
                        if (node == null) {
                            viewModel.notify("先选中一个节点")
                        } else {
                            detailTarget = node
                            detailInput = node.detail
                        }
                    }
                    BarAction(Icons.Outlined.Delete, "删线") { viewModel.deleteEdgesOf(selectedId.orEmpty()) }
                    BarAction(Icons.Outlined.Settings, "设置") { showSettings = true }
                }
            }
        }
    }

    if (menuTarget != null) {
        val node = menuTarget!!
        AlertDialog(
            onDismissRequest = { menuTarget = null },
            title = { Text(node.text.ifBlank { "未命名节点" }) },
            text = {
                Column {
                    TextButton(onClick = {
                        editTextTarget = node
                        editTextInput = node.text
                        menuTarget = null
                    }) { Text("编辑文本") }
                    TextButton(onClick = {
                        detailTarget = node
                        detailInput = node.detail
                        menuTarget = null
                    }) { Text("节点详情") }
                    TextButton(onClick = {
                        menuTarget = null
                        viewModel.select(node.id)
                        viewModel.startLink()
                    }) { Text("从该节点连线") }
                    TextButton(onClick = {
                        menuTarget = null
                        viewModel.toggleArea(node.id)
                    }) { Text(if (node.area) "取消区域框" else "设为区域框") }
                    TextButton(onClick = {
                        val edge = activeEdge(doc, node.id)
                        if (edge == null) {
                            viewModel.notify("该节点还没有连线")
                        } else {
                            edgeLabelTarget = edge
                            edgeLabelInput = edge.label
                        }
                        menuTarget = null
                    }) { Text("编辑连线说明") }
                    TextButton(onClick = {
                        menuTarget = null
                        viewModel.deleteEdgesOf(node.id)
                    }) { Text("删除相关连线") }
                    TextButton(onClick = {
                        menuTarget = null
                        viewModel.select(node.id)
                        viewModel.deleteSelected()
                    }) { Text("删除节点") }
                }
            },
            confirmButton = {
                TextButton(onClick = { menuTarget = null }) { Text("关闭") }
            },
        )
    }

    if (showRename) {
        AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("重命名白板") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    label = { Text("名称") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.rename(renameInput)
                    showRename = false
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) { Text("取消") }
            },
        )
    }

    if (editTextTarget != null) {
        val target = editTextTarget!!
        AlertDialog(
            onDismissRequest = { editTextTarget = null },
            title = { Text("节点文本") },
            text = {
                OutlinedTextField(
                    value = editTextInput,
                    onValueChange = { editTextInput = it },
                    label = { Text("内容") },
                    minLines = 3,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateText(target.id, editTextInput)
                    editTextTarget = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editTextTarget = null }) { Text("取消") }
            },
        )
    }

    if (detailTarget != null) {
        val target = detailTarget!!
        AlertDialog(
            onDismissRequest = { detailTarget = null },
            title = { Text("节点详情") },
            text = {
                OutlinedTextField(
                    value = detailInput,
                    onValueChange = { detailInput = it },
                    label = { Text("补充说明") },
                    minLines = 4,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateDetail(target.id, detailInput)
                    detailTarget = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { detailTarget = null }) { Text("取消") }
            },
        )
    }

    if (edgeLabelTarget != null) {
        val target = edgeLabelTarget!!
        AlertDialog(
            onDismissRequest = { edgeLabelTarget = null },
            title = { Text("连线说明") },
            text = {
                OutlinedTextField(
                    value = edgeLabelInput,
                    onValueChange = { edgeLabelInput = it },
                    singleLine = true,
                    label = { Text("例如：师徒 / 敌对") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateEdgeLabel(target.id, edgeLabelInput)
                    edgeLabelTarget = null
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { edgeLabelTarget = null }) { Text("取消") }
            },
        )
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("白板设置") },
            text = {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(text = "节点字号", style = MaterialTheme.typography.bodyMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                settings.updateFontSize(settings.fontSizeSp - 1f)
                            }) {
                                Icon(Icons.Filled.Remove, contentDescription = "减小字号")
                            }
                            Text(
                                text = fontSizeSp.roundToInt().toString(),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            IconButton(onClick = {
                                settings.updateFontSize(settings.fontSizeSp + 1f)
                            }) {
                                Icon(Icons.Filled.Add, contentDescription = "增大字号")
                            }
                        }
                    }
                    SettingRow("显示网格点", settings.showGrid) { settings.updateShowGrid(it) }
                    SettingRow("显示连线说明", settings.showEdgeLabel) { settings.updateShowEdgeLabel(it) }
                    SettingRow("显示箭头", settings.showArrow) { settings.updateShowArrow(it) }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) { Text("关闭") }
            },
        )
    }
}

@Composable
private fun SettingRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BoardNodeCard(
    node: BoardNode,
    scale: Float,
    fontSizeSp: Float,
    selected: Boolean,
    linkSource: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDrag: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    val widthDp = (node.width * scale / density).dp
    val heightDp = (node.height.coerceAtLeast(36f) * scale / density).dp
    val shape = RoundedCornerShape(if (node.area) 16.dp else 10.dp)
    val container = when {
        selected -> MaterialTheme.colorScheme.primaryContainer
        node.area -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val borderColor = when {
        selected -> MaterialTheme.colorScheme.primary
        linkSource -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = modifier
            .size(widthDp, heightDp)
            .background(container, shape)
            .border(width = if (selected || linkSource) 2.dp else 1.dp, color = borderColor, shape = shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .pointerInput(node.id, scale) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x / scale, dragAmount.y / scale)
                }
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text = node.text.ifBlank { "未命名节点" },
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = (fontSizeSp * scale).coerceAtLeast(7f).sp,
            ),
            color = contentColor,
            maxLines = 12,
            overflow = TextOverflow.Clip,
        )
    }
}

@Composable
private fun BarAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 逻辑坐标 -> 屏幕偏移（不影响测量，允许负值） */
private fun Modifier.offsetPx(x: Float, y: Float, density: androidx.compose.ui.unit.Density): Modifier =
    this.offset(x = with(density) { x.toDp() }, y = with(density) { y.toDp() })

/** 节点矩形边界上朝 (ux, uy) 方向的交点 */
private fun boundaryPoint(
    node: BoardNode,
    ux: Float,
    uy: Float,
    scale: Float,
    pan: Offset,
): Offset {
    val centerX = node.x * scale + pan.x + node.width * scale / 2f
    val centerY = node.y * scale + pan.y + node.height * scale / 2f
    val halfWidth = node.width * scale / 2f
    val halfHeight = node.height * scale / 2f
    if (ux == 0f && uy == 0f) return Offset(centerX, centerY)
    val tx = if (ux != 0f) halfWidth / abs(ux) else Float.MAX_VALUE
    val ty = if (uy != 0f) halfHeight / abs(uy) else Float.MAX_VALUE
    val t = min(tx, ty)
    return Offset(centerX + ux * t, centerY + uy * t)
}

/** 找到节点的第一条连线 */
private fun activeEdge(active: BoardDocument?, nodeId: String): BoardEdge? =
    active?.edgesOf(nodeId)?.firstOrNull()
