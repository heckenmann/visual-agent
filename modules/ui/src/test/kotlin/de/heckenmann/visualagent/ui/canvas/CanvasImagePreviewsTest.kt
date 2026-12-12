package de.heckenmann.visualagent.ui.canvas

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import de.heckenmann.visualagent.protocol.CanvasFigureSnapshot
import io.ak1.drawbox.domain.model.Element
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class CanvasImagePreviewsTest {
    @Test
    fun `portrait source is downsampled and centered without stretching or changing figure bounds`() {
        val figure = CanvasFigureSnapshot(0, "image", 10.0, 20.0, 320.0, 240.0, content = "imports/portrait.png")
        val placement = assertNotNull(figure.imagePlacement())
        val source = assertNotNull(prepareCanvasImage(portraitPng()))
        assertEquals(IntSize(256, 512), source.size)
        val fitted = source.fitTo(placement.size)
        assertSame(fitted, fitted.fitTo(placement.size))

        val element = assertIs<Element.Image>(figure.toDrawBox(fitted, lightColorScheme()))
        assertEquals(listOf(Offset(10f, 20f), Offset(330f, 260f)), element.points)
        Image.makeFromEncoded(element.bytes).use { image ->
            assertEquals(320, image.width)
            assertEquals(240, image.height)
            Bitmap.makeFromImage(image).use { pixels ->
                assertEquals(0, pixels.getColor(99, 120))
                assertEquals(INK, pixels.getColor(101, 120))
                assertEquals(INK, pixels.getColor(218, 120))
                assertEquals(0, pixels.getColor(221, 120))
            }
        }
    }

    @Test
    fun `unreadable sources and zero-size placements project as editable placeholders`() {
        val figure = CanvasFigureSnapshot(0, "image", 0.0, 0.0, 0.0, 40.0, content = "imports/broken.png")
        assertNull(figure.imagePlacement())
        val preview = prepareCanvasImage(byteArrayOf(1, 2, 3))
        assertNull(preview)
        assertIs<Element.Shape>(figure.toDrawBox(preview, lightColorScheme()))
    }

    private fun portraitPng(): ByteArray =
        Surface.makeRasterN32Premul(300, 600).use { surface ->
            surface.canvas.clear(INK)
            surface.makeImageSnapshot().use { image ->
                checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { it.bytes }
            }
        }

    private companion object {
        const val INK = 0xff4a92ef.toInt()
    }
}
