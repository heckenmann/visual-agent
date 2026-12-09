package de.heckenmann.visualagent.protocol

import kotlinx.serialization.Serializable
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/** Immutable conversation message transferred across the UI/server boundary. */
@Serializable
data class ConversationMessage(
    val role: String,
    val content: String,
    val metadata: String? = null,
    val images: List<String>? = null,
    val id: String? = null,
    val createdAtEpochMillis: Long? = null,
    val timelineSequence: Long? = null,
    val reasoning: String? = null,
    val telemetry: ConversationResponseTelemetry? = null,
    /** Explicit parent assistant-turn ID for a tool message; absent for legacy standalone rows. */
    val parentAssistantTurnId: String? = null,
    /** Provider declaration order for a tool call within its assistant turn. */
    val turnOrder: Int? = null,
    /** Whether this assistant message is a structural parent for one or more tool-call rows. */
    val assistantToolTurn: Boolean = false,
)

/** Safe per-response diagnostics displayed without parsing provider payloads in the UI. */
@Serializable
data class ConversationResponseTelemetry(
    val model: String,
    val finishReason: String? = null,
    val totalMillis: Long? = null,
    val timeToFirstTokenMillis: Long? = null,
    val promptEvaluationMillis: Long? = null,
    val generationMillis: Long? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val totalTokens: Int? = null,
)

/** Page of persisted conversation messages returned by the server. */
@Serializable
data class ConversationHistoryPage(
    val messages: List<ConversationMessage>,
    val offset: Int,
    val hasMore: Boolean,
    val nextOffset: Int = offset + messages.size,
)

/** Carries one user-submitted message and its conversation entry identities. */
data class ConversationStreamRequest(
    val userEntryId: String,
    val assistantEntryId: String,
    /** Text explicitly sent by the user with this request. */
    val content: String,
    /** Optional request-scoped source for data the server later asks the client to provide. */
    val clientDataRequester: ClientDataRequestPort? = null,
) {
    init {
        require(userEntryId != assistantEntryId) { "Conversation entry IDs must differ" }
        requireCanonicalUuid(userEntryId)
        requireCanonicalUuid(assistantEntryId)
        require(content.isNotBlank()) { "Conversation text must not be blank" }
        require(content.toByteArray(Charsets.UTF_8).size.toLong() <= MAX_CONVERSATION_TEXT_BYTES) {
            "Conversation text exceeds the maximum payload size"
        }
    }
}

private fun requireCanonicalUuid(value: String) {
    val isCanonical =
        runCatching {
            UUID.fromString(value).toString() == value
        }.getOrDefault(false)
    require(isCanonical) { "Conversation entry ID must be a canonical UUID" }
}

/** Cancellation handle that is safe to expose to a presentation client. */
interface CancellationToken {
    /** Whether cancellation has already been requested. */
    val isCancelled: Boolean

    /** Requests cancellation of the associated server operation. */
    fun cancel()

    /** Registers a callback invoked once cancellation is requested. */
    fun onCancelled(listener: () -> Unit)
}

/** Default thread-safe cancellation handle for local and remote UI clients. */
class CancellationTokenImpl : CancellationToken {
    private val cancelled = AtomicBoolean(false)
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    override val isCancelled: Boolean
        get() = cancelled.get()

    override fun cancel() {
        if (!cancelled.compareAndSet(false, true)) return
        listeners.forEach(::notifyCancellationListener)
        listeners.clear()
    }

    override fun onCancelled(listener: () -> Unit) {
        if (isCancelled) {
            notifyCancellationListener(listener)
        } else {
            listeners += listener
            if (isCancelled && listeners.remove(listener)) notifyCancellationListener(listener)
        }
    }

    private fun notifyCancellationListener(listener: () -> Unit) {
        runCatching(listener).fold(onSuccess = {}, onFailure = {})
    }
}

/** Transport-neutral conversation operations used by the Compose conversation panel. */
interface ConversationPort {
    /** Rewrites a draft through the interpolation model without sending or persisting it. */
    suspend fun interpolate(
        draft: String,
        token: CancellationToken,
    ): String

    /** Reads the newest persisted conversation page. */
    suspend fun latest(): ConversationHistoryPage

    /** Reads an older persisted conversation page. */
    suspend fun older(offset: Int): ConversationHistoryPage

    /** Streams one assistant response and invokes [onChunk] for each text delta. */
    suspend fun stream(
        request: ConversationStreamRequest,
        token: CancellationToken,
        onChunk: (ConversationStreamUpdate) -> Unit,
    ): ConversationStreamResult

    /** Resolves one Markdown image source through the server-owned media boundary. */
    suspend fun resolveImage(source: String): ConversationImageResolution

    /** Returns the currently visible conversation history. */
    suspend fun currentHistory(): List<ConversationMessage>

    /** Removes one persisted message and reports whether it existed. */
    fun deleteMessage(id: String): Boolean

    /** Replaces one persisted message and reports whether it existed. */
    fun updateMessage(
        id: String,
        content: String,
    ): Boolean

    /** Cancels active application work before clearing persisted conversation history. */
    fun cancelActiveWork()

    /** Confirms the persisted reset through [onCleared] before creating the fresh welcome message. */
    suspend fun clearAndCreateWelcome(onCleared: suspend () -> Unit = {}): ConversationClearResult

    /** Reads presentation preferences needed by the conversation panel. */
    fun preferences(): ConversationPreferences

    /** Persists presentation preferences needed by the conversation panel. */
    fun updatePreferences(preferences: ConversationPreferences)
}

/** One exact text delta assigned to its structural assistant-turn identity. */
@Serializable
data class ConversationStreamUpdate(
    val assistantTurnId: String,
    val textDelta: String,
    /** True when context fitting omitted history or regular tool schemas for this request. */
    val contextReduced: Boolean = false,
)

/** Completed result of a streamed conversation turn. */
data class ConversationStreamResult(
    val assistantMessage: ConversationMessage,
)

/** Result of clearing a conversation and composing its new welcome message. */
@Serializable
data class ConversationClearResult(
    val warning: String? = null,
)

/** Persisted conversation-panel preferences exposed through the protocol boundary. */
@Serializable
data class ConversationPreferences(
    val inputPlacement: ConversationInputPlacement = ConversationInputPlacement.CONVERSATION_MESSAGE,
    val queueFlushMode: String = "ONE_BY_ONE",
)

/** Controls where the conversation composer is rendered. */
enum class ConversationInputPlacement {
    /** Keep the composer at the bottom of the conversation panel. */
    FIXED,

    /** Render the composer as a message-like card at the latest conversation end. */
    CONVERSATION_MESSAGE,
}
