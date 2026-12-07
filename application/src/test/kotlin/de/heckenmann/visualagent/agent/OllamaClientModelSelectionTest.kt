package de.heckenmann.visualagent.agent

import de.heckenmann.visualagent.agent.tools.ToolEventBus
import de.heckenmann.visualagent.agent.tools.ToolRegistry
import de.heckenmann.visualagent.agent.tools.toolRegistry
import de.heckenmann.visualagent.config.AppConfigBean
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.reactor.awaitSingleOrNull
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.springframework.ai.chat.messages.SystemMessage
import org.springframework.ai.chat.messages.UserMessage
import org.springframework.ai.chat.model.ChatModel
import org.springframework.ai.chat.prompt.Prompt
import org.springframework.ai.model.tool.ToolCallingChatOptions
import org.springframework.ai.ollama.api.OllamaApi
import org.springframework.ai.ollama.api.OllamaChatOptions
import reactor.core.publisher.Flux
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OllamaClientModelSelectionTest {
    private val appConfig = AppConfigBean()

    @Test
    fun `stream uses selected model from app config`() =
        runTest {
            val previousModel = appConfig.ollamaModel
            appConfig.ollamaModel = "stream-model"
            try {
                val chatModel = mockk<ChatModel>()
                val ollamaApi = mockk<OllamaApi>()
                every { ollamaApi.streamingChat(any()) } returns
                    Flux.just(
                        OllamaApi.ChatResponse(
                            "stream-model",
                            Instant.now(),
                            OllamaApi.Message(OllamaApi.Message.Role.ASSISTANT, "chunk", null, null, null, null),
                            null,
                            true,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                        ),
                    )
                val client = createClient(chatModel, ollamaApi, toolRegistry(emptyList(), ToolEventBus(), AppConfigBean()), appConfig)

                client.streamReactive(listOf(Message("user", "hello"))).then().awaitSingleOrNull()

                verify(exactly = 1) { ollamaApi.streamingChat(any()) }
            } finally {
                appConfig.ollamaModel = previousModel
            }
        }

    @Test
    fun `chat uses selected model from app config`() =
        runTest {
            val previousModel = appConfig.ollamaModel
            appConfig.ollamaModel = "unit-test-model"
            try {
                val chatModel = mockk<ChatModel>()
                val ollamaApi = mockk<OllamaApi>()
                val requestSlot = io.mockk.slot<OllamaApi.ChatRequest>()
                every { ollamaApi.chat(capture(requestSlot)) } returns
                    OllamaApi.ChatResponse(
                        "unit-test-model",
                        Instant.now(),
                        OllamaApi.Message(OllamaApi.Message.Role.ASSISTANT, "ok", null, null, null, null),
                        null,
                        true,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                    )
                val client = createClient(chatModel, ollamaApi, toolRegistry(emptyList(), ToolEventBus(), AppConfigBean()), appConfig)

                val response = client.chatReactive(listOf(Message("user", "hello"))).awaitSingle()

                assertEquals("unit-test-model", response.model)
                assertEquals("ok", response.message.content)
                assertEquals("unit-test-model", requestSlot.captured.model())
            } finally {
                appConfig.ollamaModel = previousModel
            }
        }

    @Test
    fun `chat attaches enabled tool callbacks to spring ai prompt`() =
        runTest {
            val chatModel = mockk<ChatModel>()
            val ollamaApi = mockk<OllamaApi>(relaxed = true)
            val registry = ToolRegistry(listOf(FakeTool("context"), FakeTool("terminal")), ToolEventBus())
            every { chatModel.call(any<Prompt>()) } answers {
                val options = firstArg<Prompt>().options as ToolCallingChatOptions
                assertEquals(listOf("context"), options.toolCallbacks.orEmpty().map { it.toolDefinition.name() })
                assertTrue(options.toolContext.orEmpty().isNotEmpty())
                val firstMessage = firstArg<Prompt>().instructions.first()
                assertTrue(firstMessage.text.orEmpty().contains("Tool calling strict mode"))
                assertTrue(firstMessage.text.orEmpty().contains("context"))
                assertTrue(
                    options.toolCallbacks
                        .orEmpty()
                        .single()
                        .call("""{}""")
                        .contains("context"),
                )
                springResponse("tool-model", "tool-ready")
            }
            val client = createClient(chatModel, ollamaApi, registry, appConfig)

            val response =
                client
                    .chatReactive(
                        ChatRequestContext(
                            messages = listOf(Message("user", "use context")),
                            model = "tool-model",
                            enabledTools = setOf(ToolId("context")),
                            modelCapabilities = setOf("tools"),
                        ),
                    ).awaitSingle()

            assertEquals("tool-ready", response.message.content)
        }

    @Test
    fun `chat retries with structured tool error context when unknown function callback is requested`() =
        runTest {
            val chatModel = mockk<ChatModel>()
            val ollamaApi = mockk<OllamaApi>(relaxed = true)
            val registry = toolRegistry(listOf(FakeTool("todos")), ToolEventBus(), AppConfigBean())
            every { chatModel.call(any<Prompt>()) } answers {
                val prompt = firstArg<Prompt>()
                val options = prompt.options as ToolCallingChatOptions
                if (
                    options.toolCallbacks.orEmpty().isNotEmpty() &&
                    prompt.instructions.none { it.text.orEmpty().contains("Error type: tool-error") }
                ) {
                    throw IllegalStateException("No function callback found for function name: todo")
                }
                springResponse("tool-model", "Recovered after unknown tool error")
            }
            val client = createClient(chatModel, ollamaApi, registry, appConfig)

            val response =
                client
                    .chatReactive(
                        ChatRequestContext(
                            messages = listOf(Message("user", "list todos")),
                            model = "tool-model",
                            enabledTools = setOf(ToolId("todos")),
                            modelCapabilities = setOf("tools"),
                        ),
                    ).awaitSingle()

            assertEquals("Recovered after unknown tool error", response.message.content)
            verify(exactly = 2) { chatModel.call(any<Prompt>()) }
        }

    @Test
    fun `stream retries with structured tool error context when unknown function callback is requested`() =
        runTest {
            val chatModel = mockk<ChatModel>()
            val ollamaApi = mockk<OllamaApi>(relaxed = true)
            val registry = toolRegistry(listOf(FakeTool("todos")), ToolEventBus(), AppConfigBean())
            every { chatModel.stream(any<Prompt>()) } throws
                IllegalStateException("No function callback found for function name: todo:list")
            every { chatModel.call(any<Prompt>()) } returns springResponse("tool-model", "Recovered stream fallback")
            val client = createClient(chatModel, ollamaApi, registry, appConfig)

            val chunks =
                client
                    .streamReactive(
                        ChatRequestContext(
                            messages = listOf(Message("user", "list todos")),
                            model = "tool-model",
                            enabledTools = setOf(ToolId("todos")),
                            modelCapabilities = setOf("tools"),
                        ),
                    ).collectList()
                    .awaitSingle()

            assertEquals(1, chunks.size)
            assertEquals("Recovered stream fallback", chunks.single().message.content)
            verify(exactly = 1) { chatModel.stream(any<Prompt>()) }
            verify(exactly = 1) { chatModel.call(any<Prompt>()) }
        }

    @Test
    fun `chat falls back to tool list when recovery answer remains blank`() =
        runTest {
            val chatModel = mockk<ChatModel>()
            val ollamaApi = mockk<OllamaApi>(relaxed = true)
            val registry = toolRegistry(listOf(FakeTool("todos")), ToolEventBus(), AppConfigBean())
            every { chatModel.call(any<Prompt>()) } throws
                IllegalStateException("No function callback found for function name: todo:list")
            val client = createClient(chatModel, ollamaApi, registry, appConfig)

            val response =
                client
                    .chatReactive(
                        ChatRequestContext(
                            messages = listOf(Message("user", "list todos")),
                            model = "tool-model",
                            enabledTools = setOf(ToolId("todos")),
                            modelCapabilities = setOf("tools"),
                        ),
                    ).awaitSingle()

            assertTrue(response.message.content.contains("Requested tool function does not exist"))
            assertTrue(response.message.content.contains("todos"))
            verify(exactly = 2) { chatModel.call(any<Prompt>()) }
        }

    @Test
    fun `vision sends image media through chat model`() =
        runTest {
            val previousModel = appConfig.ollamaModel
            appConfig.ollamaModel = "vision-model"
            try {
                val chatModel = mockk<ChatModel>()
                val ollamaApi = mockk<OllamaApi>(relaxed = true)
                val promptSlot = io.mockk.slot<Prompt>()
                every { chatModel.call(capture(promptSlot)) } returns springResponse("vision-model", "image description")
                val client = createClient(chatModel, ollamaApi, toolRegistry(emptyList(), ToolEventBus(), AppConfigBean()), appConfig)

                val response = client.visionReactive(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47), "describe").awaitSingle()

                val instructions = promptSlot.captured.instructions
                val message = instructions.filterIsInstance<UserMessage>().single()
                val system = instructions.filterIsInstance<SystemMessage>().single()
                assertTrue(system.text.orEmpty().startsWith("Current date and time: "))
                assertEquals("image description", response.message.content)
                assertEquals("describe", message.text)
                assertEquals(1, message.media.size)
            } finally {
                appConfig.ollamaModel = previousModel
            }
        }

    @Test
    fun `vision uses explicitly selected auxiliary model`() =
        runTest {
            val chatModel = mockk<ChatModel>()
            val ollamaApi = mockk<OllamaApi>(relaxed = true)
            val promptSlot = io.mockk.slot<Prompt>()
            every { chatModel.call(capture(promptSlot)) } returns springResponse("catalog-vision-model", "image description")
            val client = createClient(chatModel, ollamaApi, toolRegistry(emptyList(), ToolEventBus(), AppConfigBean()), appConfig)

            client
                .visionReactive(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47), "describe", "catalog-vision-model")
                .awaitSingle()

            val options = promptSlot.captured.options as OllamaChatOptions
            assertEquals("catalog-vision-model", options.model)
        }

    @Test
    fun `ollama api helpers expose embeddings models and details`() =
        runTest {
            val chatModel = mockk<ChatModel>(relaxed = true)
            val ollamaApi = mockk<OllamaApi>()
            val embeddingsSlot = io.mockk.slot<OllamaApi.EmbeddingsRequest>()
            val details = OllamaApi.Model.Details("parent", "gguf", "llama", listOf("llama"), "7B", "Q4")
            every { ollamaApi.embed(capture(embeddingsSlot)) } returns
                OllamaApi.EmbeddingsResponse("embed", listOf(floatArrayOf(1f, 2f)), 1L, 1L, 1)
            every { ollamaApi.listModels() } returns
                OllamaApi.ListModelResponse(
                    listOf(OllamaApi.Model("llama", "llama", Instant.EPOCH, 1L, "digest", details)),
                )
            every { ollamaApi.showModel(any()) } returns
                OllamaApi.ShowModelResponse(
                    "license",
                    "modelfile",
                    "parameters",
                    "template",
                    "system",
                    details,
                    emptyList(),
                    mapOf("llama.context_length" to 8192),
                    emptyMap(),
                    listOf("vision"),
                    Instant.EPOCH,
                )
            val client = createClient(chatModel, ollamaApi, toolRegistry(emptyList(), ToolEventBus(), AppConfigBean()), appConfig)

            assertEquals(listOf(1.0, 2.0), client.embeddingsReactive("hello", "catalog-embedding-model").awaitSingle())
            assertEquals("catalog-embedding-model", embeddingsSlot.captured.model())
            assertEquals(listOf("llama"), client.getModelsReactive().awaitSingle())
            val modelDetails = client.getModelDetailsReactive("llama").awaitSingle()
            assertEquals("llama", modelDetails.details?.family)
            assertEquals("7B", modelDetails.details?.parameterSize)
            assertEquals(8192, modelDetails.details?.contextLimit)
        }
}
