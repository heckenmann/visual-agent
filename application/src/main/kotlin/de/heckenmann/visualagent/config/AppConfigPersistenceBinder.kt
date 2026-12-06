package de.heckenmann.visualagent.config

import de.heckenmann.visualagent.knowledge.PreferenceStore
import jakarta.annotation.PostConstruct
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Component

/**
 * Populates the [AppConfigBean] from the database-backed preference store and the
 * bootstrap database path. The bootstrap path is authoritative and not overwritten
 * by any persisted preference value because [AppConfigBean.KEY_DATABASE_PATH] is
 * resolved before the database is available.
 */
@Component
class AppConfigPersistenceBinder(
    private val preferenceStore: PreferenceStore,
    private val appConfigBean: AppConfigBean,
    @Qualifier("databasePath") private val databasePath: String,
) {
    /**
     * Loads all user preferences from the database into the [AppConfigBean].
     */
    @PostConstruct
    fun bind() {
        appConfigBean.llmProvider = preferenceStore.getPreference(AppConfigBean.KEY_LLM_PROVIDER) ?: appConfigBean.llmProvider
        appConfigBean.ollamaLocalUrl = preferenceStore.getPreference(AppConfigBean.KEY_OLLAMA_LOCAL_URL) ?: appConfigBean.ollamaLocalUrl
        appConfigBean.ollamaModel = preferenceStore.getPreference(AppConfigBean.KEY_OLLAMA_MODEL) ?: appConfigBean.ollamaModel
        appConfigBean.ollamaApiKey = preferenceStore.getPreference(AppConfigBean.KEY_OLLAMA_API_KEY) ?: appConfigBean.ollamaApiKey
        appConfigBean.openAiApiKey = preferenceStore.getPreference(AppConfigBean.KEY_OPENAI_API_KEY) ?: appConfigBean.openAiApiKey
        appConfigBean.openAiBaseUrl = preferenceStore.getPreference(AppConfigBean.KEY_OPENAI_BASE_URL) ?: appConfigBean.openAiBaseUrl
        appConfigBean.openAiModel = preferenceStore.getPreference(AppConfigBean.KEY_OPENAI_MODEL) ?: appConfigBean.openAiModel
        appConfigBean.uiThemeMode =
            preferenceStore.getPreference(AppConfigBean.KEY_UI_THEME_MODE)?.let(ThemeMode::fromString) ?: appConfigBean.uiThemeMode
        appConfigBean.fontSize = preferenceStore.getPreference(AppConfigBean.KEY_UI_FONT_SIZE)?.toIntOrNull() ?: appConfigBean.fontSize
        appConfigBean.uiScalePercent =
            preferenceStore.getPreference(AppConfigBean.KEY_UI_SCALE_PERCENT)?.toIntOrNull()?.takeIf { it in UI_SCALE_PERCENT_RANGE }
        appConfigBean.showPanelLabels =
            preferenceStore.getPreference(AppConfigBean.KEY_UI_SHOW_PANEL_LABELS)?.toBooleanStrictOrNull()
                ?: appConfigBean.showPanelLabels
        appConfigBean.autoRevealWorkspacePanels =
            preferenceStore.getPreference(AppConfigBean.KEY_UI_AUTO_REVEAL_WORKSPACE_PANELS)?.toBooleanStrictOrNull()
                ?: appConfigBean.autoRevealWorkspacePanels
        appConfigBean.workspaceEdgeScrollingEnabled =
            preferenceStore.getPreference(AppConfigBean.KEY_UI_WORKSPACE_EDGE_SCROLLING)?.toBooleanStrictOrNull()
                ?: appConfigBean.workspaceEdgeScrollingEnabled
        appConfigBean.conversationInputPlacement =
            ConversationInputPlacement.fromString(
                preferenceStore.getPreference(AppConfigBean.KEY_UI_CONVERSATION_INPUT_PLACEMENT),
            )
        appConfigBean.browserDefault = preferenceStore.getPreference(AppConfigBean.KEY_BROWSER_DEFAULT) ?: appConfigBean.browserDefault
        appConfigBean.contextLength =
            preferenceStore.getPreference(AppConfigBean.KEY_SESSION_CONTEXT_LENGTH)?.toIntOrNull() ?: appConfigBean.contextLength
        appConfigBean.loadLimit =
            preferenceStore.getPreference(AppConfigBean.KEY_SESSION_LOAD_LIMIT)?.toIntOrNull() ?: appConfigBean.loadLimit
        appConfigBean.maxParallelSubAgents =
            preferenceStore.getPreference(AppConfigBean.KEY_SESSION_MAX_PARALLEL_SUB_AGENTS)?.toIntOrNull()
                ?: appConfigBean.maxParallelSubAgents
        appConfigBean.timeoutSeconds =
            preferenceStore.getPreference(AppConfigBean.KEY_SESSION_TIMEOUT_SECONDS)?.toIntOrNull() ?: appConfigBean.timeoutSeconds
        appConfigBean.userModelInstruction =
            preferenceStore.getPreference(AppConfigBean.KEY_SESSION_USER_MODEL_INSTRUCTION) ?: appConfigBean.userModelInstruction
        appConfigBean.favoriteModels =
            preferenceStore.getPreference(AppConfigBean.KEY_SESSION_FAVORITE_MODELS) ?: appConfigBean.favoriteModels
        appConfigBean.queueFlushMode =
            preferenceStore.getPreference(AppConfigBean.KEY_SESSION_QUEUE_FLUSH_MODE) ?: appConfigBean.queueFlushMode
        appConfigBean.maxAgentTurns =
            preferenceStore.getPreference(AppConfigBean.KEY_MAX_AGENT_TURNS)?.toIntOrNull()?.takeIf { it > 0 }
                ?: appConfigBean.maxAgentTurns
        appConfigBean.promptInterpolationProviderId =
            preferenceStore.getPreference(AppConfigBean.KEY_PROMPT_INTERPOLATION_PROVIDER).orEmpty()
        appConfigBean.promptInterpolationModelId = preferenceStore.getPreference(AppConfigBean.KEY_PROMPT_INTERPOLATION_MODEL).orEmpty()
        appConfigBean.automaticPromptInterpolation =
            preferenceStore.getPreference(AppConfigBean.KEY_AUTOMATIC_PROMPT_INTERPOLATION)?.toBooleanStrictOrNull() ?: false
        appConfigBean.promptInterpolationContextMessages =
            preferenceStore.getPreference(AppConfigBean.KEY_PROMPT_INTERPOLATION_CONTEXT_MESSAGES)?.toIntOrNull()?.coerceIn(5..10) ?: 8
        appConfigBean.followUpSuggestionsEnabled =
            preferenceStore.getPreference(AppConfigBean.KEY_FOLLOW_UP_SUGGESTIONS_ENABLED)?.toBooleanStrictOrNull()
                ?: appConfigBean.followUpSuggestionsEnabled
        appConfigBean.followUpSuggestionIdleDelaySeconds =
            preferenceStore
                .getPreference(AppConfigBean.KEY_FOLLOW_UP_SUGGESTION_DELAY_SECONDS)
                ?.toIntOrNull()
                ?.coerceIn(AppConfigBean.FOLLOW_UP_SUGGESTION_DELAY_RANGE)
                ?: appConfigBean.followUpSuggestionIdleDelaySeconds
        appConfigBean.followUpSuggestionCount =
            preferenceStore
                .getPreference(AppConfigBean.KEY_FOLLOW_UP_SUGGESTION_COUNT)
                ?.toIntOrNull()
                ?.coerceIn(AppConfigBean.FOLLOW_UP_SUGGESTION_COUNT_RANGE)
                ?: appConfigBean.followUpSuggestionCount
        appConfigBean.automaticUpdatesEnabled =
            preferenceStore.getPreference(AppConfigBean.KEY_AUTOMATIC_UPDATES_ENABLED)?.toBooleanStrictOrNull()
                ?: appConfigBean.automaticUpdatesEnabled
        appConfigBean.includePrereleaseUpdates =
            preferenceStore.getPreference(AppConfigBean.KEY_INCLUDE_PRERELEASE_UPDATES)?.toBooleanStrictOrNull()
                ?: appConfigBean.includePrereleaseUpdates
        appConfigBean.maxMainAgentMemoryChars =
            preferenceStore
                .getPreference(AppConfigBean.KEY_MAIN_AGENT_MEMORY_CHARS)
                ?.toIntOrNull()
                ?.takeIf { it in AppConfigBean.MAIN_AGENT_MEMORY_CHARS_RANGE }
                ?: appConfigBean.maxMainAgentMemoryChars
        // The bootstrap database path is resolved before the data source is created and is
        // the single source of truth for locating the database/workspace directory.
        appConfigBean.databasePath = databasePath
    }
}

private val UI_SCALE_PERCENT_RANGE = 50..200
