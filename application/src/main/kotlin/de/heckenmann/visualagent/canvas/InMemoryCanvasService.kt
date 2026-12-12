package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.error.CanvasOperationException
import de.heckenmann.visualagent.protocol.CANVAS_STROKE_POINT_LIMIT
import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.workspace.WorkspaceFilePaths
import de.heckenmann.visualagent.workspace.WorkspaceFileService
import org.springframework.stereotype.Service
import kotlin.io.path.readText
import kotlin.math.max

/**
 * Toolkit-neutral canvas service used by model tools during the Compose migration.
 *
 * The service preserves the existing tool-call contract while the visual editor is rebuilt with Compose-native rendering
 * and persistence.
 */
@Service
class InMemoryCanvasService(
    internal val workspaceFileService: WorkspaceFileService,
) : CanvasOperations {
    private val lock = Any()
    internal val figures = mutableListOf<CanvasFigureSnapshot>().apply { addAll(loadDefaultDocument()) }
    internal val selectedFigureIndices = mutableSetOf<Int>()
    internal final var revision = 0L
        private set

    override fun snapshot(): CanvasSnapshot =
        synchronized(lock) {
            toSnapshot()
        }

    override fun clear(): CanvasSnapshot =
        synchronized(lock) {
            figures.clear()
            selectedFigureIndices.clear()
            persistMutation()
        }

    override fun drawText(
        text: String,
        x: Double,
        y: Double,
        color: String,
    ): CanvasSnapshot =
        synchronized(lock) {
            addFigure(type = "text", x = x, y = y, width = max(80.0, text.length * 8.0), height = 24.0, content = text, color = color)
            persistMutation()
        }

    override fun drawRect(
        x: Double,
        y: Double,
        width: Double,
        height: Double,
        fillColor: String,
        strokeColor: String?,
    ): CanvasSnapshot =
        synchronized(lock) {
            addFigure(type = "rectangle", x = x, y = y, width = width, height = height, color = fillColor, strokeColor = strokeColor)
            persistMutation()
        }

    override fun drawLine(
        x1: Double,
        y1: Double,
        x2: Double,
        y2: Double,
        color: String,
        width: Double,
    ): CanvasSnapshot =
        synchronized(lock) {
            val x = minOf(x1, x2)
            val y = minOf(y1, y2)
            addFigure(
                type = "line",
                x = x,
                y = y,
                width = kotlin.math.abs(x2 - x1),
                height = kotlin.math.abs(y2 - y1),
                color = color,
                strokeWidth = width,
                points = listOf(CanvasPoint(x1 - x, y1 - y), CanvasPoint(x2 - x, y2 - y)),
            )
            persistMutation()
        }

    override fun drawStroke(
        points: List<CanvasPoint>,
        color: String,
        width: Double,
        expectedRevision: Long?,
    ): CanvasSnapshot =
        synchronized(lock) {
            if (expectedRevision != null) requireRevision(expectedRevision)
            val normalizedPoints = points.distinctAdjacent().take(MAX_STROKE_POINTS)
            if (normalizedPoints.size < 2) {
                throw CanvasOperationException("Invalid freehand stroke", "A freehand stroke requires at least two distinct points.")
            }
            val minX = normalizedPoints.minOf(CanvasPoint::x)
            val minY = normalizedPoints.minOf(CanvasPoint::y)
            val maxX = normalizedPoints.maxOf(CanvasPoint::x)
            val maxY = normalizedPoints.maxOf(CanvasPoint::y)
            addFigure(
                type = "stroke",
                x = minX,
                y = minY,
                width = (maxX - minX).coerceAtLeast(width),
                height = (maxY - minY).coerceAtLeast(width),
                color = color,
                strokeWidth = width,
                points = normalizedPoints.map { CanvasPoint(it.x - minX, it.y - minY) },
            )
            persistMutation()
        }

    override fun drawCircle(
        centerX: Double,
        centerY: Double,
        radius: Double,
        fillColor: String,
    ): CanvasSnapshot =
        synchronized(lock) {
            addFigure(
                type = "circle",
                x = centerX - radius,
                y = centerY - radius,
                width = radius * 2.0,
                height = radius * 2.0,
                color = fillColor,
            )
            persistMutation()
        }

    override fun importFigures(figures: List<CanvasFigureSnapshot>): CanvasSnapshot =
        synchronized(lock) {
            require(figures.isNotEmpty()) { "SVG contains no supported drawable elements." }
            require(figures.size <= MAX_IMPORTED_FIGURES) { "SVG contains too many drawable elements." }
            require(
                figures.all { figure ->
                    listOf(figure.x, figure.y, figure.width, figure.height, figure.strokeWidth).all(Double::isFinite) &&
                        figure.width > 0 &&
                        figure.height > 0 &&
                        figure.points.all { it.x.isFinite() && it.y.isFinite() } &&
                        figure.points.size <= MAX_STROKE_POINTS
                },
            ) { "SVG contains invalid or excessive figure geometry." }
            val firstIndex = this.figures.size
            this.figures += figures.mapIndexed { offset, figure -> figure.copy(index = firstIndex + offset) }
            selectedFigureIndices.clear()
            selectedFigureIndices.addAll(firstIndex until this.figures.size)
            persistMutation()
        }

    override fun insertImage(path: String): CanvasSnapshot =
        synchronized(lock) {
            addFigure(type = "image", x = 0.0, y = 0.0, width = 320.0, height = 240.0, content = path)
            persistMutation()
        }

    override fun selectFigures(indices: Set<Int>): CanvasSnapshot =
        synchronized(lock) {
            selectedFigureIndices.clear()
            selectedFigureIndices.addAll(indices.filter { it in figures.indices })
            toSnapshot()
        }

    override fun selectAt(
        x: Double,
        y: Double,
    ): CanvasSnapshot =
        synchronized(lock) {
            selectedFigureIndices.clear()
            figures
                .asReversed()
                .firstOrNull { it.contains(x, y) }
                ?.index
                ?.let(selectedFigureIndices::add)
            toSnapshot()
        }

    override fun moveFigure(
        index: Int,
        deltaX: Double,
        deltaY: Double,
    ): CanvasSnapshot =
        synchronized(lock) {
            val figure = requireFigure(index)
            figures[index] = figure.copy(x = figure.x + deltaX, y = figure.y + deltaY)
            selectedFigureIndices.clear()
            selectedFigureIndices.add(index)
            persistMutation()
        }

    override fun resizeFigure(
        index: Int,
        width: Double,
        height: Double,
    ): CanvasSnapshot =
        synchronized(lock) {
            val figure = requireFigure(index)
            figures[index] = figure.resized(width.coerceAtLeast(MIN_FIGURE_SIZE), height.coerceAtLeast(MIN_FIGURE_SIZE))
            selectedFigureIndices.clear()
            selectedFigureIndices.add(index)
            persistMutation()
        }

    override fun deleteSelectedFigures(): CanvasSnapshot =
        synchronized(lock) {
            val sorted = selectedFigureIndices.sortedDescending()
            for (index in sorted) {
                if (index in figures.indices) {
                    figures.removeAt(index)
                }
            }
            reindexFigures()
            selectedFigureIndices.clear()
            persistMutation()
        }

    override fun applyEdit(edit: CanvasEdit): CanvasSnapshot =
        synchronized(lock) {
            requireRevision(edit.revision)
            val next = toSnapshot().applyDesktopEdit(edit)
            if (next.figures != figures) {
                persistDefaultDocument(next)
                figures.clear()
                figures.addAll(next.figures)
                revision++
            }
            selectedFigureIndices.clear()
            selectedFigureIndices.addAll(next.selectedFigureIndices)
            next.copy(revision = revision)
        }

    private fun requireRevision(expectedRevision: Long) {
        if (expectedRevision != revision) {
            throw CanvasOperationException("Canvas changed", "The canvas was updated while you were editing. Try the gesture again.")
        }
    }

    private fun persistMutation(): CanvasSnapshot {
        revision++
        return toSnapshot().also { persistDefaultDocument(it) }
    }

    override fun saveDocument(requestedName: String): CanvasDocumentReference {
        val record =
            workspaceFileService.createManagedFile(
                directoryName = CANVAS_DIRECTORY,
                requestedName = requestedName.ifBlank { DEFAULT_EXPLICIT_DOCUMENT_NAME }.withCanvasExtension(),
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

    override fun openDocument(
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
                    val loaded = normalizeImageReferences(CanvasDocumentCodec.decode(content).figures)
                    toSnapshot()
                        .copy(
                            figureCount = loaded.size,
                            figures = loaded,
                            selectedFigureIndices = emptySet(),
                            revision = revision + 1,
                        ).also { persistDefaultDocument(it) }
                } catch (failure: Exception) {
                    throw CanvasOperationException(
                        "Could not open canvas document",
                        "Check that the file is a supported canvas document and that the workspace is writable.",
                        cause = failure,
                    )
                }
            figures.clear()
            figures.addAll(next.figures)
            selectedFigureIndices.clear()
            revision = next.revision
            next
        }

    override fun captureImage(format: String): CanvasImageSnapshot {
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

    internal companion object {
        const val CANVAS_DIRECTORY = "canvas"
        const val DEFAULT_DOCUMENT_NAME = "current.canvas"
        const val DEFAULT_EXPLICIT_DOCUMENT_NAME = "canvas.canvas"
        const val MIN_FIGURE_SIZE = 8.0
        const val MAX_STROKE_POINTS = CANVAS_STROKE_POINT_LIMIT
        const val MAX_IMPORTED_FIGURES = 2_000
    }
}
