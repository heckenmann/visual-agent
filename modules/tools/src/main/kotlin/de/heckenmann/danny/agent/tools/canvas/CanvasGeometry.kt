/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.agent.tools.canvas

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Geometry projection for model queries; all document bounds are axis-aligned canvas units. */
internal object CanvasGeometry {
    fun describe(
        snapshot: JsonObject,
        freeSpace: JsonObject?,
    ): JsonObject {
        val figures = snapshot["figures"]?.jsonArray.orEmpty().map { it.jsonObject }
        val bounds = figures.map(::figureBounds)
        val selected =
            snapshot["selectedFigureIndices"]
                ?.jsonArray
                .orEmpty()
                .mapNotNull { it.jsonPrimitive.content.toIntOrNull() }
                .toSet()
        val selectionBounds = union(figures.filter { (it.int("index") ?: -1) in selected }.map(::figureBounds))
        val view = snapshot["appliedView"] as? JsonObject
        val surfaceWidth = view?.int("surfaceWidth") ?: 0
        val surfaceHeight = view?.int("surfaceHeight") ?: 0
        val visible =
            view
                ?.get("visible")
                ?.jsonPrimitive
                ?.contentOrNull
                ?.toBooleanStrictOrNull()
        val scale = view?.double("scale")?.takeIf { it > 0.0 }
        val offsetX = view?.double("offsetX")
        val offsetY = view?.double("offsetY")
        val requestsPending = snapshot["viewRequests"]?.jsonArray?.isNotEmpty() == true
        val generation = snapshot.long("viewGeneration") ?: 0L
        val appliedGeneration = view?.long("generation") ?: 0L
        val status =
            when {
                view == null -> "unavailable"
                visible == false -> "hidden"
                visible == null -> "unavailable"
                surfaceWidth <= 0 || surfaceHeight <= 0 || scale == null || offsetX == null || offsetY == null -> "unavailable"
                requestsPending || appliedGeneration != generation -> "stale"
                else -> "current"
            }
        val viewportBounds =
            if (surfaceWidth > 0 && surfaceHeight > 0 && scale != null && offsetX != null && offsetY != null) {
                Bounds(
                    x = -offsetX / scale,
                    y = -offsetY / scale,
                    width = surfaceWidth / scale,
                    height = surfaceHeight / scale,
                )
            } else {
                null
            }
        val candidates = if (status == "current") freeSpace?.let { candidateBounds(it, viewportBounds, bounds) }.orEmpty() else emptyList()
        return buildJsonObject {
            put("coordinateSystem", "canvas units; origin at document (0,0), x increases right, y increases down")
            put("rotationPivot", "figure center")
            put("stackingOrder", "figure index is draw order; higher indices are in front")
            union(bounds)?.let { put("documentBounds", it.json()) }
            selectionBounds?.let { put("selectionBounds", it.json()) }
            put(
                "viewport",
                buildJsonObject {
                    put("status", status)
                    put("surfaceWidth", surfaceWidth)
                    put("surfaceHeight", surfaceHeight)
                    put("unit", "px")
                    put("scale", scale ?: 0.0)
                    put("offsetX", offsetX ?: 0.0)
                    put("offsetY", offsetY ?: 0.0)
                    viewportBounds?.let { put("worldBounds", it.json()) }
                },
            )
            freeSpace?.let {
                put(
                    "freeSpace",
                    buildJsonObject {
                        put("requestedWidth", it.double("width") ?: 0.0)
                        put("requestedHeight", it.double("height") ?: 0.0)
                        put("margin", it.double("margin") ?: 0.0)
                        put("candidates", candidates.toJson())
                    },
                )
            }
        }
    }

    fun figureBoundsJson(figure: JsonObject): JsonObject = figureBounds(figure).json()

    private fun figureBounds(figure: JsonObject): Bounds {
        val x = figure.double("x") ?: 0.0
        val y = figure.double("y") ?: 0.0
        val width = figure.double("width") ?: 0.0
        val height = figure.double("height") ?: 0.0
        val bend = figure["bend"]?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.jsonObject
        val points =
            figure["points"]
                ?.jsonArray
                .orEmpty()
                .mapNotNull { point ->
                    val item = point.jsonObject
                    val px = item.double("x") ?: return@mapNotNull null
                    val py = item.double("y") ?: return@mapNotNull null
                    (x + px) to (y + py)
                }.toMutableList()
        if (figure.string("type") == "line" && points.size >= 2 && bend != null) {
            val bx = bend.double("x")
            val by = bend.double("y")
            if (bx != null && by != null) {
                val start = points.first()
                val end = points.last()
                val control = ((start.first + end.first) / 2.0 + bx) to ((start.second + end.second) / 2.0 + by)
                points.clear()
                points += start
                points += end
                points += curveExtrema(start, control, end)
            }
        }
        if (points.isEmpty()) {
            points += listOf(x to y, x + width to y, x to y + height, x + width to y + height)
        }
        val type = figure.string("type")
        val strokeEnabled = type in setOf("line", "stroke") || !figure.string("strokeColor").isNullOrBlank()
        val stroke = if (strokeEnabled) (figure.double("strokeWidth") ?: 1.0).coerceAtLeast(1.0) / 2.0 else 0.0
        val raw =
            Bounds(
                points.minOf { it.first },
                points.minOf { it.second },
                points.maxOf { it.first } - points.minOf { it.first },
                points.maxOf { it.second } - points.minOf { it.second },
            )
        val rotation = Math.toRadians(figure.double("rotation") ?: 0.0)
        val halfWidth = if (rotation == 0.0) raw.width / 2.0 else (abs(raw.width * cos(rotation)) + abs(raw.height * sin(rotation))) / 2.0
        val halfHeight = if (rotation == 0.0) raw.height / 2.0 else (abs(raw.width * sin(rotation)) + abs(raw.height * cos(rotation))) / 2.0
        val centerX = if (rotation == 0.0) raw.x + raw.width / 2.0 else x + width / 2.0
        val centerY = if (rotation == 0.0) raw.y + raw.height / 2.0 else y + height / 2.0
        return Bounds(
            centerX - halfWidth - stroke,
            centerY - halfHeight - stroke,
            halfWidth * 2.0 + stroke * 2.0,
            halfHeight * 2.0 + stroke * 2.0,
        )
    }

