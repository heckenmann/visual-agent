package de.heckenmann.visualagent.protocol

import de.heckenmann.visualagent.task.TaskAttemptResult
import de.heckenmann.visualagent.task.TaskContract
import kotlinx.serialization.Serializable
import java.time.Instant

/** Lifecycle state of a persisted todo item at the presentation boundary. */
enum class TodoState {
    PENDING,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED,
}

/** Immutable todo record exchanged between a desktop client and the application server. */
@Serializable
data class TodoItem(
    val id: String,
    val description: String,
    val status: TodoState = TodoState.PENDING,
    val position: Int = 0,
    val assignedAgentId: String? = null,
    @Serializable(with = DesktopInstantSerializer::class)
    val createdAt: Instant? = null,
    @Serializable(with = DesktopInstantSerializer::class)
    val updatedAt: Instant? = null,
    val timelineSequence: Long = 0,
    @Serializable(with = DesktopInstantSerializer::class)
    val completedAt: Instant? = null,
    @Serializable(with = DesktopInstantSerializer::class)
    val dueDate: Instant? = null,
    val contract: TaskContract? = null,
    val executionGap: String? = null,
)

/** Minimal agent identity needed by todo assignment controls. */
@Serializable
data class AgentSummary(
    val id: String,
    val name: String,
)

/** Todo mutation delivered to a presentation client. */
@Serializable
data class TodoChange(
    val todo: TodoItem? = null,
    val todoId: String? = null,
    val removed: Boolean = false,
    val reordered: Boolean = false,
)

/**
 * Incremental assistant output produced while a todo is processing.
 *
 * @property reviewing Worker output has ended and main-agent approval is pending
 */
@Serializable
data class TodoProgress(
    val todoId: String,
    val delta: String = "",
    val completed: Boolean = false,
    val executionId: String? = null,
    val agentId: String? = null,
    val reviewing: Boolean = false,
)

/** Persisted assistant output associated with a completed todo execution. */
@Serializable
data class TodoResponseSnapshot(
    val todoId: String,
    val text: String,
    val agentId: String? = null,
    val attempts: List<TaskAttemptResult> = emptyList(),
)

/** Combined todo edit submitted as one atomic mutation. */
@Serializable
data class TodoUpdate(
    val todoId: String,
    val description: String,
    val status: TodoState,
    val assignedAgentId: String?,
    val contract: TaskContract? = null,
    val replaceContract: Boolean = false,
)

/** Transport-neutral todo operations used by the todo panel. */
interface TodoPort {
    /** Reads the current persisted todo list. */
    fun list(): List<TodoItem>

    /** Reads deleted todo snapshots retained for conversation reconstruction. */
    fun deletedSnapshots(limit: Int = 100): List<TodoItem> = emptyList()

    /** Reads persisted todo output for the supplied todo identifiers. */
    fun responseSnapshots(todoIds: Set<String>): List<TodoResponseSnapshot> = emptyList()

    /** Reads agents available for assignment. */
    fun agents(): List<AgentSummary>

    /** Creates a pending todo. */
    fun add(description: String): TodoItem

    /** Creates an optional contract and assignment atomically, before autonomous workers can claim it. */
    fun addContract(
        description: String,
        contract: TaskContract,
        assignedAgentId: String?,
    ): TodoItem = throw UnsupportedOperationException("Contract creation is unavailable")

    /** Updates a todo description. */
    fun updateDescription(
        todoId: String,
        description: String,
    ): Boolean

    /** Applies description, status, and assignment in one atomic mutation. */
    fun update(update: TodoUpdate): Boolean

    /** Updates a todo lifecycle state. */
    fun updateStatus(
        todoId: String,
        status: TodoState,
    ): Boolean

    /** Updates the assigned agent, or clears it when null. */
    fun updateAssignedAgent(
        todoId: String,
        agentId: String?,
    ): Boolean

    /** Starts one todo when it is startable. */
    fun start(todoId: String): Boolean

    /** Stops one todo without changing completed items. */
    fun stop(todoId: String): Boolean

    /** Starts all startable todos. */
    fun startAll()

    /** Stops all active todos while preserving completed items. */
    fun stopAll()

    /** Reorders todos by their identifiers. */
    fun reorder(orderedIds: List<String>): Boolean

    /** Removes one todo. */
    fun remove(todoId: String): Boolean

    /** Observes persisted todo mutations. */
    fun addListener(listener: (TodoChange) -> Unit): AutoCloseable

    /** Observes transient streaming output for an active todo. */
    fun addProgressListener(listener: (TodoProgress) -> Unit): AutoCloseable
}
