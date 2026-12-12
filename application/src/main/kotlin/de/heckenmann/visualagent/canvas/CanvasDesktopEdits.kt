package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.error.CanvasOperationException
import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.protocol.CanvasFigureTransform

internal fun CanvasSnapshot.applyDesktopEdit(edit: CanvasEdit): CanvasSnapshot {
    val transforms = edit.transforms.associateBy(CanvasFigureTransform::index)
    if (edit.selection.any { it !in figures.indices } ||
        transforms.size != edit.transforms.size ||
        transforms.keys.any { it !in figures.indices }
    ) {
        throw CanvasOperationException("Invalid canvas edit", "Select existing figures and try again.")
    }
    val edited =
        if (edit.deleteSelection) {
            figures.filterNot { it.index in edit.selection }.mapIndexed { index, figure -> figure.copy(index = index) }
        } else {
            figures.map { figure -> transforms[figure.index]?.let(figure::transformed) ?: figure }
        }
    return copy(
        figureCount = edited.size,
        figures = edited,
        selectedFigureIndices = if (edit.deleteSelection) emptySet() else edit.selection,
    )
}

private fun CanvasFigureSnapshot.transformed(transform: CanvasFigureTransform): CanvasFigureSnapshot {
    val points = transform.points.map { CanvasPoint(it.x, it.y) }
    val bend = transform.bend?.let { CanvasPoint(it.x, it.y) }
    val expectedPoints =
        when (type) {
            "line" -> 2..2
            "stroke" -> 2..InMemoryCanvasService.MAX_STROKE_POINTS
            else -> 0..0
        }
    val coordinates = listOf(transform.x, transform.y, transform.width, transform.height, transform.rotation)
    if (coordinates.any { !it.toFloat().isFinite() } ||
        transform.width < 0 ||
        transform.height < 0 ||
        points.size !in expectedPoints ||
        points.any { !it.x.toFloat().isFinite() || !it.y.toFloat().isFinite() } ||
        (bend != null && (type != "line" || !bend.x.toFloat().isFinite() || !bend.y.toFloat().isFinite()))
    ) {
        throw CanvasOperationException("Invalid canvas geometry", "Adjust the figure and try again.")
    }
    return copy(
        x = transform.x,
        y = transform.y,
        width = transform.width,
        height = transform.height,
        points = points,
        rotation = transform.rotation,
        bend = bend,
    )
}

internal fun CanvasFigureSnapshot.resized(
    newWidth: Double,
    newHeight: Double,
): CanvasFigureSnapshot {
    val horizontal = if (width > 0) newWidth / width else 1.0
    val vertical = if (height > 0) newHeight / height else 1.0
    return copy(
        width = newWidth,
        height = newHeight,
        points = points.map { CanvasPoint(it.x * horizontal, it.y * vertical) },
        bend = bend?.let { CanvasPoint(it.x * horizontal, it.y * vertical) },
    )
}
