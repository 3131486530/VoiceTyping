package com.voicetyping.app.feature.writer

import android.content.Context
import android.graphics.RectF
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.toArgb
import com.voicetyping.app.feature.richtext.NativeSelectionFormatPopup
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.voicetyping.app.data.ChapterMeta
import com.voicetyping.app.data.SensitiveWordStore
import com.voicetyping.app.data.SettingsStore
import com.voicetyping.app.data.countWords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest
import com.voicetyping.app.data.RichBody
import com.voicetyping.app.feature.richtext.AutoStyleConfig
import com.voicetyping.app.feature.richtext.TextTint
import com.voicetyping.app.feature.richtext.autoOutputTransformation
import com.voicetyping.app.feature.richtext.leadOffsetsOf
import com.voicetyping.app.feature.richtext.FIRST_LINE_INDENT
import com.voicetyping.app.feature.richtext.collectRichBody
import com.voicetyping.app.feature.richtext.applyFirstLineIndentAfterEnter
import com.voicetyping.app.feature.richtext.normalizeFirstLineIndent
import com.voicetyping.app.feature.richtext.restoreRichBody
import com.voicetyping.app.feature.richtext.ensureParagraphIndent
import com.voicetyping.app.feature.richtext.paragraphIndentMissing
import com.voicetyping.app.feature.namegen.NameGenSheet
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextLayoutResult
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** 正文超过这个长度就不再跑高亮正则，避免超大章节拖慢输入。 */
private const val MAX_TINT_LENGTH = 200_000

