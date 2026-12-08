package de.heckenmann.visualagent.agent.tools

import de.heckenmann.visualagent.agent.tools.api.AnnotatedToolInput
import de.heckenmann.visualagent.agent.tools.api.ToolDefinition
import de.heckenmann.visualagent.agent.tools.api.ToolId
import de.heckenmann.visualagent.agent.tools.api.ToolInputAdditionalProperties
import de.heckenmann.visualagent.agent.tools.api.ToolInputContract
import de.heckenmann.visualagent.agent.tools.api.ToolInputField
import de.heckenmann.visualagent.agent.tools.api.ToolResult
import de.heckenmann.visualagent.agent.tools.api.ToolSettingsPort
import de.heckenmann.visualagent.agent.tools.api.ToolSettingsUpdate
import java.net.URI

/** Tool that exposes safe application/session settings to the model. */
@AgentTool
class SettingsTool(
    private val settings: ToolSettingsPort,
) : VisualAgentTool {
    override val definition =
        ToolDefinition(
            id = ToolId("ui"),
            name = ToolId("ui").toFunctionName(),
            description =
                "Read or update Visual Agent UI settings. Actions: get, set. " +
                    "Input: {\"action\":\"get|set\",\"fontSize\":14,\"uiScalePercent\":125,\"provider\":\"ollama\"," +
                    "\"model\":\"llama3\"}. " +
                    "Font size range: 10-24. API keys are reported as configured/not configured only.",
            input = settingsToolInput,
        )

    override fun execute(
        inputJson: String,
        context: Map<String, Any>,
    ): ToolResult {
        val input = parseObject(inputJson)
        when (input.string("action") ?: settingsToolInput.default("action")) {
            "set" -> {
                settings.update(
                    ToolSettingsUpdate(
                        fontSize = input.int("fontSize")?.coerceIn(10, 24),
                        provider = input.string("provider"),
                        model = input.string("model"),
                        openAiBaseUrl = input.string("openAiBaseUrl"),
                        uiScalePercent =
                            input.int("uiScalePercent")?.let { percent ->
                                percent.takeIf { it == 0 } ?: percent.coerceIn(50, 200)
                            },
                    ),
                )
            }
            "get" -> Unit
            else -> return failure("ui", "Unsupported ui action")
        }
        val current = settings.read()
        return success(
            "ui",
            """
            Current UI Settings:
              Font size: ${current.fontSize}px
              Provider: ${current.provider}
              Model: ${current.model}
              OpenAI Base URL: ${current.openAiBaseUrl}
              OpenAI API key configured: ${current.openAiApiKeyConfigured}
              UI scale: ${current.uiScalePercent?.let { "$it%" } ?: "Automatic"}
            Font size range: 10-24. UI scale range: 50-200; use 0 for automatic scaling.
            """.trimIndent(),
        )
    }
}

/** Tool that summarizes request metadata, workspace state, and provider selection. */
@AgentTool
class ContextTool(
    private val settings: ToolSettingsPort,
    private val runtimeDiagnostics: RuntimeDiagnosticsProvider,
) : VisualAgentTool {
    override val definition =
        ToolDefinition(
            id = ToolId("context"),
            name = ToolId("context").toFunctionName(),
            description =
                "Return current model, session, agent, workspace, and enabled tool context. " +
                    "No input parameters required. " +
                    "Input: {}.",
            input = emptyOpenToolInput,
        )

    override fun execute(
        inputJson: String,
        context: Map<String, Any>,
    ): ToolResult =
        success(
            "context",
            buildString {
                appendLine("For workspace access, consult the available function schema for its authorized-root operation.")
                val current = settings.read()
                appendLine("Provider: ${current.provider}")
                appendLine("Model: ${current.model}")
                appendLine("OpenAI Base URL: ${current.openAiBaseUrl.sanitizedEndpoint()}")
                appendLine("OpenAI API key configured: ${current.openAiApiKeyConfigured}")
                appendLine(runCatching { runtimeDiagnostics.snapshot().toContextText() }.getOrDefault("Server runtime: unavailable"))
                context.entries
                    .filter { (key, _) -> key in SAFE_CONTEXT_KEYS }
                    .sortedBy { it.key }
                    .forEach { (key, value) ->
                        appendLine("$key: $value")
                    }
            }.trim(),
        )

    private fun String.sanitizedEndpoint(): String =
        runCatching {
            val uri = URI(this)
            require(uri.scheme != null && uri.host != null)
            URI(uri.scheme, null, uri.host, uri.port, uri.path, null, null).toString().trimEnd('/')
        }.getOrDefault("[configured endpoint]")

    private companion object {
        val SAFE_CONTEXT_KEYS = setOf("agent", "agentId", "agentName", "agentRole", "requestId", "sessionId", "trigger")
    }
}

private val settingsToolInput = AnnotatedToolInput(SettingsToolInput::class.java)

@ToolInputContract(
    additionalProperties = ToolInputAdditionalProperties.ALLOW,
)
private class SettingsToolInput(
    @ToolInputField(choices = ["get", "set"], defaultValue = "get")
    val action: String?,
    @ToolInputField(minimum = "10", maximum = "24")
    val fontSize: Int?,
    @ToolInputField
    val uiScalePercent: Int?,
    @ToolInputField
    val provider: String?,
    @ToolInputField
    val model: String?,
    @ToolInputField
    val openAiBaseUrl: String?,
)
