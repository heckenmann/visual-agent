package de.heckenmann.visualagent.canvas.svg

import de.heckenmann.visualagent.canvas.CanvasPoint

/** Enforces one point limit across every subpath generated from an SVG path. */
internal class SvgPathPointBudget {
    private var count = 0

    fun add(
        points: MutableList<CanvasPoint>,
        point: CanvasPoint,
    ) {
        if (points.lastOrNull() == point) return
        require(count < MAX_POINTS) { "SVG path exceeds the point limit." }
        points.add(point)
        count++
    }

    private companion object {
        const val MAX_POINTS = 2_000
    }
}
