package com.voicetyping.app.feature.outline

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.voicetyping.app.data.OutlineDoc
import com.voicetyping.app.data.OutlineNode
import com.voicetyping.app.data.OutlineOps
import com.voicetyping.app.data.OutlineRow
import com.voicetyping.app.data.OutlineStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 大纲页状态：
 * - 所有树操作都是纯函数替换，改完统一走防抖落盘
 * - 页面退出或切后台时立刻 flush，避免丢最后一笔输入
 */
class OutlineViewModel(app: Application, private val bookId: String) : AndroidViewModel(app) {
    private val store = OutlineStore(app)

    private val _doc = MutableStateFlow(OutlineOps.emptyDoc())
    val doc: StateFlow<OutlineDoc> = _doc.asStateFlow()

    val rows: StateFlow<List<OutlineRow>> = _doc
        .map { OutlineOps.flatten(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var saveJob: Job? = null
    private var lastSaved: String = ""

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            val loaded = store.load(bookId)
            lastSaved = loaded.toString()
            _doc.value = loaded
            _loading.value = false
        }
    }

    fun onTextChange(id: String, text: String) {
        val node = OutlineOps.find(_doc.value, id) ?: return
        if (node.text == text) return
        mutate { OutlineOps.update(it, id) { item -> item.copy(text = text) } }
    }

    /** 在指定节点后插入同级节点，返回新节点 id 供页面聚焦 */
    fun addSibling(afterId: String): String? {
        if (OutlineOps.find(_doc.value, afterId) == null) return null
        val node = OutlineNode(id = OutlineOps.newId())
        mutate { OutlineOps.insertAfter(it, afterId, node) }
        return node.id
    }

    /** 在指定节点下插入子节点，返回新节点 id 供页面聚焦 */
    fun addChild(parentId: String): String? {
        if (OutlineOps.find(_doc.value, parentId) == null) return null
        val node = OutlineNode(id = OutlineOps.newId())
        mutate { OutlineOps.insertChild(it, parentId, node) }
        return node.id
    }

    fun addTopLevel(): String {
        val node = OutlineNode(id = OutlineOps.newId())
        mutate { it.copy(nodes = it.nodes + node) }
        return node.id
    }

    fun deleteNode(id: String) {
        mutate { OutlineOps.delete(it, id) }
    }

    fun moveUp(id: String) {
        mutate { OutlineOps.move(it, id, -1) }
    }

    fun moveDown(id: String) {
        mutate { OutlineOps.move(it, id, 1) }
    }

    fun indent(id: String) {
        mutate { OutlineOps.indent(it, id) }
    }

    fun outdent(id: String) {
        mutate { OutlineOps.outdent(it, id) }
    }

    fun toggleExpanded(id: String) {
        mutate { OutlineOps.update(it, id) { node -> node.copy(expanded = !node.expanded) } }
    }

    fun cycleHeading(id: String) {
        mutate { OutlineOps.update(it, id) { node -> node.copy(headingLevel = OutlineOps.cycleHeading(node.headingLevel)) } }
    }

    fun setNote(id: String, note: String) {
        mutate { OutlineOps.update(it, id) { node -> node.copy(note = note) } }
    }

    fun consumeMessage() {
        _message.value = null
    }

    /** 页面退出或切后台时立刻写盘 */
    fun flushNow() {
        saveJob?.cancel()
        saveJob = null
        viewModelScope.launch { persist() }
    }

    private fun mutate(transform: (OutlineDoc) -> OutlineDoc) {
        val current = _doc.value
        val next = transform(current)
        if (next === current) return
        _doc.value = next
        scheduleSave()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            persist()
        }
    }

    private suspend fun persist() {
        val doc = _doc.value
        val signature = doc.toString()
        if (signature == lastSaved) return
        val failure = runCatching { store.save(bookId, doc) }.exceptionOrNull()
        if (failure != null) {
            _message.value = "大纲保存失败，请检查存储空间"
            return
        }
        lastSaved = signature
    }

    companion object {
        private const val SAVE_DELAY_MS = 600L

        fun factory(bookId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                OutlineViewModel(app, bookId)
            }
        }
    }
}