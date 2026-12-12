package de.heckenmann.visualagent.ui.workspace.interaction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.interaction.*
import de.heckenmann.visualagent.ui.workspace.panels.*
import de.heckenmann.visualagent.ui.workspace.rail.*
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Reorders a real workspace with differently sized panes and checks what stays on screen. */
class WorkspaceReorderViewportTest {
    @get:Rule
    val compose = createComposeRule()

    private var panels by mutableStateOf(
        listOf(panel("a", 300), panel("b", 360), panel("c", 930), panel("d", 300), panel("e", 900)),
    )

    @Test
    fun `moving the first pane to the end does not jump to the end when hover is disabled`() {
        mount()
        val leadingInset = relativeLeft("a")
        compose.runOnIdle { panels = panels.drop(1) + panels.first() }
        compose.waitForIdle()
        assertEquals(leadingInset, relativeLeft("b"))
    }

    @Test
    fun `an external reorder keeps a partial pixel offset with hidden and uneven panes`() {
        panels = panels.toMutableList().apply { add(1, panel("hidden", 400).copy(visible = false)) }
        mount()
        val list = compose.onNodeWithTag("workspace-horizontal-list")
        list.performScrollToIndex(2)
        val scrollPx = with(compose.density) { 43.dp.toPx() }
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(scrollPx, 0f).let {} }
        compose.waitForIdle()
        val oldLeft = relativeLeft("b")

        // Move the wide pane behind b to the front. The viewport should stay at the
        // old offset inside the row, rather than following b to its new index.
        compose.runOnIdle { panels = listOf(panels[3]) + panels.filterNot { it.id == "c" } }
        compose.waitForIdle()
        val precedingWidth =
            with(compose.density) {
                300.dp.roundToPx() + WORKSPACE_PANEL_RESIZER_WIDTH.dp.roundToPx() + WORKSPACE_PANEL_GAP.dp.roundToPx()
            }
        val precedingWidthDp = with(compose.density) { precedingWidth.toDp() }
        assertEquals(oldLeft - precedingWidthDp, relativeLeft("c"))
    }

    @Test
    fun `dragging a pane header still reorders the row`() {
        mount()
        val viewport = compose.onNodeWithTag("workspace-viewport")
        val initialOrder = panels.map { it.id }
        val start = with(compose.density) { Offset(95.dp.toPx(), 34.dp.toPx()) }
        val distance = with(compose.density) { 410.dp.toPx() }
        viewport.performMouseInput {
            moveTo(start)
            press()
        }
        repeat(10) { step ->
            viewport.performMouseInput { moveTo(start + Offset(distance * (step + 1) / 10f, 0f)) }
            compose.waitForIdle()
        }
        viewport.performMouseInput { release() }
        compose.waitForIdle()
        assertNotEquals(initialOrder, panels.map { it.id })
        assertEquals(listOf("b", "a", "c", "d", "e"), panels.map { it.id })
    }

    private fun mount() {
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(700.dp, 600.dp)) {
                    ComposeSplitWorkspace(
                        windows = panels,
                        panelServices = mockk(relaxed = true),
                        onToggleWindow = {},
                        onReorderWindows = { panels = it },
                        onResizeWindow = { _, _ -> },
                        minPanelWidth = 280,
                        viewport = ComposeWorkspaceViewport(700, 600),
                        workspaceEdgeScrollingEnabled = false,
                    )
                }
            }
        }
    }

    private fun relativeLeft(id: String) =
        compose.onNodeWithTag("workspace-panel-content-$id").getUnclippedBoundsInRoot().left -
            compose.onNodeWithTag("workspace-viewport").getUnclippedBoundsInRoot().left

    private fun panel(
        id: String,
        width: Int,
    ) = ComposeWorkspaceWindow(id, id, id, id, ComposeWorkspaceWindowBounds(0, 0, width, 240))
}
