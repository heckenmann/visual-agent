package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.ActivityPort
import de.heckenmann.visualagent.protocol.AgentActivity
import de.heckenmann.visualagent.protocol.AgentActivityPhase
import de.heckenmann.visualagent.protocol.DownloadActivity
import de.heckenmann.visualagent.protocol.DownloadActivityStatus
import de.heckenmann.visualagent.protocol.ToolActivity
import de.heckenmann.visualagent.protocol.ToolActivityPhase
import de.heckenmann.visualagent.server.GrpcDesktopActivityService
import de.heckenmann.visualagent.server.VisualAgentGrpcServer
import de.heckenmann.visualagent.server.VisualAgentGrpcSessionService
import io.grpc.StatusRuntimeException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Checks delivery and ownership of the local activity subscriptions. */
class GrpcDesktopActivityClientTest {
    @Test
    fun `desktop activity subscriptions and cancellation cannot reach the direct bridge`() =
        runBlocking {
            val serverActivity = mockk<ActivityPort>()
            val tool = ToolActivity("tool", requestId = "request", phase = ToolActivityPhase.STARTED, executionId = "execution")
            val agent = AgentActivity("agent", AgentActivityPhase.STARTED)
            val download = DownloadActivity("download", "file", DownloadActivityStatus.PAUSED, downloadedBytes = 42)
            val toolStream = EventProbe<ToolActivity>()
            val agentStream = EventProbe<AgentActivity>()
            val downloadStream = EventProbe<DownloadActivity>()
            every { serverActivity.addToolListener(any()) } answers { toolStream.register(firstArg()) }
            every { serverActivity.addAgentListener(any()) } answers { agentStream.register(firstArg()) }
            every { serverActivity.addDownloadListener(any()) } answers { downloadStream.register(firstArg()) }
            every { serverActivity.activeToolActivities() } returns listOf(tool)
            every { serverActivity.cancelToolExecution("execution", "request") } returns true
            every { serverActivity.cancelToolExecution("other", null) } returns false

            VisualAgentGrpcServer(
                sessionService = VisualAgentGrpcSessionService(mockk()),
                inProcessName = UUID.randomUUID().toString(),
                port = 0,
                certificateChain = "",
                privateKey = "",
                desktopServices =
                    listOf(
                        GrpcDesktopActivityService(serverActivity),
                    ),
            ).use { server ->
                server.start()
                val ui =
                    LocalApplicationConnection(server.inProcessServerName()).use {
                        it.awaitReady()
                        val port = it.application.activity
                        port.addToolListener(toolStream::receive).use { toolStream.verifyDelivery(tool) }
                        port.addAgentListener(agentStream::receive).use { agentStream.verifyDelivery(agent) }
                        port.addDownloadListener(downloadStream::receive).use { downloadStream.verifyDelivery(download) }
                        toolStream.verifyClosed()
                        agentStream.verifyClosed()
                        downloadStream.verifyClosed()
                        assertEquals(listOf(tool), port.activeToolActivities())
                        assertTrue(port.cancelToolExecution("execution", "request"))
                        assertEquals(false, port.cancelToolExecution("other", null))
                        port
                    }
                assertFailsWith<StatusRuntimeException> { ui.cancelToolExecution("execution", "request") }
                verify(exactly = 1) { serverActivity.cancelToolExecution("execution", "request") }
            }
        }

    private class EventProbe<T> {
        private val publisher = CompletableFuture<(T) -> Unit>()
        private val received = CompletableFuture<T>()
        private val closed = CompletableFuture<Unit>()

        fun register(callback: (T) -> Unit): AutoCloseable {
            publisher.complete(callback)
            return AutoCloseable { closed.complete(Unit) }
        }

        fun receive(event: T) {
            received.complete(event)
        }

        fun verifyDelivery(event: T) {
            publisher.get(3, TimeUnit.SECONDS)(event)
            assertEquals(event, received.get(3, TimeUnit.SECONDS))
        }

        fun verifyClosed() {
            closed.get(3, TimeUnit.SECONDS)
        }
    }
}
