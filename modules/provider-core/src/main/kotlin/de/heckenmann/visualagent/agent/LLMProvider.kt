package de.heckenmann.visualagent.agent

import de.heckenmann.visualagent.agent.provider.ProviderModelConfig
import de.heckenmann.visualagent.agent.provider.ProviderProfile
import de.heckenmann.visualagent.model.CapabilitySupport
import de.heckenmann.visualagent.model.DEFAULT_MAX_AGENT_TURNS
import de.heckenmann.visualagent.model.capabilitySupport
import kotlinx.serialization.Serializable
import org.springframework.ai.content.Media
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import java.time.OffsetDateTime

/**
 * LLM provider interface for chat, streaming, vision, and embedding capabilities.
 *
 * This interface abstracts the underlying LLM provider (Ollama Local, Ollama Cloud, etc.)
 * and provides a unified API for interacting with language models.
 *
 * Use cases: UC-0000002, UC-0000003, UC-0000007, UC-0000009, UC-0000010, UC-0000011,
 * UC-0000012, UC-0000027.
 *
 * @see OllamaClient for local Ollama implementation
 * @see OllamaCloudProvider for cloud implementation
 */
interface LLMProvider {
    /** Sends a bounded native file attachment under the same explicit request/profile selection as chat. */
    fun fileReactive(
        file: Media,
        request: ChatRequestContext,
    ): Mono<ChatResponse> = Mono.error(UnsupportedOperationException("This provider does not support native file input"))

    /**
     * Send a chat message and receive a complete response.
     *
     * @param messages List of conversation messages with roles (system, user, assistant)
     * @return Complete chat response from the LLM
     * @throws Exception if the request fails or model is unavailable
     * @see docs/usecases/uc_0000002_send_main_agent_message.md
     */
    fun chatReactive(messages: List<Message>): Mono<ChatResponse>

    /**
     * Sends a complete request through the server's native reactive contract.
     *
     * @param request Complete request context for the provider
     * @return Deferred complete chat response from the LLM
     */
    fun chatReactive(request: ChatRequestContext): Mono<ChatResponse> = chatReactive(request.messages)

    fun streamReactive(messages: List<Message>): Flux<ChatResponse>

    /**
     * Streams a complete request through the server's native reactive contract.
     *
     * @param request Complete request context for the provider
     * @return Cold stream of response chunks
     */
    fun streamReactive(request: ChatRequestContext): Flux<ChatResponse> = streamReactive(request.messages)

    /**
     * Process an image with a vision-capable model.
     *
     * @param image Raw image bytes to analyze
     * @param prompt Text prompt for image analysis
     * @return Response describing the image content
     * @see docs/usecases/uc_0000027_analyze_workspace_file_via_tool.md
     */
    fun visionReactive(
        image: ByteArray,
        prompt: String,
    ): Mono<ChatResponse>

    /**
     * Process an image with an explicitly selected model.
     *
     * Providers that do not support model-specific auxiliary calls use their
     * regular [vision] implementation as a safe fallback.
     *
     * @param image Raw image bytes to analyze
     * @param prompt Text prompt for image analysis
     * @param modelId Catalog model identifier selected for this operation
     * @return Response describing the image content
     */
    fun visionReactive(
        image: ByteArray,
        prompt: String,
        modelId: String,
    ): Mono<ChatResponse> = visionReactive(image, prompt)

    /**
     * Analyzes an image using a caller-selected provider and model.
     *
     * Implementations with no multi-provider routing retain their model-specific vision path.
     */
    fun visionReactive(
        image: ByteArray,
        prompt: String,
        selection: ModelSelection,
    ): Mono<ChatResponse> = selection.model?.let { visionReactive(image, prompt, it) } ?: visionReactive(image, prompt)

    /** Uses an application-wide VISION default before the supplied fallback selection when requested. */
    fun visionReactive(
        image: ByteArray,
        prompt: String,
        selection: ModelSelection,
        useTaskDefault: Boolean,
    ): Mono<ChatResponse> = visionReactive(image, prompt, selection)

    /**
     * Generate embeddings for text.
     *
     * @param text Text to generate embeddings for
     * @return List of embedding values
     * @see docs/usecases/uc_0000010_chat_with_ollama_provider.md
     */
    fun embeddingsReactive(text: String): Mono<List<Double>>

