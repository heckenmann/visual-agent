package de.heckenmann.visualagent.ui.status

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import de.heckenmann.visualagent.protocol.ActivityPort
import de.heckenmann.visualagent.protocol.TodoItem
import de.heckenmann.visualagent.protocol.ToolActivity
import de.heckenmann.visualagent.protocol.ToolActivityPhase

/**
 * Aggregated count of pending agent activities.
 *
 * @property streamingRequestIds Active chat request IDs that have not yet received a final chunk
 * @property runningAgentIds Sub-agent IDs whose job is currently queued or executing
 * @property pendingToolIds Tool IDs with a STARTED event but no matching FINISHED event
 * @property settingsLoading True while a settings refresh (models, details) is in flight
 * @property currentTodoInProgress Todo currently assigned to a running sub-agent, if any
 */
data class InFlightState(
    val streamingRequestIds: Set<String> = emptySet(),
    val runningAgentIds: Set<String> = emptySet(),
    val pendingToolIds: Set<String> = emptySet(),
    val settingsLoading: Boolean = false,
    val currentTodoInProgress: TodoItem? = null,
) {
    /** Total number of activities that are currently in flight. */
    val totalActive: Int
        get() =
            streamingRequestIds.size +
                runningAgentIds.size +
                pendingToolIds.size +
                if (settingsLoading) 1 else 0

    /** Short human-readable summary of all in-flight activities. */
    fun describe(): String {
        if (totalActive == 0) return "Idle"
        val parts = mutableListOf<String>()
        if (streamingRequestIds.isNotEmpty()) {
            val n = streamingRequestIds.size
            parts += if (n == 1) "1 chat stream" else "$n chat streams"
        }
        if (runningAgentIds.isNotEmpty()) {
            val n = runningAgentIds.size
            parts += if (n == 1) "1 sub-agent" else "$n sub-agents"
        }
        if (pendingToolIds.isNotEmpty()) {
            val n = pendingToolIds.size
            parts += if (n == 1) "1 tool call" else "$n tool calls"
        }
        if (settingsLoading) {
            parts += "refreshing settings"
        }
        return parts.joinToString(separator = ", ")
    }
}

/**
 * Mutable holder for [InFlightState] that panels can update from coroutines.
 */
class InFlightStateHolder internal constructor() {
    internal val state: MutableState<InFlightState> = mutableStateOf(InFlightState())
    private val pendingToolKeys = mutableStateListOf<String>()

    /** Adds a streaming chat request id. No-op if already present. */
    fun markStreamStart(requestId: String) {
        val current = state.value
        if (requestId in current.streamingRequestIds) return
        state.value = current.copy(streamingRequestIds = current.streamingRequestIds + requestId)
    }

    /** Removes a streaming chat request id. No-op if absent. */
    fun markStreamEnd(requestId: String) {
        val current = state.value
        if (requestId !in current.streamingRequestIds) return
        state.value = current.copy(streamingRequestIds = current.streamingRequestIds - requestId)
    }

    /** Marks a sub-agent id as running. */
    fun markAgentStart(agentId: String) {
        val current = state.value
        if (agentId in current.runningAgentIds) return
        state.value = current.copy(runningAgentIds = current.runningAgentIds + agentId)
    }

    /** Marks a sub-agent id as no longer running. */
    fun markAgentEnd(agentId: String) {
        val current = state.value
        if (agentId !in current.runningAgentIds) return
        state.value = current.copy(runningAgentIds = current.runningAgentIds - agentId)
    }

    /** Sets the settings-loading flag. */
    fun setSettingsLoading(loading: Boolean) {
        val current = state.value
        if (current.settingsLoading == loading) return
        state.value = current.copy(settingsLoading = loading)
    }

    /** Sets the todo currently being processed by a running sub-agent. */
    fun setCurrentTodoInProgress(todo: TodoItem?) {
        val current = state.value
        if (current.currentTodoInProgress?.id == todo?.id && current.currentTodoInProgress?.status == todo?.status) return
        state.value = current.copy(currentTodoInProgress = todo)
    }

    /**
     * Internal API used by [rememberInFlightState] to publish a [ToolActivity]
     * received on the [ActivityPort]. The event is keyed by `toolId@requestId` so
     * concurrent calls of the same tool do not collapse into a single entry.
     *
     * A FINISHED event without a matching STARTED is ignored: the indicator
     * only reflects activities we know to be running.
     */
    internal fun onToolEvent(event: ToolActivity) {
        val key = event.toolId + "@" + (event.executionId ?: event.requestId ?: event.toolId)
        when (event.phase) {
            ToolActivityPhase.UPDATED -> Unit
            ToolActivityPhase.STARTED -> {
                if (key !in pendingToolKeys) {
                    pendingToolKeys += key
                    publishTools()
                }
            }
            ToolActivityPhase.FINISHED -> {
                if (pendingToolKeys.remove(key)) {
                    publishTools()
                }
            }
        }
    }

    private fun publishTools() {
        val ids = pendingToolKeys.map { it.substringBefore('@') }.toSet()
        val current = state.value
        if (current.pendingToolIds == ids) return
        state.value = current.copy(pendingToolIds = ids)
    }
}
