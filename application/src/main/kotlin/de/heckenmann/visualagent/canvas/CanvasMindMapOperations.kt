package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.model.CanvasMindMap
import de.heckenmann.visualagent.model.CanvasMindMapAction
import de.heckenmann.visualagent.model.CanvasMindMapCommand
import de.heckenmann.visualagent.model.CanvasMindMapNode
import de.heckenmann.visualagent.model.CanvasMindMapNodeInput
import de.heckenmann.visualagent.model.MAX_CANVAS_MIND_MAP_DEPTH
import de.heckenmann.visualagent.model.MAX_CANVAS_MIND_MAP_NODES
import java.util.UUID

private const val MAX_NODE_TEXT_LENGTH = 500
private const val MAX_NODE_NOTES_LENGTH = 4_000

internal fun InMemoryCanvasService.applyMindMap(command: CanvasMindMapCommand) {
    val selectedNodeId: String?
    val nextMaps = mindMaps.toMutableList()
    when (command.action) {
        CanvasMindMapAction.CREATE -> {
            val rootInput = requireNotNull(command.root) { "A root tree is required to create a mind map." }
            val nodes = flattenInput(rootInput)
            val root = nodes.first()
            nextMaps += CanvasMindMap(UUID.randomUUID().toString(), root.id, nodes)
            selectedNodeId = root.id
        }
        CanvasMindMapAction.CLEAR -> {
            nextMaps.clear()
            selectedNodeId = null
        }
        else -> {
            val mapIndex = nextMaps.indexOfFirst { it.id == command.resolveMapId(nextMaps) }
            require(mapIndex >= 0) { "Mind map not found." }
            val map = nextMaps[mapIndex]
            val changed = map.apply(command)
            if (changed.nodes.isEmpty()) nextMaps.removeAt(mapIndex) else nextMaps[mapIndex] = changed
            selectedNodeId =
                if (command.action == CanvasMindMapAction.ADD_CHILD || command.action == CanvasMindMapAction.ADD_SIBLING) {
                    changed.nodes.firstOrNull { candidate -> map.nodes.none { it.id == candidate.id } }?.id
                } else {
                    command.nodeId
                }
        }
    }
    nextMaps.forEach(CanvasMindMap::validate)
    mindMaps.clear()
    mindMaps.addAll(nextMaps)
    rebuildMindMapFigures()
    selectedFigureIndices.clear()
    selectedNodeId?.let { id ->
        figures.filter { it.mindMapNodeId == id && it.mindMapRole != "connector" }.forEach {
            selectedFigureIndices +=
                it.index
        }
    }
}

private fun CanvasMindMapCommand.resolveMapId(maps: List<CanvasMindMap>): String =
    mapId ?: maps.singleOrNull()?.id ?: error("Specify the mind map id when the canvas contains zero or multiple maps.")

private fun CanvasMindMap.apply(command: CanvasMindMapCommand): CanvasMindMap {
    if (command.action == CanvasMindMapAction.RELAYOUT) return copy(nodes = nodes.map { it.copy(offsetX = 0.0, offsetY = 0.0) })
    val byId = nodes.associateBy(CanvasMindMapNode::id).toMutableMap()
    val node = command.nodeId?.let(byId::get) ?: error("Mind-map node not found.")
    return when (command.action) {
        CanvasMindMapAction.ADD_CHILD,
        CanvasMindMapAction.ADD_SIBLING,
        -> add(command, node, byId)
        CanvasMindMapAction.UPDATE_NODE -> {
            byId[node.id] =
                node.copy(
                    text = command.text?.trim()?.also(::requireNodeText) ?: node.text,
                    notes = command.notes?.also(::requireNodeNotes) ?: node.notes,
                    marker = command.marker ?: node.marker,
                    style = command.style?.also(::requireNodeStyle) ?: node.style,
                    widthOverride = command.widthOverride?.coerceIn(144.0, 260.0) ?: node.widthOverride,
                    heightOverride = command.heightOverride?.coerceIn(54.0, 1_000.0) ?: node.heightOverride,
                )
            copy(nodes = byId.values.toList())
        }
        CanvasMindMapAction.REMOVE_NODE -> remove(node)
        CanvasMindMapAction.REPARENT_NODE -> reparent(node, command.parentId, command.beforeNodeId)
        CanvasMindMapAction.TOGGLE_COLLAPSED ->
            copy(
                nodes =
                    byId.values.map {
                        if (it.id ==
                            node.id
                        ) {
                            it.copy(collapsed = !it.collapsed)
                        } else {
                            it
                        }
                    },
            )
        else -> error("Action ${command.action} is not valid for an existing mind map.")
    }
}

