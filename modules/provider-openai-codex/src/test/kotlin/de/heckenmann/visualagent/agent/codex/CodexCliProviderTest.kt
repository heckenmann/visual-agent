package de.heckenmann.visualagent.agent.codex

import de.heckenmann.visualagent.agent.ChatRequestContext
import de.heckenmann.visualagent.agent.Message
import de.heckenmann.visualagent.agent.ModelPromptTime
import de.heckenmann.visualagent.agent.ProviderFinishReason
import de.heckenmann.visualagent.agent.ResponseSchema
import de.heckenmann.visualagent.agent.provider.ProviderAdapter
import de.heckenmann.visualagent.agent.provider.ProviderProfile
import io.mockk.mockk
import kotlinx.coroutines.reactor.awaitSingle
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import org.springframework.ai.chat.messages.AssistantMessage
import org.springframework.ai.chat.metadata.ChatGenerationMetadata
import org.springframework.ai.chat.metadata.ChatResponseMetadata
import org.springframework.ai.chat.model.ChatResponse
import org.springframework.ai.chat.model.Generation
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Verifies provider behavior that does not require a real Codex subscription. */
class CodexCliProviderTest {
    @Test
    fun `Codex provider forwards native schema and honors explicit disablement`(): Unit =
        runBlocking {
            val directory = createTempDirectory("codex-provider-schema-test-")
            val fixture = CodexAppServerChatModelTest()
            val executable = fixture.fakeServer(directory)
            val locator =
                CodexCliLocator(
                    environment =
                        object : CodexCliEnvironment {
                            override fun pathDirectories(): List<Path> = emptyList()

                            override fun homeDirectory(): Path = directory

                            override fun isWindows(): Boolean = false
                        },
                    versionProbe =
                        object : CodexCliVersionProbe {
                            override suspend fun probe(executable: Path): String = "test"
                        },
                )
            val clock = ModelPromptTime(Clock.fixed(Instant.parse("2026-08-27T13:42:00Z"), ZoneId.of("Europe/Berlin")))
            val provider = CodexCliProvider(locator, mockk(relaxed = true), mockk(relaxed = true), modelPromptTime = clock)
            val profile =
                ProviderProfile(
                    "codex",
                    "Codex",
                    ProviderAdapter.CODEX_CLI,
                    "",
                    defaultModel = "any-model",
                    options = mapOf(CodexCliProvider.OPTION_EXECUTABLE_PATH to executable.toString()),
                )
            val schema = ResponseSchema("""{"type":"object"}""")
            try {
                listOf(false, true).forEach { disabled ->
                    provider
                        .chatReactive(
                            ChatRequestContext(
                                listOf(Message("system", "Stable agent rules."), Message("user", "review")),
                                providerProfile = profile,
                                responseSchema = schema,
                                options = if (disabled) mapOf("structuredOutput.native" to "false") else emptyMap(),
                            ),
                        ).awaitSingle()
                    val params =
                        Json
                            .parseToJsonElement(
                                Files.readString(directory.resolve("turn-start.json")),
                            ).jsonObject
                            .getValue("params")
                            .jsonObject
                    assertEquals(if (disabled) null else Json.parseToJsonElement(schema.json), params["outputSchema"])
                    val thread =
                        Json
                            .parseToJsonElement(Files.readString(directory.resolve("thread-start.json")))
                            .jsonObject
                            .getValue("params")
                            .jsonObject
                    assertEquals("Stable agent rules.", thread.getValue("baseInstructions").jsonPrimitive.content)
                    assertEquals(
                        "Current date and time: 2026-08-27T15:42:00+02:00",
                        thread.getValue("developerInstructions").jsonPrimitive.content,
                    )
                    assertTrue("Current date and time:" !in params.toString())
                }
            } finally {
                fixture.deleteRecursively(directory)
            }
        }

    @Test
    fun `provider boundary preserves Codex item metadata`() {
        val response =
            ChatResponse(
                listOf(
                    Generation(
                        AssistantMessage("hello"),
                        ChatGenerationMetadata.builder().build(),
                    ),
                ),
                ChatResponseMetadata
                    .builder()
                    .model("gpt-test")
                    .keyValue("codexItemId", "item-7")
                    .build(),
            )

        val message = response.toCodexProviderMessage()

        assertEquals("hello", message.content)
        assertEquals("""{"codexItemId":"item-7"}""", message.metadata)
    }

