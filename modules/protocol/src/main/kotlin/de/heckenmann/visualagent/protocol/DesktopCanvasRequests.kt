package de.heckenmann.visualagent.protocol

import kotlinx.serialization.Serializable

/** Typed arguments of the canvas drawText RPC. */
@Serializable
data class CanvasTextInput(
    val text: String,
    val x: Double,
    val y: Double,
    val color: String,
)

/** Typed arguments of the canvas drawRect RPC. */
@Serializable
data class CanvasRectangleInput(
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
    val fillColor: String,
    val strokeColor: String?,
)

/** Typed arguments of the canvas drawLine RPC. */
@Serializable
data class CanvasLineInput(
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double,
    val color: String,
    val width: Double,
)

/** Typed arguments of the canvas drawStroke RPC. */
@Serializable
data class CanvasStrokeInput(
    val points: List<CanvasPoint>,
    val color: String,
    val width: Double,
    val expectedRevision: Long,
)

/** Typed arguments of the canvas drawCircle RPC. */
@Serializable
data class CanvasCircleInput(
    val centerX: Double,
    val centerY: Double,
    val radius: Double,
    val fillColor: String,
)

/** Typed arguments of the canvas moveFigure RPC. */
@Serializable
data class CanvasMoveInput(
    val index: Int,
    val deltaX: Double,
    val deltaY: Double,
)

/** Typed arguments of the canvas resizeFigure RPC. */
@Serializable
data class CanvasResizeInput(
    val index: Int,
    val width: Double,
    val height: Double,
)

/** Typed arguments of the canvas openDocument RPC. */
@Serializable
data class CanvasOpenInput(
    val id: String?,
    val path: String?,
)
