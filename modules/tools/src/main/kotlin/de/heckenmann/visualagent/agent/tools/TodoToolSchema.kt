package de.heckenmann.visualagent.agent.tools

import de.heckenmann.visualagent.agent.tools.api.AnnotatedToolInput
import de.heckenmann.visualagent.agent.tools.api.ToolInputContract
import de.heckenmann.visualagent.agent.tools.api.ToolInputField
import kotlinx.serialization.json.JsonObject

internal val todoToolInput = AnnotatedToolInput(TodoToolInput::class.java)

@ToolInputContract
private class TodoToolInput(
    @ToolInputField(
        choices = [
            "list",
            "count",
            "add",
            "update",
            "complete",
            "cancel",
            "start",
            "start-all",
            "stop",
            "stop-all",
            "remove",
            "reorder",
            "get-result",
            "get-contract",
            "get-attempts",
        ],
        defaultValue = "list",
    )
    val action: String?,
    @ToolInputField(
        description =
            "Todo ID. Required for update, complete, cancel, start, stop, remove, reorder, " +
                "get-result, get-contract and get-attempts.",
    )
    val id: String?,
    @ToolInputField(description = "Short work description; required for add and optional for update.")
    val description: String?,
    @ToolInputField(
        description = "Existing sub-agent ID required for add. For update, omit to retain or pass null to clear.",
        nullable = true,
    )
    val assignedAgentId: String?,
    @ToolInputField(description = "Optional for update: PENDING, IN_PROGRESS, COMPLETED or CANCELLED.")
    val status: String?,
    @ToolInputField(description = "Zero-based destination for reorder. Specify position or before.")
    val position: Int?,
    @ToolInputField(description = "Reference todo ID for reorder when position is omitted.")
    val before: String?,
    @ToolInputField(description = "Zero-based offset for get-attempts.", defaultValue = "0")
    val offset: Int?,
    @ToolInputField(
        description = "Execution contract for add or update. On update, omit to retain or pass null to clear.",
        nullable = true,
    )
    val contract: JsonObject?,
)
