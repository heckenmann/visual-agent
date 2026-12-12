package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.canvas.svg.SvgImportService
import de.heckenmann.visualagent.model.CanvasMindMapAction
import de.heckenmann.visualagent.model.CanvasMindMapCommand
import de.heckenmann.visualagent.model.CanvasMindMapNodeInput
import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.protocol.CanvasFigureTransform
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CanvasMixedEditingTest {
    private val create = CanvasMindMapCommand(CanvasMindMapAction.CREATE, root = CanvasMindMapNodeInput("Root"))

    @Test
    fun `desktop drag of only the label moves the persisted card`() =
        withCanvasService { service, workspace ->
            val map = service.applyMindMapCommand(create)
            val label = map.figures.last()
            val drag = CanvasFigureTransform(label.index, label.x + 15, label.y + 20, label.width, label.height)
            service.applyEdit(CanvasEdit(map.revision, setOf(label.index), listOf(drag)))
            val restored = InMemoryCanvasService(workspace).snapshot()
            assertEquals(map.figures.first().x + 15, restored.figures.first().x)
            assertEquals(label.y + 20, restored.figures.last().y)
        }

    @Test
    fun `deleting a moved rectangle preserves earlier map`() =
        withCanvasService { service, _ ->
            val map = service.applyMindMapCommand(create)
            val rect = service.drawRect(420.0, 420.0, 40.0, 40.0, "#ff0000", null)
            val moved = service.applyEdit(CanvasEdit(rect.revision, setOf(2), listOf(CanvasFigureTransform(2, 450.0, 420.0, 40.0, 40.0))))
            assertEquals(setOf(0), moved.selectedFigureIndices)
            assertEquals(map.figures, service.deleteSelectedFigures().figures)
        }

    @Test
    fun `card resize and label drag persist until map relayout resets position`() =
        withCanvasService { service, workspace ->
            val map = service.applyMindMapCommand(create)
            val card = map.figures.first()
            service.applyEdit(CanvasEdit(map.revision, setOf(0), listOf(CanvasFigureTransform(0, card.x, card.y, 220.0, 110.0))))
            val moved = service.moveFigure(1, 80.0, 40.0)
            val restored = InMemoryCanvasService(workspace).snapshot()
            assertEquals(moved.figures, restored.figures)
            assertEquals(220.0, restored.figures.first().width)
            assertEquals(110.0, restored.figures.first().height)
            assertEquals(-30.0, restored.figures.first().x)
            val reset = service.applyMindMapCommand(CanvasMindMapCommand(CanvasMindMapAction.RELAYOUT, mapId = map.mindMaps.single().id))
            assertEquals(-110.0, reset.figures.first().x)
        }

    @Test
    fun `export includes negative coordinates and curved line extrema`() =
        withCanvasService { service, _ ->
            val map = service.applyMindMapCommand(create)
            val frame = CanvasCaptureLimits.frame(map)
            assertTrue(frame.dx + map.figures.first().x >= 0)
            assertTrue(frame.dy + map.figures.first().y >= 0)
            val line = CanvasFigureSnapshot(0, "line", 100.0, 560.0, 300.0, 0.0, bend = CanvasPoint(0.0, 200.0))
            assertTrue(CanvasCaptureLimits.dimensions(map.copy(figures = listOf(line))).second > 660)
        }

    @Test
    fun `SVG circle outline appears in PNG`() =
        withCanvasService { service, _ ->
            val svg = "<svg viewBox='0 0 100 100'><circle cx='50' cy='50' r='30' fill='none' stroke='red' stroke-width='3'/></svg>"
            service.importFigures(SvgImportService().importSvg(svg, targetWidth = 100.0, targetHeight = 100.0).figures)
            Image.makeFromEncoded(service.captureImage("png").bytes).use { image ->
                Bitmap.makeFromImage(image).use { bitmap -> assertEquals(0xFFFF0000.toInt(), bitmap.getColor(50, 20)) }
            }
        }
}
