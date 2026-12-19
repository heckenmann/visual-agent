/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.canvas

import de.heckenmann.danny.error.CanvasOperationException
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Validates capture geometry before any raster buffer or image decoder is allocated. */
internal object CanvasCaptureLimits {
    const val MAX_DIMENSION = 4096
    const val MAX_PIXELS = 4_194_304L
    const val MAX_IMAGE_BYTES = 8L * 1024 * 1024

    fun dimensions(snapshot: CanvasSnapshot): Pair<Int, Int> = frame(snapshot).let { it.width to it.height }

    /**
     * Validated capture dimensions and translation for rasterizing the canvas.
     */
    data class Frame(
        /** Validated raster width in pixels, including padding and horizontal translation. */
        val width: Int,
        /** Validated raster height in pixels, including padding and vertical translation. */
        val height: Int,
        /** Horizontal translation that brings negative drawing coordinates into the capture. */
        val dx: Float,
        /** Vertical translation that brings negative drawing coordinates into the capture. */
        val dy: Float,
    )

    fun frame(snapshot: CanvasSnapshot): Frame {
        var dx = 0.0
        var dy = 0.0
        validateGeometry(snapshot)
        var width = 0.0
        var height = 0.0
        for (figure in snapshot.figures) {
            val angle = figure.rotation.toFloat().toDouble() % 360.0
            val radians = Math.toRadians(angle)
            val cosine = if (abs(angle) == 90.0 || abs(angle) == 270.0) 0.0 else abs(cos(radians))
            val sine = if (angle % 180.0 == 0.0) 0.0 else abs(sin(radians))
            val halfWidth = figure.width / 2
            val halfHeight = figure.height / 2
            val bend = figure.bend
            val extraX = abs(bend?.x ?: 0.0) / 2
            val extraY = abs(bend?.y ?: 0.0) / 2
            val radiusX = (halfWidth + extraX) * cosine + (halfHeight + extraY) * sine
            val radiusY = (halfHeight + extraY) * cosine + (halfWidth + extraX) * sine
            val right = figure.x + halfWidth + radiusX
            val bottom = figure.y + halfHeight + radiusY
            val left = figure.x + halfWidth - radiusX
            val top = figure.y + halfHeight - radiusY
            if (left < 0) dx = max(dx, ceil(40 - left))
            if (top < 0) dy = max(dy, ceil(40 - top))
            width = max(width, ceil(right + 40))
            height = max(height, ceil(bottom + 40))
        }
        width = max(800.0, width + dx)
        height = max(600.0, height + dy)
        checkLimit(width <= MAX_DIMENSION && height <= MAX_DIMENSION)
        validateSize(width.toInt(), height.toInt())
        return Frame(width.toInt(), height.toInt(), dx.toFloat(), dy.toFloat())
    }

    fun validateSize(
        width: Int,
        height: Int,
    ) {
        checkLimit(width in 1..MAX_DIMENSION && height in 1..MAX_DIMENSION)
        checkLimit(width.toLong() * height.toLong() <= MAX_PIXELS)
    }

    fun validateGeometry(snapshot: CanvasSnapshot) {
        snapshot.figures.forEach { figure ->
            val values =
                listOf(
                    figure.x,
                    figure.y,
                    figure.width,
                    figure.height,
                    figure.strokeWidth,
                    figure.rotation,
                    figure.x + figure.width,
                    figure.y + figure.height,
                )
            checkLimit(values.all { it.isFinite() && it.toFloat().isFinite() })
            checkLimit(figure.width >= 0 && figure.height >= 0 && figure.strokeWidth >= 0)
            checkLimit(
                (figure.points + listOfNotNull(figure.bend)).all {
                    it.x.isFinite() &&
                        it.y.isFinite() &&
                        (figure.x + it.x).toFloat().isFinite() &&
                        (figure.y + it.y).toFloat().isFinite()
                },
            )
        }
    }

    private fun checkLimit(valid: Boolean) {
        if (!valid) {
            throw CanvasOperationException(
                summary = "Canvas capture exceeds safe bounds",
                detail =
                    "Capture supports finite geometry, at most $MAX_DIMENSION pixels per dimension and $MAX_PIXELS pixels in total. " +
                        "Move or resize figures into the capture area and try again; the editable canvas is unchanged.",
            )
        }
    }
}
