package de.heckenmann.visualagent.ui.canvas

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.ActivityPort
import de.heckenmann.visualagent.protocol.CanvasPort
import de.heckenmann.visualagent.protocol.CanvasSnapshot
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import de.heckenmann.visualagent.ui.agents.*
import de.heckenmann.visualagent.ui.application.*
import de.heckenmann.visualagent.ui.canvas.*
import de.heckenmann.visualagent.ui.components.*
import de.heckenmann.visualagent.ui.components.HorizontalScrollViewport
import de.heckenmann.visualagent.ui.conversation.*
import de.heckenmann.visualagent.ui.files.*
import de.heckenmann.visualagent.ui.modal.*
import de.heckenmann.visualagent.ui.settings.*
import de.heckenmann.visualagent.ui.status.*
import de.heckenmann.visualagent.ui.todo.*
import de.heckenmann.visualagent.ui.workspace.*
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher

/**
 * Canvas panel for drawing figures, importing images, and saving captures.
 *
 * Use cases: UC-0000028, UC-0000029, UC-0000030, UC-0000031, UC-0000032,
 * UC-0000033, UC-0000066, UC-0000071.
 *
 * @param canvasOperations Canvas mutation and persistence operations
 * @param workspaceFileService Workspace file import and managed-file creation
 * @param modalRequester Modal requester used for destructive confirmations
 */
