package de.heckenmann.visualagent.ui.canvas

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import de.heckenmann.visualagent.protocol.CanvasPort
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import de.heckenmann.visualagent.ui.modal.ComposeContentModal
import de.heckenmann.visualagent.ui.modal.ComposeModalRequester
import de.heckenmann.visualagent.ui.modal.ModalDialogLayout
import de.heckenmann.visualagent.ui.modal.modalPrimaryButton
import de.heckenmann.visualagent.ui.modal.modalSecondaryButton

@Composable
internal fun rememberCanvasDocumentActions(
    canvas: CanvasPort,
    workspace: WorkspaceFilePort,
    modals: ComposeModalRequester,
    session: CanvasPanelSession,
): CanvasDocumentActions = remember(canvas, workspace, modals, session) { CanvasDocumentActions(canvas, workspace, modals, session) }

internal class CanvasDocumentActions(
    private val canvas: CanvasPort,
    private val workspace: WorkspaceFilePort,
    private val modals: ComposeModalRequester,
    private val session: CanvasPanelSession,
) {
    private var documentName = "canvas.canvas"
    private var pngName = "canvas-capture.png"

    fun saveDocument() {
        modals.requestCanvasInput("Save canvas document", "File name", documentName, "Save document") { name ->
            documentName = name
            session.save("Saving canvas document…") { canvas.saveDocument(name).relativePath }
        }
    }

    fun exportPng() {
        modals.requestCanvasInput("Export PNG", "File name", pngName, "Export PNG") { name ->
            pngName = name
            session.save("Exporting PNG…") {
                val image = canvas.captureImage("png")
                workspace.createManagedFile("canvas", name, image.bytes, image.mimeType).relativePath
            }
        }
    }
}

internal fun ComposeModalRequester.requestCanvasInput(
    title: String,
    label: String,
    initialValue: String,
    submitLabel: String,
    multiline: Boolean = false,
    onSubmit: (String) -> Unit,
) {
    val focusRequester = FocusRequester()
    request(
        ComposeContentModal(title = title, initialFocus = focusRequester) { dismiss ->
            var value by remember { mutableStateOf(initialValue) }
            val submit = {
                if (value.isNotBlank()) {
                    onSubmit(value.trim())
                    dismiss()
                }
            }
            ModalDialogLayout(
                body = {
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        label = { Text(label) },
                        singleLine = !multiline,
                        minLines = if (multiline) 3 else 1,
                        maxLines = if (multiline) 6 else 1,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.Enter && !multiline) {
                                        submit()
                                        true
                                    } else {
                                        false
                                    }
                                },
                    )
                },
                footer = {
                    modalSecondaryButton(label = "Cancel", onClick = dismiss)
                    modalPrimaryButton(label = submitLabel, enabled = value.isNotBlank(), onClick = submit)
                },
            )
        },
    )
}