private fun CanvasMindMap.add(
    command: CanvasMindMapCommand,
    selected: CanvasMindMapNode,
    byId: MutableMap<String, CanvasMindMapNode>,
): CanvasMindMap {
    val parentId = if (command.action == CanvasMindMapAction.ADD_CHILD) selected.id else selected.parentId
    require(parentId != null) { "The root node cannot have a sibling." }
    val siblings =
        byId.values
            .filter { it.parentId == parentId }
            .sortedBy(CanvasMindMapNode::order)
            .toMutableList()
    val insertion =
        siblings.indexOfFirst { it.id == selected.id }.let {
            if (command.action ==
                CanvasMindMapAction.ADD_CHILD
            ) {
                siblings.size
            } else {
                it + 1
            }
        }
    siblings.add(
        insertion.coerceIn(0, siblings.size),
        CanvasMindMapNode(UUID.randomUUID().toString(), command.text.requiredNodeText(), parentId = parentId),
    )
    val parent = byId.getValue(parentId)
    siblings.forEachIndexed { index, sibling ->
        val branch = if (parent.id == rootNodeId) index else byId[sibling.id]?.branch ?: parent.branch
        byId[sibling.id] = sibling.copy(order = index, branch = branch)
        if (parent.id == rootNodeId) {
            descendants(sibling.id).filterNot { it == sibling.id }.forEach { descendantId ->
                byId[descendantId]?.let { descendant -> byId[descendantId] = descendant.copy(branch = index) }
            }
        }
    }
    return copy(nodes = byId.values.toList())
}

private fun CanvasMindMap.remove(node: CanvasMindMapNode): CanvasMindMap {
    if (node.id == rootNodeId) return copy(nodes = emptyList())
    val removed = descendants(node.id)
    val remaining = nodes.filterNot { it.id in removed }.toMutableList()
    normalizeChildren(remaining, node.parentId)
    normalizeMindMapBranches(remaining, rootNodeId)
    return copy(nodes = remaining)
}

internal fun CanvasMindMap.reparent(
    node: CanvasMindMapNode,
    parentId: String?,
    beforeNodeId: String?,
): CanvasMindMap {
    require(node.id != rootNodeId) { "The root node cannot be re-parented." }
    require(parentId != null && nodes.any { it.id == parentId }) { "Choose an existing node as the new parent." }
    require(parentId != node.id && parentId !in descendants(node.id)) { "A node cannot be moved under itself or its descendants." }
    val updated = nodes.toMutableList()
    val oldParent = node.parentId
    val moving = node.copy(parentId = parentId, offsetX = 0.0, offsetY = 0.0)
    updated.replaceAll { if (it.id == node.id) moving else it }
    normalizeChildren(updated, oldParent)
    val siblings = updated.filter { it.parentId == parentId }.sortedBy(CanvasMindMapNode::order).toMutableList()
    siblings.removeAll { it.id == node.id }
    val targetIndex = beforeNodeId?.let { id -> siblings.indexOfFirst { it.id == id }.takeIf { it >= 0 } } ?: siblings.size
    siblings.add(targetIndex, moving.copy(branch = if (parentId == rootNodeId) targetIndex else nodes.first { it.id == parentId }.branch))
    siblings.forEachIndexed { index, sibling ->
        val branch = if (parentId == rootNodeId) index else nodes.first { it.id == parentId }.branch
        val replacement = sibling.copy(order = index, branch = branch)
        updated.replaceAll { if (it.id == replacement.id) replacement else it }
        if (replacement.id == node.id) {
            descendants(node.id).forEach { descendantId ->
                val source = updated.first { it.id == descendantId }
                updated.replaceAll { if (it.id == descendantId) source.copy(branch = branch) else it }
            }
        }
    }
    return copy(nodes = updated)
}

