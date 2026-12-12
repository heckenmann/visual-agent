package de.heckenmann.visualagent.ui.workspace.rail
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.Density
import de.heckenmann.visualagent.AppIdentity
import de.heckenmann.visualagent.ui.theme.*
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.interaction.*
import de.heckenmann.visualagent.ui.workspace.panels.*
import de.heckenmann.visualagent.ui.workspace.rail.*
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Verifies that the workspace logo keeps its art and logical size as display density changes. */
class ComposeWorkspaceBrandTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `workspace logo stays sharp at standard fractional and double density`() {
        val scale = mutableFloatStateOf(1f)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(scale.floatValue)) {
                MaterialTheme { Box(Modifier.background(Color.White)) { ComposeWorkspaceBrand() } }
            }
        }

        for (density in listOf(1f, 1.5f, 2f, 1f)) {
            compose.runOnIdle { scale.floatValue = density }
            compose.waitUntil(
                5_000,
            ) { compose.onAllNodesWithContentDescription(AppIdentity.DISPLAY_NAME).fetchSemanticsNodes().isNotEmpty() }
            val pixels = compose.onNodeWithContentDescription(AppIdentity.DISPLAY_NAME).captureToImage().toPixelMap()
            val extent = (40 * density).toInt()
            assertEquals(extent, pixels.width)
            assertEquals(extent, pixels.height)
            assertEquals(0xFFD0BCFF.toInt(), pixels[extent / 2, extent / 2].toArgb(), "The center star must remain lavender")
            assertEquals(0xFF141218.toInt(), pixels[extent / 8, extent / 3].toArgb(), "The tile must retain its dark fill")
            // The straight edge starts at x=16 of the 512-unit SVG viewbox.
            // A fractional edge pixel blends the tile and background instead of snapping to either.
            val edge = extent / 32f
            val edgePixel = edge.toInt()
            val expectedRed = 1f - (1f - 0x14 / 255f) * (edgePixel + 1f - edge)
            assertTrue(abs(pixels[edgePixel, extent / 2].red - expectedRed) < 0.1f, "Unexpected edge at density $density")
        }
    }
}
