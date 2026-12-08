package de.heckenmann.visualagent.agent.tools

import de.heckenmann.visualagent.agent.tools.api.AnnotatedToolInput
import de.heckenmann.visualagent.agent.tools.api.ToolDefinition
import de.heckenmann.visualagent.agent.tools.api.ToolInputContract
import de.heckenmann.visualagent.agent.tools.api.ToolInputField
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

/** Adds the registry-owned runtime fields to one provider-visible tool definition. */
public fun ToolDefinition.withRuntimeParameters(allowsDetachedExecution: Boolean = true): ToolDefinition =
    copy(inputSchema = inputSchema.withRuntimeParameters(allowsDetachedExecution))

/** Adds runtime metadata without representing unimplemented tools as callable. */
internal fun VisualAgentTool.forDiscovery(): ToolDefinition =
    definition.unavailableReason?.let { definition.copy(description = "Unavailable: $it") }
        ?: definition.withRuntimeParameters(allowsDetachedExecution)

/** Shared source for both on-demand explanations. */
internal fun ToolDefinition.referenceDescription(): String = help ?: description

/** Adds the registry-owned runtime fields to a JSON object schema. */
public fun String.withRuntimeParameters(allowsDetachedExecution: Boolean = true): String {
    val schema = runCatching { json.parseToJsonElement(this).jsonObject }.getOrElse { return this }
    val properties = schema["properties"] as? JsonObject ?: JsonObject(emptyMap())
    val runtimeProperties =
        buildJsonObject {
            properties.forEach { (name, value) -> put(name, value) }
            runtimeFields.forEach { (name, value) ->
                if (name == "async" && !allowsDetachedExecution) {
                    put(name, awaitedAsyncField)
                } else if (name !in properties) {
                    put(name, value)
                }
            }
        }
    return buildJsonObject {
        schema.forEach { (name, value) -> put(name, value) }
        put("type", (schema["type"] ?: JsonPrimitive("object")))
        put("properties", runtimeProperties)
    }.toString()
}

private val runtimeFields = AnnotatedToolInput(RuntimeToolInput::class.java).properties()
private val awaitedAsyncField = AnnotatedToolInput(AwaitedToolInput::class.java).properties().getValue("async")

private fun AnnotatedToolInput.properties() =
    json
        .parseToJsonElement(schema)
        .jsonObject
        .getValue("properties")
        .jsonObject

@ToolInputContract
private class RuntimeToolInput(
    @ToolInputField(
        description = "Optional maximum duration for this call in seconds",
        minimum = "$MIN_TOOL_TIMEOUT_SECONDS",
        maximum = "$MAX_TOOL_TIMEOUT_SECONDS",
    )
    val timeoutSeconds: Int?,
    @ToolInputField(description = "Run this call in the background when the tool supports it")
    val async: Boolean?,
)

@ToolInputContract
private class AwaitedToolInput(
    @ToolInputField(choices = ["false"], description = "This tool must be awaited. Omit async or set it to false.")
    val async: Boolean?,
)
