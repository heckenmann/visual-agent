package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.error.CanvasOperationException
import de.heckenmann.visualagent.model.CanvasMindMap
import de.heckenmann.visualagent.model.CanvasMindMapCommand
import de.heckenmann.visualagent.protocol.CANVAS_STROKE_POINT_LIMIT
import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.workspace.WorkspaceFileService
import org.springframework.stereotype.Service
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
    internal val lock = Any()
    private val loadedDocument = loadDefaultCanvasDocument()
    internal val figures = mutableListOf<CanvasFigureSnapshot>().apply { addAll(loadedDocument.figures) }
    internal val mindMaps = mutableListOf<CanvasMindMap>().apply { addAll(loadedDocument.mindMaps) }
    internal val selectedFigureIndices = mutableSetOf<Int>()
    private val undoStates = mutableListOf<CanvasSnapshot>()
    private val redoStates = mutableListOf<CanvasSnapshot>()
    internal final var revision = 0L
        internal set
    private var lastCommittedSnapshot = toSnapshot().historyCopy()
    internal val canUndo: Boolean
        get() = undoStates.isNotEmpty()
    internal val canRedo: Boolean
        get() = redoStates.isNotEmpty()

    override fun snapshot(): CanvasSnapshot =
        synchronized(lock) {
            toSnapshot()
        }

    override fun clear(): CanvasSnapshot =
        synchronized(lock) {
            figures.clear()
            mindMaps.clear()
            selectedFigureIndices.clear()
            persistMutation()
        }

    override fun undo(): CanvasSnapshot =
        synchronized(lock) {
            if (undoStates.isEmpty()) return@synchronized toSnapshot()
            redoStates += lastCommittedSnapshot
            restoreHistoryState(undoStates.removeAt(undoStates.lastIndex))
        }

    override fun redo(): CanvasSnapshot =
        synchronized(lock) {
            if (redoStates.isEmpty()) return@synchronized toSnapshot()
            undoStates += lastCommittedSnapshot
            restoreHistoryState(redoStates.removeAt(redoStates.lastIndex))
        }

    override fun applyMindMapCommand(command: CanvasMindMapCommand): CanvasSnapshot =
        synchronized(lock) {
            applyMindMap(command)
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
    ): CanvasSnapshot = moveCanvasFigure(index, deltaX, deltaY)

    override fun resizeFigure(
        index: Int,
        width: Double,
        height: Double,
    ): CanvasSnapshot = resizeCanvasFigure(index, width, height)

    override fun deleteSelectedFigures(): CanvasSnapshot =
        synchronized(lock) {
            deleteCanvasSelection()
        }

    override fun applyEdit(edit: CanvasEdit): CanvasSnapshot =
        synchronized(lock) {
            requireRevision(edit.revision)
            applyMindMapDesktopEdit(edit)
        }

    private fun requireRevision(expectedRevision: Long) {
        if (expectedRevision != revision) {
            throw CanvasOperationException("Canvas changed", "The canvas was updated while you were editing. Try the gesture again.")
        }
    }

    internal fun persistMutation(): CanvasSnapshot {
        recordUndoPoint()
        revision++
        return toSnapshot().also {
            lastCommittedSnapshot = it.historyCopy()
            persistDefaultDocument(it)
        }
    }

    internal fun recordUndoPoint() {
        undoStates += lastCommittedSnapshot
        if (undoStates.size > MAX_UNDO_STATES) undoStates.removeAt(0)
        redoStates.clear()
    }

    internal fun restoreHistoryState(snapshot: CanvasSnapshot): CanvasSnapshot {
        figures.clear()
        figures.addAll(snapshot.figures)
        mindMaps.clear()
        mindMaps.addAll(snapshot.mindMaps)
        selectedFigureIndices.clear()
        revision++
        return toSnapshot().also {
            lastCommittedSnapshot = it.historyCopy()
            persistDefaultDocument(it)
        }
    }

    internal fun CanvasSnapshot.historyCopy() = copy(selectedFigureIndices = emptySet(), canUndo = false, canRedo = false)

    override fun saveDocument(requestedName: String): CanvasDocumentReference = saveCanvasDocument(requestedName)

    override fun openDocument(
        id: String?,
        path: String?,
    ): CanvasSnapshot = openCanvasDocument(id, path)

    override fun captureImage(format: String): CanvasImageSnapshot = captureCanvasImage(format)

    internal fun commitLoadedDocument(snapshot: CanvasSnapshot): CanvasSnapshot {
        figures.clear()
        figures.addAll(snapshot.figures)
        mindMaps.clear()
        mindMaps.addAll(snapshot.mindMaps)
        selectedFigureIndices.clear()
        revision = snapshot.revision
        return toSnapshot().also {
            lastCommittedSnapshot = it.historyCopy()
            persistDefaultDocument(it)
        }
    }

    internal companion object {
        private const val MAX_UNDO_STATES = 100
        const val CANVAS_DIRECTORY = "canvas"
        const val DEFAULT_DOCUMENT_NAME = "current.canvas"
        const val DEFAULT_EXPLICIT_DOCUMENT_NAME = "canvas.canvas"
        const val MIN_FIGURE_SIZE = 8.0
        const val MAX_STROKE_POINTS = CANVAS_STROKE_POINT_LIMIT
        const val MAX_IMPORTED_FIGURES = 2_000
    }
}
