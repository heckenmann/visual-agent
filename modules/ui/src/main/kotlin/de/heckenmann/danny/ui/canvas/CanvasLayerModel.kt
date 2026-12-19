/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.canvas

import de.heckenmann.danny.protocol.CanvasFigureSnapshot
import de.heckenmann.danny.protocol.CanvasSnapshot

/**
 * A canvas layer row with its display name and selection state.
 */
internal data class CanvasLayerRow(
    /** Stable identifier of the canvas layer or grouped figure set. */
    val id: String,
    /** Figure identifiers represented by this row. */
    val figureIds: List<String>,
    /** Figure, group, or mind-map kind represented by the row. */
    val type: String,
    /** User-facing label displayed for the layer. */
    val label: String,
    /** Highest canvas index among the row's figures. */
    val frontmostIndex: Int,
)

internal fun CanvasSnapshot.canvasLayers(): List<CanvasLayerRow> {
    val groups =
        figures.groupBy { figure ->
            figure.mindMapId?.let { "mind-map:$it" } ?: figure.groupId?.let { "group:$it" } ?: "figure:${figure.id}"
        }
    return groups.values
        .map { members ->
            val mindMapId = members.first().mindMapId
            val groupId = members.first().groupId
            val title =
                members.firstOrNull { it.mindMapRole == "node-card" && it.content.isNotBlank() }?.content
                    ?: members.firstOrNull { it.mindMapRole == "node-label" && it.content.isNotBlank() }?.content
            CanvasLayerRow(
                id = mindMapId?.let { "mind-map:$it" } ?: groupId?.let { "group:$it" } ?: "figure:${members.first().id}",
                figureIds = members.sortedBy(CanvasFigureSnapshot::index).map(CanvasFigureSnapshot::id),
                type =
                    when {
                        mindMapId != null -> "mind-map"
                        groupId != null -> "group"
                        else -> members.first().type
                    },
                label =
                    when {
                        mindMapId != null -> "Mind map · ${title ?: "Untitled"}"
                        groupId != null -> "Group · ${members.size} layers"
                        else -> members.first().layerLabel()
                    },
                frontmostIndex = members.maxOf(CanvasFigureSnapshot::index),
            )
        }.sortedByDescending(CanvasLayerRow::frontmostIndex)
}

internal fun CanvasFigureSnapshot.layerLabel(): String =
    displayName?.trim()?.takeIf(String::isNotEmpty) ?: when (type.lowercase()) {
        "text" -> "Text"
        "image" -> "Image"
        "rectangle", "rect" -> "Rectangle"
        "circle" -> "Circle"
        "line" -> "Line"
        "stroke" -> "Freehand drawing"
        else -> type.replaceFirstChar(Char::uppercase)
    }

internal fun List<CanvasLayerRow>.move(
    fromIndex: Int,
    toIndex: Int,
): List<CanvasLayerRow> {
    if (fromIndex !in indices || toIndex !in indices || fromIndex == toIndex) return this
    val moved = toMutableList()
    moved.add(toIndex, moved.removeAt(fromIndex))
    return moved
}

internal fun List<CanvasLayerRow>.moveSelection(
    fromIndex: Int,
    toIndex: Int,
    selectedFigureIds: Set<String>,
): List<CanvasLayerRow> {
    val singleMove = move(fromIndex, toIndex)
    val draggedId = getOrNull(fromIndex)?.id ?: return singleMove
    val selectedRows = filter { row -> row.figureIds.any(selectedFigureIds::contains) }
    if (selectedRows.size < 2 || selectedRows.none { it.id == draggedId }) return singleMove

    val previewIndex = singleMove.indexOfFirst { it.id == draggedId }
    val anchorId =
        singleMove
            .drop(previewIndex + 1)
            .firstOrNull { row -> row.figureIds.none(selectedFigureIds::contains) }
            ?.id
    val remaining = filterNot { row -> row.figureIds.any(selectedFigureIds::contains) }.toMutableList()
    val insertionIndex = anchorId?.let { id -> remaining.indexOfFirst { it.id == id } } ?: remaining.size
    remaining.addAll(insertionIndex, selectedRows)
    return remaining
}

/** Returns the layer immediately behind the moved selection, in front-to-back order. */
internal fun List<CanvasLayerRow>.beforeFigureId(
    movedRowId: String,
    movedFigureIds: Set<String>,
): String? {
    val index = indexOfFirst { it.id == movedRowId }
    if (index < 0) return null
    return drop(index + 1)
        .firstOrNull { row -> row.figureIds.none(movedFigureIds::contains) }
        ?.figureIds
        ?.firstOrNull()
}
