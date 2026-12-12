package de.heckenmann.visualagent.ui.canvas

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.ActivityPort
import de.heckenmann.visualagent.protocol.CanvasDocumentReference
import de.heckenmann.visualagent.protocol.CanvasImageSnapshot
import de.heckenmann.visualagent.protocol.CanvasPort
import de.heckenmann.visualagent.protocol.CanvasSnapshot
import de.heckenmann.visualagent.protocol.WorkspaceFile
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import de.heckenmann.visualagent.ui.modal.ComposeConfirmationModal
import de.heckenmann.visualagent.ui.modal.ComposeModal
import de.heckenmann.visualagent.ui.modal.ComposeModalHost
import de.heckenmann.visualagent.ui.modal.ComposeModalRequester
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Verifies that the canvas panel can render with transport-neutral ports. */
class ComposeCanvasPanelProtocolTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `canvas actions insert custom text and save the named document and PNG`() {
        val canvas = mockk<CanvasPort>(relaxed = true)
        val empty = CanvasSnapshot(0, 100, true, figures = emptyList())
        every { canvas.snapshot() } returns empty
        every { canvas.drawRect(any(), any(), any(), any(), any(), any()) } returns empty
        every { canvas.drawCircle(any(), any(), any(), any()) } returns empty
        every { canvas.drawText(any(), any(), any(), any()) } returns empty
        every { canvas.saveDocument(any()) } returns CanvasDocumentReference("id", "canvas.canvas", "application/json", "hash")
        every { canvas.captureImage(any()) } returns CanvasImageSnapshot("png", "image/png", byteArrayOf(), 1, 1)
        val workspace = mockk<WorkspaceFilePort>(relaxed = true)
        every { workspace.createManagedFile(any(), any(), any(), any()) } returns
            WorkspaceFile("id", "canvas/capture.png", "capture.png", "image/png", 0, "hash", "now", "now")
        val activity = mockk<ActivityPort>(relaxed = true)

        composeTestRule.setContent {
            MaterialTheme {
                var modal by remember { mutableStateOf<ComposeModal?>(null) }
                Box {
                    CanvasPanel(canvas, workspace, ComposeModalRequester { modal = it }, activity)
                    ComposeModalHost(modal) { modal = null }
                }
            }
        }

