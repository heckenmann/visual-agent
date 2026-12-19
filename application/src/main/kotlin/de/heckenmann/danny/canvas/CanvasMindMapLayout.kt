/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.canvas

import de.heckenmann.danny.model.CanvasMindMap
import de.heckenmann.danny.model.CanvasMindMapNode

/**
 * The positioned size and coordinates of a mind-map node.
 */
internal data class CanvasMindMapNodeBounds(
    /** Left edge of the positioned node in mind-map coordinates. */
    val x: Double,
    /** Top edge of the positioned node in mind-map coordinates. */
    val y: Double,
    /** Horizontal size used to place the node relative to its parent. */
    val width: Double,
    /** Vertical size used to center the node in its allotted subtree space. */
    val height: Double,
)

/** Deterministic, toolkit-neutral bidirectional tree layout shared by UI and model operations. */
internal object CanvasMindMapLayout {
    private const val MIN_NODE_WIDTH = 144.0
    private const val MAX_NODE_WIDTH = 260.0
    private const val TEXT_PADDING = 28.0
    private const val CHARACTER_WIDTH = 7.5
    private const val LINE_HEIGHT = 20.0
    private const val MIN_NODE_HEIGHT = 54.0
    private const val NODE_VERTICAL_GAP = 28.0
    private const val NODE_HORIZONTAL_GAP = 84.0

    fun layout(map: CanvasMindMap): Map<String, CanvasMindMapNodeBounds> {
        val nodes = map.nodes.associateBy(CanvasMindMapNode::id)
        val children = map.nodes.groupBy(CanvasMindMapNode::parentId).mapValues { (_, values) -> values.sortedBy(CanvasMindMapNode::order) }
        val visible = visibleNodes(map.rootNodeId, nodes, children)
        val dimensions =
            visible.associateWith { id ->
                val node = nodes.getValue(id)
                dimensions(node.text, node.widthOverride, node.heightOverride)
            }
        val subtreeHeights = visible.associateWith { id -> subtreeHeight(id, children, dimensions) }
        val root = nodes[map.rootNodeId] ?: return emptyMap()
        val rootSize = dimensions.getValue(root.id)
        val result =
            linkedMapOf(
                root.id to
                    CanvasMindMapNodeBounds(
                        -rootSize.width / 2.0 + root.offsetX,
                        -rootSize.height / 2.0 + root.offsetY,
                        rootSize.width,
                        rootSize.height,
                    ),
            )
        val rootChildren = children[root.id].orEmpty().filter { it.id in visible }
        rootChildren.forEachIndexed { index, child ->
            val direction = if (index % 2 == 0) 1.0 else -1.0
            val sideChildren = rootChildren.filterIndexed { childIndex, _ -> (childIndex % 2 == 0) == (index % 2 == 0) }
            val totalHeight =
                sideChildren.sumOf { subtreeHeights.getValue(it.id) } + NODE_VERTICAL_GAP * (sideChildren.size - 1).coerceAtLeast(0)
            val sideIndex = sideChildren.indexOfFirst { it.id == child.id }
            val precedingHeight = sideChildren.take(sideIndex).sumOf { subtreeHeights.getValue(it.id) + NODE_VERTICAL_GAP }
            val rootCenterY = result.getValue(root.id).y + rootSize.height / 2.0
            val top = rootCenterY - totalHeight / 2.0 + precedingHeight
            place(child.id, direction, top, nodes, children, dimensions, subtreeHeights, visible, result)
        }
        return result
    }

    private fun place(
        nodeId: String,
        direction: Double,
        subtreeTop: Double,
        nodes: Map<String, CanvasMindMapNode>,
        children: Map<String?, List<CanvasMindMapNode>>,
        dimensions: Map<String, CanvasMindMapNodeBounds>,
        subtreeHeights: Map<String, Double>,
        visible: Set<String>,
        result: MutableMap<String, CanvasMindMapNodeBounds>,
    ) {
        val node = nodes.getValue(nodeId)
        val size = dimensions.getValue(nodeId)
        val parentBounds = result.getValue(node.parentId!!)
        val x =
            if (direction > 0) {
                parentBounds.x + parentBounds.width + NODE_HORIZONTAL_GAP + node.offsetX
            } else {
                parentBounds.x - NODE_HORIZONTAL_GAP - size.width + node.offsetX
            }
        val top = subtreeTop + (subtreeHeights.getValue(nodeId) - size.height) / 2.0 + node.offsetY
        result[nodeId] = CanvasMindMapNodeBounds(x, top, size.width, size.height)
        val descendants = children[nodeId].orEmpty().filter { it.id in visible }
        if (descendants.isEmpty()) return
        val totalHeight = descendants.sumOf { subtreeHeights.getValue(it.id) } + NODE_VERTICAL_GAP * (descendants.size - 1).coerceAtLeast(0)
        var childTop = top + size.height / 2.0 - totalHeight / 2.0
        descendants.forEach { child ->
            place(child.id, direction, childTop, nodes, children, dimensions, subtreeHeights, visible, result)
            childTop += subtreeHeights.getValue(child.id) + NODE_VERTICAL_GAP
        }
        check(depth(nodeId, nodes) <= 32)
    }

    private fun visibleNodes(
        rootId: String,
        nodes: Map<String, CanvasMindMapNode>,
        children: Map<String?, List<CanvasMindMapNode>>,
    ): Set<String> {
        val result = linkedSetOf<String>()

        fun visit(id: String) {
            if (!result.add(id)) return
            val node = nodes[id]
            if (node?.collapsed != true) children[id].orEmpty().forEach { visit(it.id) }
        }
        visit(rootId)
        return result
    }

    private fun subtreeHeight(
        id: String,
        children: Map<String?, List<CanvasMindMapNode>>,
        dimensions: Map<String, CanvasMindMapNodeBounds>,
    ): Double {
        val own = dimensions.getValue(id).height
        val descendants = children[id].orEmpty().filter { it.id in dimensions }
        if (descendants.isEmpty()) return own
        val childrenHeight = descendants.sumOf { subtreeHeight(it.id, children, dimensions) } + NODE_VERTICAL_GAP * (descendants.size - 1)
        return maxOf(own, childrenHeight)
    }

    private fun dimensions(
        text: String,
        widthOverride: Double?,
        heightOverride: Double?,
    ): CanvasMindMapNodeBounds {
        val naturalWidth = (text.length.coerceAtMost(32) * CHARACTER_WIDTH + TEXT_PADDING).coerceIn(MIN_NODE_WIDTH, MAX_NODE_WIDTH)
        val width = widthOverride?.coerceIn(MIN_NODE_WIDTH, MAX_NODE_WIDTH) ?: naturalWidth
        val charactersPerLine = ((width - TEXT_PADDING) / CHARACTER_WIDTH).toInt().coerceAtLeast(1)
        val lines = text.length.coerceAtLeast(1).let { (it + charactersPerLine - 1) / charactersPerLine }
        return CanvasMindMapNodeBounds(
            0.0,
            0.0,
            width,
            maxOf(MIN_NODE_HEIGHT, heightOverride ?: lines * LINE_HEIGHT + 24.0),
        )
    }

    private fun depth(
        id: String,
        nodes: Map<String, CanvasMindMapNode>,
    ): Int {
        var current = nodes[id]
        var depth = 0
        while (current?.parentId != null) {
            depth++
            current = nodes[current.parentId]
        }
        return depth
    }
}
