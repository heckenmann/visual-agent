package de.heckenmann.visualagent.ui.workspace.panels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.interaction.*
import de.heckenmann.visualagent.ui.workspace.panels.*
import de.heckenmann.visualagent.ui.workspace.rail.*
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Exercises panel visibility changes in the real horizontal workspace. */
class ComposeWorkspacePanelRevealTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `opening an offscreen last panel reveals its full custom width`() {
        val existing = listOf(panel("a"), panel("b"), panel("c"))
        val target = panel("target", width = 410, visible = false)
        workspace(existing + target)
        assertFullyVisible("a")

        update(existing + target.copy(visible = true))

        assertFullyVisible("target")
        val end = bounds("target").right.value
        assertTrue(end >= viewport().right.value - 1f)
    }

    @Test
    fun `a partly clipped panel moves the row only to its right edge`() {
        val existing = listOf(panel("a"), panel("b"))
        val target = panel("target", visible = false)
        workspace(existing + target)
        val beforeEnd = bounds("b").right.value
        val targetEndWithoutScroll = beforeEnd + WORKSPACE_PANEL_RESIZER_WIDTH + WORKSPACE_PANEL_GAP + 300f

        update(existing + target.copy(visible = true))

        assertFullyVisible("target")
        val expectedMovement = targetEndWithoutScroll - viewport().right.value
        assertEquals(expectedMovement, beforeEnd - bounds("b").right.value, 1f)
    }

    @Test
    fun `opening the first panel reveals it from a scrolled workspace`() {
        val first = panel("first", visible = false)
        val middle = listOf(panel("b"), panel("c"), panel("d"))
        val last = panel("last", visible = false)
        workspace(listOf(first) + middle + last)
        update(listOf(first) + middle + last.copy(visible = true))
        assertFullyVisible("last")

        update(listOf(first.copy(visible = true)) + middle + last.copy(visible = true))

        assertFullyVisible("first")
        assertEquals(viewport().left.value, bounds("first").left.value, 1f)
    }

    @Test
    fun `opening an already fitting panel and closing or reordering panels preserves the leading viewport`() {
        val first = panel("a")
        val second = panel("b", visible = false)
        val third = panel("c", visible = false)
        workspace(listOf(first, second, third))
        val firstStart = bounds("a").left.value

        update(listOf(first, second.copy(visible = true), third))
        assertFullyVisible("b")
        assertEquals(firstStart, bounds("a").left.value, 1f)

        update(listOf(first, third, second.copy(visible = true)))
        assertEquals(firstStart, bounds("a").left.value, 1f)
        update(listOf(first, third, second))
        assertEquals(firstStart, bounds("a").left.value, 1f)
    }

    @Test
    fun `an oversized panel aligns its leading edge without repeatedly scrolling`() {
        val existing = listOf(panel("a"), panel("b"), panel("c"))
        val target = panel("target", width = 820, visible = false)
        workspace(existing + target)

        update(existing + target.copy(visible = true))

        assertEquals(viewport().left.value, bounds("target").left.value, 1f)
        assertTrue(bounds("target").right > viewport().right)
    }

    @Test
    fun `reveal geometry uses the minimum correction and anchors oversized items`() {
        assertEquals(0, workspacePanelRevealDelta(100, 200, 0, 500))
        assertEquals(-10, workspacePanelRevealDelta(-10, 300, 0, 500))
        assertEquals(20, workspacePanelRevealDelta(220, 300, 0, 500))
        assertEquals(30, workspacePanelRevealDelta(30, 600, 0, 500))
    }

    @Test
    fun `closing a different panel while opening does not lose the reveal`() {
        val existing = listOf(panel("a"), panel("b"))
        val target = panel("target", visible = false)
        val trailing = panel("trailing")
        workspace(existing + target + trailing)
        try {
            compose.mainClock.autoAdvance = false
            compose.runOnIdle { windows = existing + target.copy(visible = true) + trailing }
            compose.mainClock.advanceTimeBy(48)
            compose.runOnIdle { windows = existing + target.copy(visible = true) + trailing.copy(visible = false) }
            compose.mainClock.advanceTimeBy(400)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        assertFullyVisible("target")
    }

    @Test
    fun `reveal waits for a preceding panel to finish closing`() {
        val first = panel("first")
        val second = panel("second")
        val target = panel("target", width = 680, visible = false)
        val trailing = panel("trailing")
        workspace(listOf(first, second, target, trailing))
        try {
            compose.mainClock.autoAdvance = false
            compose.runOnIdle { windows = listOf(first, second, target.copy(visible = true), trailing) }
            compose.mainClock.advanceTimeBy(160)
            compose.runOnIdle { windows = listOf(first, second.copy(visible = false), target.copy(visible = true), trailing) }
            compose.mainClock.advanceTimeBy(400)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()

        assertFullyVisible("target")
        assertEquals(viewport().right.value, bounds("target").right.value, 1f)
    }

    @Test
    fun `disabled reveal preserves the viewport and enabling it affects future panel openings only`() {
        val existing = listOf(panel("a"), panel("b"), panel("c"))
        val target = panel("target", visible = false)
        val opened = existing + target.copy(visible = true)
        autoReveal = false
        workspace(existing + target)
        val start = bounds("a").left.value

        update(opened)
        assertEquals(start, bounds("a").left.value, 1f)

        compose.runOnIdle { autoReveal = true }
        compose.waitForIdle()
        assertEquals(start, bounds("a").left.value, 1f)

        update(existing + target)
        update(opened)
        assertFullyVisible("target")
    }

    private var autoReveal by mutableStateOf(true)
    private var windows by mutableStateOf(emptyList<ComposeWorkspaceWindow>())

    private fun workspace(initial: List<ComposeWorkspaceWindow>) {
        windows = initial
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(700.dp, 600.dp)) {
                    ComposeSplitWorkspace(
                        windows = windows,
                        panelServices = mockk(relaxed = true),
                        onToggleWindow = {},
                        onReorderWindows = {},
                        onResizeWindow = { _, _ -> },
                        minPanelWidth = ComposeWorkspaceWindowBounds.MIN_WIDTH,
                        viewport = ComposeWorkspaceViewport(700, 600),
                        autoRevealWorkspacePanels = autoReveal,
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun update(next: List<ComposeWorkspaceWindow>) {
        compose.runOnIdle { windows = next }
        compose.waitForIdle()
    }

    private fun viewport() = compose.onNodeWithTag("workspace-viewport").getUnclippedBoundsInRoot()

    private fun bounds(id: String) = compose.onNodeWithTag("workspace-panel-content-$id").getUnclippedBoundsInRoot()

    private fun assertFullyVisible(id: String) {
        val view = viewport()
        val panel = bounds(id)
        assertTrue("Panel starts outside the viewport: $panel in $view", panel.left >= view.left - 1.dp)
        assertTrue("Panel ends outside the viewport: $panel in $view", panel.right <= view.right + 1.dp)
    }

    private fun panel(
        id: String,
        width: Int = 300,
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
