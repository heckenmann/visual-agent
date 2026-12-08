package de.heckenmann.visualagent.config

import de.heckenmann.visualagent.knowledge.PreferenceStore
import mu.KotlinLogging
import reactor.core.publisher.Flux
import reactor.core.publisher.Sinks
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Properties

/**
 * Represents server-owned runtime configuration after the database is available.
 * The database path is resolved by [ServerDataPathResolver] before this object is bound.
 *
 * @property llmProvider Active provider identifier (`ollama` or `openai`)
 * @property ollamaLocalUrl Ollama API endpoint (default: http://localhost:11434)
 * @property ollamaApiKey Optional plaintext API key for secured Ollama endpoints, stored in the database
 * @property openAiApiKey Plaintext OpenAI API key stored in the database by current product decision
 * @property openAiBaseUrl OpenAI-compatible API base URL
 * @property openAiModel Default OpenAI-compatible chat model
 * @property databasePath Path to the H2 database file
 * @property uiThemeMode UI theme mode (default: SYSTEM)
 * @property fontSize UI font size (default: 14)
 * @property showPanelLabels Whether the navigation rail shows panel labels by default
 * @property conversationInputPlacement Conversation composer placement (default: CONVERSATION_MESSAGE)
 * @property browserDefault Default browser for web integration (default: firefox)
 */
class AppConfig private constructor() {
    private val logger = KotlinLogging.logger {}
    var llmProvider: String = "ollama"
    var ollamaLocalUrl: String = "http://localhost:11434"
    var ollamaModel: String = ""
    var ollamaApiKey: String = ""
    var openAiApiKey: String = ""
    var openAiBaseUrl: String = "https://api.openai.com"
    var openAiModel: String = ""
    var databasePath: String = ServerDataPathResolver.defaultServerDataRoot().resolve("visual-agent.db").toString()
    var uiThemeMode: ThemeMode = ThemeMode.SYSTEM
    var fontSize: Int = 14
    var showPanelLabels: Boolean = true
    var conversationInputPlacement: ConversationInputPlacement = ConversationInputPlacement.CONVERSATION_MESSAGE
    var browserDefault: String = "firefox"
    var contextLength: Int = 4096
    var loadLimit: Int = 50
    var maxParallelSubAgents: Int = 4
    var timeoutSeconds: Int = 120
    var userModelInstruction: String = ""
    var favoriteModels: String = ""
    var queueFlushMode: String = "ONE_BY_ONE"
    var promptInterpolationProviderId: String = ""
    var promptInterpolationModelId: String = ""
    var automaticPromptInterpolation: Boolean = false
    var promptInterpolationContextMessages: Int = 8
    var followUpSuggestionsEnabled: Boolean = true
    var followUpSuggestionIdleDelaySeconds: Int = 3
    var followUpSuggestionCount: Int = 3

    private val changeSink = Sinks.many().multicast().directBestEffort<AppConfigChange>()
    private val emissionLock = Any()
    private var lastSnapshot = snapshot()

    @Volatile
    private var preferenceStore: PreferenceStore? = null

    companion object {
        /** Singleton instance of AppConfig. */
        val instance: AppConfig by lazy { AppConfig().reload() }

        internal const val KEY_LLM_PROVIDER = "llm.provider"
        internal const val KEY_OLLAMA_LOCAL_URL = "ollama.local.url"
        internal const val KEY_OLLAMA_MODEL = "ollama.model"
        private const val KEY_OLLAMA_API_KEY = "ollama.api.key"
        private const val KEY_OPENAI_API_KEY = "openai.api.key"
        internal const val KEY_OPENAI_BASE_URL = "openai.base.url"
        internal const val KEY_OPENAI_MODEL = "openai.model"
        internal const val KEY_DATABASE_PATH = "database.path"
        internal const val KEY_UI_THEME_MODE = "ui.theme.mode"
        internal const val KEY_UI_FONT_SIZE = "ui.font.size"
        internal const val KEY_UI_SHOW_PANEL_LABELS = "ui.navigation.show.panel.labels"
        internal const val KEY_UI_CONVERSATION_INPUT_PLACEMENT = "ui.conversation.input.placement"
        internal const val KEY_BROWSER_DEFAULT = "browser.default"
        internal const val KEY_SESSION_CONTEXT_LENGTH = "session.context.length"
        internal const val KEY_SESSION_LOAD_LIMIT = "session.load.limit"
        internal const val KEY_SESSION_MAX_PARALLEL_SUB_AGENTS = "session.max.parallel.sub.agents"
        internal const val KEY_SESSION_TIMEOUT_SECONDS = "session.timeout.seconds"
        internal const val KEY_SESSION_USER_MODEL_INSTRUCTION = "session.user.model.instruction"
        internal const val KEY_SESSION_FAVORITE_MODELS = "session.favorite.models"
        internal const val KEY_SESSION_QUEUE_FLUSH_MODE = "session.queue.flush.mode"
        internal const val KEY_PROMPT_INTERPOLATION_PROVIDER = "conversation.prompt_interpolation.provider"
        internal const val KEY_PROMPT_INTERPOLATION_MODEL = "conversation.prompt_interpolation.model"
        internal const val KEY_AUTOMATIC_PROMPT_INTERPOLATION = "conversation.prompt_interpolation.automatic"
        internal const val KEY_PROMPT_INTERPOLATION_CONTEXT_MESSAGES = "conversation.prompt_interpolation.context_messages"
        internal const val KEY_FOLLOW_UP_SUGGESTIONS_ENABLED = "conversation.follow_up_suggestions.enabled"
        internal const val KEY_FOLLOW_UP_SUGGESTION_DELAY_SECONDS = "conversation.follow_up_suggestions.delay.seconds"
        internal const val KEY_FOLLOW_UP_SUGGESTION_COUNT = "conversation.follow_up_suggestions.count"
    }

