package de.heckenmann.visualagent.ui.conversation

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import de.heckenmann.visualagent.protocol.CancellationToken

internal val LocalComposerEscapeKey = staticCompositionLocalOf<ComposerEscapeKey?> { null }

/** Passively observes Escape across workspace focus changes, without handling it globally. */
@Composable
internal fun ComposerEscapeTracking(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val key = remember(LocalWindowInfo.current.isWindowFocused) { ComposerEscapeKey() }
    CompositionLocalProvider(LocalComposerEscapeKey provides key) {
        Box(
            modifier =
                modifier.onPreviewKeyEvent { event ->
                    key.observe(event)
                    false
                },
        ) {
            content()
        }
    }
}

/** Tracks physical Escape across focus changes so key repeat cannot cancel a subsequent request. */
internal class ComposerEscapeKey {
    private var held = false
    private var fresh = false
    private var handled = false
    private var releaseHandled = false

    /** Observes the event in preview, even if a different control will consume it. */
    fun observe(event: KeyEvent) {
        if (event.key != Key.Escape) return
        when (event.type) {
            KeyEventType.KeyDown -> observePress()
            KeyEventType.KeyUp -> observeRelease()
        }
    }

    /** Records a press without dispatching a composer action. */
    fun observePress() {
        fresh = !held
        if (fresh) handled = false
        releaseHandled = false
        held = true
    }

    /** Records a release, including a release when a different control has focus. */
    fun observeRelease() {
        releaseHandled = handled
        held = false
        fresh = false
        handled = false
    }

    /** Dispatches after text-field handlers and defers to the IME while composing text. */
    fun handle(
        event: KeyEvent,
        composing: Boolean,
        onEscape: () -> Boolean,
    ): Boolean {
        if (event.key != Key.Escape) return false
        if (event.type == KeyEventType.KeyUp) return releaseHandled
        if (event.type != KeyEventType.KeyDown) return false
        val modified = event.isAltPressed || event.isCtrlPressed || event.isMetaPressed || event.isShiftPressed
        return dispatchPress(composing || modified, onEscape)
    }

    /** Dispatches a fresh press once, unless a higher-priority consumer owns it. */
    fun dispatchPress(
        reserved: Boolean,
        onEscape: () -> Boolean,
    ): Boolean {
        if (fresh) {
            fresh = false
            handled = !reserved && onEscape()
        }
        return handled
    }
}

/** Sends one cancellation to the foreground token, or leaves the key unhandled when there is no request. */
internal fun cancelForegroundResponse(
    token: CancellationToken?,
    onUserInteraction: () -> Unit,
): Boolean {
    if (token == null) return false
    if (!token.isCancelled) {
        onUserInteraction()
        token.cancel()
    }
    return true
}

/** Lets completion suggestions consume Escape before it reaches the foreground response. */
internal fun dismissSuggestionOrCancelResponse(
    suggestions: ConversationSuggestionController,
    cancelForeground: () -> Boolean,
): Boolean {
    val suggestion = suggestions.state.value
    if (suggestion.text.isBlank()) return cancelForeground()
    suggestions.onUserInteraction()
    return true
}
