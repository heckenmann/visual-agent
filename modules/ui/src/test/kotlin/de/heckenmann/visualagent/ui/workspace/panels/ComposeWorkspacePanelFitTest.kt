package de.heckenmann.visualagent.ui.workspace.panels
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
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.interaction.*
import de.heckenmann.visualagent.ui.workspace.panels.*
import de.heckenmann.visualagent.ui.workspace.rail.*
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
        compose.onNodeWithTag("workspace-horizontal-list").performSemanticsAction(SemanticsActions.ScrollBy) { it(280f, 0f).let {} }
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

    @Test
    fun `a new panel opened after scrolling away from an unfinished fit is revealed`() {
        val hidden = panel("new").copy(visible = false)
        val initial = listOf(hidden, panel("a"), panel("b"), panel("c"), panel("d"), panel("e"))
        workspace(initial, autoReveal = true)
        try {
            compose.mainClock.autoAdvance = false
            compose.onNodeWithContentDescription("Fit b panel to workspace width").performClick()
            compose.mainClock.advanceTimeBy(48)
            compose.onNodeWithTag("workspace-horizontal-list").performScrollToIndex(5)
            compose.mainClock.advanceTimeBy(400)
            compose.onNodeWithTag("workspace-panel-content-b").assertDoesNotExist()
            compose.runOnIdle { windows = listOf(hidden.copy(visible = true)) + windows.drop(1) }
            compose.mainClock.advanceTimeBy(400)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertRevealed("new")
    }

    @Test
    fun `opening another panel during fit scrolls to the newly opened panel instead`() {
        val incoming = panel("new").copy(visible = false)
        workspace(listOf(panel("a"), panel("b"), panel("c"), incoming), autoReveal = true)
        try {
            compose.mainClock.autoAdvance = false
            compose.onNodeWithContentDescription("Fit b panel to workspace width").performClick()
            compose.mainClock.advanceTimeBy(48)
            compose.runOnIdle { windows = windows.dropLast(1) + incoming.copy(visible = true) }
            compose.mainClock.advanceTimeBy(400)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertRevealed("new")
        compose.runOnIdle { assertEquals(listOf("b" to 656), resizeCalls) }
    }

    @Test
    fun `a fit scrolled out of view does not snap back when another panel closes`() {
        val initial = listOf("a", "b", "c", "d", "e", "f", "g").map { panel(it) }
        workspace(initial)
        try {
            compose.mainClock.autoAdvance = false
            compose.onNodeWithContentDescription("Fit b panel to workspace width").performClick()
            compose.mainClock.advanceTimeBy(48)
            compose.onNodeWithTag("workspace-horizontal-list").performScrollToIndex(6)
            compose.mainClock.advanceTimeBy(400)
            compose.onNodeWithTag("workspace-panel-content-b").assertDoesNotExist()
            compose.runOnIdle { windows = windows.map { if (it.id == "f") it.copy(visible = false) else it } }
            compose.mainClock.advanceTimeBy(400)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithTag("workspace-panel-content-b").assertDoesNotExist()
        assertRevealed("g")
    }

    private fun assertRevealed(id: String) {
        compose.waitForIdle()
        val view = compose.onNodeWithTag("workspace-horizontal-list").getUnclippedBoundsInRoot()
        val panel = bounds(id)
        assertTrue(panel.left >= view.left - 1.dp, "Panel starts outside viewport: $panel in $view")
        assertTrue(panel.right <= view.right + 1.dp, "Panel ends outside viewport: $panel in $view")
    }

    private var measuredWidth by mutableStateOf(700)
    private var windows by mutableStateOf(emptyList<ComposeWorkspaceWindow>())
    private val resizeCalls = mutableListOf<Pair<String, Int>>()

    private fun workspace(
        initial: List<ComposeWorkspaceWindow>,
        autoReveal: Boolean = false,
    ) {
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
                        autoRevealWorkspacePanels = autoReveal,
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
