@file:Suppress("ktlint:standard:no-wildcard-imports", "FunctionName")

package de.heckenmann.visualagent.ui.workspace
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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

class ComposeRailTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `rail renders panel toggle buttons`() {
        val windows =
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
            )

        composeTestRule.setContent {
            MaterialTheme {
                ComposeRail(
                    windows = windows,
                    onToggleWindow = {},
                    onReorderWindows = {},
                    onPanelWidthChanged = { _, _ -> },
                    onCloseApplication = {},
                    modalRequester = ComposeModalRequester { },
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Toggle Chat").assertExists()
        composeTestRule.onNodeWithContentDescription("Toggle Todos").assertExists()
        composeTestRule.onNodeWithText("Hide panel labels").assertExists()
        composeTestRule.onNodeWithContentDescription("Close application").assertExists()
        composeTestRule.onNodeWithText("Close application").assertExists()
    }

    @Test
    fun `clicking a sortable rail item toggles its panel`() {
        val windows = listOf(testWindow("chat", "Chat"))
        var toggledPanelId: String? = null

        composeTestRule.setContent {
            MaterialTheme {
                ComposeRail(
                    windows = windows,
                    onToggleWindow = { toggledPanelId = it },
                    onReorderWindows = {},
                    onPanelWidthChanged = { _, _ -> },
                    onCloseApplication = {},
                    modalRequester = ComposeModalRequester { },
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Toggle Chat").performClick()

        assertEquals("chat", toggledPanelId)
    }

    @Test
    fun `short rail scrolls to the last panel while global actions remain visible`() {
        val windows = List(12) { index -> testWindow("panel-$index", "Panel $index") }
        var selected: String? = null
        composeTestRule.setContent {
            MaterialTheme {
                Box(Modifier.size(300.dp, 260.dp)) {
                    ComposeRail(
                        windows = windows,
                        onToggleWindow = { selected = it },
                        onReorderWindows = {},
                        onPanelWidthChanged = { _, _ -> },
                        onCloseApplication = {},
                        modalRequester = ComposeModalRequester {},
                    )
                }
            }
        }

        composeTestRule.onNodeWithContentDescription("Panel navigation scrollbar").assertIsDisplayed()
        composeTestRule
            .onNodeWithContentDescription("Toggle Panel 11")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.onNodeWithContentDescription("Close application").assertIsDisplayed()
        assertEquals("panel-11", selected)
    }

    @Test
    fun `settled drag reordering does not create visual offsets`() {
        assertEquals(
            emptyMap(),
            railReorderOffsets(
                previousWindowIds = listOf("chat", "todos"),
                windowIds = listOf("todos", "chat"),
                settledWindowIds = listOf("todos", "chat"),
                itemStridePx = 46,
            ),
            "A drag-and-drop reorder must not trigger an additional rail position animation after settling",
        )
    }

    @Test
    fun `rail reorder offsets use the display-density adjusted stride`() {
        assertEquals(
            mapOf("todos" to 92, "chat" to -92),
            railReorderOffsets(
                previousWindowIds = listOf("chat", "todos"),
                windowIds = listOf("todos", "chat"),
                settledWindowIds = null,
                itemStridePx = 92,
            ),
        )
    }

    @Test
    fun `rail toggle button immediately switches between compact and labelled modes`() {
        val windows = listOf(testWindow("chat", "Chat"), testWindow("files", "A very long panel name"))

        composeTestRule.setContent {
            var showLabels by remember { mutableStateOf(false) }
            MaterialTheme {
                ComposeRail(
                    windows = windows,
                    showPanelLabels = showLabels,
                    onTogglePanelLabels = { showLabels = !showLabels },
                    onToggleWindow = {},
                    onReorderWindows = {},
                    onPanelWidthChanged = { _, _ -> },
                    onCloseApplication = {},
                    modalRequester = ComposeModalRequester { },
                )
            }
        }

        composeTestRule.onNodeWithText("Chat").assertDoesNotExist()
        val panelIcons = composeTestRule.onAllNodesWithTag("workspace-rail-panel-icon", useUnmergedTree = true)
        panelIcons[0].assertWidthIsEqualTo(18.dp)
        panelIcons[1].assertWidthIsEqualTo(18.dp)
        composeTestRule.onNodeWithText("Show panel labels").assertDoesNotExist()
        composeTestRule.onNodeWithText("Close application").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Show panel labels").performClick()
        composeTestRule.onNodeWithText("Chat").assertExists()
        composeTestRule.onNodeWithText("A very long panel name").assertExists()
        composeTestRule.onNodeWithContentDescription("Hide panel labels").assertExists()
        composeTestRule
            .onNodeWithContentDescription("Hide panel labels")
            .assertTextContains("Hide panel labels")
        composeTestRule
            .onNodeWithContentDescription("Close application")
            .assertTextContains("Close application")
    }

    @Test
    fun `rail items settle at their reordered positions`() {
        var windows by mutableStateOf(listOf(testWindow("chat", "Chat"), testWindow("todos", "Todos")))
        composeTestRule.setContent {
            MaterialTheme {
                ComposeRail(
                    windows = windows,
                    onToggleWindow = {},
                    onReorderWindows = { windows = it },
                    onPanelWidthChanged = { _, _ -> },
                    onCloseApplication = {},
                    modalRequester = ComposeModalRequester { },
                )
            }
        }
        composeTestRule.waitForIdle()
        val initialTop = composeTestRule.onNodeWithContentDescription("Toggle Chat").getUnclippedBoundsInRoot().top

        composeTestRule.runOnIdle { windows = windows.reversed() }
        composeTestRule.waitForIdle()
        val finalTop = composeTestRule.onNodeWithContentDescription("Toggle Chat").getUnclippedBoundsInRoot().top

        assertTrue(
            finalTop > initialTop,
            "Expected the reordered rail item below $initialTop, but was $finalTop",
        )
    }

    @Test
    fun `rail item keeps its reordered position when visibility changes`() {
        var windows by mutableStateOf(listOf(testWindow("chat", "Chat"), testWindow("todos", "Todos")))
        composeTestRule.setContent {
            MaterialTheme {
                ComposeRail(
                    windows = windows,
                    onToggleWindow = {},
                    onReorderWindows = { windows = it },
                    onPanelWidthChanged = { _, _ -> },
                    onCloseApplication = {},
                    modalRequester = ComposeModalRequester { },
                )
            }
        }
        composeTestRule.waitForIdle()
        val initialTop = composeTestRule.onNodeWithContentDescription("Toggle Chat").getUnclippedBoundsInRoot().top

        composeTestRule.runOnIdle { windows = windows.reversed() }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle {
            windows = windows.map { window -> if (window.id == "chat") window.copy(visible = false) else window }
        }
        composeTestRule.waitForIdle()
        val settledTop = composeTestRule.onNodeWithContentDescription("Toggle Chat").getUnclippedBoundsInRoot().top

        assertEquals(initialTop + 46.dp, settledTop)
    }

    private fun testWindow(
        id: String,
        title: String,
    ) = ComposeWorkspaceWindow(
        id = id,
        icon = id,
        title = title,
        subtitle = title,
        bounds = ComposeWorkspaceWindowBounds(0, 0, 300, 200),
    )
}
