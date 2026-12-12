package de.heckenmann.visualagent.canvas.svg

import de.heckenmann.visualagent.canvas.CanvasFigureSnapshot
import de.heckenmann.visualagent.canvas.CanvasPoint
import org.w3c.dom.Element
import kotlin.math.max
import kotlin.math.min

/** Converts supported SVG elements without exposing XML handling to Canvas services. */
internal object SvgFigureFactory {
    fun create(
        element: Element,
        name: String,
        index: Int,
        map: SvgCoordinateMap,
        fill: String,
        stroke: String?,
        strokeWidth: Double,
        warnings: MutableSet<String>,
    ): List<CanvasFigureSnapshot> {
        if (name in setOf("svg", "g", "tspan")) return emptyList()
        if (name in setOf("rect", "circle", "ellipse") && !map.isAxisAligned) {
            warnings += "Rotated or skewed <$name> geometry was placed in its axis-aligned bounds."
        }
        if (name == "circle" || name == "ellipse") return ellipse(element, name, index, map, fill, stroke, strokeWidth)
        val figure =
            when (name) {
                "rect" -> rectangle(element, index, map, fill, stroke, strokeWidth)
                "line" -> line(element, index, map, stroke ?: "#00000000", strokeWidth)
                "path", "polyline", "polygon" -> return paths(element, name, index, map, fill, stroke ?: "#00000000", strokeWidth, warnings)
                "text" -> text(element, index, map, fill, warnings)
                else -> {
                    warnings += "Unsupported SVG element <$name> was skipped."
                    null
                }
            }
        return listOfNotNull(figure)
    }

    private fun rectangle(
        e: Element,
        i: Int,
        map: SvgCoordinateMap,
        fill: String,
        stroke: String?,
        sw: Double,
    ): CanvasFigureSnapshot? {
        val width = number(e, "width") ?: return null
        val height = number(e, "height") ?: return null
        if (width <= 0 || height <= 0) return null
        return figure(i, "rect", number(e, "x") ?: 0.0, number(e, "y") ?: 0.0, width, height, map, fill, stroke, sw)
    }

    private fun ellipse(
        e: Element,
        kind: String,
        i: Int,
        map: SvgCoordinateMap,
        fill: String,
        stroke: String?,
        sw: Double,
    ): List<CanvasFigureSnapshot> {
        val rx = number(e, if (kind == "circle") "r" else "rx") ?: return emptyList()
        val ry = if (kind == "circle") rx else number(e, "ry") ?: rx
        if (rx <= 0 || ry <= 0) return emptyList()
        val cx = number(e, "cx") ?: 0.0
        val cy = number(e, "cy") ?: 0.0
        val fillFigure = figure(i, "circle", cx - rx, cy - ry, rx * 2, ry * 2, map, fill, null, sw)
        val bounds = SvgBounds(fillFigure.x, fillFigure.y, fillFigure.width, fillFigure.height)
        if (stroke == null ||
            kind == "circle" &&
            kotlin.math.abs(bounds.width - bounds.height) < 0.001
        ) {
            return listOf(fillFigure.copy(strokeColor = stroke))
        }
        val outline =
            (0..48).map { step ->
                val angle = 2 * Math.PI * step / 48
                map.point(cx + rx * kotlin.math.cos(angle), cy + ry * kotlin.math.sin(angle))
            }
        val left = outline.minOf(CanvasPoint::x)
        val top = outline.minOf(CanvasPoint::y)
        val right = outline.maxOf(CanvasPoint::x)
        val bottom = outline.maxOf(CanvasPoint::y)
        val strokeFigure =
            CanvasFigureSnapshot(
                i + 1,
                "stroke",
                left,
                top,
                max(1.0, right - left),
                max(1.0, bottom - top),
                color = stroke,
                strokeWidth = sw,
                points = outline.map { CanvasPoint(it.x - left, it.y - top) },
            )
        return listOf(fillFigure, strokeFigure)
    }

