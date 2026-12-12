package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.error.CanvasOperationException
import de.heckenmann.visualagent.workspace.WorkspaceFilePaths
import kotlin.io.path.readText

internal fun InMemoryCanvasService.saveCanvasDocument(requestedName: String): CanvasDocumentReference {
    val record =
        workspaceFileService.createManagedFile(
            directoryName = InMemoryCanvasService.CANVAS_DIRECTORY,
            requestedName = requestedName.ifBlank { InMemoryCanvasService.DEFAULT_EXPLICIT_DOCUMENT_NAME }.withCanvasExtension(),
            bytes = CanvasDocumentCodec.encode(snapshot()).toByteArray(Charsets.UTF_8),
            mimeType = WorkspaceFilePaths.CANVAS_MIME_TYPE,
        )
    return CanvasDocumentReference(
        id = record.id,
        relativePath = record.relativePath,
        mimeType = record.mimeType,
        sha256 = record.sha256,
    )
}

internal fun InMemoryCanvasService.openCanvasDocument(
    id: String?,
    path: String?,
): CanvasSnapshot =
    synchronized(lock) {
        val record = workspaceFileService.requireFile(id, path)
        if (record.mimeType != WorkspaceFilePaths.CANVAS_MIME_TYPE) {
            throw CanvasOperationException("Invalid canvas document", "Choose a managed .canvas file.")
        }
        val next =
            try {
                val content = workspaceFileService.resolveManagedPath(record.relativePath).readText(Charsets.UTF_8)
                val document = CanvasDocumentCodec.decode(content)
                val loaded = normalizeImageReferences(document.figures)
                toSnapshot()
                    .copy(
                        figureCount = loaded.size,
                        figures = loaded,
                        mindMaps = document.mindMaps,
                        selectedFigureIndices = emptySet(),
                        revision = revision + 1,
                    )
            } catch (failure: Exception) {
                throw CanvasOperationException(
                    "Could not open canvas document",
                    "Check that the file is a supported canvas document and that the workspace is writable.",
                    cause = failure,
                )
            }
        recordUndoPoint()
        commitLoadedDocument(next)
    }

internal fun InMemoryCanvasService.captureCanvasImage(format: String): CanvasImageSnapshot {
    val normalizedFormat = format.lowercase().ifBlank { "png" }
    require(normalizedFormat == "png") { "Only PNG canvas capture is supported during the Compose migration" }
    val snapshot = snapshot()
    val (width, height) = CanvasCaptureLimits.dimensions(snapshot)
    return CanvasImageSnapshot(
        format = "png",
        mimeType = "image/png",
        bytes = CanvasPngRenderer.render(snapshot, width, height, ::readCaptureImage),
        width = width,
        height = height,
    )
}
