package com.voicetyping.app.feature.bookshelf

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.voicetyping.app.data.BookGroup
import com.voicetyping.app.data.BookMeta
import com.voicetyping.app.ui.formatUpdatedAt
import com.voicetyping.app.ui.formatWordCount

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BookshelfScreen(
    onOpenBook: (String) -> Unit,
    onOpenTools: () -> Unit,
    onOpenAbout: () -> Unit,
    viewModel: BookshelfViewModel = viewModel(),
) {
    val books by viewModel.books.collectAsStateWithLifecycle()
    val visibleBooks by viewModel.visibleBooks.collectAsStateWithLifecycle()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val selectedGroup by viewModel.selectedGroup.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val updateAvailable by viewModel.updateAvailable.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    var creating by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    var menuBookId by remember { mutableStateOf<String?>(null) }
    var renamingBook by remember { mutableStateOf<BookMeta?>(null) }
    var renameTitle by remember { mutableStateOf("") }
    var deletingBook by remember { mutableStateOf<BookMeta?>(null) }
    // 选图期间记住封面要写给哪本书：系统选择器返回时没有书籍上下文。
    var pendingCoverBookId by remember { mutableStateOf<String?>(null) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val targetBookId = pendingCoverBookId
        pendingCoverBookId = null
        if (uri != null && targetBookId != null) {
            viewModel.saveCover(targetBookId, uri)
        }
    }
    var movingBook by remember { mutableStateOf<BookMeta?>(null) }
    var managingGroups by remember { mutableStateOf(false) }
    var deletingGroup by remember { mutableStateOf<BookGroup?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }
    var batchMoving by remember { mutableStateOf(false) }
    var batchTrashPending by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refresh()
        viewModel.checkUpdateSilently()
    }

    LaunchedEffect(visibleBooks, selectionMode) {
        if (!selectionMode) {
            selectedIds.clear()
        } else {
            selectedIds.retainAll(visibleBooks.map { it.id }.toSet())
        }
    }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.consumeMessage()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = { Text("已选 ${selectedIds.size} 部") },
                    navigationIcon = {
                        IconButton(onClick = { selectionMode = false }) {
                            Icon(Icons.Filled.Close, contentDescription = "退出多选")
                        }
                    },
                    actions = {
                        val allSelected = visibleBooks.isNotEmpty() &&
                            selectedIds.size == visibleBooks.size
                        IconButton(onClick = {
                            if (allSelected) {
                                selectedIds.clear()
                            } else {
                                selectedIds.clear()
                                selectedIds.addAll(visibleBooks.map { it.id })
                            }
                        }) {
                            Icon(
                                imageVector = Icons.Outlined.SelectAll,
                                contentDescription = if (allSelected) "取消全选" else "全选",
                            )
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text("书架") },
                    actions = {
                        if (books.isNotEmpty()) {
                            Text(
                                text = "${books.size} 部作品 · ${formatWordCount(books.sumOf { it.wordCount })}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                        IconButton(onClick = onOpenTools) {
                            Icon(Icons.Outlined.Widgets, contentDescription = "工具")
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            if (!selectionMode) {
                ExtendedFloatingActionButton(
                    onClick = {
                        newTitle = ""
                        creating = true
                    },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("新建作品") },
                )
            }
        },
        bottomBar = {
            if (selectionMode) {
                Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { batchMoving = true },
                            modifier = Modifier.weight(1f),
                            enabled = selectedIds.isNotEmpty(),
                        ) { Text("移动到分组") }
                        Button(
                            onClick = { batchTrashPending = true },
                            modifier = Modifier.weight(1f),
                            enabled = selectedIds.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        ) { Text("移入回收站") }
                    }
                }
            }
        },
    ) { padding ->
        when {
            loading && books.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }

            books.isEmpty() -> EmptyBookshelf(
                modifier = Modifier.fillMaxSize().padding(padding),
                onCreate = {
                    newTitle = ""
                    creating = true
                },
            )

            else -> Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                updateAvailable?.let { info ->
                    UpdateBanner(version = info.version, onClick = onOpenAbout)
                }
                if (!selectionMode) {
                    GroupBar(
                        groups = groups,
                        books = books,
                        selected = selectedGroup,
                        onSelect = viewModel::selectGroup,
                        onManage = { managingGroups = true },
                    )
                }
                if (visibleBooks.isEmpty()) {
                    GroupEmptyHint(groupName = groupNameOf(groups, selectedGroup))
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(visibleBooks, key = { it.id }) { book ->
                        val coverPath = remember(book.id, book.coverFile) {
                            viewModel.coverPath(book.id, book.coverFile)
                        }
                        Box {
                            BookCard(
                                book = book,
                                coverPath = coverPath,
                                selected = selectedIds.contains(book.id),
                                selectionMode = selectionMode,
                                onClick = {
                                    if (selectionMode) {
                                        if (selectedIds.contains(book.id)) {
                                            selectedIds.remove(book.id)
                                        } else {
                                            selectedIds.add(book.id)
                                        }
                                    } else {
                                        onOpenBook(book.id)
                                    }
                                },
                                onLongClick = {
                                    if (selectionMode) {
                                        if (selectedIds.contains(book.id)) {
                                            selectedIds.remove(book.id)
                                        } else {
                                            selectedIds.add(book.id)
                                        }
                                    } else {
                                        selectionMode = true
                                        selectedIds.clear()
                                        selectedIds.add(book.id)
                                    }
                                },
                                onMore = { menuBookId = book.id },
                            )
                            DropdownMenu(
                                expanded = menuBookId == book.id,
                                onDismissRequest = { menuBookId = null },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("重命名") },
                                    onClick = {
                                        menuBookId = null
                                        renameTitle = book.title
                                        renamingBook = book
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("移动到分组") },
                                    onClick = {
                                        menuBookId = null
                                        movingBook = book
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (book.coverFile == null) "设置封面" else "更换封面") },
                                    onClick = {
                                        menuBookId = null
                                        pendingCoverBookId = book.id
                                        // image/* 同时涵盖静态图与动图（GIF、动图 WebP）。
                                        coverPicker.launch(arrayOf("image/*"))
                                    },
                                )
                                if (book.coverFile != null) {
                                    DropdownMenuItem(
                                        text = { Text("移除封面") },
                                        onClick = {
                                            menuBookId = null
                                            viewModel.removeCover(book.id)
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("删除") },
                                    onClick = {
                                        menuBookId = null
                                        deletingBook = book
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        InputDialog(
            title = "新建作品",
            label = "作品名称",
            value = newTitle,
            placeholder = "未命名作品",
            onValueChange = { newTitle = it },
            onConfirm = {
                creating = false
                viewModel.createBook(newTitle) { bookId -> onOpenBook(bookId) }
            },
            onDismiss = { creating = false },
        )
    }

    renamingBook?.let { book ->
        InputDialog(
            title = "重命名作品",
            label = "作品名称",
            value = renameTitle,
            placeholder = book.title,
            onValueChange = { renameTitle = it },
            onConfirm = {
                renamingBook = null
                viewModel.renameBook(book.id, renameTitle)
            },
            onDismiss = { renamingBook = null },
        )
    }

    if (batchMoving) {
        BatchGroupPickerDialog(
            count = selectedIds.size,
            groups = groups,
            books = books,
            onPick = { groupId ->
                val ids = selectedIds.toList()
                batchMoving = false
                selectionMode = false
                viewModel.moveBooks(ids, groupId)
            },
            onDismiss = { batchMoving = false },
        )
    }

    if (batchTrashPending) {
        AlertDialog(
            onDismissRequest = { batchTrashPending = false },
            title = { Text("移入回收站") },
            text = {
                Text("选中的 ${selectedIds.size} 部作品及其章节将移入回收站，可随时恢复。")
            },
            confirmButton = {
                TextButton(onClick = {
                    val ids = selectedIds.toList()
                    batchTrashPending = false
                    selectionMode = false
                    viewModel.trashBooks(ids)
                }) {
                    Text("移入回收站", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { batchTrashPending = false }) { Text("取消") }
            },
        )
    }

    movingBook?.let { book ->
        GroupPickerDialog(
            book = book,
            groups = groups,
            books = books,
            onPick = { groupId ->
                movingBook = null
                viewModel.moveBook(book.id, groupId)
            },
            onDismiss = { movingBook = null },
        )
    }

    if (managingGroups) {
        GroupManageDialog(
            groups = groups,
            books = books,
            onClose = { managingGroups = false },
            onCreate = { name -> viewModel.createGroup(name) },
            onRename = { groupId, name -> viewModel.renameGroup(groupId, name) },
            onDelete = { group ->
                managingGroups = false
                deletingGroup = group
            },
        )
    }

    deletingGroup?.let { group ->
        AlertDialog(
            onDismissRequest = { deletingGroup = null },
            title = { Text("删除分组") },
            text = {
                val count = books.count { it.groupId == group.id }
                Text(
                    "分组「${group.name}」会被删除，组内 $count 部作品会移回未分组，作品本身不删除。",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deletingGroup = null
                    viewModel.removeGroup(group)
                }) {
                    Text("删除分组", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingGroup = null }) { Text("取消") }
            },
        )
    }

    deletingBook?.let { book ->
        AlertDialog(
            onDismissRequest = { deletingBook = null },
            title = { Text("移入回收站") },
            text = { Text("《${book.title}》及其 ${book.chapterCount} 个章节将移入回收站，可随时恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    deletingBook = null
                    viewModel.trashBook(book.id)
                }) {
                    Text("移入回收站", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingBook = null }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookCard(
    book: BookMeta,
    coverPath: String?,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMore: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(10.dp),
        ) {
            // 封面按 3:4 的框完整显示整张图片，不裁切；原图比例不同时四周留白。
            // 书名固定排在图片下方，不做左图右文。
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f)) {
                BookCover(
                    path = coverPath,
                    modifier = Modifier.fillMaxSize(),
                    corner = 12.dp,
                    fitWhole = true,
                )
                if (selectionMode) {
                    Icon(
                        imageVector = if (selected) {
                            Icons.Filled.CheckCircle
                        } else {
                            Icons.Outlined.RadioButtonUnchecked
                        },
                        contentDescription = null,
                        tint = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${book.chapterCount} 章 · ${formatWordCount(book.wordCount)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!selectionMode) {
                    IconButton(onClick = onMore, modifier = Modifier.size(24.dp)) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "更多操作",
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Text(
                text = formatUpdatedAt(book.updatedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyBookshelf(modifier: Modifier = Modifier, onCreate: () -> Unit) {
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.AutoStories,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(12.dp))
        Text("书架还空着", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "新建一部作品，开始写下第一章。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onCreate) { Text("新建作品") }
    }
}

@Composable
private fun UpdateBanner(version: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "发现新版本 v$version，点此查看",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun InputDialog(
    title: String,
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text(label) },
                placeholder = { Text(placeholder) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
@Composable
private fun GroupBar(
    groups: List<BookGroup>,
    books: List<BookMeta>,
    selected: String?,
    onSelect: (String?) -> Unit,
    onManage: () -> Unit,
) {
    val ungroupedCount = books.count { it.groupId == null }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = selected == null,
            onClick = { onSelect(null) },
            label = { Text("全部 ${books.size}") },
        )
        if (groups.isNotEmpty() || ungroupedCount < books.size) {
            FilterChip(
                selected = selected == GROUP_UNGROUPED,
                onClick = { onSelect(GROUP_UNGROUPED) },
                label = { Text("未分组 $ungroupedCount") },
            )
        }
        groups.forEach { group ->
            val count = books.count { it.groupId == group.id }
            FilterChip(
                selected = selected == group.id,
                onClick = { onSelect(group.id) },
                label = { Text("${group.name} $count") },
            )
        }
        TextButton(onClick = onManage) { Text("管理") }
    }
}

private fun groupNameOf(groups: List<BookGroup>, selected: String?): String? = when (selected) {
    null -> null
    GROUP_UNGROUPED -> "未分组"
    else -> groups.firstOrNull { it.id == selected }?.name
}

@Composable
private fun GroupEmptyHint(groupName: String?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.FolderOpen,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (groupName == null) "这里还没有作品" else "「$groupName」还没有作品",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "长按作品卡片，可以把它移动到其他分组。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GroupPickerDialog(
    book: BookMeta,
    groups: List<BookGroup>,
    books: List<BookMeta>,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("移动《${book.title}》") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                GroupOptionRow(
                    label = "未分组",
                    detail = "${books.count { it.groupId == null }} 部作品",
                    selected = book.groupId == null,
                    onClick = { onPick(null) },
                )
                groups.forEach { group ->
                    val count = books.count { it.groupId == group.id }
                    GroupOptionRow(
                        label = group.name,
                        detail = "$count 部作品",
                        selected = book.groupId == group.id,
                        onClick = { onPick(group.id) },
                    )
                }
                if (groups.isEmpty()) {
                    Text(
                        text = "还没有分组，先在书架顶部的「管理」里新建一个。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun GroupOptionRow(
    label: String,
    detail: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "当前分组",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun GroupManageDialog(
    groups: List<BookGroup>,
    books: List<BookMeta>,
    onClose: () -> Unit,
    onCreate: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (BookGroup) -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    val inputMode = creating || editingId != null

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (inputMode) "分组名称" else "分组管理") },
        text = {
            if (inputMode) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("分组名称") },
                    placeholder = { Text("如：短篇 / 长篇连载") },
                    singleLine = true,
                )
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (groups.isEmpty()) {
                        Text(
                            text = "还没有分组。建一个，把作品分开摆放。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    groups.forEach { group ->
                        val count = books.count { it.groupId == group.id }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(group.name, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = "$count 部作品",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = {
                                editingId = group.id
                                draft = group.name
                            }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "重命名分组")
                            }
                            IconButton(onClick = { onDelete(group) }) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "删除分组",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (inputMode) {
                TextButton(onClick = {
                    val target = editingId
                    val name = draft
                    creating = false
                    editingId = null
                    draft = ""
                    if (target != null) onRename(target, name) else onCreate(name)
                }) { Text("保存") }
            } else {
                TextButton(onClick = {
                    creating = true
                    draft = ""
                }) { Text("新建分组") }
            }
        },
        dismissButton = {
            if (inputMode) {
                TextButton(onClick = {
                    creating = false
                    editingId = null
                    draft = ""
                }) { Text("取消") }
            } else {
                TextButton(onClick = onClose) { Text("关闭") }
            }
        },
    )
}

@Composable
private fun BatchGroupPickerDialog(
    count: Int,
    groups: List<BookGroup>,
    books: List<BookMeta>,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("移动 $count 部作品到") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                val free = books.count { it.groupId == null }
                GroupOptionRow(
                    label = "未分组",
                    detail = "$free 部作品",
                    selected = false,
                    onClick = { onPick(null) },
                )
                groups.forEach { group ->
                    val owned = books.count { it.groupId == group.id }
                    GroupOptionRow(
                        label = group.name,
                        detail = "$owned 部作品",
                        selected = false,
                        onClick = { onPick(group.id) },
                    )
                }
                if (groups.isEmpty()) {
                    Text(
                        text = "还没有分组，先在书架顶部的「管理」里新建一个。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
