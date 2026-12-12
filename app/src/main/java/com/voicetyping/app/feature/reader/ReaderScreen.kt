package com.voicetyping.app.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.voicetyping.app.data.SettingsStore
import com.voicetyping.app.feature.writer.HighlightConfig
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** 正文左右留白，分页宽度按扣除后的空间计算 */
private val ReaderHorizontalPadding = 20.dp

/** 正文上下留白，分页高度按扣除后的空间计算 */
private val ReaderVerticalPadding = 28.dp

/** 段首缩进两个全角空格，与写作页排版一致 */
private const val INDENT_PREFIX = "\u3000\u3000"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    bookId: String,
    chapterId: String?,
    onBack: () -> Unit,
    /** 长按段落选择编辑时回调，[offset] 为该段首字符在章节正文里的偏移 */
    onEditParagraph: (chapterId: String, offset: Int) -> Unit = { _, _ -> },
) {
    val viewModel: ReaderViewModel = viewModel(
        factory = ReaderViewModel.factory(bookId, chapterId),
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ttsState by viewModel.ttsState.collectAsStateWithLifecycle()
    val ttsInit by viewModel.ttsInit.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()

    val theme = state.settings.theme
    val backgroundColor = Color(theme.backgroundArgb)
    val textColor = Color(theme.textArgb)
    val secondaryColor = Color(theme.secondaryArgb)

    var showBars by remember { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    var autoPlayNextChapter by remember { mutableStateOf(false) }
    var currentPage by remember { mutableIntStateOf(0) }

    /** 长按命中的段落序号，非空时弹出段落操作面板 */
    var longPressParagraph by remember { mutableStateOf<Int?>(null) }

    val context = LocalContext.current
    val appSettings = remember(context) { SettingsStore(context) }

    // 字间距、标题字号与对齐都取写作页同一份偏好，阅读模式展示的排版与编辑器一致
    val bodyStyle = remember(
        state.settings.fontSizeSp,
        state.settings.lineHeightScale,
        appSettings.letterSpacingSp,
        textColor,
    ) {
        TextStyle(
            color = textColor,
            fontSize = state.settings.fontSizeSp.sp,
            lineHeight = (state.settings.fontSizeSp * state.settings.lineHeightScale).sp,
            letterSpacing = appSettings.letterSpacingSp.sp,
            textAlign = TextAlign.Justify,
        )
    }
    val titleStyle = remember(
        state.settings.fontSizeSp,
        appSettings.chapterTitleFontSize,
        appSettings.chapterTitleLeftAligned,
        appSettings.chapterTitleColor,
        textColor,
    ) {
        val titleFontSize = appSettings.chapterTitleFontSize
        TextStyle(
            color = if (appSettings.chapterTitleColor == 0) {
                textColor
            } else {
                Color(appSettings.chapterTitleColor)
            },
            fontSize = titleFontSize.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = if (appSettings.chapterTitleLeftAligned) TextAlign.Start else TextAlign.Center,
            lineHeight = (titleFontSize * 1.2f).sp,
        )
    }
    val paragraphs = remember(state.content) { state.content.split('\n') }

    // 阅读模式沿用写作页的高亮词库与对话高亮设置
    val highlightGroups = remember(appSettings) {
        ReaderHighlight.buildGroups(
            config = HighlightConfig.parse(appSettings.highlightConfigJson),
            dialogueEnabled = appSettings.dialogueHighlightEnabled,
            dialogueColorHex = appSettings.dialogueHighlightColorHex,
        )
    }
    val paragraphTints = remember(paragraphs, highlightGroups) {
        ReaderHighlight.paragraphTints(paragraphs, highlightGroups)
    }

    // 句首首字放大沿用写作页排版开关，阅读模式与编辑器看到的是同一套样式
    val leadEnabled = appSettings.sentenceLeadEnabled
    val readerStyle = remember(
        paragraphs,
        state.richBody,
        paragraphTints,
        state.settings.fontSizeSp,
        leadEnabled,
    ) {
        ReaderStyle(
            paragraphs = paragraphs,
            richBody = state.richBody,
            tints = paragraphTints,
            baseFontSizeSp = state.settings.fontSizeSp,
            leadEnabled = leadEnabled,
        )
    }
    val indentPrefix = if (state.settings.firstLineIndent) INDENT_PREFIX else ""

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearMessage()
    }

    // 从写作页改完段落返回时正文已变，回到前台静默重读一次，页码保持不变
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.reloadChapterContent()
    }

    LaunchedEffect(ttsInit) {
        if (ttsInit == TtsInit.Failed) {
            snackbarHostState.showSnackbar("未找到可用的中文语音引擎，请在系统设置中安装语音合成服务")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val density = LocalDensity.current
                val widthPx = with(density) { (maxWidth - ReaderHorizontalPadding * 2).roundToPx() }
                val heightPx = with(density) { (maxHeight - ReaderVerticalPadding * 2).roundToPx() }
                val paragraphGap = (state.settings.fontSizeSp * 0.45f).dp
                val paragraphGapPx = with(density) { paragraphGap.roundToPx() }

                val pages = remember(
                    state.content,
                    state.richBody,
                    readerStyle,
                    state.chapterTitle,
                    state.settings.showChapterTitle,
                    state.settings.firstLineIndent,
                    bodyStyle,
                    titleStyle,
                    paragraphGapPx,
                    widthPx,
                    heightPx,
                ) {
                    if (widthPx <= 0 || heightPx <= 0) {
                        emptyList()
                    } else {
                        ReaderPaginator.paginate(
                            measurer = measurer,
                            chapterTitle = state.chapterTitle,
                            content = state.content,
                            bodyStyle = bodyStyle,
                            titleStyle = titleStyle,
                            showTitle = state.settings.showChapterTitle,
                            firstLineIndent = state.settings.firstLineIndent,
                            paragraphGapPx = paragraphGapPx,
                            widthPx = widthPx,
                            heightPx = heightPx,
                            styledParagraph = readerStyle::paragraph,
                        )
                    }
                }

                when {
                    state.loading -> {
                        Text(
                            text = "正在加载…",
                            color = secondaryColor,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                    pages.isEmpty() -> {
                        Text(
                            text = "本章暂无正文",
                            color = secondaryColor,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                    else -> {
                        val pagerState = rememberPagerState(pageCount = { pages.size })
                        val pagesRef by rememberUpdatedState(pages)
                        val paragraphsRef by rememberUpdatedState(paragraphs)
                        val indentRef by rememberUpdatedState(state.settings.firstLineIndent)

                        LaunchedEffect(state.chapterIndex, state.chapterTitle) {
                            val target = state.initialPage
                                .coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                            currentPage = target
                            pagerState.scrollToPage(target)
                            if (autoPlayNextChapter) {
                                autoPlayNextChapter = false
                                pagesRef.getOrNull(target)?.let { page ->
                                    viewModel.speakPage(
                                        pageText(page, paragraphsRef, indentRef),
                                        target,
                                    )
                                }
                            }
                        }

                        LaunchedEffect(pagerState) {
                            snapshotFlow { pagerState.currentPage }.collect { page ->
                                currentPage = page
                                viewModel.saveProgress(page)
                            }
                        }

                        LaunchedEffect(Unit) {
                            viewModel.pageFinished.collect { finishedPage ->
                                val list = pagesRef
                                val nextPage = finishedPage + 1
                                if (nextPage <= list.lastIndex) {
                                    pagerState.animateScrollToPage(nextPage)
                                    viewModel.speakPage(
                                        pageText(list[nextPage], paragraphsRef, indentRef),
                                        nextPage,
                                    )
                                } else if (viewModel.nextChapter()) {
                                    autoPlayNextChapter = true
                                } else {
                                    snackbarHostState.showSnackbar("全书朗读完毕")
                                }
                            }
                        }

                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                            beyondViewportPageCount = 1,
                        ) { pageIndex ->
                            val page = pages[pageIndex]
                            // 每段在页面内的位置，长按命中时据此定位段落序号。
                            // 按页号分开存：翻页后不会拿上一页的旧坐标去命中
                            val pageRects = remember(pageIndex) { mutableMapOf<Int, Rect>() }
                            // 手指位置与段落矩形统一换算到 root 坐标系。
                            // 两端基准一旦不同（padding、标题、段间距任一处有差），
                            // 命中就会整体串到下一段
                            val pageCoords = remember(pageIndex) { mutableStateOf<LayoutCoordinates?>(null) }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    // 事件坐标换算到 root 后再与段落 boundsInRoot 比较：
                                    // 手势节点在 padding 之外，段落矩形在 padding 之内，
                                    // 两者基准不一致时命中会整体串到下一段（长按第 N 行弹出第 N+1 行）。
                                    // 轻触与长按必须放在同一个识别器里。
                                    // 拆成两个 pointerInput 节点会抢同一串指针事件：
                                    // 轻触手势在 Main 阶段消费按下后，长按检测会在 Final 阶段
                                    // 看到"已被消费"而自我取消，面板因此永远不弹。
                                    .onGloballyPositioned { pageCoords.value = it }
                                    .pointerInput(pageIndex) {
                                        detectTapGestures(
                                            onLongPress = { offset ->
                                                val entries = pageRects.entries
                                                if (entries.isNotEmpty()) {
                                                    // 手指位置换算到 root，与段落 boundsInRoot 比较。
                                                    // 换算不可用（首帧未布局）或坐标系另有偏移时，
                                                    // 再退回局部坐标试一次：两条基准都能命中时不会串段。
                                                    val rootY = pageCoords.value?.localToRoot(offset)?.y
                                                    val candidateYs = listOfNotNull(rootY, offset.y)
                                                    // 正文之上的标题区与页面留白不响应
                                                    val bodyTop = entries.minOf { it.value.top } - 4.dp.toPx()
                                                    val gapSlack = 16.dp.toPx()
                                                    val hit = candidateYs
                                                        .filter { it >= bodyTop }
                                                        .firstNotNullOfOrNull { y ->
                                                            entries
                                                                .firstOrNull { y >= it.value.top && y < it.value.bottom }
                                                                ?.key
                                                                ?: entries
                                                                    .filter {
                                                                        y >= it.value.top &&
                                                                            y <= it.value.bottom + gapSlack
                                                                    }
                                                                    .minByOrNull { it.value.top }
                                                                    ?.key
                                                        }
                                                    if (hit != null) {
                                                        longPressParagraph = hit
                                                    }
                                                }
                                            },
                                            onTap = { offset ->
                                                val width = size.width.toFloat()
                                                when {
                                                    offset.x > width * 0.72f -> {
                                                        if (pageIndex < pagerState.pageCount - 1) {
                                                            scope.launch {
                                                                pagerState.animateScrollToPage(pageIndex + 1)
                                                            }
                                                        } else {
                                                            viewModel.nextChapter()
                                                        }
                                                    }
                                                    offset.x < width * 0.28f -> {
                                                        if (pageIndex > 0) {
                                                            scope.launch {
                                                                pagerState.animateScrollToPage(pageIndex - 1)
                                                            }
                                                        } else {
                                                            viewModel.previousChapter()
                                                        }
                                                    }
                                                    else -> showBars = !showBars
                                                }
                                            },
                                        )
                                    }
                                    .padding(
                                        horizontal = ReaderHorizontalPadding,
                                        vertical = ReaderVerticalPadding,
                                    ),
                            ) {
                                if (page.hasTitle && state.settings.showChapterTitle) {
                                    Text(
                                        text = state.chapterTitle,
                                        style = titleStyle,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 8.dp),
                                    )
                                }
                                page.blocks.forEach { block ->
                                    Text(
                                        text = readerStyle.blockText(
                                            index = block.paragraphIndex,
                                            block = block,
                                            indentPrefix = indentPrefix,
                                        ),
                                        style = bodyStyle,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .onGloballyPositioned { coordinates ->
                                                if (coordinates.isAttached) {
                                                    val r = coordinates.boundsInRoot()
                                                    // 整段高于一页时会被拆成多块，同一段取并集；
                                                    // 只留最后一块会让该段上半部分点不中
                                                    val old = pageRects[block.paragraphIndex]
                                                    pageRects[block.paragraphIndex] =
                                                        if (old == null) {
                                                            r
                                                        } else {
                                                            Rect(
                                                                left = minOf(old.left, r.left),
                                                                top = minOf(old.top, r.top),
                                                                right = maxOf(old.right, r.right),
                                                                bottom = maxOf(old.bottom, r.bottom),
                                                            )
                                                        }
                                                }
                                            },
                                    )
                                    if (paragraphGapPx > 0) {
                                        Spacer(modifier = Modifier.height(paragraphGap))
                                    }
                                }
                            }
                        }
                    }
                }

                longPressParagraph?.let { index ->
                    ModalBottomSheet(
                        onDismissRequest = { longPressParagraph = null },
                        sheetState = rememberBottomSheetState(SheetValue.Expanded),
                        containerColor = backgroundColor,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                        ) {
                            Text(
                                text = "第 ${index + 1} 段",
                                style = MaterialTheme.typography.labelLarge,
                                color = secondaryColor,
                            )
                            Text(
                                text = paragraphs.getOrElse(index) { "" }.trim().ifEmpty { "（空段落）" },
                                style = bodyStyle,
                                color = textColor,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                TextButton(
                                    onClick = {
                                        val text = paragraphs.getOrElse(index) { "" }.trim()
                                        longPressParagraph = null
                                        if (text.isNotEmpty()) viewModel.speakParagraph(text)
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("听这一段")
                                }
                                TextButton(
                                    onClick = {
                                        val targetChapter = state.chapters
                                            .getOrNull(state.chapterIndex)?.id
                                        val offset = readerStyle.offsetOf(index)
                                        longPressParagraph = null
                                        if (!targetChapter.isNullOrBlank()) {
                                            viewModel.stopSpeaking()
                                            onEditParagraph(targetChapter, offset)
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("改这一段")
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showBars,
                    enter = slideInVertically { -it },
                    exit = slideOutVertically { -it },
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(backgroundColor.copy(alpha = 0.94f))
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回",
                                tint = textColor,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.bookTitle.ifBlank { "阅读" },
                                style = MaterialTheme.typography.titleSmall,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = state.chapterTitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = secondaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = {
                            if (ttsState.speaking) {
                                viewModel.stopSpeaking()
                            } else {
                                val page = pages.getOrNull(currentPage)
                                if (page != null) {
                                    viewModel.speakPage(
                                        pageText(page, paragraphs, state.settings.firstLineIndent),
                                        currentPage,
                                    )
                                }
                            }
                        }) {
                            if (ttsState.speaking) {
                                Icon(Icons.Filled.Stop, contentDescription = "停止朗读", tint = textColor)
                            } else {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "朗读本页", tint = textColor)
                            }
                        }
                        IconButton(onClick = { showChapters = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.List,
                                contentDescription = "章节目录",
                                tint = textColor,
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showBars,
                    enter = slideInVertically { it },
                    exit = slideOutVertically { it },
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(backgroundColor.copy(alpha = 0.94f))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { viewModel.previousChapter() }) {
                            Text("上一章", color = secondaryColor)
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Icon(
                                imageVector = Icons.Outlined.FormatSize,
                                contentDescription = "阅读设置",
                                tint = textColor,
                            )
                        }
                        Text(
                            text = when {
                                ttsState.speaking -> "朗读中 ${ttsState.sentenceDone}/${ttsState.sentenceTotal}"
                                pages.isEmpty() -> ""
                                else -> "${currentPage + 1} / ${pages.size}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = secondaryColor,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { viewModel.nextChapter() }) {
                            Text("下一章", color = secondaryColor)
                        }
                    }
                }

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp),
                )
            }
        }
    }

    if (showSettings) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = { showSettings = false },
            sheetState = sheetState,
        ) {
            ReaderSettingsContent(
                settings = state.settings,
                onChange = { viewModel.updateSettings(it) },
            )
        }
    }

    if (showChapters) {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = { showChapters = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Text(
                    text = "目录（共 ${state.chapters.size} 章）",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                HorizontalDivider()
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    itemsIndexed(state.chapters) { index, chapter ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showChapters = false
                                    viewModel.openChapter(index)
                                }
                                .padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = chapter.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (index == state.chapterIndex) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Normal
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${chapter.wordCount} 字",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        HorizontalDivider()
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun ReaderSettingsContent(
    settings: ReaderSettings,
    onChange: (ReaderSettings) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = "阅读设置", style = MaterialTheme.typography.titleMedium)

        StepperRow(
            label = "字号",
            value = "${settings.fontSizeSp.roundToInt()}",
            onDecrease = {
                onChange(
                    settings.copy(
                        fontSizeSp = (settings.fontSizeSp - 1f)
                            .coerceAtLeast(ReaderSettingsStore.MIN_FONT_SIZE),
                    ),
                )
            },
            onIncrease = {
                onChange(
                    settings.copy(
                        fontSizeSp = (settings.fontSizeSp + 1f)
                            .coerceAtMost(ReaderSettingsStore.MAX_FONT_SIZE),
                    ),
                )
            },
        )

        StepperRow(
            label = "行距",
            value = "${(settings.lineHeightScale * 10).roundToInt() / 10f}",
            onDecrease = {
                onChange(
                    settings.copy(
                        lineHeightScale = (settings.lineHeightScale - 0.1f)
                            .coerceAtLeast(ReaderSettingsStore.MIN_LINE_HEIGHT),
                    ),
                )
            },
            onIncrease = {
                onChange(
                    settings.copy(
                        lineHeightScale = (settings.lineHeightScale + 0.1f)
                            .coerceAtMost(ReaderSettingsStore.MAX_LINE_HEIGHT),
                    ),
                )
            },
        )

        StepperRow(
            label = "朗读语速",
            value = "${(settings.speechRate * 10).roundToInt() / 10f}x",
            onDecrease = {
                onChange(
                    settings.copy(
                        speechRate = (settings.speechRate - 0.1f)
                            .coerceAtLeast(ReaderSettingsStore.MIN_SPEECH_RATE),
                    ),
                )
            },
            onIncrease = {
                onChange(
                    settings.copy(
                        speechRate = (settings.speechRate + 0.1f)
                            .coerceAtMost(ReaderSettingsStore.MAX_SPEECH_RATE),
                    ),
                )
            },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "背景",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            ReaderTheme.entries.forEach { theme ->
                TextButton(onClick = { onChange(settings.copy(theme = theme)) }) {
                    Text(
                        text = when (theme) {
                            ReaderTheme.Paper -> "纸黄"
                            ReaderTheme.White -> "白色"
                            ReaderTheme.Night -> "夜间"
                        },
                        color = if (theme == settings.theme) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "每页显示章节标题",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onChange(settings.copy(showChapterTitle = !settings.showChapterTitle)) }) {
                Text(if (settings.showChapterTitle) "已开启" else "已关闭")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "段首缩进两字",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onChange(settings.copy(firstLineIndent = !settings.firstLineIndent)) }) {
                Text(if (settings.firstLineIndent) "已开启" else "已关闭")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "字号与行距调整后会重新分页，当前页码回到本章开头。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StepperRow(
    label: String,
    value: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDecrease, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Filled.Remove,
                contentDescription = "减小$label",
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(52.dp),
        )
        IconButton(onClick = onIncrease, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "增大$label",
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** 取一页的纯文本，用于朗读 */
private fun pageText(page: ReaderPage, paragraphs: List<String>, firstLineIndent: Boolean): String {
    val indent = if (firstLineIndent) INDENT_PREFIX else ""
    return page.blocks.joinToString("\n") { block ->
        ReaderPaginator.blockText(
            paragraph = paragraphs.getOrElse(block.paragraphIndex) { "" },
            block = block,
            indentPrefix = indent,
        )
    }
}