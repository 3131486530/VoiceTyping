package com.voicetyping.app.feature.writer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.voicetyping.app.data.ChapterMeta
import com.voicetyping.app.data.SettingsStore
import com.voicetyping.app.data.countWords
import kotlin.math.roundToInt
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.snapshotFlow
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.voicetyping.app.voice.SpeechStatus
import com.voicetyping.app.voice.rememberSpeechInput
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WriterScreen(
    bookId: String,
    onBack: () -> Unit,
    viewModel: WriterViewModel = viewModel(factory = WriterViewModel.factory(bookId)),
) {
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val currentChapterId by viewModel.currentChapterId.collectAsStateWithLifecycle()
    val text by viewModel.text.collectAsStateWithLifecycle()
    val saveState by viewModel.saveState.collectAsStateWithLifecycle()
    val bookTitle by viewModel.bookTitle.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val fontSizeSp by viewModel.fontSizeSp.collectAsStateWithLifecycle()
    val lineHeightScale by viewModel.lineHeightScale.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val fieldState = rememberTextFieldState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val speech = rememberSpeechInput { transcript ->
        val selection = fieldState.selection
        fieldState.edit { replace(selection.start, selection.end, transcript) }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            speech.start()
        } else {
            scope.launch { snackbarHostState.showSnackbar("需要麦克风权限才能语音输入") }
        }
    }
    LaunchedEffect(speech.errorMessage) {
        val error = speech.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(error)
        speech.clearError()
    }
    var showChapters by remember { mutableStateOf(false) }
    var showTypography by remember { mutableStateOf(false) }
    var renamingChapter by remember { mutableStateOf<ChapterMeta?>(null) }
    var renameTitle by remember { mutableStateOf("") }
    var deletingChapter by remember { mutableStateOf<ChapterMeta?>(null) }

    val currentChapter = chapters.firstOrNull { it.id == currentChapterId }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.flushNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(message) {
        val value = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(value)
        viewModel.consumeMessage()
    }

    BackHandler {
        viewModel.flushNow()
        onBack()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (!loading && currentChapter != null) {
                val listening = speech.status == SpeechStatus.LISTENING
                FloatingActionButton(
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO,
                        ) == PackageManager.PERMISSION_GRANTED
                        when {
                            listening -> speech.stop()
                            granted -> speech.start()
                            else -> permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    containerColor = if (listening) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = if (listening) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                ) {
                    Icon(
                        imageVector = if (listening) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = if (listening) "停止语音输入" else "语音输入",
                    )
                }
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = currentChapter?.title ?: bookTitle.ifBlank { "作品" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${saveLabel(saveState)} · ${countWords(text)} 字",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.flushNow()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回书架")
                    }
                },
                actions = {
                    IconButton(onClick = { showTypography = true }) {
                        Icon(Icons.Outlined.FormatSize, contentDescription = "排版设置")
                    }
                    IconButton(onClick = { showChapters = true }) {
                        Icon(Icons.AutoMirrored.Filled.List, contentDescription = "章节列表")
                    }
                },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
            when {
                loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

                currentChapter == null -> Column(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("这部作品还没有章节", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "新建第一章，开始写作。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = {
                        viewModel.createChapter { chapterId -> viewModel.openChapter(chapterId) }
                    }) {
                        Text("新建第一章")
                    }
                }

                else -> ChapterEditor(
                    fieldState = fieldState,
                    text = text,
                    onTextChange = viewModel::onTextChange,
                    placeholder = "在这里开始写《${currentChapter.title}》…",
                    fontSizeSp = fontSizeSp,
                    lineHeightScale = lineHeightScale,
                )
            }

            if (speech.status == SpeechStatus.LISTENING) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text(
                        text = speech.partialText.ifBlank { "正在聆听…再次点击按钮可停止" },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    if (showChapters) {
        ModalBottomSheet(onDismissRequest = { showChapters = false }) {
            Column(modifier = Modifier.navigationBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "共 ${chapters.size} 章",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        viewModel.createChapter { chapterId -> viewModel.openChapter(chapterId) }
                    }) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Text("新建章节")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                LazyColumn(modifier = Modifier.heightIn(max = 440.dp)) {
                    items(chapters, key = { it.id }) { chapter ->
                        val index = chapters.indexOfFirst { it.id == chapter.id }
                        ChapterRow(
                            chapter = chapter,
                            isCurrent = chapter.id == currentChapterId,
                            canMoveUp = index > 0,
                            canMoveDown = index in 0 until chapters.lastIndex,
                            onOpen = {
                                viewModel.openChapter(chapter.id)
                                showChapters = false
                            },
                            onMoveUp = { viewModel.moveChapter(chapter.id, -1) },
                            onMoveDown = { viewModel.moveChapter(chapter.id, 1) },
                            onRename = {
                                renameTitle = chapter.title
                                renamingChapter = chapter
                            },
                            onTrash = { deletingChapter = chapter },
                        )
                    }
                }
            }
        }
    }

    if (showTypography) {
        TypographySheet(
            fontSizeSp = fontSizeSp,
            lineHeightScale = lineHeightScale,
            onFontSizeChange = viewModel::setFontSize,
            onLineHeightChange = viewModel::setLineHeight,
            onDismiss = { showTypography = false },
        )
    }

    renamingChapter?.let { chapter ->
        AlertDialog(
            onDismissRequest = { renamingChapter = null },
            title = { Text("重命名章节") },
            text = {
                OutlinedTextField(
                    value = renameTitle,
                    onValueChange = { renameTitle = it },
                    singleLine = true,
                    label = { Text("章节名") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    renamingChapter = null
                    viewModel.renameChapter(chapter.id, renameTitle)
                }) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { renamingChapter = null }) { Text("取消") }
            },
        )
    }

    deletingChapter?.let { chapter ->
        AlertDialog(
            onDismissRequest = { deletingChapter = null },
            title = { Text("移入回收站") },
            text = { Text("《${chapter.title}》将移入回收站，可在回收站中恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    deletingChapter = null
                    viewModel.trashChapter(chapter.id)
                }) {
                    Text("移入回收站", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingChapter = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun ChapterRow(
    chapter: ChapterMeta,
    isCurrent: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onOpen: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRename: () -> Unit,
    onTrash: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 20.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = chapter.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "${chapter.wordCount} 字",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "章节操作")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("上移") },
                    enabled = canMoveUp,
                    leadingIcon = { Icon(Icons.Filled.ArrowUpward, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onMoveUp()
                    },
                )
                DropdownMenuItem(
                    text = { Text("下移") },
                    enabled = canMoveDown,
                    leadingIcon = { Icon(Icons.Filled.ArrowDownward, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onMoveDown()
                    },
                )
                DropdownMenuItem(
                    text = { Text("重命名") },
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onRename()
                    },
                )
                DropdownMenuItem(
                    text = { Text("移入回收站") },
                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onTrash()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TypographySheet(
    fontSizeSp: Float,
    lineHeightScale: Float,
    onFontSizeChange: (Float) -> Unit,
    onLineHeightChange: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text("排版设置", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("字号", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("${fontSizeSp.roundToInt()} sp", style = MaterialTheme.typography.labelLarge)
            }
            val fontSizeSliderState = rememberSliderState(
                value = fontSizeSp,
                steps = 11,
                trackRange = SettingsStore.MIN_FONT_SIZE..SettingsStore.MAX_FONT_SIZE,
            )
            LaunchedEffect(fontSizeSp) {
                if (fontSizeSliderState.value != fontSizeSp) {
                    fontSizeSliderState.value = fontSizeSp
                }
            }
            Slider(
                state = fontSizeSliderState,
                onValueChange = onFontSizeChange,
            )

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("行距", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(String.format("%.1f 倍", lineHeightScale), style = MaterialTheme.typography.labelLarge)
            }
            val lineHeightSliderState = rememberSliderState(
                value = lineHeightScale,
                steps = 9,
                trackRange = SettingsStore.MIN_LINE_HEIGHT..SettingsStore.MAX_LINE_HEIGHT,
            )
            LaunchedEffect(lineHeightScale) {
                if (lineHeightSliderState.value != lineHeightScale) {
                    lineHeightSliderState.value = lineHeightScale
                }
            }
            Slider(
                state = lineHeightSliderState,
                onValueChange = onLineHeightChange,
            )

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            Spacer(Modifier.height(12.dp))

            Text(
                text = "夜色很轻，键盘声落在纸上。写作时看到的段落间距，就是这里的样子。",
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp * lineHeightScale).sp,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(Modifier.height(16.dp))
            Row {
                TextButton(onClick = {
                    onFontSizeChange(SettingsStore.DEFAULT_FONT_SIZE)
                    onLineHeightChange(SettingsStore.DEFAULT_LINE_HEIGHT)
                }) { Text("恢复默认") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("完成") }
            }
        }
    }
}

@Composable
private fun ChapterEditor(
    fieldState: TextFieldState,
    text: String,
    onTextChange: (String) -> Unit,
    placeholder: String,
    fontSizeSp: Float,
    lineHeightScale: Float,
) {
    val scrollState = rememberScrollState()
    var lastReported by remember { mutableStateOf(text) }

    LaunchedEffect(text) {
        if (fieldState.text.toString() != text) {
            lastReported = text
            fieldState.setTextAndPlaceCursorAtEnd(text)
        }
    }
    LaunchedEffect(fieldState) {
        snapshotFlow { fieldState.text.toString() }.collect { value ->
            if (value != lastReported) {
                lastReported = value
                onTextChange(value)
            }
        }
    }

    BasicTextField(
        state = fieldState,
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 88.dp),
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * lineHeightScale).sp,
        ),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        scrollState = scrollState,
        decorator = TextFieldDecorator { innerTextField ->
            if (fieldState.text.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp * lineHeightScale).sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            innerTextField()
        },
    )
}

private fun saveLabel(state: SaveState): String = when (state) {
    SaveState.SAVED -> "已保存"
    SaveState.EDITING -> "编辑中"
    SaveState.SAVING -> "保存中"
    SaveState.FAILED -> "保存失败"
}