    /**
     * Registers an observer that receives configuration changes after [save] or [reload].
     *
     * @param listener Callback invoked once per changed key
     * @return Closeable registration that removes the listener when closed
     */
    fun addChangeListener(listener: (AppConfigChange) -> Unit): AutoCloseable {
        val subscription =
            changes.subscribe(
                { change ->
                    runCatching { listener(change) }
                        .onFailure { error -> logger.warn(error) { "Application config listener failed." } }
                },
                { error -> logger.warn(error) { "Application config stream terminated." } },
            )
        return AutoCloseable(subscription::dispose)
    }

    /**
     * Hot stream of configuration changes.
     *
     * Changes are not replayed and may be dropped for slow consumers; the current configuration
     * values are authoritative and can be read after any refresh signal.
     */
    val changes: Flux<AppConfigChange> = changeSink.asFlux()

    /**
     * Binds the Spring-managed persistence facade used for settings storage.
     *
     * @param store Shared preference store
     */
    fun bindPreferenceStore(store: PreferenceStore) {
        preferenceStore = store
        loadFromDatabase()
        publishChanges()
    }

    /**
     * Returns the currently selected model for the active provider.
     *
     * @return Active model name used for new provider requests
     */
    fun activeModel(): String =
        when (normalizedProvider()) {
            "openai" -> openAiModel
            else -> ollamaModel
        }

    /**
     * Updates the selected model for the active provider.
     *
     * @param model Model name selected in the session UI
     */
    fun setActiveModel(model: String) {
        when (normalizedProvider()) {
            "openai" -> openAiModel = model
            else -> ollamaModel = model
        }
    }

    /**
     * Returns the persisted provider after normalizing unsupported values to Ollama.
     *
     * @return `ollama` or `openai`
     */
    fun normalizedProvider(): String =
        when (llmProvider.lowercase()) {
            "openai" -> "openai"
            else -> "ollama"
        }

    /**
     * Saves current runtime configuration to the database-backed preference store.
     *
     * The file-backed bootstrap configuration is intentionally not rewritten during
     * normal application usage.
     */
    fun save() {
        saveToDatabase()
        publishChanges()
    }

    /**
     * Reloads settings from the database-backed preference store.
     */
    fun reload(): AppConfig {
        loadFromDatabase()
        publishChanges()
        return this
    }

    /**
     * Exports non-secret application settings to a properties file.
     *
     * Provider API keys are intentionally excluded.
     *
     * @param file Destination properties file
     */
    fun exportTo(file: File) {
        FileOutputStream(file).use { output ->
            AppConfigProperties.exportFrom(this).store(output, "Visual Agent Configuration")
        }
    }

    /**
     * Imports non-secret application settings and persists them to all configured stores.
     *
     * Current provider API keys are retained because configuration exports never contain them.
     *
     * @param file Source properties file
     */
    fun importFrom(file: File) {
        val props = Properties()
        FileInputStream(file).use(props::load)
        AppConfigProperties.applyTo(this, props)
        save()
    }

    private fun publishChanges() {
        val previous = lastSnapshot
        val current = snapshot()
        lastSnapshot = current

        current.values.forEach { (key, value) ->
            val oldValue = previous.values[key]
            if (oldValue != value) {
                val change = AppConfigChange(key = key, oldValue = oldValue, newValue = value)
                synchronized(emissionLock) {
                    val result = changeSink.tryEmitNext(change)
                    if (result != Sinks.EmitResult.OK) logger.warn { "Unable to emit application config change: $result" }
                }
            }
        }
    }

