package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.error.CanvasOperationException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

internal fun InMemoryCanvasService.addFigure(
    type: String,
    x: Double,
    y: Double,
    width: Double,
    height: Double,
    content: String = "",
    color: String = "",
    strokeWidth: Double = 1.0,
    points: List<CanvasPoint> = emptyList(),
    strokeColor: String? = null,
) {
    figures +=
        CanvasFigureSnapshot(
            index = figures.size,
            type = type,
            x = x,
            y = y,
            width = width,
            height = height,
            content = content,
            color = color,
            strokeWidth = strokeWidth,
            points = points,
            strokeColor = strokeColor,
        )
    selectedFigureIndices.clear()
    selectedFigureIndices.add(figures.lastIndex)
}

internal fun InMemoryCanvasService.requireFigure(index: Int): CanvasFigureSnapshot =
    figures.getOrNull(index)
        ?: throw CanvasOperationException(
            summary = "Figure not found",
            detail = "The requested canvas figure does not exist. Select an existing figure and try again.",
            retryable = false,
        )

internal fun InMemoryCanvasService.reindexFigures() {
    for (index in figures.indices) {
        figures[index] = figures[index].copy(index = index)
    }
}

internal fun InMemoryCanvasService.toSnapshot(): CanvasSnapshot =
    CanvasSnapshot(
        figureCount = figures.size,
        zoomPercent = 100,
        gridVisible = true,
        selectedFigureIndices = selectedFigureIndices.filter { it in figures.indices }.toSortedSet(),
        figures = figures.toList(),
        revision = revision,
        mindMaps = mindMaps.toList(),
        canUndo = canUndo,
        canRedo = canRedo,
    )

internal fun CanvasFigureSnapshot.contains(
    pointX: Double,
    pointY: Double,
): Boolean =
    pointX >= x &&
        pointY >= y &&
        pointX <= x + width &&
        pointY <= y + height

internal fun InMemoryCanvasService.loadDefaultDocument(): List<CanvasFigureSnapshot> = loadDefaultCanvasDocument().figures

internal fun InMemoryCanvasService.loadDefaultCanvasDocument(): CanvasDocument {
    val path = defaultDocumentPath()
    return if (path.exists()) {
        runCatching {
            CanvasDocumentCodec.decode(path.readText(Charsets.UTF_8)).let { document ->
                document.copy(figures = normalizeImageReferences(document.figures))
            }
        }.getOrDefault(CanvasDocument(version = CanvasDocumentCodec.VERSION, zoomPercent = 100, gridVisible = true, figures = emptyList()))
    } else {
        CanvasDocument(version = CanvasDocumentCodec.VERSION, zoomPercent = 100, gridVisible = true, figures = emptyList())
    }
}

internal fun InMemoryCanvasService.persistDefaultDocument(snapshot: CanvasSnapshot) {
    val path = defaultDocumentPath()
    path.parent.createDirectories()
    val temporary = Files.createTempFile(path.parent, ".current-canvas-", ".tmp")
    try {
        temporary.writeText(CanvasDocumentCodec.encode(snapshot), Charsets.UTF_8)
        try {
            Files.move(temporary, path, ATOMIC_MOVE, REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temporary, path, REPLACE_EXISTING)
        }
    } finally {
        Files.deleteIfExists(temporary)
    }
}

internal fun InMemoryCanvasService.defaultDocumentPath() =
    workspaceFileService
        .workspaceRoot()
        .resolve(InMemoryCanvasService.CANVAS_DIRECTORY)
        .resolve(InMemoryCanvasService.DEFAULT_DOCUMENT_NAME)

internal fun String.withCanvasExtension(): String = if (endsWith(".canvas", ignoreCase = true)) this else "$this.canvas"

internal fun List<CanvasPoint>.distinctAdjacent(): List<CanvasPoint> {
    val result = mutableListOf<CanvasPoint>()
    forEach { point ->
        if (result.lastOrNull() != point) result += point
    }
    return result
}
