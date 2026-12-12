package de.heckenmann.visualagent.ui.workspace.panels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.hasTestTag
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
import kotlin.math.max
import kotlin.math.min
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Samples clipped pane bounds during opening and drag animations, not just after settling. */
class WorkspacePanelOpeningOverlapTest {
    @get:Rule
    val compose = createComposeRule()

    private val services = mockk<ComposePanelServices>(relaxed = true)
    private var panels by mutableStateOf(listOf(panel("a"), panel("b", visible = false), panel("c")))

    @Test
    fun `opening a middle pane keeps it clear of the pane on its right`() {
        mount(width = 1000, reveal = false)
        showMiddle(true)
        val samples = List(48) { frame("b", "c") }
        assertSeparated(samples)
    }

    @Test
    fun `opening and revealing a middle pane keeps its visible area separate`() {
        mount(width = 700, reveal = true)
        showMiddle(true)
        val samples = List(48) { frame("b", "c") }
        assertSeparated(samples)
    }

    @Test
    fun `reversing a close keeps the middle pane separate throughout the transition`() {
        mount(width = 1000, reveal = false)
        showMiddle(true)
        repeat(30) { compose.mainClock.advanceTimeByFrame() }
        showMiddle(false)
        val closing = List(7) { frame("b", "c") }
        showMiddle(true)
        val reopening = List(28) { frame("b", "c") }
        assertSeparated(closing)
        assertSeparated(reopening)
        assertEquals(3, bounds().size)
    }

    @Test
    fun `rail reorder still animates after opening settles`() {
        mount(width = 1000, reveal = false)
        showMiddle(true)
        repeat(30) { compose.mainClock.advanceTimeByFrame() }
        val initial = bounds().getValue("a").left
        compose.runOnIdle { panels = listOf(panels[1], panels[0], panels[2]) }
        val positions =
            List(48) {
                compose.mainClock.advanceTimeByFrame()
                bounds().getValue("a").left
            }
        val settled = positions.last()
        assertTrue(settled > initial, "The pane must move right after reordering")
        assertTrue(
            positions.any { it > initial + 1f && it < settled - 1f },
            "Reordering must keep an intermediate placement frame: $positions",
        )
    }

    @Test
    fun `releasing a pane dragged during opening leaves the panes separate`() {
        mount(width = 1000, reveal = false)
        val viewport = compose.onNodeWithTag("workspace-viewport")
        val start = with(compose.density) { Offset(95.dp.toPx(), 34.dp.toPx()) }
        viewport.performMouseInput {
            moveTo(start)
            press()
        }
        val delta = with(compose.density) { 490.dp.toPx() }
        viewport.performMouseInput { moveTo(start + Offset(delta / 7f, 0f)) }
        compose.mainClock.advanceTimeByFrame()
        showMiddle(true)
        repeat(6) { step ->
            viewport.performMouseInput { moveTo(start + Offset(delta * (step + 2) / 7f, 0f)) }
            compose.mainClock.advanceTimeByFrame()
        }
        viewport.performMouseInput { release() }
        repeat(55) { compose.mainClock.advanceTimeByFrame() }
        assertTrue(panels.first().id != "a", "The drag must actually reorder the panes")
        assertTrue(panels.all { it.visible })
        val settled = bounds().values.sortedBy { it.left }
        assertEquals(3, settled.size)
        assertTrue(settled.zipWithNext().all { (left, right) -> left.right - right.left <= 1f }, "Final pane overlap: $settled")
    }

    private fun mount(
        width: Int,
        reveal: Boolean,
    ) {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(width.dp, 460.dp)) {
                    ComposeSplitWorkspace(
                        windows = panels,
                        panelServices = services,
                        onToggleWindow = {},
                        onReorderWindows = { panels = it },
                        onResizeWindow = { _, _ -> },
                        minPanelWidth = 280,
                        viewport = ComposeWorkspaceViewport(width, 460),
                        autoRevealWorkspacePanels = reveal,
                        workspaceEdgeScrollingEnabled = false,
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    private fun showMiddle(visible: Boolean) {
        compose.runOnIdle { panels = panels.map { if (it.id == "b") it.copy(visible = visible) else it } }
    }

    private fun bounds(): Map<String, Rect> =
        listOf("a", "b", "c")
            .mapNotNull { id ->
                compose
                    .onAllNodes(hasTestTag("workspace-panel-content-$id"))
                    .fetchSemanticsNodes()
                    .singleOrNull()
                    ?.boundsInRoot
                    ?.takeIf { it.width > 0f && it.height > 0f }
                    ?.let { id to it }
            }.toMap()

    private fun frame(
        first: String,
        second: String,
    ): Float? {
        compose.mainClock.advanceTimeByFrame()
        val bounds = bounds()
        val a = bounds[first] ?: return null
        val b = bounds[second] ?: return null
        return min(a.right, b.right) - max(a.left, b.left)
    }

    private fun assertSeparated(samples: List<Float?>) {
        val measured = samples.filterNotNull()
        assertTrue(measured.isNotEmpty(), "Panes never simultaneously appeared")
        assertTrue(measured.last() <= 1f, "Opening did not settle: $samples")
        assertTrue(measured.all { it <= 1f }, "Visible pane overlap in pixels: $samples")
    }

    private fun panel(
        id: String,
        visible: Boolean = true,
    ) = ComposeWorkspaceWindow(id, id, id, id, ComposeWorkspaceWindowBounds(0, 0, 300, 240), visible = visible)
}
