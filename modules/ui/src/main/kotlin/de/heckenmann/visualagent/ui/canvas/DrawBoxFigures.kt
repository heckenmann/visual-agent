package de.heckenmann.visualagent.ui.canvas

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import de.heckenmann.visualagent.protocol.CanvasFigureSnapshot
import de.heckenmann.visualagent.protocol.CanvasFigureTransform
import de.heckenmann.visualagent.protocol.CanvasPoint
import de.heckenmann.visualagent.protocol.parseHexColor
import io.ak1.drawbox.SelectionChromeStyle
import io.ak1.drawbox.domain.model.Element
import io.ak1.drawbox.domain.model.ShapeType
import io.ak1.drawbox.domain.model.bounds
import io.ak1.drawbox.domain.model.positions
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import kotlin.math.abs

private const val ELLIPSE_TEXTURE_SIZE = 128

internal fun ColorScheme.canvasSelectionStyle(): SelectionChromeStyle = SelectionChromeStyle(accent = primary)

internal fun CanvasFigureSnapshot.toDrawBox(
    image: CanvasImageTexture?,
    scheme: ColorScheme,
): Element {
    val id = index.toString()
    val origin = Offset(x.toFloat(), y.toFloat())
    val size = Offset(width.toFloat(), height.toFloat())
    val corners = listOf(origin, origin + size)
    val color = color.toComposeColor(scheme.defaultFigureColor(type))
    val rotation = rotation.toFloat()
    return when (type) {
        "text" ->
            Element.Text(
                id = id,
                text = content,
                fontSize = 14f,
                color = color,
                topLeft = origin,
                wrapWidth = size.x,
                measuredHeight = size.y,
                zIndex = index,
                rotation = rotation,
            )
        "stroke" ->
            Element.Path(
                id = id,
                samples = points.map { Element.PathSample(origin + it.toOffset(), strokeWidth.toFloat()) },
                strokeColor = color,
                strokeWidth = strokeWidth.toFloat(),
                alpha = 1f,
                zIndex = index,
                rotation = rotation,
            )
        // This product includes DNG technology under license by Adobe.
        "image" ->
            if (image == null) {
                Element.Shape(
                    id = id,
                    shapeType = ShapeType.RECTANGLE,
                    points = corners,
                    strokeColor = color,
                    strokeWidth = 1f,
                    zIndex = index,
                    rotation = rotation,
                )
            } else {
                Element.Image(
                    id = id,
                    bytes = image.png,
                    intrinsicSize = Size(image.size.width.toFloat(), image.size.height.toFloat()),
                    points = corners,
                    zIndex = index,
                    rotation = rotation,
                )
            }
        "line" ->
            Element.Shape(
                id = id,
                shapeType = ShapeType.LINE,
                points = if (points.size == 2) points.map { origin + it.toOffset() } else corners,
                strokeColor = color,
                strokeWidth = strokeWidth.toFloat(),
                bend = bend?.toOffset() ?: Offset.Zero,
                zIndex = index,
                rotation = rotation,
            )
        "circle" ->
            if (abs(size.x - size.y) > 0.001f) {
                // Older documents can contain non-square circle bounds.
                Element.Image(
                    id = id,
                    bytes = ellipseTexture(color),
                    intrinsicSize = Size(ELLIPSE_TEXTURE_SIZE.toFloat(), ELLIPSE_TEXTURE_SIZE.toFloat()),
                    points = corners,
                    zIndex = index,
                    rotation = rotation,
                )
            } else {
                Element.Shape(
                    id = id,
                    shapeType = ShapeType.CIRCLE,
                    points = listOf(origin + Offset(0f, size.y / 2), origin + Offset(size.x, size.y / 2)),
                    strokeColor = strokeColor.orEmpty().toComposeColor(color),
                    fillColor = color,
                    strokeEnabled = strokeColor != null,
                    strokeWidth = strokeWidth.toFloat(),
                    zIndex = index,
                    rotation = rotation,
                )
            }
        else ->
            Element.Shape(
                id = id,
                shapeType = ShapeType.RECTANGLE,
                points = corners,
                strokeColor = strokeColor.orEmpty().toComposeColor(color),
                fillColor = color,
                strokeEnabled = strokeColor != null,
                strokeWidth = strokeWidth.toFloat(),
                zIndex = index,
                rotation = rotation,
            )
    }
}

private fun ellipseTexture(color: Color): ByteArray =
    Surface.makeRasterN32Premul(ELLIPSE_TEXTURE_SIZE, ELLIPSE_TEXTURE_SIZE).use { surface ->
        surface.canvas.clear(0)
        Paint().use { paint ->
            paint.isAntiAlias = true
            paint.color = color.toArgb()
            val size = ELLIPSE_TEXTURE_SIZE.toFloat()
            surface.canvas.drawOval(Rect.makeWH(size, size), paint)
        }
        surface.makeImageSnapshot().use { image ->
            checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { it.bytes }
        }
    }

internal fun Element.toCanvasTransform(): CanvasFigureTransform {
    val bounds = bounds()
    val origin = bounds.topLeft
    val editablePoints =
        when (this) {
            is Element.Path -> positions
            is Element.Shape -> if (shapeType == ShapeType.LINE) points else emptyList()
            else -> emptyList()
        }
    val bend = (this as? Element.Shape)?.bend?.takeUnless { it == Offset.Zero }
    return CanvasFigureTransform(
        index = id.toInt(),
        x = origin.x.toDouble(),
        y = origin.y.toDouble(),
        width = bounds.width.toDouble(),
        height = bounds.height.toDouble(),
        points = editablePoints.map { (it - origin).toCanvasPoint() },
        rotation = rotation.toDouble(),
        bend = bend?.toCanvasPoint(),
    )
}

internal fun Offset.toCanvasPoint(): CanvasPoint = CanvasPoint(x.toDouble(), y.toDouble())

private fun CanvasPoint.toOffset(): Offset = Offset(x.toFloat(), y.toFloat())

internal fun String.toComposeColor(defaultColor: Color): Color {
    val argb = parseHexColor(this) ?: return defaultColor
    return Color(argb)
}

private fun ColorScheme.defaultFigureColor(type: String): Color =
    when (type) {
        "circle" -> secondary
        "line" -> tertiary
        "stroke", "text" -> onSurface
        "image" -> outline
        else -> primary
    }
