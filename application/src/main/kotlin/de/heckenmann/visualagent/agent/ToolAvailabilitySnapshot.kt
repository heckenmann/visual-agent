package de.heckenmann.visualagent.agent.config

import de.heckenmann.visualagent.agent.ServerTerminalConsent
import de.heckenmann.visualagent.knowledge.PreferenceStore

/** Reuses preference reads within one eligibility calculation, never across requests or invocations. */
internal class ToolAvailabilitySnapshot(
    readDisabledTools: () -> Set<String>,
    preferences: PreferenceStore?,
    terminalConsent: ServerTerminalConsent?,
    private val unavailable: Map<String, String> = emptyMap(),
) {
    /** Provides runtime readiness independently of configured permissions. */
    fun unavailableTools(): Map<String, String> = unavailable

    private val disabledTools by lazy(readDisabledTools)
    private val terminalEnabled by lazy { terminalConsent?.isEnabled() == true }
    private val processesInitialized by lazy { preferences?.getPreference(PROCESS_INVENTORY_INITIALIZED_KEY) == "true" }
    private val environmentInitialized by lazy { preferences?.getPreference(SYSTEM_ENV_INITIALIZED_KEY) == "true" }

    /** Applies the global policy; operation-specific permission checks remain at dispatch. */
    fun isEnabled(toolId: String): Boolean =
        when (toolId) {
            in unavailable -> false
            "terminal" -> terminalEnabled
            else ->
                toolId !in BLOCKED_TOOL_IDS &&
                    toolId !in disabledTools &&
                    (toolId !in PROCESS_INVENTORY_TOOL_IDS || processesInitialized) &&
                    (toolId != SYSTEM_ENV_TOOL_ID || environmentInitialized)
        }
}

internal const val PROCESS_INVENTORY_INITIALIZED_KEY = "tools.process-inventory.defaults.v1"
internal const val SYSTEM_ENV_INITIALIZED_KEY = "tools.system-env.defaults.v1"
internal const val SYSTEM_ENV_TOOL_ID = "system:env"
internal val PROCESS_INVENTORY_TOOL_IDS = setOf("system:processes", "system:client-processes")
internal val BLOCKED_TOOL_IDS =
    setOf("file:read", "file:list", "file:glob", "file:grep", "file:write", "file:edit", "pwd", "javascript:execute")
