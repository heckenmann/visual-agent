package de.heckenmann.visualagent.ui.conversation
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import de.heckenmann.visualagent.protocol.CancellationToken
import de.heckenmann.visualagent.protocol.CancellationTokenImpl
import de.heckenmann.visualagent.protocol.ConversationPort
import de.heckenmann.visualagent.protocol.ConversationStreamRequest
import de.heckenmann.visualagent.ui.agents.*
import de.heckenmann.visualagent.ui.application.*
import de.heckenmann.visualagent.ui.canvas.*
import de.heckenmann.visualagent.ui.components.*
import de.heckenmann.visualagent.ui.conversation.*
import de.heckenmann.visualagent.ui.conversation.input.*
import de.heckenmann.visualagent.ui.conversation.queue.*
import de.heckenmann.visualagent.ui.conversation.suggestions.*
import de.heckenmann.visualagent.ui.files.*
import de.heckenmann.visualagent.ui.modal.*
import de.heckenmann.visualagent.ui.settings.*
import de.heckenmann.visualagent.ui.status.*
import de.heckenmann.visualagent.ui.todo.*
import de.heckenmann.visualagent.ui.workspace.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import de.heckenmann.visualagent.protocol.ConversationMessage as Message

/** Persist conversation placement without blocking the Compose main dispatcher. */
internal suspend fun persistConversationInputPlacement(
    conversationPort: ConversationPort,
    placement: de.heckenmann.visualagent.protocol.ConversationInputPlacement,
) {
    withContext(Dispatchers.IO) {
        val current = conversationPort.preferences()
        conversationPort.updatePreferences(current.copy(inputPlacement = placement))
    }
}

/** Returns a non-blocking callback that updates and persists the composer placement. */
internal fun conversationInputPlacementChange(
    scope: CoroutineScope,
    conversationPort: ConversationPort,
    listState: LazyListState,
    onPlacementChanged: (de.heckenmann.visualagent.protocol.ConversationInputPlacement) -> Unit,
): (de.heckenmann.visualagent.protocol.ConversationInputPlacement) -> Unit =
    { placement ->
        onPlacementChanged(placement)
        if (placement == de.heckenmann.visualagent.protocol.ConversationInputPlacement.CONVERSATION_MESSAGE) {
            scope.launch {
                withFrameNanos { }
                listState.jumpToLatest()
            }
        }
        scope.launch { persistConversationInputPlacement(conversationPort, placement) }
    }

/** Creates the send action shared by inline and fixed conversation composers. */
internal fun conversationSendAction(
    scope: CoroutineScope,
    queue: MessageQueue,
    messageGateway: ConversationMessageGateway,
    inFlight: InFlightStateHolder,
    conversationState: ConversationUiState,
    suggestionController: ConversationSuggestionController,
    contextReducedFlow: MutableStateFlow<Boolean>,
    onActiveTokenChange: (CancellationToken?) -> Unit,
): (String) -> Unit =
    { rawContent ->
        val content = rawContent.trim()
        if (content.isNotBlank()) {
            suggestionController.onUserInteraction()
            if (conversationState.sending) {
                queueUserMessage(
                    content = content,
                    enqueue = { message -> queue.enqueue(message, QueuedMessageSource.USER) },
                    queuedMessageCount = { queue.size },
                    onInputChange = {
                        conversationState.input = it
                        suggestionController.onInputChanged(it)
                    },
                    onStatusChange = { conversationState.status = it },
                )
            } else {
                scope.launch {
                    executeSend(
                        content = content,
                        messageGateway = messageGateway,
                        inFlight = inFlight,
                        onInputChange = {
                            conversationState.input = it
                            suggestionController.onInputChanged(it)
                        },
                        onSendingChange = {
                            conversationState.sending = it
                            suggestionController.onSendingChanged(it)
                        },
                        onStatusChange = { conversationState.status = it },
                        onActiveTokenChange = onActiveTokenChange,
                        onPendingUserMessageChange = { conversationState.pendingUserMessage = it },
                        onPendingUserEntryIdChange = { conversationState.pendingUserEntryId = it },
                        onStreamingEntryIdChange = { conversationState.streamingEntryId = it },
                        onStreamCompletion = conversationState::completeStream,
                        streamingFlow = conversationState.streaming,
                        streamingTurns = conversationState.streamingTurns,
                        contextReducedFlow = contextReducedFlow,
                    )
                }
            }
        }
    }

/**
 * Extracted conversation panel actions to keep [ConversationPanel] under the 300-LOC limit.
 */
internal fun handleClearConversation(
    scope: CoroutineScope,
    modalRequester: ComposeModalRequester,
    conversationPort: ConversationPort,
    activeToken: () -> CancellationToken?,
    onSendingChange: (Boolean) -> Unit,
    onStatusChange: (String) -> Unit,
    onHistoryRefresh: suspend () -> Unit,
    onTodosCleared: () -> Unit,
    clearGuard: Mutex,
) {
    modalRequester.requestConfirmation(
        ComposeConfirmationModal(
            title = "Clear conversation?",
            message =
                "This will stop any active request and running sub-agent jobs, delete all todos, " +
                    "then remove the persisted conversation history.",
            confirmDescription = "Clear conversation",
        ) {
            scope.launch {
                if (!clearGuard.tryLock()) return@launch
                var cleared = false
                try {
                    onSendingChange(true)
                    onStatusChange("Stopping active work and clearing conversation...")
                    activeToken()?.cancel()
                    withContext(Dispatchers.IO) { conversationPort.cancelActiveWork() }
                    val result =
                        conversationPort.clearAndCreateWelcome {
                            cleared = true
                            onTodosCleared()
                            onHistoryRefresh()
                            onStatusChange("Conversation cleared. Preparing welcome message...")
                        }
                    onHistoryRefresh()
                    onStatusChange(result.warning?.let { "Welcome could not be generated: $it" } ?: "Conversation cleared")
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    val action = if (cleared) "Welcome could not be generated" else "Conversation could not be cleared"
                    onStatusChange("$action: ${error.message ?: error::class.simpleName.orEmpty()}")
                } finally {
                    clearGuard.unlock()
                    onSendingChange(false)
                }
            }
        },
    )
}

