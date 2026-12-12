@file:Suppress("ktlint:standard:no-wildcard-imports", "FunctionName")

package de.heckenmann.visualagent.ui.workspace
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.down
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.agents.*
import de.heckenmann.visualagent.ui.application.*
import de.heckenmann.visualagent.ui.canvas.*
import de.heckenmann.visualagent.ui.components.*
import de.heckenmann.visualagent.ui.conversation.*
import de.heckenmann.visualagent.ui.files.*
import de.heckenmann.visualagent.ui.modal.*
import de.heckenmann.visualagent.ui.settings.*
import de.heckenmann.visualagent.ui.status.*
import de.heckenmann.visualagent.ui.theme.*
import de.heckenmann.visualagent.ui.todo.*
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.interaction.*
import de.heckenmann.visualagent.ui.workspace.panels.*
import de.heckenmann.visualagent.ui.workspace.rail.*
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ComposeRailDragTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `labeled rail restores button positions on cancel and reorders on drop`() = verifyRailDrag(showLabels = true)

    @Test
    fun `icon only rail restores button positions on cancel and reorders on drop`() = verifyRailDrag(showLabels = false)

    private fun verifyRailDrag(showLabels: Boolean) {
        val toggles = mutableListOf<String>()
        var consumePointerEvents by mutableStateOf(false)
        var windows by mutableStateOf(
            listOf(
                ComposeWorkspaceWindow(
                    id = "chat",
                    icon = "chat",
                    title = "Chat",
                    subtitle = "",
                    bounds = ComposeWorkspaceWindowBounds(0, 0, 300, 200),
                    visible = true,
                ),
                ComposeWorkspaceWindow(
                    id = "todos",
                    icon = "todos",
                    title = "Todos",
                    subtitle = "",
                    bounds = ComposeWorkspaceWindowBounds(0, 0, 300, 200),
                    visible = false,
                ),
            ),
        )

        composeTestRule.setContent {
            MaterialTheme {
                Box(
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (consumePointerEvents) event.changes.forEach { it.consume() }
                            }
                        }
                    },
                ) {
                    ComposeRail(
                        windows = windows,
                        onToggleWindow = { toggles.add(it) },
                        onReorderWindows = { reordered -> windows = reordered },
                        showPanelLabels = showLabels,
                        onPanelWidthChanged = { _, _ -> },
                        onCloseApplication = {},
                        modalRequester = ComposeModalRequester { },
                    )
                }
            }
        }

        val handle = composeTestRule.onNodeWithContentDescription("Drag Chat", useUnmergedTree = true)
        handle.assertWidthIsEqualTo(24.dp).assertHeightIsEqualTo(36.dp)
        val chatButton = composeTestRule.onNodeWithContentDescription("Toggle Chat")
        val todosButton = composeTestRule.onNodeWithContentDescription("Toggle Todos")
        val chatTop = chatButton.getUnclippedBoundsInRoot().top
        val todosTop = todosButton.getUnclippedBoundsInRoot().top
        handle.performTouchInput {
            down(Offset(2f, center.y))
            moveBy(Offset(x = 0f, y = 50f))
            moveBy(Offset(x = 0f, y = 50f))
        }
        assertTrue(chatButton.getUnclippedBoundsInRoot().top > chatTop, "The drag preview must move Chat")
        // Desktop test input cannot inject a cancel event. Consuming a move interrupts the detector.
        composeTestRule.runOnIdle { consumePointerEvents = true }
        handle.performTouchInput {
            moveBy(Offset(x = 0f, y = 1f))
            up()
        }
        composeTestRule.runOnIdle { consumePointerEvents = false }
        assertEquals(listOf("chat", "todos"), windows.map { it.id })
        assertEquals(chatTop, chatButton.getUnclippedBoundsInRoot().top, "Chat must return to its original position")
        assertEquals(todosTop, todosButton.getUnclippedBoundsInRoot().top, "Todos must return to its original position")
        assertTrue(toggles.isEmpty())

        handle.performTouchInput {
            down(Offset(2f, center.y))
            moveBy(Offset(x = 0f, y = 50f))
            moveBy(Offset(x = 0f, y = 50f))
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(
            listOf("todos", "chat"),
            windows.map { it.id },
            "Dragging chat below todos should move chat to the end of the list",
        )
        assertEquals(listOf(false, true), windows.map { it.visible })
        assertTrue(toggles.isEmpty())
        chatButton.performClick()
        assertEquals(listOf("chat"), toggles)
    }
}
