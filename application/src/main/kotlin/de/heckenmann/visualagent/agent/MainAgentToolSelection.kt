package de.heckenmann.visualagent.agent.config

import de.heckenmann.visualagent.knowledge.PreferenceStore

/** Persists Main Agent overrides separately from globally restricted and sub-agent tools. */
internal class MainAgentToolSelection(
    private val preferences: PreferenceStore?,
) {
    fun isSelected(
        id: String,
        allowed: Boolean = true,
    ): Boolean = overrides()[id] ?: (allowed && id in DEFAULT_MAIN_TOOLS)

    fun selected(registered: Set<String>?): Set<String> {
        val overrides = overrides()
        val candidates = registered ?: DEFAULT_MAIN_TOOLS
        return candidates.filterTo(mutableSetOf()) { overrides[it] ?: (it in DEFAULT_MAIN_TOOLS) }
    }

    @Synchronized
    fun setSelected(
        id: String,
        selected: Boolean,
    ) {
        val store = checkNotNull(preferences) { "Main Agent tool settings are unavailable." }
        val next = overrides() + (id to selected)
        store.setPreference(PREFERENCE, next.toSortedMap().entries.joinToString("\n") { "${it.key}=${it.value}" })
    }

    private fun overrides(): Map<String, Boolean> =
        preferences
            ?.getPreference(PREFERENCE)
            .orEmpty()
            .lineSequence()
            .mapNotNull { entry ->
                val (key, value) = entry.split('=', limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
                value.toBooleanStrictOrNull()?.let { key to it }
            }.toMap()
}

internal val UNIMPLEMENTED_MAIN_TOOLS = setOf("browser", "search")

private const val PREFERENCE = "tools.main.overrides.v1"
private val DEFAULT_MAIN_TOOLS =
    setOf(
        "agent:list",
        "agent:show",
        "agent:create",
        "agent:update",
        "agent:delete",
        "agent:log",
        "subagents:execution",
        "todos",
        "workspace:file",
        "workspace:download",
        "terminal",
        "update:check",
        "context",
        "model:selection",
        "system:client-runtime",
        "system:processes",
        "system:client-processes",
        "system:env",
        "diagnostics:config",
        "diagnostics:database",
        "diagnostics:provider",
        "diagnostics:health",
        "diagnostics:connectors",
        "diagnostics:logs",
        "security:truststore",
        "security:keystore",
        "memory",
        "skills",
        "tool:help",
        "tools:batch",
        "system:time",
        "manual",
        "usecases",
    )
