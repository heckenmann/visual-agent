package de.heckenmann.visualagent.ui.canvas

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import io.ak1.drawbox.domain.model.Element
import io.ak1.drawbox.domain.model.Viewport
import io.ak1.drawbox.domain.model.bounds
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** A snapshot of the view used to position a new element without reading live UI state from I/O. */
internal class CanvasInsertionArea(
    private val viewport: Viewport,
    private val size: IntSize,
    private val elements: List<Element>,
) {
    fun centerFor(
        width: Float,
        height: Float,
    ): Offset {
        val center = viewport.screenToWorld(Offset(size.width / 2f, size.height / 2f))
        val margin = 12f / viewport.scale
        val halfWidth = width / 2f + margin
        val halfHeight = height / 2f + margin
        val horizontal = (size.width / viewport.scale / 2f - halfWidth).coerceAtLeast(0f)
        val vertical = (size.height / viewport.scale / 2f - halfHeight).coerceAtLeast(0f)
        val occupied = elements.map(Element::cameraBounds)
        val positions =
            listOf(
                center,
                center + Offset(0f, vertical),
                center - Offset(0f, vertical),
                center + Offset(horizontal, 0f),
                center - Offset(horizontal, 0f),
                center + Offset(horizontal, vertical),
                center + Offset(-horizontal, vertical),
                center + Offset(horizontal, -vertical),
                center - Offset(horizontal, vertical),
            )
        return positions.firstOrNull { candidate ->
            val bounds = Rect(candidate.x - halfWidth, candidate.y - halfHeight, candidate.x + halfWidth, candidate.y + halfHeight)
            occupied.none(bounds::overlaps)
        } ?: center
    }
}

internal fun Element.cameraBounds(): Rect {
    val rect = bounds()
    if (rotation == 0f) return rect
    val radians = Math.toRadians(rotation.toDouble())
    val cosine = abs(cos(radians)).toFloat()
    val sine = abs(sin(radians)).toFloat()
    val halfWidth = (rect.width * cosine + rect.height * sine) / 2f
    val halfHeight = (rect.width * sine + rect.height * cosine) / 2f
    val center = rect.center
    return Rect(center.x - halfWidth, center.y - halfHeight, center.x + halfWidth, center.y + halfHeight)
}
