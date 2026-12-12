package de.heckenmann.visualagent.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.todo.TodoDragHandle
import de.heckenmann.visualagent.ui.workspace.panels.panelResizer
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Checks the actual Compose cursor modifier on the real resize and Todo grip hit targets. */
class ManipulationPointerIconsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `resize and todo grip use different icons without expanding either target`() {
        val icons = ManipulationPointerIcons(PointerIcon.Hand, PointerIcon.Crosshair, PointerIcon.Text)
        compose.setContent {
            CompositionLocalProvider(LocalManipulationPointerIcons provides icons) {
                MaterialTheme {
                    Row(Modifier.height(160.dp)) {
                        panelResizer(300, {}, {}, {}, 280, Modifier.testTag("resizer"))
                        TodoDragHandle(Modifier.testTag("todo-grip"))
                        Box(Modifier.width(20.dp).height(20.dp).testTag("ordinary-content"))
                        Box(
                            Modifier
                                .width(20.dp)
                                .height(20.dp)
                                .manipulationCursor(ManipulationCursor.RESIZE_BOTTOM_END)
                                .testTag("diagonal"),
                        )
                        Box(
                            Modifier
                                .width(20.dp)
                                .height(20.dp)
                                .manipulationCursor(ManipulationCursor.MOVE, enabled = false)
                                .testTag("disabled"),
                        )
                    }
                }
            }
        }

        assertTrue(Modifier.pointerHoverIcon(icons.resizeHorizontal) in modifiers("resizer"))
        assertTrue(Modifier.pointerHoverIcon(icons.move) in modifiers("todo-grip"))
        assertTrue(Modifier.pointerHoverIcon(icons.resizeBottomEnd) in modifiers("diagonal"))
        for (tag in listOf("ordinary-content", "disabled")) {
            assertFalse(Modifier.pointerHoverIcon(icons.move) in modifiers(tag))
        }
        compose.onNodeWithTag("todo-grip").assertWidthIsEqualTo(18.dp)
        compose.onNodeWithTag("resizer").assertHeightIsEqualTo(160.dp)
    }

    private fun modifiers(tag: String): List<Modifier> =
        compose
            .onNodeWithTag(tag)
            .fetchSemanticsNode()
            .layoutInfo
            .getModifierInfo()
            .map { it.modifier }
}
