package com.voicetyping.app.feature.board

import com.voicetyping.app.data.BoardDocument
import com.voicetyping.app.data.BoardEdge
import com.voicetyping.app.data.BoardNode
import com.voicetyping.app.data.BoardOps
import com.voicetyping.app.data.OutlineDoc
import com.voicetyping.app.data.OutlineNode

/**
 * 大纲树 -> 白板树形布局。
 *
 * 自底向上测宽、逐层定高、自顶向下摆放，兄弟节点水平排列并居中于父节点。
 * 全部为纯函数，不触碰文件系统，方便后续换布局算法。
 */
object BoardLayout {

    const val SIBLING_GAP = 28f
    const val LEVEL_GAP = 48f
    const val PADDING = 48f
    const val MIN_WIDTH = 120f
    const val MAX_WIDTH = 240f
    const val MIN_HEIGHT = 36f

    /** 大纲节点投影成白板节点时加的前缀，避免与手工节点 ID 冲突 */
    const val GRAPH_ID_PREFIX = "on_"

    /** 投影连线的 ID 前缀 */
    const val EDGE_ID_PREFIX = "oe_"

    private class Item(
        val id: String,
        val text: String,
        val children: List<Item>,
        val existing: BoardNode?,
    ) {
        var width: Float = MIN_WIDTH
        var height: Float = MIN_HEIGHT
        var x: Float = 0f
        var y: Float = 0f
    }

    /** 按大纲生成一份新的白板文档 */
    fun fromOutline(
        outline: OutlineDoc,
        title: String,
        docId: String = "outline_board",
        fontSizeSp: Float = 14f,
    ): BoardDocument {
        val now = System.currentTimeMillis()
        val roots = outline.nodes.map { toItem(it) }
        if (roots.isEmpty()) {
            return BoardDocument(id = docId, title = title, createdAt = now, updatedAt = now)
        }
        val laid = layout(roots, fontSizeSp)
        return laid.copy(
            id = docId,
            title = title,
            kind = BoardDocument.KIND_WHITEBOARD,
            createdAt = now,
            updatedAt = now,
        )
    }

    /** 保留节点内容与连线，只重算位置与尺寸 */
    fun autoArrange(doc: BoardDocument, fontSizeSp: Float = 14f): BoardDocument {
        if (doc.nodes.isEmpty()) return doc
        val byId = doc.nodes.associateBy { it.id }
        val childrenMap: Map<String?, List<BoardNode>> = doc.nodes.groupBy { node ->
            node.parentId?.takeIf { byId.containsKey(it) }
        }
        val roots = childrenMap[null].orEmpty()
        if (roots.isEmpty()) return doc

        fun build(node: BoardNode): Item = Item(
            id = node.id,
            text = node.text,
            children = childrenMap[node.id].orEmpty().map { build(it) },
            existing = node,
        )

        val items = roots.map { build(it) }
        val arranged = layout(items, fontSizeSp)
        val placed = arranged.nodes.associateBy { it.id }
        val nodes = doc.nodes.map { node ->
            val position = placed[node.id] ?: return@map node
            node.copy(
                x = position.x,
                y = position.y,
                width = position.width,
                height = position.height,
            )
        }
        return doc.copy(nodes = nodes, updatedAt = System.currentTimeMillis())
    }

    private fun toItem(node: OutlineNode): Item = Item(
        id = GRAPH_ID_PREFIX + node.id,
        text = node.text.ifBlank { "未命名主题" },
        children = node.children.map { toItem(it) },
        existing = null,
    )

    private fun layout(roots: List<Item>, fontSizeSp: Float): BoardDocument {
        roots.forEach { measure(it, fontSizeSp) }

        val levelHeights = sortedMapOf<Int, Float>()
        fun collect(item: Item, depth: Int) {
            val current = levelHeights[depth]
            levelHeights[depth] = if (current == null) item.height else maxOf(current, item.height)
            item.children.forEach { collect(it, depth + 1) }
        }
        roots.forEach { collect(it, 0) }

        val levelTops = HashMap<Int, Float>()
        var cursorY = PADDING
        levelHeights.forEach { (depth, height) ->
            levelTops[depth] = cursorY
            cursorY += height + LEVEL_GAP
        }

        var cursorX = PADDING
        roots.forEach { root ->
            place(root, 0, cursorX, levelTops)
            cursorX += root.width + SIBLING_GAP
        }

        val nodes = ArrayList<BoardNode>()
        val edges = ArrayList<BoardEdge>()

        fun emit(item: Item, parentId: String?) {
            val existing = item.existing
            nodes += BoardNode(
                id = item.id,
                text = existing?.text ?: item.text,
                x = item.x,
                y = item.y,
                width = item.width,
                height = item.height,
                colorHex = existing?.colorHex.orEmpty(),
                parentId = parentId,
                detail = existing?.detail.orEmpty(),
                area = existing?.area ?: false,
            )
            item.children.forEach { child ->
                edges += BoardEdge(
                    id = EDGE_ID_PREFIX + item.id + "_" + child.id,
                    fromId = item.id,
                    toId = child.id,
                )
                emit(child, item.id)
            }
        }
        roots.forEach { emit(it, null) }

        return BoardDocument(id = "", nodes = nodes, edges = edges)
    }

    private fun measure(item: Item, fontSizeSp: Float) {
        item.children.forEach { measure(it, fontSizeSp) }
        val own = BoardOps.estimateWidth(item.text, fontSizeSp).coerceIn(MIN_WIDTH, MAX_WIDTH)
        val childrenWidth = if (item.children.isEmpty()) {
            0f
        } else {
            item.children.sumOf { it.width.toDouble() }.toFloat() + SIBLING_GAP * (item.children.size - 1)
        }
        item.width = maxOf(own, childrenWidth)
        item.height = BoardOps.estimateHeight(item.text, item.width, fontSizeSp)
    }

    private fun place(item: Item, depth: Int, left: Float, levelTops: Map<Int, Float>) {
        item.x = left
        item.y = levelTops[depth] ?: PADDING
        if (item.children.isEmpty()) return
        val childrenWidth = item.children.sumOf { it.width.toDouble() }.toFloat() +
            SIBLING_GAP * (item.children.size - 1)
        var childX = left + (item.width - childrenWidth) / 2f
        item.children.forEach { child ->
            place(child, depth + 1, childX, levelTops)
            childX += child.width + SIBLING_GAP
        }
    }
}