    private fun curveExtrema(
        start: Pair<Double, Double>,
        control: Pair<Double, Double>,
        end: Pair<Double, Double>,
    ): List<Pair<Double, Double>> {
        fun pointAt(t: Double): Pair<Double, Double> {
            val inverse = 1.0 - t
            return (inverse * inverse * start.first + 2.0 * inverse * t * control.first + t * t * end.first) to
                (inverse * inverse * start.second + 2.0 * inverse * t * control.second + t * t * end.second)
        }

        fun extremum(
            first: Double,
            controlValue: Double,
            last: Double,
        ): Pair<Double, Double>? {
            val denominator = first - 2.0 * controlValue + last
            if (denominator == 0.0) return null
            val t = (first - controlValue) / denominator
            return if (t in 0.0..1.0) pointAt(t) else null
        }

        return listOfNotNull(
            extremum(start.first, control.first, end.first),
            extremum(start.second, control.second, end.second),
        )
    }

    private fun candidateBounds(
        request: JsonObject,
        viewport: Bounds?,
        occupied: List<Bounds>,
    ): List<Bounds> {
        if (viewport == null) return emptyList()
        val width = request.double("width") ?: error("freeSpace.width is required.")
        val height = request.double("height") ?: error("freeSpace.height is required.")
        val margin = request.double("margin") ?: 0.0
        require(width.isFinite() && height.isFinite() && margin.isFinite() && width > 0 && height > 0 && margin >= 0) {
            "freeSpace width and height must be positive finite values; margin must be non-negative."
        }
        if (width > viewport.width || height > viewport.height) return emptyList()
        val xs = listOf(viewport.x, viewport.x + (viewport.width - width) / 2.0, viewport.x + viewport.width - width).distinct()
        val ys = listOf(viewport.y, viewport.y + (viewport.height - height) / 2.0, viewport.y + viewport.height - height).distinct()
        return ys
            .flatMap { top -> xs.map { left -> Bounds(left, top, width, height) } }
            .filter { candidate ->
                val padded = candidate.expand(margin)
                occupied.none { it.overlaps(padded) }
            }.take(MAX_FREE_SPACE_CANDIDATES)
    }

    private fun union(bounds: Iterable<Bounds>): Bounds? {
        val items = bounds.toList()
        if (items.isEmpty()) return null
        val left = items.minOf(Bounds::x)
        val top = items.minOf(Bounds::y)
        val right = items.maxOf { it.x + it.width }
        val bottom = items.maxOf { it.y + it.height }
        return Bounds(left, top, right - left, bottom - top)
    }

    private fun List<Bounds>.toJson() = kotlinx.serialization.json.buildJsonArray { forEach { add(it.json()) } }

    private fun Bounds.json() =
        buildJsonObject {
            put("x", x)
            put("y", y)
            put("width", width)
            put("height", height)
        }

    /**
     * An axis-aligned rectangle used by canvas geometry operations.
     */
    private data class Bounds(
        /** Horizontal origin of the axis-aligned bounds. */
        val x: Double,
        /** Vertical origin of the axis-aligned bounds. */
        val y: Double,
        /** Horizontal extent of the computed bounds. */
        val width: Double,
        /** Vertical extent of the computed bounds. */
        val height: Double,
    ) {
        fun expand(value: Double) = Bounds(x - value, y - value, width + value * 2.0, height + value * 2.0)

        fun overlaps(other: Bounds) =
            x <= other.x + other.width && x + width >= other.x && y <= other.y + other.height && y + height >= other.y
    }

    private fun JsonObject.double(key: String) = this[key]?.jsonPrimitive?.doubleOrNull

    private fun JsonObject.string(key: String) = this[key]?.jsonPrimitive?.contentOrNull

    private fun JsonObject.int(key: String) = this[key]?.jsonPrimitive?.content?.toIntOrNull()

    private fun JsonObject.long(key: String) = this[key]?.jsonPrimitive?.content?.toLongOrNull()

    private const val MAX_FREE_SPACE_CANDIDATES = 9
}
