/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.agent.tools

import de.heckenmann.danny.canvas.CanvasDocumentReference
import de.heckenmann.danny.canvas.CanvasFigureSnapshot
import de.heckenmann.danny.canvas.CanvasImageSnapshot
import de.heckenmann.danny.canvas.CanvasLayoutValidationReport
import de.heckenmann.danny.canvas.CanvasLayoutValidationRequest
import de.heckenmann.danny.canvas.CanvasLayoutValidator
import de.heckenmann.danny.canvas.CanvasOperations
import de.heckenmann.danny.canvas.CanvasPoint
import de.heckenmann.danny.canvas.CanvasSnapshot
import de.heckenmann.danny.knowledge.ConversationRecord
import de.heckenmann.danny.knowledge.ConversationStore
import de.heckenmann.danny.model.CanvasMindMapCommand
import de.heckenmann.danny.protocol.CanvasEdit

internal class FakeCanvasOperations : CanvasOperations {
    override fun applyEdit(edit: CanvasEdit): CanvasSnapshot = error("Desktop canvas editing is unavailable in this tool fixture")

    val actions = mutableListOf<String>()
    var lastMindMapCommand: CanvasMindMapCommand? = null

    override fun applyMindMapCommand(command: CanvasMindMapCommand): CanvasSnapshot {
        actions += "mindMap:${command.action}"
        lastMindMapCommand = command
        return snapshot()
    }

    private var figures = emptyList<CanvasFigureSnapshot>()

    val lastFigure: CanvasFigureSnapshot
        get() = figures.last()

    override fun snapshot(): CanvasSnapshot = snapshotOf(figures)

    override fun validateLayout(request: CanvasLayoutValidationRequest): CanvasLayoutValidationReport =
        CanvasLayoutValidator.validate(snapshot(), request)

    override fun clear(): CanvasSnapshot {
        actions += "clear"
        figures = emptyList()
        return snapshot()
    }

    override fun drawText(
        text: String,
        x: Double,
        y: Double,
        color: String,
    ): CanvasSnapshot {
        actions += "drawText"
        figures = listOf(CanvasFigureSnapshot(0, "text", x, y, 0.0, 0.0))
        return snapshot()
    }

    override fun drawRect(
        x: Double,
        y: Double,
        width: Double,
        height: Double,
        fillColor: String,
        strokeColor: String?,
    ): CanvasSnapshot {
        actions += "drawRect"
        figures = listOf(CanvasFigureSnapshot(0, "rectangle", x, y, width, height))
        return snapshot()
    }

    override fun drawLine(
        x1: Double,
        y1: Double,
        x2: Double,
        y2: Double,
        color: String,
        width: Double,
    ): CanvasSnapshot {
        actions += "drawLine"
        figures = listOf(CanvasFigureSnapshot(0, "line", x1, y1, x2 - x1, y2 - y1))
        return snapshot()
    }

    override fun drawCircle(
        centerX: Double,
        centerY: Double,
        radius: Double,
        fillColor: String,
    ): CanvasSnapshot {
        actions += "drawCircle"
        figures = listOf(CanvasFigureSnapshot(0, "circle", centerX - radius, centerY - radius, radius * 2, radius * 2))
        return snapshot()
    }

    override fun importFigures(figures: List<CanvasFigureSnapshot>): CanvasSnapshot {
        actions += "importFigures:${figures.size}"
        val firstIndex = this.figures.size
        this.figures += figures.mapIndexed { offset, figure -> figure.copy(index = firstIndex + offset) }
        return snapshot()
    }

    override fun insertImage(path: String): CanvasSnapshot {
        actions += "insertImage"
        figures = listOf(CanvasFigureSnapshot(0, "image", 40.0, 40.0, 100.0, 100.0))
        return snapshot()
    }

    override fun drawStroke(
        points: List<CanvasPoint>,
        color: String,
        width: Double,
        expectedRevision: Long?,
    ): CanvasSnapshot {
        actions += "drawStroke"
        require(points.size >= 2) { "drawStroke requires at least two points" }
        val first = points.first()
        val last = points.last()
        figures =
            listOf(
                CanvasFigureSnapshot(
                    index = 0,
                    type = "stroke",
                    x = first.x,
                    y = first.y,
                    width = last.x - first.x,
                    height = last.y - first.y,
                    content = "",
                    color = color,
                    strokeWidth = width,
                    points = points,
                ),
            )
        return snapshot()
    }

    override fun selectFigures(indices: Set<Int>): CanvasSnapshot {
        actions += "select:${indices.sorted()}"
        return snapshot()
    }

