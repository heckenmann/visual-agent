package de.heckenmann.visualagent.canvas

import java.nio.file.Path

/** Resolves legacy absolute references only within the managed root, then reads a registered, bounded file. */
internal fun InMemoryCanvasService.readCaptureImage(reference: String): ByteArray {
    val relative = managedImageReference(reference)
    val record = workspaceFileService.requireFile(null, relative)
    return workspaceFileService.readBytes(record, CanvasCaptureLimits.MAX_IMAGE_BYTES)
}

internal fun InMemoryCanvasService.normalizeImageReferences(figures: List<CanvasFigureSnapshot>): List<CanvasFigureSnapshot> =
    figures.map { figure ->
        if (figure.type == "image") {
            runCatching { figure.copy(content = managedImageReference(figure.content)) }.getOrDefault(figure)
        } else {
            figure
        }
    }

private fun InMemoryCanvasService.managedImageReference(reference: String): String {
    val path = Path.of(reference)
    if (!path.isAbsolute) return reference
    val root = workspaceFileService.workspaceRoot()
    require(path.normalize().startsWith(root)) { "Canvas image is outside the managed workspace" }
    return root.relativize(path.normalize()).toString()
}
