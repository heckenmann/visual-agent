package de.heckenmann.visualagent.ui.conversation

import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ScrollWheel
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.ConversationInputPlacement
import de.heckenmann.visualagent.ui.conversation.input.*
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Covers the actual inline card and pinned overlay, which share the draft ScrollState. */
class ConversationDraftScrollbarTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `inline composer does not change text width when the scrollbar appears`() = exerciseStableGutter(pinned = false)

    @Test
    fun `pinned composer does not change text width when the scrollbar appears`() = exerciseStableGutter(pinned = true)

    @Test
    fun `resizing across character-wrap overflow updates visibility without touching the draft`() {
        val width = mutableStateOf(650.dp)
        val draft = "Wrapped words follow the composer width. ".repeat(5)
        val state = TextFieldState(draft)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(width.value, 330.dp)) { Composer(state, pinned = true) }
            }
        }

        val scrollbar = compose.onNodeWithContentDescription("Draft scrollbar", useUnmergedTree = true)
        scrollbar.assertDoesNotExist()
        compose.runOnIdle { width.value = 230.dp }
        scrollbar.assertIsDisplayed()
        compose.runOnIdle { width.value = 650.dp }
        scrollbar.assertDoesNotExist()
        assertEquals(draft, state.text.toString())
    }

    @Test
    fun `dragging and wheel update the same thumb while editing selection stays intact`() {
        val draft = (1..45).joinToString("\n") { "Draft line $it" }
        val state = TextFieldState(draft)
        compose.setContent {
            MaterialTheme {
                val style = LocalScrollbarStyle.current.copy(hoverColor = Color.Green, unhoverColor = Color.Green)
                CompositionLocalProvider(LocalScrollbarStyle provides style) {
                    Box(Modifier.size(520.dp, 330.dp)) { Composer(state, pinned = false) }
                }
            }
        }

        val scrollbar = compose.onNodeWithContentDescription("Draft scrollbar", useUnmergedTree = true).assertIsDisplayed()
        val editor = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.InsertTextAtCursor))
        editor.performClick()
        editor.performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.DirectionRight) } }
        val selected = state.selection
        assertEquals(1, selected.length)
        val before = scrollbar.thumbRows()
        scrollbar.performMouseInput {
            moveTo(Offset(center.x, (before.first + before.last) / 2f))
            press()
            moveTo(Offset(center.x, bottom + before.count()))
            release()
        }
        compose.waitForIdle()
        assertEquals(selected, state.selection, "Dragging the thumb should not alter the draft selection")
        val afterDrag = scrollbar.thumbRows()
        assertTrue(afterDrag.first > before.first)
        assertTrue(scrollbar.fetchSemanticsNode().size.height - afterDrag.last <= 3)
        editor.performMouseInput {
            moveTo(center)
            scroll(-4f, ScrollWheel.Vertical)
        }
        compose.waitForIdle()
        assertTrue(scrollbar.thumbRows().first < afterDrag.first)
        assertEquals(selected, state.selection, "Wheel scrolling should not alter the draft selection")
        assertEquals(draft, state.text.toString())
    }

    private fun SemanticsNodeInteraction.thumbRows(): IntRange {
        val image = captureToImage().toPixelMap()
        val green =
            (0 until image.height).filter { y ->
                val px = image[image.width / 2, y]
                px.green - maxOf(px.red, px.blue) > 0.4f
            }
        assertTrue(green.isNotEmpty(), "Expected the rendered scrollbar thumb")
        return green.first()..green.last()
    }

    private fun exerciseStableGutter(pinned: Boolean) {
        val prefix = "A single paragraph can wrap. ".repeat(4)
        val state = TextFieldState(prefix)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(520.dp, 330.dp)) { Composer(state, pinned) }
            }
        }

        val scrollbar = compose.onNodeWithContentDescription("Draft scrollbar", useUnmergedTree = true)
        scrollbar.assertDoesNotExist()
        val initialWidth = layoutWidth()
        compose.runOnIdle { state.setTextAndPlaceCursorAtEnd(prefix + "\nextra line".repeat(12)) }
        scrollbar.assertIsDisplayed()
        val send = compose.onNodeWithContentDescription("Send message", useUnmergedTree = true).assertIsDisplayed()
        val trackRight = scrollbar.getUnclippedBoundsInRoot().right
        val actionLeft = send.getUnclippedBoundsInRoot().left
        assertTrue(trackRight <= actionLeft + 1.dp, "Track right: $trackRight; action left: $actionLeft")
        assertEquals(initialWidth, layoutWidth(), "Overflow should not reflow the existing text")
        compose.runOnIdle { state.setTextAndPlaceCursorAtEnd(prefix) }
        scrollbar.assertDoesNotExist()
        assertEquals(initialWidth, layoutWidth())
    }

    private fun layoutWidth(): Int {
        val results = mutableListOf<TextLayoutResult>()
        compose
            .onNode(
                SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and
                    SemanticsMatcher.keyIsDefined(SemanticsActions.InsertTextAtCursor),
            ).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results).let {} }
        return results.single().size.width
    }

    @Composable
    private fun Composer(
        state: TextFieldState,
        pinned: Boolean,
    ) {
        val focus = remember { FocusRequester() }
        if (pinned) {
            ConversationInputOverlay(
                input = state,
                sending = false,
                isRequestActive = false,
                contextReduced = false,
                onSend = {},
                onCancel = {},
                onClear = {},
                onInputPlacementChange = {},
                inputPlacement = ConversationInputPlacement.FIXED,
                inputFocusRequester = focus,
                ghostText = "",
                ghostCursorVisible = false,
                onFocusChanged = {},
                onSizeChanged = {},
            )
        } else {
            ConversationInputCard(
                input = state,
                sending = false,
                onSend = {},
                onCancel = {},
                onClear = {},
                onInputPlacementChange = {},
                inputPlacement = ConversationInputPlacement.CONVERSATION_MESSAGE,
                inputFocusRequester = focus,
            )
        }
    }
}
