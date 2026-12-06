package de.heckenmann.visualagent.config

import de.heckenmann.visualagent.agent.provider.ProviderRuntimeConfig
import de.heckenmann.visualagent.knowledge.PreferenceStore
import de.heckenmann.visualagent.model.DEFAULT_MAX_AGENT_TURNS
import mu.KotlinLogging
import org.springframework.stereotype.Component
import reactor.core.publisher.Flux
import reactor.core.publisher.Sinks

/**
 * Spring-managed settings bean that holds the resolved application configuration.
 *
 * [AppConfigPersistenceBinder] populates this bean from the database-backed
 * preference store after Spring wiring is complete. Components inject this bean
 * instead of reading [AppConfig.instance] directly.
 *
 * The no-argument constructor is intended for tests and pure state objects that do
 * not need persistence; production code should always inject a real [PreferenceStore].
 */
@Component
class AppConfigBean(
    private val preferenceStore: PreferenceStore = NoOpPreferenceStore(),
) : ProviderRuntimeConfig {
    private val logger = KotlinLogging.logger {}
    override var llmProvider: String = "ollama"
    override var ollamaLocalUrl: String = "http://localhost:11434"
    override var ollamaModel: String = ""
    override var ollamaApiKey = ""
    override var openAiApiKey = ""
    override var openAiBaseUrl: String = "https://api.openai.com"
    override var openAiModel: String = ""
    var databasePath: String = ServerDataPathResolver.defaultServerDataRoot().resolve("visual-agent.db").toString()
    var uiThemeMode: ThemeMode = ThemeMode.SYSTEM
    var fontSize: Int = 14
    var uiScalePercent: Int? = null
    var showPanelLabels: Boolean = true

    /** Whether opening a workspace panel automatically scrolls it into view. */
    var autoRevealWorkspacePanels: Boolean = true

    /** Whether hovering near a horizontal workspace edge scrolls the panel row. */
    var workspaceEdgeScrollingEnabled: Boolean = true
    var conversationInputPlacement: ConversationInputPlacement = ConversationInputPlacement.CONVERSATION_MESSAGE
    var browserDefault: String = "firefox"
    override var contextLength: Int = 4096
    var loadLimit: Int = 50
    var maxParallelSubAgents: Int = 4
    override var timeoutSeconds: Int = 120
    var userModelInstruction: String = ""
    var favoriteModels: String = ""
    var queueFlushMode: String = "ONE_BY_ONE"

    @Volatile
    override var maxAgentTurns: Int = DEFAULT_MAX_AGENT_TURNS

    var maxMainAgentMemoryChars: Int = DEFAULT_MAIN_AGENT_MEMORY_CHARS
    var promptInterpolationProviderId: String = ""
    var promptInterpolationModelId: String = ""
    var automaticPromptInterpolation: Boolean = false
    var promptInterpolationContextMessages: Int = 8
    var followUpSuggestionsEnabled: Boolean = true
    var followUpSuggestionIdleDelaySeconds: Int = 3
    var followUpSuggestionCount: Int = 3
    var automaticUpdatesEnabled: Boolean = true
    var includePrereleaseUpdates: Boolean = false

    /**
     * Returns the currently selected model for the active provider.
     */
    fun activeModel(): String =
        when (normalizedProvider()) {
            "openai" -> openAiModel
            else -> ollamaModel
        }

    /**
     * Updates the selected model for the active provider.
     */
    fun setActiveModel(model: String) {
        when (normalizedProvider()) {
            "openai" -> openAiModel = model
            else -> ollamaModel = model
        }
    }

    /**
     * Returns the persisted provider after normalizing unsupported values to Ollama.
     */
    override fun normalizedProvider(): String =
        when (llmProvider.lowercase()) {
            "openai" -> "openai"
            else -> "ollama"
        }

    private val changeSink = Sinks.many().multicast().directBestEffort<AppConfigChange>()
    private val emissionLock = Any()

    /**
     * Hot stream of configuration changes.
     *
     * Changes are not replayed and may be dropped for slow consumers; the bean's current values
     * are authoritative and can be read after any refresh signal.
     */
    val changes: Flux<AppConfigChange> = changeSink.asFlux()

    /**
     * Registers an observer that receives configuration changes after [save].
     */
    fun addChangeListener(listener: (AppConfigChange) -> Unit): AutoCloseable {
        val subscription =
            changes.subscribe(
                { change ->
                    runCatching { listener(change) }
                        .onFailure { error -> logger.warn(error) { "Application config bean listener failed." } }
                },
                { error -> logger.warn(error) { "Application config bean stream terminated." } },
            )
        return AutoCloseable(subscription::dispose)
    }

    /**
     * Persists only the navigation-rail label preference.
     *
     * This targeted operation is safe to call from a background dispatcher because it does not
     * publish configuration listeners that may update Compose state.
     */
    fun savePanelLabels() {
        preferenceStore.setPreference(KEY_UI_SHOW_PANEL_LABELS, showPanelLabels.toString())
    }

    /** Persists only owned settings keys, never rewriting credentials or unrelated preferences. */
    internal fun saveFields(keys: Set<String>) {
        val values = snapshot()
        keys.forEach { key -> preferenceStore.setPreference(key, requireNotNull(values[key])) }
        publishChanges()
    }

    /** Uses database compare-and-set so independent clients cannot lose each other's favorite edits. */
    internal fun updateFavorite(
        modelId: String,
        favorite: Boolean,
    ) {
        repeat(16) {
            val previous = preferenceStore.getPreference(KEY_SESSION_FAVORITE_MODELS)
            val values =
                previous
                    .orEmpty()
                    .split(',')
                    .filter(String::isNotBlank)
                    .toMutableSet()
            if (favorite) values.add(modelId) else values.remove(modelId)
            val next = values.sorted().joinToString(",")
            if (preferenceStore.compareAndSetPreferenceReactive(KEY_SESSION_FAVORITE_MODELS, previous, next).block() == true) {
                favoriteModels = preferenceStore.getPreference(KEY_SESSION_FAVORITE_MODELS) ?: next
                publishChanges()
                return
            }
        }
        error("Favorites changed concurrently. Retry the action.")
    }

    /**
     * Persists current settings to the database-backed preference store.
     */
    fun save() {
        preferenceStore.setPreference(KEY_LLM_PROVIDER, llmProvider)
        preferenceStore.setPreference(KEY_OLLAMA_LOCAL_URL, ollamaLocalUrl)
        preferenceStore.setPreference(KEY_OLLAMA_MODEL, ollamaModel)
        preferenceStore.setPreference(KEY_OLLAMA_API_KEY, ollamaApiKey)
        preferenceStore.setPreference(KEY_OPENAI_API_KEY, openAiApiKey)
        preferenceStore.setPreference(KEY_OPENAI_BASE_URL, openAiBaseUrl)
        preferenceStore.setPreference(KEY_OPENAI_MODEL, openAiModel)
        preferenceStore.setPreference(KEY_UI_THEME_MODE, uiThemeMode.name)
        preferenceStore.setPreference(KEY_UI_FONT_SIZE, fontSize.toString())
        preferenceStore.setPreference(KEY_UI_SCALE_PERCENT, uiScalePercent?.toString() ?: UI_SCALE_AUTOMATIC)
        preferenceStore.setPreference(KEY_UI_SHOW_PANEL_LABELS, showPanelLabels.toString())
        preferenceStore.setPreference(KEY_UI_CONVERSATION_INPUT_PLACEMENT, conversationInputPlacement.name)
        preferenceStore.setPreference(KEY_UI_AUTO_REVEAL_WORKSPACE_PANELS, autoRevealWorkspacePanels.toString())
        preferenceStore.setPreference(KEY_UI_WORKSPACE_EDGE_SCROLLING, workspaceEdgeScrollingEnabled.toString())
        preferenceStore.setPreference(KEY_BROWSER_DEFAULT, browserDefault)
        preferenceStore.setPreference(KEY_SESSION_CONTEXT_LENGTH, contextLength.toString())
        preferenceStore.setPreference(KEY_SESSION_LOAD_LIMIT, loadLimit.toString())
        preferenceStore.setPreference(KEY_SESSION_MAX_PARALLEL_SUB_AGENTS, maxParallelSubAgents.toString())
        preferenceStore.setPreference(KEY_SESSION_TIMEOUT_SECONDS, timeoutSeconds.toString())
        preferenceStore.setPreference(KEY_SESSION_USER_MODEL_INSTRUCTION, userModelInstruction)
        preferenceStore.setPreference(KEY_SESSION_FAVORITE_MODELS, favoriteModels)
        preferenceStore.setPreference(KEY_SESSION_QUEUE_FLUSH_MODE, queueFlushMode)
        preferenceStore.setPreference(KEY_MAX_AGENT_TURNS, maxAgentTurns.toString())
        preferenceStore.setPreference(KEY_MAIN_AGENT_MEMORY_CHARS, maxMainAgentMemoryChars.toString())
        preferenceStore.setPreference(KEY_PROMPT_INTERPOLATION_PROVIDER, promptInterpolationProviderId)
        preferenceStore.setPreference(KEY_PROMPT_INTERPOLATION_MODEL, promptInterpolationModelId)
        preferenceStore.setPreference(KEY_AUTOMATIC_PROMPT_INTERPOLATION, automaticPromptInterpolation.toString())
        preferenceStore.setPreference(KEY_PROMPT_INTERPOLATION_CONTEXT_MESSAGES, promptInterpolationContextMessages.toString())
        preferenceStore.setPreference(KEY_FOLLOW_UP_SUGGESTIONS_ENABLED, followUpSuggestionsEnabled.toString())
        preferenceStore.setPreference(KEY_FOLLOW_UP_SUGGESTION_DELAY_SECONDS, followUpSuggestionIdleDelaySeconds.toString())
        preferenceStore.setPreference(KEY_FOLLOW_UP_SUGGESTION_COUNT, followUpSuggestionCount.toString())
        preferenceStore.setPreference(KEY_AUTOMATIC_UPDATES_ENABLED, automaticUpdatesEnabled.toString())
        preferenceStore.setPreference(KEY_INCLUDE_PRERELEASE_UPDATES, includePrereleaseUpdates.toString())
        publishChanges()
    }

    private fun publishChanges() {
        val snapshot = snapshot()
        snapshot.forEach { (key, value) ->
            synchronized(emissionLock) {
                val result = changeSink.tryEmitNext(AppConfigChange(key = key, oldValue = null, newValue = value))
                if (result != Sinks.EmitResult.OK) logger.warn { "Unable to emit application config bean change: $result" }
            }
        }
    }

    private fun snapshot(): Map<String, String> =
        mapOf(
            KEY_LLM_PROVIDER to llmProvider,
            KEY_OLLAMA_LOCAL_URL to ollamaLocalUrl,
            KEY_OLLAMA_MODEL to ollamaModel,
            KEY_OLLAMA_API_KEY to ollamaApiKey,
            KEY_OPENAI_API_KEY to openAiApiKey,
            KEY_OPENAI_BASE_URL to openAiBaseUrl,
            KEY_OPENAI_MODEL to openAiModel,
            KEY_UI_THEME_MODE to uiThemeMode.name,
            KEY_UI_FONT_SIZE to fontSize.toString(),
            KEY_UI_SCALE_PERCENT to (uiScalePercent?.toString() ?: UI_SCALE_AUTOMATIC),
            KEY_UI_SHOW_PANEL_LABELS to showPanelLabels.toString(),
            KEY_UI_AUTO_REVEAL_WORKSPACE_PANELS to autoRevealWorkspacePanels.toString(),
            KEY_UI_WORKSPACE_EDGE_SCROLLING to workspaceEdgeScrollingEnabled.toString(),
            KEY_UI_CONVERSATION_INPUT_PLACEMENT to conversationInputPlacement.name,
            KEY_BROWSER_DEFAULT to browserDefault,
            KEY_SESSION_CONTEXT_LENGTH to contextLength.toString(),
            KEY_SESSION_LOAD_LIMIT to loadLimit.toString(),
            KEY_SESSION_MAX_PARALLEL_SUB_AGENTS to maxParallelSubAgents.toString(),
            KEY_SESSION_TIMEOUT_SECONDS to timeoutSeconds.toString(),
            KEY_SESSION_USER_MODEL_INSTRUCTION to userModelInstruction,
            KEY_SESSION_FAVORITE_MODELS to favoriteModels,
            KEY_SESSION_QUEUE_FLUSH_MODE to queueFlushMode,
            KEY_MAX_AGENT_TURNS to maxAgentTurns.toString(),
            KEY_MAIN_AGENT_MEMORY_CHARS to maxMainAgentMemoryChars.toString(),
            KEY_PROMPT_INTERPOLATION_PROVIDER to promptInterpolationProviderId,
            KEY_PROMPT_INTERPOLATION_MODEL to promptInterpolationModelId,
            KEY_AUTOMATIC_PROMPT_INTERPOLATION to automaticPromptInterpolation.toString(),
            KEY_PROMPT_INTERPOLATION_CONTEXT_MESSAGES to promptInterpolationContextMessages.toString(),
            KEY_FOLLOW_UP_SUGGESTIONS_ENABLED to followUpSuggestionsEnabled.toString(),
            KEY_FOLLOW_UP_SUGGESTION_DELAY_SECONDS to followUpSuggestionIdleDelaySeconds.toString(),
            KEY_FOLLOW_UP_SUGGESTION_COUNT to followUpSuggestionCount.toString(),
            KEY_AUTOMATIC_UPDATES_ENABLED to automaticUpdatesEnabled.toString(),
            KEY_INCLUDE_PRERELEASE_UPDATES to includePrereleaseUpdates.toString(),
        )

    companion object {
        internal const val KEY_LLM_PROVIDER = "llm.provider"
        internal const val KEY_OLLAMA_LOCAL_URL = "ollama.local.url"
        internal const val KEY_OLLAMA_MODEL = "ollama.model"
        internal const val KEY_OLLAMA_API_KEY = "ollama.api.key"
        internal const val KEY_OPENAI_API_KEY = "openai.api.key"
        internal const val KEY_OPENAI_BASE_URL = "openai.base.url"
        internal const val KEY_OPENAI_MODEL = "openai.model"
        internal const val KEY_DATABASE_PATH = "database.path"
        internal const val KEY_UI_THEME_MODE = "ui.theme.mode"
        internal const val KEY_UI_FONT_SIZE = "ui.font.size"
        internal const val KEY_UI_SCALE_PERCENT = "ui.scale.percent"
        internal const val KEY_UI_SHOW_PANEL_LABELS = "ui.navigation.show.panel.labels"
        internal const val KEY_UI_AUTO_REVEAL_WORKSPACE_PANELS = "ui.workspace.auto.reveal.panels"
        internal const val KEY_UI_WORKSPACE_EDGE_SCROLLING = "ui.workspace.edge.scrolling"
        internal const val KEY_UI_CONVERSATION_INPUT_PLACEMENT = "ui.conversation.input.placement"
        internal const val KEY_BROWSER_DEFAULT = "browser.default"
        internal const val KEY_SESSION_CONTEXT_LENGTH = "session.context.length"
        internal const val KEY_SESSION_LOAD_LIMIT = "session.load.limit"
        internal const val KEY_SESSION_MAX_PARALLEL_SUB_AGENTS = "session.max.parallel.sub.agents"
        internal const val KEY_SESSION_TIMEOUT_SECONDS = "session.timeout.seconds"
        internal const val KEY_SESSION_USER_MODEL_INSTRUCTION = "session.user.model.instruction"
        internal const val KEY_SESSION_FAVORITE_MODELS = "session.favorite.models"
        internal const val KEY_SESSION_QUEUE_FLUSH_MODE = "session.queue.flush.mode"
        internal const val KEY_MAX_AGENT_TURNS = "conversation.agent.max_turns"
        internal const val KEY_MAIN_AGENT_MEMORY_CHARS = "agent.main.memory.max.chars"
        internal const val KEY_PROMPT_INTERPOLATION_PROVIDER = "conversation.prompt_interpolation.provider"
        internal const val KEY_PROMPT_INTERPOLATION_MODEL = "conversation.prompt_interpolation.model"
        internal const val KEY_AUTOMATIC_PROMPT_INTERPOLATION = "conversation.prompt_interpolation.automatic"
        internal const val KEY_PROMPT_INTERPOLATION_CONTEXT_MESSAGES = "conversation.prompt_interpolation.context_messages"
        internal const val KEY_FOLLOW_UP_SUGGESTIONS_ENABLED = "conversation.follow_up_suggestions.enabled"
        internal const val KEY_FOLLOW_UP_SUGGESTION_DELAY_SECONDS = "conversation.follow_up_suggestions.delay.seconds"
        internal const val KEY_FOLLOW_UP_SUGGESTION_COUNT = "conversation.follow_up_suggestions.count"
        internal const val KEY_AUTOMATIC_UPDATES_ENABLED = "updates.automatic.enabled"
        internal const val KEY_INCLUDE_PRERELEASE_UPDATES = "updates.include.prerelease"
        const val DEFAULT_MAIN_AGENT_MEMORY_CHARS = 12_000
        val MAIN_AGENT_MEMORY_CHARS_RANGE = 1_000..100_000
        val FOLLOW_UP_SUGGESTION_DELAY_RANGE = 1..60
        val FOLLOW_UP_SUGGESTION_COUNT_RANGE = 1..5
        internal const val UI_SCALE_AUTOMATIC = "auto"
    }
}

/**
 * No-op preference store used as default when no database is available.
 */
internal class NoOpPreferenceStore : PreferenceStore {
    private val map = mutableMapOf<String, String>()

    override fun getPreference(key: String): String? = map[key]

    override fun setPreference(
        key: String,
        value: String,
    ) {
        map[key] = value
    }
}