    private fun line(
        e: Element,
        i: Int,
        map: SvgCoordinateMap,
        color: String,
        sw: Double,
    ): CanvasFigureSnapshot {
        val start = map.point(number(e, "x1") ?: 0.0, number(e, "y1") ?: 0.0)
        val end = map.point(number(e, "x2") ?: 0.0, number(e, "y2") ?: 0.0)
        val x = min(start.x, end.x)
        val y = min(start.y, end.y)
        return CanvasFigureSnapshot(
            i,
            "line",
            x,
            y,
            max(1.0, kotlin.math.abs(end.x - start.x)),
            max(1.0, kotlin.math.abs(end.y - start.y)),
            color = color,
            strokeWidth = sw,
            points = listOf(CanvasPoint(start.x - x, start.y - y), CanvasPoint(end.x - x, end.y - y)),
        )
    }

    private fun paths(
        e: Element,
        kind: String,
        index: Int,
        map: SvgCoordinateMap,
        fill: String,
        color: String,
        width: Double,
        warnings: MutableSet<String>,
    ): List<CanvasFigureSnapshot> {
        val subpaths =
            try {
                if (kind == "path") SvgPathFlattener.flattenSubpaths(e.getAttribute("d")) else listOf(numbers(e.getAttribute("points")))
            } catch (_: IllegalArgumentException) {
                warnings += "An invalid SVG $kind was skipped."
                return emptyList()
            }
        val closedPaths =
            if (kind ==
                "polygon"
            ) {
                subpaths.map { path ->
                    if (path.size > 2 &&
                        path.first() != path.last()
                    ) {
                        path + path.first()
                    } else {
                        path
                    }
                }
            } else {
                subpaths
            }
        val validPaths = closedPaths.filter { it.size >= 2 }
        if (validPaths.isEmpty()) return emptyList()
        if (fill != "#00000000" && kind in setOf("path", "polyline", "polygon")) {
            warnings += "Filled SVG paths currently retain their editable stroke only."
        }
        return validPaths.mapIndexed { offset, points ->
            val transformed = points.map { map.point(it.x, it.y) }
            val x = transformed.minOf(CanvasPoint::x)
            val y = transformed.minOf(CanvasPoint::y)
            val right = transformed.maxOf(CanvasPoint::x)
            val bottom = transformed.maxOf(CanvasPoint::y)
            CanvasFigureSnapshot(
                index + offset,
                "stroke",
                x,
                y,
                max(1.0, right - x),
                max(1.0, bottom - y),
                color = color,
                strokeWidth = width,
                points = transformed.map { CanvasPoint(it.x - x, it.y - y) },
            )
        }
    }

    private fun text(
        e: Element,
        i: Int,
        map: SvgCoordinateMap,
        color: String,
        warnings: MutableSet<String>,
    ): CanvasFigureSnapshot? {
        val value = e.textContent?.takeIf(String::isNotBlank) ?: return null
        val size = (SvgStyles.property(e, "font-size")?.removeSuffix("px")?.toDoubleOrNull() ?: 16.0) * map.fontScale()
        if (!SvgStyles.property(e, "font-family").isNullOrBlank()) warnings += "SVG font-family was replaced by the Canvas font fallback."
        val origin = map.point(number(e, "x") ?: 0.0, number(e, "y") ?: 0.0)
        return CanvasFigureSnapshot(
            i,
            "text",
            origin.x,
            origin.y,
            max(80.0, value.length * size * 0.6),
            size * 2,
            content = value,
            color = color,
        )
    }

    private fun figure(
        i: Int,
        kind: String,
        x: Double,
        y: Double,
        width: Double,
        height: Double,
        map: SvgCoordinateMap,
        fill: String,
        stroke: String?,
        strokeWidth: Double,
    ): CanvasFigureSnapshot {
        val bounds = map.bounds(x, y, width, height)
        return CanvasFigureSnapshot(
            i,
            kind,
            bounds.x,
            bounds.y,
            bounds.width,
            bounds.height,
            color = fill,
            strokeWidth = strokeWidth,
            strokeColor = stroke,
        )
    }

    private fun number(
        e: Element,
        name: String,
    ): Double? =
        e
            .getAttribute(name)
            .trim()
            .removeSuffix("px")
            .toDoubleOrNull()
            ?.takeIf(Double::isFinite)

    private fun numbers(source: String): List<CanvasPoint> {
        val tokens = source.trim().split(Regex("[\\s,]+")).filter(String::isNotEmpty)
        require(tokens.size % 2 == 0)
        val values = tokens.map { it.toDoubleOrNull()?.takeIf(Double::isFinite) ?: throw IllegalArgumentException("Invalid SVG points") }
        return values.chunked(2).map { CanvasPoint(it[0], it[1]) }
    }
}
