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
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Exercises the selected JavaScript tool through the real desktop settings and provider callback. */
class MainAgentJavaScriptIntegrationTest {
    @TempDir
    lateinit var directory: Path

    @Test
    fun `user opt-in runs JavaScript and still enforces the request tool allowlist`() {
        assertEquals(27, Runtime.version().feature())
        SpringApplicationBuilder(VisualAgentApplication::class.java)
            .web(WebApplicationType.NONE)
            .properties(
                "visual-agent.ui.enabled=false",
                "visual-agent.db.path=$directory/database",
                "spring.main.lazy-initialization=true",
            ).run()
            .use { context ->
                val settings = context.getBean(SpringAgentPort::class.java)
                val config = context.getBean(AgentToolConfigService::class.java)
                val provider = context.getBean(ProviderToolCallbacks::class.java)
                val globalBefore = config.disabledToolIds()

                fun callbacks() = provider.functionCallbacks(config.mainAgentTools(), mapOf("agent" to "main"))

                fun execute(source: String): String = callbacks().single { it.toolDefinition.name() == "javascript_execute" }.call(source)

                assertFalse(callbacks().any { it.toolDefinition.name() == "javascript_execute" })
                settings.setMainAgentTool("javascript:execute", true)

                val arithmetic = execute("""{"source":"return 21 * 2;"}""")
                assertTrue(success(arithmetic), arithmetic)
                assertTrue(arithmetic.contains("42"), arithmetic)

                val source = """{"source":"const result = await tools.call('manual', {action:'list'}); return result.success;"}"""
                assertTrue(success(execute(source)))
                settings.setMainAgentTool("manual", false)
                val denied = execute(source)
                assertFalse(success(denied), denied)
                assertTrue(denied.contains("TOOL_ACCESS"), denied)

                settings.setMainAgentTool("javascript:execute", false)
                assertFalse(callbacks().any { it.toolDefinition.name() == "javascript_execute" })
                assertEquals(globalBefore, config.disabledToolIds())
            }
    }

    private fun success(output: String): Boolean =
        Json
            .parseToJsonElement(output)
            .jsonObject
            .getValue("success")
            .jsonPrimitive.boolean
}
