package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.model.CanvasMindMap
import de.heckenmann.visualagent.model.CanvasMindMapNode

private val mindMapBranchColors = listOf("#bfdbfe", "#ddd6fe", "#bbf7d0", "#fde68a", "#fecaca", "#a5f3fc")

internal fun CanvasMindMap.toFigures(): List<CanvasFigureSnapshot> {
    val bounds = CanvasMindMapLayout.layout(this)
    val visibleNodes = nodes.filter { it.id in bounds }.associateBy(CanvasMindMapNode::id)
    val depthById =
        visibleNodes.values.associate { node ->
            node.id to generateSequence(node) { current -> current.parentId?.let(visibleNodes::get) }.count() - 1
        }
    val output = mutableListOf<CanvasFigureSnapshot>()
    visibleNodes.values.sortedBy { depthById[it.id] }.forEach { node ->
        node.parentId?.let(visibleNodes::get)?.let { parent -> output += connector(parent, node, bounds) }
    }
    visibleNodes.values.sortedWith(compareBy<CanvasMindMapNode> { depthById[it.id] }.thenBy(CanvasMindMapNode::order)).forEach { node ->
        val nodeBounds = bounds.getValue(node.id)
        val fill = node.style ?: if (node.parentId == null) "#1d4ed8" else mindMapBranchColors[node.branch.mod(mindMapBranchColors.size)]
        output +=
            CanvasFigureSnapshot(
                index = output.size,
                type = "rectangle",
                x = nodeBounds.x,
                y = nodeBounds.y,
                width = nodeBounds.width,
                height = nodeBounds.height,
                color = fill,
                strokeColor = "#334155",
                strokeWidth = 2.0,
                mindMapId = id,
                mindMapNodeId = node.id,
                mindMapRole = "node-card",
            )
        output +=
            CanvasFigureSnapshot(
                index = output.size,
                type = "text",
                x = nodeBounds.x + 14,
                y = nodeBounds.y + 8,
                width = nodeBounds.width - 28,
                height = nodeBounds.height - 16,
                content =
                    listOfNotNull(
                        if (node.collapsed) "▸" else null,
                        node.marker?.takeIf(String::isNotBlank),
                        node.text,
                    ).joinToString("  "),
                color = if (node.parentId == null) "#ffffff" else "#172033",
                mindMapId = id,
                mindMapNodeId = node.id,
                mindMapRole = "node-label",
            )
    }
    return output
}

private fun CanvasMindMap.connector(
    parent: CanvasMindMapNode,
    child: CanvasMindMapNode,
    bounds: Map<String, CanvasMindMapNodeBounds>,
): CanvasFigureSnapshot {
    val from = bounds.getValue(parent.id)
    val to = bounds.getValue(child.id)
    val startX = if (to.x > from.x) from.x + from.width else from.x
    val endX = if (to.x > from.x) to.x else to.x + to.width
    val startY = from.y + from.height / 2
    val endY = to.y + to.height / 2
    val middleX = (startX + endX) / 2
    val points = listOf(CanvasPoint(startX, startY), CanvasPoint(middleX, startY), CanvasPoint(middleX, endY), CanvasPoint(endX, endY))
    val minX = points.minOf(CanvasPoint::x)
    val minY = points.minOf(CanvasPoint::y)
    return CanvasFigureSnapshot(
        index = 0,
        type = "stroke",
        x = minX,
        y = minY,
        width = (points.maxOf(CanvasPoint::x) - minX).coerceAtLeast(1.0),
        height = (points.maxOf(CanvasPoint::y) - minY).coerceAtLeast(1.0),
        color = "#64748b",
        strokeWidth = 2.0,
        points = points.map { CanvasPoint(it.x - minX, it.y - minY) },
        mindMapId = id,
        mindMapNodeId = child.id,
        mindMapRole = "connector",
    )
}