        awaitText("Figures: 0")
        composeTestRule.onNodeWithText("canvas.canvas").assertDoesNotExist()
        composeTestRule.onNodeWithText("canvas-capture.png").assertDoesNotExist()
        clickMenu("Insert into canvas", "Add rectangle")
        clickMenu("Insert into canvas", "Add circle")
        clickMenu("Insert into canvas", "Add text")
        composeTestRule.onNodeWithText("Text").assertIsFocused().performTextReplacement("Planning")
        composeTestRule.onNodeWithText("Text").performKeyInput { pressKey(Key.Enter) }
        clickMenu("Canvas actions", "Save canvas document")
        val filename = composeTestRule.onNodeWithText("File name")
        filename.assertIsFocused().performTextReplacement("")
        composeTestRule.onNodeWithContentDescription("Save document").assertIsNotEnabled()
        filename.performTextReplacement("planning.canvas")
        composeTestRule.onNodeWithContentDescription("Save document").performClick()
        awaitText("Saved canvas.canvas")
        clickMenu("Canvas actions", "Export PNG")
        filename.performTextReplacement("preview.png")
        composeTestRule.onNodeWithContentDescription("Export PNG").performClick()
        awaitText("Saved canvas/capture.png")
        verify { canvas.drawRect(any(), any(), any(), any(), any(), any()) }
        verify { canvas.drawCircle(any(), any(), any(), any()) }
        verify { canvas.drawText("Planning", any(), any(), any()) }
        verify { canvas.saveDocument("planning.canvas") }
        verify { canvas.captureImage("png") }
        verify { workspace.createManagedFile("canvas", "preview.png", any(), "image/png") }
    }

    @Test
    fun `failed PNG export reports an error and can be retried`() {
        val canvas = mockk<CanvasPort>(relaxed = true)
        every { canvas.snapshot() } returns CanvasSnapshot(0, 100, true, figures = emptyList())
        every { canvas.captureImage("png") } throws IllegalStateException("decode failed") andThen
            CanvasImageSnapshot("png", "image/png", byteArrayOf(1), 1, 1)
        val workspace = mockk<WorkspaceFilePort>(relaxed = true)
        every { workspace.createManagedFile(any(), any(), any(), any()) } returns
            WorkspaceFile("id", "canvas/retry.png", "retry.png", "image/png", 1, "hash", "now", "now")
        val activity = mockk<ActivityPort>(relaxed = true)
        composeTestRule.setContent {
            MaterialTheme {
                var modal by remember { mutableStateOf<ComposeModal?>(null) }
                Box {
                    CanvasPanel(canvas, workspace, ComposeModalRequester { modal = it }, activity)
                    ComposeModalHost(modal) { modal = null }
                }
            }
        }

        awaitText("Figures: 0")
        clickMenu("Canvas actions", "Export PNG")
        composeTestRule.onNodeWithText("File name").performTextReplacement("failed.png")
        composeTestRule.onNodeWithContentDescription("Export PNG").performClick()
        awaitText("Operation failed")

        verify(exactly = 1) { canvas.captureImage("png") }
        verify(exactly = 0) { workspace.createManagedFile(any(), any(), any(), any()) }
        composeTestRule.onNodeWithContentDescription("Canvas actions").assertExists()

        clickMenu("Canvas actions", "Export PNG")
        composeTestRule.onNodeWithText("File name").performTextReplacement("retry.png")
        composeTestRule.onNodeWithContentDescription("Export PNG").performClick()
        awaitText("Saved canvas/retry.png")

        verify(exactly = 2) { canvas.captureImage("png") }
        verify { workspace.createManagedFile("canvas", "retry.png", byteArrayOf(1), "image/png") }
    }

    @Test
    fun `canvas navigation remains responsive while the first snapshot is blocked`() {
        val requested = CountDownLatch(1)
        val release = CountDownLatch(1)
        val canvas = mockk<CanvasPort>()
        every { canvas.snapshot() } answers {
            requested.countDown()
            check(release.await(10, TimeUnit.SECONDS))
            CanvasSnapshot(0, 100, true, figures = emptyList())
        }
        val workspace = mockk<WorkspaceFilePort>()
        val activity = mockk<ActivityPort>(relaxed = true)

        try {
            composeTestRule.setContent {
                MaterialTheme { CanvasPanel(canvas, workspace, ComposeModalRequester { }, activity) }
            }
            composeTestRule.waitUntil(5_000) { requested.count == 0L }
            composeTestRule.onNodeWithContentDescription("Pan mode").performClick().assertIsSelected()
        } finally {
            release.countDown()
        }
        composeTestRule.waitUntil(5_000) {
            composeTestRule
                .onAllNodes(
                    androidx.compose.ui.test
                        .hasText("Figures: 0"),
                ).fetchSemanticsNodes()
                .isNotEmpty()
        }
        verify(exactly = 1) { canvas.snapshot() }
    }

    @Test
    fun `clear canvas asks for confirmation and clears only after confirmation`() {
        val canvas = mockk<CanvasPort>(relaxed = true)
        val snapshot = CanvasSnapshot(1, 100, true, figures = emptyList())
        every { canvas.snapshot() } returns snapshot
        every { canvas.clear() } returns CanvasSnapshot(0, 100, true, figures = emptyList())
        var requested: Any? = null
        val workspace = mockk<WorkspaceFilePort>(relaxed = true)
        val activity = mockk<ActivityPort>(relaxed = true)

        composeTestRule.setContent {
            MaterialTheme {
                CanvasPanel(canvas, workspace, ComposeModalRequester { requested = it }, activity)
            }
        }

        awaitText("Figures: 1")
        clickMenu("Canvas actions", "Clear canvas")
        val confirmation = assertIs<ComposeConfirmationModal>(requested)
        verify(exactly = 0) { canvas.clear() }

        composeTestRule.runOnIdle { confirmation.onConfirm() }
        composeTestRule.waitUntil(5_000) {
            composeTestRule
                .onAllNodes(
                    androidx.compose.ui.test
                        .hasText("Figures: 0"),
                ).fetchSemanticsNodes()
                .isNotEmpty()
        }

        verify(exactly = 1) { canvas.clear() }
    }

    @Test
    fun `delete selected figures stays disabled with no selection`() {
        val canvas = mockk<CanvasPort>(relaxed = true)
        every { canvas.snapshot() } returns CanvasSnapshot(0, 100, true, figures = emptyList())
        val workspace = mockk<WorkspaceFilePort>(relaxed = true)
        val activity = mockk<ActivityPort>(relaxed = true)

        composeTestRule.setContent {
            MaterialTheme { CanvasPanel(canvas, workspace, ComposeModalRequester { }, activity) }
        }

        val deleteButton = composeTestRule.onNodeWithContentDescription("Delete selected figures")
        deleteButton.assertIsNotEnabled()
        deleteButton.performClick()

        verify(exactly = 0) { canvas.applyEdit(any()) }
    }

    @Test
    fun `select and pen mode buttons update the selected mode`() {
        val canvas = mockk<CanvasPort>(relaxed = true)
        every { canvas.snapshot() } returns CanvasSnapshot(0, 100, true, figures = emptyList())
        val workspace = mockk<WorkspaceFilePort>(relaxed = true)
        val activity = mockk<ActivityPort>(relaxed = true)

        composeTestRule.setContent {
            MaterialTheme { CanvasPanel(canvas, workspace, ComposeModalRequester { }, activity) }
        }

        composeTestRule.onNodeWithContentDescription("Pen mode").performClick()
        composeTestRule.onNodeWithContentDescription("Pen mode").assertIsSelected()
        composeTestRule.onNodeWithContentDescription("Select mode").performClick()
        composeTestRule.onNodeWithContentDescription("Select mode").assertIsSelected()
    }

    @Test
    fun `compact canvas keeps drawing modes zoom grid and workspace files accessible`() {
        val canvas = mockk<CanvasPort>()
        every { canvas.snapshot() } returns CanvasSnapshot(0, 100, true, figures = emptyList())
        val workspace = mockk<WorkspaceFilePort>()
        val activity = mockk<ActivityPort>(relaxed = true)
        var filesOpened = false
        val visible = mutableStateOf(true)
        composeTestRule.setContent {
            MaterialTheme {
                val session = rememberCanvasPanelSession(canvas, activity)
                Box(Modifier.size(280.dp, 400.dp)) {
                    if (visible.value) {
                        CanvasPanel(canvas, workspace, ComposeModalRequester { }, activity, session, openFiles = { filesOpened = true })
                    }
                }
            }
        }

        awaitText("Figures: 0")
        clickMenu("Drawing mode: Select", "Pen mode")
        composeTestRule.onNodeWithContentDescription("Drawing mode: Pen").assertExists()
        composeTestRule.onNodeWithText("Drag to draw").assertExists()
        clickMenu("Canvas view", "Zoom in")
        awaitText("125%")
        clickMenu("Canvas view", "Hide grid")
        composeTestRule.runOnIdle { visible.value = false }
        composeTestRule.onNodeWithContentDescription("Drawing mode: Pen").assertDoesNotExist()
        composeTestRule.runOnIdle { visible.value = true }
        composeTestRule.onNodeWithContentDescription("Drawing mode: Pen").assertExists()
        awaitText("125%")
        clickMenu("Canvas view", "Show grid")
        clickMenu("Canvas view", "Reset canvas view")
        awaitText("100%")
        clickMenu("Canvas actions", "Browse workspace files")
        assertTrue(filesOpened)
        composeTestRule.onNodeWithContentDescription("Insert into canvas").performClick()
        composeTestRule.onNodeWithText("Import image").assertExists()
    }

    private fun clickMenu(
        menu: String,
        item: String,
    ) {
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodes(hasContentDescription(menu) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithContentDescription(menu).performClick()
        composeTestRule.onNodeWithText(item).performClick()
    }

    private fun awaitText(text: String) {
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
