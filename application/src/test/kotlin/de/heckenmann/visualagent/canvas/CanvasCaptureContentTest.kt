package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.error.CanvasOperationException
import de.heckenmann.visualagent.image.RgbaPngEncoder
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CanvasCaptureContentTest {
    @Test
    fun `capture dimensions and PNG include the far edge of a rotated figure`() {
        val rectangle = CanvasFigureSnapshot(0, "rectangle", 740.0, 240.0, 20.0, 300.0, color = "#ffffff", rotation = 90.0)
        val canvas = CanvasSnapshot(1, 100, true, figures = listOf(rectangle))
        val (width, height) = CanvasCaptureLimits.dimensions(canvas)

        assertEquals(940, width)
        assertEquals(600, height)
        pixels(CanvasPngRenderer.render(canvas, width, height)) { image ->
            assertEquals(0xFFFFFFFF.toInt(), image.getColor(895, 390))
            assertEquals(BACKGROUND, image.getColor(905, 390))
        }
    }

    @Test
    fun `PNG preserves a falling line and distinct rectangle and circle colors`() {
        val figures =
            listOf(
                CanvasFigureSnapshot(
                    0,
                    "line",
                    10.0,
                    10.0,
                    40.0,
                    40.0,
                    color = "#ffffff",
                    strokeWidth = 3.0,
                    points = listOf(CanvasPoint(0.0, 40.0), CanvasPoint(40.0, 0.0)),
                ),
                CanvasFigureSnapshot(
                    1,
                    "rectangle",
                    60.0,
                    10.0,
                    25.0,
                    25.0,
                    color = "#ffff00",
                    strokeWidth = 4.0,
                    strokeColor = "#0000ff",
                ),
                CanvasFigureSnapshot(2, "circle", 60.0, 45.0, 25.0, 25.0, color = "#00ff00"),
            )
        val canvas = CanvasSnapshot(figures.size, 100, true, figures = figures)
        pixels(CanvasPngRenderer.render(canvas, 100, 80)) { image ->
            assertEquals(0xFFFFFFFF.toInt(), image.getColor(29, 30))
            assertEquals(BACKGROUND, image.getColor(18, 18))
            assertEquals(0xFF0000FF.toInt(), image.getColor(60, 22))
            assertEquals(0xFFFFFF00.toInt(), image.getColor(72, 22))
            assertEquals(0xFF00FF00.toInt(), image.getColor(72, 57))
        }
    }

    @Test
    fun `PNG renders both diagonal directions and reversed horizontal and vertical endpoints`() {
        val figures =
            listOf(
                line(0, 10.0, 10.0, 40.0, 40.0, listOf(CanvasPoint(0.0, 40.0), CanvasPoint(40.0, 0.0))),
                line(1, 60.0, 10.0, 40.0, 40.0, listOf(CanvasPoint(0.0, 0.0), CanvasPoint(40.0, 40.0))),
                line(2, 110.0, 10.0, 40.0, 40.0, listOf(CanvasPoint(40.0, 0.0), CanvasPoint(0.0, 40.0))),
                line(3, 10.0, 70.0, 40.0, 0.0, listOf(CanvasPoint(40.0, 0.0), CanvasPoint(0.0, 0.0))),
                line(4, 70.0, 60.0, 0.0, 40.0, listOf(CanvasPoint(0.0, 40.0), CanvasPoint(0.0, 0.0))),
            )
        val canvas = CanvasSnapshot(figures.size, 100, true, figures = figures)

        pixels(CanvasPngRenderer.render(canvas, 160, 100)) { image ->
            assertEquals(0xFFFFFFFF.toInt(), image.getColor(30, 30))
            assertEquals(BACKGROUND, image.getColor(18, 18))
            assertEquals(0xFFFFFFFF.toInt(), image.getColor(80, 30))
            assertEquals(BACKGROUND, image.getColor(98, 18))
            assertEquals(0xFFFFFFFF.toInt(), image.getColor(130, 30))
            assertEquals(BACKGROUND, image.getColor(118, 18))
            assertEquals(0xFFFFFFFF.toInt(), image.getColor(30, 70))
            assertEquals(0xFFFFFFFF.toInt(), image.getColor(70, 80))
        }
    }

    @Test
    fun `imported image pixels appear at the requested position and scale`() {
        val red = 0xFFFF0000.toInt()
        val blue = 0xFF0000FF.toInt()
        val fixture = RgbaPngEncoder.encodeArgb(2, 1, intArrayOf(red, blue))
        val snapshot = snapshot("image", "imports/fixture.png")
        val bytes =
            CanvasPngRenderer.render(snapshot, 100, 80) { path ->
                assertEquals("imports/fixture.png", path)
                fixture
            }
        pixels(bytes) { image ->
            assertEquals(red, image.getColor(12, 30))
            assertEquals(blue, image.getColor(47, 30))
            assertEquals(BACKGROUND, image.getColor(5, 5))
        }
    }

    @Test
    fun `text capture renders actual glyphs instead of a rectangle border`() {
        val blank = CanvasPngRenderer.render(snapshot("text", ""), 100, 80)
        val text = CanvasPngRenderer.render(snapshot("text", "Hello"), 100, 80)
        pixels(blank) { image -> assertEquals(BACKGROUND, image.getColor(10, 10)) }
        pixels(text) { image ->
            val ink = (12..46).sumOf { x -> (13..26).count { y -> image.getColor(x, y) != BACKGROUND } }
            assertTrue(ink > 20, "Glyph interiors must contain text pixels")
            assertEquals(BACKGROUND, image.getColor(10, 10), "The old rectangle outline must be absent")
        }
    }

    @Test
    fun `image decoder rejects excessive declared dimensions and unreadable content`() {
        val oversizedHeader =
            RgbaPngEncoder.encodeArgb(1, 1, intArrayOf(-1)).also { bytes ->
                bytes[16] = 0x7f
            }
        assertFailsWith<CanvasOperationException> { CanvasPngRenderer.render(snapshot("image", "fixture"), 100, 80) { oversizedHeader } }
        assertFailsWith<CanvasOperationException> { CanvasPngRenderer.render(snapshot("image", "fixture"), 100, 80) { byteArrayOf(1, 2) } }
        assertFailsWith<CanvasOperationException> { CanvasPngRenderer.render(snapshot("image", "fixture"), 100, 80) }
    }

    @Test
    fun `captured PNG remains immutable after source pixels change`() {
        var fixture = RgbaPngEncoder.encodeArgb(1, 1, intArrayOf(0xFFFF0000.toInt()))
        val original = CanvasPngRenderer.render(snapshot("image", "fixture"), 100, 80) { fixture }
        fixture = RgbaPngEncoder.encodeArgb(1, 1, intArrayOf(0xFF0000FF.toInt()))
        val updated = CanvasPngRenderer.render(snapshot("image", "fixture"), 100, 80) { fixture }
        pixels(original) { assertEquals(0xFFFF0000.toInt(), it.getColor(30, 30)) }
        pixels(updated) { assertEquals(0xFF0000FF.toInt(), it.getColor(30, 30)) }
    }

    private fun snapshot(
        type: String,
        content: String,
    ) = CanvasSnapshot(
        figureCount = 1,
        zoomPercent = 100,
        gridVisible = true,
        figures = listOf(CanvasFigureSnapshot(0, type, 10.0, 10.0, 40.0, 40.0, content, "#FFFFFFFF")),
    )

    private fun pixels(
        bytes: ByteArray,
        assertPixels: (Bitmap) -> Unit,
    ) {
        Image.makeFromEncoded(bytes).use { image -> Bitmap.makeFromImage(image).use(assertPixels) }
    }

    private fun line(
        index: Int,
        x: Double,
        y: Double,
        width: Double,
        height: Double,
        points: List<CanvasPoint>,
    ) = CanvasFigureSnapshot(index, "line", x, y, width, height, color = "#ffffff", strokeWidth = 3.0, points = points)

    private companion object {
        const val BACKGROUND = 0xFF191A21.toInt()
    }
}
