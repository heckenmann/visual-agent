/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.canvas

import de.heckenmann.danny.error.CanvasOperationException
import de.heckenmann.danny.protocol.CanvasEdit
import de.heckenmann.danny.protocol.CanvasSelectionAction
import de.heckenmann.danny.protocol.CanvasSelectionOperation
import java.util.UUID

internal fun InMemoryCanvasService.applyCanvasSelectionOperation(edit: CanvasEdit): CanvasSnapshot {
    val operation = requireNotNull(edit.selectionOperation)
    val selected = edit.selection.mapNotNull(figures::getOrNull).distinctBy(CanvasFigureSnapshot::id)
    if (selected.isEmpty()) throw CanvasOperationException("Select figures", "Select one or more figures first.")
    if (selected.any { it.mindMapId != null }) {
        throw CanvasOperationException("Mind maps stay together", "Use mind-map actions to change semantic map elements.")
    }
    if (operation.spacing?.let { !it.isFinite() || it < 0.0 } == true ||
        !operation.offsetX.isFinite() ||
        !operation.offsetY.isFinite()
    ) {
        throw CanvasOperationException(
            "Invalid layout spacing",
            "Spacing and duplicate offsets must be finite and spacing cannot be negative.",
        )
    }
    requireSelectionOperationFields(operation)

    when (operation.action) {
        CanvasSelectionAction.ALIGN_LEFT,
        CanvasSelectionAction.ALIGN_HORIZONTAL_CENTER,
        CanvasSelectionAction.ALIGN_RIGHT,
        CanvasSelectionAction.ALIGN_TOP,
        CanvasSelectionAction.ALIGN_VERTICAL_CENTER,
        CanvasSelectionAction.ALIGN_BOTTOM,
        -> alignSelection(selected, operation.action)
        CanvasSelectionAction.DISTRIBUTE_HORIZONTAL -> distributeSelection(selected, operation.spacing, horizontal = true)
        CanvasSelectionAction.DISTRIBUTE_VERTICAL -> distributeSelection(selected, operation.spacing, horizontal = false)
        CanvasSelectionAction.MATCH_WIDTH,
        CanvasSelectionAction.MATCH_HEIGHT,
        -> matchSelection(selected, operation)
        CanvasSelectionAction.GROUP -> groupSelection(selected)
        CanvasSelectionAction.UNGROUP -> ungroupSelection(selected)
        CanvasSelectionAction.DUPLICATE -> duplicateSelection(selected, operation)
    }
    reindexFigures()
    return persistMutation()
}

private fun InMemoryCanvasService.requireSelectionOperationFields(operation: CanvasSelectionOperation) {
    if (operation.action in
        setOf(
            CanvasSelectionAction.ALIGN_LEFT,
            CanvasSelectionAction.ALIGN_HORIZONTAL_CENTER,
            CanvasSelectionAction.ALIGN_RIGHT,
            CanvasSelectionAction.ALIGN_TOP,
            CanvasSelectionAction.ALIGN_VERTICAL_CENTER,
            CanvasSelectionAction.ALIGN_BOTTOM,
            CanvasSelectionAction.DISTRIBUTE_HORIZONTAL,
            CanvasSelectionAction.DISTRIBUTE_VERTICAL,
            CanvasSelectionAction.MATCH_WIDTH,
            CanvasSelectionAction.MATCH_HEIGHT,
            CanvasSelectionAction.GROUP,
        ) &&
        selectedFigureIndices.size < 2
    ) {
        throw CanvasOperationException("Select more figures", "This action needs at least two selected figures.")
    }
    if (operation.action in setOf(CanvasSelectionAction.GROUP, CanvasSelectionAction.UNGROUP, CanvasSelectionAction.DUPLICATE) &&
        selectedFigureIndices.isEmpty()
    ) {
        throw CanvasOperationException("Select figures", "This action needs a selection.")
    }
}

