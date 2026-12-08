package de.heckenmann.visualagent.agent.tools

import de.heckenmann.visualagent.agent.tools.api.AnnotatedToolInput
import de.heckenmann.visualagent.agent.tools.api.ToolDefinition
import de.heckenmann.visualagent.agent.tools.api.ToolId
import de.heckenmann.visualagent.agent.tools.api.ToolInputAdditionalProperties
import de.heckenmann.visualagent.agent.tools.api.ToolInputContract
import de.heckenmann.visualagent.agent.tools.api.ToolInputField
import de.heckenmann.visualagent.agent.tools.api.ToolResult
import kotlinx.serialization.json.JsonObject

/** Provides request-scoped tool discovery and execution when full schemas do not fit. */
class ToolHelpTool(
    private val registry: () -> ToolRegistry,
) : VisualAgentTool {
    override val definition =
        ToolDefinition(
            id = ToolId(TOOL_ID),
            name = ToolId(TOOL_ID).toFunctionName(),
            description =
                "Discover tools available to this agent. Use action=list to list them, action=show with a function name " +
                    "to inspect its description and JSON schema, or action=call with name and arguments to invoke it. " +
                    "The main agent can use action=describe with a catalog tool ID for metadata only.",
            input = toolHelpToolInput,
        )

    /** Lists, documents, or invokes a tool permitted in the current request. */
    override fun execute(
        inputJson: String,
        context: Map<String, Any>,
    ): ToolResult {
        val input = parseObject(inputJson)
        val availableTools = availableTools(context)
        return when (input.string("action")?.lowercase()) {
            "list" ->
                success(
                    TOOL_ID,
                    listTools(context, availableTools),
                )
            "show" -> show(input.string("name"), availableTools)
            "call" -> invoke(input, context, availableTools)
            "describe" -> describe(input.string("name"), context)
            else -> failure(TOOL_ID, "Unsupported action. Use list, show, call, or describe.")
        }
    }

    private fun describe(
        name: String?,
        context: Map<String, Any>,
    ): ToolResult {
        if (context["agent"] != "main") return failure(TOOL_ID, "Catalog descriptions are available to the main agent only.")
        val summary =
            name?.let { registry().catalogDescription(ToolId(it)) }
                ?: return failure(TOOL_ID, "Unknown catalog tool: ${name.orEmpty()}")
        return success(TOOL_ID, "$name: $summary")
    }

    private fun listTools(
        context: Map<String, Any>,
        available: List<ToolDefinition>,
    ): String =
        buildString {
            if (available.isEmpty()) {
                append("No tools are available to call for this agent.")
            } else {
                appendLine("Available tools:")
                append(available.joinToString("\n") { "- ${it.name}: ${it.description.lineSequence().first()}" })
                append("\nTo inspect a tool, call tool_help with {\"action\":\"show\",\"name\":\"<function_name>\"}. ")
                append("To invoke one, call tool_help with {\"action\":\"call\",\"name\":\"<function_name>\",\"arguments\":{}}.")
            }
            val allowedIds = context.enabledToolIds()
            val unavailable = registry().toolDefinitions().filter { it.id in allowedIds && it.unavailableReason != null }
            if (unavailable.isNotEmpty()) {
                append("\nUnavailable in this runtime:\n")
                append(unavailable.joinToString("\n") { "- ${it.name}: ${it.unavailableReason}" })
            }
        }

    private fun show(
        name: String?,
        availableTools: List<ToolDefinition>,
    ): ToolResult {
        val tool =
            availableTools.firstOrNull { it.name == name }
                ?: return failure(TOOL_ID, "Tool not available to this agent: ${name.orEmpty()}")
        return success(
            TOOL_ID,
            "${tool.name}: ${tool.referenceDescription()}\nInput schema:\n${tool.inputSchema}",
        )
    }

    private fun invoke(
        input: JsonObject,
        context: Map<String, Any>,
        availableTools: List<ToolDefinition>,
    ): ToolResult {
        val functionName =
            input.string("name")
                ?: return failure(TOOL_ID, "The call action requires a function name.")
        val definition =
            availableTools.firstOrNull { it.name == functionName }
                ?: return failure(TOOL_ID, "Tool not available to this agent: $functionName")
        val arguments =
            input["arguments"] as? JsonObject
                ?: return failure(TOOL_ID, "The call action requires arguments to be a JSON object.")
        val enabledIds = context.enabledToolIds()
        val tool =
            registry().resolve(enabledIds).firstOrNull { it.definition.id == definition.id }
                ?: return failure(TOOL_ID, "Tool not available to this agent: $functionName")
        val nestedContext = context + ("toolHelpDelegated" to true)
        val result = registry().executeBlockingResult(tool, arguments.toString(), nestedContext)
        return ToolResult(TOOL_ID, result.success, result.content, result.error, result.data)
    }

    private fun availableTools(context: Map<String, Any>): List<ToolDefinition> {
        val allowedIds = context.enabledToolIds()
        return registry()
            .resolve(allowedIds)
            .map(registry()::definition)
            .sortedBy(ToolDefinition::name)
    }

    private fun Map<String, Any>.enabledToolIds(): Set<ToolId> =
        (this["enabledTools"] as? Set<*>)
            .orEmpty()
            .filterIsInstance<String>()
            .filterNot { it == TOOL_ID || (this["javascript"] == true && it in setOf("tools:batch", "javascript:execute")) }
            .mapTo(linkedSetOf(), ::ToolId)

    private fun JsonObject.string(key: String): String? = this[key]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }

    private companion object {
        const val TOOL_ID = "tool:help"
    }
}

private val toolHelpToolInput = AnnotatedToolInput(ToolHelpToolInput::class.java)

@ToolInputContract(
    additionalProperties = ToolInputAdditionalProperties.ALLOW,
)
private class ToolHelpToolInputArgumentsItem

@ToolInputContract(
    additionalProperties = ToolInputAdditionalProperties.DENY,
)
private class ToolHelpToolInput(
    @ToolInputField(required = true, choices = ["list", "show", "call", "describe"])
    val action: String,
    @ToolInputField(description = "Function name for show or call; internal catalog ID for describe.")
    val name: String?,
    @ToolInputField(description = "Required for call. Pass the target tool arguments as an object, or {} for none.")
    val arguments: ToolHelpToolInputArgumentsItem?,
)