    override fun selectAt(
        x: Double,
        y: Double,
    ): CanvasSnapshot {
        actions += "selectAt"
        return snapshot()
    }

    override fun moveFigure(
        index: Int,
        deltaX: Double,
        deltaY: Double,
    ): CanvasSnapshot {
        actions += "moveFigure"
        figures =
            figures.mapIndexed { figureIndex, figure ->
                if (figureIndex == index) figure.copy(x = figure.x + deltaX, y = figure.y + deltaY) else figure
            }
        return snapshot()
    }

    override fun resizeFigure(
        index: Int,
        width: Double,
        height: Double,
    ): CanvasSnapshot {
        actions += "resizeFigure"
        figures =
            figures.mapIndexed { figureIndex, figure ->
                if (figureIndex == index) figure.copy(width = width, height = height) else figure
            }
        return snapshot()
    }

    override fun deleteSelectedFigures(): CanvasSnapshot {
        actions += "deleteSelectedFigures"
        figures = emptyList()
        return snapshot()
    }

    override fun saveDocument(requestedName: String): CanvasDocumentReference {
        actions += "saveDocument:$requestedName"
        return CanvasDocumentReference(
            id = "canvas-1",
            relativePath = "canvas/$requestedName.canvas",
            mimeType = "application/vnd.danny.canvas+xml",
            sha256 = "abc123",
        )
    }

    override fun openDocument(
        id: String?,
        path: String?,
    ): CanvasSnapshot {
        actions += "openDocument:$id:$path"
        figures = listOf(CanvasFigureSnapshot(0, "rectangle", 1.0, 2.0, 3.0, 4.0))
        return snapshot()
    }

    override fun captureImage(format: String): CanvasImageSnapshot {
        require(format == "png") { "Unsupported canvas image format: $format" }
        actions += "captureImage:$format"
        return CanvasImageSnapshot(
            format = "png",
            mimeType = "image/png",
            bytes = byteArrayOf(1, 2, 3),
            width = 2,
            height = 1,
        )
    }

    private fun snapshotOf(figures: List<CanvasFigureSnapshot>): CanvasSnapshot =
        CanvasSnapshot(
            figureCount = figures.size,
            zoomPercent = 100,
            gridVisible = true,
            selectedFigureIndices = emptySet(),
            figures = figures,
        )
}

internal class FakeConversationStore : ConversationStore {
    val saved = mutableListOf<SavedMessage>()

    override fun saveConversationMessage(
        id: String,
        sessionId: String,
        role: String,
        content: String,
        metadata: String?,
        contextPolicy: de.heckenmann.danny.agent.ConversationContextPolicy,
        parentAssistantTurnId: String?,
        turnOrder: Int?,
        assistantToolTurn: Boolean,
        conversationRequestId: String?,
        providerReplay: de.heckenmann.danny.agent.ProviderReplayState?,
    ): String {
        saved += SavedMessage(sessionId, role, content, metadata, conversationRequestId, providerReplay)
        return "message-${saved.size}"
    }

    override fun saveConversationMessage(
        id: String,
        sessionId: String,
        role: String,
        content: String,
        metadata: String?,
    ): String {
        saved += SavedMessage(sessionId, role, content, metadata)
        return "message-${saved.size}"
    }

    override fun getConversationMessages(
        sessionId: String,
        limit: Int,
    ): List<ConversationRecord> = emptyList()

    override fun getConversationMessagesPage(
        sessionId: String,
        limit: Int,
        offset: Int,
    ): List<ConversationRecord> = emptyList()

    override fun searchConversationMessages(
        sessionId: String,
        query: String,
        limit: Int,
    ): List<ConversationRecord> = emptyList()

    override fun deleteConversationMessages(sessionId: String): Int = 0

    override fun deleteConversationMessageById(id: String): Int = 0

    override fun updateConversationMessageContent(
        id: String,
        newContent: String,
    ): Int = 0
}

/**
 * A conversation message captured by a canvas tool test fixture.
 */
internal data class SavedMessage(
    /** Session that owns the captured conversation message. */
    val sessionId: String,
    /** Role assigned to the captured message. */
    val role: String,
    /** Text captured from the conversation save request. */
    val content: String,
    /** Optional metadata captured from the conversation save request. */
    val metadata: String?,
    /** Request identity associated with the saved assistant turn, when present. */
    val conversationRequestId: String? = null,
    /** Provider replay payload captured with the message, when present. */
    val providerReplay: de.heckenmann.danny.agent.ProviderReplayState? = null,
)
