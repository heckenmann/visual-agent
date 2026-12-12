package de.heckenmann.visualagent.ui.canvas

import androidx.compose.runtime.Composable
import de.heckenmann.visualagent.model.CanvasMindMap
import de.heckenmann.visualagent.model.CanvasMindMapAction
import de.heckenmann.visualagent.model.CanvasMindMapCommand
import de.heckenmann.visualagent.model.CanvasMindMapNode
import de.heckenmann.visualagent.model.CanvasMindMapNodeInput
import de.heckenmann.visualagent.protocol.CanvasSnapshot
import de.heckenmann.visualagent.ui.modal.ComposeModalRequester

@Composable
internal fun CanvasMindMapActions(
    snapshot: CanvasSnapshot?,
    editable: Boolean,
    modalRequester: ComposeModalRequester,
    onCommand: (CanvasMindMapCommand) -> Unit,
) {
    val selected = snapshot.selectedMindMapNode()
    CanvasMindMapMenu(
        editable = editable,
        hasSelection = selected != null,
        canAddSibling = selected?.second?.parentId != null,
        collapsed = selected?.second?.collapsed == true,
        onCreate = {
            modalRequester.requestCanvasInput("New mind map", "Root topic", "", "Create mind map") { text ->
                onCommand(CanvasMindMapCommand(CanvasMindMapAction.CREATE, root = CanvasMindMapNodeInput(text)))
            }
        },
        onAddChild = {
            selected?.let { (map, node) ->
                requestMindMapNodeText(modalRequester, "Add child node") { text ->
                    onCommand(nodeCommand(CanvasMindMapAction.ADD_CHILD, map, node, text = text))
                }
            }
        },
        onAddSibling = {
            selected?.let { (map, node) ->
                requestMindMapNodeText(modalRequester, "Add sibling node") { text ->
                    onCommand(nodeCommand(CanvasMindMapAction.ADD_SIBLING, map, node, text = text))
                }
            }
        },
        onEdit = {
            selected?.let { (map, node) ->
                modalRequester.requestCanvasInput("Rename mind-map node", "Node text", node.text, "Save") { text ->
                    onCommand(nodeCommand(CanvasMindMapAction.UPDATE_NODE, map, node, text = text))
                }
            }
        },
        onEditNotes = {
            selected?.let { (map, node) ->
                modalRequester.requestCanvasInput("Edit mind-map notes", "Node notes", node.notes, "Save", multiline = true) { notes ->
                    onCommand(nodeCommand(CanvasMindMapAction.UPDATE_NODE, map, node, notes = notes))
                }
            }
        },
        onToggleCollapsed = {
            selected?.let { (map, node) -> onCommand(nodeCommand(CanvasMindMapAction.TOGGLE_COLLAPSED, map, node)) }
        },
        onRelayout = {
            selected?.let { (map, _) ->
                onCommand(CanvasMindMapCommand(CanvasMindMapAction.RELAYOUT, mapId = map.id, nodeId = map.rootNodeId))
            }
        },
        onDelete = {
            selected?.let { (map, node) -> onCommand(nodeCommand(CanvasMindMapAction.REMOVE_NODE, map, node)) }
        },
    )
}

private fun CanvasSnapshot?.selectedMindMapNode(): Pair<CanvasMindMap, CanvasMindMapNode>? {
    val snapshot = this ?: return null
    val selectedFigure =
        snapshot.selectedFigureIndices
            .asSequence()
            .mapNotNull(snapshot.figures::getOrNull)
            .firstOrNull { it.mindMapId != null && it.mindMapNodeId != null && it.mindMapRole != "connector" }
            ?: return null
    return snapshot.mindMaps.firstNotNullOfOrNull { map ->
        map.nodes.firstOrNull { node -> map.id == selectedFigure.mindMapId && node.id == selectedFigure.mindMapNodeId }?.let { map to it }
    }
}

private fun nodeCommand(
    action: CanvasMindMapAction,
    map: CanvasMindMap,
    node: CanvasMindMapNode,
    text: String? = null,
    notes: String? = null,
) = CanvasMindMapCommand(action, mapId = map.id, nodeId = node.id, text = text, notes = notes)
