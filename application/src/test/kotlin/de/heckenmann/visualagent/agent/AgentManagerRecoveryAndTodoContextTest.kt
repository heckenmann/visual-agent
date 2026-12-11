package de.heckenmann.visualagent.agent
import de.heckenmann.visualagent.agent.config.AgentToolConfigService
import de.heckenmann.visualagent.agent.tools.ToolEventBus
import de.heckenmann.visualagent.config.AppConfigBean
import de.heckenmann.visualagent.todo.TodoEventBus
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import reactor.core.publisher.Mono
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@de.heckenmann.visualagent.testsupport.DatabaseTest
class AgentManagerRecoveryAndTodoContextTest {
    @Test
    fun `main request includes current todo list in system context`() =
        runBlocking {
            val db =
                de.heckenmann.visualagent.testsupport.KnowledgeDbTestFactory
                    .create("jdbc:h2:mem:test")
            val provider = mockk<LLMProvider>(relaxed = true)
            val requestSlot = slot<ChatRequestContext>()
            every { provider.chatReactive(capture(requestSlot)) } returns
                Mono.just(
                    ChatResponse(
                        model = "test",
                        message = Message("assistant", "ok"),
                        done = true,
                    ),
                )
            val appConfig = AppConfigBean(db)
            val manager = AgentManager(db, provider, AgentToolConfigService(db), ToolEventBus(), TodoEventBus(), appConfig)
            val previousInstruction = appConfig.userModelInstruction
            try {
                appConfig.userModelInstruction = "Always answer in German."
                manager.todoManager.add("Implement worker orchestration")

                manager.sendMessage("Start")

                val systemMessages = requestSlot.captured.messages.filter { it.role == "system" }
                val policy = systemMessages.first()
                val runtimeState = requestSlot.captured.messages.first { it.content.contains("## Runtime State") }
                assertTrue(policy.content.contains("Use only the functions supplied in the native tool schemas"))
                assertTrue(policy.content.contains("Never serialize, imitate, or describe a function call as response text"))
                assertFalse(policy.content.contains("agent:list"))
                assertTrue(policy.content.contains("Always answer in German."))
                assertTrue(runtimeState.content.contains("Implement worker orchestration"))
                assertTrue(runtimeState.role == "assistant")
            } finally {
                appConfig.userModelInstruction = previousInstruction
            }
        }

    @Test
    fun `explicit follow-up includes the interrupted conversation in model context`() =
        runBlocking {
            val tempDb = createTempDirectory("visual-agent-resume-test").resolve("resume.db").toString()
            val db =
                de.heckenmann.visualagent.testsupport.KnowledgeDbTestFactory
                    .create(tempDb)
            db.saveConversationMessage("main", "user", "Please continue after restart")

            val provider = mockk<LLMProvider>(relaxed = true)
            every { provider.checkConnectionReactive() } returns Mono.just(true)
            val requestSlot = slot<ChatRequestContext>()
            every { provider.chatReactive(capture(requestSlot)) } returns
                Mono.just(
                    ChatResponse(
                        model = "test",
                        message = Message("assistant", "Recovered and continued."),
                        done = true,
                    ),
                )
            val manager =
                AgentManager(
                    db,
                    provider,
                    AgentToolConfigService(db),
                    ToolEventBus(),
                    TodoEventBus(),
                    AppConfigBean(db),
                )
            try {
                verify(exactly = 0) { provider.chatReactive(any<ChatRequestContext>()) }
                assertEquals("Recovered and continued.", manager.sendMessage("Continue now"))
                val userMessages =
                    requestSlot.captured.messages
                        .filter { it.role == "user" }
                        .map { it.content }
                assertTrue(userMessages.any { it.contains("Please continue after restart") })
                assertTrue(userMessages.last().contains("Continue now"))
                val messages = db.getConversationMessages("main")
                assertTrue(messages.any { it.role == "assistant" && it.content.contains("Recovered and continued.") })
                verify(exactly = 1) { provider.chatReactive(any<ChatRequestContext>()) }
            } finally {
                manager.destroy()
                db.close()
            }
        }

    @Test
    fun `provider failure is recorded only after an explicit follow-up`() =
        runBlocking {
            val tempDb = createTempDirectory("visual-agent-resume-failure-test").resolve("resume.db").toString()
            val db =
                de.heckenmann.visualagent.testsupport.KnowledgeDbTestFactory
                    .create(tempDb)
            db.saveConversationMessage("main", "user", "Please continue after restart")

            val provider = mockk<LLMProvider>(relaxed = true)
            every { provider.checkConnectionReactive() } returns Mono.just(true)
            every { provider.chatReactive(any<ChatRequestContext>()) } returns
                Mono.error(IllegalStateException("401 invalid api key"))
            val manager =
                AgentManager(
                    db,
                    provider,
                    AgentToolConfigService(db),
                    ToolEventBus(),
                    TodoEventBus(),
                    AppConfigBean(db),
                )
            try {
                assertEquals(listOf("user"), db.getConversationMessages("main").map { it.role })
                verify(exactly = 0) { provider.chatReactive(any<ChatRequestContext>()) }
                val failure = manager.sendMessage("Continue now")
                assertTrue(failure.contains("Authentication failed"))
                val messages = db.getConversationMessages("main")
                assertEquals(listOf("user", "user", "assistant"), messages.map { it.role })
                assertEquals(failure, messages.last().content)
            } finally {
                manager.destroy()
                db.close()
            }
        }
}
