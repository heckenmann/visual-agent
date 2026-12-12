package de.heckenmann.visualagent.ui.canvas

import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.CANVAS_STROKE_POINT_LIMIT
import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.protocol.CanvasFigureSnapshot
import de.heckenmann.visualagent.protocol.CanvasPoint
import de.heckenmann.visualagent.protocol.CanvasSnapshot
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import io.ak1.drawbox.domain.model.Element
import io.ak1.drawbox.domain.model.Mode
import io.ak1.drawbox.domain.model.ShapeType
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DrawBoxCanvasTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `drag sends one transform on release and cancelling restores the original position`() {
        val edits = mutableListOf<CanvasEdit>()
        val snapshot =
            CanvasSnapshot(
                1,
                100,
                true,
                selectedFigureIndices = setOf(0),
                figures = listOf(CanvasFigureSnapshot(0, "rectangle", 50.0, 40.0, 90.0, 60.0)),
                revision = 4,
            )
        show(snapshot, Mode.SELECT, edits::add) { _, _, _ -> error("Unexpected stroke") }

        val canvas = compose.onNodeWithTag("DrawBox canvas")
        canvas.performTouchInput {
            down(Offset(90f, 65f))
            moveTo(Offset(115f, 75f))
            moveTo(Offset(135f, 85f))
        }
        compose.runOnIdle { assertTrue(edits.isEmpty()) }
        canvas.performTouchInput { cancel() }
        compose.runOnIdle { assertTrue(edits.isEmpty()) }

        canvas.performTouchInput {
            down(Offset(90f, 65f))
            moveTo(Offset(115f, 75f))
            moveTo(Offset(135f, 85f))
            up()
        }
        compose.runOnIdle {
            val edit = edits.single()
            assertEquals(4L, edit.revision)
            assertEquals(setOf(0), edit.selection)
            assertTrue(edit.transforms.single().x > 50.0)
            assertTrue(edit.transforms.single().y > 40.0)
        }
    }

    @Test
    fun `pen submits a completed stroke and ignores taps and cancelled strokes`() {
        val strokes = mutableListOf<Pair<Long, List<CanvasPoint>>>()
        val snapshot = CanvasSnapshot(0, 100, true, figures = emptyList(), revision = 11)
        show(snapshot, Mode.PEN, { error("Unexpected edit") }) { points, _, revision ->
            strokes.add(revision to points)
        }

        val canvas = compose.onNodeWithTag("DrawBox canvas")
        canvas.performTouchInput {
            down(Offset(55f, 75f))
            up()
        }
        canvas.performTouchInput {
            down(Offset(55f, 75f))
            moveTo(Offset(90f, 110f))
            moveTo(Offset(125f, 120f))
            cancel()
        }
        compose.runOnIdle { assertTrue(strokes.isEmpty()) }

        canvas.performTouchInput {
            down(Offset(55f, 75f))
            moveTo(Offset(95f, 100f))
            moveTo(Offset(140f, 120f))
            up()
        }
        compose.runOnIdle {
            val (revision, points) = strokes.single()
            assertEquals(snapshot.revision, revision)
            assertTrue(points.distinct().size > 1)
        }
    }

    @Test
    fun `pen ignores a drag when all normalized samples are duplicates`() {
        val strokes = mutableListOf<List<CanvasPoint>>()
        val snapshot = CanvasSnapshot(0, 100, true, figures = emptyList(), revision = 12)
        show(snapshot, Mode.PEN, { error("Unexpected edit") }) { points, _, _ -> strokes += points }

        compose.onNodeWithTag("DrawBox canvas").performTouchInput {
            down(Offset(55f, 75f))
            moveTo(Offset(55f, 75f))
            moveTo(Offset(55f, 75f))
            up()
        }

        compose.runOnIdle { assertTrue(strokes.isEmpty()) }
    }

    @Test
    fun `stroke normalization removes adjacent duplicates and caps points at the protocol limit`() {
        val points =
            listOf(
                CanvasPoint(1.0, 1.0),
                CanvasPoint(1.0, 1.0),
                CanvasPoint(2.0, 2.0),
                CanvasPoint(2.0, 2.0),
                CanvasPoint(3.0, 3.0),
            )

        assertEquals(
            listOf(CanvasPoint(1.0, 1.0), CanvasPoint(2.0, 2.0), CanvasPoint(3.0, 3.0)),
            points.distinctAdjacentStrokePoints(),
        )
        val overLimit = (0..CANVAS_STROKE_POINT_LIMIT).map { CanvasPoint(it.toDouble(), 0.0) }
        assertEquals(CANVAS_STROKE_POINT_LIMIT, overLimit.distinctAdjacentStrokePoints().size)
    }

    @Test
    fun `fit centers a rotated drawing outside the original viewport and zoom keeps its center anchored`() =
        runTest {
            val rectangle = CanvasFigureSnapshot(0, "rectangle", -600.0, 100.0, 400.0, 100.0, rotation = 90.0)
            val editor = DrawBoxGestures()
            editor.viewportSize = IntSize(280, 220)
            val snapshot = CanvasSnapshot(1, 100, true, figures = listOf(rectangle))
            editor.project(snapshot, listOf(rectangle.toDrawBox(null, lightColorScheme())))

            editor.fitDrawing(padding = 20f)
            assertEquals(0.45f, editor.state.viewport.scale, absoluteTolerance = 0.001f)
            val drawingCenter = Offset(-400f, 150f)
            assertEquals(Offset(140f, 110f), editor.state.viewport.worldToScreen(drawingCenter))

            editor.zoomBy(1.25f)
            assertEquals(Offset(140f, 110f), editor.state.viewport.worldToScreen(drawingCenter))
        }

    @Test
    fun `insertions use visible space away from existing figures`() {
        val rectangle = CanvasFigureSnapshot(0, "rectangle", 80.0, 100.0, 120.0, 80.0)
        val editor = DrawBoxGestures()
        editor.viewportSize = IntSize(280, 280)
        val snapshot = CanvasSnapshot(1, 100, true, figures = listOf(rectangle))
        editor.project(snapshot, listOf(rectangle.toDrawBox(null, lightColorScheme())))

        val center = editor.insertionArea().centerFor(width = 100f, height = 24f)
        assertEquals(140f, center.x)
        assertTrue(center.y - 12f > 180f)
        assertTrue(center.y + 12f < 280f)
    }

    @Test
    fun `rectangle maps fill and stroke independently of selection`() {
        val rectangle =
            CanvasFigureSnapshot(
                index = 0,
                type = "rectangle",
                x = 10.0,
                y = 20.0,
                width = 60.0,
                height = 40.0,
                color = "#ffff00",
                strokeWidth = 4.0,
                strokeColor = "#0000ff",
            )

        val element = rectangle.toDrawBox(null, lightColorScheme()) as Element.Shape

        assertEquals(0xFFFFFF00.toInt(), checkNotNull(element.fillColor).toArgb())
        assertEquals(0xFF0000FF.toInt(), element.strokeColor.toArgb())
        assertTrue(element.strokeEnabled)
        assertEquals(4f, element.strokeWidth)
    }

    @Test
    fun `circle maps its requested fill color`() {
        val circle =
            CanvasFigureSnapshot(0, "circle", 20.0, 30.0, 36.0, 36.0, color = "#00ff00", strokeWidth = 3.0, strokeColor = "#0000ff")

        val element = circle.toDrawBox(null, lightColorScheme()) as Element.Shape

        assertEquals(0xFF00FF00.toInt(), checkNotNull(element.fillColor).toArgb())
        assertEquals(0xFF0000FF.toInt(), element.strokeColor.toArgb())
        assertTrue(element.strokeEnabled)
        assertEquals(3f, element.strokeWidth)
    }

    @Test
    fun `diagonal horizontal and vertical lines map to stroked DrawBox segments`() {
        val fixtures =
            listOf(
                CanvasFigureSnapshot(
                    0,
                    "line",
                    10.0,
                    20.0,
                    40.0,
                    30.0,
                    color = "#ff0000",
                    strokeWidth = 3.0,
                    points = listOf(CanvasPoint(0.0, 30.0), CanvasPoint(40.0, 0.0)),
                ) to listOf(Offset(10f, 50f), Offset(50f, 20f)),
                CanvasFigureSnapshot(
                    1,
                    "line",
                    10.0,
                    20.0,
                    40.0,
                    0.0,
                    color = "#ff0000",
                    strokeWidth = 2.0,
                    points = listOf(CanvasPoint(0.0, 0.0), CanvasPoint(40.0, 0.0)),
                ) to listOf(Offset(10f, 20f), Offset(50f, 20f)),
                CanvasFigureSnapshot(
                    2,
                    "line",
                    10.0,
                    20.0,
                    0.0,
                    30.0,
                    color = "#ff0000",
                    strokeWidth = 4.0,
                    points = listOf(CanvasPoint(0.0, 30.0), CanvasPoint(0.0, 0.0)),
                ) to listOf(Offset(10f, 50f), Offset(10f, 20f)),
            )

        fixtures.forEach { (figure, expectedPoints) ->
            val element = figure.toDrawBox(null, lightColorScheme()) as Element.Shape

            assertEquals(ShapeType.LINE, element.shapeType)
            assertEquals(expectedPoints, element.points)
            assertEquals(figure.strokeWidth.toFloat(), element.strokeWidth)
            assertEquals(0xFFFF0000.toInt(), element.strokeColor.toArgb())
        }
    }

    private fun show(
        snapshot: CanvasSnapshot,
        mode: Mode,
        onEdit: (CanvasEdit) -> Unit,
        onStroke: (List<CanvasPoint>, Float, Long) -> Unit,
    ) {
        val workspace = mockk<WorkspaceFilePort>()
        compose.setContent {
            MaterialTheme {
                CanvasSurface(snapshot, workspace, mode, true, onEdit, onStroke, Modifier.size(260.dp, 240.dp))
            }
        }
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasTestTag("DrawBox canvas")).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
