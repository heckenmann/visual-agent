package de.heckenmann.visualagent.ui.workspace

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertTrue

/** Exercises the Fit control against the actual horizontal Compose workspace. */
class ComposeWorkspacePanelFitTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `fitting a middle panel enlarges only that panel and aligns its leading edge`() {
        val first = panel("first")
        val middle = panel("middle")
        val last = panel("last")
        workspace(listOf(first, middle, last))

        fit("middle")

        assertFitted("middle", trailingGap = WORKSPACE_PANEL_GAP)
        compose.runOnIdle {
            assertEquals(listOf(first, middle.copy(preferredWidth = 656), last), windows)
            assertEquals(listOf("middle" to 656), resizeCalls)
        }
    }

    @Test
    fun `fitting a wide last panel from a scrolled workspace shrinks it without a trailing gap`() {
        workspace(listOf(panel("first"), panel("middle"), panel("last", width = 880)))

        compose.onNodeWithTag("workspace-horizontal-list").performScrollToIndex(2)
        compose.onNodeWithTag("workspace-horizontal-list").performSemanticsAction(SemanticsActions.ScrollBy) { it(280f, 0f) }
        compose.waitForIdle()
        fit("last")

        assertFitted("last", trailingGap = 0)
        compose.runOnIdle { assertEquals(listOf("last" to 672), resizeCalls) }
    }

    @Test
    fun `fitting the first panel is stable and viewport changes need another explicit fit`() {
        workspace(listOf(panel("first"), panel("last")))

        fit("first")
        assertFitted("first", trailingGap = WORKSPACE_PANEL_GAP)
        fit("first")
        compose.runOnIdle {
            assertEquals(listOf("first" to 656), resizeCalls)
            measuredWidth = 780
        }

        assertEquals(656f, bounds("first").let { (it.right - it.left).value }, 1f)
        fit("first")
        assertFitted("first", trailingGap = WORKSPACE_PANEL_GAP)
        compose.runOnIdle { assertEquals(listOf("first" to 656, "first" to 736), resizeCalls) }
    }

    @Test
    fun `fit uses existing resize limits and does not round past the viewport`() {
        val density = Density(1.25f)
        assertEquals(280, density.workspaceFitWidth(240, isLast = true, minPanelWidth = 280))
        assertEquals(MAX_PANEL_WIDTH, density.workspaceFitWidth(4000, isLast = false, minPanelWidth = 280))
        val available = 731
        val width = density.workspaceFitWidth(available, isLast = false, minPanelWidth = 280)
        with(density) {
            val chrome = WORKSPACE_PANEL_RESIZER_WIDTH.dp.roundToPx() + WORKSPACE_PANEL_GAP.dp.roundToPx()
            assertTrue(width.dp.roundToPx() + chrome <= available)
            assertTrue((width + 1).dp.roundToPx() + chrome > available)
        }
    }

    private var measuredWidth by mutableStateOf(700)
    private var windows by mutableStateOf(emptyList<ComposeWorkspaceWindow>())
    private val resizeCalls = mutableListOf<Pair<String, Int>>()

    private fun workspace(initial: List<ComposeWorkspaceWindow>) {
        windows = initial
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(measuredWidth.dp, 600.dp)) {
                    ComposeSplitWorkspace(
                        windows = windows,
                        panelServices = mockk(relaxed = true),
                        onToggleWindow = {},
                        onReorderWindows = {},
                        onResizeWindow = { id, width ->
                            resizeCalls += id to width
                            windows = windows.map { if (it.id == id) it.copy(preferredWidth = width) else it }
                        },
                        minPanelWidth = ComposeWorkspaceWindowBounds.MIN_WIDTH,
                        // The Fit action must use the actual measured row, not this window-size estimate.
                        viewport = ComposeWorkspaceViewport(920, 600),
                        autoRevealWorkspacePanels = false,
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun fit(id: String) {
        compose.onNodeWithContentDescription("Fit $id panel to workspace width").performClick()
        compose.waitForIdle()
    }

    private fun bounds(id: String) = compose.onNodeWithTag("workspace-panel-content-$id").getUnclippedBoundsInRoot()

    private fun assertFitted(
        id: String,
        trailingGap: Int,
    ) {
        val view = compose.onNodeWithTag("workspace-horizontal-list").getUnclippedBoundsInRoot()
        val panel = bounds(id)
        assertEquals(view.left.value + WORKSPACE_PANEL_GAP, panel.left.value, 1f)
        assertEquals(view.right.value - WORKSPACE_PANEL_RESIZER_WIDTH - trailingGap, panel.right.value, 1f)
    }

    private fun panel(
        id: String,
        width: Int = 300,
    ) = ComposeWorkspaceWindow(id, id, id, id, ComposeWorkspaceWindowBounds(0, 0, width, 200))
}
