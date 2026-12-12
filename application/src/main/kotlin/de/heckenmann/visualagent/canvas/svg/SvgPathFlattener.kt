package de.heckenmann.visualagent.canvas.svg

import de.heckenmann.visualagent.canvas.CanvasPoint
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Converts SVG path commands into a bounded editable polyline for the current Canvas model. */
internal object SvgPathFlattener {
    private const val MAX_COMMANDS = 20_000
    private const val CURVE_STEPS = 12
    private val tokenPattern = Regex("[AaCcHhLlMmQqSsTtVvZz]|[-+]?(?:\\d*\\.)?\\d+(?:[eE][-+]?\\d+)?")

    fun flatten(source: String): List<CanvasPoint> = flattenSubpaths(source).flatten()

    fun flattenSubpaths(source: String): List<List<CanvasPoint>> {
        val matches = tokenPattern.findAll(source).toList()
        var scannedUntil = 0
        for (match in matches) {
            require(source.substring(scannedUntil, match.range.first).all { it.isWhitespace() || it == ',' }) {
                "SVG path contains unsupported syntax."
            }
            scannedUntil = match.range.last + 1
        }
        require(source.substring(scannedUntil).all { it.isWhitespace() || it == ',' }) {
            "SVG path contains unsupported syntax."
        }
        val tokens = matches.map { it.value }
        require(tokens.size <= MAX_COMMANDS * 7) { "SVG path exceeds the command limit." }
        val budget = SvgPathPointBudget()
        val paths = mutableListOf<MutableList<CanvasPoint>>()
        var points = mutableListOf<CanvasPoint>().also(paths::add)
        var index = 0
        var command: Char? = null
        var x = 0.0
        var y = 0.0
        var startX = 0.0
        var startY = 0.0
        var previousControlX: Double? = null
        var previousControlY: Double? = null
        var previousCommand = ' '
        var commands = 0

        fun number(): Double {
            require(index < tokens.size && tokens[index].firstOrNull()?.isLetter() != true) {
                "SVG path command is missing a coordinate."
            }
            return tokens[index++].toDouble().also { require(it.isFinite()) { "SVG path contains a non-finite coordinate." } }
        }

        fun point(
            px: Double,
            py: Double,
        ) {
            budget.add(points, CanvasPoint(px, py))
        }

        while (index < tokens.size) {
            if (tokens[index].first().isLetter()) command = tokens[index++].single()
            val active = command ?: throw IllegalArgumentException("SVG path must start with a command.")
            val relative = active.isLowerCase()
            val op = active.uppercaseChar()
            commands++
            require(commands <= MAX_COMMANDS) { "SVG path exceeds the command limit." }

            fun px(value: Double) = if (relative) x + value else value

            fun py(value: Double) = if (relative) y + value else value
            when (op) {
                'M', 'L' -> {
                    val nx = px(number())
                    val ny = py(number())
                    x = nx
                    y = ny
                    if (op == 'M' && points.isNotEmpty()) {
                        points = mutableListOf()
                        paths += points
                    }
                    point(x, y)
                    if (op == 'M') {
                        startX = x
                        startY = y
                        command = if (relative) 'l' else 'L'
                    }
                    previousControlX = null
                    previousControlY = null
                }
                'T' -> {
                    val x1 = if (previousCommand in "QT") 2 * x - (previousControlX ?: x) else x
                    val y1 = if (previousCommand in "QT") 2 * y - (previousControlY ?: y) else y
                    val nx = px(number())
                    val ny = py(number())
                    quadratic(points, budget, x, y, x1, y1, nx, ny)
                    x = nx
                    y = ny
                    previousControlX = x1
                    previousControlY = y1
                }
                'H' -> {
                    x = px(number())
                    point(x, y)
                    previousControlX = null
                    previousControlY = null
                }
                'V' -> {
                    y = py(number())
                    point(x, y)
                    previousControlX = null
                    previousControlY = null
                }
                'C' -> {
                    val x1 = px(number())
                    val y1 = py(number())
                    val x2 = px(number())
                    val y2 = py(number())
                    val nx = px(number())
                    val ny = py(number())
                    cubic(points, budget, x, y, x1, y1, x2, y2, nx, ny)
                    x = nx
                    y = ny
                    previousControlX = x2
                    previousControlY = y2
                }
                'S' -> {
                    val x1 = if (previousCommand in "CS") 2 * x - (previousControlX ?: x) else x
                    val y1 = if (previousCommand in "CS") 2 * y - (previousControlY ?: y) else y
                    val x2 = px(number())
                    val y2 = py(number())
                    val nx = px(number())
                    val ny = py(number())
                    cubic(points, budget, x, y, x1, y1, x2, y2, nx, ny)
                    x = nx
                    y = ny
                    previousControlX = x2
                    previousControlY = y2
                }
                'Q' -> {
                    val x1 = px(number())
                    val y1 = py(number())
                    val nx = px(number())
                    val ny = py(number())
                    quadratic(points, budget, x, y, x1, y1, nx, ny)
                    x = nx
                    y = ny
                    previousControlX = x1
                    previousControlY = y1
                }
                'A' -> {
                    val rx = abs(number())
                    val ry = abs(number())
                    val rotation = number()
                    val largeArc = number()
                    val sweep = number()
                    require(largeArc in 0.0..1.0 && sweep in 0.0..1.0) { "SVG arc flags must be zero or one." }
                    val nx = px(number())
                    val ny = py(number())
                    appendArc(points, budget, x, y, rx, ry, rotation, largeArc == 1.0, sweep == 1.0, nx, ny)
                    x = nx
                    y = ny
                    previousControlX = null
                    previousControlY = null
                }
                'Z' -> {
                    x = startX
                    y = startY
                    point(x, y)
                    previousControlX = null
                    previousControlY = null
                    command = null
                }
                else -> throw IllegalArgumentException("SVG path command '$active' is not supported.")
            }
            previousCommand = op
        }
        val result = paths.filter(List<CanvasPoint>::isNotEmpty)
        require(result.isNotEmpty()) { "SVG path contains no geometry." }
        return result
    }

