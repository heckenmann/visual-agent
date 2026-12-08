package de.heckenmann.visualagent.agent.tools.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import mu.KotlinLogging
import reactor.core.publisher.Flux
import reactor.core.publisher.Sinks
import java.time.Instant

/**
 * Stable identifier for a model-callable tool.
 *
 * @property value External identifier such as `workspace:file` or `ui`
 */
@JvmInline
value class ToolId(
    val value: String,
)

/**
 * Provider-neutral description of a callable tool.
 *
 * @property id Stable tool identifier
 * @property name Provider-safe function name
 * @property description Description presented to the model
 * @property inputSchema JSON schema for tool input
 */
data class ToolDefinition(
    val id: ToolId,
    val name: String,
    val description: String,
    val inputSchema: String,
    /** Conservative scheduling policy for independent bulk calls. */
    val batchSafety: ToolBatchSafety = ToolBatchSafety.SEQUENTIAL_ONLY,
    /** A runtime limitation, independent of user and agent permissions. */
    val unavailableReason: String? = null,
    /** Optional reference text, rendered on demand rather than sent with function schemas. */
    val help: String? = null,
    /** Whether the built-in tool declared its schema through the shared input contract. */
    val usesAnnotatedInput: Boolean = false,
) {
    /** Defines a built-in tool from its typed input contract. */
    constructor(
        id: ToolId,
        name: String,
        description: String,
        input: AnnotatedToolInput,
        batchSafety: ToolBatchSafety = ToolBatchSafety.SEQUENTIAL_ONLY,
        unavailableReason: String? = null,
        help: String? = null,
    ) : this(id, name, description, input.schema, batchSafety, unavailableReason, help, true)
}

/**
 * Structured result returned by a tool execution.
 *
 * @property toolId Tool that produced the result
 * @property success Whether execution succeeded
 * @property content Human-readable result payload
 * @property error Optional error detail for failed execution
 * @property data Explicit structured payload when a tool intentionally returns JSON data
 */
@Serializable
data class ToolResult(
    val toolId: String,
    val success: Boolean,
    val content: String,
    val error: String? = null,
    val data: JsonElement? = null,
)

/** Machine-readable category for a model-visible tool failure. */
@Serializable
public enum class ToolErrorCode {
    INVALID_ARGUMENT,
    NOT_FOUND,
    UNAVAILABLE,
    TIMEOUT,
    CANCELLED,
    PERMISSION_DENIED,
    EXECUTION_FAILED,
    MALFORMED_RESULT,
}

/** Safe, actionable failure information returned to a model by a tool callback. */
@Serializable
public data class ToolError(
    val code: ToolErrorCode,
    val message: String,
    val remediation: String,
    val retryable: Boolean,
)

/**
 * Canonical JSON-only result returned from every provider-facing tool callback.
 *
 * @property toolId Stable identifier of the tool that was invoked
 * @property success Whether execution completed successfully
 * @property data Typed JSON payload, or [JsonNull] when no payload is available
 * @property error Safe actionable failure information, or `null` for successful calls
 */
@Serializable
public data class ToolResultEnvelope(
    val toolId: String,
    val success: Boolean,
    val data: JsonElement = JsonNull,
    val error: ToolError? = null,
) {
    init {
        require(success == (error == null)) { "Successful tool results must not contain errors and failed results must contain one." }
    }
}

/**
 * Lifecycle event emitted around one tool call.
 *
 * @property toolId Stable tool identifier
 * @property functionName Provider-facing callback name
 * @property phase Lifecycle phase
 * @property inputJson Sanitized model input from lifecycle events
 * @property context Request-scoped execution metadata
 * @property result Current structured result
 * @property startedAtUtc Start timestamp
 * @property finishedAtUtc Finish timestamp
 * @property durationMillis Elapsed wall-clock time
 */
data class ToolCallEvent(
    val toolId: String,
    val functionName: String,
    val phase: ToolCallPhase,
    val inputJson: String,
    val context: Map<String, Any>,
    val result: ToolResult,
    val startedAtUtc: Instant,
    val finishedAtUtc: Instant,
    val durationMillis: Long,
)

/**
 * Lifecycle phase of a tool call.
 */
enum class ToolCallPhase {
    STARTED,
    FINISHED,
}

/**
 * In-process publisher for tool lifecycle events.
 *
 * The application supplies the Spring bean and connects listeners during composition.
 */
class ToolEventBus {
    private val logger = KotlinLogging.logger {}
    private val emissionLock = Any()
    private val eventSink = Sinks.many().multicast().onBackpressureBuffer<ToolCallEvent>(EVENT_BUFFER_CAPACITY, false)

    /**
     * Hot stream of ordered lifecycle events with no replay and a bounded 256-entry buffer.
     *
     * The application supplies this compatibility publisher; server consumers should prefer
     * the Spring-managed tool event bus when available.
     */
    val events: Flux<ToolCallEvent> = eventSink.asFlux()

    /**
     * Register a listener for future events.
     *
     * @param listener Callback invoked for each event
     * @return Handle that removes the listener when closed
     */
    fun addListener(listener: (ToolCallEvent) -> Unit): AutoCloseable {
        val subscription =
            events.subscribe(
                { event ->
                    runCatching { listener(event) }
                        .onFailure { error -> logger.warn(error) { "Tool lifecycle compatibility listener failed." } }
                },
                { error -> logger.warn(error) { "Tool lifecycle compatibility stream terminated." } },
            )
        return AutoCloseable(subscription::dispose)
    }

    /**
     * Publish an event to all registered listeners.
     *
     * @param event Event to publish
     */
    fun publish(event: ToolCallEvent) {
        synchronized(emissionLock) {
            val result = eventSink.tryEmitNext(event)
            check(result == Sinks.EmitResult.OK) { "Unable to emit tool lifecycle event: $result" }
        }
    }

    private companion object {
        const val EVENT_BUFFER_CAPACITY = 256
    }
}

/** Explicit scheduling policy; unknown tools never run concurrently. */
enum class ToolBatchSafety {
    SEQUENTIAL_ONLY,
    READ_ONLY_PARALLEL,
    EXCLUSIVE,
}
