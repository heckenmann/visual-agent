package de.heckenmann.visualagent.ui.canvas

import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.CanvasFigureSnapshot
import de.heckenmann.visualagent.protocol.CanvasPoint
import de.heckenmann.visualagent.protocol.CanvasSnapshot
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import io.ak1.drawbox.domain.model.Mode
import io.mockk.every
import io.mockk.mockk
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DrawBoxCanvasSelectionTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `selection uses theme accent and preserves overlapping figure pixels`() {
        val lightScheme = lightColorScheme(primary = Color(0xFF174EA6))
        val darkScheme = darkColorScheme(primary = Color(0xFF9FC3FF))
        assertEquals(lightScheme.primary, lightScheme.canvasSelectionStyle().accent)
        assertEquals(darkScheme.primary, darkScheme.canvasSelectionStyle().accent)

        val snapshot =
            CanvasSnapshot(
                revision = 1,
                figureCount = 3,
                zoomPercent = 100,
                gridVisible = false,
                selectedFigureIndices = setOf(1, 2),
                figures =
                    listOf(
                        CanvasFigureSnapshot(0, "rectangle", 20.0, 20.0, 180.0, 150.0, color = "#ff0000"),
                        CanvasFigureSnapshot(
                            1,
                            "rectangle",
                            40.0,
                            40.0,
                            100.0,
                            80.0,
                            color = "#00000000",
                            strokeWidth = 2.0,
                            strokeColor = "#00ff00",
                        ),
                        CanvasFigureSnapshot(2, "rectangle", 130.0, 60.0, 50.0, 50.0, color = "#0000ff"),
                    ),
            )

        listOf(lightScheme, darkScheme).forEach { scheme ->
            show(snapshot, scheme) { _, _, _ -> error("Unexpected stroke") }
            val selectedPixels = compose.onNodeWithTag("DrawBox canvas").captureToImage().toPixelMap()
            show(snapshot.copy(selectedFigureIndices = emptySet()), scheme) { _, _, _ -> error("Unexpected stroke") }
            val unselectedPixels = compose.onNodeWithTag("DrawBox canvas").captureToImage().toPixelMap()
            assertEquals(unselectedPixels[80, 80], selectedPixels[80, 80], "Selection must preserve the overlapping red figure")
            assertEquals(unselectedPixels[155, 85], selectedPixels[155, 85], "Selection must preserve the filled figure")
            assertEquals(Color.Red, selectedPixels[80, 80], "The transparent selected figure must reveal the red figure")
            assertTrue(hasAccentPixel(selectedPixels, scheme.primary), "Selection handles must use the visible theme accent")
        }
    }

    @Test
    fun `selection leaves alpha image transparency and theme-colored handles visible`() {
        val imageBytes = transparentImageBytes()
        val workspace = mockk<WorkspaceFilePort>()
        every { workspace.readBytes("alpha.png") } returns imageBytes
        val scheme = darkColorScheme(primary = Color(0xFF9FC3FF))
        val snapshot =
            CanvasSnapshot(
                revision = 1,
                figureCount = 2,
                zoomPercent = 100,
                gridVisible = false,
                selectedFigureIndices = setOf(1),
                figures =
                    listOf(
                        CanvasFigureSnapshot(0, "rectangle", 20.0, 20.0, 180.0, 150.0, color = "#ff0000"),
                        CanvasFigureSnapshot(1, "image", 40.0, 40.0, 100.0, 80.0, content = "alpha.png"),
                    ),
            )

        show(snapshot, scheme, workspace) { _, _, _ -> error("Unexpected stroke") }
        compose.waitUntil(5_000) {
            compose.onNodeWithTag("DrawBox canvas").captureToImage().toPixelMap()[60, 80] == Color.Green
        }
        val selectedPixels = compose.onNodeWithTag("DrawBox canvas").captureToImage().toPixelMap()
        show(snapshot.copy(selectedFigureIndices = emptySet()), scheme, workspace) { _, _, _ -> error("Unexpected stroke") }
        val unselectedPixels = compose.onNodeWithTag("DrawBox canvas").captureToImage().toPixelMap()

        assertEquals(unselectedPixels[110, 80], selectedPixels[110, 80], "The transparent image region must reveal the red figure")
        assertEquals(Color.Red, selectedPixels[110, 80])
        assertTrue(hasAccentPixel(selectedPixels, scheme.primary), "Selection handles must use the visible theme accent")
    }

    private fun show(
        snapshot: CanvasSnapshot,
        colorScheme: ColorScheme,
        workspace: WorkspaceFilePort = mockk(),
        onStroke: (List<CanvasPoint>, Float, Long) -> Unit,
    ) {
        compose.setContent {
            MaterialTheme(colorScheme = colorScheme) {
                CanvasSurface(snapshot, workspace, Mode.SELECT, true, {}, onStroke, Modifier.size(260.dp, 240.dp))
            }
        }
        compose.waitForIdle()
    }

    private fun hasAccentPixel(
        pixels: androidx.compose.ui.graphics.PixelMap,
        accent: Color,
    ): Boolean = (0 until pixels.height).any { y -> (0 until pixels.width).any { x -> pixels[x, y] == accent } }

    private fun transparentImageBytes(): ByteArray =
        Surface.makeRasterN32Premul(16, 16).use { surface ->
            surface.canvas.clear(0)
            Paint().use { paint ->
                paint.color = Color.Green.toArgb()
                surface.canvas.drawRect(Rect.makeXYWH(0f, 0f, 8f, 16f), paint)
            }
            surface.makeImageSnapshot().use { image ->
                checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { data -> data.bytes }
            }
        }
}
