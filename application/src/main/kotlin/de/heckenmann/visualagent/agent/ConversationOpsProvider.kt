package de.heckenmann.visualagent.agent

import de.heckenmann.visualagent.agent.tools.ToolCallEvent
import de.heckenmann.visualagent.agent.tools.ToolCallPhase
import de.heckenmann.visualagent.agent.tools.ToolEventBus
import java.util.concurrent.ConcurrentHashMap

/**
 * Provides conversation operations for coordinator beans, breaking the circular
 * dependency between [AgentManager] and the coordinators.
 *
 * [AgentManager] wires the lambdas via [setBuildMainRequest], [setBuildMainSystemContextPrompt],
 * [setLoadRecentHistoryFromDb], [setLoadMainAgentContextFromDb], and [setPersistMessage] during its `init` block.
 */
class ConversationOpsProvider(
    private val toolEventBus: ToolEventBus,
) {
    val finishedToolEventsByRequestId = ConcurrentHashMap<String, MutableList<ToolCallEvent>>()

    private var buildMainRequest: ((List<Message>, String?, CancellationToken?, Boolean) -> ChatRequestContext)? = null
    private var buildMainSystemContextPrompt: (() -> String)? = null
    private var loadRecentHistoryFromDb: ((Int) -> List<Message>)? = null
    private var loadMainAgentContextFromDb: ((Int, Int) -> List<Message>)? = null
    private var persistMessage: ((Message) -> Message)? = null
    private var beginRequest: (() -> String)? = null

    /** Sets the database-backed registration callback for delayed conversation producers. */
    fun setBeginConversationRequest(fn: () -> String) {
        beginRequest = fn
    }

    /** Registers work before scheduling and returns its reset-protected identity. */
    fun beginConversationRequest(): String = checkNotNull(beginRequest) { "beginRequest not wired; ensure AgentManager.init completed" }()

    /**
     * Sets the lambda for building a main-agent chat request.
     */
    fun setBuildMainRequest(fn: (List<Message>, String?, CancellationToken?, Boolean) -> ChatRequestContext) {
        buildMainRequest = fn
    }

    /**
     * Sets the lambda for building the main-agent system context prompt.
     */
    fun setBuildMainSystemContextPrompt(fn: () -> String) {
        buildMainSystemContextPrompt = fn
    }

    /**
     * Sets the lambda for loading recent conversation history from the database.
     */
    fun setLoadRecentHistoryFromDb(fn: (Int) -> List<Message>) {
        loadRecentHistoryFromDb = fn
    }

    /** Sets the lambda for loading complete source history for the main agent. */
    fun setLoadMainAgentContextFromDb(fn: (Int, Int) -> List<Message>) {
        loadMainAgentContextFromDb = fn
    }

    /**
     * Sets the lambda for persisting a message to the database.
     */
    fun setPersistMessage(fn: (Message) -> Message) {
        persistMessage = fn
    }

    /**
     * Builds a main-agent chat request from the given history, optional request ID, and cancellation token.
     */
    fun buildMainRequest(
        history: List<Message>,
        requestId: String? = null,
        token: CancellationToken? = null,
        allowTools: Boolean = true,
    ): ChatRequestContext =
        checkNotNull(
            buildMainRequest,
        ) { "buildMainRequest not wired; ensure AgentManager.init completed" }(history, requestId, token, allowTools)

    /**
     * Builds the main-agent system context prompt string.
     */
    fun buildMainSystemContextPrompt(): String =
        checkNotNull(buildMainSystemContextPrompt) { "buildMainSystemContextPrompt not wired; ensure AgentManager.init completed" }()

    /**
     * Loads recent conversation history from the database, up to [limit] messages.
     */
    fun loadRecentHistoryFromDb(limit: Int = 20): List<Message> =
        checkNotNull(loadRecentHistoryFromDb) { "loadRecentHistoryFromDb not wired; ensure AgentManager.init completed" }(limit)

    /** Loads the bounded, provider-facing context projection for the main agent. */
    fun loadMainAgentContextFromDb(
        userTurnLimit: Int = Int.MAX_VALUE,
        recordLimit: Int = Int.MAX_VALUE,
    ): List<Message> =
        checkNotNull(loadMainAgentContextFromDb) {
            "loadMainAgentContextFromDb not wired; ensure AgentManager.init completed"
        }(userTurnLimit, recordLimit)

    /**
     * Persists a message to the database and returns the saved message.
     */
    fun persist(message: Message): Message =
        checkNotNull(persistMessage) { "persistMessage not wired; ensure AgentManager.init completed" }(message)

    /**
     * Persists main-agent tool history and collects finished tool calls for response processing.
     */
    fun registerToolEventListener(recordToolCall: (ToolCallEvent) -> Unit): AutoCloseable =
        toolEventBus.addListener { event ->
            val requestId = event.context["requestId"]?.toString().orEmpty()
            if (requestId.isBlank()) return@addListener
            if (event.context["agent"] == "main" && event.phase != ToolCallPhase.UPDATED) recordToolCall(event)
            if (event.phase == ToolCallPhase.FINISHED) {
                finishedToolEventsByRequestId.computeIfAbsent(requestId) { mutableListOf() }.add(event)
            }
        }
}
