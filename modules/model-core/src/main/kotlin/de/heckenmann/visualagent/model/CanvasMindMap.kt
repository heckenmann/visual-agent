package de.heckenmann.visualagent.model

import kotlinx.serialization.Serializable

/** Maximum logical nodes accepted in one mind map. */
const val MAX_CANVAS_MIND_MAP_NODES = 500

/** Maximum nesting depth accepted in a mind map. */
const val MAX_CANVAS_MIND_MAP_DEPTH = 32

/** User or model operation applied to the authoritative canvas mind-map document. */
@Serializable
enum class CanvasMindMapAction {
    CREATE,
    ADD_CHILD,
    ADD_SIBLING,
    UPDATE_NODE,
    REMOVE_NODE,
    REPARENT_NODE,
    TOGGLE_COLLAPSED,
    RELAYOUT,
    CLEAR,
}

/** A nested node used only when creating a map in one operation. */
@Serializable
data class CanvasMindMapNodeInput(
    val text: String,
    val notes: String = "",
    val marker: String? = null,
    val style: String? = null,
    val children: List<CanvasMindMapNodeInput> = emptyList(),
)

/** Typed command shared by the desktop UI, model tool, gRPC adapter, and canvas domain. */
@Serializable
data class CanvasMindMapCommand(
    val action: CanvasMindMapAction,
    val root: CanvasMindMapNodeInput? = null,
    val mapId: String? = null,
    val nodeId: String? = null,
    val parentId: String? = null,
    val beforeNodeId: String? = null,
    val text: String? = null,
    val notes: String? = null,
    val marker: String? = null,
    val style: String? = null,
    val widthOverride: Double? = null,
    val heightOverride: Double? = null,
)

/** Persisted mind map with stable node identity and explicit parent/order relationships. */
@Serializable
data class CanvasMindMap(
    val id: String,
    val rootNodeId: String,
    val nodes: List<CanvasMindMapNode>,
)

/** Logical mind-map node; explicit drag offsets are applied after deterministic layout. */
@Serializable
data class CanvasMindMapNode(
    val id: String,
    val text: String,
    val notes: String = "",
    val parentId: String? = null,
    val order: Int = 0,
    val collapsed: Boolean = false,
    val branch: Int = 0,
    val marker: String? = null,
    val style: String? = null,
    val widthOverride: Double? = null,
    val heightOverride: Double? = null,
    val offsetX: Double = 0.0,
    val offsetY: Double = 0.0,
)
