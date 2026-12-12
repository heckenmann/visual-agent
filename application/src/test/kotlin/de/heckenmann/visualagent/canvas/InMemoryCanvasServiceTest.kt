package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.error.CanvasOperationException
import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.protocol.CanvasFigureTransform
import de.heckenmann.visualagent.workspace.WorkspaceFilePaths
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class InMemoryCanvasServiceTest {
    @Test
    fun `draw operations append figure snapshots in draw order`() =
        withCanvasService { service, _ ->
            service.drawText("Hello", x = 10.0, y = 20.0, color = "#fff")
            service.drawRect(x = 30.0, y = 40.0, width = 120.0, height = 80.0, fillColor = "#000", strokeColor = null)
            service.drawLine(x1 = 5.0, y1 = 8.0, x2 = 25.0, y2 = 18.0, color = "#f00", width = 3.0)
            service.drawCircle(centerX = 100.0, centerY = 90.0, radius = 12.0, fillColor = "#0f0")
            service.insertImage("/tmp/example.png")

            val snapshot = service.snapshot()

            assertEquals(5, snapshot.figureCount)
            assertEquals(listOf("text", "rectangle", "line", "circle", "image"), snapshot.figures.map { it.type })
            assertEquals(listOf(0, 1, 2, 3, 4), snapshot.figures.map { it.index })
            assertEquals(setOf(4), snapshot.selectedFigureIndices)
            assertEquals(88.0, snapshot.figures[3].x)
            assertEquals(24.0, snapshot.figures[3].width)
            assertEquals("#0f0", snapshot.figures[3].color)
        }

    @Test
    fun `rectangle fill and stroke colors survive default document restoration`() =
        withCanvasService { service, workspace ->
            val created = service.drawRect(25.0, 30.0, 40.0, 32.0, "#ffff00", "#0000ff").figures.single()

            val restored = InMemoryCanvasService(workspace).snapshot().figures.single()

            assertEquals("#ffff00", created.color)
            assertEquals("#0000ff", created.strokeColor)
            assertEquals(created, restored)
        }

    @Test
    fun `circle fill color survives default document restoration`() =
        withCanvasService { service, workspace ->
            val created = service.drawCircle(45.0, 50.0, 18.0, "#00ff00").figures.single()

            val restored = InMemoryCanvasService(workspace).snapshot().figures.single()

            assertEquals("circle", created.type)
            assertEquals("#00ff00", created.color)
            assertEquals(created, restored)
        }

    @Test
    fun `SVG import appends and selects all figures in one persisted mutation`() =
        withCanvasService { service, workspace ->
            service.drawText("existing", 1.0, 2.0, "#000000")
            val revisionBeforeImport = service.snapshot().revision
            val imported =
                listOf(
                    CanvasFigureSnapshot(0, "rectangle", 10.0, 10.0, 20.0, 15.0),
                    CanvasFigureSnapshot(
                        1,
                        "stroke",
                        40.0,
                        40.0,
                        10.0,
                        10.0,
                        points = listOf(CanvasPoint(0.0, 0.0), CanvasPoint(10.0, 10.0)),
                    ),
                )

            val snapshot = service.importFigures(imported)
            val restored = InMemoryCanvasService(workspace).snapshot()

            assertEquals(revisionBeforeImport + 1, snapshot.revision)
            assertEquals(setOf(1, 2), snapshot.selectedFigureIndices)
            assertEquals(listOf(0, 1, 2), snapshot.figures.map { it.index })
            assertEquals(snapshot.figures, restored.figures)
        }

    @Test
    fun `desktop transforms persist together and stale edits cannot target reindexed figures`() =
        withCanvasService { service, workspace ->
            service.drawCircle(20.0, 20.0, 10.0, "#00ff00")
            val before = service.drawRect(25.0, 30.0, 40.0, 40.0, "#ffff00", "#0000ff")
            val edit =
                CanvasEdit(
                    revision = before.revision,
                    selection = setOf(0, 1),
                    transforms =
                        listOf(
                            CanvasFigureTransform(0, 30.0, 40.0, 20.0, 20.0),
                            CanvasFigureTransform(1, 45.0, 60.0, 40.0, 40.0, rotation = 20.0),
                        ),
                )
            val updated = service.applyEdit(edit)
            val restored = InMemoryCanvasService(workspace).snapshot()
            assertEquals(setOf(0, 1), updated.selectedFigureIndices)
            assertEquals(updated.figures, restored.figures)
            assertEquals("#0000ff", restored.figures.last().strokeColor)
            assertEquals(20.0, restored.figures.last().rotation)

            val removed = service.applyEdit(CanvasEdit(updated.revision, setOf(0), deleteSelection = true))
            assertEquals(0, removed.figures.single().index)
            assertFailsWith<CanvasOperationException> { service.applyEdit(edit) }
            assertEquals(removed, service.snapshot())
        }

    @Test
    fun `clear removes all figures and keeps view state stable`() =
        withCanvasService { service, _ ->
            service.drawText("Hello", x = 1.0, y = 2.0, color = "#fff")

            val snapshot = service.clear()

            assertEquals(0, snapshot.figureCount)
            assertEquals(100, snapshot.zoomPercent)
            assertTrue(snapshot.gridVisible)
            assertEquals(emptySet<Int>(), snapshot.selectedFigureIndices)
        }

    @Test
    fun `selection move resize and delete update one figure`() =
        withCanvasService { service, _ ->
            service.drawRect(x = 30.0, y = 40.0, width = 120.0, height = 80.0, fillColor = "#000", strokeColor = null)
            service.drawCircle(centerX = 220.0, centerY = 100.0, radius = 20.0, fillColor = "#0f0")

            val selected = service.selectAt(35.0, 45.0)
            val moved = service.moveFigure(0, deltaX = 10.0, deltaY = 12.0)
            val resized = service.resizeFigure(0, width = 90.0, height = 70.0)
            val deleted = service.deleteSelectedFigures()

            assertEquals(setOf(0), selected.selectedFigureIndices)
            assertEquals(40.0, moved.figures[0].x)
            assertEquals(52.0, moved.figures[0].y)
            assertEquals(90.0, resized.figures[0].width)
            assertEquals(70.0, resized.figures[0].height)
            assertEquals(1, deleted.figureCount)
            assertEquals(0, deleted.figures.single().index)
            assertEquals("circle", deleted.figures.single().type)
        }

    @Test
    fun `multi-selection deletes all selected figures`() =
        withCanvasService { service, _ ->
            service.drawRect(x = 30.0, y = 40.0, width = 120.0, height = 80.0, fillColor = "#000", strokeColor = null)
            service.drawCircle(centerX = 220.0, centerY = 100.0, radius = 20.0, fillColor = "#0f0")
            service.drawText("Hello", x = 10.0, y = 20.0, color = "#fff")

            service.selectFigures(setOf(0, 2))
            val deleted = service.deleteSelectedFigures()

            assertEquals(1, deleted.figureCount)
            assertEquals("circle", deleted.figures.single().type)
            assertEquals(emptySet<Int>(), deleted.selectedFigureIndices)
        }

    @Test
    fun `capture image renders current canvas as png`() =
        withCanvasService { service, _ ->
            service.drawRect(x = 30.0, y = 40.0, width = 120.0, height = 80.0, fillColor = "#000", strokeColor = null)

            val image = service.captureImage("png")

            assertEquals("png", image.format)
            assertEquals("image/png", image.mimeType)
            assertEquals(800, image.width)
            assertEquals(600, image.height)
            val pngSignature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
            assertTrue(
                image.bytes
                    .take(8)
                    .toByteArray()
                    .contentEquals(pngSignature),
            )
            assertTrue(image.bytes.size > 100)
        }

    @Test
    fun `canvas state is restored from default workspace document`() =
        withCanvasService { service, workspace ->
            service.drawRect(x = 30.0, y = 40.0, width = 120.0, height = 80.0, fillColor = "#000", strokeColor = null)

            val restored = InMemoryCanvasService(workspace).snapshot()

            assertEquals(1, restored.figureCount)
            assertEquals("rectangle", restored.figures.single().type)
        }

    @Test
    fun `save and open document round-trip editable canvas files`() =
        withCanvasService { service, workspace ->
            service.drawCircle(centerX = 50.0, centerY = 60.0, radius = 10.0, fillColor = "#0f0")
            val saved = service.saveDocument("diagram")
            service.clear()

            val opened = service.openDocument(saved.id, null)

            assertEquals(WorkspaceFilePaths.CANVAS_MIME_TYPE, saved.mimeType)
            assertTrue(saved.relativePath.endsWith(".canvas"))
            assertEquals(1, opened.figureCount)
            assertEquals("circle", opened.figures.single().type)
            assertEquals(opened.figureCount, InMemoryCanvasService(workspace).snapshot().figureCount)
        }

    @Test
    fun `capture rejects unsupported image formats`() =
        withCanvasService { service, _ ->
            assertFailsWith<IllegalArgumentException> {
                service.captureImage("jpg")
            }
        }

    @Test
    fun `drawStroke requires at least two distinct points`() =
        withCanvasService { service, _ ->
            val point = CanvasPoint(0.0, 0.0)
            listOf(listOf(point), listOf(point, point)).forEach { points ->
                val failure =
                    assertFailsWith<CanvasOperationException> {
                        service.drawStroke(points, color = "#fff", width = 2.0)
                    }
                assertEquals("Invalid freehand stroke", failure.summary)
                assertEquals("A freehand stroke requires at least two distinct points.", failure.detail)
            }
        }

    @Test
    fun `drawStroke normalizes and stores points relative to bounding box`() =
        withCanvasService { service, _ ->
            val points =
                listOf(
                    CanvasPoint(10.0, 10.0),
                    CanvasPoint(10.0, 10.0),
                    CanvasPoint(30.0, 25.0),
                )

            val snapshot = service.drawStroke(points, color = "#F8F8F2", width = 2.0)

            val figure = snapshot.figures.single()
            assertEquals("stroke", figure.type)
            assertEquals(10.0, figure.x)
            assertEquals(10.0, figure.y)
            assertEquals(20.0, figure.width)
            assertEquals(15.0, figure.height)
            assertEquals(listOf(CanvasPoint(0.0, 0.0), CanvasPoint(20.0, 15.0)), figure.points)
        }

    @Test
    fun `selectAt returns empty selection when no figure contains point`() =
        withCanvasService { service, _ ->
            service.drawRect(x = 0.0, y = 0.0, width = 10.0, height = 10.0, fillColor = "#000", strokeColor = null)

            val snapshot = service.selectAt(100.0, 100.0)

            assertEquals(emptySet<Int>(), snapshot.selectedFigureIndices)
        }

    @Test
    fun `selectFigures filters out out-of-range indices`() =
        withCanvasService { service, _ ->
            service.drawText("A", x = 0.0, y = 0.0, color = "#fff")

            val snapshot = service.selectFigures(setOf(0, 5, -1))

            assertEquals(setOf(0), snapshot.selectedFigureIndices)
        }

    @Test
    fun `moveFigure throws for invalid index`() =
        withCanvasService { service, _ ->
            assertFailsWith<CanvasOperationException> {
                service.moveFigure(5, deltaX = 1.0, deltaY = 1.0)
            }
        }

    @Test
    fun `resizeFigure enforces minimum figure size`() =
        withCanvasService { service, _ ->
            service.drawRect(x = 0.0, y = 0.0, width = 100.0, height = 100.0, fillColor = "#000", strokeColor = null)

            val snapshot = service.resizeFigure(0, width = 2.0, height = 2.0)

            assertEquals(InMemoryCanvasService.MIN_FIGURE_SIZE, snapshot.figures[0].width)
            assertEquals(InMemoryCanvasService.MIN_FIGURE_SIZE, snapshot.figures[0].height)
        }

    @Test
    fun `saveDocument appends canvas extension to blank name`() =
        withCanvasService { service, workspace ->
            service.drawText("A", x = 0.0, y = 0.0, color = "#fff")

            val saved = service.saveDocument("")

            assertTrue(saved.relativePath.endsWith("/${InMemoryCanvasService.DEFAULT_EXPLICIT_DOCUMENT_NAME}"))
            assertEquals(WorkspaceFilePaths.CANVAS_MIME_TYPE, saved.mimeType)
        }

    @Test
    fun `openDocument resolves by path when id is null`() =
        withCanvasService { service, _ ->
            service.drawCircle(centerX = 5.0, centerY = 5.0, radius = 3.0, fillColor = "#0f0")
            val saved = service.saveDocument("round")
            service.clear()

            val opened = service.openDocument(null, saved.relativePath)

            assertEquals(1, opened.figureCount)
            assertEquals("circle", opened.figures.single().type)
        }

    @Test
    fun `openDocument rejects non-canvas mimetype`() =
        withCanvasService { service, workspace ->
            val textRecord =
                workspace.createManagedFile(
                    directoryName = "canvas",
                    requestedName = "notes.txt",
                    bytes = "hello".toByteArray(Charsets.UTF_8),
                )

            assertFailsWith<CanvasOperationException> {
                service.openDocument(textRecord.id, null)
            }
        }

    @Test
    fun `clear removes persisted default document`() =
        withCanvasService { service, workspace ->
            service.drawText("A", x = 0.0, y = 0.0, color = "#fff")
            service.clear()

            val restored = InMemoryCanvasService(workspace).snapshot()
            assertEquals(0, restored.figureCount)
        }

    @Test
    fun `insertImage stores path as content with default size`() =
        withCanvasService { service, _ ->
            val snapshot = service.insertImage("workspace/example.png")

            val figure = snapshot.figures.single()
            assertEquals("image", figure.type)
            assertEquals("workspace/example.png", figure.content)
            assertEquals(320.0, figure.width)
            assertEquals(240.0, figure.height)
        }
}
