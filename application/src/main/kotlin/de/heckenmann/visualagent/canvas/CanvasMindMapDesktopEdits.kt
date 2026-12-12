package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.model.CanvasMindMap
import de.heckenmann.visualagent.model.CanvasMindMapAction
import de.heckenmann.visualagent.model.CanvasMindMapCommand
import de.heckenmann.visualagent.model.CanvasMindMapNode
import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.protocol.CanvasFigureTransform

internal fun InMemoryCanvasService.moveCanvasFigure(
    index: Int,
    deltaX: Double,
    deltaY: Double,
): CanvasSnapshot =
    synchronized(lock) {
        val figure = requireFigure(index)
        if (figure.mindMapId != null && figure.mindMapRole == "node-card") {
            return@synchronized applyMindMapDesktopEdit(
                CanvasEdit(
                    revision = revision,
                    selection = setOf(index),
                    transforms =
                        listOf(
                            CanvasFigureTransform(index, figure.x + deltaX, figure.y + deltaY, figure.width, figure.height),
                        ),
                ),
            )
        }
        figures[index] = figure.copy(x = figure.x + deltaX, y = figure.y + deltaY)
        selectedFigureIndices.clear()
        selectedFigureIndices.add(index)
        persistMutation()
    }

internal fun InMemoryCanvasService.resizeCanvasFigure(
    index: Int,
    width: Double,
    height: Double,
): CanvasSnapshot =
    synchronized(lock) {
        val figure = requireFigure(index)
        if (figure.mindMapId != null && figure.mindMapRole == "node-card") {
            applyMindMap(
                CanvasMindMapCommand(
                    action = CanvasMindMapAction.UPDATE_NODE,
                    mapId = figure.mindMapId,
                    nodeId = figure.mindMapNodeId,
                    widthOverride = width.coerceIn(144.0, 260.0),
                    heightOverride = height.coerceIn(InMemoryCanvasService.MIN_FIGURE_SIZE, 1_000.0),
                ),
            )
            selectedFigureIndices.clear()
            figures.filter { it.mindMapNodeId == figure.mindMapNodeId && it.mindMapRole != "connector" }.forEach {
                selectedFigureIndices += it.index
            }
            return@synchronized persistMutation()
        }
        figures[index] =
            figure.resized(
                width.coerceAtLeast(InMemoryCanvasService.MIN_FIGURE_SIZE),
                height.coerceAtLeast(InMemoryCanvasService.MIN_FIGURE_SIZE),
            )
        selectedFigureIndices.clear()
        selectedFigureIndices.add(index)
        persistMutation()
    }

internal fun InMemoryCanvasService.deleteCanvasSelection(): CanvasSnapshot {
    val selectedNodes =
        selectedFigureIndices
            .mapNotNull { figures.getOrNull(it) }
            .filter { it.mindMapId != null && it.mindMapNodeId != null && it.mindMapRole != "connector" }
            .groupBy(CanvasFigureSnapshot::mindMapId)
            .mapValues { (_, figures) -> figures.mapNotNullTo(linkedSetOf(), CanvasFigureSnapshot::mindMapNodeId) }
    val remainingOrdinary = figures.filter { it.mindMapId == null && it.index !in selectedFigureIndices }
    figures.clear()
    figures.addAll(remainingOrdinary.mapIndexed { index, figure -> figure.copy(index = index) })
    val updatedMaps =
        mindMaps.mapNotNull { map ->
            val removedRoots = selectedNodes[map.id].orEmpty()
            if (map.rootNodeId in removedRoots) return@mapNotNull null
            val removed = removedRoots.flatMapTo(linkedSetOf(), map::descendants)
            if (removed.isEmpty()) return@mapNotNull map
            val remaining = map.nodes.filterNot { it.id in removed }.toMutableList()
            remaining.mapNotNull(CanvasMindMapNode::parentId).distinct().forEach { parent -> normalizeChildren(remaining, parent) }
            normalizeMindMapBranches(remaining, map.rootNodeId)
            map.copy(nodes = remaining)
        }
    mindMaps.clear()
    mindMaps.addAll(updatedMaps)
    rebuildMindMapFigures()
    selectedFigureIndices.clear()
    return persistMutation()
}