/** 停止输入多久之后才把正文与样式上报给 ViewModel。 */
private const val REPORT_IDLE_MS = 150L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WriterScreen(
    bookId: String,
    onBack: () -> Unit,
    onOpenOutline: () -> Unit,
    onOpenBoards: () -> Unit,
    onOpenReader: (chapterId: String?) -> Unit,
    onOpenHelp: () -> Unit,
    /** 进入时要打开的章节，为空时沿用上次编辑的章节 */
    initialChapterId: String? = null,
    /** 进入后光标要落到的正文偏移，用于阅读页长按段落跳转过来 */
    initialCaret: Int? = null,
    viewModel: WriterViewModel = viewModel(
        factory = WriterViewModel.factory(bookId, initialChapterId),
    ),
) {
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val currentChapterId by viewModel.currentChapterId.collectAsStateWithLifecycle()
    val text by viewModel.text.collectAsStateWithLifecycle()
    val richBody by viewModel.richBody.collectAsStateWithLifecycle()
    val saveState by viewModel.saveState.collectAsStateWithLifecycle()
    val bookTitle by viewModel.bookTitle.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val fontSizeSp by viewModel.fontSizeSp.collectAsStateWithLifecycle()
    val lineHeightScale by viewModel.lineHeightScale.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showChapters by remember { mutableStateOf(false) }
    // 章节拖拽排序：被拖拽章节 id、相对起点的纵向位移、行高（用于换算跨越了几行）
    var draggingChapterId by remember { mutableStateOf<String?>(null) }
    var chapterDragOffset by remember { mutableFloatStateOf(0f) }
    var chapterRowHeight by remember { mutableFloatStateOf(0f) }
    var chapterDragTargetIndex by remember { mutableIntStateOf(-1) }
    var showLayoutFormat by remember { mutableStateOf(false) }
    var showParagraphFormat by remember { mutableStateOf(false) }
    var showFormatMenu by remember { mutableStateOf(false) }
    var localMessage by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val settings = remember { SettingsStore(context) }
    var layout by remember { mutableStateOf(LayoutOptions.load(settings)) }

    var showQuickSymbols by remember { mutableStateOf(false) }
    var showNameGen by remember { mutableStateOf(false) }
    var showSymbolEditor by remember { mutableStateOf(false) }

    var showHighlightSheet by remember { mutableStateOf(false) }
    var highlightConfig by remember { mutableStateOf(HighlightConfig.parse(settings.highlightConfigJson)) }
    var dialogueHighlight by remember { mutableStateOf(settings.dialogueHighlightEnabled) }
    var dialogueColorHex by remember { mutableStateOf(settings.dialogueHighlightColorHex) }

    var showAutoReplaceSheet by remember { mutableStateOf(false) }
    var autoReplaceEnabled by remember { mutableStateOf(settings.autoReplaceEnabled) }
    var autoReplaceRules by remember {
        mutableStateOf(TextReplacementRule.parseList(settings.autoReplaceRulesJson))
    }

    var quickSymbolsText by remember { mutableStateOf(settings.quickInputSymbolsText) }
    val quickSymbols = remember(quickSymbolsText) {
        PunctuationSymbols.parseSymbolList(quickSymbolsText)
    }
    var punctuationAutoComplete by remember { mutableStateOf(settings.punctuationAutoComplete) }

    var renamingChapter by remember { mutableStateOf<ChapterMeta?>(null) }
    var renameTitle by remember { mutableStateOf("") }
    var deletingChapter by remember { mutableStateOf<ChapterMeta?>(null) }

    // 正文内核换成原生 EditText：DynamicLayout 增量重排，长章节连续输入才跟得上手
    val editorHandle = remember { ChapterEditorHandle() }

    var showFind by remember { mutableStateOf(false) }
    var showReplace by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }
    var matchIndex by remember { mutableStateOf(0) }
    var showWordCount by remember { mutableStateOf(false) }
    var wordCorner by remember { mutableStateOf(0) }
    var speedBase by remember { mutableStateOf(0) }
    var speedStart by remember { mutableStateOf(System.currentTimeMillis()) }
    val sensitiveWordStore = remember { SensitiveWordStore(context) }
    var sensitiveWords by remember { mutableStateOf(sensitiveWordStore.words) }
    var sensitiveEnabled by remember { mutableStateOf(sensitiveWordStore.enabled) }
    var sensitiveColorHex by remember { mutableStateOf(sensitiveWordStore.colorHex) }
    var showSensitiveWords by remember { mutableStateOf(false) }
    var showSensitiveWordEditor by remember { mutableStateOf(false) }
    var sensitiveScanning by remember { mutableStateOf(false) }
    var sensitiveRescanTick by remember { mutableStateOf(0) }
    var sensitiveResults by remember { mutableStateOf(emptyList<SensitiveWordResult>()) }
    var chapterSensitiveHits by remember { mutableStateOf(0) }
    var caretTarget by remember { mutableStateOf(initialCaret) }

    // 章节正文可能十万字级：只在文本真正变化时做一次 toString，避免每次重组都整篇拷贝
    val editorText = editorHandle.text
    val highlightGroups = remember(highlightConfig, dialogueHighlight, dialogueColorHex) {
        buildList<HighlightGroup> {
            // 命中区间"先出现的分组优先"（重叠部分直接丢弃），自定义词库更具体，
            // 因此排在对话高亮之前，避免整段对话把用户自己标的关键词吃掉。
            if (highlightConfig.enabled) addAll(highlightConfig.groups)
            if (dialogueHighlight) add(HighlightConfig.dialogueGroup(dialogueColorHex))
        }
    }
    // 高亮以文字颜色呈现：区间按当前正文重算后交给渲染层，不写进 TextFieldState，
    // 因此删改文字不会残留错位的着色区间。
    // 整章一次算清，不再按视口开窗：窗口要等布局就绪，粘贴大段文本时算不准，
    // 还会和重新布局互相触发；成本靠段落级缓存 + 正则缓存压住。
    val editorTints: List<TextTint> = rememberEditorTints(
        text = editorText,
        groups = highlightGroups,
    )
    // 句首放大的偏移在这一层预算：正文变一次算一次，编辑器内部不再逐字扫全章。
    val editorLeadOffsets: List<Int> = remember(editorText, layout.sentenceLeadEnabled) {
        if (layout.sentenceLeadEnabled) leadOffsetsOf(editorText) else emptyList()
    }
    val matches = remember(editorText, findQuery, caseSensitive) {
        if (findQuery.isEmpty()) emptyList() else findMatches(editorText, findQuery, caseSensitive)
    }
    val safeMatchIndex = if (matches.isEmpty()) {
        0
    } else {
        ((matchIndex % matches.size) + matches.size) % matches.size
    }
    val noMatch = findQuery.isNotEmpty() && matches.isEmpty()
    val matchLabel = when {
        findQuery.isEmpty() -> ""
        matches.isEmpty() -> "无结果"
        else -> "${safeMatchIndex + 1}/${matches.size}"
    }

    fun selectMatch(index: Int) {
        if (matches.isEmpty()) return
        val safe = ((index % matches.size) + matches.size) % matches.size
        matchIndex = safe
        val range = matches[safe]
        editorHandle.setSelection(range.first, range.last + 1)
        editorHandle.scrollToOffset(range.first)
    }

    val currentChapter = chapters.firstOrNull { it.id == currentChapterId }

    // 字数只跟正文有关：缓存住，别让滚动、面板开合这类重组也把整章重数一遍
    val wordCountNow = remember(editorText) { countWords(editorText) }
    val bookWordCount = chapters.sumOf { it.wordCount } -
        (currentChapter?.wordCount ?: 0) + wordCountNow
    val wordsPerMinute = run {
        val elapsed = ((System.currentTimeMillis() - speedStart) / 1000).coerceAtLeast(0)
        if (elapsed < MIN_SPEED_WINDOW_SECONDS) {
            0
        } else {
            ((wordCountNow - speedBase).coerceAtLeast(0) * 60 / elapsed).toInt()
        }
    }

    // 面板打开、词库变更或手动重扫时，扫描全书章节
    LaunchedEffect(showSensitiveWords, sensitiveWords, sensitiveRescanTick) {
        if (!showSensitiveWords) return@LaunchedEffect
        sensitiveScanning = true
        sensitiveResults = viewModel.scanSensitiveWords(sensitiveWords)
        sensitiveScanning = false
    }

    // 启用后统计当前章节命中数，输入停顿后再算，避免逐键扫描
    LaunchedEffect(editorText, sensitiveWords, sensitiveEnabled) {
        if (!sensitiveEnabled || sensitiveWords.isEmpty() || editorText.isEmpty()) {
            chapterSensitiveHits = 0
            return@LaunchedEffect
        }
        delay(350L)
        // 十万字 × N 个词条的扫描不能放在主线程，否则停顿结束那一帧会明显掉帧
        chapterSensitiveHits = withContext(Dispatchers.Default) {
            countSensitiveWords(editorText, sensitiveWords)
        }
    }

    // 上报做了 150ms 空闲去抖，所以任何可能落盘或切章的动作都必须先把编辑器里的最新正文
    // 推上去，否则 ViewModel 手里还是上一次上报的旧文本，最后几个字会被写丢。
    val flushEditorAndSave: () -> Unit = {
        viewModel.onBodyChange(editorHandle.collectRichBody(fontSizeSp))
        viewModel.flushNow()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                flushEditorAndSave()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(currentChapterId, loading) {
        if (!loading) {
            speedBase = countWords(editorHandle.text)
            speedStart = System.currentTimeMillis()
        }
    }

    LaunchedEffect(message) {
        val value = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(value)
        viewModel.consumeMessage()
    }

    LaunchedEffect(localMessage) {
        val value = localMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(value)
        localMessage = null
    }

    fun applyParagraphFormat() {
        if (currentChapter == null) {
            localMessage = "当前标签页没有正文，无法整理"
            return
        }
        val current = editorHandle.text
        if (current.isEmpty()) {
            localMessage = "当前正文为空，无需整理"
            return
        }
        val output = ParagraphFormatter.format(
            text = current,
            options = ParagraphFormatOptions.fromSettings(settings),
            cursorOffset = editorHandle.selectionEnd,
        )
        if (output.text == current) {
            localMessage = "当前正文已符合整理规则，无需改动"
            return
        }
        editorHandle.replaceAll(output.text, output.cursorOffset)
        localMessage = "已按规则整理段落"
    }

    fun insertAtCursor(raw: String, caretOffset: Int = raw.length) {
        if (currentChapter == null) {
            localMessage = "请先打开要输入的章节"
            return
        }
        editorHandle.insertAtCursor(raw, caretOffset)
    }

    fun insertSymbol(symbol: PunctuationSymbol) {
        val paired = symbol.isPairStart && punctuationAutoComplete
        val raw = if (paired) symbol.symbol + symbol.closing.orEmpty() else symbol.symbol
        // 成对符号补齐后光标留在两个符号中间，直接就能写内容。
        val caretOffset = if (paired) symbol.symbol.length else raw.length
        insertAtCursor(raw, caretOffset)
    }

    BackHandler {
        flushEditorAndSave()
        onBack()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = currentChapter?.title ?: bookTitle.ifBlank { "作品" },
                            style = MaterialTheme.typography.titleMedium,
                            fontSize = layout.chapterTitleFontSizeSp.sp,
                            color = if (layout.chapterTitleColorArgb == 0) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                Color(layout.chapterTitleColorArgb)
                            },
                            textAlign = if (layout.chapterTitleLeftAligned) TextAlign.Start else TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = buildString {
                                append(saveLabel(saveState))
                                append(" · ")
                                append(countWords(text))
                                append(" 字")
                                if (sensitiveEnabled && chapterSensitiveHits > 0) {
                                    append(" · 敏感词 ")
                                    append(chapterSensitiveHits)
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = if (layout.chapterTitleLeftAligned) TextAlign.Start else TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        flushEditorAndSave()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回书架")
                    }
                },
                actions = {
                    IconButton(onClick = { showLayoutFormat = true }) {
                        Icon(Icons.Outlined.FormatSize, contentDescription = "排版设置")
                    }
                    IconButton(onClick = { showChapters = true }) {
                        Icon(Icons.AutoMirrored.Filled.List, contentDescription = "章节列表")
                    }
                    Box {
                        IconButton(onClick = { showFormatMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "更多格式")
                        }
                        DropdownMenu(
                            expanded = showFormatMenu,
                            onDismissRequest = { showFormatMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("大纲") },
                                onClick = {
                                    showFormatMenu = false
                                    flushEditorAndSave()
                                    onOpenOutline()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("阅读模式") },
                                onClick = {
                                    showFormatMenu = false
                                    flushEditorAndSave()
                                    onOpenReader(currentChapterId)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("白板与关系图") },
                                onClick = {
                                    showFormatMenu = false
                                    flushEditorAndSave()
                                    onOpenBoards()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("段落整理") },
                                onClick = {
                                    showFormatMenu = false
                                    if (currentChapter == null) {
                                        localMessage = "当前标签页没有正文，无法整理"
                                    } else {
                                        showParagraphFormat = true
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("自定义高亮") },
                                onClick = {
                                    showFormatMenu = false
                                    showHighlightSheet = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("随机取名") },
                                onClick = {
                                    showFormatMenu = false
                                    showNameGen = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("自动替换") },
                                onClick = {
                                    showFormatMenu = false
                                    showAutoReplaceSheet = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("敏感词检测") },
                                onClick = {
                                    showFormatMenu = false
                                    showSensitiveWords = true
                                },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                            DropdownMenuItem(
                                text = { Text("帮助与反馈") },
                                onClick = {
                                    showFormatMenu = false
                                    flushEditorAndSave()
                                    onOpenHelp()
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
            WriterToolRow(
                findEnabled = currentChapter != null,
                onToggleFind = { showFind = !showFind },
                wordCountActive = showWordCount,
                onToggleWordCount = { showWordCount = !showWordCount },
            )

            if (showFind) {
                FindReplaceBar(
                    query = findQuery,
                    onQueryChange = {
                        findQuery = it
                        matchIndex = 0
                        if (it.isNotEmpty()) selectMatch(0)
                    },
                    replaceText = replaceQuery,
                    onReplaceTextChange = { replaceQuery = it },
                    caseSensitive = caseSensitive,
                    onToggleCaseSensitive = {
                        caseSensitive = !caseSensitive
                        matchIndex = 0
                    },
                    matchLabel = matchLabel,
                    noMatch = noMatch,
                    showReplace = showReplace,
                    onToggleReplace = { showReplace = !showReplace },
                    onPrevious = { selectMatch(safeMatchIndex - 1) },
                    onNext = { selectMatch(safeMatchIndex + 1) },
                    onReplaceOne = {
                        if (matches.isNotEmpty()) {
                            val range = matches[safeMatchIndex]
                            editorHandle.replaceRange(
                                range.first,
                                range.last + 1,
                                replaceQuery,
                            )
                        }
                    },
                    onReplaceAll = {
                        if (matches.isNotEmpty()) {
                            for (range in matches.asReversed()) {
                                editorHandle.replaceRange(range.first, range.last + 1, replaceQuery)
                            }
                            matchIndex = 0
                        }
                    },
                    onClose = { showFind = false },
                )
            }

            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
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
                    handle = editorHandle,
                    text = text,
                    richBody = richBody,
                    onBodyChange = viewModel::onBodyChange,
                                    chapterTitle = currentChapter.title,
                    fontSizeSp = fontSizeSp,
                    lineHeightScale = lineHeightScale,
                    layout = layout,
                    tints = editorTints,
                    leadOffsets = editorLeadOffsets,
                    pairSymbols = quickSymbols,
                    autoReplaceEnabled = autoReplaceEnabled,
                    replacementRules = autoReplaceRules,
                    caretTarget = caretTarget,
                    perfOverlay = layout.perfOverlayEnabled,
                    onCaretConsumed = { caretTarget = null },
                )
            }

            if (showWordCount) {
                WordCountOverlay(
                    wordCount = wordCountNow,
                    bookWordCount = bookWordCount,
                    wordsPerMinute = wordsPerMinute,
                    modifier = Modifier
                        .align(wordCorners[wordCorner % wordCorners.size])
                        .padding(12.dp),
                    onCycleCorner = { wordCorner = (wordCorner + 1) % wordCorners.size },
                )
            }
            }
            if (currentChapter != null) {
            }
            if (layout.quickInputVisible) {
                QuickInputBar(
                    symbols = quickSymbols,
                    onInsertSymbol = { insertSymbol(it) },
                    onOpenNameGen = { showNameGen = true },
                    onOpenSymbols = { showQuickSymbols = true },
                    onFormatParagraph = { applyParagraphFormat() },
                )
            }
        }
    }

    if (showChapters) {
        val chapterListState = rememberLazyListState()
        ModalBottomSheet(onDismissRequest = { showChapters = false }) {
            Column(modifier = Modifier.navigationBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "共 ${chapters.size} 章 · 长按拖动可排序",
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
                LazyColumn(state = chapterListState, modifier = Modifier.heightIn(max = 440.dp)) {
                    items(chapters, key = { it.id }) { chapter ->
                        val index = chapters.indexOfFirst { it.id == chapter.id }
                        val isDragging = draggingChapterId == chapter.id
                        val draggingIndex = chapters.indexOfFirst { it.id == draggingChapterId }
                        // 非拖拽行按落位目标整体让位，形成实时预览
                        val shiftPx = when {
                            draggingChapterId == null || isDragging || draggingIndex < 0 -> 0f
                            index > draggingIndex && index <= chapterDragTargetIndex -> -chapterRowHeight
                            index < draggingIndex && index >= chapterDragTargetIndex -> chapterRowHeight
                            else -> 0f
                        }
                        val displacementPx by animateFloatAsState(
                            targetValue = shiftPx,
                            label = "chapterRowShift",
                        )
                        ChapterRow(
                            chapter = chapter,
                            isCurrent = chapter.id == currentChapterId,
                            canMoveUp = index > 0,
                            canMoveDown = index in 0 until chapters.lastIndex,
                            isDragging = isDragging,
                            dragOffsetPx = if (isDragging) chapterDragOffset else displacementPx,
                            dragModifier = Modifier.pointerInput(chapter.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggingChapterId = chapter.id
                                        chapterDragOffset = 0f
                                        chapterDragTargetIndex = index
                                        chapterRowHeight = chapterListState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { it.key == chapter.id }
                                            ?.size?.toFloat() ?: 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        chapterDragOffset += dragAmount.y
                                        val rowHeight = chapterRowHeight
                                        if (rowHeight > 0f) {
                                            chapterDragTargetIndex = (index + (chapterDragOffset / rowHeight).roundToInt())
                                                .coerceIn(0, chapters.lastIndex.coerceAtLeast(0))
                                        }
                                    },
                                    onDragEnd = {
                                        val target = chapterDragTargetIndex.coerceIn(0, chapters.lastIndex.coerceAtLeast(0))
                                        draggingChapterId = null
                                        chapterDragOffset = 0f
                                        chapterRowHeight = 0f
                                        chapterDragTargetIndex = -1
                                        if (target != index) viewModel.moveChapterTo(chapter.id, target)
                                    },
                                    onDragCancel = {
                                        draggingChapterId = null
                                        chapterDragOffset = 0f
                                        chapterRowHeight = 0f
                                        chapterDragTargetIndex = -1
                                    },
                                )
                            },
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

    if (showLayoutFormat) {
        LayoutFormatSheet(
            fontSizeSp = fontSizeSp,
            lineHeightScale = lineHeightScale,
            layout = layout,
            onFontSizeChange = viewModel::setFontSize,
            onLineHeightChange = viewModel::setLineHeight,
            onLayoutChange = { next ->
                layout = next
                next.saveTo(settings)
            },
            onResetTitleFormat = {
                settings.resetChapterTitleFormat()
                layout = LayoutOptions.load(settings)
            },
            onDismiss = { showLayoutFormat = false },
        )
    }

    if (showHighlightSheet) {
        HighlightFormatSheet(
            config = highlightConfig,
            dialogueEnabled = dialogueHighlight,
            dialogueColorHex = dialogueColorHex,
            onConfigChange = { next ->
                highlightConfig = next
                settings.highlightConfigJson = next.toJsonString()
            },
            onDialogueChange = { enabled, colorHex ->
                dialogueHighlight = enabled
                dialogueColorHex = colorHex
                settings.dialogueHighlightEnabled = enabled
                settings.dialogueHighlightColorHex = colorHex
            },
            onDismiss = { showHighlightSheet = false },
        )
    }

    if (showNameGen) {
        NameGenSheet(
            onDismiss = { showNameGen = false },
            onPick = { name ->
                showNameGen = false
                if (currentChapter == null) {
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("取名", name))
                    localMessage = "已复制：$name"
                } else {
                    insertAtCursor(name)
                    localMessage = "已插入：$name"
                }
            },
        )
    }

    if (showAutoReplaceSheet) {
        AutoReplaceSheet(
            enabled = autoReplaceEnabled,
            rules = autoReplaceRules,
            onEnabledChange = { enabled ->
                autoReplaceEnabled = enabled
                settings.autoReplaceEnabled = enabled
            },
            onRulesChange = { updated ->
                autoReplaceRules = updated
                settings.autoReplaceRulesJson = TextReplacementRule.toJsonString(updated)
            },
            onDismiss = { showAutoReplaceSheet = false },
        )
    }

    if (showSensitiveWords) {
        SensitiveWordSheet(
            scanning = sensitiveScanning,
            results = sensitiveResults,
            words = sensitiveWords,
            enabled = sensitiveEnabled,
            colorHex = sensitiveColorHex,
            onEnabledChange = { enabled ->
                sensitiveEnabled = enabled
                sensitiveWordStore.enabled = enabled
            },
            onColorChange = { hex ->
                sensitiveColorHex = hex
                sensitiveWordStore.colorHex = hex
            },
            onEditWords = { showSensitiveWordEditor = true },
            onRescan = { sensitiveRescanTick++ },
            onJump = { result, hit ->
                showSensitiveWords = false
                viewModel.openChapter(result.chapterId)
                caretTarget = hit.firstMatchOffset
            },
            onDismiss = { showSensitiveWords = false },
        )
    }
    if (showSensitiveWordEditor) {
        SensitiveWordEditorDialog(
            initialWords = sensitiveWords,
            onDismiss = { showSensitiveWordEditor = false },
            onSave = { updated ->
                sensitiveWords = updated
                sensitiveWordStore.words = updated
                showSensitiveWordEditor = false
            },
        )
    }
    if (showParagraphFormat) {
        ParagraphFormatSheet(
            store = settings,
            onApply = {
                applyParagraphFormat()
                showParagraphFormat = false
            },
            onDismiss = { showParagraphFormat = false },
        )
    }

    if (showQuickSymbols) {
        QuickSymbolSheet(
            symbols = quickSymbols,
            autoComplete = punctuationAutoComplete,
            onToggleAutoComplete = { enabled ->
                punctuationAutoComplete = enabled
                settings.punctuationAutoComplete = enabled
            },
            onPick = { symbol ->
                showQuickSymbols = false
                insertSymbol(symbol)
            },
            onEditSymbols = {
                showQuickSymbols = false
                showSymbolEditor = true
            },
            onDismiss = { showQuickSymbols = false },
        )
    }

    if (showSymbolEditor) {
        SymbolEditorDialog(
            initialText = quickSymbolsText
                ?: PunctuationSymbols.formatSymbolList(quickSymbols),
            onSave = { raw ->
                val formatted = PunctuationSymbols.formatSymbolList(
                    PunctuationSymbols.parseSymbolList(raw),
                )
                quickSymbolsText = formatted
                settings.quickInputSymbolsText = formatted
                showSymbolEditor = false
                localMessage = "符号列表已更新"
            },
            onDismiss = { showSymbolEditor = false },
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
    isDragging: Boolean = false,
    dragOffsetPx: Float = 0f,
    dragModifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer {
                translationY = dragOffsetPx
                alpha = if (isDragging) 0.92f else 1f
            }
            .then(dragModifier)
            .clickable(onClick = onOpen)
            .padding(start = 8.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Filled.DragHandle,
            contentDescription = "长按拖动排序",
            modifier = Modifier
                .size(28.dp)
                .padding(end = 4.dp),
            tint = if (isDragging) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            },
        )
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
private fun ChapterEditor(
    handle: ChapterEditorHandle,
    text: String,
    richBody: RichBody,
    onBodyChange: (RichBody) -> Unit,
    chapterTitle: String,
    fontSizeSp: Float,
    lineHeightScale: Float,
    layout: LayoutOptions,
    tints: List<TextTint> = emptyList(),
    leadOffsets: List<Int> = emptyList(),
    pairSymbols: List<PunctuationSymbol> = emptyList(),
    autoReplaceEnabled: Boolean = false,
    replacementRules: List<TextReplacementRule> = emptyList(),
    caretTarget: Int? = null,
    perfOverlay: Boolean = false,
    onCaretConsumed: () -> Unit = {},
) {
    var showFormatBar by remember { mutableStateOf(false) }
    var lastReported by remember { mutableStateOf(text) }
    var reportJob by remember { mutableStateOf<Job?>(null) }
    var anchor by remember { mutableStateOf<RectF?>(null) }
    var scrollY by remember { mutableIntStateOf(0) }
    var maxScroll by remember { mutableIntStateOf(0) }
    var perfText by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val localContext = LocalContext.current

    // 进章节就把键盘叫起来，和原来 BasicTextField 拿到焦点即弹键盘的手感一致
    LaunchedEffect(handle.attached) {
        if (!handle.attached) return@LaunchedEffect
        val view = handle.editor ?: return@LaunchedEffect
        view.post {
            val imm = localContext.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    if (perfOverlay) {
        LaunchedEffect(Unit) {
            var last = 0L
            var worst = 0L
            var drops = 0
            var frames = 0
            while (true) {
                withFrameNanos { now ->
                    if (last != 0L) {
                        val deltaMs = (now - last) / 1_000_000L
                        if (deltaMs >= 24L) drops++
                        if (deltaMs > worst) worst = deltaMs
                    }
                    last = now
                    frames++
                    if (frames >= 45) {
                        perfText = "帧峰值 ${worst}ms 掉帧 $drops/$frames"
                        worst = 0L
                        drops = 0
                        frames = 0
                    }
                }
            }
        }
    }

    // 上报去抖没有变：连续输入只留最后一次，收手 150ms 再整章打包上报。
    // 换成原生内核后整章字符串拷贝与样式计算已经不是瓶颈，但打包 RichBody 仍会驱动
    // 整个写作页重组，没必要每键一次。
    val reportNow: () -> Unit = {
        reportJob?.cancel()
        reportJob = null
        lastReported = handle.text
        onBodyChange(handle.collectRichBody(fontSizeSp))
    }
    val reportLater: () -> Unit = {
        reportJob?.cancel()
        reportJob = scope.launch {
            delay(REPORT_IDLE_MS)
            onBodyChange(handle.collectRichBody(fontSizeSp))
        }
    }

    // 缩进是真实字符：切章、外部改写、开关切换后整篇对齐一次，
    // 光标落在缩进之后，正文里也确实是两个全角空格。
    val syncFirstLineIndent: () -> Unit = {
        var changed = handle.normalizeFirstLineIndent(layout.firstLineIndentEnabled)
        if (!changed && layout.firstLineIndentEnabled && handle.paragraphIndentMissing()) {
            handle.ensureParagraphIndent()
            changed = true
        }
        if (changed) reportNow()
    }

    // 原生编辑框要等挂上之后才能写正文，所以这三个回灌都盯着 attached
    LaunchedEffect(handle.attached, layout.firstLineIndentEnabled) {
        if (!handle.attached) return@LaunchedEffect
        syncFirstLineIndent()
    }

    // 切章 / 导入：整章连同样式一起恢复
    LaunchedEffect(richBody, handle.attached) {
        if (!handle.attached) return@LaunchedEffect
        val current = handle.text
        if (current == richBody.text) return@LaunchedEffect
        if (isLocalEditContinuation(current, richBody.text)) return@LaunchedEffect
        lastReported = richBody.text
        handle.restoreRichBody(richBody, fontSizeSp)
        syncFirstLineIndent()
    }

    // 外部改写（段落整理、查找替换）：旧样式区间已对不上新正文，直接退回纯文本
    LaunchedEffect(text, handle.attached) {
        if (!handle.attached) return@LaunchedEffect
        val current = handle.text
        if (current == text) return@LaunchedEffect
        if (isLocalEditContinuation(current, text)) return@LaunchedEffect
        lastReported = text
        handle.restoreRichBody(RichBody(text), fontSizeSp)
        syncFirstLineIndent()
    }

    // 新章节的第一段没有"回车"动作，回车补缩进那条路永远覆盖不到它；
    // 这里在输入法组词结束、且光标所在段缺缩进时就地补一次，只动当前段不碰全篇。
    LaunchedEffect(handle.attached, layout.firstLineIndentEnabled) {
        if (!handle.attached) return@LaunchedEffect
        snapshotFlow { handle.text.length to handle.composing }
            .collect { (_, composing) ->
                if (composing || !layout.firstLineIndentEnabled) return@collect
                if (!handle.paragraphIndentMissing()) return@collect
                handle.ensureParagraphIndent()
            }
    }

    // 跳转定位：正文同步完成后再落光标，避免定位到旧文本
    LaunchedEffect(caretTarget, text, handle.attached) {
        val target = caretTarget ?: return@LaunchedEffect
        if (!handle.attached) return@LaunchedEffect
        if (handle.text != text) return@LaunchedEffect
        handle.setSelection(target.coerceIn(0, handle.text.length))
        handle.scrollToOffset(target)
        onCaretConsumed()
    }

    val titleColor = if (layout.chapterTitleColorArgb == 0) {
        MaterialTheme.colorScheme.onBackground
    } else {
        Color(layout.chapterTitleColorArgb)
    }
    val textColorArgb = MaterialTheme.colorScheme.onBackground.toArgb()
    val cursorColorArgb = MaterialTheme.colorScheme.primary.toArgb()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val contentMaxWidth = maxWidth
        val contentMaxHeight = maxHeight
        val sidePadding = contentMaxWidth * (layout.horizontalMarginPercent / 100f)
        val topPadding = contentMaxHeight * (layout.topMarginPercent / 100f)
        val bottomPadding = contentMaxHeight * (layout.bottomMarginPercent / 100f)
        val contentTopPadding = if (layout.showChapterTitle) 4.dp else topPadding

        Column(modifier = Modifier.fillMaxSize()) {
            if (layout.showChapterTitle) {
                Text(
                    text = chapterTitle,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = layout.chapterTitleFontSizeSp.sp,
                        color = titleColor,
                    ),
                    textAlign = if (layout.chapterTitleLeftAligned) {
                        TextAlign.Start
                    } else {
                        TextAlign.Center
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = sidePadding,
                            end = sidePadding,
                            top = topPadding + layout.chapterTitleTopMarginDp.dp,
                            bottom = 6.dp,
                        ),
                )
            }

            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                NativeBodyEditor(
                    handle = handle,
                    fontSizeSp = fontSizeSp,
                    lineHeightScale = lineHeightScale,
                    letterSpacingSp = layout.letterSpacingSp,
                    textColorArgb = textColorArgb,
                    cursorColorArgb = cursorColorArgb,
                    pairSymbols = pairSymbols,
                    pairJumpEnabled = layout.pairJumpEnabled,
                    firstLineIndentEnabled = layout.firstLineIndentEnabled,
                    autoReplaceEnabled = autoReplaceEnabled,
                    replacementRules = replacementRules,
                    leadOffsets = leadOffsets,
                    leadEnabled = layout.sentenceLeadEnabled,
                    leadScale = AUTO_LEAD_SCALE,
                    tints = tints,
                    onTextChanged = { value ->
                        if (value != lastReported) reportLater()
                    },
                    onSelectionChanged = {
                        anchor = handle.selectionAnchorRect()
                        showFormatBar = handle.hasSelection
                    },
                    onScrollChanged = { y, max ->
                        scrollY = y
                        maxScroll = max
                        if (handle.hasSelection) anchor = handle.selectionAnchorRect()
                    },
                    onContentHeightChanged = { },
                    onFocusFirst = { },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = sidePadding,
                            end = sidePadding,
                            top = contentTopPadding,
                            bottom = bottomPadding,
                        ),
                )

                NativeSelectionFormatPopup(
                    handle = handle,
                    anchor = anchor,
                    baseFontSizeSp = fontSizeSp,
                    visible = showFormatBar,
                    contentOffsetX = sidePadding,
                    contentOffsetY = contentTopPadding,
                    onStylesChanged = { reportNow() },
                    onDismiss = { showFormatBar = false },
                )

                if (maxScroll > 0 && (layout.scrollbarAlwaysVisible || scrollY > 0)) {
                    val thumbColor = MaterialTheme.colorScheme.outlineVariant
                    Canvas(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(4.dp)
                            .padding(vertical = 6.dp),
                    ) {
                        val max = maxScroll.toFloat()
                        val viewport = size.height
                        if (max > 0f && viewport > 0f) {
                            val content = viewport + max
                            val thumb = (viewport * viewport / content)
                                .coerceAtLeast(24.dp.toPx())
                                .coerceAtMost(viewport)
                            val travel = viewport - thumb
                            val offset = travel * (scrollY / max)
                            drawRoundRect(
                                color = thumbColor,
                                topLeft = Offset(0f, offset),
                                size = Size(size.width, thumb),
                                cornerRadius = CornerRadius(size.width / 2f),
                            )
                        }
                    }
                }

                if (perfOverlay && perfText.isNotEmpty()) {
                    Text(
                        text = perfText,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(top = 6.dp, start = 8.dp)
                            .background(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(6.dp),
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                // 专注模式：只留光标所在段落，其余压暗。
                // 行位置直接问原生 Layout，不用再为整章量一遍文本。
                if (layout.focusModeEnabled && text.isNotEmpty()) {
                    val maskColor = MaterialTheme.colorScheme.background.copy(alpha = 0.78f)
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = sidePadding,
                                end = sidePadding,
                                top = contentTopPadding,
                                bottom = bottomPadding,
                            )
                    ) {
                        val view = handle.editor ?: return@Canvas
                        val bodyLayout = view.layout ?: return@Canvas
                        val body = handle.text
                        if (body.isEmpty()) return@Canvas
                        val maxIndex = body.length - 1
                        val cursor = handle.selectionStart.coerceIn(0, body.length)
                        val breakBefore = if (cursor == 0) -1 else body.lastIndexOf('\n', cursor - 1)
                        val paragraphStart = breakBefore + 1
                        val breakAfter = body.indexOf('\n', cursor)
                        val paragraphEnd = if (breakAfter < 0) body.length else breakAfter
                        val firstLine = bodyLayout.getLineForOffset(
                            paragraphStart.coerceIn(0, maxIndex),
                        )
                        val lastLine = bodyLayout.getLineForOffset(
                            (paragraphEnd - 1).coerceIn(0, maxIndex),
                        )
                        val clearTop = (
                            bodyLayout.getLineTop(firstLine) + view.paddingTop - scrollY
                            ).toFloat()
                        val clearBottom = (
                            bodyLayout.getLineBottom(lastLine) + view.paddingTop - scrollY
                            ).toFloat()
                        if (clearTop > 0f) {
                            drawRect(
                                color = maskColor,
                                topLeft = Offset(0f, 0f),
                                size = Size(size.width, clearTop.coerceAtMost(size.height)),
                            )
                        }
                        if (clearBottom < size.height) {
                            val maskTop = clearBottom.coerceAtLeast(0f)
                            drawRect(
                                color = maskColor,
                                topLeft = Offset(0f, maskTop),
                                size = Size(size.width, size.height - maskTop),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WriterToolRow(
    findEnabled: Boolean,
    onToggleFind: () -> Unit,
    wordCountActive: Boolean,
    onToggleWordCount: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onToggleFind, enabled = findEnabled) {
            Icon(Icons.Filled.Search, contentDescription = "查找替换")
        }
        IconButton(onClick = onToggleWordCount) {
            Text(
                text = "字",
                style = MaterialTheme.typography.labelLarge,
                color = if (wordCountActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

// 段首首字放大倍数，与 AutoStyle 里的 LEAD_SCALE 保持一致（那边是文件内私有常量）
private const val AUTO_LEAD_SCALE = 1.24f

private val wordCorners = listOf(
    Alignment.TopStart,
    Alignment.TopEnd,
    Alignment.BottomStart,
    Alignment.BottomEnd,
)

private const val MIN_SPEED_WINDOW_SECONDS = 30L

private fun saveLabel(state: SaveState): String = when (state) {
    SaveState.SAVED -> "已保存"
    SaveState.EDITING -> "编辑中"
    SaveState.SAVING -> "保存中"
    SaveState.FAILED -> "保存失败"
}

/**
 * 判断编辑框内容相对上报文本是否只是"同一次编辑的延续"。
 *
 * onTextChange 上报后 text 会晚一帧回流，此时 buffer 里可能又多敲了一两个字。
 * 若把这种小幅差异当成外部改写而整篇替换，就会吞掉新输入并把光标顶到文末，
 * 表现成回车或输入后突然跳到下面某一行。差异只落在中间一小段时按本地延续处理；
 * 切章、导入这类整篇替换的差异很大，不会被误判。
 */
private fun isLocalEditContinuation(current: String, reported: String): Boolean {
    val delta = current.length - reported.length
    if (delta < -8 || delta > 8) return false
    var head = 0
    while (head < reported.length && head < current.length && reported[head] == current[head]) head++
    var tail = 0
    while (tail < reported.length - head &&
        reported[reported.length - 1 - tail] == current[current.length - 1 - tail]
    ) {
        tail++
    }
    return reported.length - head - tail <= 8 && current.length - head - tail <= 8
}
