package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.model.CanvasMindMap
import de.heckenmann.visualagent.model.CanvasMindMapNode
import de.heckenmann.visualagent.model.MAX_CANVAS_MIND_MAP_DEPTH
import de.heckenmann.visualagent.model.MAX_CANVAS_MIND_MAP_NODES

internal fun CanvasMindMap.validate() {
    require(id.isNotBlank()) { "Mind-map ids cannot be blank." }
    require(nodes.size <= MAX_CANVAS_MIND_MAP_NODES) { "Mind maps cannot contain more than $MAX_CANVAS_MIND_MAP_NODES nodes." }
    require(nodes.count { it.id == rootNodeId } == 1) { "A mind map must contain exactly one root node." }
    require(nodes.map(CanvasMindMapNode::id).toSet().size == nodes.size) { "Mind-map node ids must be unique." }
    val byId = nodes.associateBy(CanvasMindMapNode::id)
    nodes.groupBy(CanvasMindMapNode::parentId).values.forEach { siblings ->
        require(siblings.all { it.order >= 0 } && siblings.map(CanvasMindMapNode::order).toSet().size == siblings.size) {
            "Mind-map sibling order values must be unique and non-negative."
        }
    }
    nodes.forEach { node ->
        require(node.id.isNotBlank()) { "Mind-map node ids cannot be blank." }
        require(node.text.isNotBlank() && node.text.length <= 500) { "Mind-map node text must contain 1 to 500 characters." }
        require(node.notes.length <= 4_000) { "Mind-map notes cannot exceed 4000 characters." }
        node.style?.let { style -> require(style.matches(Regex("#[0-9a-fA-F]{6}"))) { "Mind-map styles must be #RRGGBB colors." } }
        require(node.offsetX.isFinite() && node.offsetY.isFinite()) { "Mind-map offsets must be finite numbers." }
        node.widthOverride?.let { width ->
            require(width.isFinite() && width in 144.0..260.0) { "Mind-map width overrides must be between 144 and 260." }
        }
        node.heightOverride?.let { height ->
            require(height.isFinite() && height in 54.0..1_000.0) { "Mind-map height overrides must be between 54 and 1000." }
        }
        require(node.parentId == null || node.parentId in byId) { "Every mind-map node must reference an existing parent." }
        var current = node
        var depth = 1
        val seen = mutableSetOf(node.id)
        while (current.parentId != null) {
            val parent = byId[current.parentId] ?: error("Every mind-map node must reference an existing parent.")
            require(seen.add(parent.id)) { "Mind-map nodes cannot form a cycle." }
            current = parent
            depth++
        }
        require(current.id == rootNodeId) { "Every mind-map node must belong to the root hierarchy." }
        require(depth <= MAX_CANVAS_MIND_MAP_DEPTH) { "Mind maps cannot exceed $MAX_CANVAS_MIND_MAP_DEPTH levels." }
    }
}