    /**
     * Generate embeddings with an explicitly selected model.
     *
     * Providers that do not support model-specific auxiliary calls use their
     * regular [embeddings] implementation as a safe fallback.
     *
     * @param text Input text to embed
     * @param modelId Catalog model identifier selected for this operation
     * @return List of embedding values
     */
    fun embeddingsReactive(
        text: String,
        modelId: String,
    ): Mono<List<Double>> = embeddingsReactive(text)

    /** Generates embeddings through an explicitly selected provider and model. */
    fun embeddingsReactive(
        text: String,
        selection: ModelSelection,
    ): Mono<List<Double>> = Mono.error(UnsupportedOperationException("Provider-specific embeddings are unavailable"))

    /**
     * Check if the provider is currently connected and available.
     *
     * @return true if connected, false otherwise
     * @see docs/usecases/uc_0000012_check_provider_connectivity.md
     */
    fun isConnected(): Boolean

    /**
     * Perform an active connectivity check against the backing provider.
     *
     * @return true if the provider endpoint is reachable and responsive
     * @see docs/usecases/uc_0000012_check_provider_connectivity.md
     */
    fun checkConnectionReactive(): Mono<Boolean>

    /**
     * Get the list of available model names.
     *
     * @return List of model names
     * @see docs/usecases/uc_0000009_discover_available_models.md
     */
    fun getModelsReactive(): Mono<List<String>>

    /**
     * Gets model names for a specific configured provider.
     *
     * @param providerId Provider profile identifier
     * @return Selectable model names
     * @see docs/usecases/uc_0000009_discover_available_models.md
     */
    fun getModelsReactive(providerId: String): Mono<List<String>> = getModelsReactive()

    /**
     * Discovers model names using a caller-supplied provider profile without changing persisted configuration.
     *
     * @param profile Provider connection, credentials, and adapter settings used for discovery
     * @return Discovered model names
     * @see docs/usecases/uc_0000009_discover_available_models.md
     */
    fun getModelsReactive(profile: ProviderProfile): Mono<List<String>> = getModelsReactive()

    /**
     * Discovers structured model metadata using a caller-supplied provider profile without changing
     * persisted configuration.
     *
     * Adapters that cannot supply metadata retain the provider-facing model identifier as the
     * display name. Implementations should override this when their discovery API exposes
     * additional capabilities or limits.
     *
     * @param profile Provider connection, credentials, and adapter settings used for discovery
     * @return Discovered model configurations with any available provider metadata
     * @see docs/usecases/uc_0000009_discover_available_models.md
     */
    fun getModelConfigsReactive(profile: ProviderProfile): Mono<List<ProviderModelConfig>> =
        getModelsReactive(profile).map { models -> models.map(::ProviderModelConfig) }

    /**
     * Get detailed information about a specific model.
     *
     * @param modelName Name of the model to get details for
     * @return ShowResponse containing model details
     * @see docs/usecases/uc_0000009_discover_available_models.md
     */
    fun getModelDetailsReactive(modelName: String): Mono<ShowResponse>

    /**
     * Gets model details for a specific configured provider.
     *
     * @param providerId Provider profile identifier
     * @param modelName Provider-facing model identifier
     * @return Model details
     * @see docs/usecases/uc_0000009_discover_available_models.md
     */
    fun getModelDetailsReactive(
        providerId: String,
        modelName: String,
    ): Mono<ShowResponse> = getModelDetailsReactive(modelName)
}

/**
 * Complete provider request context for chat calls.
 *
 * @property messages Ordered conversation messages
 * @property model Optional model override; defaults to the configured model when null
 * @property enabledTools Tool IDs that may be exposed to the model for this request
 * @property modelCapabilities Provider-reported capabilities of the selected model
 * @property modelCapabilitiesComplete Whether the capability set is authoritative
 * @property modelCapabilityOverrides Targeted manual declarations for the selected model
 * @property metadata Additional provider-neutral execution context
 * @property cancellationToken Optional token the provider can consult to honour user cancellation
 * @property onContextBudgeted Optional request-scoped notification when history or tools are reduced
 * @property responseSchema Optional JSON Schema for a complete, server-validated response
 * @property additionalInputTokens Provider-counted attachment input, separate from visible message text
 * @property maxAgentTurns Maximum model rounds for this provider-managed request
 * @see docs/usecases/uc_0000002_send_main_agent_message.md
 * @see docs/usecases/uc_0000007_configure_session_provider_and_model.md
 * @see docs/usecases/uc_0000020_execute_tool_call.md
 * @see docs/usecases/uc_0000078_cancel_main_agent_response.md
 */
