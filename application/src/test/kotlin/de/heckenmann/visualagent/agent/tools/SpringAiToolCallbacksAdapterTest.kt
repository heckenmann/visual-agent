package de.heckenmann.visualagent.agent.tools

import de.heckenmann.visualagent.agent.tools.api.ToolDefinition
import de.heckenmann.visualagent.agent.tools.api.ToolId
import de.heckenmann.visualagent.agent.tools.api.ToolResult
import de.heckenmann.visualagent.agent.tools.canvas.CanvasTool
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import de.heckenmann.visualagent.agent.ToolId as ProviderToolId

/** Verifies provider callback execution through the registry's function-name contract. */
class SpringAiToolCallbacksAdapterTest {
    @Test
    fun `native definitions carry typed inputs but omit help and missing backends`() {
        val tools = listOf(TodosTool(mockk()), CanvasTool(mockk()), WorkspaceFileTool(mockk()), BrowserTool(), SearchTool())
        val registry = ToolRegistry(tools, ToolEventBus())
        val enabled = tools.map { ProviderToolId(it.definition.id.value) }.toSet()
        val callbacks = SpringAiToolCallbacksAdapter(registry).functionCallbacks(enabled).map { it.toolDefinition }

        assertEquals(setOf("todos", "canvas", "workspace_file"), callbacks.map { it.name() }.toSet())
        for (callback in callbacks) {
            val original = registry.toolDefinitions().single { it.name == callback.name() }
            assertEquals(original.description, callback.description())
            assertTrue(original.help.orEmpty().length > callback.description().length)
            val properties =
                Json
                    .parseToJsonElement(callback.inputSchema())
                    .jsonObject
                    .getValue("properties")
                    .jsonObject
            assertTrue(properties.keys.containsAll(setOf("action", "async", "timeoutSeconds")))
        }
    }

    @Test
    fun `does not inject globally disabled tool help into provider callbacks`() {
        val regularTool =
            object : VisualAgentTool {
                override val definition = ToolDefinition(ToolId("workspace:file"), "workspace_file", "Reads files", "{}")

                override fun execute(
                    inputJson: String,
                    context: Map<String, Any>,
                ): ToolResult = ToolResult(definition.id.value, true, "read")
            }
        val helpTool = ToolHelpTool { error("Tool help must not execute in this test") }
        val adapter = SpringAiToolCallbacksAdapter(ToolRegistry(listOf(regularTool, helpTool), ToolEventBus()))

        val callbacks = adapter.functionCallbacks(setOf(ProviderToolId("workspace:file")))

        assertEquals(listOf("workspace_file"), callbacks.map { it.toolDefinition.name() })
    }

    @Test
    fun `batch callback requires an eligible enabled sibling and respects disabled policy`() {
        val read =
            object : VisualAgentTool {
                override val definition = ToolDefinition(ToolId("read"), "read", "Read", "{}")

                override fun execute(
                    inputJson: String,
                    context: Map<String, Any>,
                ): ToolResult = ToolResult("read", true, "done")
            }
        val batch = ToolBatchTool { error("Discovery must not execute") }
        val adapter = SpringAiToolCallbacksAdapter(ToolRegistry(listOf(read, batch), ToolEventBus()))
        assertEquals(emptyList(), adapter.functionCallbacks(setOf(ProviderToolId("tools:batch"))))
        assertEquals(listOf("read"), adapter.functionCallbacks(setOf(ProviderToolId("read"))).map { it.toolDefinition.name() })
        assertEquals(
            listOf(
                "read",
                "tools_batch",
            ),
            adapter.functionCallbacks(setOf(ProviderToolId("read"), ProviderToolId("tools:batch"))).map {
                it.toolDefinition.name()
            },
        )
    }

    @Test
    fun `a synchronous-only tool does not advertise an asynchronous call`() {
        val read = SleepTool()
        val batch = ToolBatchTool { error("Discovery must not execute") }
        val registry = ToolRegistry(listOf(read, batch), ToolEventBus())
        val callbacks =
            SpringAiToolCallbacksAdapter(registry)
                .functionCallbacks(setOf(ProviderToolId("sleep"), ProviderToolId("tools:batch")))
                .associateBy { it.toolDefinition.name() }
        val batchSchema = callbacks.getValue("tools_batch").toolDefinition.inputSchema()
        val properties =
            Json
                .parseToJsonElement(batchSchema)
                .jsonObject
                .getValue("properties")
                .jsonObject
        val allowed =
            properties
                .getValue("async")
                .jsonObject
                .getValue("enum")
                .jsonArray
        assertEquals(JsonPrimitive(false), allowed.single().jsonPrimitive)
        assertEquals(batchSchema, registry.definition(batch).inputSchema)
    }

    @Test
    fun `structured agent list callback executes the matching internal tool`() {
        var executions = 0
        val tool =
            object : VisualAgentTool {
                override val definition = ToolDefinition(ToolId("agent:list"), "agent_list", "Lists agents", "{}")

                override fun execute(
                    inputJson: String,
                    context: Map<String, Any>,
                ): ToolResult {
                    executions++
                    return ToolResult(definition.id.value, true, "listed")
                }
            }
        val callbacks =
            SpringAiToolCallbacksAdapter(ToolRegistry(listOf(tool), ToolEventBus()))
                .functionCallbacks(setOf(ProviderToolId("agent:list")))

        val callback = callbacks.single()
        val result = Json.parseToJsonElement(callback.call("{}")).jsonObject

        assertEquals("agent_list", callback.toolDefinition.name())
        assertEquals("agent:list", result["toolId"]!!.jsonPrimitive.content)
        assertEquals(1, executions)
    }
}
