package de.heckenmann.visualagent.agent.context

import de.heckenmann.visualagent.agent.ToolId
import kotlinx.serialization.json.JsonPrimitive

/** Formats a complete, compact inventory without adding native schemas or authorizing calls. */
internal object MainToolDiscoveryPrompt {
    fun compose(
        registered: Set<ToolId>,
        main: Set<ToolId>,
        workersByTool: Map<ToolId, List<String>>,
        descriptions: () -> Map<ToolId, String> = { emptyMap() },
    ): String =
        buildString {
            if (registered.isEmpty()) return@buildString
            val direct = main.intersect(registered)
            val hasHelp = ToolId("tool:help") in direct
            val summaries = if (hasHelp) emptyMap() else descriptions()
            val workerRefs =
                registered
                    .flatMap { workersByTool[it].orEmpty() }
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
                appendLine("The tool help describe action explains a catalog ID without granting access.")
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
                        .orEmpty()
                        .distinct()
                        .map(workerRefs::getValue)
                        .sorted()
                        .joinToString(",")
                val description = summaries[tool]?.let { ": $it" }.orEmpty()
                appendLine("- ${tool.value} [$flag] [$refs]$description")
            }
        }.trimEnd()
}