/**
 * A selected figure or group treated as one unit for canvas operations.
 */
private data class CanvasSelectionUnit(
    /** Selected figures that move together as a group or a single figure. */
    val figures: List<CanvasFigureSnapshot>,
    /** Union of the member bounds used for alignment and distribution. */
    val bounds: CanvasGeometryBounds,
) {
    /** Lowest member draw index, used to pick an anchor or break ordering ties. */
    val firstIndex get() = figures.minOf(CanvasFigureSnapshot::index)
}

private fun InMemoryCanvasService.selectionUnits(selected: List<CanvasFigureSnapshot>): List<CanvasSelectionUnit> =
    selected
        .groupBy { it.groupId?.let { groupId -> "group:$groupId" } ?: "figure:${it.id}" }
        .values
        .map { members ->
            val bounds = members.map(CanvasFigureSnapshot::layoutBounds)
            CanvasSelectionUnit(
                figures = members,
                bounds =
                    CanvasGeometryBounds(
                        bounds.minOf(CanvasGeometryBounds::left),
                        bounds.minOf(CanvasGeometryBounds::top),
                        bounds.maxOf(CanvasGeometryBounds::right),
                        bounds.maxOf(CanvasGeometryBounds::bottom),
                    ),
            )
        }

private fun InMemoryCanvasService.alignSelection(
    selected: List<CanvasFigureSnapshot>,
    action: CanvasSelectionAction,
) {
    val units = selectionUnits(selected)
    if (units.size < 2) throw CanvasOperationException("Select more figures", "This action needs at least two separate figures or groups.")
    val anchor = units.minBy(CanvasSelectionUnit::firstIndex).bounds
    val target =
        when (action) {
            CanvasSelectionAction.ALIGN_LEFT -> units.minOf { it.bounds.left }
            CanvasSelectionAction.ALIGN_HORIZONTAL_CENTER -> anchor.centerX
            CanvasSelectionAction.ALIGN_RIGHT -> units.maxOf { it.bounds.right }
            CanvasSelectionAction.ALIGN_TOP -> units.minOf { it.bounds.top }
            CanvasSelectionAction.ALIGN_VERTICAL_CENTER -> anchor.centerY
            CanvasSelectionAction.ALIGN_BOTTOM -> units.maxOf { it.bounds.bottom }
            else -> error("Unsupported alignment action.")
        }
    units.forEach { unit ->
        val delta =
            when (action) {
                CanvasSelectionAction.ALIGN_LEFT -> target - unit.bounds.left to 0.0
                CanvasSelectionAction.ALIGN_HORIZONTAL_CENTER -> target - unit.bounds.centerX to 0.0
                CanvasSelectionAction.ALIGN_RIGHT -> target - unit.bounds.right to 0.0
                CanvasSelectionAction.ALIGN_TOP -> 0.0 to target - unit.bounds.top
                CanvasSelectionAction.ALIGN_VERTICAL_CENTER -> 0.0 to target - unit.bounds.centerY
                CanvasSelectionAction.ALIGN_BOTTOM -> 0.0 to target - unit.bounds.bottom
            }
        translate(unit.figures, delta.first, delta.second)
    }
}

private fun InMemoryCanvasService.distributeSelection(
    selected: List<CanvasFigureSnapshot>,
    spacing: Double?,
    horizontal: Boolean,
) {
    val units =
        selectionUnits(selected).sortedWith(
            compareBy<CanvasSelectionUnit> { if (horizontal) it.bounds.centerX else it.bounds.centerY }
                .thenBy(CanvasSelectionUnit::firstIndex),
        )
    if (units.size < 2) throw CanvasOperationException("Select more figures", "Distribution needs at least two separate figures or groups.")
    val start = if (horizontal) units.first().bounds.left else units.first().bounds.top
    val end = if (horizontal) units.last().bounds.right else units.last().bounds.bottom
    val totalSize = units.sumOf { if (horizontal) it.bounds.width else it.bounds.height }
    val gap = spacing ?: ((end - start - totalSize) / (units.size - 1))
    if (spacing == null && gap < -1e-8) {
        throw CanvasOperationException("Not enough space", "The outer figures do not leave enough room for equal non-overlapping gaps.")
    }
    var cursor = start
    units.forEach { unit ->
        val current = if (horizontal) unit.bounds.left else unit.bounds.top
        val delta = cursor - current
        translate(unit.figures, if (horizontal) delta else 0.0, if (horizontal) 0.0 else delta)
        cursor += (if (horizontal) unit.bounds.width else unit.bounds.height) + gap
    }
}