/** Returns the selected node and every descendant in this map. */
internal fun CanvasMindMap.descendants(nodeId: String): Set<String> {
    val result = linkedSetOf(nodeId)

    /** Adds the node's descendants to the result. */
    fun visit(parent: String) {
        nodes.filter { it.parentId == parent }.forEach { if (result.add(it.id)) visit(it.id) }
    }
    visit(nodeId)
    return result
}

/** Reassigns contiguous sibling order values below the given parent. */
internal fun normalizeChildren(
    nodes: MutableList<CanvasMindMapNode>,
    parentId: String?,
) {
    nodes.filter { it.parentId == parentId }.sortedBy(CanvasMindMapNode::order).forEachIndexed { index, node ->
        nodes.replaceAll { if (it.id == node.id) node.copy(order = index) else it }
    }
}

/** Recomputes root-branch indices and propagates them to each branch subtree. */
internal fun normalizeMindMapBranches(
    nodes: MutableList<CanvasMindMapNode>,
    rootNodeId: String,
) {
    val children = nodes.groupBy(CanvasMindMapNode::parentId)

    /** Applies a root branch index throughout one subtree. */
    fun applyBranch(
        node: CanvasMindMapNode,
        branch: Int,
    ) {
        nodes.replaceAll { if (it.id == node.id) it.copy(branch = branch) else it }
        children[node.id].orEmpty().forEach { applyBranch(it, branch) }
    }
    children[rootNodeId].orEmpty().sortedBy(CanvasMindMapNode::order).forEachIndexed { index, node -> applyBranch(node, index) }
}

private fun flattenInput(root: CanvasMindMapNodeInput): List<CanvasMindMapNode> {
    val output = mutableListOf<CanvasMindMapNode>()

    /** Flattens one nested input node and assigns stable relationships. */
    fun visit(
        input: CanvasMindMapNodeInput,
        parentId: String?,
        order: Int,
        branch: Int,
        depth: Int,
    ) {
        require(depth <= MAX_CANVAS_MIND_MAP_DEPTH) { "Mind maps cannot exceed $MAX_CANVAS_MIND_MAP_DEPTH levels." }
        require(output.size < MAX_CANVAS_MIND_MAP_NODES) { "Mind maps cannot contain more than $MAX_CANVAS_MIND_MAP_NODES nodes." }
        val text = input.text.trim().requiredNodeText()
        requireNodeNotes(input.notes)
        input.style?.let(::requireNodeStyle)
        val node =
            CanvasMindMapNode(
                UUID.randomUUID().toString(),
                text,
                input.notes,
                parentId,
                order,
                branch = branch,
                marker = input.marker,
                style = input.style,
            )
        output += node
        input.children.forEachIndexed { childOrder, child ->
            visit(
                child,
                node.id,
                childOrder,
                if (parentId ==
                    null
                ) {
                    childOrder
                } else {
                    branch
                },
                depth + 1,
            )
        }
    }
    visit(root, null, 0, 0, 1)
    return output
}

private fun String?.requiredNodeText(): String = this?.trim()?.also(::requireNodeText) ?: error("Mind-map node text is required.")

private fun requireNodeText(text: String) {
    require(text.isNotBlank()) { "Mind-map node text cannot be blank." }
    require(text.length <= MAX_NODE_TEXT_LENGTH) { "Mind-map node text cannot exceed $MAX_NODE_TEXT_LENGTH characters." }
}

private fun requireNodeNotes(notes: String) {
    require(notes.length <= MAX_NODE_NOTES_LENGTH) { "Mind-map notes cannot exceed $MAX_NODE_NOTES_LENGTH characters." }
}

private fun requireNodeStyle(style: String) {
    require(style.matches(Regex("#[0-9a-fA-F]{6}"))) { "Mind-map style must be a #RRGGBB color." }
}

internal fun InMemoryCanvasService.rebuildMindMapFigures() {
    val retained = figures.filter { it.mindMapId == null }
    val projected = retained.toMutableList()
    mindMaps.forEach { map -> projected.addAll(map.toFigures()) }
    figures.clear()
    figures.addAll(projected.mapIndexed { index, figure -> figure.copy(index = index) })
}
