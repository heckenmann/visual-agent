package de.heckenmann.visualagent.ui.conversation
import androidx.compose.runtime.Composable
import de.heckenmann.visualagent.protocol.CancellationToken
import de.heckenmann.visualagent.protocol.ConversationPort
import de.heckenmann.visualagent.ui.conversation.input.*
import de.heckenmann.visualagent.ui.conversation.queue.*
import de.heckenmann.visualagent.ui.conversation.suggestions.*
import de.heckenmann.visualagent.ui.modal.ComposeModalRequester
import de.heckenmann.visualagent.ui.status.InFlightStateHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Renders the queued-message controls and starts queued requests on demand. */
@Composable
internal fun ConversationPanelQueueStrip(
    queue: MessageQueue,
    scope: CoroutineScope,
    inFlight: InFlightStateHolder,
    messageGateway: ConversationMessageGateway,
    conversationState: ConversationUiState,
    activeToken: () -> CancellationToken?,
    onInputChange: (String) -> Unit,
    onSendingChange: (Boolean) -> Unit,
    onActiveTokenChange: (CancellationToken?) -> Unit,
) {
    MessageQueueStrip(
        queue = queue,
        onSendNow = { msg ->
            queue.remove(msg.id)
            activeToken()?.cancel()
            scope.launch {
                delay(200)
                executeSend(
                    content = msg.content,
                    messageGateway = messageGateway,
                    inFlight = inFlight,
                    onInputChange = onInputChange,
                    onSendingChange = onSendingChange,
                    onStatusChange = { conversationState.status = it },
                    onActiveTokenChange = onActiveTokenChange,
                    onPendingUserMessageChange = { conversationState.pendingUserMessage = it },
                    onPendingUserEntryIdChange = { conversationState.pendingUserEntryId = it },
                    onStreamingEntryIdChange = { conversationState.streamingEntryId = it },
                    onStreamCompletion = conversationState::completeStream,
                    streamingFlow = conversationState.streaming,
                )
            }
        },
        onClear = { queue.clear() },
        onToggleFlushMode = {
            queue.flushMode =
                if (queue.flushMode == QueueFlushMode.ONE_BY_ONE) {
                    QueueFlushMode.ALL_AT_ONCE
                } else {
                    QueueFlushMode.ONE_BY_ONE
                }
        },
    )
}

/** Hosts the edit modal while keeping the conversation panel focused on its main layout. */
@Composable
internal fun ConversationEditMessageOverlay(
    state: ConversationUiState,
    conversationPort: ConversationPort,
    modalRequester: ComposeModalRequester,
) {
    ConversationEditModal(
        editingId = state.editingId,
        history = state.history,
        conversationPort = conversationPort,
        modalRequester = modalRequester,
        onDismiss = { state.editingId = null },
        onHistoryRefresh = { state.replaceHistory(conversationPort.currentHistory()) },
    )
}