    private fun snapshot(): AppConfigSnapshot =
        AppConfigSnapshot(
            mapOf(
                KEY_LLM_PROVIDER to llmProvider,
                KEY_OLLAMA_LOCAL_URL to ollamaLocalUrl,
                KEY_OLLAMA_MODEL to ollamaModel,
                KEY_OLLAMA_API_KEY to ollamaApiKey,
                KEY_OPENAI_API_KEY to openAiApiKey,
                KEY_OPENAI_BASE_URL to openAiBaseUrl,
                KEY_OPENAI_MODEL to openAiModel,
                KEY_DATABASE_PATH to databasePath,
                KEY_UI_THEME_MODE to uiThemeMode.name,
                KEY_UI_FONT_SIZE to fontSize.toString(),
                KEY_UI_SHOW_PANEL_LABELS to showPanelLabels.toString(),
                KEY_UI_CONVERSATION_INPUT_PLACEMENT to conversationInputPlacement.name,
                KEY_BROWSER_DEFAULT to browserDefault,
                KEY_SESSION_CONTEXT_LENGTH to contextLength.toString(),
                KEY_SESSION_LOAD_LIMIT to loadLimit.toString(),
                KEY_SESSION_MAX_PARALLEL_SUB_AGENTS to maxParallelSubAgents.toString(),
                KEY_SESSION_TIMEOUT_SECONDS to timeoutSeconds.toString(),
                KEY_SESSION_USER_MODEL_INSTRUCTION to userModelInstruction,
                KEY_SESSION_FAVORITE_MODELS to favoriteModels,
                KEY_SESSION_QUEUE_FLUSH_MODE to queueFlushMode,
                KEY_PROMPT_INTERPOLATION_PROVIDER to promptInterpolationProviderId,
                KEY_PROMPT_INTERPOLATION_MODEL to promptInterpolationModelId,
                KEY_AUTOMATIC_PROMPT_INTERPOLATION to automaticPromptInterpolation.toString(),
                KEY_PROMPT_INTERPOLATION_CONTEXT_MESSAGES to promptInterpolationContextMessages.toString(),
                KEY_FOLLOW_UP_SUGGESTIONS_ENABLED to followUpSuggestionsEnabled.toString(),
                KEY_FOLLOW_UP_SUGGESTION_DELAY_SECONDS to followUpSuggestionIdleDelaySeconds.toString(),
                KEY_FOLLOW_UP_SUGGESTION_COUNT to followUpSuggestionCount.toString(),
            ),
        )

    private fun saveToDatabase() {
        runCatching {
            val db = preferenceStore ?: return@runCatching
            db.setPreference(KEY_LLM_PROVIDER, llmProvider)
            db.setPreference(KEY_OLLAMA_LOCAL_URL, ollamaLocalUrl)
            db.setPreference(KEY_OLLAMA_MODEL, ollamaModel)
            db.setPreference(KEY_OLLAMA_API_KEY, ollamaApiKey)
            db.setPreference(KEY_OPENAI_API_KEY, openAiApiKey)
            db.setPreference(KEY_OPENAI_BASE_URL, openAiBaseUrl)
            db.setPreference(KEY_OPENAI_MODEL, openAiModel)
            db.setPreference(KEY_UI_THEME_MODE, uiThemeMode.name)
            db.setPreference(KEY_UI_FONT_SIZE, fontSize.toString())
            db.setPreference(KEY_UI_SHOW_PANEL_LABELS, showPanelLabels.toString())
            db.setPreference(KEY_UI_CONVERSATION_INPUT_PLACEMENT, conversationInputPlacement.name)
            db.setPreference(KEY_BROWSER_DEFAULT, browserDefault)
            db.setPreference(KEY_SESSION_CONTEXT_LENGTH, contextLength.toString())
            db.setPreference(KEY_SESSION_LOAD_LIMIT, loadLimit.toString())
            db.setPreference(KEY_SESSION_MAX_PARALLEL_SUB_AGENTS, maxParallelSubAgents.toString())
            db.setPreference(KEY_SESSION_TIMEOUT_SECONDS, timeoutSeconds.toString())
            db.setPreference(KEY_SESSION_USER_MODEL_INSTRUCTION, userModelInstruction)
            db.setPreference(KEY_SESSION_FAVORITE_MODELS, favoriteModels)
            db.setPreference(KEY_SESSION_QUEUE_FLUSH_MODE, queueFlushMode)
            db.setPreference(KEY_PROMPT_INTERPOLATION_PROVIDER, promptInterpolationProviderId)
            db.setPreference(KEY_PROMPT_INTERPOLATION_MODEL, promptInterpolationModelId)
            db.setPreference(KEY_AUTOMATIC_PROMPT_INTERPOLATION, automaticPromptInterpolation.toString())
            db.setPreference(KEY_PROMPT_INTERPOLATION_CONTEXT_MESSAGES, promptInterpolationContextMessages.toString())
            db.setPreference(KEY_FOLLOW_UP_SUGGESTIONS_ENABLED, followUpSuggestionsEnabled.toString())
            db.setPreference(KEY_FOLLOW_UP_SUGGESTION_DELAY_SECONDS, followUpSuggestionIdleDelaySeconds.toString())
            db.setPreference(KEY_FOLLOW_UP_SUGGESTION_COUNT, followUpSuggestionCount.toString())
        }.fold(onSuccess = {}, onFailure = {})
    }

