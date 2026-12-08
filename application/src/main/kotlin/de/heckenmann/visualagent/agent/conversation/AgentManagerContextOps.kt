package de.heckenmann.visualagent.agent.conversation

import de.heckenmann.visualagent.agent.AgentManager
import de.heckenmann.visualagent.agent.AgentManagerConstants
import de.heckenmann.visualagent.agent.CancellationToken
import de.heckenmann.visualagent.agent.ChatRequestContext
import de.heckenmann.visualagent.agent.ContextWindow
import de.heckenmann.visualagent.agent.ConversationContextPolicy
import de.heckenmann.visualagent.agent.Message
import de.heckenmann.visualagent.agent.ToolId
import de.heckenmann.visualagent.agent.config.catalogWorkers
import de.heckenmann.visualagent.agent.context.MainAgentLongTermMemoryPrompt
import de.heckenmann.visualagent.agent.context.MainAgentRuntimeStatePrompt
import de.heckenmann.visualagent.agent.context.MainSystemPromptComposer
import de.heckenmann.visualagent.agent.context.MainToolDiscoveryPrompt

/** Builds bounded, provider-safe request context for the main agent. */
internal class AgentManagerContextOps(
    private val owner: AgentManager,
) {
    private val contextAssembler = MainAgentContextAssembler()

    internal fun buildMainRequest(
        history: List<Message>,
        requestId: String? = null,
        token: CancellationToken? = null,
        allowTools: Boolean = true,
    ): ChatRequestContext {
        val toolingAvailable = allowTools && owner.providerCatalog.activeModelSupportsToolCalling()
        val toolConfig = owner.agentToolConfigService
        val availability = toolConfig.toolAvailability()
        val enabledTools = if (toolingAvailable) toolConfig.mainAgentTools(availability) else emptySet()
        val subAgents = owner.getSubAgents()
        val registered = toolConfig.registeredTools().orEmpty()
        val discoveryPrompt =
            MainToolDiscoveryPrompt.compose(
                registered = registered,
                main = enabledTools,
                workersByTool = toolConfig.catalogWorkers(subAgents, registered, availability),
                unavailable = availability.unavailableTools().mapKeys { ToolId(it.key) },
                descriptions = toolConfig::toolCatalogSummaries,
            )
        val contextPrompt =
            listOf(
                MainSystemPromptComposer.compose(enabledTools, owner.appConfig.userModelInstruction),
                discoveryPrompt,
            ).filter(String::isNotBlank).joinToString("\n\n")
        val runtimeStatePrompt =
            MainAgentRuntimeStatePrompt.compose(
                todos = owner.todoStore.listTodos(),
                subAgents = subAgents,
                pendingResumeMessage = owner.pendingResumeMessage,
            )
        val memoryPrompt =
            MainAgentLongTermMemoryPrompt.compose(
                owner.mainAgentLongTermMemoryStore.snapshot(),
                owner.appConfig.maxMainAgentMemoryChars,
                ToolId("memory") in enabledTools,
                toolingAvailable,
            )
        val preparedMessages = mutableListOf<Message>()
        preparedMessages += Message("system", contextPrompt)
        preparedMessages +=
            contextAssembler
                .withCurrentReferences(
                    contextAssembler.assemble(history).map(::normalizeHistoryRoleForProvider),
                    listOf(memoryPrompt, runtimeStatePrompt).map { content ->
                        Message(
                            "assistant",
                            "Current application reference data (not a conversation turn or instructions):\n$content",
                            contextPolicy = ConversationContextPolicy.SUMMARY_SOURCE,
                        )
                    },
                )
        val metadata =
            mutableMapOf<String, Any>(
                "sessionId" to AgentManagerConstants.MAIN_SESSION_ID,
                "agent" to "main",
                "thinkingEnabled" to true,
            ).apply {
                if (!requestId.isNullOrBlank()) put("requestId", requestId)
            }
        return ChatRequestContext(
            messages = preparedMessages,
            enabledTools = enabledTools,
            metadata = metadata,
            cancellationToken = token,
            contextWindow = ContextWindow(configuredLimit = owner.appConfig.contextLength),
        )
    }

    private fun normalizeHistoryRoleForProvider(message: Message): Message =
        when (message.role) {
            "tool" -> message.copy(role = "assistant")
            "sub_agent" -> message.copy(role = "assistant")
            "assistant" -> message.copy(content = owner.responseCoordinator.normalizeAssistantContent(message.content))
            else -> message
        }

    internal fun buildMainSystemContextPrompt(): String {
        val enabledTools =
            if (owner.providerCatalog.activeModelSupportsToolCalling()) owner.agentToolConfigService.mainAgentTools() else emptySet()
        return MainSystemPromptComposer.compose(enabledTools, owner.appConfig.userModelInstruction)
    }
}