data class ChatRequestContext(
    val messages: List<Message>,
    val provider: String? = null,
    val model: String? = null,
    val variant: String? = null,
    val parameters: ModelParameters = ModelParameters(),
    val options: Map<String, String> = emptyMap(),
    val enabledTools: Set<ToolId> = emptySet(),
    val metadata: Map<String, Any> = emptyMap(),
    val providerProfile: ProviderProfile? = null,
    val cancellationToken: CancellationToken? = null,
    val modelCapabilities: Set<String> = emptySet(),
    val modelCapabilitiesComplete: Boolean = false,
    val modelCapabilityOverrides: Map<String, Boolean> = emptyMap(),
    val contextWindow: ContextWindow = ContextWindow(),
    val onContextBudgeted: ((ContextBudgetStatus) -> Unit)? = null,
    val responseSchema: ResponseSchema? = null,
    val additionalInputTokens: Int = 0,
    val maxAgentTurns: Int = DEFAULT_MAX_AGENT_TURNS,
    /** Runtime-only provider context, retained while rebuilding this logical request. */
    val modelPromptTime: OffsetDateTime? = null,
)

/** Describes whether assembling a request omitted conversation history or ordinary tool schemas. */
data class ContextBudgetStatus(
    val historyReduced: Boolean,
    val toolSchemasReduced: Boolean,
) {
    /** Whether the request was reduced to fit the selected model's available context. */
    val reduced: Boolean
        get() = historyReduced || toolSchemasReduced
}

/**
 * Returns whether the selected model may receive tool definitions.
 *
 * An incomplete capability set is treated as unknown so providers that do not publish
 * capability metadata remain usable. An authoritative set must explicitly contain `tools`.
 */
fun ChatRequestContext.supportsToolCalling(): Boolean =
    capabilitySupport(
        "tools",
        modelCapabilities,
        modelCapabilitiesComplete,
        modelCapabilityOverrides,
    ) != CapabilitySupport.UNSUPPORTED

/**
 * Context limits known for one provider request.
 *
 * The effective input window is the smallest known limit. A missing model limit means that the
 * configured application limit remains authoritative. Output is reserved only when the request
 * or the selected model explicitly specifies an output limit.
 *
 * @property configuredLimit Application-configured context window in tokens
 * @property modelLimit Provider-reported model context window in tokens
 * @property outputLimit Requested or model-specific output limit in tokens
 */
data class ContextWindow(
    val configuredLimit: Int? = null,
    val modelLimit: Int? = null,
    val outputLimit: Int? = null,
) {
    /** Returns the smallest available positive context limit, or null when no limit is known. */
    fun effectiveLimit(): Int? = listOfNotNull(configuredLimit, modelLimit).filter { it > 0 }.minOrNull()

    /** Returns this window with the request's explicit output limit taking precedence. */
    fun withRequestedOutput(requestedOutput: Int?): ContextWindow = copy(outputLimit = requestedOutput ?: outputLimit)
}

/**
 * Provider-neutral model selection used by agents and request routing.
 *
 * @property provider Optional provider override; null inherits the active session provider
 * @property model Optional model override; null inherits the selected provider model
 * @property parameters Sampling and output limits for this model call
 * @see docs/usecases/uc_0000007_configure_session_provider_and_model.md
 * @see docs/usecases/uc_0000008_manage_provider_profiles.md
 */
data class ModelSelection(
    val provider: String? = null,
    val model: String? = null,
    val variant: String? = null,
    val parameters: ModelParameters = ModelParameters(),
    val options: Map<String, String> = emptyMap(),
)

/**
 * Provider-neutral generation parameters supported by both configured backends.
 *
 * @property temperature Sampling temperature in the range 0.0 through 2.0
 * @property topP Nucleus sampling probability in the range 0.0 through 1.0
 * @property maxTokens Maximum number of generated tokens
 * @see docs/usecases/uc_0000008_manage_provider_profiles.md
 */
data class ModelParameters(
    val temperature: Double? = null,
    val topP: Double? = null,
    val maxTokens: Int? = null,
) {
    init {
        require(temperature == null || temperature in 0.0..2.0) { "temperature must be between 0.0 and 2.0" }
        require(topP == null || topP in 0.0..1.0) { "topP must be between 0.0 and 1.0" }
        require(maxTokens == null || maxTokens > 0) { "maxTokens must be greater than zero" }
    }
}

