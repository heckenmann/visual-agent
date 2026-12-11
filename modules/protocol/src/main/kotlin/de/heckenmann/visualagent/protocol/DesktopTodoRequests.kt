package de.heckenmann.visualagent.protocol

import de.heckenmann.visualagent.task.TaskContract
import kotlinx.serialization.Serializable

/** Explicit desktop RPC arguments for DesktopTodoContractRequest. */
@Serializable
data class DesktopTodoContractRequest(
    val description: String,
    val contract: TaskContract,
    val assignedAgentId: String?,
)

/** Explicit desktop RPC arguments for DesktopTodoDescriptionRequest. */
@Serializable
data class DesktopTodoDescriptionRequest(
    val todoId: String,
    val description: String,
)

/** Explicit desktop RPC arguments for DesktopTodoStatusRequest. */
@Serializable
data class DesktopTodoStatusRequest(
    val todoId: String,
    val status: TodoState,
)

/** Explicit desktop RPC arguments for DesktopTodoAssignmentRequest. */
@Serializable
data class DesktopTodoAssignmentRequest(
    val todoId: String,
    val agentId: String?,
)
