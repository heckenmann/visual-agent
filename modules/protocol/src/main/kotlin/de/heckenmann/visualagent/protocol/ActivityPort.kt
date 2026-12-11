package de.heckenmann.visualagent.protocol

import de.heckenmann.visualagent.model.ToolLiveState
import kotlinx.serialization.Serializable

/** Application activity events translated for the presentation layer. */
interface ActivityPort {
    /** Registers a listener for tool activity changes. */
    fun addToolListener(listener: (ToolActivity) -> Unit): AutoCloseable

    /** Registers a listener for sub-agent lifecycle changes. */
    fun addAgentListener(listener: (AgentActivity) -> Unit): AutoCloseable

    /** Registers a listener for server-owned workspace download status changes. */
    fun addDownloadListener(listener: (DownloadActivity) -> Unit): AutoCloseable = AutoCloseable {}

    /** Requests cancellation of one active execution belonging to the supplied request. */
    fun cancelToolExecution(
        executionId: String,
        requestId: String?,
    ): Boolean = false

    /** Fetches current invocation state once after subscribing, not on resize or every progress frame. */
    fun activeToolActivities(): List<ToolActivity> = emptyList()
}

/** One tool execution transition. */
@Serializable
data class ToolActivity(
    val toolId: String,
    val requestId: String? = null,
    val phase: ToolActivityPhase,
    val success: Boolean = true,
    val providerToolCallId: String? = null,
    val parentAssistantTurnId: String? = null,
    val sequence: Int? = null,
    val batchId: String? = null,
    val batchSequence: Int? = null,
    val liveState: ToolLiveState? = null,
    val executionId: String? = null,
)

/** Tool execution phase. */
@Serializable
enum class ToolActivityPhase {
    STARTED,
    UPDATED,
    FINISHED,
}

/** One sub-agent lifecycle transition. */
@Serializable
data class AgentActivity(
    val agentId: String,
    val phase: AgentActivityPhase,
)

/** Sub-agent lifecycle phase. */
@Serializable
enum class AgentActivityPhase {
    STARTED,
    FINISHED,
}

/** A server-owned workspace download status transition. */
@Serializable
data class DownloadActivity(
    val id: String,
    val relativePath: String,
    val status: DownloadActivityStatus,
    val downloadedBytes: Long,
    val totalBytes: Long? = null,
    val detail: String? = null,
    val mimeType: String? = null,
    val sizeBytes: Long? = null,
    val sha256: String? = null,
    val validationResult: String? = null,
)

/** Lifecycle statuses reported for a workspace download. */
@Serializable
enum class DownloadActivityStatus {
    STARTED,
    PAUSED,
    RESUMED,
    COMPLETED,
    CANCELLED,
    FAILED,
}