    private fun loadFromDatabase() {
        runCatching {
            val db = preferenceStore ?: return@runCatching
            llmProvider = db.getPreference(KEY_LLM_PROVIDER) ?: llmProvider
            ollamaLocalUrl = db.getPreference(KEY_OLLAMA_LOCAL_URL) ?: ollamaLocalUrl
            ollamaModel = db.getPreference(KEY_OLLAMA_MODEL) ?: ollamaModel
            ollamaApiKey = db.getPreference(KEY_OLLAMA_API_KEY) ?: ollamaApiKey
            openAiApiKey = db.getPreference(KEY_OPENAI_API_KEY) ?: openAiApiKey
            openAiBaseUrl = db.getPreference(KEY_OPENAI_BASE_URL) ?: openAiBaseUrl
            openAiModel = db.getPreference(KEY_OPENAI_MODEL) ?: openAiModel
            uiThemeMode = db.getPreference(KEY_UI_THEME_MODE)?.let(ThemeMode::fromString) ?: uiThemeMode
            fontSize = db.getPreference(KEY_UI_FONT_SIZE)?.toIntOrNull() ?: fontSize
            showPanelLabels = db.getPreference(KEY_UI_SHOW_PANEL_LABELS)?.toBooleanStrictOrNull() ?: showPanelLabels
            conversationInputPlacement =
                db.getPreference(KEY_UI_CONVERSATION_INPUT_PLACEMENT)?.let(ConversationInputPlacement::fromString)
                    ?: conversationInputPlacement
            browserDefault = db.getPreference(KEY_BROWSER_DEFAULT) ?: browserDefault
            contextLength = db.getPreference(KEY_SESSION_CONTEXT_LENGTH)?.toIntOrNull() ?: contextLength
            loadLimit = db.getPreference(KEY_SESSION_LOAD_LIMIT)?.toIntOrNull() ?: loadLimit
            maxParallelSubAgents = db.getPreference(KEY_SESSION_MAX_PARALLEL_SUB_AGENTS)?.toIntOrNull() ?: maxParallelSubAgents
            timeoutSeconds = db.getPreference(KEY_SESSION_TIMEOUT_SECONDS)?.toIntOrNull() ?: timeoutSeconds
            userModelInstruction = db.getPreference(KEY_SESSION_USER_MODEL_INSTRUCTION) ?: userModelInstruction
            favoriteModels = db.getPreference(KEY_SESSION_FAVORITE_MODELS) ?: favoriteModels
            queueFlushMode = db.getPreference(KEY_SESSION_QUEUE_FLUSH_MODE) ?: queueFlushMode
            promptInterpolationProviderId = db.getPreference(KEY_PROMPT_INTERPOLATION_PROVIDER).orEmpty()
            promptInterpolationModelId = db.getPreference(KEY_PROMPT_INTERPOLATION_MODEL).orEmpty()
            automaticPromptInterpolation = db.getPreference(KEY_AUTOMATIC_PROMPT_INTERPOLATION)?.toBooleanStrictOrNull() ?: false
            promptInterpolationContextMessages =
                db.getPreference(KEY_PROMPT_INTERPOLATION_CONTEXT_MESSAGES)?.toIntOrNull()?.coerceIn(5..10) ?: 8
            followUpSuggestionsEnabled =
                db.getPreference(KEY_FOLLOW_UP_SUGGESTIONS_ENABLED)?.toBooleanStrictOrNull() ?: followUpSuggestionsEnabled
            followUpSuggestionIdleDelaySeconds =
                db
                    .getPreference(KEY_FOLLOW_UP_SUGGESTION_DELAY_SECONDS)
                    ?.toIntOrNull()
                    ?.coerceIn(1..60)
                    ?: followUpSuggestionIdleDelaySeconds
            followUpSuggestionCount =
                db
                    .getPreference(KEY_FOLLOW_UP_SUGGESTION_COUNT)
                    ?.toIntOrNull()
                    ?.coerceIn(1..5)
                    ?: followUpSuggestionCount
        }.fold(onSuccess = {}, onFailure = {})
    }
}
