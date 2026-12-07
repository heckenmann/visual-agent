package de.heckenmann.visualagent.ui.conversation

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.CancellationToken
import de.heckenmann.visualagent.protocol.ConversationHistoryPage
import de.heckenmann.visualagent.protocol.ConversationInputPlacement
import de.heckenmann.visualagent.protocol.ConversationMessage
import de.heckenmann.visualagent.protocol.ConversationPort
import de.heckenmann.visualagent.protocol.ConversationPreferences
import de.heckenmann.visualagent.protocol.ConversationStreamRequest
import de.heckenmann.visualagent.protocol.ConversationStreamResult
import de.heckenmann.visualagent.protocol.ConversationStreamUpdate
import de.heckenmann.visualagent.protocol.SettingsPort
import de.heckenmann.visualagent.protocol.SettingsSnapshot
import de.heckenmann.visualagent.ui.modal.ComposeModalRequester
import de.heckenmann.visualagent.ui.status.InFlightStateHolder
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Covers focus-scoped foreground cancellation at the composer and conversation transport boundaries. */
class ConversationEscapeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `inline composer cancels only the active stream and preserves the draft and partial result`() {
        exerciseForeground(ConversationInputPlacement.CONVERSATION_MESSAGE, streaming = true)
    }

    @Test
    fun `pinned composer cancels a foreground model or tool wait before the first chunk`() {
        exerciseForeground(ConversationInputPlacement.FIXED, streaming = false)
    }

    @Test
    fun `a held Escape does not cancel the next request and active IME composition takes priority`() {
        val key = ComposerEscapeKey()
        var calls = 0
        val cancel = {
            calls++
            true
        }

        key.observePress()
        assertFalse(key.dispatchPress(reserved = true, onEscape = cancel))
        key.observePress()
        assertFalse(key.dispatchPress(reserved = false, onEscape = cancel))
        key.observeRelease()
        assertEquals(0, calls)

        // A different control consumes the initial press; changing focus does not make its repeat fresh.
        key.observePress()
        key.observePress()
        assertFalse(key.dispatchPress(reserved = false, onEscape = cancel))
        key.observeRelease()
        assertEquals(0, calls)

        key.observePress()
        assertTrue(key.dispatchPress(reserved = false, onEscape = cancel))
        key.observePress()
        assertTrue(key.dispatchPress(reserved = false, onEscape = cancel))
        key.observeRelease()
        assertEquals(1, calls)
    }

    @Test
    fun `first Escape after release in another window is fresh`() {
        val focused = mutableStateOf(true)
        val window =
            object : WindowInfo {
                override val isWindowFocused: Boolean get() = focused.value
            }
        lateinit var tracker: ComposerEscapeKey
        compose.setContent {
            CompositionLocalProvider(LocalWindowInfo provides window) {
                ComposerEscapeTracking { tracker = checkNotNull(LocalComposerEscapeKey.current) }
            }
        }
        var calls = 0
        val press = {
            tracker.observePress()
            tracker.dispatchPress(false) {
                calls++
                true
            }
        }
        compose.runOnIdle {
            press()
            focused.value = false
        }
        compose.runOnIdle { focused.value = true }
        compose.runOnIdle {
            press()
            assertEquals(2, calls)
        }
    }

    private fun exerciseForeground(
        placement: ConversationInputPlacement,
        streaming: Boolean,
    ) {
        val token = AtomicReference<CancellationToken>()
        val history = AtomicReference<List<ConversationMessage>>(emptyList())
        val cancelled = CompletableDeferred<Unit>()
        val cancellations = AtomicInteger()
        val foreground =
            mockk<ConversationPort>(relaxed = true) {
                every { preferences() } returns ConversationPreferences(inputPlacement = placement)
                coEvery { currentHistory() } answers { history.get() }
                coEvery { latest() } answers { ConversationHistoryPage(history.get(), 0, false) }
                coEvery { stream(any(), any(), any()) } coAnswers {
                    val request = firstArg<ConversationStreamRequest>()
                    val activeToken = secondArg<CancellationToken>()
                    activeToken.onCancelled {
                        cancellations.incrementAndGet()
                        cancelled.complete(Unit)
                    }
                    if (streaming) {
                        thirdArg<
                            (
                                ConversationStreamUpdate,
                            ) -> Unit,
                        >()(ConversationStreamUpdate(request.assistantEntryId, "Partial"))
                    }
                    token.set(activeToken)
                    cancelled.await()
                    val partial =
                        ConversationMessage(
                            "assistant",
                            if (streaming) "Partial (cancelled)" else "(cancelled)",
                            id = request.assistantEntryId,
                        )
                    history.set(listOf(ConversationMessage("user", request.content, id = request.userEntryId), partial))
                    ConversationStreamResult(partial)
                }
            }
        val activity = InFlightStateHolder()
        val otherFocus = FocusRequester()
        val settings =
            mockk<SettingsPort>(relaxed = true) {
                coEvery { snapshotAsync() } returns SettingsSnapshot(followUpSuggestionsEnabled = false)
            }
        compose.setContent {
            MaterialTheme {
                ComposerEscapeTracking {
                    Column {
                        Box(
                            Modifier
                                .size(20.dp)
                                .focusRequester(otherFocus)
                                .onPreviewKeyEvent { true }
                                .focusable(),
                        )
                        Box(Modifier.size(600.dp, 460.dp)) {
                            ConversationPanel(
                                modalRequester = ComposeModalRequester { },
                                inFlight = activity,
                                activityPort = mockk(relaxed = true),
                                todoPort = mockk(relaxed = true),
                                conversationPort = foreground,
                                suggestionPort = mockk(relaxed = true),
                                settingsPort = settings,
                            )
                        }
                    }
                }
            }
        }
        val field = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.InsertTextAtCursor))
        field.performTextInput("Send this")
        compose.onNodeWithContentDescription("Send message").performClick()
        compose.waitUntil(10_000) { token.get() != null }
        compose.runOnIdle {
            activity.markAgentStart("independent-background-agent")
            otherFocus.requestFocus()
        }
        field.performKeyInput { keyDown(Key.Escape) }
        assertFalse(token.get().isCancelled)
        field.performClick().assertIsFocused().performKeyInput {
            advanceEventTime(750)
            keyUp(Key.Escape)
        }
        assertFalse(token.get().isCancelled)

        // The trailing stop button is inside the field decorator but does not own the shortcut.
        val stop = compose.onNodeWithContentDescription("Cancel response")
        stop.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        stop.assertIsFocused().performKeyInput { pressKey(Key.Escape) }
        assertFalse(token.get().isCancelled)

        field.performClick().assertIsFocused().performTextInput("Queued follow-up")
        field.performKeyInput { pressKey(Key.Enter) }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Queued (1)").fetchSemanticsNodes().size == 1 }
        field.performTextInput("Keep this draft")
        compose.mainClock.autoAdvance = false
        field.performKeyInput { pressKey(Key.Escape) }
        compose.waitUntil(10_000) {
            history.get().size == 2 &&
                activity.state.value.streamingRequestIds
                    .isEmpty()
        }
        compose.mainClock.advanceTimeBy(300)
        field.performKeyInput { pressKey(Key.Escape) }
        assertEquals("Keep this draft", field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        compose.onNodeWithText("Queued follow-up").assertExists()
        assertEquals(1, cancellations.get())
        assertEquals(setOf("independent-background-agent"), activity.state.value.runningAgentIds)
        assertTrue(
            activity.state.value.streamingRequestIds
                .isEmpty(),
        )
        assertEquals(if (streaming) "Partial (cancelled)" else "(cancelled)", history.get().last().content)
        verify(exactly = 0) { foreground.cancelActiveWork() }
        coVerify(exactly = 1) { foreground.stream(any(), any(), any()) }
    }
}
