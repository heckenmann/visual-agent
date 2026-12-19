/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.canvas

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.heckenmann.danny.protocol.CanvasSelectionOperation
import de.heckenmann.danny.protocol.CanvasSnapshot
import de.heckenmann.danny.protocol.CanvasStackingAction
import de.heckenmann.danny.ui.components.ActionIconButton
import io.ak1.drawbox.domain.model.Mode
import io.ak1.drawbox.domain.model.Viewport
import kotlinx.coroutines.launch

@Composable
internal fun CanvasToolbar(
    mode: Mode,
    onModeChange: (Mode) -> Unit,
    editable: Boolean,
    canClear: Boolean,
    canDelete: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    snapshot: CanvasSnapshot?,
    editor: DrawBoxGestures,
    gridVisible: Boolean,
    toggleGrid: () -> Unit,
    layersOpen: Boolean,
    toggleLayers: () -> Unit,
    openSettings: (() -> Unit)?,
    insertRectangle: () -> Unit,
    insertCircle: () -> Unit,
    insertText: () -> Unit,
    mindMapActions: @Composable () -> Unit,
    textActions: @Composable () -> Unit,
    importImage: () -> Unit,
    importSvg: () -> Unit,
    saveDocument: () -> Unit,
    exportPng: () -> Unit,
    openFiles: (() -> Unit)?,
    clear: () -> Unit,
    delete: () -> Unit,
    undo: () -> Unit,
    redo: () -> Unit,
    changeColor: (List<String>, String) -> Unit,
    changeOutline: (List<String>, String?) -> Unit,
    changeStacking: (CanvasStackingAction) -> Unit,
    selectionOperation: (CanvasSelectionOperation) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = scheme.surfaceContainerLow,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        BoxWithConstraints(Modifier.padding(horizontal = 4.dp, vertical = 3.dp)) {
            val compactModes = maxWidth < 320.dp
            val inlineZoom = maxWidth >= 428.dp
            val showZoomPercentage = maxWidth >= 240.dp
            FlowRow(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                CanvasModes(mode, onModeChange, compactModes)
                CanvasToolbarDivider()
                CanvasMenu(Icons.Filled.Add, "Insert into canvas", enabled = editable) { close ->
                    CanvasMenuItem(Icons.Filled.AddBox, "Add rectangle", close, insertRectangle)
                    CanvasMenuItem(Icons.Filled.RadioButtonUnchecked, "Add circle", close, insertCircle)
                    CanvasMenuItem(Icons.Filled.TextFields, "Add text", close, insertText)
                    CanvasMenuItem(Icons.Filled.Image, "Import image", close, importImage)
                    CanvasMenuItem(Icons.Filled.Image, "Import SVG", close, importSvg)
                }
                mindMapActions()
                textActions()
                CanvasStyleActions(snapshot, editable, changeColor, changeOutline, changeStacking)
                CanvasSelectionActions(snapshot, editable, selectionOperation)
                ActionIconButton(
                    Icons.Filled.Layers,
                    if (layersOpen) "Hide layers" else "Show layers",
                    onClick = toggleLayers,
                    selected = layersOpen,
                )
                CanvasViewActions(editor, inlineZoom, gridVisible, toggleGrid)
                Spacer(Modifier.weight(1f))
                if (showZoomPercentage) {
                    Text(
                        text = "${editor.state.viewport.scalePercent}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    CanvasToolbarDivider()
                }
                ActionIconButton(Icons.Filled.Delete, "Delete selected figures", onClick = delete, enabled = editable && canDelete)
                CanvasMenu(Icons.Filled.MoreHoriz, "Canvas actions") { close ->
                    CanvasMenuItem(Icons.AutoMirrored.Filled.Undo, "Undo canvas change", close, undo, enabled = editable && canUndo)
                    CanvasMenuItem(Icons.AutoMirrored.Filled.Redo, "Redo canvas change", close, redo, enabled = editable && canRedo)
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    openSettings?.let { open -> CanvasMenuItem(Icons.Filled.Settings, "Canvas settings", close, open) }
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    openFiles?.let { CanvasMenuItem(Icons.Filled.FolderOpen, "Browse workspace files", close, it) }
                    CanvasMenuItem(Icons.Filled.Save, "Save canvas document", close, saveDocument, enabled = editable)
                    CanvasMenuItem(Icons.Filled.CameraAlt, "Export PNG", close, exportPng, enabled = editable)
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    CanvasMenuItem(Icons.Filled.ClearAll, "Clear canvas", close, clear, enabled = editable && canClear)
                }
            }
        }
    }
}

/**
 * A toolbar action that selects one canvas interaction mode.
 */
