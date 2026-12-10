package com.voicetyping.app.feature.namegen

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.voicetyping.app.data.NameDictionary
import com.voicetyping.app.data.NameDictionaryStore
import java.util.UUID

/** 面板内容区左右留白 */
private val HorizontalPadding = 20.dp

/** 词典行内小操作按钮的点击区尺寸 */
private val CompactActionSize = 30.dp

/**
 * 取名面板的界面状态。
 *
 * 词典与选中项都同步到 [NameDictionaryStore]，界面只持有内存副本；
 * 生成结果不落盘，面板每次打开重新抽一批。
 */
@Stable
class NameGenState internal constructor(private val store: NameDictionaryStore) {
    /** 全部词典，顺序即展示顺序 */
    var dictionaries by mutableStateOf(store.load())
        private set

    /** 当前选中的词典 ID */
    var selectedId by mutableStateOf(store.selectedId)
        private set

    /** 本次抽到的名字 */
    var results by mutableStateOf<List<String>>(emptyList())
        private set

    /** 当前词典 */
    val selected: NameDictionary?
        get() = dictionaries.firstOrNull { it.id == selectedId }

    init {
        normalizeSelection()
    }

    /** 抽一批名字，返回需要提示给用户的原因，成功时返回 null */
    fun generate(): String? {
        val current = selected ?: return "请先选择或新建一个词典"
        val names = NameGenerator.pick(current)
        if (names.isEmpty()) return "词典词条不足，无法生成，请补充词条"
        results = names
        return null
    }

    /** 选中词典，切过去后立即按新词典抽一批 */
    fun select(id: String) {
        val target = dictionaries.firstOrNull { it.id == id } ?: return
        selectedId = target.id
        store.selectedId = target.id
        results = NameGenerator.pick(target)
    }

    /** 新建或覆盖一册词典，并切到该词典 */
    fun upsert(dictionary: NameDictionary) {
        val exists = dictionaries.any { it.id == dictionary.id }
        val updated = if (exists) {
            dictionaries.map { if (it.id == dictionary.id) dictionary else it }
        } else {
            dictionaries + dictionary
        }
        persist(updated)
        select(dictionary.id)
    }

    /** 删除词典，选中项失效时回退到第一册 */
    fun delete(id: String) {
        persist(dictionaries.filterNot { it.id == id })
        if (selectedId == id) selectedId = ""
        normalizeSelection()
    }

    /** 调整词典顺序，[delta] 为 -1 上移、1 下移 */
    fun move(id: String, delta: Int) {
        val from = dictionaries.indexOfFirst { it.id == id }
        if (from < 0) return
        val to = from + delta
        if (to !in dictionaries.indices) return
        val updated = dictionaries.toMutableList()
        val moved = updated.removeAt(from)
        updated.add(to, moved)
        persist(updated)
    }

    /** 回写词典列表并同步选中项 */
    private fun persist(updated: List<NameDictionary>) {
        dictionaries = updated
        store.save(updated)
    }

    /** 选中词典缺失或为空时回退到第一册，并重抽一批结果 */
    private fun normalizeSelection() {
        val current = dictionaries.firstOrNull { it.id == selectedId } ?: dictionaries.firstOrNull()
        if (current == null) {
            selectedId = ""
            results = emptyList()
            return
        }
        selectedId = current.id
        store.selectedId = current.id
        results = NameGenerator.pick(current)
    }
}

