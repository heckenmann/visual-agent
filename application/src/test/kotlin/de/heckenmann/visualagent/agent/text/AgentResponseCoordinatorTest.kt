package de.heckenmann.visualagent.agent.text

import de.heckenmann.visualagent.agent.ChatRequestContext
import de.heckenmann.visualagent.agent.ChatResponse
import de.heckenmann.visualagent.agent.ConversationOpsProvider
import de.heckenmann.visualagent.agent.LLMProvider
import de.heckenmann.visualagent.agent.Message
import de.heckenmann.visualagent.agent.ProviderReplayState
import de.heckenmann.visualagent.agent.ToolId
import de.heckenmann.visualagent.agent.ToolResult
import de.heckenmann.visualagent.agent.context.MainToolDiscoveryPrompt
import de.heckenmann.visualagent.agent.tools.ToolCallEvent
import de.heckenmann.visualagent.agent.tools.ToolEventBus
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import reactor.core.publisher.Mono
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AgentResponseCoordinatorTest {
    private val provider = mockk<LLMProvider>()
    private val events = ConcurrentHashMap<String, MutableList<ToolCallEvent>>()
    private val requests = mutableListOf<ChatRequestContext>()
    private val conversationOps =
        ConversationOpsProvider(mockk<ToolEventBus>(relaxed = true)).apply {
            setBuildMainRequest { history, requestId, _, _ ->
                ChatRequestContext(history, metadata = mapOf("requestId" to requestId.orEmpty())).also(requests::add)
            }
            setBuildMainSystemContextPrompt { "system context" }
            setLoadRecentHistoryFromDb { listOf(Message("user", "question")) }
            setLoadMainAgentContextFromDb { _, _ -> listOf(Message("user", "question")) }
        }
    private val coordinator =
        AgentResponseCoordinator(
            llmProvider = provider,
            conversationOps = conversationOps,
        )

    @Test
    fun `normalization handles blank tool-only repeated and regular text`() {
        assertEquals("", coordinator.normalizeAssistantContent(" "))
        assertEquals(
            "",
            coordinator.normalizeAssistantContent("""```json {"tool_calls": []} ```"""),
        )
        assertTrue(coordinator.normalizeAssistantContent("repeat pattern ".repeat(60)).contains("malformed"))
        assertEquals("answer", coordinator.normalizeAssistantContent("  answer  "))
        assertEquals("answer", coordinator.normalizeAssistantContent("<think>planning</think>answer"))
        assertEquals("Deutsch", coordinator.normalizeAssistantContent("assistantDeutsch"))
        assertEquals("answer", coordinator.normalizeAssistantContent("assistant: answer"))
        assertEquals("answer", coordinator.normalizeAssistantContent("<|assistant|> answer"))
        assertEquals("", coordinator.normalizeAssistantPresentationContent(" "))
        assertEquals("", coordinator.normalizeAssistantPresentationContent("""{"tool_calls": []}"""))
    }

    @Test
    fun `presentation normalization keeps separate thinking blocks`() {
        val content = "<think>first</think><think>second</think>answer"

        assertEquals(content, coordinator.normalizeAssistantPresentationContent(content))
        assertEquals("Deutsch", coordinator.normalizeAssistantPresentationContent("assistantDeutsch"))
        assertEquals("answer", coordinator.removeThinkingMarkup(content))
    }

    @Test
    fun `provider history removes unfinished thinking blocks`() {
        assertEquals("answer", coordinator.removeThinkingMarkup("answer<think>unfinished reasoning"))
        assertEquals("before", coordinator.removeThinkingMarkup("before<think>unfinished reasoning"))
    }

    @Test
    fun `blank response is finalized from captured tool results`() =
        runTest {
            conversationOps.finishedToolEventsByRequestId["request-1"] = mutableListOf(toolEvent(success = true))
            every { provider.chatReactive(any<ChatRequestContext>()) } returnsMany
                listOf(Mono.just(response("")), Mono.just(response("Final answer from tool output")))

            val result = coordinator.generateAssistantContentWithRepetitionGuard("request-1")

            assertEquals("Final answer from tool output", result)
            assertFalse(events.containsKey("request-1"))
            assertEquals(2, requests.size)
            assertEquals("request-1", requests.first().metadata["requestId"])
            assertEquals("request-1:finalize", requests.last().metadata["requestId"])
        }

    @Test
    fun `tool finalization does not advertise direct access to tools`() =
        runTest {
            val catalog = setOf(ToolId("workspace:file"))
            conversationOps.setBuildMainRequest { history, _, _, allowTools ->
                val enabled = if (allowTools) catalog else emptySet()
                val inventory = MainToolDiscoveryPrompt.compose(catalog, enabled, emptyMap())
                ChatRequestContext(listOf(Message("system", inventory)) + history, enabledTools = enabled)
            }
            conversationOps.finishedToolEventsByRequestId["inventory"] = mutableListOf(toolEvent(success = true))
            every { provider.chatReactive(any<ChatRequestContext>()) } answers {
                requests += firstArg<ChatRequestContext>()
                Mono.just(response("Final answer"))
            }

            assertEquals("Final answer", coordinator.completeToolOnlyTurnWithFollowup("inventory"))

            val finalizer = requests.single()
            assertTrue(finalizer.enabledTools.isEmpty())
            val catalogPrompt = finalizer.messages.first().content
            assertTrue("- workspace:file [-] []" in catalogPrompt, catalogPrompt)
            assertFalse("- workspace:file [+]" in catalogPrompt, catalogPrompt)
        }

    @Test
    fun `repeated response is retried with anti-repetition instruction`() =
        runTest {
            every { provider.chatReactive(any<ChatRequestContext>()) } returnsMany
                listOf(Mono.just(response("repeat pattern ".repeat(60))), Mono.just(response("clean retry")))

            val result = coordinator.generateAssistantContentWithRepetitionGuard("request-2")

            assertEquals("clean retry", result)
            assertEquals(2, requests.size)
            assertTrue(
                requests
                    .last()
                    .messages
                    .first()
                    .content
                    .contains("question"),
            )
        }

    @Test
    fun `normal answer preserves native replay while normalizing visible whitespace`() =
        runTest {
            val replay = replay("normal")
            val answer = response(" answer ")
            every { provider.chatReactive(any<ChatRequestContext>()) } returns
                Mono.just(answer.copy(message = answer.message.copy(providerReplay = replay)))

            val result = coordinator.generateAssistantMessageWithRepetitionGuard("native-normal")

            assertEquals("answer", result.content)
            assertEquals(replay, result.providerReplay)
        }

    @Test
    fun `repetition retry keeps only the replacement answers native replay`() =
        runTest {
            val malformed = response("repeat pattern ".repeat(60))
            val replacement = response("clean answer")
            every { provider.chatReactive(any<ChatRequestContext>()) } returnsMany
                listOf(
                    Mono.just(malformed.copy(message = malformed.message.copy(providerReplay = replay("discarded")))),
                    Mono.just(replacement.copy(message = replacement.message.copy(providerReplay = replay("retry")))),
                )

            val result = coordinator.generateAssistantMessageWithRepetitionGuard("native-retry")

            assertEquals("clean answer", result.content)
            assertEquals(replay("retry"), result.providerReplay)
        }

    @Test
    fun `tool finalization retains the final answers native replay`() =
        runTest {
            conversationOps.finishedToolEventsByRequestId["native-tools"] = mutableListOf(toolEvent(success = true))
            val answer = response("finalized answer")
            every { provider.chatReactive(any<ChatRequestContext>()) } returnsMany
                listOf(
                    Mono.just(response("")),
                    Mono.just(answer.copy(message = answer.message.copy(providerReplay = replay("finalized")))),
                )

            val result = coordinator.generateAssistantMessageWithRepetitionGuard("native-tools")

            assertEquals("finalized answer", result.content)
            assertEquals(replay("finalized"), result.providerReplay)
        }

    @Test
    fun `tool followup returns null when no events exist`() =
        runTest {
            assertNull(coordinator.completeToolOnlyTurnWithFollowup("missing"))
        }

    private fun replay(marker: String) = ProviderReplayState("openai.responses.parts.v1", "profile", "model", marker)

    private fun response(content: String) =
        ChatResponse(
            model = "test-model",
            message = Message("assistant", content),
            done = true,
        )

    private fun toolEvent(success: Boolean) =
        ToolCallEvent(
            toolId = "file:read",
            functionName = "file_read",
            inputJson = "{}",
            context = emptyMap(),
            result =
                de.heckenmann.visualagent.agent.tools.api
                    .ToolResult("file:read", success, "file content"),
            startedAtUtc = Instant.EPOCH,
            finishedAtUtc = Instant.EPOCH,
            durationMillis = 1,
        )
}
