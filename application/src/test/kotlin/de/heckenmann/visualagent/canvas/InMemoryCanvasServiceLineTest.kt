package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.protocol.CanvasFigureTransform
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import de.heckenmann.visualagent.protocol.CanvasPoint as ProtocolCanvasPoint

class InMemoryCanvasServiceLineTest {
    @Test
    fun `line endpoints survive restart and named document save and reopen in every orientation`() =
        withCanvasService { service, workspace ->
            val createdLines =
                listOf(
                    service.drawLine(20.0, 30.0, 45.0, 55.0, "#fff", 3.0).figures.last(),
                    service.drawLine(70.0, 55.0, 95.0, 30.0, "#fff", 3.0).figures.last(),
                    service.drawLine(120.0, 30.0, 95.0, 55.0, "#fff", 3.0).figures.last(),
                    service.drawLine(145.0, 30.0, 120.0, 30.0, "#fff", 3.0).figures.last(),
                    service.drawLine(170.0, 55.0, 170.0, 30.0, "#fff", 3.0).figures.last(),
                )
            val edited =
                service.applyEdit(
                    CanvasEdit(
                        revision = service.snapshot().revision,
                        selection = setOf(1),
                        transforms =
                            listOf(
                                CanvasFigureTransform(
                                    index = 1,
                                    x = 70.0,
                                    y = 30.0,
                                    width = 25.0,
                                    height = 25.0,
                                    points = listOf(ProtocolCanvasPoint(25.0, 0.0), ProtocolCanvasPoint(0.0, 25.0)),
                                ),
                            ),
                    ),
                )
            val lines = edited.figures
            val expectedPoints =
                listOf(
                    listOf(CanvasPoint(0.0, 0.0), CanvasPoint(25.0, 25.0)),
                    listOf(CanvasPoint(25.0, 0.0), CanvasPoint(0.0, 25.0)),
                    listOf(CanvasPoint(25.0, 0.0), CanvasPoint(0.0, 25.0)),
                    listOf(CanvasPoint(25.0, 0.0), CanvasPoint(0.0, 0.0)),
                    listOf(CanvasPoint(0.0, 25.0), CanvasPoint(0.0, 0.0)),
                )

            assertEquals(createdLines.first().points, lines.first().points)
            assertEquals(expectedPoints[1], lines[1].points)
            assertEquals(expectedPoints, lines.map { it.points })
            assertEquals(listOf(25.0, 25.0, 25.0, 25.0, 0.0), lines.map { it.width })
            assertEquals(listOf(25.0, 25.0, 25.0, 0.0, 25.0), lines.map { it.height })
            assertEquals(lines, InMemoryCanvasService(workspace).snapshot().figures)

            val document = service.saveDocument("segments")
            service.clear()
            val reopened = service.openDocument(document.id, null).figures
            assertEquals(lines, reopened)
            assertEquals(expectedPoints, reopened.map { it.points })
        }
}
