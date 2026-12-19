/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.canvas

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * An axis-aligned rectangle enclosing canvas geometry.
 */
internal data class CanvasGeometryBounds(
    /** Minimum horizontal coordinate of the bounds. */
    val left: Double,
    /** Minimum vertical coordinate of the bounds. */
    val top: Double,
    /** Maximum horizontal coordinate of the bounds. */
    val right: Double,
    /** Maximum vertical coordinate of the bounds. */
    val bottom: Double,
) {
    /** Horizontal span in canvas coordinate units. */
    val width get() = right - left

    /** Vertical span in canvas coordinate units. */
    val height get() = bottom - top

    /** Area with negative spans treated as zero. */
    val area get() = width.coerceAtLeast(0.0) * height.coerceAtLeast(0.0)

    /** Horizontal coordinate halfway between the left and right edges. */
    val centerX get() = (left + right) / 2.0

    /** Vertical coordinate halfway between the top and bottom edges. */
    val centerY get() = (top + bottom) / 2.0

    fun intersects(other: CanvasGeometryBounds): Boolean =
        left < other.right && right > other.left && top < other.bottom && bottom > other.top

    fun contains(other: CanvasGeometryBounds): Boolean =
        left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom

    fun intersection(other: CanvasGeometryBounds): CanvasGeometryBounds? {
        val result =
            CanvasGeometryBounds(maxOf(left, other.left), maxOf(top, other.top), minOf(right, other.right), minOf(bottom, other.bottom))
        return result.takeIf { it.width > 0.0 && it.height > 0.0 }
    }

    fun expanded(amount: Double) = CanvasGeometryBounds(left - amount, top - amount, right + amount, bottom + amount)

    fun toLayoutBounds() = CanvasLayoutBounds(left, top, width, height)
}

internal fun CanvasFigureSnapshot.layoutBounds(): CanvasGeometryBounds {
    val lineStart = points.firstOrNull() ?: CanvasPoint(0.0, 0.0)
    val lineEnd = points.lastOrNull() ?: CanvasPoint(width, height)
    val lineBend = bend
    val curvedLineBounds =
        if (type in setOf("line", "arrow") && lineBend != null) {
            val start = CanvasPoint(x + lineStart.x, y + lineStart.y)
            val end = CanvasPoint(x + lineEnd.x, y + lineEnd.y)
            val control = CanvasPoint((start.x + end.x) / 2.0 + lineBend.x, (start.y + end.y) / 2.0 + lineBend.y)
            quadraticBounds(start, control, end)
        } else {
            null
        }
    val relativePoints =
        when {
            points.isNotEmpty() -> points
            type in setOf("line", "arrow") -> listOf(CanvasPoint(0.0, 0.0), CanvasPoint(width, height))
            else -> emptyList()
        }
    val raw =
        curvedLineBounds ?: if (relativePoints.isNotEmpty()) {
            val xs = relativePoints.map { x + it.x }
            val ys = relativePoints.map { y + it.y }
            CanvasGeometryBounds(xs.min(), ys.min(), xs.max(), ys.max())
        } else {
            CanvasGeometryBounds(x, y, x + width, y + height)
        }
    val hasStroke = type in setOf("line", "arrow", "stroke") || !strokeColor.isNullOrBlank()
    val stroke =
        when {
            type == "arrow" -> maxOf(8.0, strokeWidth.coerceAtLeast(1.0) * 4.0)
            hasStroke -> strokeWidth.coerceAtLeast(1.0) / 2.0
            else -> 0.0
        }
    val angle = Math.toRadians(rotation)
    if (abs(angle) < 1e-10) return raw.expanded(stroke)
    val cosine = cos(angle)
    val sine = sin(angle)
    val centerX = (x + width / 2.0)
    val centerY = (y + height / 2.0)
    val corners =
        listOf(
            raw.left to raw.top,
            raw.right to raw.top,
            raw.right to raw.bottom,
            raw.left to raw.bottom,
        ).map { (pointX, pointY) ->
            val dx = pointX - centerX
            val dy = pointY - centerY
            centerX + dx * cosine - dy * sine to centerY + dx * sine + dy * cosine
        }
    return CanvasGeometryBounds(
        corners.minOf { it.first },
        corners.minOf { it.second },
        corners.maxOf { it.first },
        corners.maxOf { it.second },
    ).expanded(stroke)
}

private fun quadraticBounds(
    start: CanvasPoint,
    control: CanvasPoint,
    end: CanvasPoint,
): CanvasGeometryBounds {
    val axis: (Double, Double, Double) -> List<Double> = { startValue, controlValue, endValue ->
        val result = mutableListOf(startValue, endValue)
        val denominator = startValue - 2.0 * controlValue + endValue
        if (abs(denominator) > 1e-10) {
            val t = (startValue - controlValue) / denominator
            if (t in 0.0..1.0) {
                val inverse = 1.0 - t
                result += inverse * inverse * startValue + 2.0 * inverse * t * controlValue + t * t * endValue
            }
        }
        result
    }
    val xs = axis(start.x, control.x, end.x)
    val ys = axis(start.y, control.y, end.y)
    return CanvasGeometryBounds(xs.min(), ys.min(), xs.max(), ys.max())
}

internal fun CanvasGeometryBounds.distanceTo(other: CanvasGeometryBounds): Double {
    val dx = maxOf(left - other.right, other.left - right, 0.0)
    val dy = maxOf(top - other.bottom, other.top - bottom, 0.0)
    return kotlin.math.hypot(dx, dy)
}
