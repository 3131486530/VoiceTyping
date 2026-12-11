package com.voicetyping.app.feature.bookshelf

import android.app.Application
import android.net.Uri
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.voicetyping.app.BuildConfig
import com.voicetyping.app.data.BookGroup
import com.voicetyping.app.data.BookMeta
import com.voicetyping.app.data.BookStore
import com.voicetyping.app.data.GroupStore
import com.voicetyping.app.data.update.UpdateChecker
import com.voicetyping.app.data.update.UpdateException
import com.voicetyping.app.data.update.UpdateInfo
import com.voicetyping.app.data.update.UpdateStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 静默检查间隔：同一天内多次进出书架不重复请求。 */
private const val SILENT_CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L

/** 分组筛选里「未分组」的占位 id，不会与真实分组 id 冲突。 */
const val GROUP_UNGROUPED = "__ungrouped__"

class BookshelfViewModel(app: Application) : AndroidViewModel(app) {

    private val store = BookStore(app)
    private val groupStore = GroupStore(app)
    private val updateStore = UpdateStore(app)
    private val updateChecker = UpdateChecker()

    private val _books = MutableStateFlow<List<BookMeta>>(emptyList())
    val books: StateFlow<List<BookMeta>> = _books.asStateFlow()

    private val _groups = MutableStateFlow<List<BookGroup>>(emptyList())
    val groups: StateFlow<List<BookGroup>> = _groups.asStateFlow()

    /** 当前筛选的分组：null = 全部，GROUP_UNGROUPED = 未分组，其余为分组 id。 */
    private val _selectedGroup = MutableStateFlow<String?>(null)
    val selectedGroup: StateFlow<String?> = _selectedGroup.asStateFlow()

