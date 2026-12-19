/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.canvas

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import de.heckenmann.danny.protocol.CanvasFigureSnapshot
import de.heckenmann.danny.protocol.CanvasSnapshot
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CanvasLayerManagerTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `checkbox selects multiple layers and single layer action replaces the selection`() {
        val selected = mutableListOf<Pair<Set<String>, Boolean>>()
        show(snapshot(), onSelect = { ids, toggle -> selected += ids to toggle })

        compose.onNodeWithContentDescription("Select Circle").assertIsDisplayed()
        compose.onNodeWithTag("Canvas layer selection: figure:back").performClick()
        compose.onNodeWithTag("Canvas layer selection: figure:front").performClick()
        compose.onNodeWithText("Text").performClick()

        assertEquals(listOf(setOf("back") to true, setOf("front") to true, setOf("front") to false), selected)
    }

    @Test
    fun `move button requests one revision checked stable anchor edit`() {
        val moves = mutableListOf<MoveRequest>()
        show(snapshot(), onMove = { revision, documentId, ids, before -> moves += MoveRequest(revision, documentId, ids, before) })

        compose.onNodeWithContentDescription("Move Circle toward front").performClick()

        assertEquals(listOf(MoveRequest(4, "doc-1", setOf("middle"), "front")), moves)
    }

    @Test
    fun `rename dialog commits a stable ID and cancel discards the draft`() {
        val renames = mutableListOf<Triple<Long, String?, Pair<String, String?>>>()
        show(
            snapshot(),
            onRename = { revision, documentId, id, name -> renames += Triple(revision, documentId, id to name) },
        )

        compose.onNodeWithContentDescription("Rename Circle").performClick()
        compose.onNodeWithText("Rename layer").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertTrue(renames.isEmpty())

        compose.onNodeWithContentDescription("Rename Circle").performClick()
        compose.onNodeWithTag("Canvas layer name field").performTextInput("Hero")
        compose.onNodeWithText("Save").performClick()
        assertEquals(1, renames.size)
        assertEquals(4L, renames.single().first)
        assertEquals("doc-1", renames.single().second)
        assertEquals("middle" to "Hero", renames.single().third)
    }

    @Test
    fun `move button keeps a multi selection together`() {
        val moves = mutableListOf<MoveRequest>()
        show(
            snapshot().copy(selectedFigureIndices = setOf(0, 1)),
            onMove = { revision, documentId, ids, before -> moves += MoveRequest(revision, documentId, ids, before) },
        )

        compose.onNodeWithContentDescription("Move Circle toward front").performClick()

        assertEquals(listOf(MoveRequest(4, "doc-1", setOf("back", "middle"), "front")), moves)
    }

    @Test
    fun `compact layer dialog stays within its maximum width`() {
        compose.setContent {
            MaterialTheme {
                CanvasLayerDialog(snapshot(), true, { _, _ -> }, { _, _, _, _ -> }, { _, _, _, _ -> }, {})
            }
        }
        compose.waitForIdle()

        val widthPx =
            compose
                .onNodeWithTag("Canvas layer manager")
                .fetchSemanticsNode()
                .boundsInRoot.width
        assertTrue(widthPx <= with(compose.density) { 420.dp.toPx() })
    }

    @Test
    fun `compact layer dialog width can be adjusted by dragging the divider`() {
        compose.setContent {
            MaterialTheme {
                CanvasLayerDialog(snapshot(), true, { _, _ -> }, { _, _, _, _ -> }, { _, _, _, _ -> }, {})
            }
        }
        compose.waitForIdle()

        val manager = compose.onNodeWithTag("Canvas layer manager")
        val initialWidth = manager.fetchSemanticsNode().boundsInRoot.width
        compose.onNodeWithTag("Canvas layer width resizer").performTouchInput {
            down(center)
            moveBy(Offset(x = 120f, y = 0f), delayMillis = 100)
            up()
        }
        compose.waitForIdle()

        assertTrue(manager.fetchSemanticsNode().boundsInRoot.width > initialWidth)
    }

    @Test
    fun `layer panel width can be adjusted with the keyboard`() {
        var width by mutableFloatStateOf(280f)
        compose.setContent {
            MaterialTheme {
                Row(Modifier.size(700.dp, 420.dp)) {
                    CanvasLayerManager(
                        snapshot(),
                        true,
                        { _, _ -> },
                        { _, _, _, _ -> },
                        { _, _, _, _ -> },
                        null,
                        Modifier.width(width.dp).fillMaxHeight(),
                    )
                    CanvasLayerWidthResizer(width, 180f, 420f) { width = it }
                    Box(Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
        compose.waitForIdle()

        val resizer = compose.onNodeWithTag("Canvas layer width resizer")
        resizer.performSemanticsAction(SemanticsActions.RequestFocus) { it().let {} }
        resizer.performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionRight) }
        val resizedWidth =
            compose
                .onNodeWithTag("Canvas layer manager")
                .fetchSemanticsNode()
                .boundsInRoot.width

        assertEquals(with(compose.density) { 304.dp.toPx() }, resizedWidth)
    }

    @Test
    fun `layer panel width can be adjusted by dragging the divider`() {
        var width by mutableFloatStateOf(280f)
        compose.setContent {
            MaterialTheme {
                Row(Modifier.size(700.dp, 420.dp)) {
                    CanvasLayerManager(
                        snapshot(),
                        true,
                        { _, _ -> },
                        { _, _, _, _ -> },
                        { _, _, _, _ -> },
                        null,
                        Modifier.width(width.dp).fillMaxHeight(),
                    )
                    CanvasLayerWidthResizer(width, 180f, 420f) { width = it }
                    Box(Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("Canvas layer width resizer").performTouchInput {
            down(center)
            moveBy(Offset(x = 48f, y = 0f), delayMillis = 100)
            up()
        }
        compose.waitForIdle()

        val resizedWidth =
            compose
                .onNodeWithTag("Canvas layer manager")
                .fetchSemanticsNode()
                .boundsInRoot.width
        assertTrue(resizedWidth > with(compose.density) { 280.dp.toPx() })
    }

    @Test
    fun `completed drag requests one move to a stable layer anchor`() {
        val moves = mutableListOf<MoveRequest>()
        show(snapshot(), onMove = { revision, documentId, ids, before -> moves += MoveRequest(revision, documentId, ids, before) })

        compose.onNodeWithTag("Canvas layer handle: figure:middle").performTouchInput {
            down(center)
            moveBy(Offset(0f, -50f))
            moveBy(Offset(0f, -50f))
            moveBy(Offset(0f, -10f))
            up()
        }
        compose.waitForIdle()

        assertEquals(1, moves.size)
        assertEquals(MoveRequest(4, "doc-1", setOf("middle"), "front"), moves.single())
    }

    @Test
    fun `escape cancels a drag without requesting a move`() {
        val moves = mutableListOf<MoveRequest>()
        show(snapshot(), onMove = { revision, documentId, ids, before -> moves += MoveRequest(revision, documentId, ids, before) })
        val handle = compose.onNodeWithTag("Canvas layer handle: figure:back")

        handle.performTouchInput {
            down(center)
            moveBy(Offset(0f, -120f), delayMillis = 250)
        }
        compose.onNodeWithTag("Canvas layer manager").performKeyInput { pressKey(androidx.compose.ui.input.key.Key.Escape) }
        handle.performTouchInput { up() }

        assertTrue(moves.isEmpty())
    }

    private fun show(
        snapshot: CanvasSnapshot,
        onSelect: (Set<String>, Boolean) -> Unit = { _, _ -> },
        onMove: (Long, String?, Set<String>, String?) -> Unit = { _, _, _, _ -> },
        onRename: (Long, String?, String, String?) -> Unit = { _, _, _, _ -> },
    ) {
        compose.setContent {
            MaterialTheme {
                CanvasLayerManager(snapshot, true, onSelect, onMove, onRename, null, Modifier.size(520.dp, 420.dp))
            }
        }
        compose.onNodeWithTag("Canvas layer handle: figure:back").assertIsDisplayed()
    }

    private fun snapshot() =
        CanvasSnapshot(
            revision = 4,
            figureCount = 3,
            zoomPercent = 100,
            gridVisible = true,
            documentId = "doc-1",
            figures =
                listOf(
                    CanvasFigureSnapshot(0, "rectangle", 0.0, 0.0, 20.0, 20.0, id = "back"),
                    CanvasFigureSnapshot(1, "circle", 0.0, 0.0, 20.0, 20.0, id = "middle"),
                    CanvasFigureSnapshot(2, "text", 0.0, 0.0, 20.0, 20.0, content = "Front", id = "front"),
                ),
        )

    /**
     * The canvas revision, layer identifiers, and target position for a move test.
     */
    private data class MoveRequest(
        /** Canvas revision used to reject a stale layer move. */
        val revision: Long,
        /** Canvas document identifier, or null when no document was selected. */
        val documentId: String?,
        /** Figure identifiers moved by the layer operation. */
        val ids: Set<String>,
        /** Figure placed immediately behind the moved selection, when present. */
        val beforeId: String?,
    )
}
