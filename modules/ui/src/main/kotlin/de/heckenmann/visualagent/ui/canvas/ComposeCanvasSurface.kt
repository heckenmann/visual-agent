package de.heckenmann.visualagent.ui.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.protocol.CanvasPoint
import de.heckenmann.visualagent.protocol.CanvasSnapshot
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import io.ak1.drawbox.DrawBox
import io.ak1.drawbox.domain.model.Mode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun CanvasSurface(
    snapshot: CanvasSnapshot,
    workspace: WorkspaceFilePort,
    mode: Mode,
    editable: Boolean,
    onEdit: (CanvasEdit) -> Unit,
    onStroke: (List<CanvasPoint>, Float, Long) -> Unit,
    modifier: Modifier,
    editor: DrawBoxGestures = remember(workspace) { DrawBoxGestures() },
    gridVisible: Boolean = snapshot.gridVisible,
) {
    var canvasFocusEnabled by remember(editor) { mutableStateOf(false) }
    val canvasFocusRequester = remember(editor) { FocusRequester() }
    val canEdit = editable && editor.revision == snapshot.revision
    val currentEditable by rememberUpdatedState(canEdit)
    val currentEdit by rememberUpdatedState(onEdit)
    val currentStroke by rememberUpdatedState(onStroke)
    val images = rememberCanvasImageTextures(workspace, snapshot.figures)
    val scheme = MaterialTheme.colorScheme
    LaunchedEffect(snapshot, images, scheme) {
        val elements =
            withContext(Dispatchers.Default) {
                snapshot.figures.map { figure -> figure.toDrawBox(figure.imagePlacement()?.let(images::get), scheme) }
            }
        editor.project(snapshot, elements)
    }
    LaunchedEffect(mode, scheme) { editor.configure(mode, scheme.surface, scheme.onSurface) }
    LaunchedEffect(canvasFocusEnabled, editor.revision, snapshot.revision) {
        if (canvasFocusEnabled && editor.revision == snapshot.revision) {
            // DrawBox owns its focus target; request it after its focus modifiers attach.
            withFrameNanos { }
            canvasFocusRequester.requestFocus()
        }
    }

    Box(
        modifier
            .canvasSurfaceFrame()
            .onSizeChanged { editor.viewportSize = it }
            .onKeyEvent { event ->
                val deleting = event.type == KeyEventType.KeyDown && (event.key == Key.Delete || event.key == Key.Backspace)
                if (canEdit && deleting && snapshot.selectedFigureIndices.isNotEmpty()) {
                    onEdit(snapshot.deleteSelectionEdit())
                    true
                } else {
                    false
                }
            },
    ) {
        if (editor.revision != null) {
            DrawBox(
                state = editor.state,
                onIntent = { editor.accept(it, canEdit, onEdit) },
                showGrid = gridVisible,
                selectionStyle = scheme.canvasSelectionStyle(),
                modifier =
                    Modifier
                        .focusProperties { canFocus = canvasFocusEnabled }
                        .focusRequester(canvasFocusRequester)
                        .matchParentSize()
                        .testTag("DrawBox canvas")
                        .pointerInput(editor) {
                            try {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    canvasFocusEnabled = true
                                    if (currentEditable) editor.begin()
                                    var event = awaitPointerEvent(PointerEventPass.Initial)
                                    while (event.changes.any { it.pressed }) event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.changes.any { it.changedToUp() }) editor.release() else editor.cancel()
                                    awaitPointerEvent(PointerEventPass.Final)
                                    if (currentEditable) editor.finish(currentEdit, currentStroke) else editor.cancel()
                                }
                            } finally {
                                editor.cancel()
                            }
                        },
            )
        }
        if (snapshot.figureCount == 0 && editor.state.elements.isEmpty()) {
            Text(
                text = if (mode == Mode.PEN) "Drag to draw" else "Draw with Pen or use Insert",
                modifier = Modifier.align(Alignment.Center).padding(16.dp),
                color = scheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun Modifier.canvasSurfaceFrame(): Modifier {
    val shape = RoundedCornerShape(8.dp)
    return clip(shape)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
        .background(MaterialTheme.colorScheme.surface)
}

internal fun CanvasSnapshot.deleteSelectionEdit(): CanvasEdit = CanvasEdit(revision, selectedFigureIndices, deleteSelection = true)
