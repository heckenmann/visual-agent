package de.heckenmann.visualagent.canvas

import org.jetbrains.skia.Canvas
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.PathBuilder
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface

/** Renders bounded, server-owned canvas snapshots with Skia's AWT-free CPU raster API. */
object CanvasPngRenderer {
    /** Renders actual figure content; image bytes must come from an authorized managed-file resolver. */
    fun render(
        snapshot: CanvasSnapshot,
        width: Int,
        height: Int,
        imageBytes: (String) -> ByteArray = { throw IllegalArgumentException("No managed image resolver was supplied") },
    ): ByteArray {
        CanvasCaptureLimits.validateSize(width, height)
        val frame = CanvasCaptureLimits.frame(snapshot)
        return Surface.makeRasterN32Premul(width, height).use { surface ->
            surface.canvas.clear(0xFF191A21.toInt())
            surface.canvas.translate(frame.dx, frame.dy)
            snapshot.figures.forEach { drawFigure(surface.canvas, it, imageBytes) }
            surface.makeImageSnapshot().use { image ->
                checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { it.bytes }
            }
        }
    }

    private fun drawFigure(
        canvas: Canvas,
        figure: CanvasFigureSnapshot,
        imageBytes: (String) -> ByteArray,
    ) {
        val bounds = Rect.makeXYWH(figure.x.toFloat(), figure.y.toFloat(), figure.width.toFloat(), figure.height.toFloat())
        canvas.save()
        try {
            canvas.rotate(figure.rotation.toFloat(), bounds.left + bounds.width / 2, bounds.top + bounds.height / 2)
            drawContent(canvas, figure, bounds, imageBytes)
        } finally {
            canvas.restore()
        }
    }

    private fun drawContent(
        canvas: Canvas,
        figure: CanvasFigureSnapshot,
        bounds: Rect,
        imageBytes: (String) -> ByteArray,
    ) {
        Paint().use { paint ->
            paint.isAntiAlias = true
            paint.color = parseHexColor(figure.color) ?: defaultColor(figure.type)
            paint.strokeWidth = figure.strokeWidth.toFloat().coerceAtLeast(1f)
            when (figure.type) {
                "circle" -> {
                    canvas.drawOval(bounds, paint)
                    figure.strokeColor?.let(::parseHexColor)?.let {
                        paint.color = it
                        paint.mode = PaintMode.STROKE
                        canvas.drawOval(bounds, paint)
                    }
                }
                "line" -> drawSegment(canvas, figure, bounds, paint)
                "stroke" ->
                    figure.points.zipWithNext().forEach { (start, end) ->
                        canvas.drawLine(
                            (figure.x + start.x).toFloat(),
                            (figure.y + start.y).toFloat(),
                            (figure.x + end.x).toFloat(),
                            (figure.y + end.y).toFloat(),
                            paint,
                        )
                    }
                "text" -> CanvasTextRasterizer.draw(canvas, figure.content, bounds, paint.color)
                "image" -> CanvasImageRasterizer.draw(canvas, figure.content, bounds, imageBytes)
                else -> {
                    canvas.drawRect(bounds, paint)
                    figure.strokeColor?.let(::parseHexColor)?.let {
                        paint.color = it
                        paint.mode = PaintMode.STROKE
                        canvas.drawRect(bounds, paint)
                    }
                }
            }
        }
    }

    private fun drawSegment(
        canvas: Canvas,
        figure: CanvasFigureSnapshot,
        bounds: Rect,
        paint: Paint,
    ) {
        val start = figure.points.firstOrNull() ?: CanvasPoint(0.0, 0.0)
        val end = figure.points.lastOrNull() ?: CanvasPoint(figure.width, figure.height)
        val x1 = bounds.left + start.x.toFloat()
        val y1 = bounds.top + start.y.toFloat()
        val x2 = bounds.left + end.x.toFloat()
        val y2 = bounds.top + end.y.toFloat()
        val bend = figure.bend
        if (bend == null) {
            canvas.drawLine(x1, y1, x2, y2, paint)
        } else {
            paint.mode = PaintMode.STROKE
            PathBuilder().use { builder ->
                builder.moveTo(x1, y1).quadTo((x1 + x2) / 2 + bend.x.toFloat(), (y1 + y2) / 2 + bend.y.toFloat(), x2, y2)
                builder.detach().use { canvas.drawPath(it, paint) }
            }
        }
    }

    private fun defaultColor(type: String): Int =
        when (type) {
            "circle" -> 0xFFFF79C6.toInt()
            "line" -> 0xFF8BE9FD.toInt()
            "stroke" -> 0xFFF8F8F2.toInt()
            "text" -> 0xFFFFB86C.toInt()
            else -> 0xFF50FA7B.toInt()
        }
}
