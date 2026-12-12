package de.heckenmann.visualagent.ui.canvas

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

class ComposeCanvasMindMapMenuTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `menu exposes create while keeping node edits disabled without a mind-map selection`() {
        var created = 0
        compose.setContent {
            MaterialTheme {
                CanvasMindMapMenu(
                    editable = true,
                    hasSelection = false,
                    canAddSibling = false,
                    collapsed = false,
                    onCreate = { created++ },
                    onAddChild = {},
                    onAddSibling = {},
                    onEdit = {},
                    onEditNotes = {},
                    onToggleCollapsed = {},
                    onRelayout = {},
                    onDelete = {},
                )
            }
        }

        compose.onNodeWithContentDescription("Mind map actions").performClick()
        compose.onNodeWithText("Add child node").assertIsNotEnabled()
        compose.onNodeWithText("Add sibling node").assertIsNotEnabled()
        compose.onNodeWithText("New mind map").performClick()
        compose.runOnIdle { assertEquals(1, created) }
    }
}
