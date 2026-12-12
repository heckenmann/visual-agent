package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.protocol.CanvasFigureTransform
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CanvasEditHistoryTest {
    @Test
    fun `undo and redo share history across drawing and desktop edits`() =
        withCanvasService { service, workspace ->
            val drawn = service.drawRect(10.0, 20.0, 40.0, 30.0, "#fff", null)
            val moved =
                service.applyEdit(
                    CanvasEdit(
                        revision = drawn.revision,
                        selection = setOf(0),
                        transforms = listOf(CanvasFigureTransform(0, 80.0, 90.0, 40.0, 30.0)),
                    ),
                )

            val beforeMove = service.undo()
            assertEquals(drawn.figures, beforeMove.figures)
            assertTrue(beforeMove.canRedo)
            assertEquals(beforeMove.figures, InMemoryCanvasService(workspace).snapshot().figures)

            val beforeDraw = service.undo()
            assertTrue(beforeDraw.figures.isEmpty())
            assertFalse(beforeDraw.canUndo)
            assertEquals(beforeDraw.figures, InMemoryCanvasService(workspace).snapshot().figures)

            val afterDraw = service.redo()
            assertEquals(drawn.figures, afterDraw.figures)
            assertTrue(afterDraw.canRedo)

            val afterMove = service.redo()
            assertEquals(moved.figures, afterMove.figures)
            assertFalse(afterMove.canRedo)
            assertEquals(afterMove.figures, InMemoryCanvasService(workspace).snapshot().figures)
        }
}
