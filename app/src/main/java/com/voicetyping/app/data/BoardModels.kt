package com.voicetyping.app.data

import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** 白板 / 关系图上的一个节点（卡片） */
@Serializable
data class BoardNode(
    val id: String,
    val text: String = "",
    val x: Float = 0f,
    val y: Float = 0f,
    val width: Float = 150f,
    val height: Float = 56f,
    val colorHex: String = "",
    val parentId: String? = null,
    val detail: String = "",
    val area: Boolean = false,
)

/** 两个节点之间的有向连线 */
@Serializable
data class BoardEdge(
    val id: String,
    val fromId: String,
    val toId: String,
    val label: String = "",
)

/** 一份白板文档 */
@Serializable
data class BoardDocument(
    val id: String,
    val title: String = "",
    val kind: String = KIND_WHITEBOARD,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val nodes: List<BoardNode> = emptyList(),
    val edges: List<BoardEdge> = emptyList(),
) {
    fun node(id: String): BoardNode? = nodes.firstOrNull { it.id == id }

    fun edgesOf(nodeId: String): List<BoardEdge> =
        edges.filter { it.fromId == nodeId || it.toId == nodeId }

    fun childrenOf(parentId: String?): List<BoardNode> = nodes.filter { it.parentId == parentId }

    companion object {
        const val KIND_WHITEBOARD = "whiteboard"
        const val KIND_GRAPH = "graph"
        const val KIND_MAP = "map"
    }
}

/** 列表页展示用的轻量摘要，避免加载全部节点 */
data class BoardSummary(
    val id: String,
    val title: String,
    val nodeCount: Int,
    val updatedAt: Long,
)

object BoardOps {
    /** 单个白板的软节点上限，超过后仍可编辑但列表提示 */
    const val SOFT_NODE_LIMIT = 500

    private val stampFormat = SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA)

    fun newDocId(): String = UUID.randomUUID().toString().replace("-", "").take(12)

    fun newNodeId(): String = "n_" + UUID.randomUUID().toString().replace("-", "").take(10)

    fun newEdgeId(): String = "e_" + UUID.randomUUID().toString().replace("-", "").take(10)

    fun defaultTitle(): String = "白板 " + stampFormat.format(Date())

    fun emptyDocument(kind: String = BoardDocument.KIND_WHITEBOARD): BoardDocument {
        val now = System.currentTimeMillis()
        return BoardDocument(
            id = newDocId(),
            title = defaultTitle(),
            kind = kind,
            createdAt = now,
            updatedAt = now,
        )
    }

    /** 节点高度按文本行数与卡片宽度估算，保证连线锚点与卡片同高 */
    fun estimateHeight(text: String, width: Float, fontSizeSp: Float = 14f): Float {
        val usable = (width - 20f).coerceAtLeast(40f)
        val lines = wrapLineCount(text.ifBlank { " " }, usable, fontSizeSp)
        val height = lines * fontSizeSp * 1.43f + 12f + 2f
        return height.coerceAtLeast(36f)
    }

    /** 按字符宽度估算换行行数，中文按整字宽、ASCII 按 0.55 倍宽 */
    private fun wrapLineCount(text: String, usable: Float, fontSizeSp: Float): Int {
        var lines = 1
        var used = 0f
        for (ch in text) {
            if (ch == '\n') {
                lines += 1
                used = 0f
                continue
            }
            val w = if (ch.code < 0x2E80) fontSizeSp * 0.55f else fontSizeSp
            if (used + w > usable) {
                lines += 1
                used = w
            } else {
                used += w
            }
        }
        return lines
    }

    /** 按最长一行估算卡片宽度 */
    fun estimateWidth(text: String, fontSizeSp: Float = 14f): Float {
        val longest = text.split('\n').maxOfOrNull { line ->
            var w = 0f
            for (ch in line) w += if (ch.code < 0x2E80) fontSizeSp * 0.55f else fontSizeSp
            w
        } ?: 0f
        return (longest + 20f)
    }
}