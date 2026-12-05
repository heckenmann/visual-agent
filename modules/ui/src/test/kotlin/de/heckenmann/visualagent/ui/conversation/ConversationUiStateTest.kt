package de.heckenmann.visualagent.ui.conversation

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import de.heckenmann.visualagent.protocol.ConversationHistoryPage as ConversationHistoryPage
import de.heckenmann.visualagent.protocol.ConversationMessage as Message

class ConversationUiStateTest {
    @Test
    fun `user edits are consumed once and programmatic replacements are already handled`() {
        val state = ConversationUiState(emptyList())
        state.input = "Refined draft"

        assertNull(state.consumeDraftEdit())
        state.inputField.setTextAndPlaceCursorAtEnd("Edited draft")
        assertEquals("Edited draft", state.consumeDraftEdit())
        assertNull(state.consumeDraftEdit())
        state.inputField.setTextAndPlaceCursorAtEnd("Refined draft")
        assertEquals("Refined draft", state.consumeDraftEdit())
    }

    @Test
    fun `a pending initial load cannot restore history after a reset`() {
        val state = ConversationUiState(emptyList())
        val initialRequest = state.beginLatestRequest()

        state.resetHistory(emptyList())
        state.applyInitialHistory(initialRequest, listOf(message("before-clear")))

        assertTrue(state.history.isEmpty())
    }

    @Test
    fun `latest generation rejects an older page already in flight`() {
        val state = ConversationUiState(listOf(message("recent-1")))
        val olderRequest = state.beginOlderRequest()!!
        val latestRequest = state.beginLatestRequest()

        assertTrue(
            state.applyLatest(latestRequest, ConversationHistoryPage(listOf(message("recent-2")), offset = 0, hasMore = true)),
        )
        assertEquals(
            0,
            state.applyOlder(olderRequest, ConversationHistoryPage(listOf(message("older-1")), offset = 1, hasMore = true)),
        )
        assertEquals(listOf("recent-1", "recent-2"), state.history.map { it.id })
    }

    @Test
    fun `latest page keeps older history paging available for the next traversal`() {
        val state = ConversationUiState(listOf(message("recent-1")))
        val latestRequest = state.beginLatestRequest()
        state.applyLatest(latestRequest, ConversationHistoryPage(listOf(message("recent-2")), offset = 0, hasMore = true))

        assertEquals(2, state.beginOlderRequest()!!.offset)
    }

    @Test
    fun `latest refresh advances paging beyond all retained older history`() {
        val state = ConversationUiState(listOf(message("oldest"), message("older"), message("recent")))
        val latestRequest = state.beginLatestRequest()

        state.applyLatest(
            latestRequest,
            ConversationHistoryPage(listOf(message("recent"), message("newest")), offset = 0, hasMore = true, nextOffset = 2),
        )

        assertEquals(4, state.beginOlderRequest()!!.offset)
    }

    @Test
    fun `history replacement resets the oldest-page exhaustion state`() {
        val state = ConversationUiState(listOf(message("recent-1")))
        val request = state.beginOlderRequest()!!
        state.applyOlder(request, ConversationHistoryPage(emptyList(), offset = 1, hasMore = false))

        state.replaceHistory(listOf(message("recent-2")))

        assertEquals(1, state.beginOlderRequest()!!.offset)
    }

    @Test
    fun `latest page preserves already loaded older history`() {
        val state = ConversationUiState(listOf(message("oldest"), message("recent-1")))
        val request = state.beginLatestRequest()

        state.applyLatest(request, ConversationHistoryPage(listOf(message("recent-1"), message("recent-2")), 0, true))

        assertEquals(listOf("oldest", "recent-1", "recent-2"), state.history.map { it.id })
    }

    @Test
    fun `older pages prepend unique messages and publish exhaustion`() {
        val state = ConversationUiState(listOf(message("recent-1")))
        val request = state.beginOlderRequest()!!

        val added =
            state.applyOlder(
                request,
                ConversationHistoryPage(
                    listOf(message("older-1"), message("recent-1")),
                    offset = 1,
                    hasMore = false,
                ),
            )
        state.finishOlderRequest(request)

        assertEquals(1, added)
        assertEquals(listOf("older-1", "recent-1"), state.history.map { it.id })
        assertFalse(state.hasMoreHistory)
        assertFalse(state.isLoadingOlder)
    }

