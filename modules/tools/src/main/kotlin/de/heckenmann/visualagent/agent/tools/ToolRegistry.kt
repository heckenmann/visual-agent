package de.heckenmann.visualagent.agent.tools

import de.heckenmann.visualagent.agent.tools.api.ToolDefinition
import de.heckenmann.visualagent.agent.tools.api.ToolId
import de.heckenmann.visualagent.agent.tools.api.ToolResult
import de.heckenmann.visualagent.agent.tools.api.toProviderJson
import mu.KotlinLogging
import reactor.core.publisher.Mono
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Provider-neutral registry and execution boundary for model-callable tools.
 *
 * Use cases: UC-0000019, UC-0000020, UC-0000042, UC-0000043, UC-0000044.
 */
class ToolRegistry(
    tools: List<VisualAgentTool>,
    private val toolEventBus: ToolEventBus,
    private val defaultTimeoutSeconds: () -> Int = { DEFAULT_TOOL_TIMEOUT_SECONDS },
) {
    private val logger = KotlinLogging.logger {}
    private val registeredTools = tools.toList()
    private val toolsById = registeredTools.associateBy { it.definition.id }
    private val reactiveExecution = ReactiveToolExecution(toolEventBus)

    init {
        validateDefinitions()
    }

    /**
     * Return all registered application tool IDs.
     *
     * @return Tool IDs known by the registry
     * @see docs/usecases/uc_0000019_configure_agent_tools.md
     */
    fun allToolIds(): Set<ToolId> = toolsById.keys

    /**
     * Return all registered tool definitions.
     *
     * @return Tool definitions known by the registry
     * @see docs/usecases/uc_0000019_configure_agent_tools.md
     */
    fun toolDefinitions(): List<ToolDefinition> =
        toolsById.values
            .map(::definition)
            .sortedBy { it.id.value }

    /** Returns compact static descriptions without resolving runtime parameters or schemas. */
    fun catalogSummaries(): Map<ToolId, String> = toolsById.mapValues { (_, tool) -> tool.definition.catalogSummary(72) }

    /** Looks up only the descriptive text for an exact catalog identifier. */
    fun catalogDescription(id: ToolId): String? = toolsById[id]?.definition?.catalogSummary(120)

    /** Reports registered tools which cannot run in this runtime. */
    fun unavailableTools(): Map<ToolId, String> =
        buildMap {
            toolsById.forEach { (id, tool) -> tool.definition.unavailableReason?.let { put(id, it) } }
        }

    /** Returns the model-visible definition including readiness and common runtime parameters. */
    fun definition(tool: VisualAgentTool): ToolDefinition = tool.definition.forDiscovery()

    /** Returns the current provider-neutral runtime guidance for model instructions. */
    fun runtimeGuidance(): String = toolTimeoutGuidance(defaultTimeoutSeconds())

    /** Cancels a live invocation by trusted runtime identity, never by a model-provided command. */
    fun cancelLiveExecution(
        executionId: String,
        requestId: String?,
    ): Boolean = reactiveExecution.cancelLive(executionId, requestId)

    /** Returns active execution state for an explicitly attaching presentation client. */
    fun liveExecutionSnapshots(): List<ToolCallEvent> = reactiveExecution.liveSnapshots()

    /**
     * Resolve callable registered tools by ID.
     *
     * @param enabledTools Tool IDs requested for a model call
     * @return Matching registered tools in deterministic order
     * @see docs/usecases/uc_0000020_execute_tool_call.md
     */
    fun resolve(enabledTools: Set<ToolId>): List<VisualAgentTool> =
        enabledTools
            .mapNotNull(toolsById::get)
            .filter { it.definition.unavailableReason == null }
            .sortedBy { it.definition.name }

    /**
     * Executes one registered tool with lifecycle events, timeout handling, and cancellation.
     *
     * @param tool resolved tool
     * @param functionInput JSON arguments from the provider
     * @param context request-scoped metadata
     * @return Deferred serialized structured result
     * @see docs/usecases/uc_0000020_execute_tool_call.md
     */
    fun executeReactive(
        tool: VisualAgentTool,
        functionInput: String,
        context: Map<String, Any>,
    ): Mono<String> = executeReactiveResult(tool, functionInput, context).map(::serialize)

    private fun executeReactiveResult(
        tool: VisualAgentTool,
        functionInput: String,
        context: Map<String, Any>,
    ): Mono<ToolResult> {
        val definition = tool.definition
        val inputObject = parseObject(functionInput)
        return Mono.defer {
            val startedAt = Instant.now()
            runCatching {
                (context["taskToolAccess"] as? TaskToolAccess)?.requireAllowed(
                    definition.id.value,
                    inputObject,
                )
            }.exceptionOrNull()?.let { error ->
                return@defer Mono.just(
                    completeImmediately(
                        definition,
                        functionInput,
                        context,
                        startedAt,
                        failure(
                            definition.id.value,
                            error.message ?: "TASK_SCOPE_DENIED",
                        ),
                    ),
                )
            }
            val options =
                runCatching {
                    runtimeOptions(inputObject, defaultTimeoutSeconds()).also { options ->
                        require(!options.async || tool.allowsDetachedExecution) { "This tool must be awaited." }
                    }
                }.getOrElse { error ->
                    return@defer Mono.just(
                        completeImmediately(
                            definition,
                            functionInput,
                            context + mapOf("toolTimeoutSeconds" to defaultTimeoutSeconds()),
                            startedAt,
                            failure(
                                definition.id.value,
                                "TOOL_ARGUMENTS: ${error.message ?: "Invalid tool runtime arguments."}",
                            ),
                        ),
                    )
                }
            val deadlineNanos = deadlineNanos(context, options.timeoutSeconds)
            if (remainingNanos(deadlineNanos) <= 0L) {
                return@defer Mono.just(
                    completeImmediately(
                        definition,
                        functionInput,
                        context + mapOf("toolTimeoutSeconds" to options.timeoutSeconds),
                        startedAt,
                        timeoutFailure(definition.id.value, 0L),
                    ),
                )
            }
            val ownedCall = (context["toolExecutionScope"] as? ToolExecutionScope)?.register(definition.id.value, options.async)
            val execution =
                Mono
                    .defer {
                        (context["taskToolAccess"] as? TaskToolAccess)?.requireAllowed(definition.id.value, inputObject)
                        reactiveExecution.execute(
                            tool = tool,
                            definition = definition,
                            functionInput = functionInput,
                            context = context,
                            options = options,
                            deadlineNanos = deadlineNanos,
                            startedAt = startedAt,
                        )
                    }.doOnSuccess {
                        ownedCall?.finish(
                            it ?: failure(definition.id.value, "TOOL_CANCELLED: Tool returned no terminal result."),
                        )
                    }.doOnCancel { ownedCall?.finish(failure(definition.id.value, "TOOL_CANCELLED: Tool call was cancelled.")) }
                    .doOnError { ownedCall?.finish(failure(definition.id.value, "TOOL_EXECUTION: Tool execution failed.")) }
            if (options.async) {
                val subscription =
                    execution.subscribe(
                        {},
                        { error -> logger.warn(error) { "Asynchronous tool execution failed for toolId=${definition.id.value}." } },
                    )
                ownedCall?.attach(subscription)
                Mono.just(success(definition.id.value, "scheduled async tool call (timeout=${options.timeoutSeconds}s)"))
            } else {
                execution
            }
        }
    }

    /**
     * Executes a tool for a synchronous host callback such as Spring AI's [org.springframework.ai.tool.ToolCallback].
     *
     * This is a deliberate adapter boundary. Server-side tool execution itself remains [Mono]-based;
     * new server code must use [executeReactive] instead.
     */
    fun executeBlocking(
        tool: VisualAgentTool,
        functionInput: String,
        context: Map<String, Any>,
    ): String = serialize(executeBlockingResult(tool, functionInput, context))

    /** Executes a tool through the synchronous provider boundary and returns its structured result. */
    fun executeBlockingResult(
        tool: VisualAgentTool,
        functionInput: String,
        context: Map<String, Any>,
    ): ToolResult =
        checkNotNull(executeReactiveResult(tool, functionInput, context).block()) { "Tool execution completed without a result." }

    private fun deadlineNanos(
        context: Map<String, Any>,
        timeoutSeconds: Int,
    ): Long {
        val requested = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds.toLong())
        val inherited = context["toolDeadlineNanos"] as? Long
        return inherited?.coerceAtMost(requested) ?: requested
    }

    private fun remainingNanos(deadlineNanos: Long): Long = (deadlineNanos - System.nanoTime()).coerceAtLeast(0L)

    private fun completeImmediately(
        definition: ToolDefinition,
        functionInput: String,
        context: Map<String, Any>,
        startedAt: Instant,
        result: ToolResult,
    ): ToolResult {
        (context["toolExecutionScope"] as? ToolExecutionScope)
            ?.register(definition.id.value, false)
            ?.finish(result)
        publishEvent(
            definition,
            ToolCallPhase.STARTED,
            functionInput,
            context,
            ToolResult(definition.id.value, true, ""),
            startedAt,
            startedAt,
        )
        publishEvent(
            definition,
            ToolCallPhase.FINISHED,
            functionInput,
            context,
            result,
            startedAt,
            Instant.now(),
        )
        return result
    }

    private fun serialize(result: ToolResult): String = ToolResultNormalization.envelope(result).toProviderJson()

    private fun validateDefinitions() {
        val definitions = registeredTools.map(::definition)
        require(definitions.map { it.id }.distinct().size == definitions.size) {
            "Tool registry contains duplicate internal tool IDs."
        }
        definitions.forEach { definition ->
            val expectedFunctionName = definition.id.toFunctionName()
            require(definition.name == expectedFunctionName) {
                "Tool '${definition.id.value}' must use provider function name '$expectedFunctionName'."
            }
        }
        require(definitions.map { it.name }.distinct().size == definitions.size) {
            "Tool registry contains provider function name collisions."
        }
    }

    private fun publishEvent(
        definition: ToolDefinition,
        phase: ToolCallPhase,
        functionInput: String,
        context: Map<String, Any>,
        result: ToolResult,
        startedAt: Instant,
        finishedAt: Instant,
    ) {
        toolEventBus.publish(
            ToolCallEvent(
                toolId = definition.id.value,
                functionName = definition.name,
                providerToolCallId = context["providerToolCallId"] as? String,
                requestId = context["requestId"] as? String,
                round = context["toolCallRound"] as? Int,
                sequence = context["toolCallSequence"] as? Int,
                parentAssistantTurnId = context["parentAssistantTurnId"] as? String,
                phase = phase,
                inputJson = functionInput,
                context = context,
                result = result,
                startedAtUtc = startedAt,
                finishedAtUtc = finishedAt,
                durationMillis =
                    java.time.Duration
                        .between(startedAt, finishedAt)
                        .toMillis(),
            ),
        )
    }

    private fun timeoutFailure(
        toolId: String,
        effectiveTimeoutNanos: Long,
    ): ToolResult =
        failure(
            toolId,
            "TOOL_TIMEOUT: Tool call exceeded its effective timeout of ${formatTimeout(effectiveTimeoutNanos)}. " +
                "Retry with a larger timeoutSeconds value up to $MAX_TOOL_TIMEOUT_SECONDS when useful.",
        )

    private fun formatTimeout(timeoutNanos: Long): String =
        if (timeoutNanos < TimeUnit.SECONDS.toNanos(1)) {
            "less than 1s"
        } else {
            "${TimeUnit.NANOSECONDS.toSeconds(timeoutNanos)}s"
        }
}

private fun ToolDefinition.catalogSummary(limit: Int): String =
    (unavailableReason?.let { "Unavailable: $it" } ?: description)
        .lineSequence()
        .firstOrNull { it.isNotBlank() }
        .orEmpty()
        .substringBefore("Input:")
        .substringBefore("Actions:")
        .substringBefore(". ")
        .trim()
        .take(limit)
        .ifBlank { "No short description available." }
