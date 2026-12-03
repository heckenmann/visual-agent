package de.heckenmann.visualagent.agent

import de.heckenmann.visualagent.VisualAgentApplication
import de.heckenmann.visualagent.agent.config.AgentToolConfigService
import de.heckenmann.visualagent.agent.provider.ProviderToolCallbacks
import de.heckenmann.visualagent.agent.tools.TerminalHost
import de.heckenmann.visualagent.agent.tools.TerminalSandboxLauncher
import de.heckenmann.visualagent.agent.tools.TerminalSandboxRequest
import de.heckenmann.visualagent.knowledge.PreferenceStore
import de.heckenmann.visualagent.server.SpringApplicationPort
import de.heckenmann.visualagent.workspace.WorkspaceFileService
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.junit.jupiter.api.io.TempDir
import org.springframework.ai.tool.ToolCallback
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@EnabledIfEnvironmentVariable(named = "VISUAL_AGENT_TEST_BUBBLEWRAP", matches = "true")
class TerminalConsentIntegrationTest {
    @TempDir
    lateinit var temporaryDirectory: Path

    @Test
    fun `server consent exposes shell scripts and revocation stops and blocks execution`() {
        SpringApplicationBuilder(VisualAgentApplication::class.java)
            .web(WebApplicationType.NONE)
            .properties(
                "visual-agent.ui.enabled=false",
                "visual-agent.db.path=$temporaryDirectory/terminal",
                "spring.main.lazy-initialization=true",
            ).run()
            .use { context ->
                val port = assertNotNull(context.getBean(SpringApplicationPort::class.java).serverTerminalConsent)
                val config = context.getBean(AgentToolConfigService::class.java)
                val callbacks = context.getBean(ProviderToolCallbacks::class.java)
                val preferences = context.getBean(PreferenceStore::class.java)
                preferences.setPreference("tools.disabled.global", "terminal")
                val workspace = context.getBean(WorkspaceFileService::class.java).workspaceRoot()
                val workingDirectory = Files.createDirectory(workspace.resolve("nested directory"))

                assertTrue(port.snapshot().canEnable)
                assertFalse(port.snapshot().enabled)
                assertNull(terminalCallback(callbacks, config))

                assertTrue(port.setEnabled(true).enabled)
                val terminal = assertNotNull(terminalCallback(callbacks, config))
                val script =
                    """
                    set -eu
                    normalize() { tr '[:lower:]' '[:upper:]'; }
                    cat <<'TEXT' | sort | normalize > result.txt
                    beta
                    alpha
                    TEXT
                    pwd
                    printf '<%s>\n' "$(cat result.txt)"
                    """.trimIndent()
                val completed = Json.parseToJsonElement(terminal.call(commandInput(script, "nested directory"))).jsonObject
                assertEquals("true", completed.getValue("success").jsonPrimitive.content)
                assertEquals(
                    "Target: server\nExit code: 0\n/workspace/nested directory\n<ALPHA\nBETA>\n",
                    completed.getValue("data").jsonPrimitive.content,
                )
                assertEquals("ALPHA\nBETA\n", Files.readString(workingDirectory.resolve("result.txt")))

                val unsuccessful = Json.parseToJsonElement(terminal.call(commandInput("printf expected-output; exit 23"))).jsonObject
                assertEquals("false", unsuccessful.getValue("success").jsonPrimitive.content)
                assertContains(unsuccessful.getValue("data").jsonPrimitive.content, "Exit code: 23\nexpected-output")

                val launcher = context.getBean(TerminalSandboxLauncher::class.java)
                val running = TerminalSandboxRequest(TerminalHost.SERVER, "sleep 30 & printf 'ready\\n'; wait", null, null)
                val execution = assertNotNull(launcher.launch(running, emptyMap()))
                execution.output.bufferedReader().use { output ->
                    try {
                        assertEquals("ready", CompletableFuture.supplyAsync(output::readLine).get(5, TimeUnit.SECONDS))
                        assertFalse(port.setEnabled(false).enabled)
                        val exitCode = CompletableFuture.supplyAsync(execution::awaitExit).get(5, TimeUnit.SECONDS)
                        assertNotEquals(0, exitCode)
                    } finally {
                        execution.cancel()
                    }
                }

                assertNull(terminalCallback(callbacks, config))
                val denied = Json.parseToJsonElement(terminal.call(commandInput("touch denied-after-revocation"))).jsonObject
                assertEquals("false", denied.getValue("success").jsonPrimitive.content)
                assertContains(
                    denied
                        .getValue("error")
                        .jsonObject
                        .getValue("message")
                        .jsonPrimitive.content,
                    "SANDBOX_UNAVAILABLE",
                )
                assertFalse(Files.exists(workspace.resolve("denied-after-revocation")))
            }
    }

    private fun terminalCallback(
        callbacks: ProviderToolCallbacks,
        config: AgentToolConfigService,
    ): ToolCallback? =
        callbacks
            .functionCallbacks(config.mainAgentTools(), mapOf("agent" to "main"))
            .singleOrNull { it.toolDefinition.name() == "terminal" }

    private fun commandInput(
        command: String,
        workingDirectory: String? = null,
    ): String =
        buildJsonObject {
            put("target", "server")
            put("command", command)
            workingDirectory?.let { put("workingDirectory", it) }
        }.toString()
}
