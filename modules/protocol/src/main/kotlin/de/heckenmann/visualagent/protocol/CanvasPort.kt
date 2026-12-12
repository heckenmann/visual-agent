package de.heckenmann.visualagent.protocol

import de.heckenmann.visualagent.model.CanvasMindMap
import de.heckenmann.visualagent.model.CanvasMindMapCommand
import kotlinx.serialization.Serializable

/** Maximum number of points kept in a freehand stroke. */
const val CANVAS_STROKE_POINT_LIMIT = 2000

/** Maximum source size accepted for one SVG Canvas import. */
const val MAX_CANVAS_SVG_IMPORT_BYTES = 1_048_576

/** Toolkit-neutral canvas operations exposed across the UI/application boundary. */
interface CanvasPort {
    /** Reads the current canvas snapshot. */
    fun snapshot(): CanvasSnapshot

    /** Removes all figures and returns the resulting snapshot. */
    fun clear(): CanvasSnapshot

    /** Restores the previous server-owned canvas state when one is available. */
    fun undo(): CanvasSnapshot = throw UnsupportedOperationException("Canvas undo is not available")

    /** Reapplies the next server-owned canvas state when one is available. */
    fun redo(): CanvasSnapshot = throw UnsupportedOperationException("Canvas redo is not available")

    /** Applies one semantic mind-map operation and returns the rendered canvas and logical hierarchy. */
    fun applyMindMapCommand(command: CanvasMindMapCommand): CanvasSnapshot =
        throw UnsupportedOperationException("Canvas mind maps are not available")

    /** Adds editable text and returns the resulting snapshot. */
    fun drawText(
        text: String,
        x: Double,
        y: Double,
        color: String,
    ): CanvasSnapshot

    /** Adds an editable rectangle and returns the resulting snapshot. */
    fun drawRect(
        x: Double,
        y: Double,
        width: Double,
        height: Double,
        fillColor: String,
        strokeColor: String?,
    ): CanvasSnapshot

    /** Adds an editable line and returns the resulting snapshot. */
    fun drawLine(
        x1: Double,
        y1: Double,
        x2: Double,
        y2: Double,
        color: String,
        width: Double,
    ): CanvasSnapshot

    /** Adds a freehand stroke against the document revision observed when the gesture started. */
    fun drawStroke(
        points: List<CanvasPoint>,
        color: String,
        width: Double,
        expectedRevision: Long,
    ): CanvasSnapshot

    /** Adds an editable circle and returns the resulting snapshot. */
    fun drawCircle(
        centerX: Double,
        centerY: Double,
        radius: Double,
        fillColor: String,
    ): CanvasSnapshot

    /** Imports a complete SVG through the application-owned shared converter. */
    fun importSvg(svg: String): CanvasSvgImportResult = throw UnsupportedOperationException("Canvas SVG import is not available")

    /** Adds an image figure from a managed workspace-relative path. */
    fun insertImage(path: String): CanvasSnapshot

    /** Replaces the current selection with the supplied figure indices. */
    fun selectFigures(indices: Set<Int>): CanvasSnapshot

    /** Selects the top-most figure at the supplied canvas coordinate. */
    fun selectAt(
        x: Double,
        y: Double,
    ): CanvasSnapshot

    /** Moves one figure by a delta and selects it. */
    fun moveFigure(
        index: Int,
        deltaX: Double,
        deltaY: Double,
    ): CanvasSnapshot

    /** Resizes one figure and selects it. */
    fun resizeFigure(
        index: Int,
        width: Double,
        height: Double,
    ): CanvasSnapshot

    /** Deletes all currently selected figures. */
    fun deleteSelectedFigures(): CanvasSnapshot

    /** Applies a completed desktop gesture against the document revision it observed. */
    fun applyEdit(edit: CanvasEdit): CanvasSnapshot

    /** Saves the current editable document into the managed workspace. */
    fun saveDocument(requestedName: String): CanvasDocumentReference

    /** Opens an editable document by ID or relative path. */
    fun openDocument(
        id: String?,
        path: String?,
    ): CanvasSnapshot

    /** Captures the current canvas as encoded image bytes. */
    fun captureImage(format: String): CanvasImageSnapshot
}

/** Result of inserting one SVG composition, including any fidelity warnings. */
@Serializable
data class CanvasSvgImportResult(
    val snapshot: CanvasSnapshot,
    val warnings: List<String>,
)

/** Immutable canvas state transferred to the presentation client. */
@Serializable
data class CanvasSnapshot(
    val figureCount: Int,
    val zoomPercent: Int,
    val gridVisible: Boolean,
    val selectedFigureIndices: Set<Int> = emptySet(),
    val figures: List<CanvasFigureSnapshot>,
    val revision: Long = 0,
    val mindMaps: List<CanvasMindMap> = emptyList(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
)

/** Immutable summary of one canvas figure. */
@Serializable
data class CanvasFigureSnapshot(
    val index: Int,
    val type: String,
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
    val content: String = "",
    val color: String = "",
    val strokeWidth: Double = 1.0,
    val points: List<CanvasPoint> = emptyList(),
    val strokeColor: String? = null,
    val rotation: Double = 0.0,
    val bend: CanvasPoint? = null,
    val mindMapId: String? = null,
    val mindMapNodeId: String? = null,
    val mindMapRole: String? = null,
)

/** Point used by freehand canvas strokes. */
@Serializable
data class CanvasPoint(
    val x: Double,
    val y: Double,
)

/** Reference to a persisted editable canvas document. */
@Serializable
data class CanvasDocumentReference(
    val id: String,
    val relativePath: String,
    val mimeType: String,
    val sha256: String,
)

/** Encoded image produced by a canvas capture operation. */
@Serializable
data class CanvasImageSnapshot(
    val format: String,
    val mimeType: String,
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
)
