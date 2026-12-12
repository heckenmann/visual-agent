package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.protocol.CanvasImageSnapshot
import de.heckenmann.visualagent.protocol.CanvasPoint
import de.heckenmann.visualagent.protocol.CanvasPort
import de.heckenmann.visualagent.protocol.CanvasSnapshot
import de.heckenmann.visualagent.server.GrpcDesktopCanvasService
import de.heckenmann.visualagent.server.VisualAgentGrpcServer
import de.heckenmann.visualagent.server.VisualAgentGrpcSessionService
import io.grpc.StatusRuntimeException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Checks canvas arguments and binary capture across the same-process boundary. */
class GrpcDesktopCanvasClientTest {
    @Test
    fun `canvas commands and image bytes do not use any direct bridge`() =
        runBlocking {
            val canvas = mockk<CanvasPort>()
            val snapshot = CanvasSnapshot(0, 100, true, figures = emptyList())
            val edit = CanvasEdit(7, setOf(0, 2), deleteSelection = true)
            val points = listOf(CanvasPoint(1.0, 2.0), CanvasPoint(4.0, 7.0))
            val image = CanvasImageSnapshot("png", "image/png", byteArrayOf(0, 42, -1), 100, 50)
            every { canvas.snapshot() } returns snapshot
            every { canvas.drawStroke(points, "black", 2.5, 6L) } returns snapshot
            every { canvas.openDocument(null, "figure.canvas") } returns snapshot
            every { canvas.applyEdit(edit) } returns snapshot.copy(revision = 8)
            every { canvas.captureImage("png") } returns image

            VisualAgentGrpcServer(
                sessionService = VisualAgentGrpcSessionService(mockk()),
                inProcessName = UUID.randomUUID().toString(),
                desktopServices =
                    listOf(
                        GrpcDesktopCanvasService(canvas),
                    ),
            ).use { server ->
                server.start()
                val ui =
                    LocalApplicationConnection(server.inProcessServerName()).use {
                        it.awaitReady()
                        val port = it.application.canvas
                        assertEquals(snapshot, port.snapshot())
                        assertEquals(snapshot, port.drawStroke(points, "black", 2.5, 6L))
                        assertEquals(snapshot, port.openDocument(null, "figure.canvas"))
                        assertEquals(snapshot.copy(revision = 8), port.applyEdit(edit))
                        val received = port.captureImage("png")
                        assertContentEquals(image.bytes, received.bytes)
                        assertEquals(image.format, received.format)
                        assertEquals(image.width, received.width)
                        port
                    }
                assertFailsWith<StatusRuntimeException> { ui.captureImage("png") }
                verify(exactly = 1) { canvas.captureImage("png") }
            }
        }
}
