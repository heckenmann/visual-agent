package de.heckenmann.visualagent.agent.openai

import de.heckenmann.visualagent.agent.ChatRequestContext
import de.heckenmann.visualagent.agent.ContextPolicyMetadata
import de.heckenmann.visualagent.agent.ContextWindow
import de.heckenmann.visualagent.agent.ConversationContextPolicy
import de.heckenmann.visualagent.agent.Message
import de.heckenmann.visualagent.agent.ModelParameters
import de.heckenmann.visualagent.agent.ModelPromptTime
import de.heckenmann.visualagent.agent.TestToolRegistry
import de.heckenmann.visualagent.agent.TestVisualAgentTool
import de.heckenmann.visualagent.agent.ToolDefinition
import de.heckenmann.visualagent.agent.ToolId
import de.heckenmann.visualagent.agent.ToolResult
import de.heckenmann.visualagent.agent.ollama.OllamaPromptFactory
import de.heckenmann.visualagent.agent.toTestFunctionName
import org.junit.jupiter.api.Test
import org.springframework.ai.chat.messages.AssistantMessage
import org.springframework.ai.chat.messages.SystemMessage
import org.springframework.ai.chat.messages.UserMessage
import org.springframework.ai.model.tool.ToolCallingChatOptions
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OpenAiPromptFactoryTest {
    @Test
    fun `OpenAI and Ollama prompts carry one clock instruction as system context`() {
        val instant = Instant.parse("2026-08-27T13:42:00Z")
        val clock = ModelPromptTime(Clock.fixed(instant, ZoneId.of("Europe/Berlin")))
        val registry = TestToolRegistry()
        val user = Message("user", "Current date and time: leave my text unchanged")
        val request =
            ChatRequestContext(
                messages = listOf(Message("system", "Honor the workspace rules."), user),
                modelCapabilitiesComplete = true,
            )
        val prompts =
            listOf(
                OpenAiPromptFactory(registry, modelPromptTime = clock).buildPrompt(request, "openai"),
                OllamaPromptFactory(registry, modelPromptTime = clock).buildPrompt(request, "ollama"),
            )
        prompts.forEach { prompt ->
            assertEquals(
                listOf("Honor the workspace rules.", "Current date and time: 2026-08-27T15:42:00+02:00"),
                prompt.instructions.filterIsInstance<SystemMessage>().map { it.text },
            )
            assertEquals(
                user.content,
                prompt.instructions
                    .filterIsInstance<UserMessage>()
                    .single()
                    .text,
            )
        }
    }

    @Test
    fun `chat prompts include current image media and omit historical attachments`() {
        val png = "data:image/png;base64,iVBORw=="
        val request =
            ChatRequestContext(
                messages = listOf(Message("user", "previous", images = listOf(png)), Message("user", "current", images = listOf(png))),
            )
        val registry = TestToolRegistry()
        val prompts =
            listOf(
                OpenAiPromptFactory(registry).buildPrompt(request, "vision"),
                OllamaPromptFactory(registry).buildPrompt(request, "vision"),
            )
        prompts.forEach { prompt ->
            val users = prompt.instructions.filterIsInstance<UserMessage>()
            assertEquals(0, users.first().media.size)
            assertEquals(
                "image/png",
                users
                    .last()
                    .media
                    .single()
                    .mimeType
                    .toString(),
            )
        }
    }

    @Test
    fun `prompt exposes only provider function names in callbacks and strict guard`() {
        val registry = TestToolRegistry(listOf(FakeTool("agent:list"), FakeTool("terminal")))
        val factory = OpenAiPromptFactory(registry)

        val prompt =
            factory.buildPrompt(
                ChatRequestContext(
                    messages = listOf(Message("user", "list agents")),
                    enabledTools = setOf(ToolId("agent:list")),
                    modelCapabilities = setOf("tools"),
                    modelCapabilitiesComplete = true,
                ),
                "gpt-test",
            )
        val options = prompt.options as ToolCallingChatOptions

        assertEquals("gpt-test", prompt.options?.model)
        assertEquals(listOf("agent_list"), options.toolCallbacks.orEmpty().map { it.toolDefinition.name() })
        val guard =
            prompt.instructions
                .first()
                .text
                .orEmpty()
        assertTrue(guard.contains("Tool calling strict mode"))
        assertTrue(guard.contains("agent_list"))
        assertTrue(!guard.contains("agent:list"))
        assertTrue(!guard.contains("tool_help"))
        assertEquals(
            "openai",
            options.toolContext.orEmpty()["provider"].toString(),
        )
    }

    @Test
    fun `prompt omits guard when no tools enabled`() {
        val factory = OpenAiPromptFactory(TestToolRegistry())

        val prompt = factory.buildPrompt(ChatRequestContext(messages = listOf(Message("user", "hi"))), "gpt-test")

        assertTrue(prompt.instructions.none { it.text.orEmpty().contains("Tool calling strict mode") })
    }

    @Test
    fun `prompt preserves context policy metadata for subsequent budget passes`() {
        val factory = OpenAiPromptFactory(TestToolRegistry())
        val request =
            ChatRequestContext(
                messages =
                    listOf(
                        Message("user", "prior question"),
                        Message("assistant", "summary", contextPolicy = ConversationContextPolicy.SUMMARY_SOURCE),
                        Message("user", "latest question"),
                    ),
            )

        val prompt = factory.buildPrompt(request, "gpt-test")
        val summary = prompt.instructions.filterIsInstance<AssistantMessage>().single()

        assertEquals(ConversationContextPolicy.SUMMARY_SOURCE.name, summary.metadata[ContextPolicyMetadata.KEY])
    }

    @Test
    fun `prompt omits tools and guard when model explicitly lacks tooling`() {
        val registry = TestToolRegistry(listOf(FakeTool("context")))
        val factory = OpenAiPromptFactory(registry)

        val prompt =
            factory.buildPrompt(
                ChatRequestContext(
                    messages = listOf(Message("user", "show context")),
                    enabledTools = setOf(ToolId("context")),
                    modelCapabilities = setOf("completion"),
                    modelCapabilitiesComplete = true,
                ),
                "no-tools-model",
            )

        assertTrue(prompt.instructions.none { it.text.orEmpty().contains("Tool calling strict mode") })
        val options = prompt.options as org.springframework.ai.openai.OpenAiChatOptions
        assertTrue(options.toolCallbacks.orEmpty().isEmpty())
        assertTrue(options.toolContext.orEmpty().isEmpty())
        assertEquals(emptyList(), factory.allowedFunctionNames(promptRequest(), "no-tools-model"))
    }

    @Test
    fun `allowedFunctionNames returns sorted enabled names`() {
        val registry = TestToolRegistry(listOf(FakeTool("terminal"), FakeTool("context")))
        val factory = OpenAiPromptFactory(registry)

        val names =
            factory.allowedFunctionNames(
                ChatRequestContext(
                    messages = emptyList(),
                    enabledTools = setOf(ToolId("terminal"), ToolId("context")),
                    modelCapabilities = setOf("tools"),
                    modelCapabilitiesComplete = true,
                ),
                "gpt-test",
            )

        assertEquals(listOf("context", "terminal"), names)
    }

    @Test
    fun `falls back to tool help rather than displacing assistant history`() {
        val registry = TestToolRegistry(listOf(FakeTool("tool:help"), FakeTool("workspace:file", "x".repeat(5_000))))
        val factory = OpenAiPromptFactory(registry)
        val request =
            ChatRequestContext(
                messages =
                    listOf(
                        Message("system", "rules"),
                        Message("user", "previous question"),
                        Message("assistant", "previous answer"),
                        Message("user", "latest question"),
                    ),
                parameters = ModelParameters(maxTokens = 40),
                contextWindow = ContextWindow(configuredLimit = 512),
                enabledTools = setOf(ToolId("tool:help"), ToolId("workspace:file")),
                modelCapabilities = setOf("tools"),
                modelCapabilitiesComplete = true,
            )

        val prompt = factory.buildPrompt(request, "gpt-test")
        val options = prompt.options as ToolCallingChatOptions

        assertEquals(listOf("tool_help"), options.toolCallbacks.orEmpty().map { it.toolDefinition.name() })
        assertEquals(setOf("tool:help", "workspace:file"), options.toolContext.orEmpty()["enabledTools"])
        assertTrue(prompt.instructions.any { it.text == "previous answer" })
        assertTrue(prompt.instructions.any { it.text == "latest question" })
        assertTrue(prompt.instructions.any { it.text.orEmpty().contains("tool_help with {\"action\":\"list\"}") })
    }

    private fun promptRequest() =
        ChatRequestContext(
            messages = emptyList(),
            enabledTools = setOf(ToolId("context")),
            modelCapabilities = setOf("completion"),
            modelCapabilitiesComplete = true,
        )

    @Test
    fun `prompt applies sampling options`() {
        val factory = OpenAiPromptFactory(TestToolRegistry())
        val prompt =
            factory.buildPrompt(
                ChatRequestContext(
                    messages = listOf(Message("user", "hi")),
                    parameters =
                        de.heckenmann.visualagent.agent.ModelParameters(
                            temperature = 0.5,
                            topP = 0.9,
                            maxTokens = 100,
                        ),
                    options = mapOf("seed" to "42", "reasoningEffort" to "low", "verbosity" to "high"),
                ),
                "gpt-test",
            )
        val options = prompt.options as org.springframework.ai.openai.OpenAiChatOptions

        assertEquals(0.5, options.temperature)
        assertEquals(0.9, options.topP)
        assertEquals(100, options.maxCompletionTokens)
        assertEquals(42, options.seed)
        assertEquals("low", options.reasoningEffort)
        assertEquals("high", options.verbosity)
    }

    private class FakeTool(
        id: String,
        schemaPadding: String = "",
    ) : TestVisualAgentTool {
        override val definition =
            ToolDefinition(
                id = ToolId(id),
                name = ToolId(id).toTestFunctionName(),
                description = "Fake $id $schemaPadding",
                inputSchema = """{"type":"object","description":"$schemaPadding"}""",
            )

        override fun execute(
            inputJson: String,
            context: Map<String, Any>,
        ): ToolResult = ToolResult(definition.id.value, true, "ok")
    }
}
