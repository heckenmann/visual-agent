package de.heckenmann.visualagent.ui.conversation.input
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import de.heckenmann.visualagent.protocol.ConversationPort
import de.heckenmann.visualagent.protocol.SettingsPort
import de.heckenmann.visualagent.ui.conversation.*
import de.heckenmann.visualagent.ui.conversation.suggestions.ConversationSuggestionController
import kotlinx.coroutines.CancellationException

/** Cancels interpolation on disposal and suspends idle suggestions during preparation. */
@Composable
internal fun rememberPromptInterpolationController(
    conversation: ConversationPort,
    settings: SettingsPort,
    state: ConversationUiState,
    suggestions: ConversationSuggestionController,
    send: (String) -> Unit,
): PromptInterpolationController {
    val scope = rememberCoroutineScope()
    val latestSend by rememberUpdatedState(send)
    val latestSuggestions by rememberUpdatedState(suggestions)
    val controller =
        remember(conversation, settings, state) {
            PromptInterpolationController(
                conversation,
                settings,
                scope,
                { state.input },
                {
                    state.input = it
                    latestSuggestions.onInputChanged(it)
                },
                { latestSend(it) },
                { state.status = it },
                consumeDraftEdit = state::consumeDraftEdit,
                onDraftEdited = { latestSuggestions.onInputChanged(it) },
            )
        }
    val busy by controller.busy.collectAsState()
    LaunchedEffect(controller, state) {
        snapshotFlow { state.input }.collect { controller.synchronizeDraft() }
    }
    LaunchedEffect(busy, state.sending, suggestions) { suggestions.onSendingChanged(busy || state.sending) }
    DisposableEffect(controller, settings) {
        val listener =
            settings.addChangeListener { snapshot ->
                controller.onSettingsChanged(snapshot.automaticPromptInterpolation)
            }
        onDispose { listener.close() }
    }
    LaunchedEffect(controller, settings) {
        try {
            controller.initializeSettings(settings.snapshotAsync().automaticPromptInterpolation)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A failed optional preload is retried safely during the first send.
        }
    }
    DisposableEffect(controller) { onDispose { controller.cancel(report = false) } }
    return controller
}
