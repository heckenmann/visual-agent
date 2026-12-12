package de.heckenmann.visualagent.ui.files

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import de.heckenmann.visualagent.protocol.WorkspaceDownload
import de.heckenmann.visualagent.protocol.WorkspaceFile
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import de.heckenmann.visualagent.ui.components.PanelEmptyState
import de.heckenmann.visualagent.ui.components.ScrollableColumn
import de.heckenmann.visualagent.ui.modal.ComposeModalRequester

/** Renders the filtered folder contents and delegates each row action to the browser panel. */
@Composable
internal fun WorkspaceFileResults(
    listing: WorkspaceBrowserListing,
    visibleFiles: List<WorkspaceFile>,
    currentDirectory: String,
    downloads: List<WorkspaceDownload>,
    downloadControls: WorkspaceDownloadControls,
    workspaceFileService: WorkspaceFilePort,
    modalRequester: ComposeModalRequester,
    refresh: () -> Unit,
    setStatus: (String) -> Unit,
    onOpenDirectory: (String) -> Unit,
    onOpenCanvas: (WorkspaceFile) -> Unit,
    onImportSvg: (WorkspaceFile) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentDownloads = downloads.filter { it.relativePath.substringBeforeLast('/', "") == currentDirectory }
    ScrollableColumn("Workspace files scrollbar", modifier) {
        if (listing.directories.isEmpty() && visibleFiles.isEmpty() && currentDownloads.isEmpty()) {
            PanelEmptyState(
                title = "No matching files",
                body = "Import a file, sync the workspace directory, or change the current filter.",
            )
        } else {
            listing.directories.forEach { directory ->
                WorkspaceDirectoryRow(
                    directory = directory,
                    activeDownloads = downloads.count { it.relativePath.substringBeforeLast('/', "") == directory.relativePath },
                    onOpen = { onOpenDirectory(directory.relativePath) },
                )
            }
            currentDownloads.forEach { download ->
                WorkspaceDownloadRow(
                    download = download,
                    controlsEnabled = downloadControls.isEnabled(download.id),
                    onPause = { downloadControls.run(download.id, "pause") { workspaceFileService.pauseDownload(download.id) } },
                    onResume = { downloadControls.run(download.id, "resume") { workspaceFileService.resumeDownload(download.id) } },
                    onCancel = { downloadControls.run(download.id, "cancel") { workspaceFileService.cancelDownload(download.id) } },
                )
            }
            visibleFiles.forEach { file ->
                WorkspaceFileRow(
                    file = file,
                    workspaceFileService = workspaceFileService,
                    openCanvas = { onOpenCanvas(file) },
                    importSvg = { onImportSvg(file) },
                    modalRequester = modalRequester,
                    refresh = refresh,
                    setStatus = setStatus,
                    locked = downloads.any { it.relativePath == file.relativePath },
                )
            }
        }
    }
}