internal fun InMemoryCanvasService.applyMindMapDesktopEdit(edit: CanvasEdit): CanvasSnapshot {
    if (edit.deleteSelection) {
        selectedFigureIndices.clear()
        selectedFigureIndices.addAll(edit.selection)
        return deleteCanvasSelection()
    }
    val before = toSnapshot()
    val after = before.applyDesktopEdit(edit)
    val selectedMapNodes =
        edit.selection
            .mapNotNull { before.figures.getOrNull(it) }
            .filter { it.mindMapId != null && it.mindMapNodeId != null && it.mindMapRole != "connector" }
            .mapNotNull { figure -> figure.mindMapId?.let { it to requireNotNull(figure.mindMapNodeId) } }
            .toSet()
    val nextMaps = mindMaps.toMutableList()
    edit.transforms.forEach { transform ->
        val original = before.figures.getOrNull(transform.index) ?: return@forEach
        if (original.mindMapRole != "node-card") return@forEach
        val mapId = original.mindMapId ?: return@forEach
        val nodeId = original.mindMapNodeId ?: return@forEach
        val moved = after.figures[transform.index]
        val centerX = moved.x + moved.width / 2.0
        val centerY = moved.y + moved.height / 2.0
        val target =
            after.figures.asReversed().firstOrNull { candidate ->
                candidate.mindMapId == mapId &&
                    candidate.mindMapRole == "node-card" &&
                    candidate.mindMapNodeId != nodeId &&
                    candidate.contains(centerX, centerY)
            }
        val mapIndex = nextMaps.indexOfFirst { it.id == mapId }
        if (mapIndex < 0) return@forEach
        val map = nextMaps[mapIndex]
        val movingNode = map.nodes.first { it.id == nodeId }
        nextMaps[mapIndex] =
            if (target == null || movingNode.id == map.rootNodeId) {
                val deltaX = moved.x - original.x
                val deltaY = moved.y - original.y
                map.copy(
                    nodes =
                        map.nodes.map { node ->
                            if (movingNode.id == map.rootNodeId || node.id == nodeId) {
                                node.copy(offsetX = node.offsetX + deltaX, offsetY = node.offsetY + deltaY)
                            } else {
                                node
                            }
                        },
                )
            } else {
                val targetNode = map.nodes.first { it.id == target.mindMapNodeId }
                val isSiblingDrop = movingNode.parentId != null && movingNode.parentId == targetNode.parentId
                val parentId = if (isSiblingDrop) targetNode.parentId else targetNode.id
                val beforeNodeId =
                    if (isSiblingDrop) {
                        map.siblingDropPosition(
                            movingNode,
                            targetNode,
                            centerY,
                            target.y + target.height / 2.0,
                        )
                    } else {
                        null
                    }
                map.reparent(movingNode, requireNotNull(parentId), beforeNodeId)
            }
    }
    nextMaps.forEach(CanvasMindMap::validate)
    val ordinaryFigures = after.figures.filter { it.mindMapId == null }.mapIndexed { index, figure -> figure.copy(index = index) }
    val changed = nextMaps != mindMaps || ordinaryFigures != figures.filter { it.mindMapId == null }
    figures.clear()
    figures.addAll(ordinaryFigures)
    mindMaps.clear()
    mindMaps.addAll(nextMaps)
    rebuildMindMapFigures()
    selectedFigureIndices.clear()
    after.selectedFigureIndices.filterTo(selectedFigureIndices) { after.figures.getOrNull(it)?.mindMapId == null }
    selectedMapNodes.forEach { (mapId, nodeId) ->
        figures.filter { it.mindMapId == mapId && it.mindMapNodeId == nodeId && it.mindMapRole != "connector" }.forEach {
            selectedFigureIndices += it.index
        }
    }
    return if (changed) persistMutation() else toSnapshot()
}

private fun CanvasMindMap.siblingDropPosition(
    moving: CanvasMindMapNode,
    target: CanvasMindMapNode,
    centerY: Double,
    targetCenterY: Double,
): String? {
    val siblings = nodes.filter { it.parentId == target.parentId && it.id != moving.id }.sortedBy(CanvasMindMapNode::order)
    val targetIndex = siblings.indexOfFirst { it.id == target.id }
    if (centerY <= targetCenterY) return target.id
    return siblings.getOrNull(targetIndex + 1)?.id
}
