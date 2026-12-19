/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.agent

import de.heckenmann.danny.agent.config.AgentToolConfigService
import de.heckenmann.danny.agent.tools.ToolEventBus
import de.heckenmann.danny.config.AppConfigBean
import de.heckenmann.danny.testsupport.seedDefaultTestAgents
import de.heckenmann.danny.todo.TodoEventBus
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.reactor.mono

/**
 * Shared instant-response fixture for terminal todo notification tests.
 */
internal fun createInstantTodoAgentManager(): TodoAgentManagerFixture {
    val db =
        de.heckenmann.danny.testsupport.KnowledgeDbTestFactory
            .create("jdbc:h2:mem:test")
    val provider = mockk<LLMProvider>(relaxed = true)
    seedDefaultTestAgents(db)
    coEvery { provider.isConnected() } returns true
    every { provider.chatReactive(any<ChatRequestContext>()) } returns
        mono {
            ChatResponse(
                model = "test",
                message = Message("assistant", "Task completed"),
                done = true,
            )
        }
    return TodoAgentManagerFixture(
        manager =
            AgentManager(
                db,
                provider,
                AgentToolConfigService(db),
                ToolEventBus(),
                TodoEventBus(),
                AppConfigBean(db),
            ),
        provider = provider,
    )
}

/**
 * Test fixture exposing an agent manager and its provider spy.
 */
internal data class TodoAgentManagerFixture(
    /** Agent manager configured with the fixture's test persistence and ports. */
    val manager: AgentManager,
    /** Provider spy used to assert the manager's model interactions. */
    val provider: LLMProvider,
)