/**
 * Stable identifier for an application tool.
 *
 * @property value External tool ID such as `workspace:file` or `ui`
 * @see docs/usecases/uc_0000019_configure_agent_tools.md
 * @see docs/usecases/uc_0000020_execute_tool_call.md
 */
@JvmInline
value class ToolId(
    val value: String,
)

/**
 * Provider-neutral description of a callable tool.
 *
 * @property id Stable application tool ID
 * @property name Provider-safe function name exposed to Spring AI
 * @property description Description used by the model to decide when to call the tool
 * @property inputSchema JSON schema for the tool input
 * @see docs/usecases/uc_0000020_execute_tool_call.md
 */
data class ToolDefinition(
    val id: ToolId,
    val name: String,
    val description: String,
    val inputSchema: String,
)

/**
 * Structured result returned by a tool execution.
 *
 * @property toolId Tool that produced the result
 * @property success Whether the tool completed successfully
 * @property content Human-readable result payload
 * @property error Optional error message when execution failed
 * @see docs/usecases/uc_0000020_execute_tool_call.md
 */
@Serializable
data class ToolResult(
    val toolId: String,
    val success: Boolean,
    val content: String,
    val error: String? = null,
)

/**
 * Single provider-neutral message in a conversation.
 *
 * Supported roles for the UI are `system`, `user`, `assistant`, `tool` and
 * `sub_agent`. The provider adapters only send `system`, `user` and
 * `assistant` to the LLM; `tool` and `sub_agent` messages are normalized
 * before being added to the request context.
 *
 * @property role Message role (`system`, `user`, `assistant`, `tool` or `sub_agent`)
 * @property content Text content of the message
 * @property metadata Optional JSON metadata payload for UI/system annotations
 * @property images Optional list of base64-encoded images (for vision)
 * @see docs/usecases/uc_0000002_send_main_agent_message.md
 * @see docs/usecases/uc_0000005_persist_and_reload_history.md
 * @see docs/usecases/uc_0000032_capture_canvas_image_history.md
 * @see docs/usecases/uc_0000020_execute_tool_call.md
 */
@Serializable
data class Message(
    val role: String,
    val content: String,
    val metadata: String? = null,
    val images: List<String>? = null,
    val id: String? = null,
    @kotlinx.serialization.Transient
    val createdAtEpochMillis: Long? = null,
    @kotlinx.serialization.Transient
    val timelineSequence: Long? = null,
    val contextPolicy: ConversationContextPolicy? = null,
    /** Stable parent assistant-turn ID for a tool presentation row; null for legacy or top-level messages. */
    val parentAssistantTurnId: String? = null,
    /** Provider declaration order for a tool call within its assistant turn. */
    val turnOrder: Int? = null,
    /** Whether this assistant message is a structural parent for one or more tool-call rows. */
    val assistantToolTurn: Boolean = false,
    /** Request identity shared by assistant turns emitted while answering one streamed user message. */
    @kotlinx.serialization.Transient
    val conversationRequestId: String? = null,
    /** Native replay data for the original provider/profile/model only; never presentation metadata. */
    val providerReplay: ProviderReplayState? = null,
)

/**
 * Request payload for chat API.
 *
 * @property model Model name to use
 * @property messages List of conversation messages
 * @property stream Enable streaming responses
 * @property options Optional model-specific options
 * @see docs/usecases/uc_0000002_send_main_agent_message.md
 * @see docs/usecases/uc_0000003_stream_main_agent_response.md
 */
@Serializable
data class ChatRequest(
    val model: String,
    val messages: List<Message>,
    val stream: Boolean = false,
    val options: Map<String, String>? = null,
)

/**
 * Response from chat API.
 *
 * @property model Model that generated the response
 * @property message The assistant's response message
 * @property done Whether this is the final chunk
 * @property totalDuration Total processing time in nanoseconds
 * @property promptEvalCount Number of tokens in the prompt
 * @property evalCount Number of tokens in the response
 * @property providerTurn Structured final provider turn, when the adapter can supply it
 * @see docs/usecases/uc_0000002_send_main_agent_message.md
 * @see docs/usecases/uc_0000003_stream_main_agent_response.md
 */
@Serializable
data class ChatResponse(
    val model: String,
    val message: Message,
    val done: Boolean,
    val totalDuration: Long? = null,
    val promptEvalCount: Int? = null,
    val evalCount: Int? = null,
    val providerTurn: ProviderTurnResponse? = null,
)
