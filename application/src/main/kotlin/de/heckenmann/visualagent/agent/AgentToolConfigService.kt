package de.heckenmann.visualagent.agent.config

import de.heckenmann.visualagent.agent.ServerTerminalConsent
import de.heckenmann.visualagent.agent.SubAgent
import de.heckenmann.visualagent.agent.ToolId
import de.heckenmann.visualagent.knowledge.PreferenceStore
import de.heckenmann.visualagent.knowledge.SubAgentConfigStore
import org.springframework.stereotype.Service
import de.heckenmann.visualagent.agent.tools.api.ToolId as RegistryToolId

/**
 * Resolves the tool set exposed to the main agent and each sub-agent role.
 *
 * Use cases: UC-0000019, UC-0000020, UC-0000033, UC-0000036, UC-0000067.
 */
@Service
class AgentToolConfigService(
    private val configStore: SubAgentConfigStore,
    private val preferenceStore: PreferenceStore? = configStore as? PreferenceStore,
    private val registry: org.springframework.beans.factory.ObjectProvider<de.heckenmann.visualagent.agent.tools.ToolRegistry>? = null,
    private val modelCapabilities: de.heckenmann.visualagent.task.TaskModelCapabilities? = null,
    private val terminalConsent: ServerTerminalConsent? = null,
) {
    init {
        ensureDefaultConfigs()
    }

    /**
     * Return enabled tools for the main orchestration agent.
     *
     * The main agent can inspect and manage sub-agents, assign work, and explicitly
     * start or stop todo execution. It does not message sub-agents directly.
     *
     * @return Set of tool IDs exposed to the main agent
     * @see docs/usecases/uc_0000019_configure_agent_tools.md
     */
    fun mainAgentTools(): Set<ToolId> = mainAgentTools(toolAvailability())

    /** Resolves saved Main Agent selection against the same snapshot used for catalog discovery. */
    internal fun mainAgentTools(availability: ToolAvailabilitySnapshot): Set<ToolId> {
        val registered = registeredTools()?.mapTo(linkedSetOf()) { it.value }
        return mainSelection
            .selected(registered)
            .filter { availability.isEnabled(it) && it !in UNIMPLEMENTED_MAIN_TOOLS }
            .mapTo(linkedSetOf(), ::ToolId)
    }

    private val mainSelection = MainAgentToolSelection(preferenceStore)

    /** Reads selection separately from effective availability in this runtime. */
    fun mainToolSelected(id: String): Boolean = mainSelection.isSelected(id, isToolGloballyEnabled(id))

    /** Persists a desktop-user election without changing any global or sub-agent grant. */
    fun setMainToolSelected(
        id: String,
        selected: Boolean,
    ) {
        require(registeredTools()?.contains(ToolId(id)) == true) { "Unknown main-agent tool." }
        mainSelection.setSelected(id, selected)
    }

    /** Only the owner can explicitly unblock the managed certificate tools from desktop Settings. */
    fun canApproveMainCertificateTool(id: String): Boolean = id in SERVER_TLS_TOOL_IDS && !isToolGloballyEnabled(id) && mainToolSelected(id)

    /** Runs the existing user policy change separately from ordinary selection. */
    fun approveMainCertificateTool(id: String) {
        require(canApproveMainCertificateTool(id)) { "This certificate tool is not awaiting approval." }
        setToolGloballyEnabled(id, true)
    }

    /** Explains a policy or implementation barrier independently of the user's selection. */
    fun mainToolRestriction(id: String): String? =
        when {
            id in UNIMPLEMENTED_MAIN_TOOLS -> "Not implemented in this build"
            id == "terminal" && !isToolGloballyEnabled(id) -> "Enable Terminal Access first"
            id in SERVER_TLS_TOOL_IDS && !isToolGloballyEnabled(id) -> "Requires approval for the managed certificate store"
            !isToolGloballyEnabled(id) -> "Disabled by global tool policy"
            else -> null
        }

    /**
     * Return enabled tools for a sub-agent.
     *
     * The agent's own tool override takes precedence, followed by the persisted
     * template configuration, then a fallback to the default config for the
     * agent's stored template name.
     *
     * @param agent Sub-agent requesting tools
     * @return Tool IDs configured for the agent
     * @see docs/usecases/uc_0000019_configure_agent_tools.md
     */
    fun toolsFor(agent: SubAgent): Set<ToolId> = toolsFor(agent, toolAvailability())

    private fun toolsFor(
        agent: SubAgent,
        availability: ToolAvailabilitySnapshot,
    ): Set<ToolId> {
        val configured =
            agent.config.tools ?: resolveTemplateName(agent).let { key ->
                configStore.getSubAgentConfig(key)?.tools ?: defaultConfigs().firstOrNull { it.id == key }?.tools.orEmpty()
            }
        return (configured + listOf(TOOL_HELP_ID, "tools:batch"))
            .filter { it !in MAIN_AGENT_ONLY_TOOL_IDS && availability.isEnabled(it) }
            .mapTo(linkedSetOf(), ::ToolId)
    }

    /** Reports effective worker eligibility without changing its saved tool configuration. */
    internal fun discoverableToolsFor(
        agent: SubAgent,
        registered: Set<ToolId>? = registeredTools(),
        availability: ToolAvailabilitySnapshot = toolAvailability(),
    ): Set<ToolId> {
        if (modelCapabilities?.supportsTools(agent) == false) return emptySet()
        val configured = toolsFor(agent, availability)
        return registered?.let(configured::intersect) ?: configured
    }

    /** Returns executable registry identities without treating template placeholders as capabilities. */
    fun registeredTools(): Set<ToolId>? = registry?.ifAvailable?.allToolIds()?.mapTo(linkedSetOf()) { ToolId(it.value) }

    /** Returns bounded descriptions only, without tool schemas or runtime data. */
    internal fun toolCatalogSummaries(): Map<ToolId, String> =
        registry
            ?.ifAvailable
            ?.catalogSummaries()
            ?.mapKeys { ToolId(it.key.value) }
            .orEmpty()

    /** Resolves the model-visible function identity from the live registry. */
    fun providerToolName(id: String): String = resolveProviderToolName(registry, id)

    /** Matches declared actions against executable implementations, rather than prompt prose. */
    fun supportsOperation(
        agent: SubAgent,
        operation: de.heckenmann.visualagent.task.TaskOperation,
    ): Boolean {
        if (operation.tool == MAIN_JAVASCRIPT_TOOL_ID || !isToolGloballyEnabled(operation.tool)) return false
        if (modelCapabilities?.supportsTools(agent) == false) return false
        val tool = registry?.ifAvailable?.resolve(setOf(RegistryToolId(operation.tool)))?.singleOrNull() ?: return false
        return operation.action == null || tool.supportedActions?.contains(operation.action) != false
    }

    /**
     * Returns whether a tool is available to model requests after runtime and global policy checks.
     *
     * @param toolId Canonical tool ID
     * @return true when the tool is not globally disabled
     * @see docs/usecases/uc_0000019_configure_agent_tools.md
     */
    fun isToolGloballyEnabled(toolId: String): Boolean = toolAvailability().isEnabled(toolId)

    /** Starts a fresh, lazily read global access snapshot. */
    internal fun toolAvailability(): ToolAvailabilitySnapshot =
        ToolAvailabilitySnapshot(
            ::disabledToolIds,
            preferenceStore,
            terminalConsent,
            registry
                ?.ifAvailable
                ?.unavailableTools()
                ?.mapKeys { it.key.value }
                .orEmpty(),
        )

    /**
     * Returns the persisted tool configuration id for the given sub-agent.
     *
     * The value is read from the agent's stored template name. If no template name
     * is stored, the id of the default config matching the agent's explicit tool
     * list is returned, otherwise null.
     *
     * @param agent Sub-agent to look up
     * @return Matching config id, or null when no match exists
     */
    fun findConfigIdFor(agent: SubAgent): String? {
        agent.config.templateName
            ?.ifBlank { null }
            ?.let { return it }
        agent.config.tools?.let { tools ->
            return defaultConfigs().firstOrNull { it.tools.toSet() == tools.toSet() }?.id
        }
        return null
    }

    /**
     * Enables or disables one tool globally.
     *
     * Disabled tools are filtered from main-agent and sub-agent tool sets.
     *
     * @param toolId Canonical tool ID
     * @param enabled Whether the tool should be exposed to model requests
     * @see docs/usecases/uc_0000019_configure_agent_tools.md
     */
    fun setToolGloballyEnabled(
        toolId: String,
        enabled: Boolean,
    ) {
        require(toolId != "terminal") { "Change terminal access through the dedicated consent setting." }
        require(!enabled || toolId !in BLOCKED_TOOL_IDS) {
            "This tool is unavailable due to a security policy"
        }
        val next =
            if (enabled) {
                disabledToolIds() - toolId
            } else {
                disabledToolIds() + toolId
            }
        preferenceStore?.setPreference(DISABLED_TOOLS_KEY, next.sorted().joinToString("\n"))
    }

    /**
     * Returns globally disabled tool IDs.
     *
     * Use cases: UC-0000019.
     */
    fun disabledToolIds(): Set<String> =
        preferenceStore
            ?.getPreference(DISABLED_TOOLS_KEY)
            .orEmpty()
            .lineSequence()
            .map(String::trim)
            .filter(String::isNotBlank)
            .toSet()

    /**
     * Persist a sub-agent tool configuration.
     *
     * @param config Configuration to save
     * @see docs/usecases/uc_0000019_configure_agent_tools.md
     */
    fun save(config: SubAgentToolConfig) {
        configStore.saveSubAgentConfig(config)
    }

    private fun ensureDefaultConfigs() {
        if (preferenceStore?.getPreference(SECURITY_TOOLS_INITIALIZED_KEY) != "true") {
            preferenceStore?.setPreference(
                DISABLED_TOOLS_KEY,
                (disabledToolIds() + SERVER_TLS_TOOL_IDS).sorted().joinToString("\n"),
            )
            preferenceStore?.setPreference(SECURITY_TOOLS_INITIALIZED_KEY, "true")
        }
        if (preferenceStore?.getPreference(PROCESS_INVENTORY_INITIALIZED_KEY) != "true") {
            preferenceStore?.setPreference(
                DISABLED_TOOLS_KEY,
                (disabledToolIds() + PROCESS_INVENTORY_TOOL_IDS).sorted().joinToString("\n"),
            )
            preferenceStore?.setPreference(PROCESS_INVENTORY_INITIALIZED_KEY, "true")
        }
        if (preferenceStore?.getPreference(SYSTEM_ENV_INITIALIZED_KEY) != "true") {
            preferenceStore?.setPreference(DISABLED_TOOLS_KEY, (disabledToolIds() + SYSTEM_ENV_TOOL_ID).sorted().joinToString("\n"))
            preferenceStore?.setPreference(SYSTEM_ENV_INITIALIZED_KEY, "true")
        }
        if (preferenceStore?.getPreference(LOG_DIAGNOSTICS_INITIALIZED_KEY) != "true") {
            preferenceStore?.setPreference(DISABLED_TOOLS_KEY, (disabledToolIds() + LOG_DIAGNOSTICS_TOOL_ID).sorted().joinToString("\n"))
            preferenceStore?.setPreference(LOG_DIAGNOSTICS_INITIALIZED_KEY, "true")
        }
        defaultConfigs().forEach { config ->
            val existing = configStore.getSubAgentConfig(config.id)
            if (existing == null) {
                save(config)
            } else {
                val mergedTools = (existing.tools + config.tools.filter { it !in existing.tools }).distinct()
                if (mergedTools != existing.tools) {
                    save(existing.copy(tools = mergedTools))
                }
            }
        }
    }

    /**
     * Returns the human-readable description for a default config id.
     *
     * @param configId Config id such as `coder`, `analyst`, or `researcher`
     * @return Description text, or empty when unknown
     */
    fun descriptionForConfigId(configId: String): String = defaultConfigs().firstOrNull { it.id == configId }?.description.orEmpty()

    /**
     * Returns the default sub-agent tool configurations.
     *
     * @return List of default [SubAgentToolConfig] instances
     */
    fun defaultConfigs(): List<SubAgentToolConfig> =
        listOf(
            SubAgentToolConfig(
                id = "researcher",
                name = "Researcher",
                description = "Search, read, and analyze code, files, and documentation.",
                tools =
                    listOf(
                        "browser",
                        "search",
                        "context",
                        "system:time",
                        "network:dns",
                        "network:reverse-dns",
                        "network:tcp",
                        "network:ping",
                        "network:traceroute",
                        "network:interfaces",
                        "network:routes",
                        "network:http",
                        "network:tls",
                        "system:threads",
                        "system:gc",
                        "system:process",
                        "system:filesystem",
                        "todos",
                        "history",
                        "manual",
                        "usecases",
                        "sleep",
                        "workspace:layout",
                        "workspace:file",
                        "workspace:download",
                        "canvas",
                    ),
            ),
            SubAgentToolConfig(
                id = "coder",
                name = "Coder",
                description = "Implement code changes, write new functions, fix bugs, and modify files.",
                tools =
                    listOf(
                        "context",
                        "todos",
                        "history",
                        "manual",
                        "usecases",
                        "sleep",
                        "workspace:layout",
                        "workspace:file",
                        "workspace:download",
                        "canvas",
                    ),
                maxTurns = 8,
            ),
            SubAgentToolConfig(
                id = "analyst",
                name = "Analyst",
                description = "Deep analysis, review, and explanation of code and architecture.",
                tools =
                    listOf(
                        "context",
                        "system:time",
                        "network:dns",
                        "network:reverse-dns",
                        "network:tcp",
                        "network:ping",
                        "network:traceroute",
                        "network:interfaces",
                        "network:routes",
                        "network:http",
                        "network:tls",
                        "system:threads",
                        "system:gc",
                        "system:process",
                        "system:filesystem",
                        "todos",
                        "history",
                        "manual",
                        "usecases",
                        "sleep",
                        "workspace:layout",
                        "workspace:file",
                        "workspace:download",
                        "canvas",
                    ),
            ),
        )
}