private fun InMemoryCanvasService.matchSelection(
    selected: List<CanvasFigureSnapshot>,
    operation: CanvasSelectionOperation,
) {
    if (selected.any { it.groupId != null }) {
        throw CanvasOperationException("Select individual figures", "Match width and height are available for ungrouped figures.")
    }
    val reference =
        operation.referenceFigureId?.let { id -> selected.firstOrNull { it.id == id } }
            ?: selected.first()
    if (operation.referenceFigureId != null && selected.none { it.id == operation.referenceFigureId }) {
        throw CanvasOperationException("Invalid reference figure", "The match-size reference must be part of the current selection.")
    }
    selected.filterNot { it.id == reference.id }.forEach { figure ->
        val next =
            when (operation.action) {
                CanvasSelectionAction.MATCH_WIDTH -> figure.resized(reference.width, figure.height)
                CanvasSelectionAction.MATCH_HEIGHT -> figure.resized(figure.width, reference.height)
                else -> figure
            }
        figures[figure.index] = next
    }
}

private fun InMemoryCanvasService.groupSelection(selected: List<CanvasFigureSnapshot>) {
    if (selectionUnits(selected).size < 2) {
        throw CanvasOperationException("Select separate figures", "Group needs at least two separate figures or groups.")
    }
    val groupId = UUID.randomUUID().toString()
    selected.forEach { figure -> figures[figure.index] = figure.copy(groupId = groupId) }
}

private fun InMemoryCanvasService.ungroupSelection(selected: List<CanvasFigureSnapshot>) {
    val groupIds = selected.mapNotNullTo(hashSetOf(), CanvasFigureSnapshot::groupId)
    if (groupIds.isEmpty()) throw CanvasOperationException("No groups selected", "Select at least one grouped layer to ungroup it.")
    figures.replaceAll { figure -> if (figure.groupId in groupIds) figure.copy(groupId = null) else figure }
}

private fun InMemoryCanvasService.duplicateSelection(
    selected: List<CanvasFigureSnapshot>,
    operation: CanvasSelectionOperation,
) {
    val copies = selected.sortedBy(CanvasFigureSnapshot::index)
    val idMap = copies.associate { it.id to UUID.randomUUID().toString() }
    val groupMap = copies.mapNotNull(CanvasFigureSnapshot::groupId).distinct().associateWith { UUID.randomUUID().toString() }
    val startIndex = figures.size
    copies.forEach { figure ->
        figures +=
            figure.copy(
                index = figures.size,
                x = figure.x + operation.offsetX,
                y = figure.y + operation.offsetY,
                id = idMap.getValue(figure.id),
                groupId = figure.groupId?.let(groupMap::getValue),
                startBinding = figure.startBinding?.let { idMap[it] ?: it },
                endBinding = figure.endBinding?.let { idMap[it] ?: it },
            )
    }
    selectedFigureIndices.clear()
    selectedFigureIndices.addAll(startIndex until figures.size)
}

private fun InMemoryCanvasService.translate(
    members: List<CanvasFigureSnapshot>,
    deltaX: Double,
    deltaY: Double,
) {
    members.forEach { figure ->
        figures[figure.index] = figure.copy(x = figure.x + deltaX, y = figure.y + deltaY)
    }
}
