package de.heckenmann.visualagent.agent

import de.heckenmann.visualagent.VisualAgentApplication
import de.heckenmann.visualagent.agent.config.AgentToolConfigService
import de.heckenmann.visualagent.agent.provider.ProviderToolCallbacks
import de.heckenmann.visualagent.server.SpringAgentPort
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import java.nio.file.Path
import java.time.Duration
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Covers persisted per-agent selection through the real desktop-facing port. */
class MainAgentToolRestartIntegrationTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `desktop deselection survives a restart and prevents native invocation until re-enabled`() {
        start().use { context ->
            val settings = context.getBean(SpringAgentPort::class.java)
            assertTrue(settings.mainAgentTools().single { it.definition.id == "manual" }.selected)
            settings.setMainAgentTool("manual", false)
        }

        start().use { context ->
            val settings = context.getBean(SpringAgentPort::class.java)
            val config = context.getBean(AgentToolConfigService::class.java)
            val provider = context.getBean(ProviderToolCallbacks::class.java)
            val globalBefore = config.disabledToolIds()
            val request = mapOf("agent" to "main")

            fun callbacks() = provider.functionCallbacks(config.mainAgentTools(), request)
            assertFalse(settings.mainAgentTools().single { it.definition.id == "manual" }.selected)
            assertFalse(callbacks().any { it.toolDefinition.name() == "manual" })
            val round =
                assertNotNull(
                    provider
                        .executeToolCallRound(
                            listOf(ProviderToolCall("manual-test", "function", "manual", """{"action":"list"}""")),
                            0,
                            null,
                            callbacks().map { it.toolDefinition.name() }.toSet(),
                            request + ("enabledTools" to config.mainAgentTools().map { it.value }.toSet()),
                        ),
                )
            val rejected = assertNotNull(round.block(Duration.ofSeconds(5))).single()
            assertFalse(
                Json
                    .parseToJsonElement(rejected)
                    .jsonObject
                    .getValue("success")
                    .jsonPrimitive.boolean,
            )

            settings.setMainAgentTool("manual", true)
            val manual = callbacks().single { it.toolDefinition.name() == "manual" }
            val result = manual.call("""{"action":"show","topic":"markdown"}""")
            assertTrue(
                Json
                    .parseToJsonElement(result)
                    .jsonObject
                    .getValue("success")
                    .jsonPrimitive.boolean,
            )
            assertTrue(result.contains("Markdown Quick Reference"))
            assertTrue(config.disabledToolIds() == globalBefore)
        }
    }

    private fun start() =
        SpringApplicationBuilder(VisualAgentApplication::class.java)
            .web(WebApplicationType.NONE)
            .properties(
                "visual-agent.ui.enabled=false",
                "visual-agent.db.path=$directory/database",
                "spring.main.lazy-initialization=true",
            ).run()
}