/**
 * 随机取名面板。
 *
 * 底部面板只保留三块：当前词典入口、结果列表与生成按钮。点击结果即回调 [onPick]，
 * 由调用方决定插入正文还是复制到剪贴板；点击词典入口打开词典管理对话框。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NameGenSheet(
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    val context = LocalContext.current
    val state = remember { NameGenState(NameDictionaryStore(context)) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var showDictionaries by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<NameDictionary?>(null) }
    var deleting by remember { mutableStateOf<NameDictionary?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = HorizontalPadding)
                .padding(bottom = 12.dp),
        ) {
            DictionarySelector(
                dictionary = state.selected,
                count = state.dictionaries.size,
                onClick = { showDictionaries = true },
            )
            Spacer(modifier = Modifier.height(16.dp))
            NameResults(
                names = state.results,
                onPick = onPick,
            )
            hint?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            FilledButton(
                onClick = { hint = state.generate() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Casino,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "生成")
            }
        }
    }

    if (showDictionaries) {
        NameDictionaryManagerDialog(
            dictionaries = state.dictionaries,
            selectedId = state.selectedId,
            onSelect = { id ->
                state.select(id)
                showDictionaries = false
                hint = null
            },
            onEdit = { dictionary ->
                showDictionaries = false
                editing = dictionary
            },
            onMove = { dictionary, delta -> state.move(dictionary.id, delta) },
            onDelete = { dictionary ->
                showDictionaries = false
                deleting = dictionary
            },
            onCreate = {
                showDictionaries = false
                creating = true
            },
            onDismiss = { showDictionaries = false },
        )
    }

    if (creating || editing != null) {
        val source = editing
        NameDictionaryEditorDialog(
            source = source,
            onDismiss = {
                creating = false
                editing = null
            },
            onSave = { dictionary ->
                state.upsert(dictionary)
                creating = false
                editing = null
                hint = null
            },
        )
    }

    deleting?.let { target ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除词典") },
            text = { Text("确定要删除词典「${target.displayName}」吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.delete(target.id)
                        deleting = null
                    },
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("取消") }
            },
        )
    }
}

/** 当前词典入口：展示词典名与数量，点击进入词典管理 */
@Composable
private fun DictionarySelector(
    dictionary: NameDictionary?,
    count: Int,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.4f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.MenuBook,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "当前词典",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = dictionary?.displayName ?: "暂无词典",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "$count 个",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                imageVector = Icons.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 结果区：一行一个名字，点击即回调 */
@Composable
private fun NameResults(
    names: List<String>,
    onPick: (String) -> Unit,
) {
    if (names.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "点击「生成」按钮开始取名，点击名字即可复制并关闭",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        names.forEach { name ->
            NameChip(name = name, onClick = { onPick(name) })
        }
    }
}

/** 单个名字条目：整行铺满、文字居中 */
@Composable
private fun NameChip(
    name: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 词典管理对话框：选中、排序、编辑、删除与新建 */
@Composable
private fun NameDictionaryManagerDialog(
    dictionaries: List<NameDictionary>,
    selectedId: String,
    onSelect: (String) -> Unit,
    onEdit: (NameDictionary) -> Unit,
    onMove: (NameDictionary, Int) -> Unit,
    onDelete: (NameDictionary) -> Unit,
    onCreate: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = 320.dp, max = 420.dp)
                    .heightIn(max = 480.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "词典",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "${dictionaries.size} 个",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
                if (dictionaries.isEmpty()) {
                    Text(
                        text = "暂无词典",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                    )
                } else {
                    LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                        items(items = dictionaries, key = { it.id }) { dictionary ->
                            DictionaryRow(
                                dictionary = dictionary,
                                selected = dictionary.id == selectedId,
                                canMoveUp = dictionaries.firstOrNull()?.id != dictionary.id,
                                canMoveDown = dictionaries.lastOrNull()?.id != dictionary.id,
                                onSelect = { onSelect(dictionary.id) },
                                onMove = { delta -> onMove(dictionary, delta) },
                                onEdit = { onEdit(dictionary) },
                                onDelete = { onDelete(dictionary) },
                            )
                        }
                    }
                }
                HorizontalDivider()
                FilledTonalButton(
                    onClick = onCreate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .height(42.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "新建词典")
                }
            }
        }
    }
}

/** 词典列表中的一行 */
@Composable
private fun DictionaryRow(
    dictionary: NameDictionary,
    selected: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onSelect: () -> Unit,
    onMove: (Int) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val background = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .clickable(onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = dictionary.displayName,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        CompactAction(
            icon = Icons.Filled.KeyboardArrowUp,
            description = "上移",
            enabled = canMoveUp,
            onClick = { onMove(-1) },
        )
        CompactAction(
            icon = Icons.Filled.KeyboardArrowDown,
            description = "下移",
            enabled = canMoveDown,
            onClick = { onMove(1) },
        )
        CompactAction(
            icon = Icons.Outlined.Edit,
            description = "编辑",
            enabled = true,
            onClick = onEdit,
        )
        CompactAction(
            icon = Icons.Outlined.Delete,
            description = "删除",
            enabled = true,
            onClick = onDelete,
        )
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "已选中",
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** 词典行内的小图标按钮 */
@Composable
private fun CompactAction(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(CompactActionSize),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(18.dp),
            tint = if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
            },
        )
    }
}

/**
 * 词典编辑页：标题栏输入词典名，正文一栏填词条。
 *
 * 词条以顿号连接成一段连续文本，保存时按顿号、逗号与换行切分去重；
 * 空名保存为「未命名词典」，与旧端保存语义一致。
 */
@Composable
private fun NameDictionaryEditorDialog(
    source: NameDictionary?,
    onDismiss: () -> Unit,
    onSave: (NameDictionary) -> Unit,
) {
    var name by remember { mutableStateOf(source?.name.orEmpty()) }
    val entriesState = rememberTextFieldState(source?.entries?.joinToString("、").orEmpty())

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .imePadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("词典名") },
                        singleLine = true,
                    )
                    TextButton(
                        onClick = {
                            onSave(
                                NameDictionary(
                                    id = source?.id ?: UUID.randomUUID().toString(),
                                    name = name.trim().ifBlank { NameDictionary.FALLBACK_NAME },
                                    entries = NameGenerator.parseEntries(
                                        entriesState.text.toString(),
                                    ),
                                ),
                            )
                        },
                    ) { Text("保存") }
                }
                HorizontalDivider(modifier = Modifier.padding(top = 8.dp))
                BasicTextField(
                    state = entriesState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(16.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    lineLimits = TextFieldLineLimits.MultiLine(
                        minHeightInLines = 10,
                        maxHeightInLines = 40,
                    ),
                    decorator = TextFieldDecorator { innerTextField ->
                        if (entriesState.text.isEmpty()) {
                            Text(
                                text = "用「、」分隔词条",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        innerTextField()
                    },
                )
            }
        }
    }
}