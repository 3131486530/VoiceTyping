package com.voicetyping.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * 大纲节点
 *
 * 层级由 children 表达；headingLevel 只影响字号，不参与缩进，
 * 与旧版 QuickWrite 的大纲语义保持一致。
 */
@Serializable
data class OutlineNode(
    val id: String,
    val text: String = "",
    val children: List<OutlineNode> = emptyList(),
    val expanded: Boolean = true,
    val headingLevel: Int = 0,
    val note: String = "",
)

/** 一本书的大纲文档，顶层可以有多个节点 */
@Serializable
data class OutlineDoc(
    val nodes: List<OutlineNode> = emptyList(),
)

/** 扁平化后用于列表渲染的一行 */
data class OutlineRow(
    val node: OutlineNode,
    val depth: Int,
    val parentId: String?,
    val hasChildren: Boolean,
)

/** 大纲树操作：全部为纯函数，返回新文档，便于状态回滚与比较 */
object OutlineOps {
    const val MAX_HEADING_LEVEL = 3

    fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(12)

    fun emptyDoc(): OutlineDoc = OutlineDoc(listOf(OutlineNode(id = newId())))

    fun flatten(doc: OutlineDoc): List<OutlineRow> {
        val rows = mutableListOf<OutlineRow>()
        fun visit(list: List<OutlineNode>, depth: Int, parentId: String?) {
            list.forEach { node ->
                rows += OutlineRow(
                    node = node,
                    depth = depth,
                    parentId = parentId,
                    hasChildren = node.children.isNotEmpty(),
                )
                if (node.expanded) visit(node.children, depth + 1, node.id)
            }
        }
        visit(doc.nodes, 0, null)
        return rows
    }

    fun find(doc: OutlineDoc, id: String): OutlineNode? =
        flatten(doc).firstOrNull { it.node.id == id }?.node

    fun update(doc: OutlineDoc, id: String, transform: (OutlineNode) -> OutlineNode): OutlineDoc {
        fun walk(list: List<OutlineNode>): List<OutlineNode> = list.map { node ->
            if (node.id == id) {
                transform(node)
            } else {
                val children = walk(node.children)
                if (children === node.children) node else node.copy(children = children)
            }
        }
        return doc.copy(nodes = walk(doc.nodes))
    }

    /** 摘除节点，返回摘除后的文档与被摘除的节点 */
    fun detach(doc: OutlineDoc, id: String): Pair<OutlineDoc, OutlineNode?> {
        var detached: OutlineNode? = null
        fun walk(list: List<OutlineNode>): List<OutlineNode> = list.mapNotNull { node ->
            if (node.id == id) {
                detached = node
                null
            } else {
                val children = walk(node.children)
                if (children === node.children) node else node.copy(children = children)
            }
        }
        return doc.copy(nodes = walk(doc.nodes)) to detached
    }

    fun insertChild(doc: OutlineDoc, parentId: String, node: OutlineNode): OutlineDoc =
        update(doc, parentId) { parent ->
            parent.copy(children = parent.children + node, expanded = true)
        }

    /** 在指定节点之后插入同级节点 */
    fun insertAfter(doc: OutlineDoc, siblingId: String, node: OutlineNode): OutlineDoc {
        fun walk(list: List<OutlineNode>): List<OutlineNode> {
            val index = list.indexOfFirst { it.id == siblingId }
            if (index >= 0) {
                val next = list.toMutableList()
                next.add(index + 1, node)
                return next
            }
            return list.map { item ->
                val children = walk(item.children)
                if (children === item.children) item else item.copy(children = children)
            }
        }
        return doc.copy(nodes = walk(doc.nodes))
    }

    /** 删除节点，删空后补一个空节点，保证页面始终可以继续输入 */
    fun delete(doc: OutlineDoc, id: String): OutlineDoc {
        val (rest, removed) = detach(doc, id)
        if (removed == null) return doc
        val nodes = rest.nodes
        if (nodes.isEmpty()) return emptyDoc()
        return rest
    }

    /** 同层上移或下移，越界时原样返回 */
    fun move(doc: OutlineDoc, id: String, offset: Int): OutlineDoc {
        fun walk(list: List<OutlineNode>): List<OutlineNode> {
            val index = list.indexOfFirst { it.id == id }
            if (index >= 0) {
                val target = index + offset
                if (target < 0 || target > list.lastIndex) return list
                val next = list.toMutableList()
                val node = next.removeAt(index)
                next.add(target, node)
                return next
            }
            return list.map { item ->
                val children = walk(item.children)
                if (children === item.children) item else item.copy(children = children)
            }
        }
        return doc.copy(nodes = walk(doc.nodes))
    }

    fun parentOf(doc: OutlineDoc, id: String): String? {
        fun walk(list: List<OutlineNode>, parentId: String?): String? {
            list.forEach { node ->
                if (node.id == id) return parentId
                val found = walk(node.children, node.id)
                if (found != null) return found
            }
            return null
        }
        return walk(doc.nodes, null)
    }

    fun previousSibling(doc: OutlineDoc, id: String): OutlineNode? {
        var result: OutlineNode? = null
        fun walk(list: List<OutlineNode>) {
            if (result != null) return
            val index = list.indexOfFirst { it.id == id }
            if (index > 0) {
                result = list[index - 1]
                return
            }
            if (index == 0) return
            list.forEach { walk(it.children) }
        }
        walk(doc.nodes)
        return result
    }

    /** 降一级：挂到前一个兄弟节点下面；没有前一个兄弟时保持不变 */
    fun indent(doc: OutlineDoc, id: String): OutlineDoc {
        val previous = previousSibling(doc, id) ?: return doc
        val (rest, node) = detach(doc, id)
        if (node == null) return doc
        return insertChild(rest, previous.id, node)
    }

    /** 升一级：变成父节点的后一个兄弟；已经是顶层时保持不变 */
    fun outdent(doc: OutlineDoc, id: String): OutlineDoc {
        val parentId = parentOf(doc, id) ?: return doc
        val (rest, node) = detach(doc, id)
        if (node == null) return doc
        return insertAfter(rest, parentId, node)
    }

    fun cycleHeading(level: Int): Int = (level + 1) % (MAX_HEADING_LEVEL + 1)
}

/**
 * 大纲存储：filesDir/library/<bookId>/outline.json
 *
 * 与 book.json 同目录，导出与云同步可以按书籍目录整体处理。
 */
class OutlineStore(context: Context) {
    private val root: File = File(context.filesDir, "library")
    private val lock = Mutex()
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun outlineFile(bookId: String): File = File(File(root, bookId), "outline.json")

    suspend fun load(bookId: String): OutlineDoc = withContext(Dispatchers.IO) {
        lock.withLock {
            val target = outlineFile(bookId)
            if (!target.isFile) return@withLock OutlineOps.emptyDoc()
            val text = runCatching { target.readText() }.getOrNull() ?: return@withLock OutlineOps.emptyDoc()
            val doc = runCatching { json.decodeFromString(OutlineDoc.serializer(), text) }.getOrNull()
            if (doc == null || doc.nodes.isEmpty()) OutlineOps.emptyDoc() else doc
        }
    }

    suspend fun save(bookId: String, doc: OutlineDoc) {
        withContext(Dispatchers.IO) {
            lock.withLock {
                writeAtomic(outlineFile(bookId), json.encodeToString(OutlineDoc.serializer(), doc))
            }
        }
    }

    private fun writeAtomic(target: File, text: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(text)
        if (target.exists() && !target.delete()) {
            tmp.delete()
            return
        }
        if (!tmp.renameTo(target)) {
            target.writeText(text)
            tmp.delete()
        }
    }
}