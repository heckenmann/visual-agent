/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.conversation

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.heckenmann.danny.ui.agents.*
import de.heckenmann.danny.ui.application.*
import de.heckenmann.danny.ui.canvas.*
import de.heckenmann.danny.ui.components.*
import de.heckenmann.danny.ui.conversation.*
import de.heckenmann.danny.ui.files.*
import de.heckenmann.danny.ui.modal.*
import de.heckenmann.danny.ui.settings.*
import de.heckenmann.danny.ui.status.*
import de.heckenmann.danny.ui.todo.*
import de.heckenmann.danny.ui.workspace.*
import kotlinx.coroutines.flow.MutableStateFlow
import de.heckenmann.danny.protocol.ConversationHistoryPage as ConversationHistoryPage
import de.heckenmann.danny.protocol.ConversationMessage as Message

/**
 * The generation and page cursor identifying a conversation history request.
 */
internal data class ConversationHistoryRequest(
    /** History generation that owns this request and rejects stale responses. */
    val generation: Long,
    /** Number of persisted messages to skip when loading this page. */
    val offset: Int,
)

@Stable
internal class ConversationUiState(
    initialHistory: List<Message>,
) {
    var history: List<Message> by mutableStateOf(initialHistory.distinctPersistedMessages())
        private set
    val inputField = TextFieldState()
    private var handledDraft = ""
    var input: String
        get() = inputField.text.toString()
        set(value) {
            handledDraft = value
            if (value == input) return
            inputField.setTextAndPlaceCursorAtEnd(value)
        }

    /** Reports the current user edit once, including when a composer action runs before its observer. */
    fun consumeDraftEdit(): String? {
        val draft = input
        if (draft == handledDraft) return null
        handledDraft = draft
        return draft
    }

    var status by mutableStateOf("Ready")
    var sending by mutableStateOf(false)
    var editingId: String? by mutableStateOf(null)
    var deletingMessageIds: Set<String> by mutableStateOf(emptySet())
    var pendingUserMessage: String? by mutableStateOf(null)
    var pendingUserEntryId: String? by mutableStateOf(null)
    var streamingEntryId: String? by mutableStateOf(null)
    var isLoadingOlder by mutableStateOf(false)
        private set
    var hasMoreHistory by mutableStateOf(true)
        private set
    val streaming = MutableStateFlow("")
    val streamingTurns = MutableStateFlow<List<Message>>(emptyList())
    val contextReduced = MutableStateFlow(false)
    val liveTools =
        de.heckenmann.danny.ui.conversation.live
            .ConversationToolLiveState()

    private var historyGeneration = 0L
    private var reachedOldestHistory = false
    private var nextHistoryOffset = initialHistory.size

    /**
     * Tracks entries that have already been composed once.
     *
     * This is deliberately not Compose state: marking a row as known happens from its first
     * composition and must not trigger a second composition while its enter transition starts.
     */
    private val knownEntryIds = initialHistory.mapNotNull(Message::id).toMutableSet()

    fun replaceHistory(messages: List<Message>) {
        historyGeneration++
        history = messages.distinctPersistedMessages()
        markEntriesKnown(history)
        isLoadingOlder = false
        hasMoreHistory = history.isNotEmpty()
        nextHistoryOffset = history.size
        reachedOldestHistory = false
    }

    /** Atomically replaces transient entries with their persisted counterparts after one stream completes. */
    fun completeStream(messages: List<Message>) {
        historyGeneration++
        history = messages.distinctPersistedMessages()
        pendingUserMessage = null
        pendingUserEntryId = null
        streamingEntryId = null
        streaming.value = ""
        streamingTurns.value = emptyList()
        isLoadingOlder = false
        hasMoreHistory = history.isNotEmpty()
        nextHistoryOffset = history.size
        reachedOldestHistory = false
    }

    fun beginLatestRequest(): ConversationHistoryRequest {
        historyGeneration++
        isLoadingOlder = false
        return ConversationHistoryRequest(historyGeneration, 0)
    }

    /** Restores the initial snapshot unless a newer history operation has taken ownership. */
    fun applyInitialHistory(
        request: ConversationHistoryRequest,
        messages: List<Message>,
    ) {
        if (request.generation == historyGeneration) replaceHistory(messages)
    }

    fun applyLatest(
        request: ConversationHistoryRequest,
        page: ConversationHistoryPage,
    ): Boolean {
        if (request.generation != historyGeneration || request.offset != 0) return false
        val latestMessages = page.messages.distinctPersistedMessages()
        val latestIds = latestMessages.mapNotNull(Message::id).toSet()
        val retainedHistory = history.filter { it.id == null || it.id !in latestIds }
        history = retainedHistory + latestMessages
        nextHistoryOffset = page.nextOffset + retainedHistory.count { it.id != null }
        if (!reachedOldestHistory) {
            hasMoreHistory = page.hasMore
        }
        return true
    }

    fun beginOlderRequest(): ConversationHistoryRequest? {
        if (history.isEmpty() || isLoadingOlder || !hasMoreHistory) return null
        isLoadingOlder = true
        return ConversationHistoryRequest(historyGeneration, nextHistoryOffset)
    }

    fun applyOlder(
        request: ConversationHistoryRequest,
        page: ConversationHistoryPage,
    ): Int {
        if (request.generation != historyGeneration || request.offset != page.offset) return 0
        val existingIds = history.mapNotNull(Message::id).toSet()
        val older = page.messages.distinctPersistedMessages().filter { it.id == null || it.id !in existingIds }
        if (older.isNotEmpty()) {
            history = older.toList() + history
            markEntriesKnown(older)
        }
        nextHistoryOffset = page.nextOffset
        hasMoreHistory = page.hasMore
        reachedOldestHistory = !hasMoreHistory
        return older.size
    }

    fun finishOlderRequest(request: ConversationHistoryRequest) {
        if (request.generation == historyGeneration) {
            isLoadingOlder = false
        }
    }

    /** Clears transient state and treats the replacement history as already known after a full reset. */
    fun resetHistory(messages: List<Message>) {
        liveTools.clear()
        knownEntryIds.clear()
        replaceHistory(messages)
        pendingUserMessage = null
        pendingUserEntryId = null
        streamingEntryId = null
        streaming.value = ""
        streamingTurns.value = emptyList()
        nextHistoryOffset = messages.size
    }

    /** Returns whether this entry should play the new-message animation on first composition. */
    fun shouldAnimateEntry(id: String?): Boolean = id != null && id !in knownEntryIds

    /** Marks a rendered entry as known without changing its stable identity. */
    fun markEntryKnown(id: String?) {
        if (id != null) knownEntryIds += id
    }

    private fun markEntriesKnown(messages: List<Message>) {
        knownEntryIds += messages.mapNotNull(Message::id)
    }
}

internal fun List<Message>.distinctPersistedMessages(): List<Message> {
    val seenIds = mutableSetOf<String>()
    return asReversed()
        .filter { message -> message.id?.let(seenIds::add) ?: true }
        .asReversed()
}

@Composable
internal fun rememberConversationUiState(initialHistory: List<Message>): ConversationUiState =
    androidx.compose.runtime.remember { ConversationUiState(initialHistory) }
