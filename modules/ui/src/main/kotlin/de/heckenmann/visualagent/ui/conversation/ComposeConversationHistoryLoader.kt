package de.heckenmann.visualagent.ui.conversation

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.ConversationPort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class ConversationHistoryLoadStatus {
    LOADING,
    LOADED,
    FAILED,
}

/** Loads server-owned conversation history without blocking the Compose dispatcher. */
@Composable
internal fun loadConversationHistory(
    conversationPort: ConversationPort,
    conversationState: ConversationUiState,
    attempt: Int,
): ConversationHistoryLoadStatus {
    var status by remember(conversationPort, attempt) { mutableStateOf(ConversationHistoryLoadStatus.LOADING) }
    LaunchedEffect(conversationPort, conversationState, attempt) {
        val request = conversationState.beginLatestRequest()
        try {
            val history = withContext(Dispatchers.IO) { conversationPort.currentHistory() }
            conversationState.applyInitialHistory(request, history)
            status = ConversationHistoryLoadStatus.LOADED
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            status = ConversationHistoryLoadStatus.FAILED
        }
    }
    return status
}

/** Displays the initial history request above the timeline and offers a retry after failure. */
@Composable
internal fun ConversationHistoryLoadIndicator(
    status: ConversationHistoryLoadStatus,
    onRetry: () -> Unit,
) {
    when (status) {
        ConversationHistoryLoadStatus.LOADING ->
            LinearProgressIndicator(
                Modifier.fillMaxWidth().semantics { contentDescription = "Loading conversation history" },
            )
        ConversationHistoryLoadStatus.FAILED ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Could not load conversation history.", Modifier.weight(1f))
                TextButton(onClick = onRetry) { Text("Retry") }
            }
        ConversationHistoryLoadStatus.LOADED -> Unit
    }
}