    @Test
    fun `older paging continues past expanded group duplicates`() {
        val parent = Message("assistant", "Checking", id = "turn", assistantToolTurn = true)
        val tool = Message("tool", "Tool result", id = "tool-call", parentAssistantTurnId = "turn", turnOrder = 0)
        val state = ConversationUiState(emptyList())
        val latestRequest = state.beginLatestRequest()
        state.applyLatest(
            latestRequest,
            ConversationHistoryPage(listOf(parent, tool), offset = 0, hasMore = true, nextOffset = 1),
        )

        val duplicateRequest = state.beginOlderRequest()!!
        val duplicateCount =
            state.applyOlder(
                duplicateRequest,
                ConversationHistoryPage(listOf(parent, tool), offset = 1, hasMore = true, nextOffset = 2),
            )
        state.finishOlderRequest(duplicateRequest)

        assertEquals(0, duplicateCount)
        assertTrue(state.hasMoreHistory)
        val olderRequest = state.beginOlderRequest()!!
        assertEquals(2, olderRequest.offset)
        val olderCount =
            state.applyOlder(
                olderRequest,
                ConversationHistoryPage(listOf(message("older")), offset = 2, hasMore = false, nextOffset = 3),
            )
        state.finishOlderRequest(olderRequest)

        assertEquals(1, olderCount)
        assertEquals(listOf("older", "turn", "tool-call"), state.history.map { it.id })
        assertFalse(state.hasMoreHistory)
    }

    @Test
    fun `history boundaries keep only the newest occurrence of a persisted message`() {
        val state = ConversationUiState(listOf(message("duplicate", "stale"), message("duplicate", "initial")))

        state.replaceHistory(listOf(message("duplicate", "old"), message("duplicate", "replacement")))
        val request = state.beginLatestRequest()
        state.applyLatest(
            request,
            ConversationHistoryPage(
                listOf(message("duplicate", "page-old"), message("duplicate", "page-new")),
                offset = 0,
                hasMore = false,
            ),
        )

        assertEquals(listOf("page-new"), state.history.map { it.content })
    }

    @Test
    fun `timeline emits a unique key when history contains a repeated persisted id`() {
        val items =
            buildConversationTimeline(
                history = listOf(message("duplicate", "stale"), message("duplicate", "newest")),
                pendingUserMessage = null,
                streamingContent = "",
                requestActive = false,
                showOlderHistoryLoading = false,
                includeInlineComposer = false,
            )

        assertEquals(listOf("duplicate"), items.map { it.stableKey })
        assertEquals("newest", (items.single() as ConversationTimelineItem.MessageEntry).message.content)
    }

    @Test
    fun `timeline keeps the newest message group before older history`() {
        val items =
            buildConversationTimeline(
                history = listOf(message("oldest"), message("newest")),
                pendingUserMessage = "pending",
                streamingContent = "streaming",
                pendingUserEntryId = "pending-id",
                streamingEntryId = "streaming-id",
                requestActive = true,
                showOlderHistoryLoading = true,
                includeInlineComposer = true,
            )

        assertIs<ConversationTimelineItem.InlineComposer>(items[0])
        assertIs<ConversationTimelineItem.MessageEntry>(items[1])
        assertIs<ConversationTimelineItem.MessageEntry>(items[2])
        assertEquals("newest", items[3].stableKey)
        val olderGroup = assertIs<ConversationTimelineItem.PersistedGroup>(items[3]).group
        assertEquals(listOf("newest", "oldest"), olderGroup.messages.map { it.message.id })
        assertIs<ConversationTimelineItem.OlderHistoryLoading>(items[4])
        assertEquals(items.size, items.map { it.stableKey }.distinct().size)
    }

    @Test
    fun `timeline retains a pending user message when persisted history is empty`() {
        val items =
            buildConversationTimeline(
                history = emptyList(),
                pendingUserMessage = "Hello, agent!",
                streamingContent = "",
                requestActive = true,
                showOlderHistoryLoading = false,
                includeInlineComposer = false,
                pendingUserEntryId = "pending-user",
            )

        val pending = assertIs<ConversationTimelineItem.MessageEntry>(items.single())
        assertEquals("user", pending.message.role)
        assertEquals("Hello, agent!", pending.message.content)
        assertEquals("pending-user", pending.stableKey)
    }

