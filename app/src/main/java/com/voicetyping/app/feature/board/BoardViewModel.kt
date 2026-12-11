package com.voicetyping.app.feature.board

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.voicetyping.app.data.BoardDocument
import com.voicetyping.app.data.BoardEdge
import com.voicetyping.app.data.BoardNode
import com.voicetyping.app.data.BoardOps
import com.voicetyping.app.data.BoardStore
import com.voicetyping.app.data.OutlineStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 白板画布状态。
 *
 * 所有结构变更都先改内存态再防抖落盘，避免拖动过程中频繁写文件。
 */
class BoardViewModel(
    app: Application,
    private val bookId: String,
    private val docId: String,
) : AndroidViewModel(app) {

    private val store = BoardStore(app)
    private val outlineStore = OutlineStore(app)
    val settings = BoardSettingsStore(app)

    private val _doc = MutableStateFlow<BoardDocument?>(null)
    val doc: StateFlow<BoardDocument?> = _doc.asStateFlow()

    private val _selectedId = MutableStateFlow<String?>(null)
    val selectedId: StateFlow<String?> = _selectedId.asStateFlow()

    private val _linkFrom = MutableStateFlow<String?>(null)
    val linkFrom: StateFlow<String?> = _linkFrom.asStateFlow()

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var saveJob: Job? = null
    private var lastSaved: String = ""

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _loading.value = true
            val loaded = store.load(bookId, docId) ?: BoardOps.emptyDocument().copy(id = docId)
            _doc.value = loaded
            lastSaved = loaded.toString()
            _loading.value = false
        }
    }

    fun consumeMessage() {
        _message.value = null
    }

    fun notify(text: String) {
        _message.value = text
    }

    /** 从当前大纲重建整张白板（覆盖现有节点与连线） */
    fun rebuildFromOutline() {
        viewModelScope.launch {
            val outline = outlineStore.load(bookId)
            if (outline.nodes.isEmpty()) {
                _message.value = "大纲还是空的，先去大纲页写几条"
                return@launch
            }
            val current = _doc.value ?: return@launch
            val projected = BoardLayout.fromOutline(
                outline = outline,
                title = current.title,
                docId = current.id,
                fontSizeSp = settings.fontSizeSp,
            )
            _doc.value = projected.copy(
                createdAt = current.createdAt,
                updatedAt = System.currentTimeMillis(),
            )
            _selectedId.value = null
            scheduleSave()
            _message.value = "已按大纲重新生成"
        }
    }

    fun autoArrange() {
        val current = _doc.value ?: return
        if (current.nodes.isEmpty()) {
            _message.value = "画布还是空的"
            return
        }
        _doc.value = BoardLayout.autoArrange(current, settings.fontSizeSp)
        scheduleSave()
        _message.value = "已重新排列"
    }

    fun addNode(logicalX: Float, logicalY: Float) {
        val current = _doc.value ?: return
        if (current.nodes.size >= BoardOps.SOFT_NODE_LIMIT) {
            _message.value = "节点已达 ${BoardOps.SOFT_NODE_LIMIT} 个，建议拆成多张白板"
        }
        val node = BoardNode(
            id = BoardOps.newNodeId(),
            text = "",
            x = logicalX,
            y = logicalY,
            width = 150f,
            height = 36f,
        )
        _doc.value = current.copy(
            nodes = current.nodes + node,
            updatedAt = System.currentTimeMillis(),
        )
        _selectedId.value = node.id
        scheduleSave()
    }

    fun moveNode(id: String, dx: Float, dy: Float) {
        val current = _doc.value ?: return
        _doc.value = current.copy(
            nodes = current.nodes.map {
                if (it.id == id) it.copy(x = it.x + dx, y = it.y + dy) else it
            },
            updatedAt = System.currentTimeMillis(),
        )
        scheduleSave()
    }

    fun updateText(id: String, text: String) {
        val current = _doc.value ?: return
        _doc.value = current.copy(
            nodes = current.nodes.map { node ->
                if (node.id != id) {
                    node
                } else {
                    val width = node.width.coerceAtLeast(120f)
                    node.copy(
                        text = text,
                        width = width,
                        height = BoardOps.estimateHeight(text, width, settings.fontSizeSp),
                    )
                }
            },
            updatedAt = System.currentTimeMillis(),
        )
        scheduleSave()
    }

    fun updateDetail(id: String, detail: String) {
        val current = _doc.value ?: return
        _doc.value = current.copy(
            nodes = current.nodes.map { if (it.id == id) it.copy(detail = detail) else it },
            updatedAt = System.currentTimeMillis(),
        )
        scheduleSave()
    }

    fun toggleArea(id: String) {
        val current = _doc.value ?: return
        _doc.value = current.copy(
            nodes = current.nodes.map { if (it.id == id) it.copy(area = !it.area) else it },
            updatedAt = System.currentTimeMillis(),
        )
        scheduleSave()
    }

    fun select(id: String?) {
        _selectedId.value = id
        if (id == null) _linkFrom.value = null
    }

    fun startLink() {
        val id = _selectedId.value ?: run {
            _message.value = "先选中起点节点"
            return
        }
        _linkFrom.value = id
    }

    fun cancelLink() {
        _linkFrom.value = null
    }

    /** 连线模式下点击目标节点 */
    fun completeLink(targetId: String) {
        val from = _linkFrom.value ?: return
        if (from == targetId) {
            _message.value = "不能连到自己"
            return
        }
        val current = _doc.value ?: return
        val exists = current.edges.any { it.fromId == from && it.toId == targetId }
        if (exists) {
            _message.value = "这两个节点已经有连线了"
            _linkFrom.value = null
            return
        }
        val edge = BoardEdge(
            id = BoardOps.newEdgeId(),
            fromId = from,
            toId = targetId,
        )
        _doc.value = current.copy(
            edges = current.edges + edge,
            updatedAt = System.currentTimeMillis(),
        )
        _linkFrom.value = null
        _message.value = "已连线，可在底部编辑说明"
        scheduleSave()
    }

    fun updateEdgeLabel(edgeId: String, label: String) {
        val current = _doc.value ?: return
        _doc.value = current.copy(
            edges = current.edges.map { if (it.id == edgeId) it.copy(label = label) else it },
            updatedAt = System.currentTimeMillis(),
        )
        scheduleSave()
    }

    fun deleteEdgesOf(id: String) {
        val current = _doc.value ?: return
        val remain = current.edges.filterNot { it.fromId == id || it.toId == id }
        if (remain.size == current.edges.size) {
            _message.value = "该节点没有连线"
            return
        }
        _doc.value = current.copy(edges = remain, updatedAt = System.currentTimeMillis())
        scheduleSave()
        _message.value = "已删除相关连线"
    }

    fun deleteSelected() {
        val id = _selectedId.value ?: return
        val current = _doc.value ?: return
        _doc.value = current.copy(
            nodes = current.nodes.filterNot { it.id == id },
            edges = current.edges.filterNot { it.fromId == id || it.toId == id },
            updatedAt = System.currentTimeMillis(),
        )
        _selectedId.value = null
        _linkFrom.value = null
        scheduleSave()
    }

    fun rename(title: String) {
        val current = _doc.value ?: return
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        _doc.value = current.copy(title = trimmed, updatedAt = System.currentTimeMillis())
        scheduleSave()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            persistNow()
        }
    }

    fun persistNow() {
        val current = _doc.value ?: return
        val snapshot = current.toString()
        if (snapshot == lastSaved) return
        viewModelScope.launch {
            if (store.save(bookId, current)) {
                lastSaved = snapshot
            } else {
                _message.value = "保存失败，请检查存储空间"
            }
        }
    }

    override fun onCleared() {
        persistNow()
        super.onCleared()
    }

    companion object {
        private const val SAVE_DELAY_MS = 800L

        fun factory(bookId: String, docId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                BoardViewModel(app, bookId, docId)
            }
        }
    }
}