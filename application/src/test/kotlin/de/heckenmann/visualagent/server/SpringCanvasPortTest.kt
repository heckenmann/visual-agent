package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.canvas.CanvasOperations
import de.heckenmann.visualagent.protocol.CanvasPoint
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import de.heckenmann.visualagent.canvas.CanvasFigureSnapshot as ApplicationCanvasFigureSnapshot
import de.heckenmann.visualagent.canvas.CanvasPoint as ApplicationCanvasPoint
import de.heckenmann.visualagent.canvas.CanvasSnapshot as ApplicationCanvasSnapshot

class SpringCanvasPortTest {
    @Test
    fun `snapshot preserves line endpoints across the protocol boundary`() {
        val points = listOf(ApplicationCanvasPoint(25.0, 0.0), ApplicationCanvasPoint(0.0, 40.0))
        val canvasOperations = mockk<CanvasOperations>()
        every { canvasOperations.snapshot() } returns
            ApplicationCanvasSnapshot(
                revision = 1,
                figureCount = 1,
                zoomPercent = 100,
                gridVisible = true,
                figures =
                    listOf(
                        ApplicationCanvasFigureSnapshot(
                            index = 0,
                            type = "line",
                            x = 10.0,
                            y = 20.0,
                            width = 25.0,
                            height = 40.0,
                            color = "#ffffff",
                            points = points,
                        ),
                    ),
            )

        val line = SpringCanvasPort(canvasOperations).snapshot().figures.single()

        assertEquals(points.map { CanvasPoint(it.x, it.y) }, line.points)
    }
}