    @Test
    fun `streaming and persisted answer retain one timeline identity and type`() {
        val id = "assistant-id"
        val streaming =
            buildConversationTimeline(emptyList(), null, "partial", false, false, false, streamingEntryId = id).single()
        val persisted =
            buildConversationTimeline(listOf(Message("assistant", "complete", id = id)), null, "", false, false, false).single()

        assertIs<ConversationTimelineItem.MessageEntry>(streaming)
        assertIs<ConversationTimelineItem.MessageEntry>(persisted)
        assertEquals(streaming.stableKey, persisted.stableKey)
        assertTrue(streaming.isStreaming)
        assertFalse(persisted.isStreaming)
    }

    @Test
    fun `history refresh never duplicates an active streaming entry`() {
        val id = "assistant-id"
        val items =
            buildConversationTimeline(
                history = listOf(Message("assistant", "Persisted answer", id = id)),
                pendingUserMessage = null,
                streamingContent = "Partial answer",
                streamingEntryId = id,
                requestActive = false,
                showOlderHistoryLoading = false,
                includeInlineComposer = false,
            )

        assertEquals(listOf(id), items.map { it.stableKey })
        assertFalse((items.single() as ConversationTimelineItem.MessageEntry).isStreaming)
    }

    @Test
    fun `loaded history remains known while newly rendered entries animate once`() {
        val state = ConversationUiState(listOf(message("persisted")))

        assertFalse(state.shouldAnimateEntry("persisted"))
        assertTrue(state.shouldAnimateEntry("new-entry"))
        state.markEntryKnown("new-entry")

        assertFalse(state.shouldAnimateEntry("new-entry"))
        val request = state.beginOlderRequest()
        state.applyOlder(request!!, ConversationHistoryPage(listOf(message("older")), request.offset, hasMore = false))
        assertFalse(state.shouldAnimateEntry("older"))
    }

    @Test
    fun `latest history entries remain eligible for their first enter animation`() {
        val state = ConversationUiState(listOf(message("persisted")))
        val request = state.beginLatestRequest()

        state.applyLatest(request, ConversationHistoryPage(listOf(message("new")), offset = 0, hasMore = false))

        assertTrue(state.shouldAnimateEntry("new"))
        state.markEntryKnown("new")
        assertFalse(state.shouldAnimateEntry("new"))
    }

    @Test
    fun `unrendered completed stream remains eligible for one enter animation`() {
        val state = ConversationUiState(emptyList())

        state.completeStream(listOf(message("user"), Message("assistant", "Response", id = "assistant")))

        assertTrue(state.shouldAnimateEntry("user"))
        assertTrue(state.shouldAnimateEntry("assistant"))
    }

    @Test
    fun `completed stream does not reanimate an entry already rendered while streaming`() {
        val state = ConversationUiState(emptyList())
        state.markEntryKnown("user")
        state.markEntryKnown("assistant")

        state.completeStream(listOf(message("user"), Message("assistant", "Response", id = "assistant")))

        assertFalse(state.shouldAnimateEntry("user"))
        assertFalse(state.shouldAnimateEntry("assistant"))
    }

    @Test
    fun `stream completion replaces transient entries with one persisted identity`() {
        val state = ConversationUiState(emptyList())
        state.pendingUserMessage = "Request"
        state.pendingUserEntryId = "user-id"
        state.streamingEntryId = "assistant-id"
        state.streaming.value = "Partial answer"

        state.completeStream(
            listOf(
                Message("user", "Request", id = "user-id"),
                Message("assistant", "Complete answer", id = "assistant-id"),
            ),
        )

        val entries =
            buildConversationTimeline(
                history = state.history,
                pendingUserMessage = state.pendingUserMessage,
                streamingContent = state.streaming.value,
                requestActive = false,
                showOlderHistoryLoading = false,
                includeInlineComposer = false,
                pendingUserEntryId = state.pendingUserEntryId,
                streamingEntryId = state.streamingEntryId,
            ).filterIsInstance<ConversationTimelineItem.MessageEntry>()

        assertEquals(listOf("assistant-id", "user-id"), entries.map { it.stableKey })
        assertTrue(entries.none { it.isStreaming })
        assertEquals(null, state.pendingUserMessage)
        assertEquals(null, state.pendingUserEntryId)
        assertEquals(null, state.streamingEntryId)
    }

    private fun message(
        id: String,
        content: String = id,
    ): Message = Message("user", content, id = id)
}
