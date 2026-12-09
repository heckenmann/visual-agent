package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.ConversationPort
import de.heckenmann.visualagent.protocol.LayoutPosition
import de.heckenmann.visualagent.protocol.LayoutSize
import de.heckenmann.visualagent.protocol.LayoutWindowState
import de.heckenmann.visualagent.protocol.WorkspaceLayoutPort
import de.heckenmann.visualagent.protocol.WorkspaceLayoutSnapshot
import de.heckenmann.visualagent.server.GrpcDesktopWorkspaceLayoutService
import de.heckenmann.visualagent.server.VisualAgentGrpcServer
import de.heckenmann.visualagent.server.VisualAgentGrpcSessionService
import io.grpc.Status
import io.grpc.StatusRuntimeException
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Verifies that the presentation reads through gRPC and does not fall back after disconnect. */
class GrpcWorkspaceLayoutPortTest {
    @Test
    fun `desktop loads workspace layout exclusively through the live in-process channel`() =
        runBlocking {
            val persistedLayout =
                WorkspaceLayoutSnapshot(
                    stage = LayoutSize(800.0, 600.0),
                    stagePosition = LayoutPosition(-30.0, 0.0),
                    windows = listOf(LayoutWindowState("files", 2, false, 321.0)),
                )
            val serverLayout = mockk<WorkspaceLayoutPort>(relaxed = true)
            every { serverLayout.report() } returns persistedLayout
            val subscribed = CompletableFuture<Unit>()
            val unsubscribed = CompletableFuture<Unit>()
            val received = CompletableFuture<List<LayoutWindowState>>()
            val callback = slot<(List<LayoutWindowState>) -> Unit>()
            every { serverLayout.addWindowStateListener(capture(callback)) } answers {
                subscribed.complete(Unit)
                AutoCloseable { unsubscribed.complete(Unit) }
            }
            val stage = LayoutSize(900.0, 700.0)
            val desktop = LayoutSize(1440.0, 1000.0)
            val position = LayoutPosition(0.0, -30.0)

            VisualAgentGrpcServer(
                sessionService = VisualAgentGrpcSessionService(mockk<ConversationPort>()),
                inProcessName = UUID.randomUUID().toString(),
                port = 0,
                certificateChain = "",
                privateKey = "",
                desktopServices =
                    listOf(
                        GrpcDesktopWorkspaceLayoutService(serverLayout),
                    ),
            ).use { server ->
                server.start()
                val connection = LocalApplicationConnection(server.inProcessServerName())
                val desktopLayout =
                    connection.use {
                        it.awaitReady()
                        it.application.layout.also { layout ->
                            assertEquals(persistedLayout, layout.report())
                            layout.bind(stage, desktop, persistedLayout.windows)
                            layout.saveStage(stage, position)
                            layout.saveStage(stage)
                            layout.addWindowStateListener { states -> received.complete(states) }.use {
                                subscribed.get(3, TimeUnit.SECONDS)
                                callback.captured(persistedLayout.windows)
                                assertEquals(persistedLayout.windows, received.get(3, TimeUnit.SECONDS))
                                layout.applyWindowStates(persistedLayout.windows, notifyListeners = false)
                            }
                            unsubscribed.get(3, TimeUnit.SECONDS)
                        }
                    }
                val failure = assertFailsWith<StatusRuntimeException> { desktopLayout.report() }
                assertEquals(Status.Code.UNAVAILABLE, failure.status.code)
                assertFailsWith<StatusRuntimeException> { desktopLayout.saveStage(stage) }
                verify(exactly = 1) { serverLayout.report() }
                verify(exactly = 1) { serverLayout.bind(stage, desktop, persistedLayout.windows) }
                verify(exactly = 1) { serverLayout.saveStage(stage, position) }
                verify(exactly = 1) { serverLayout.saveStage(stage, null) }
                verify(exactly = 1) { serverLayout.applyWindowStates(persistedLayout.windows, false) }
            }
        }
}