    @Test
    fun `stream provider mapping preserves whitespace-only delta content`() {
        val response =
            ChatResponse(
                listOf(Generation(AssistantMessage("\n\n"), ChatGenerationMetadata.builder().build())),
                ChatResponseMetadata.builder().model("gpt-test").build(),
            )

        assertEquals("\n\n", response.toCodexProviderMessage(normalizeContent = false).content)
    }

    @Test
    fun `Codex provider stream preserves newline-only deltas from the app server`() =
        runBlocking {
            val directory = createTempDirectory("codex-provider-stream-whitespace-test-")
            val fixture = CodexAppServerChatModelTest()
            val parts = listOf("Before", "\n", "After")
            val executable = fixture.fakeServer(directory, deltaParts = parts)
            val locator =
                CodexCliLocator(
                    environment =
                        object : CodexCliEnvironment {
                            override fun pathDirectories(): List<Path> = emptyList()

                            override fun homeDirectory(): Path = directory

                            override fun isWindows(): Boolean = false
                        },
                    versionProbe =
                        object : CodexCliVersionProbe {
                            override suspend fun probe(executable: Path): String = "test"
                        },
                )
            val clock = ModelPromptTime(Clock.fixed(Instant.parse("2026-08-27T13:42:00Z"), ZoneId.of("Europe/Berlin")))
            val provider = CodexCliProvider(locator, mockk(relaxed = true), mockk(relaxed = true), modelPromptTime = clock)
            val profile =
                ProviderProfile(
                    id = "codex-test",
                    name = "Codex test",
                    adapter = ProviderAdapter.CODEX_CLI,
                    baseUrl = "",
                    defaultModel = "gpt-test",
                    options = mapOf(CodexCliProvider.OPTION_EXECUTABLE_PATH to executable.toString()),
                )
            try {
                val responses =
                    provider
                        .streamReactive(ChatRequestContext(listOf(Message("user", "hello")), providerProfile = profile))
                        .collectList()
                        .awaitSingle()

                assertEquals(parts, responses.dropLast(1).map { it.message.content })
                val timestamp = "Current date and time: 2026-08-27T15:42:00+02:00"

                fun assertWireTime() {
                    val thread =
                        Json
                            .parseToJsonElement(Files.readString(directory.resolve("thread-start.json")))
                            .jsonObject
                            .getValue("params")
                            .jsonObject
                    assertEquals(timestamp, thread.getValue("developerInstructions").jsonPrimitive.content)
                    assertTrue(timestamp !in Files.readString(directory.resolve("turn-start.json")))
                }

                assertWireTime()
                val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
                provider.visionReactive(png, "describe image", profile.defaultModel, profile).awaitSingle()
                assertWireTime()
                val turn = Files.readString(directory.resolve("turn-start.json"))
                assertTrue(turn.contains("describe image"))
                assertTrue(turn.contains("data:image/png;base64,"))
            } finally {
                fixture.deleteRecursively(directory)
            }
        }

    @Test
    fun `provider boundary maps Codex reasoning and completion fields`() {
        val response =
            ChatResponse(
                listOf(Generation(AssistantMessage("answer"), ChatGenerationMetadata.builder().finishReason("stop").build())),
                ChatResponseMetadata
                    .builder()
                    .model("gpt-test")
                    .keyValue("codexItemId", "item-8")
                    .keyValue("codexReasoning", "planning")
                    .build(),
            )

        val message = response.toCodexProviderMessage()
        val turn = response.toCodexProviderTurn("fallback")

        assertEquals("answer", message.content)
        assertEquals("planning", turn.reasoning)
        assertTrue(turn.reasoningIsSummary)
        assertEquals(ProviderFinishReason.STOP, turn.finishReason)
        assertEquals("item-8", turn.metadata.responseId)
    }

    @Test
    fun `profileless operations fail explicitly`() =
        runBlocking {
            val provider = CodexCliProvider(mockk(), mockk(), mockk())

            assertFailsWith<IllegalStateException> { provider.chatReactive(listOf(Message("user", "hello"))).awaitSingle() }
            assertFailsWith<IllegalStateException> {
                provider.streamReactive(listOf(Message("user", "hello"))).collectList().awaitSingle()
            }
            assertFailsWith<IllegalStateException> { provider.visionReactive(byteArrayOf(), "describe").awaitSingle() }
            assertFailsWith<IllegalStateException> { provider.getModelsReactive().awaitSingle() }
            assertEquals(emptyList(), provider.embeddingsReactive("text").awaitSingle())
            assertEquals(true, provider.isConnected())
            assertEquals(false, provider.checkConnectionReactive().awaitSingle())
            assertEquals("model", provider.getModelDetailsReactive("model").awaitSingle().model)
        }
}
