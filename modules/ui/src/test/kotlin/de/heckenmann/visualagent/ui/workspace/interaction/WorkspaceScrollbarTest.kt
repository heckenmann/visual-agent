package de.heckenmann.visualagent.ui.workspace.interaction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.application.ComposePanelServices
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.interaction.*
import de.heckenmann.visualagent.ui.workspace.panels.*
import de.heckenmann.visualagent.ui.workspace.rail.*
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs
import kotlin.test.assertTrue

/** Measures the actual rendered thumb, not just the presence of the scrollbar track. */
class WorkspaceScrollbarTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `settled thumb represents visible panels after repeated visibility changes`() {
        val original =
            listOf(
                panel("a", 600),
                panel("b", 540, visible = false),
                panel("c", 720),
                panel("d", 490, visible = false),
                panel("e", 510, visible = false),
            )
        var windows by mutableStateOf(original)
        val services = mockk<ComposePanelServices>(relaxed = true)

        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color.Green)) {
                Box(Modifier.size(450.dp, 340.dp)) {
                    ComposeSplitWorkspace(
                        windows = windows,
                        panelServices = services,
                        onToggleWindow = {},
                        onReorderWindows = {},
                        onResizeWindow = { _, _ -> },
                        minPanelWidth = ComposeWorkspaceWindowBounds.MIN_WIDTH,
                        viewport = ComposeWorkspaceViewport(450, 340),
                        autoRevealWorkspacePanels = false,
                        workspaceEdgeScrollingEnabled = false,
                    )
                }
            }
        }

        val scrollbar = compose.onNodeWithTag("workspace-horizontal-scrollbar")
        repeat(3) {
            compose.runOnIdle { windows = original.map { if (it.id == "b") it.copy(visible = true) else it } }
            compose.waitForIdle()
            compose.runOnIdle { windows = original }
            compose.waitForIdle()
        }

        val left = scrollbar.thumb()
        val trackWidth = scrollbar.fetchSemanticsNode().size.width
        val expected = trackWidth * 450f / workspaceRowWidth(listOf(600, 720))
        assertTrue(abs(left.count() - expected) <= 3f, "Left thumb width: ${left.count()}, expected ${expected}px")
        scrollbar.performMouseInput {
            moveTo(Offset((left.first + left.last) / 2f, bottom - 2f))
            press()
            moveTo(Offset(right + left.count(), bottom - 2f))
            release()
        }
        compose.waitForIdle()

        val right = scrollbar.thumb()
        assertTrue(abs(right.count() - expected) <= 3f, "Right thumb width: ${right.count()}, expected ${expected}px")
        assertTrue(trackWidth - right.last <= 3, "Thumb did not reach the right edge: $right of $trackWidth")

        scrollbar.performMouseInput {
            moveTo(Offset((right.first + right.last) / 2f, bottom - 2f))
            press()
            moveTo(Offset(-right.count().toFloat(), bottom - 2f))
            release()
        }
        compose.waitForIdle()
        assertTrue(scrollbar.thumb().first <= 2, "Thumb did not return to the left edge")

        compose.runOnIdle { windows = original.map { it.copy(visible = it.id == "a", preferredWidth = 350) } }
        compose.waitForIdle()
        scrollbar.assertDoesNotExist()
    }

    private fun SemanticsNodeInteraction.thumb(): IntRange {
        val image = captureToImage().toPixelMap()
        val y = image.height - 4
        val green =
            (0 until image.width).filter { x ->
                val px = image[x, y]
                px.green - maxOf(px.red, px.blue) > 0.1f
            }
        assertTrue(green.isNotEmpty(), "Expected a visible green scrollbar thumb")
        return green.first()..green.last()
    }

    private fun panel(
        id: String,
        width: Int,
        visible: Boolean = true,
    ) = ComposeWorkspaceWindow(
        id = id,
        icon = id,
        title = id,
        subtitle = id,
        bounds = ComposeWorkspaceWindowBounds(0, 0, width, 200),
        visible = visible,
    )
}
