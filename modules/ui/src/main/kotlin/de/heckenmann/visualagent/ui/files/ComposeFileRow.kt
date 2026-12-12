package de.heckenmann.visualagent.ui.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobilebytelabs.kmptoolkit.clipboard.copyToClipboard
import de.heckenmann.visualagent.protocol.CANVAS_MIME_TYPE
import de.heckenmann.visualagent.protocol.WorkspaceFile
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import de.heckenmann.visualagent.ui.agents.*
import de.heckenmann.visualagent.ui.application.*
import de.heckenmann.visualagent.ui.canvas.*
import de.heckenmann.visualagent.ui.components.*
import de.heckenmann.visualagent.ui.conversation.*
import de.heckenmann.visualagent.ui.files.*
import de.heckenmann.visualagent.ui.modal.*
import de.heckenmann.visualagent.ui.settings.*
import de.heckenmann.visualagent.ui.status.*
import de.heckenmann.visualagent.ui.todo.*
import de.heckenmann.visualagent.ui.workspace.*

/**
 * Renders a single workspace file row with rename, copy, open-canvas, and delete actions.
 */
@Composable
internal fun WorkspaceFileRow(
    file: WorkspaceFile,
    workspaceFileService: WorkspaceFilePort,
    openCanvas: () -> Unit,
    importSvg: () -> Unit,
    modalRequester: ComposeModalRequester,
    refresh: () -> Unit,
    setStatus: (String) -> Unit,
    locked: Boolean = false,
) {
    PanelContentCard(
        modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp),
    ) {
        Text(file.relativePath, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "${file.mimeType} · ${file.sizeBytes} bytes · ${file.sha256.take(12)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.tertiary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIconButton(
                icon = Icons.Filled.ContentCopy,
                description = "Copy file metadata",
                onClick = {
                    copyToClipboard(file.toClipboardMetadata())
                    setStatus("Copied metadata for ${file.relativePath}")
                },
            )
            ActionIconButton(
                icon = Icons.Filled.Edit,
                description = "Rename workspace file",
                onClick = {
                    modalRequester.request(
                        ComposeContentModal(title = "Rename file") { dismiss ->
                            RenameFileDialog(
                                currentName = file.relativePath.substringAfterLast('/'),
                                onCancel = dismiss,
                                onRename = { name ->
                                    runCatching { workspaceFileService.renameFile(file.id, name) }
                                        .onSuccess {
                                            setStatus("Renamed to ${it.relativePath}")
                                            refresh()
                                            dismiss()
                                        }.onFailure {
                                            setStatus(it.toUiErrorMessage())
                                        }
                                },
                            )
                        },
                    )
                },
            )
            if (file.mimeType == CANVAS_MIME_TYPE) {
                ActionIconButton(
                    icon = Icons.Filled.FileOpen,
                    description = "Open canvas document",
                    enabled = !locked,
                    onClick = openCanvas,
                )
            }
            if (file.mimeType == "image/svg+xml" || file.relativePath.endsWith(".svg", ignoreCase = true)) {
                ActionIconButton(
                    icon = Icons.Filled.FileOpen,
                    description = "Import SVG into canvas",
                    enabled = !locked,
                    onClick = importSvg,
                )
            }
            ActionIconButton(
                icon = Icons.Filled.Delete,
                description = "Delete workspace file",
                onClick = {
                    modalRequester.requestConfirmation(
                        ComposeConfirmationModal(
                            title = "Delete workspace file?",
                            message = "Delete '${file.relativePath}' from the managed workspace and metadata store.",
                            confirmDescription = "Delete workspace file",
                        ) {
                            workspaceFileService.deleteFile(file.id)
                            setStatus("Deleted ${file.relativePath}")
                            refresh()
                        },
                    )
                },
            )
        }
    }
}

/** Formats the complete file metadata used by the copy action. */
internal fun WorkspaceFile.toClipboardMetadata(): String =
    buildString {
        appendLine("path=$relativePath")
        appendLine("mimeType=$mimeType")
        appendLine("sizeBytes=$sizeBytes")
        appendLine("sha256=$sha256")
    }.trimEnd()

@Composable
private fun RenameFileDialog(
    currentName: String,
    onCancel: () -> Unit,
    onRename: (String) -> Unit,
) {
    var name by remember(currentName) { mutableStateOf(currentName) }
    ModalDialogLayout(
        body = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("File name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        footer = {
            modalSecondaryButton(label = "Cancel", onClick = onCancel)
            modalPrimaryButton(
                label = "Rename",
                enabled = name.isNotBlank(),
                onClick = { onRename(name.trim()) },
            )
        },
    )
}
