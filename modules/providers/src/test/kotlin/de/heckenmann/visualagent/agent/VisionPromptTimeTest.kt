package de.heckenmann.visualagent.agent

import com.sun.net.httpserver.HttpServer
import de.heckenmann.visualagent.agent.ollama.OllamaPromptFactory
import de.heckenmann.visualagent.agent.openai.OpenAiClient
import de.heckenmann.visualagent.agent.openai.OpenAiPromptFactory
import de.heckenmann.visualagent.agent.provider.ProviderAdapter
import de.heckenmann.visualagent.agent.provider.ProviderProfile
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import org.springframework.ai.chat.messages.AssistantMessage
import org.springframework.ai.chat.messages.SystemMessage
import org.springframework.ai.chat.messages.UserMessage
import org.springframework.ai.chat.metadata.ChatResponseMetadata
import org.springframework.ai.chat.model.ChatModel
import org.springframework.ai.chat.model.Generation
import org.springframework.ai.chat.prompt.Prompt
import java.net.InetSocketAddress
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import org.springframework.ai.chat.model.ChatResponse as SpringChatResponse

class VisionPromptTimeTest {
    private val clock = ModelPromptTime(Clock.fixed(Instant.parse("2026-08-27T13:42:00Z"), ZoneOffset.UTC))
    private val instruction = "Current date and time: 2026-08-27T13:42:00+00:00"
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val userPrompt = "Describe this image"

    @Test
    fun `Ollama vision keeps the clock separate from the user image and prompt`() {
        val sent = slot<Prompt>()
        val model = mockk<ChatModel>()
        every { model.call(capture(sent)) } returns
            SpringChatResponse(
                listOf(Generation(AssistantMessage("Image described"))),
                ChatResponseMetadata.builder().model("test").build(),
            )
        val tools = TestToolRegistry()
        val client =
            OllamaClient(
                model,
                mockk(),
                OllamaPromptFactory(tools, modelPromptTime = clock),
                mockk(),
                tools,
                TestProviderRuntimeConfig(),
            )

        assertEquals(
            "Image described",
            client
                .visionReactive(png, userPrompt)
                .block(Duration.ofSeconds(10))
                ?.message
                ?.content,
        )
        assertEquals(
            instruction,
            sent.captured.instructions
                .filterIsInstance<SystemMessage>()
                .single()
                .text,
        )
        val user =
            sent.captured.instructions
                .filterIsInstance<UserMessage>()
                .single()
        assertEquals(userPrompt, user.text)
        assertEquals(
            "image/png",
            user.media
                .single()
                .mimeType
                .toString(),
        )
    }

    @Test
    fun `OpenAI compatible vision serializes the clock as a system message`() {
        val captured = AtomicReference<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/chat/completions") { exchange ->
            exchange.use {
                captured.set(it.requestBody.bufferedReader().use { reader -> reader.readText() })
                val response =
                    """
                    {"id":"test","object":"chat.completion","created":0,"model":"test",
                    "choices":[{"index":0,"message":{"role":"assistant","content":"Image described"},"finish_reason":"stop"}],
                    "usage":{"prompt_tokens":42,"completion_tokens":2,"total_tokens":44}}
                    """.trimIndent().toByteArray()
                it.responseHeaders.set("Content-Type", "application/json")
                it.sendResponseHeaders(200, response.size.toLong())
                it.responseBody.write(response)
            }
        }
        server.start()
        try {
            val profile =
                ProviderProfile(
                    id = "test",
                    name = "Test",
                    adapter = ProviderAdapter.OPENAI_COMPATIBLE,
                    baseUrl = "http://127.0.0.1:${server.address.port}",
                    apiKey = "synthetic",
                    defaultModel = "test",
                )
            val tools = TestToolRegistry()
            val client = OpenAiClient(OpenAiPromptFactory(tools, modelPromptTime = clock), tools, TestProviderRuntimeConfig())

            assertEquals(
                "Image described",
                client
                    .visionReactive(png, userPrompt, "test", profile)
                    .block(Duration.ofSeconds(10))
                    ?.message
                    ?.content,
            )
            val messages =
                Json
                    .parseToJsonElement(captured.get())
                    .jsonObject
                    .getValue("messages")
                    .jsonArray
                    .map { it.jsonObject }
            assertEquals(listOf("system", "user"), messages.map { it.getValue("role").jsonPrimitive.content })
            assertEquals(
                instruction,
                messages
                    .first()
                    .getValue("content")
                    .jsonPrimitive.content,
            )
            val userParts =
                messages
                    .last()
                    .getValue("content")
                    .jsonArray
                    .map { it.jsonObject }
            assertEquals(
                userPrompt,
                userParts
                    .single { it.getValue("type").jsonPrimitive.content == "text" }
                    .getValue("text")
                    .jsonPrimitive.content,
            )
            assertEquals(1, userParts.count { it.getValue("type").jsonPrimitive.content == "image_url" })
        } finally {
            server.stop(0)
        }
    }
}