private data class CanvasModeAction(
    /** Canvas interaction mode selected by this toolbar action. */
    val mode: Mode,
    /** Icon displayed for the interaction mode. */
    val icon: ImageVector,
    /** Short label shown for the mode. */
    val name: String,
    /** Accessibility and hover text describing the mode. */
    val tooltip: String,
)

private val canvasModes =
    listOf(
        CanvasModeAction(Mode.SELECT, Icons.Filled.SelectAll, "Select", "Select, move and resize figures"),
        CanvasModeAction(Mode.ARROW, Icons.AutoMirrored.Filled.ArrowForward, "Connect", "Draw connectors between figures"),
        CanvasModeAction(Mode.PEN, Icons.Filled.Gesture, "Pen", "Draw freehand"),
        CanvasModeAction(Mode.PAN, Icons.Filled.PanTool, "Pan", "Pan the drawing"),
    )

@Composable
private fun CanvasModes(
    mode: Mode,
    onModeChange: (Mode) -> Unit,
    compact: Boolean,
) {
    if (compact) {
        val active = canvasModes.first { it.mode == mode }
        CanvasMenu(active.icon, "Drawing mode: ${active.name}") { close ->
            canvasModes.forEach { action ->
                CanvasMenuItem(action.icon, "${action.name} mode", close, { onModeChange(action.mode) }, selected = mode == action.mode)
            }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            canvasModes.forEach { action ->
                ActionIconButton(
                    icon = action.icon,
                    description = "${action.name} mode",
                    tooltipDescription = action.tooltip,
                    selected = mode == action.mode,
                    onClick = { onModeChange(action.mode) },
                )
            }
        }
    }
}

@Composable
private fun CanvasViewActions(
    editor: DrawBoxGestures,
    inlineZoom: Boolean,
    gridVisible: Boolean,
    toggleGrid: () -> Unit,
) {
    val scale = editor.state.viewport.scale
    val canZoomOut = scale > Viewport.MIN_SCALE
    val canZoomIn = scale < Viewport.MAX_SCALE
    val padding = with(LocalDensity.current) { 24.dp.toPx() }
    val scope = rememberCoroutineScope()
    val zoomOut = { editor.zoomBy(0.8f) }
    val zoomIn = { editor.zoomBy(1.25f) }
    if (inlineZoom) {
        CanvasToolbarDivider()
        ActionIconButton(Icons.Filled.ZoomOut, "Zoom out", zoomOut, enabled = canZoomOut)
        ActionIconButton(Icons.Filled.ZoomIn, "Zoom in", zoomIn, enabled = canZoomIn)
    }
    CanvasMenu(Icons.Filled.CenterFocusStrong, "Canvas view") { close ->
        if (!inlineZoom) {
            CanvasMenuItem(Icons.Filled.ZoomOut, "Zoom out", close, zoomOut, enabled = canZoomOut)
            CanvasMenuItem(Icons.Filled.ZoomIn, "Zoom in", close, zoomIn, enabled = canZoomIn)
        }
        CanvasMenuItem(
            Icons.Filled.FitScreen,
            "Fit drawing",
            close,
            { scope.launch { editor.fitDrawing(padding) } },
            enabled = editor.state.elements.isNotEmpty(),
        )
        CanvasMenuItem(Icons.Filled.CenterFocusStrong, "Reset canvas view", close, editor::resetView)
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        CanvasMenuItem(
            if (gridVisible) Icons.Filled.GridOff else Icons.Filled.GridOn,
            if (gridVisible) "Hide grid" else "Show grid",
            close,
            toggleGrid,
        )
    }
}

@Composable
private fun CanvasToolbarDivider() {
    VerticalDivider(modifier = Modifier.height(18.dp).padding(horizontal = 2.dp))
}

@Composable
internal fun CanvasMenu(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    content: @Composable ColumnScope.(() -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val close = { expanded = false }
    Box {
        ActionIconButton(icon, label, onClick = { expanded = true }, enabled = enabled, selected = expanded)
        DropdownMenu(expanded = expanded, onDismissRequest = close) { content(close) }
    }
}

@Composable
internal fun CanvasMenuItem(
    icon: ImageVector,
    label: String,
    close: () -> Unit,
    action: () -> Unit,
    enabled: Boolean = true,
    selected: Boolean = false,
) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = {
            Icon(icon, contentDescription = null, tint = if (selected) MaterialTheme.colorScheme.primary else LocalContentColor.current)
        },
        onClick = {
            close()
            action()
        },
        enabled = enabled,
        modifier = if (selected) Modifier.semantics { this.selected = true } else Modifier,
    )
}
