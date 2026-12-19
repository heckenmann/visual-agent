/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.canvas

import de.heckenmann.danny.protocol.CanvasChangePage
import de.heckenmann.danny.protocol.CanvasChangeRecord

/**
 * A canvas snapshot paired with its change history for undo restoration.
 */
internal data class CanvasHistoryState(
    /** Editable canvas state restored by this history entry. */
    val snapshot: CanvasSnapshot,
    /** Change records associated with the saved document state. */
    val changes: List<CanvasChangeRecord>,
)

internal fun InMemoryCanvasService.queryCanvasChanges(
    requestedDocumentId: String,
    afterSequence: Long,
    limit: Int,
): CanvasChangePage =
    synchronized(lock) {
        require(limit in 1..100) { "Canvas change page size must be between 1 and 100." }
        require(afterSequence >= 0) { "Canvas change sequence must be zero or greater." }
        if (requestedDocumentId != documentId) {
            val latest = changeHistory.lastOrNull()?.sequence ?: 0L
            return@synchronized CanvasChangePage.resync("documentChanged", documentId, latest)
        }
        val oldest = changeHistory.firstOrNull()?.sequence
        if (oldest != null && afterSequence < oldest - 1) {
            val latest = changeHistory.lastOrNull()?.sequence ?: 0L
            return@synchronized CanvasChangePage.resync("historyGap", documentId, latest)
        }
        val latest = changeHistory.lastOrNull()?.sequence ?: 0L
        if (afterSequence > latest) return@synchronized CanvasChangePage.resync("invalidCursor", documentId, latest)
        val page =
            changeHistory
                .asSequence()
                .filter { it.sequence > afterSequence }
                .take(limit)
                .toList()
        CanvasChangePage(
            documentId = documentId,
            changes = page,
            nextSequence = page.lastOrNull()?.sequence ?: afterSequence,
            hasMore = changeHistory.any { it.sequence > (page.lastOrNull()?.sequence ?: afterSequence) },
        )
    }

internal fun InMemoryCanvasService.persistMutation(): CanvasSnapshot {
    propagateConnectorBindings()
    val previous = lastCommittedSnapshot
    val candidate = toSnapshot()
    if (previous.documentId == candidate.documentId &&
        previous.figures == candidate.figures &&
        previous.mindMaps == candidate.mindMaps
    ) {
        return candidate
    }
    val nextRevision = revision + 1
    val next = candidate.copy(revision = nextRevision)
    val change = createChangeRecord(previous, next, changeActorContext.operation())
    val nextHistory = (changeHistory + listOfNotNull(change)).takeLast(InMemoryCanvasService.MAX_CHANGE_HISTORY)
    try {
        persistDefaultDocument(next, nextHistory)
    } catch (failure: Exception) {
        figures.clear()
        figures.addAll(previous.figures)
        mindMaps.clear()
        mindMaps.addAll(previous.mindMaps)
        documentId = previous.documentId
        selectedFigureIndices.clear()
        selectedFigureIndices.addAll(previous.selectedFigureIndices)
        throw failure
    }
    recordUndoPoint()
    revision = nextRevision
    change?.let(::appendChangeRecord)
    return toSnapshot().also { lastCommittedSnapshot = it.historyCopy() }
}

internal fun InMemoryCanvasService.createChangeRecord(
    previous: CanvasSnapshot,
    next: CanvasSnapshot,
    operation: String,
    sequenceHistory: List<CanvasChangeRecord> = changeHistory,
): CanvasChangeRecord? {
    val before = previous.figures.associateBy(CanvasFigureSnapshot::id)
    val after = next.figures.associateBy(CanvasFigureSnapshot::id)
    val added = (after.keys - before.keys).sorted()
    val removed = (before.keys - after.keys).sorted()
    val changed = (before.keys intersect after.keys).filter { before[it] != after[it] }.sorted()
    val affected = (added + removed + changed).distinct()
    if (affected.isEmpty() && previous.mindMaps == next.mindMaps && previous.documentId == next.documentId) return null
    return CanvasChangeRecord(
        documentId = next.documentId,
        sequence = (sequenceHistory.lastOrNull()?.sequence ?: 0L) + 1,
        revision = next.revision,
        actor = changeActorContext.actor(),
        operation = operation,
        affectedIds = affected,
        addedIds = added,
        removedIds = removed,
    )
}

internal fun InMemoryCanvasService.recordChange(
    previous: CanvasSnapshot,
    next: CanvasSnapshot,
    operation: String,
) {
    createChangeRecord(previous, next, operation)?.let(::appendChangeRecord)
}

internal fun InMemoryCanvasService.appendChangeRecord(record: CanvasChangeRecord) {
    changeHistory += record
    if (changeHistory.size > InMemoryCanvasService.MAX_CHANGE_HISTORY) changeHistory.removeAt(0)
}

internal fun InMemoryCanvasService.restoreHistoryState(
    storedState: CanvasHistoryState,
    operation: String,
): CanvasSnapshot {
    val previous = lastCommittedSnapshot
    val restoredChanges = if (storedState.snapshot.documentId == documentId) changeHistory.toList() else storedState.changes
    val staged =
        storedState.snapshot.copy(
            revision = maxOf(revision + 1, storedState.snapshot.revision),
            selectedFigureIndices = emptySet(),
        )
    val change = createChangeRecord(previous, staged, operation, restoredChanges)
    val nextChanges = (restoredChanges + listOfNotNull(change)).takeLast(InMemoryCanvasService.MAX_CHANGE_HISTORY)
    persistDefaultDocument(staged, nextChanges)
    figures.clear()
    figures.addAll(staged.figures)
    mindMaps.clear()
    mindMaps.addAll(staged.mindMaps)
    documentId = staged.documentId
    selectedFigureIndices.clear()
    revision = staged.revision
    changeHistory.clear()
    changeHistory.addAll(nextChanges)
    return toSnapshot().also { lastCommittedSnapshot = it.historyCopy() }
}
