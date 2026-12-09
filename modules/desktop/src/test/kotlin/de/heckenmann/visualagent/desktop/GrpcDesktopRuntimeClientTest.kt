package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.ApplicationInformation
import de.heckenmann.visualagent.protocol.ApplicationPort
import de.heckenmann.visualagent.protocol.LifecycleState
import de.heckenmann.visualagent.server.GrpcDesktopRuntimeService
import de.heckenmann.visualagent.server.VisualAgentGrpcServer
import de.heckenmann.visualagent.server.VisualAgentGrpcSessionService
import io.grpc.Status
import io.grpc.StatusRuntimeException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Covers lifecycle actions across the in-process transport and after disconnect. */
class GrpcDesktopRuntimeClientTest {
    @Test
    fun `desktop runtime operations do not use the direct bridge`() =
        runBlocking {
            val serverPort = mockk<ApplicationPort>(relaxed = true)
            val state = LifecycleState()
            val info = ApplicationInformation("1.2.3", "Runtime", "27", "OS", "1", "arch")
            every { serverPort.lifecycle } returns state
            every { serverPort.applicationInformation.current() } returns info

            VisualAgentGrpcServer(
                sessionService = VisualAgentGrpcSessionService(mockk()),
                inProcessName = UUID.randomUUID().toString(),
                port = 0,
                certificateChain = "",
                privateKey = "",
                desktopServices =
                    listOf(
                        GrpcDesktopRuntimeService(serverPort),
                    ),
            ).use { server ->
                server.start()
                val client =
                    LocalApplicationConnection(server.inProcessServerName()).use {
                        it.awaitReady()
                        it.application.also { application ->
                            assertFalse(application.lifecycle.closing)
                            assertEquals(info, application.applicationInformation.current())
                            application.lifecycle.beginShutdown()
                            assertTrue(application.lifecycle.closing)
                            application.cancelActiveWork()
                        }
                    }
                assertTrue(state.closing)
                val failure = assertFailsWith<StatusRuntimeException> { client.cancelActiveWork() }
                assertEquals(Status.Code.UNAVAILABLE, failure.status.code)
                verify(exactly = 1) { serverPort.cancelActiveWork() }
            }
        }
}
