package de.heckenmann.visualagent

import de.heckenmann.visualagent.server.VisualAgentGrpcServer
import org.junit.jupiter.api.Test
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ApplicationStartupTest {
    @Test
    fun `application context starts and closes`() {
        val context =
            SpringApplicationBuilder(VisualAgentApplication::class.java)
                .web(WebApplicationType.NONE)
                .properties(
                    "visual-agent.ui.enabled=false",
                    "visual-agent.db.path=jdbc:h2:mem:application-startup",
                    "spring.main.lazy-initialization=true",
                ).run()
        try {
            assertTrue(context.isActive)
            assertEquals("off", context.environment.getProperty("spring.main.banner-mode"))
        } finally {
            context.close()
        }
        assertTrue(!context.isActive)
    }

    @Test
    fun `obsolete server network options do not open a TCP listener`() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { occupied ->
            SpringApplicationBuilder(VisualAgentApplication::class.java)
                .web(WebApplicationType.NONE)
                .properties(
                    "visual-agent.db.path=jdbc:h2:mem:obsolete-network-option",
                    "spring.main.lazy-initialization=true",
                ).run(
                    "--visualagent.server.port=${occupied.localPort}",
                    "--visualagent.server.bind-address=${occupied.inetAddress.hostAddress}",
                    "--visualagent.server.in-process-name=obsolete-network-option",
                ).use { context ->
                    assertTrue(context.getBean(VisualAgentGrpcServer::class.java).isReady())
                }
        }
    }
}
