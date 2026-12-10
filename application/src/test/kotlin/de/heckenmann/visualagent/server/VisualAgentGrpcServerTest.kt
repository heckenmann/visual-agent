package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.protocol.ConversationPort
import io.mockk.mockk
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Verifies lifecycle ownership of the embedded in-process server. */
class VisualAgentGrpcServerTest {
    private val server =
        VisualAgentGrpcServer(
            VisualAgentGrpcSessionService(mockk<ConversationPort>(relaxed = true)),
            "test-visual-agent",
        )

    @AfterTest
    fun closeServer() {
        server.close()
    }

    @Test
    fun `in process endpoint becomes ready and closes cleanly`() {
        assertFalse(server.isReady())

        server.start()
        server.start()

        assertTrue(server.isReady())
        assertFalse(server.inProcessServerName().isBlank())
        server.close()
        assertFalse(server.isReady())
    }
}