/**
 * Queues a user message and clears the composer only after the queue accepted it.
 *
 * Keeping the composer content on failure lets the user retry without retyping the message.
 */
internal fun queueUserMessage(
    content: String,
    enqueue: (String) -> Unit,
    queuedMessageCount: () -> Int,
    onInputChange: (String) -> Unit,
    onStatusChange: (String) -> Unit,
) {
    runCatching { enqueue(content) }
        .onSuccess {
            onInputChange("")
            onStatusChange("Queued (${queuedMessageCount()})")
        }.onFailure {
            onStatusChange("Could not queue message: ${it.toUiErrorMessage()}")
        }
}

@Composable
internal fun ConversationEditModal(
    editingId: String?,
    history: List<Message>,
    conversationPort: ConversationPort,
    modalRequester: ComposeModalRequester,
    onDismiss: () -> Unit,
    onHistoryRefresh: suspend () -> Unit,
) {
    if (editingId == null) return
    val message = history.find { it.id == editingId } ?: return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(editingId) {
        modalRequester.request(
            ComposeContentModal(
                title = "Edit message",
                content = { dismiss ->
                    EditMessageForm(
                        content = message.content,
                        onDismiss = dismiss,
                        onSave = { newContent ->
                            scope.launch {
                                withContext(Dispatchers.IO) { conversationPort.updateMessage(editingId, newContent) }
                                onHistoryRefresh()
                                dismiss()
                            }
                        },
                    )
                },
                onDismiss = onDismiss,
            ),
        )
    }
}

/**
 * Executes a single message send: streams the response, updates state, and handles errors.
 *
 * Streaming runs on [Dispatchers.IO] so the UI thread is never blocked. The streaming
 * content is pushed to a [MutableStateFlow] (thread-safe, non-blocking via [tryEmit]).
 * Compose collects it via [collectAsState] on the Main dispatcher, fully decoupled from
 * the streaming coroutine. [onStreamCompletion] applies the persisted history only after
 * streaming completes, so the LazyColumn is not rebuilt on every token.
 */
internal suspend fun executeSend(
    content: String,
    messageGateway: ConversationMessageGateway,
    inFlight: InFlightStateHolder,
    onInputChange: (String) -> Unit,
    onSendingChange: (Boolean) -> Unit,
    onStatusChange: (String) -> Unit,
    onActiveTokenChange: (CancellationToken?) -> Unit,
    onPendingUserMessageChange: (String?) -> Unit,
    onPendingUserEntryIdChange: (String?) -> Unit,
    onStreamingEntryIdChange: (String?) -> Unit,
    onStreamCompletion: (List<Message>) -> Unit,
    streamingFlow: MutableStateFlow<String>,
    streamingTurns: MutableStateFlow<List<Message>> = MutableStateFlow(emptyList()),
    contextReducedFlow: MutableStateFlow<Boolean> = MutableStateFlow(false),
) {
    onInputChange("")
    onSendingChange(true)
    onStatusChange("Streaming...")
    val userEntryId =
        java.util.UUID
            .randomUUID()
            .toString()
    val assistantEntryId =
        java.util.UUID
            .randomUUID()
            .toString()
    onPendingUserMessageChange(content)
    onPendingUserEntryIdChange(userEntryId)
    onStreamingEntryIdChange(assistantEntryId)
    streamingFlow.value = ""
    streamingTurns.value = emptyList()
    contextReducedFlow.value = false
    val streamRequestId =
        java.util.UUID
            .randomUUID()
            .toString()
    val token = CancellationTokenImpl()
    onActiveTokenChange(token)
    inFlight.markStreamStart(streamRequestId)
    val streamedContent = StringBuilder()
    val streamedTurns = linkedMapOf<String, StringBuilder>()
    val result =
        runCatching {
            messageGateway.stream(ConversationStreamRequest(userEntryId, assistantEntryId, content), token) { update ->
                if (update.contextReduced) contextReducedFlow.value = true
                if (update.textDelta.isNotEmpty()) {
                    streamedContent.append(update.textDelta)
                    streamingFlow.value = streamedContent.toString()
                    streamedTurns.getOrPut(update.assistantTurnId) { StringBuilder() }.append(update.textDelta)
                    streamingTurns.value =
                        streamedTurns.map { (turnId, text) -> Message("assistant", text.toString(), id = turnId) }
                }
            }
        }
    try {
        val completedHistory = messageGateway.currentHistory()
        onStreamCompletion(completedHistory)
        result
            .onSuccess {
                onStatusChange("Ready")
            }.onFailure {
                onStatusChange(it.toUiErrorMessage())
            }
    } finally {
        contextReducedFlow.value = false
        inFlight.markStreamEnd(streamRequestId)
        onSendingChange(false)
        onActiveTokenChange(null)
    }
}
