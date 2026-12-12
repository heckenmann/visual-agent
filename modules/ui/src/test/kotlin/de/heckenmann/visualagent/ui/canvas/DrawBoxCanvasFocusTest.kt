package de.heckenmann.visualagent.ui.canvas

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.protocol.CanvasFigureSnapshot
import de.heckenmann.visualagent.protocol.CanvasSnapshot
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import io.ak1.drawbox.domain.model.Mode
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

class DrawBoxCanvasFocusTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `composing canvas does not steal startup focus from conversation input`() {
        compose.setContent {
            val inputFocusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) { inputFocusRequester.requestFocus() }
            MaterialTheme {
                Row {
                    BasicTextField(
                        state = rememberTextFieldState(),
                        modifier = Modifier.focusRequester(inputFocusRequester).testTag("Conversation input"),
                    )
                    CanvasSurface(
                        snapshot = CanvasSnapshot(0, 100, true, figures = emptyList(), revision = 1),
                        workspace = mockk<WorkspaceFilePort>(),
                        mode = Mode.SELECT,
                        editable = true,
                        onEdit = {},
                        onStroke = { _, _, _ -> },
                        modifier = Modifier.size(260.dp, 240.dp),
                    )
                }
            }
        }

        compose.waitForIdle()
        compose.onNodeWithTag("Conversation input").assertIsFocused()
    }

    @Test
    fun `canvas receives focus after a user clicks it`() {
        compose.setContent {
            MaterialTheme {
                CanvasSurface(
                    snapshot = CanvasSnapshot(0, 100, true, figures = emptyList(), revision = 1),
                    workspace = mockk<WorkspaceFilePort>(),
                    mode = Mode.SELECT,
                    editable = true,
                    onEdit = {},
                    onStroke = { _, _, _ -> },
                    modifier = Modifier.size(260.dp, 240.dp),
                )
            }
        }

        compose.waitForIdle()
        compose.onNodeWithTag("DrawBox canvas").performClick().assertIsFocused()
    }

    @Test
    fun `delete reaches canvas only while canvas owns focus`() {
        val workspace = mockk<WorkspaceFilePort>()
        val revision = androidx.compose.runtime.mutableLongStateOf(2L)
        val edits = mutableListOf<CanvasEdit>()
        compose.setContent {
            val inputFocusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) { inputFocusRequester.requestFocus() }
            MaterialTheme {
                Row {
                    BasicTextField(
                        state = rememberTextFieldState(),
                        modifier = Modifier.focusRequester(inputFocusRequester).testTag("Filename input"),
                    )
                    CanvasSurface(
                        snapshot =
                            CanvasSnapshot(
                                figureCount = 1,
                                zoomPercent = 100,
                                gridVisible = true,
                                selectedFigureIndices = setOf(0),
                                figures = listOf(CanvasFigureSnapshot(0, "rectangle", 20.0, 20.0, 60.0, 40.0)),
                                revision = revision.longValue,
                            ),
                        workspace = workspace,
                        mode = Mode.SELECT,
                        editable = true,
                        onEdit = edits::add,
                        onStroke = { _, _, _ -> },
                        modifier = Modifier.size(260.dp, 240.dp),
                    )
                }
            }
        }

        compose.waitForIdle()
        val filenameInput = compose.onNodeWithTag("Filename input")
        val canvas = compose.onNodeWithTag("DrawBox canvas")
        filenameInput.assertIsFocused().performKeyInput { pressKey(Key.Delete) }
        compose.runOnIdle { assertEquals(0, edits.size) }

        canvas.performClick().assertIsFocused().performKeyInput { pressKey(Key.Delete) }
        compose.runOnIdle {
            assertEquals(1, edits.size)
            assertEquals(true, edits.single().deleteSelection)
        }

        filenameInput.performClick().assertIsFocused()
        compose.runOnIdle { revision.longValue++ }
        compose.waitForIdle()
        filenameInput.assertIsFocused().performKeyInput { pressKey(Key.Backspace) }
        compose.runOnIdle { assertEquals(1, edits.size) }
    }
}