    private fun cubic(
        points: MutableList<CanvasPoint>,
        budget: SvgPathPointBudget,
        x0: Double,
        y0: Double,
        x1: Double,
        y1: Double,
        x2: Double,
        y2: Double,
        x3: Double,
        y3: Double,
    ) {
        for (step in 1..CURVE_STEPS) {
            val t = step.toDouble() / CURVE_STEPS
            val u = 1 - t
            budget.add(
                points,
                CanvasPoint(
                    u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x3,
                    u * u * u * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y3,
                ),
            )
        }
    }

    private fun quadratic(
        points: MutableList<CanvasPoint>,
        budget: SvgPathPointBudget,
        x0: Double,
        y0: Double,
        x1: Double,
        y1: Double,
        x2: Double,
        y2: Double,
    ) {
        for (step in 1..CURVE_STEPS) {
            val t = step.toDouble() / CURVE_STEPS
            val u = 1 - t
            budget.add(points, CanvasPoint(u * u * x0 + 2 * u * t * x1 + t * t * x2, u * u * y0 + 2 * u * t * y1 + t * t * y2))
        }
    }

    private fun appendArc(
        points: MutableList<CanvasPoint>,
        budget: SvgPathPointBudget,
        x1: Double,
        y1: Double,
        rawRx: Double,
        rawRy: Double,
        rotation: Double,
        largeArc: Boolean,
        sweep: Boolean,
        x2: Double,
        y2: Double,
    ) {
        if (rawRx == 0.0 || rawRy == 0.0 || (x1 == x2 && y1 == y2)) {
            budget.add(points, CanvasPoint(x2, y2))
            return
        }
        val phi = rotation * Math.PI / 180.0
        val cosPhi = cos(phi)
        val sinPhi = sin(phi)
        val halfDx = (x1 - x2) / 2.0
        val halfDy = (y1 - y2) / 2.0
        val xPrime = cosPhi * halfDx + sinPhi * halfDy
        val yPrime = -sinPhi * halfDx + cosPhi * halfDy
        var rx = rawRx
        var ry = rawRy
        val scale = xPrime * xPrime / (rx * rx) + yPrime * yPrime / (ry * ry)
        if (scale > 1.0) {
            val factor = sqrt(scale)
            rx *= factor
            ry *= factor
        }
        val numerator = max(0.0, rx * rx * ry * ry - rx * rx * yPrime * yPrime - ry * ry * xPrime * xPrime)
        val denominator = max(1e-12, rx * rx * yPrime * yPrime + ry * ry * xPrime * xPrime)
        val sign = if (largeArc == sweep) -1.0 else 1.0
        val coefficient = sign * sqrt(numerator / denominator)
        val cxPrime = coefficient * rx * yPrime / ry
        val cyPrime = coefficient * -ry * xPrime / rx
        val cx = cosPhi * cxPrime - sinPhi * cyPrime + (x1 + x2) / 2.0
        val cy = sinPhi * cxPrime + cosPhi * cyPrime + (y1 + y2) / 2.0
        val start = atan2((yPrime - cyPrime) / ry, (xPrime - cxPrime) / rx)
        var delta =
            angleBetween(
                (xPrime - cxPrime) / rx,
                (yPrime - cyPrime) / ry,
                (-xPrime - cxPrime) / rx,
                (-yPrime - cyPrime) / ry,
            )
        if (!sweep && delta > 0) delta -= 2 * Math.PI
        if (sweep && delta < 0) delta += 2 * Math.PI
        val steps = ceil(abs(delta) / (Math.PI / 12)).toInt().coerceIn(2, 72)
        for (step in 1..steps) {
            val angle = start + delta * step / steps
            budget.add(
                points,
                CanvasPoint(
                    cx + cosPhi * rx * cos(angle) - sinPhi * ry * sin(angle),
                    cy + sinPhi * rx * cos(angle) + cosPhi * ry * sin(angle),
                ),
            )
        }
        points[points.lastIndex] = CanvasPoint(x2, y2)
    }

    private fun angleBetween(
        ux: Double,
        uy: Double,
        vx: Double,
        vy: Double,
    ): Double = atan2(ux * vy - uy * vx, ux * vx + uy * vy)
}