private const val DISABLED_TOOLS_KEY = "tools.disabled.global"
private const val SECURITY_TOOLS_INITIALIZED_KEY = "tools.security-management.defaults.v1"
private const val LOG_DIAGNOSTICS_INITIALIZED_KEY = "tools.log-diagnostics.defaults.v1"
private const val TOOL_HELP_ID = "tool:help"
private const val MAIN_JAVASCRIPT_TOOL_ID = "javascript:execute"
private const val LOG_DIAGNOSTICS_TOOL_ID = "diagnostics:logs"
private const val SERVER_TLS_TRUST_TOOL_ID = "security:truststore"
private const val SERVER_TLS_KEY_TOOL_ID = "security:keystore"
private val SERVER_TLS_TOOL_IDS = setOf(SERVER_TLS_TRUST_TOOL_ID, SERVER_TLS_KEY_TOOL_ID)
private val MAIN_AGENT_ONLY_TOOL_IDS =
    SERVER_TLS_TOOL_IDS +
        setOf(
            MAIN_JAVASCRIPT_TOOL_ID,
            "diagnostics:config",
            "diagnostics:provider",
            "diagnostics:health",
            "diagnostics:connectors",
            LOG_DIAGNOSTICS_TOOL_ID,
            "system:client-runtime",
            "system:client-processes",
        )
