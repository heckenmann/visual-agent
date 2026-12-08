package de.heckenmann.visualagent.agent.context

import de.heckenmann.visualagent.agent.ToolId
import kotlinx.serialization.json.JsonPrimitive

/** Formats a complete, compact inventory without adding native schemas or authorizing calls. */
internal object MainToolDiscoveryPrompt {
    fun compose(
        registered: Set<ToolId>,
        main: Set<ToolId>,
        workersByTool: Map<ToolId, List<String>>,
        unavailable: Map<ToolId, String> = emptyMap(),
        descriptions: () -> Map<ToolId, String> = { emptyMap() },
    ): String =
        buildString {
            if (registered.isEmpty()) return@buildString
            val direct = main.intersect(registered) - unavailable.keys
            val hasHelp = ToolId("tool:help") in direct
            val summaries = if (hasHelp) emptyMap() else descriptions()
            val workerRefs =
                registered
                    .flatMap { if (it in unavailable) emptyList() else workersByTool[it].orEmpty() }
                    .distinct()
                    .sorted()
                    .withIndex()
                    .associate { (index, id) -> id to index + 1 }
            appendLine("## Tool inventory (reference only)")
            appendLine("Per tool: [+] main can use, [-] main cannot use. The second list contains eligible sub-agent references.")
            appendLine("Only supplied native schemas authorize direct calls.")
            if (ToolId("agent:list") in direct || ToolId("agent:show") in direct) {
                appendLine("Use agent capability details to choose a delegate.")
            }
            if (hasHelp) {
                appendLine("The tool_help describe action explains a catalog ID without granting access.")
                appendLine("For [+] without a native schema, use tool_help show or call with the provider function name.")
            }
            if (workerRefs.isNotEmpty()) {
                appendLine(
                    "Sub-agent references (number=agent ID): " +
                        workerRefs.entries.joinToString(", ") { "${it.value}=${JsonPrimitive(it.key)}" },
                )
            }
            registered.sortedBy { it.value }.forEach { tool ->
                val flag = if (tool in direct) "+" else "-"
                val refs =
                    workersByTool[tool]
                        .takeUnless { tool in unavailable }
                        .orEmpty()
                        .distinct()
                        .map(workerRefs::getValue)
                        .sorted()
                        .joinToString(",")
                val description = (unavailable[tool]?.let { "Unavailable: $it" } ?: summaries[tool])?.let { ": $it" }.orEmpty()
                appendLine("- ${tool.value} [$flag] [$refs]$description")
            }
        }.trimEnd()
}