    /** 按当前筛选过滤后的书目，供列表直接渲染。 */
    val visibleBooks: StateFlow<List<BookMeta>> =
        combine(_books, _selectedGroup) { books, group ->
            when (group) {
                null -> books
                GROUP_UNGROUPED -> books.filter { it.groupId == null }
                else -> books.filter { it.groupId == group }
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** 后台检查到的新版本；用户忽略过的版本不再出现。 */
    private val _updateAvailable = MutableStateFlow<UpdateInfo?>(null)
    val updateAvailable: StateFlow<UpdateInfo?> = _updateAvailable.asStateFlow()

    /** 进入书架时的静默检查：受开关与时间间隔约束，失败不打扰用户。 */
    fun checkUpdateSilently() {
        if (!updateStore.shouldCheckSilently(System.currentTimeMillis(), SILENT_CHECK_INTERVAL_MS)) {
            return
        }
        viewModelScope.launch {
            try {
                val result = updateChecker.check(BuildConfig.VERSION_NAME)
                updateStore.markChecked(System.currentTimeMillis())
                val latest = result.latest
                if (result.hasUpdate && latest.version != updateStore.ignoredVersion) {
                    _updateAvailable.value = latest
                }
            } catch (error: UpdateException) {
                Log.d("Bookshelf", "更新检查失败：${error.message}")
            } catch (error: Exception) {
                Log.d("Bookshelf", "更新检查异常：${error.message}")
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            loadLibrary()
            _loading.value = false
        }
    }

    fun selectGroup(groupId: String?) {
        _selectedGroup.value = groupId
    }

    fun createGroup(name: String) {
        viewModelScope.launch {
            val group = runCatching { groupStore.create(name) }.getOrNull()
            if (group == null) {
                _message.value = "分组名为空或已存在"
                return@launch
            }
            _groups.value = runCatching { groupStore.list() }.getOrElse { _groups.value }
            _selectedGroup.value = group.id
            _message.value = "已新建分组「${group.name}」"
        }
    }

    fun renameGroup(groupId: String, name: String) {
        viewModelScope.launch {
            val ok = runCatching { groupStore.rename(groupId, name) }.getOrDefault(false)
            if (!ok) {
                _message.value = "改名失败：分组名为空或已存在"
                return@launch
            }
            _groups.value = runCatching { groupStore.list() }.getOrElse { _groups.value }
            _message.value = "分组已改名"
        }
    }

    /** 删除分组：只清分组与关联，作品本身保留并移回未分组。 */
    fun removeGroup(group: BookGroup) {
        viewModelScope.launch {
            val ok = runCatching { groupStore.remove(group.id) }.getOrDefault(false)
            if (!ok) {
                _message.value = "删除分组失败"
                return@launch
            }
            try {
                store.clearGroup(group.id)
            } catch (error: Exception) {
                Log.d("Bookshelf", "清理分组关联失败：${error.message}")
            }
            if (_selectedGroup.value == group.id) {
                _selectedGroup.value = null
            }
            loadLibrary()
            _message.value = "已删除分组「${group.name}」，作品移回未分组"
        }
    }

    /**
     * 保存封面：原始图片字节直接落进书目录，静态图与动态图（GIF / 动图 WebP）走同一条路径，
     * 不做转码，动画特性由渲染端按文件内容判断。
     */
    fun saveCover(bookId: String, uri: Uri) {
        viewModelScope.launch {
            val loaded = runCatching { readImage(uri) }.getOrNull()
            if (loaded == null) {
                _message.value = "读取所选图片失败"
                return@launch
            }
            val ok = runCatching {
                store.saveCover(bookId, loaded.first, loaded.second)
            }.getOrDefault(false)
            if (!ok) {
                _message.value = "封面保存失败"
                return@launch
            }
            _books.value = runCatching { store.listBooks() }.getOrElse { _books.value }
            _message.value = "封面已更新"
        }
    }

    /** 读出图片原始字节与扩展名：扩展名优先取 MIME，退化为文件名后缀。 */
    private fun readImage(uri: Uri): Pair<ByteArray, String>? {
        val resolver = getApplication<Application>().contentResolver
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (bytes.isEmpty()) return null
        val fromMime = resolver.getType(uri)
            ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
        val fromName = uri.lastPathSegment?.substringAfterLast('.', "").orEmpty()
        val extension = fromMime ?: fromName.ifBlank { "img" }
        return bytes to extension
    }

    fun removeCover(bookId: String) {
        viewModelScope.launch {
            val ok = runCatching { store.clearCover(bookId) }.getOrDefault(false)
            if (!ok) {
                _message.value = "移除封面失败"
                return@launch
            }
            _books.value = runCatching { store.listBooks() }.getOrElse { _books.value }
            _message.value = "已移除封面"
        }
    }

    /** 封面绝对路径；没有封面时返回 null。 */
    fun coverPath(bookId: String, coverFile: String?): String? = store.coverPath(bookId, coverFile)

    fun moveBook(bookId: String, groupId: String?) {
        viewModelScope.launch {
            val ok = runCatching { store.setGroup(bookId, groupId) }.getOrDefault(false)
            if (!ok) {
                _message.value = "移动分组失败"
                return@launch
            }
            _books.value = runCatching { store.listBooks() }.getOrElse { _books.value }
            val name = groupId
                ?.let { id -> _groups.value.firstOrNull { it.id == id }?.name }
                ?: "未分组"
            _message.value = "已移动到「$name」"
        }
    }

    /** 批量移入回收站，逐部处理，失败计入提示。 */
    fun trashBooks(bookIds: List<String>) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch {
            var failed = 0
            bookIds.forEach { id ->
                val ok = runCatching { store.trashBook(id) }.getOrDefault(false)
                if (!ok) failed++
            }
            loadLibrary()
            _message.value = if (failed == 0) {
                "已把 ${bookIds.size} 部作品移入回收站"
            } else {
                "${bookIds.size - failed} 部已移入回收站，$failed 部失败"
            }
        }
    }

    /** 批量移动到分组；groupId 为 null 表示移回未分组。 */
    fun moveBooks(bookIds: List<String>, groupId: String?) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch {
            var failed = 0
            bookIds.forEach { id ->
                val ok = runCatching { store.setGroup(id, groupId) }.getOrDefault(false)
                if (!ok) failed++
            }
            _books.value = runCatching { store.listBooks() }.getOrElse { _books.value }
            val name = groupId
                ?.let { id -> _groups.value.firstOrNull { it.id == id }?.name }
                ?: "未分组"
            _message.value = if (failed == 0) {
                "已移动 ${bookIds.size} 部作品到「$name」"
            } else {
                "${bookIds.size - failed} 部已移动，$failed 部失败"
            }
        }
    }

    fun createBook(title: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val index = runCatching { store.createBook(title) }.getOrNull()
            if (index == null) {
                _message.value = "新建作品失败"
                return@launch
            }
            _books.value = runCatching { store.listBooks() }.getOrElse { _books.value }
            onCreated(index.book.id)
        }
    }

    fun renameBook(bookId: String, title: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            runCatching { store.renameBook(bookId, title) }
                .onSuccess { _books.value = store.listBooks() }
                .onFailure { _message.value = "重命名失败" }
        }
    }

    fun trashBook(bookId: String) {
        viewModelScope.launch {
            val ok = runCatching { store.trashBook(bookId) }.getOrDefault(false)
            if (ok) {
                _books.value = runCatching { store.listBooks() }.getOrElse { _books.value }
                _message.value = "已移入回收站"
            } else {
                _message.value = "移入回收站失败"
            }
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    /** 书目与分组一起刷新，顺带清理已失效的分组筛选。 */
    private suspend fun loadLibrary() {
        _books.value = runCatching { store.listBooks() }.getOrElse {
            _message.value = "书库读取失败"
            emptyList()
        }
        _groups.value = runCatching { groupStore.list() }.getOrElse { _groups.value }
        val selected = _selectedGroup.value
        if (selected != null && selected != GROUP_UNGROUPED &&
            _groups.value.none { it.id == selected }
        ) {
            _selectedGroup.value = null
        }
    }
}