package de.heckenmann.visualagent.ui.canvas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.model.CanvasMindMap
import de.heckenmann.visualagent.protocol.ActivityPort
import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.protocol.CanvasPort
import de.heckenmann.visualagent.protocol.MAX_CANVAS_SVG_IMPORT_BYTES
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import de.heckenmann.visualagent.ui.components.ActionIconButton
import de.heckenmann.visualagent.ui.modal.ComposeConfirmationModal
import de.heckenmann.visualagent.ui.modal.ComposeModalRequester
import de.heckenmann.visualagent.ui.modal.requestConfirmation
import de.heckenmann.visualagent.ui.status.PanelStatus
import de.heckenmann.visualagent.ui.theme.toHexString
import io.ak1.drawbox.domain.model.Mode
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher

/**
 * Lets the user draw, navigate and manage files for the active canvas document.
 *
 * Use cases: UC-0000028, UC-0000029, UC-0000030, UC-0000031, UC-0000032,
 * UC-0000033, UC-0000066, UC-0000071, UC-0000160.
 */
@Composable
internal fun CanvasPanel(
    canvasOperations: CanvasPort,
    workspaceFileService: WorkspaceFilePort,
    modalRequester: ComposeModalRequester,
    activityPort: ActivityPort,
    session: CanvasPanelSession = rememberCanvasPanelSession(canvasOperations, activityPort),
    openFiles: (() -> Unit)? = null,
) {
    val snapshot = session.snapshot
    val editor = session.editor
    var previousMindMaps by remember { mutableStateOf<List<CanvasMindMap>?>(null) }
    val fitPadding = with(LocalDensity.current) { 24.dp.toPx() }
    val scheme = MaterialTheme.colorScheme
    val penColor = scheme.onSurface.toHexString()
    val shapeFill = scheme.primaryContainer.toHexString()
    val shapeStroke = scheme.primary.toHexString()
    val circleFill = scheme.secondary.toHexString()
    val onEdit = { edit: CanvasEdit ->
        session.mutate { canvasOperations.applyEdit(edit) }
    }
    LaunchedEffect(session) { session.loadIfNeeded() }
    LaunchedEffect(snapshot?.mindMaps) {
        val currentMindMaps = snapshot?.mindMaps ?: return@LaunchedEffect
        val changed = previousMindMaps != null && previousMindMaps != currentMindMaps
        val loadedWithMaps = previousMindMaps == null && currentMindMaps.isNotEmpty()
        previousMindMaps = currentMindMaps
        if (changed || loadedWithMaps) {
            withFrameNanos { }
            editor.fitDrawing(fitPadding)
        }
    }

    val imagePicker =
        rememberFilePickerLauncher { selected: PlatformFile? ->
            selected?.file?.let { file ->
                session.mode = Mode.SELECT
                session.mutate {
                    val imported = workspaceFileService.importFile("imports", file.name, file.readBytes())
                    canvasOperations.insertImage(imported.relativePath)
                }
            }
        }
    val svgPicker =
        rememberFilePickerLauncher { selected: PlatformFile? ->
            selected?.file?.let { file ->
                session.mode = Mode.SELECT
                session.importSvg {
                    require(file.name.endsWith(".svg", ignoreCase = true)) { "Choose an SVG file." }
                    val bytes = file.inputStream().use { it.readNBytes(MAX_CANVAS_SVG_IMPORT_BYTES + 1) }
                    require(bytes.size <= MAX_CANVAS_SVG_IMPORT_BYTES) { "SVG input exceeds the 1 MiB limit." }
                    workspaceFileService.importFile("imports", file.name, bytes)
                    bytes.decodeToString()
                }
            }
        }
    val documentActions = rememberCanvasDocumentActions(canvasOperations, workspaceFileService, modalRequester, session)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
        CanvasToolbar(
            mode = session.mode,
            onModeChange = { session.mode = it },
            editable = session.editable,
            canClear = (snapshot?.figureCount ?: 0) > 0,
            canDelete = snapshot?.selectedFigureIndices?.isNotEmpty() == true,
            canUndo = snapshot?.canUndo == true,
            canRedo = snapshot?.canRedo == true,
            editor = editor,
            gridVisible = session.gridVisible,
            toggleGrid = session::toggleGrid,
            insertRectangle = {
                val area = editor.insertionArea()
                session.mode = Mode.SELECT
                session.mutate {
                    val center = area.centerFor(120f, 80f)
                    canvasOperations.drawRect(center.x - 60.0, center.y - 40.0, 120.0, 80.0, shapeFill, shapeStroke)
                }
            },
            insertCircle = {
                val area = editor.insertionArea()
                session.mode = Mode.SELECT
                session.mutate {
                    val center = area.centerFor(96f, 96f)
                    canvasOperations.drawCircle(center.x.toDouble(), center.y.toDouble(), 48.0, circleFill)
                }
            },
            insertText = {
                modalRequester.requestCanvasInput("Add text", "Text", "", "Add text") { value ->
                    val area = editor.insertionArea()
                    session.mode = Mode.SELECT
                    session.mutate {
                        val width = (value.length * 8f).coerceAtLeast(80f)
                        val center = area.centerFor(width, 24f)
                        canvasOperations.drawText(value, center.x - width / 2.0, center.y - 12.0, penColor)
                    }
                }
            },
            mindMapActions = {
                CanvasMindMapActions(snapshot, session.editable, modalRequester) { command ->
                    session.mutate { canvasOperations.applyMindMapCommand(command) }
                }
            },
            importImage = { imagePicker.launch() },
            importSvg = { svgPicker.launch() },
            saveDocument = documentActions::saveDocument,
            exportPng = documentActions::exportPng,
            openFiles = openFiles,
            clear = {
                modalRequester.requestConfirmation(
                    ComposeConfirmationModal("Clear canvas?", "Remove all figures from this drawing.", "Clear canvas") {
                        session.mutate(canvasOperations::clear)
                    },
                )
            },
            delete = { snapshot?.deleteSelectionEdit()?.let(onEdit) },
            undo = { session.mutate(canvasOperations::undo) },
            redo = { session.mutate(canvasOperations::redo) },
        )
        val surfaceModifier = Modifier.weight(1f).fillMaxWidth()
        if (snapshot != null) {
            CanvasSurface(
                snapshot = snapshot,
                workspace = workspaceFileService,
                mode = session.mode,
                editable = session.editable,
                onEdit = onEdit,
                onStroke = { points, width, revision ->
                    session.mutate { canvasOperations.drawStroke(points, penColor, width.toDouble(), revision) }
                },
                modifier = surfaceModifier,
                editor = editor,
                gridVisible = session.gridVisible,
            )
        } else {
            Box(surfaceModifier.canvasSurfaceFrame(), contentAlignment = Alignment.Center) {
                if (session.busy) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                } else {
                    ActionIconButton(Icons.Filled.Refresh, "Retry loading canvas", onClick = session::loadIfNeeded)
                }
            }
        }
        Box(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            PanelStatus(session.status)
        }
    }
}