@Composable
internal fun CanvasPanel(
    canvasOperations: CanvasPort,
    workspaceFileService: WorkspaceFilePort,
    modalRequester: ComposeModalRequester,
    activityPort: ActivityPort,
) {
    var snapshot by remember { mutableStateOf(canvasOperations.snapshot()) }
    var status by remember { mutableStateOf("Figures: ${snapshot.figureCount}") }
    var documentName by remember { mutableStateOf("canvas.canvas") }
    var captureName by remember { mutableStateOf("canvas-capture.png") }
    var mode by remember { mutableStateOf(CanvasInteractionMode.Select) }
    val update: (CanvasSnapshot) -> Unit = { next ->
        snapshot = next
        status =
            if (next.selectedFigureIndices.isEmpty()) {
                "Figures: ${next.figureCount}"
            } else {
                "Figures: ${next.figureCount} · selected ${next.selectedFigureIndices.size}"
            }
    }
    ToolEventRefreshEffect(
        activityPort = activityPort,
        toolIds = setOf("canvas"),
        onRefresh = { snapshot = canvasOperations.snapshot() },
    )
    val imagePicker =
        rememberFilePickerLauncher { selected: PlatformFile? ->
            selected?.file?.let { file ->
                runCatching {
                    val imported = workspaceFileService.importFile("imports", file.name, file.readBytes())
                    canvasOperations.insertImage(imported.relativePath)
                }.onSuccess { update(it) }
                    .onFailure {
                        status = it.toUiErrorMessage()
                    }
            }
        }
    val imageBytesForPath: (String) -> ByteArray? = { path ->
        runCatching { workspaceFileService.readBytes(path) }.getOrNull()
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
        val toolbarScrollState = rememberScrollState()
        HorizontalScrollViewport(toolbarScrollState, "Canvas tools scrollbar") {
            Row(Modifier.horizontalScroll(toolbarScrollState), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CanvasDrawingToolbar(
                    canvasOperations = canvasOperations,
                    modalRequester = modalRequester,
                    snapshot = snapshot,
                    mode = mode,
                    onModeChange = { mode = it },
                    onImportImage = { imagePicker.launch() },
                    update = update,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CanvasPersistenceToolbar(
                canvasOperations = canvasOperations,
                workspaceFileService = workspaceFileService,
                documentName = documentName,
                onDocumentNameChange = { documentName = it },
                captureName = captureName,
                onCaptureNameChange = { captureName = it },
            ) { status = it }
        }
        CanvasSurface(
            snapshot = snapshot,
            canvasOperations = canvasOperations,
            mode = mode,
            imageBytesForPath = imageBytesForPath,
            onSnapshotChanged = update,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        PanelStatus(status)
    }
}

@Composable
private fun CanvasDrawingToolbar(
    canvasOperations: CanvasPort,
    modalRequester: ComposeModalRequester,
    snapshot: CanvasSnapshot,
    mode: CanvasInteractionMode,
    onModeChange: (CanvasInteractionMode) -> Unit,
    onImportImage: () -> Unit,
    update: (CanvasSnapshot) -> Unit,
) {
    ActionIconButton(
        icon = Icons.Filled.SelectAll,
        description = "Select mode",
        selected = mode == CanvasInteractionMode.Select,
        onClick = { onModeChange(CanvasInteractionMode.Select) },
    )
    ActionIconButton(
        icon = Icons.Filled.Gesture,
        description = "Pen mode",
        selected = mode == CanvasInteractionMode.Pen,
        onClick = { onModeChange(CanvasInteractionMode.Pen) },
    )
    ActionIconButton(
        icon = Icons.Filled.AddBox,
        description = "Add rectangle",
        onClick = { update(canvasOperations.drawRect(40.0, 50.0, 120.0, 80.0, "#50FA7B", "#F8F8F2")) },
    )
    ActionIconButton(
        icon = Icons.Filled.RadioButtonUnchecked,
        description = "Add circle",
        onClick = { update(canvasOperations.drawCircle(180.0, 130.0, 48.0, "#FF79C6")) },
    )
    ActionIconButton(
        icon = Icons.Filled.TextFields,
        description = "Add text",
        onClick = { update(canvasOperations.drawText("Visual Agent", 70.0, 220.0, "#F8F8F2")) },
    )
    CanvasImportImageButton(onImportImage)
    ActionIconButton(
        icon = Icons.Filled.ClearAll,
        description = "Clear canvas",
        onClick = {
            modalRequester.requestConfirmation(
                ComposeConfirmationModal(
                    title = "Clear canvas?",
                    message = "Remove all figures from the current editable canvas.",
                    confirmDescription = "Clear canvas",
                ) {
                    update(canvasOperations.clear())
                },
            )
        },
    )
    val selectedCount = snapshot.selectedFigureIndices.size
    ActionIconButton(
        icon = Icons.Filled.Delete,
        description = "Delete selected figures",
        enabled = selectedCount > 0,
        onClick = {
            if (selectedCount > 0) {
                update(canvasOperations.deleteSelectedFigures())
            }
        },
    )
}

/** Renders the action that opens the platform file picker for canvas image imports. */
@Composable
internal fun CanvasImportImageButton(onImport: () -> Unit) {
    ActionIconButton(
        icon = Icons.Filled.Image,
        description = "Import image",
        onClick = onImport,
    )
}

@Composable
private fun RowScope.CanvasPersistenceToolbar(
    canvasOperations: CanvasPort,
    workspaceFileService: WorkspaceFilePort,
    documentName: String,
    onDocumentNameChange: (String) -> Unit,
    captureName: String,
    onCaptureNameChange: (String) -> Unit,
    setStatus: (String) -> Unit,
) {
    OutlinedTextField(
        value = documentName,
        onValueChange = onDocumentNameChange,
        label = { Text("Document") },
        singleLine = true,
        modifier = Modifier.weight(1f),
    )
    ActionIconButton(
        icon = Icons.Filled.Save,
        description = "Save canvas document",
        enabled = documentName.isNotBlank(),
        onClick = {
            runCatching { canvasOperations.saveDocument(documentName.trim()) }
                .onSuccess { setStatus("Saved ${it.relativePath}") }
                .onFailure {
                    setStatus(it.toUiErrorMessage())
                }
        },
    )
    OutlinedTextField(
        value = captureName,
        onValueChange = onCaptureNameChange,
        label = { Text("PNG") },
        singleLine = true,
        modifier = Modifier.weight(1f),
    )
    ActionIconButton(
        icon = Icons.Filled.CameraAlt,
        description = "Capture canvas",
        enabled = captureName.isNotBlank(),
        onClick = {
            runCatching {
                val image = canvasOperations.captureImage("png")
                workspaceFileService.createManagedFile("canvas", captureName.trim(), image.bytes, image.mimeType)
            }.onSuccess {
                setStatus("Saved ${it.relativePath}")
            }.onFailure {
                setStatus(it.toUiErrorMessage())
            }
        },
    )
}
