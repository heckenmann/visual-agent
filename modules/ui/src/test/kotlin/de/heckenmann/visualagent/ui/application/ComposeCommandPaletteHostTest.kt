@file:Suppress("ktlint:standard:no-wildcard-imports", "FunctionName")

package de.heckenmann.visualagent.ui.application

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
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
import de.heckenmann.visualagent.ui.todo.*
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.rail.*
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

class ComposeCommandPaletteHostTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `command palette renders commands and filters by query`() {
        var invoked = false
        val commands =
            listOf(
                ComposeCommand("chat", "Open Chat", "Show chat panel") { invoked = true },
                ComposeCommand("settings", "Open Settings", "Show settings panel") {},
            )

        composeTestRule.setContent {
            MaterialTheme {
                ComposeCommandPaletteHost(visible = true, commands = commands, onDismiss = {})
            }
        }

        composeTestRule.onNodeWithText("Command Palette").assertExists()
        composeTestRule.onNodeWithText("Open Chat").assertExists()
        composeTestRule.onNodeWithText("Search commands").performTextInput("sett")
        composeTestRule.onNodeWithText("Open Settings").assertExists()
        composeTestRule.onNodeWithText("Open Chat").assertDoesNotExist()
    }

    @Test
    fun `command palette shows no matching message for unknown query`() {
        val commands = listOf(ComposeCommand("chat", "Open Chat", "Show chat panel") {})

        composeTestRule.setContent {
            MaterialTheme {
                ComposeCommandPaletteHost(visible = true, commands = commands, onDismiss = {})
            }
        }

        composeTestRule.onNodeWithText("Search commands").performTextInput("xyz")
        composeTestRule.onNodeWithText("No matching commands").assertExists()
    }

    @Test
    fun `close button dismisses command palette`() {
        var dismissed = false
        composeTestRule.setContent {
            MaterialTheme {
                ComposeCommandPaletteHost(visible = true, commands = emptyList(), onDismiss = { dismissed = true })
            }
        }

        composeTestRule.onNodeWithContentDescription("Close command palette").performClick()

        kotlin.test.assertTrue(dismissed)
    }

    @Test
    fun `compact palette scrolls to a command and hides the scrollbar after filtering`() {
        var executed: Int? = null
        val commands = List(25) { index -> ComposeCommand("command-$index", "Command $index", "Run command") { executed = index } }
        composeTestRule.setContent {
            MaterialTheme {
                Box(Modifier.size(320.dp, 290.dp)) {
                    ComposeCommandPaletteHost(visible = true, commands = commands, onDismiss = {})
                }
            }
        }

        composeTestRule.onNodeWithContentDescription("Command results scrollbar").assertIsDisplayed()
        composeTestRule
            .onNodeWithText("Command 24")
            .assertIsNotDisplayed()
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(24, executed)
        composeTestRule.onNodeWithText("Search commands").performTextInput("Command 24")
        composeTestRule.onNodeWithContentDescription("Command results scrollbar").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Close command palette").assertIsDisplayed()
    }
}

class ComposeFilterCommandsTest {
    @Test
    fun `filter commands returns all when query is blank`() {
        val commands = listOf(ComposeCommand("a", "A", "desc") {}, ComposeCommand("b", "B", "desc") {})
        assertEquals(2, filterCommands(commands, "").size)
    }

    @Test
    fun `filter commands matches lowercase query`() {
        val commands = listOf(ComposeCommand("chat", "Open Chat", "Show chat") {})
        assertEquals(1, filterCommands(commands, "CHAT").size)
    }
}
