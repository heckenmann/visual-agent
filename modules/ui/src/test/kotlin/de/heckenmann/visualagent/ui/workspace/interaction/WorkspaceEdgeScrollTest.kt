package de.heckenmann.visualagent.ui.workspace.interaction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.LifecycleState
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.interaction.*
import de.heckenmann.visualagent.ui.workspace.panels.*
import de.heckenmann.visualagent.ui.workspace.rail.*
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Exercises physical pointer movement and explicit layout actions in the Compose workspace. */
class WorkspaceEdgeScrollTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `hysteresis is directional symmetric and keeps zones disjoint in a compact workspace`() {
        assertEquals(WorkspaceEdge.LEFT, workspaceHoverEdge(54f, 600f, 56f, 8f, null))
        assertEquals(WorkspaceEdge.RIGHT, workspaceHoverEdge(546f, 600f, 56f, 8f, null))
        assertNull(workspaceHoverEdge(60f, 600f, 56f, 8f, null))
        assertEquals(WorkspaceEdge.LEFT, workspaceHoverEdge(60f, 600f, 56f, 8f, WorkspaceEdge.LEFT))
        assertEquals(WorkspaceEdge.RIGHT, workspaceHoverEdge(540f, 600f, 56f, 8f, WorkspaceEdge.RIGHT))
        assertNull(workspaceHoverEdge(65f, 600f, 56f, 8f, WorkspaceEdge.LEFT))
        assertNull(workspaceHoverEdge(37f, 74f, 56f, 8f, WorkspaceEdge.RIGHT))
        assertNull(workspaceHoverEdge(-1f, 600f, 56f, 8f, WorkspaceEdge.LEFT))
    }

    @Test
    fun `speed rises toward the edge and is capped`() {
        assertEquals(48f, workspaceEdgeSpeed(56f, 56f))
        assertTrue(workspaceEdgeSpeed(24f, 56f) > workspaceEdgeSpeed(48f, 56f))
        assertEquals(420f, workspaceEdgeSpeed(0f, 56f))
        assertEquals(420f, workspaceEdgeSpeed(-10f, 56f))
    }

    @Test
    fun `hover reverses direction and stops when the pointer leaves the zone`() {
        row()
        compose.mainClock.autoAdvance = false
        rightEdge()
        advance()
        val right = offset()
        assertTrue(right > 0)

        viewport().performMouseInput { moveTo(Offset(left + 1f, center.y)) }
        advance()
        assertTrue(offset() < right)

        viewport().performMouseInput { moveTo(center) }
        advance()
        val stopped = offset()
        advance()
        assertEquals(stopped, offset())
    }

    @Test
    fun `pressed mouse focus loss shutdown and opt-out stop scrolling`() {
        row()
        compose.mainClock.autoAdvance = false
        rightEdge()
        advance()
        assertTrue(offset() > 0)

        viewport().performMouseInput { press() }
        advance()
        val pressed = offset()
        advance()
        assertEquals(pressed, offset())
        viewport().performMouseInput { release() }
        rightEdge()
        advance()
        assertTrue(offset() > pressed)

        compose.runOnIdle { focused = false }
        advance()
        val unfocused = offset()
        advance()
        assertEquals(unfocused, offset())
        compose.runOnIdle { focused = true }
        advance()
        viewport().performMouseInput { moveTo(center) }
        rightEdge()
        advance()
        assertTrue(offset() > unfocused)

        compose.runOnIdle { enabled = false }
        advance()
        compose.onNodeWithTag("workspace-edge-right").assertDoesNotExist()
        val disabled = offset()
        rightEdge()
        advance()
        assertEquals(disabled, offset())

        compose.runOnIdle {
            enabled = true
            lifecycle.beginShutdown()
        }
        rightEdge()
        advance()
        assertEquals(disabled, offset())
    }

    @Test
    fun `indicators have no click action and an edge cannot scroll beyond a boundary`() {
        row(items = 3, density = 1.5f)
        compose.onNodeWithTag("workspace-edge-left").assertHasNoClickAction()
        compose.onNodeWithTag("workspace-edge-right").assertHasNoClickAction()
        compose.mainClock.autoAdvance = false
        viewport().performMouseInput { moveTo(Offset(left + 1f, center.y)) }
        advance()
        assertEquals(0, offset())
        rightEdge()
        advance(4000)
        val end = offset()
        assertTrue(end > 0)
        compose.runOnIdle { assertTrue(!state.canScrollForward) }
        advance()
        assertEquals(end, offset())
    }

    @Test
    fun `hover does not move a row that already fits`() {
        row(items = 1)
        compose.mainClock.autoAdvance = false
        rightEdge()
        advance()
        assertEquals(0, offset())
    }

    @Test
    fun `an explicitly fitted panel keeps its position while the pointer stays at an edge`() {
        workspace(listOf("a", "b", "c", "d", "e").map(::panel))
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("Fit b panel to workspace width").performClick()
        rightEdge()
        advance(600)
        val panel = compose.onNodeWithTag("workspace-panel-content-b")
        val initialBounds = panel.getUnclippedBoundsInRoot()
        val view = viewport().getUnclippedBoundsInRoot()
        assertEquals(view.left + 16.dp, initialBounds.left)
        assertTrue(initialBounds.right < view.right)
        advance(800)
        assertEquals(initialBounds, panel.getUnclippedBoundsInRoot())

        // Leave through the top without moving inward across the right edge, then return to the same edge.
        viewport().performMouseInput { moveTo(Offset(right - 1f, -8f)) }
        advance()
        rightEdge()
        advance()
        assertTrue(panel.getUnclippedBoundsInRoot().left < initialBounds.left)
    }

    @Test
    fun `a newly opened panel stays visible when the pointer was hovering at the opposite edge`() {
        val target = panel("target").copy(visible = false)
        workspace(listOf(target) + listOf("a", "b", "c", "d", "e").map(::panel))
        compose.mainClock.autoAdvance = false
        rightEdge()
        advance(1900)
        compose.onNodeWithTag("workspace-panel-content-a").assertDoesNotExist()
        compose.runOnIdle { workspacePanels = listOf(target.copy(visible = true)) + workspacePanels.drop(1) }
        advance(600)
        val card = compose.onNodeWithTag("workspace-panel-content-target")
        val initialBounds = card.getUnclippedBoundsInRoot()
        assertTrue(initialBounds.right < viewport().getUnclippedBoundsInRoot().right)
        advance(800)
        assertEquals(initialBounds, card.getUnclippedBoundsInRoot())
    }

    @Test
    fun `reordering suspends a stationary edge and reentry resumes at the slow rate`() {
        workspace(listOf("a", "b", "c", "d", "e").map(::panel))
        compose.mainClock.autoAdvance = false
        val inset = with(compose.density) { 52.dp.toPx() }

        fun slowEdge() = viewport().performMouseInput { moveTo(Offset(right - inset, center.y)) }
        val card = compose.onNodeWithTag("workspace-panel-content-b")
        val initial = card.getUnclippedBoundsInRoot().left
        slowEdge()
        advance(300)
        assertTrue(card.getUnclippedBoundsInRoot().left < initial)

        // A reorder from the rail changes layout without moving the mouse over the workspace.
        compose.runOnIdle { workspacePanels = workspacePanels.take(2) + workspacePanels.drop(2).reversed() }
        advance(400)
        val settled = card.getUnclippedBoundsInRoot().left
        advance(400)
        assertEquals(settled, card.getUnclippedBoundsInRoot().left)

        viewport().performMouseInput { moveTo(center) }
        slowEdge()
        var previous = settled
        repeat(24) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            val current = card.getUnclippedBoundsInRoot().left
            assertTrue(previous - current in 0.dp..3.dp, "Unexpected per-frame movement: ${previous - current}")
            previous = current
        }
        assertTrue(settled - previous in 10.dp..26.dp)
    }

    private var workspacePanels by mutableStateOf(emptyList<ComposeWorkspaceWindow>())

    private fun workspace(initial: List<ComposeWorkspaceWindow>) {
        workspacePanels = initial
        compose.setContent {
            CompositionLocalProvider(LocalWindowInfo provides windowInfo) {
                MaterialTheme {
                    Box(Modifier.padding(top = 20.dp).size(700.dp, 600.dp)) {
                        ComposeSplitWorkspace(
                            windows = workspacePanels,
                            panelServices = mockk(relaxed = true),
                            onToggleWindow = {},
                            onReorderWindows = {},
                            onResizeWindow = { id, width ->
                                workspacePanels = workspacePanels.map { if (it.id == id) it.copy(preferredWidth = width) else it }
                            },
                            minPanelWidth = 280,
                            viewport = ComposeWorkspaceViewport(700, 600),
                        )
                    }
                }
            }
        }
    }

    private val state = LazyListState()
    private var focused by mutableStateOf(true)
    private var enabled by mutableStateOf(true)
    private val lifecycle = LifecycleState()
    private val windowInfo =
        object : WindowInfo {
            override val isWindowFocused: Boolean
                get() = focused
        }

    private fun row(
        items: Int = 6,
        density: Float = 1f,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalWindowInfo provides windowInfo, LocalDensity provides Density(density)) {
                MaterialTheme {
                    Box(Modifier.size(480.dp, 130.dp)) {
                        LazyRow(
                            state = state,
                            modifier =
                                Modifier
                                    .size(480.dp, 130.dp)
                                    .testTag("workspace-viewport")
                                    .then(
                                        workspaceEdgeScrollModifier(state, enabled, emptyList(), interactionBlocked = false) {
                                            lifecycle.closing
                                        },
                                    ),
                        ) {
                            items(items) { Box(Modifier.size(240.dp, 120.dp)) }
                        }
                        if (enabled) WorkspaceEdgeIndicators(state)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun advance(milliseconds: Long = 300) {
        compose.mainClock.advanceTimeBy(milliseconds)
        compose.waitForIdle()
    }

    private fun viewport() = compose.onNodeWithTag("workspace-viewport")

    private fun rightEdge() {
        viewport().performMouseInput { moveTo(Offset(right - 1f, center.y)) }
    }

    private fun offset(): Int = compose.runOnIdle { state.firstVisibleItemIndex * 1_000_000 + state.firstVisibleItemScrollOffset }

    private fun panel(id: String) = ComposeWorkspaceWindow(id, id, id, id, ComposeWorkspaceWindowBounds(0, 0, 300, 240))
}
