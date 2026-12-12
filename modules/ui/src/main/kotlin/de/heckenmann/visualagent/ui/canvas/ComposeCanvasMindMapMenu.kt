package de.heckenmann.visualagent.ui.canvas

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import de.heckenmann.visualagent.ui.components.ActionIconButton

@Composable
internal fun CanvasMindMapMenu(
    editable: Boolean,
    hasSelection: Boolean,
    canAddSibling: Boolean,
    collapsed: Boolean,
    onCreate: () -> Unit,
    onAddChild: () -> Unit,
    onAddSibling: () -> Unit,
    onEdit: () -> Unit,
    onEditNotes: () -> Unit,
    onToggleCollapsed: () -> Unit,
    onRelayout: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ActionIconButton(
        icon = Icons.Filled.AccountTree,
        description = "Mind map actions",
        enabled = editable,
        onClick = { expanded = true },
    )
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        CanvasMindMapMenuItem(Icons.Filled.AccountTree, "New mind map", editable, { onCreate() }) { expanded = false }
        CanvasMindMapMenuItem(Icons.Filled.Add, "Add child node", hasSelection, onAddChild) { expanded = false }
        CanvasMindMapMenuItem(Icons.Filled.Add, "Add sibling node", hasSelection && canAddSibling, onAddSibling) { expanded = false }
        CanvasMindMapMenuItem(Icons.Filled.Edit, "Rename selected node", hasSelection, onEdit) { expanded = false }
        CanvasMindMapMenuItem(Icons.Filled.NoteAlt, "Edit selected node notes", hasSelection, onEditNotes) { expanded = false }
        CanvasMindMapMenuItem(
            Icons.Filled.ExpandMore,
            if (collapsed) "Expand selected branch" else "Collapse selected branch",
            hasSelection,
            onToggleCollapsed,
        ) {
            expanded =
                false
        }
        CanvasMindMapMenuItem(Icons.Filled.Replay, "Relayout mind map", hasSelection, onRelayout) { expanded = false }
        CanvasMindMapMenuItem(Icons.Filled.Delete, "Delete selected node and descendants", hasSelection, onDelete) { expanded = false }
    }
}

@Composable
private fun CanvasMindMapMenuItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    action: () -> Unit,
    dismiss: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        enabled = enabled,
        onClick = {
            dismiss()
            action()
        },
    )
}

internal fun requestMindMapNodeText(
    requester: de.heckenmann.visualagent.ui.modal.ComposeModalRequester,
    title: String,
    onSubmit: (String) -> Unit,
) = requester.requestCanvasInput(title, "Node text", "", "Add node", onSubmit = onSubmit)
