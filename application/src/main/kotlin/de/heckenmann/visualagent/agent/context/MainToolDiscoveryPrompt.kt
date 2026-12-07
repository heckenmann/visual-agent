package de.heckenmann.visualagent.agent.context

import de.heckenmann.visualagent.agent.ToolId

/** Formats a complete, compact inventory without adding native schemas or authorizing calls. */
internal object MainToolDiscoveryPrompt {
    fun compose(
        registered: Set<ToolId>,
        main: Set<ToolId>,
        delegated: Set<ToolId>,
    ): String =
        buildString {
            if (registered.isEmpty()) return@buildString
            appendLine("## Tool inventory (reference only)")
            appendLine("Main = eligible in this request, subagent = eligible for at least one existing sub-agent.")
            appendLine("Use agent capability details to choose a delegate. Only supplied native schemas authorize direct calls.")
            appendLine("If tool help is supplied, its describe action explains a catalog ID without granting access.")
            val groups = registered.sortedBy { it.value }.groupBy { (it in main) to (it in delegated) }
            listOf(true to true, true to false, false to true, false to false).forEach { (direct, worker) ->
                val ids = groups[direct to worker].orEmpty()
                if (ids.isNotEmpty()) {
                    appendLine("main=$direct subagent=$worker: " + ids.joinToString(", ") { it.value })
                }
            }
        }.trimEnd()
}
