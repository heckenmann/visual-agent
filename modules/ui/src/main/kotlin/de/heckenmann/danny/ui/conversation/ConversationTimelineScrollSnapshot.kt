/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.conversation

import de.heckenmann.danny.protocol.ConversationMessage
import de.heckenmann.danny.protocol.TodoItem

/** Immutable content observations, independent of row grouping and history-page indices. */
internal data class ConversationTimelineScrollSnapshot(
    /** Ordered content-bearing entries observed in the conversation timeline. */
    val entries: List<ConversationScrollEntry>,
) {
    /** Detects updates and inserted activity, but not older entries appended to the timeline. */
    fun hasNewContentSince(previous: ConversationTimelineScrollSnapshot): Boolean {
        val known = previous.entries.associateBy { it.key }
        if (entries.any { entry -> known[entry.key]?.let { it != entry } == true }) return true
        val lastSequence = previous.entries.maxOfOrNull { it.sequence } ?: 0
        if (entries.any { it.key !in known && it.sequence > lastSequence }) return true
        val oldestKnownIndex = entries.indexOfLast { it.key in known }
        if (oldestKnownIndex < 0) return entries.isNotEmpty()
        return entries.take(oldestKnownIndex + 1).any { it.key !in known }
    }
}

/** Content-bearing activity identities used by automatic conversation following. */
internal sealed interface ConversationScrollEntry {
    val key: String
    val sequence: Long

    /**
     * A persisted conversation message included in an automatic-scroll snapshot.
     */
    data class Message(
        /** Stable identity used to compare message activity across snapshots. */
        override val key: String,
        /** Message content and persisted ordering metadata. */
        val message: ConversationMessage,
    ) : ConversationScrollEntry {
        /** Timeline ordering sequence associated with the message. */
        override val sequence: Long get() = message.timelineSequence ?: 0
    }

    /**
     * A todo and its response activity included in an automatic-scroll snapshot.
     */
    data class Todo(
        /** Stable identity used to compare todo activity across snapshots. */
        override val key: String,
        /** Todo content and persisted ordering metadata. */
        val todo: TodoItem,
        /** Whether the todo is an archived snapshot. */
        val deleted: Boolean,
        /** Current response text associated with the todo. */
        val text: String,
        /** Current execution identifier, or null when no execution is active. */
        val executionId: String?,
        /** Agent assigned to the current execution, when present. */
        val agentId: String?,
        /** Whether the current response is still streaming. */
        val streaming: Boolean,
        /** Whether the current execution is undergoing review. */
        val reviewing: Boolean,
    ) : ConversationScrollEntry {
        /** Timeline ordering sequence associated with the todo. */
        override val sequence: Long get() = todo.timelineSequence
    }
}

/** Captures every rendered activity without retaining mutable todo-response holders. */
internal fun conversationTimelineScrollSnapshot(timeline: List<ConversationTimelineItem>): ConversationTimelineScrollSnapshot =
    ConversationTimelineScrollSnapshot(
        buildList {
            timeline.forEach { item ->
                when (item) {
                    is ConversationTimelineItem.MessageEntry -> add(ConversationScrollEntry.Message(item.stableKey, item.message))
                    is ConversationTimelineItem.Persisted -> add(ConversationScrollEntry.Message(item.stableKey, item.message))
                    is ConversationTimelineItem.PersistedGroup ->
                        item.group.messages.forEach { message -> add(ConversationScrollEntry.Message(message.stableKey, message.message)) }
                    is ConversationTimelineItem.Streaming ->
                        add(ConversationScrollEntry.Message(item.stableKey, ConversationMessage("assistant", item.content, id = item.id)))
                    is ConversationTimelineItem.PendingUser ->
                        add(ConversationScrollEntry.Message(item.stableKey, ConversationMessage("user", item.content, id = item.id)))
                    is ConversationTimelineItem.TodoCard ->
                        add(
                            ConversationScrollEntry.Todo(
                                key = item.stableKey,
                                todo = item.todo,
                                deleted = item.deleted,
                                text = item.responseState.text,
                                executionId = item.responseState.executionId,
                                agentId = item.responseState.agentId,
                                streaming = item.responseState.isStreaming,
                                reviewing = item.responseState.isReviewing,
                            ),
                        )
                    ConversationTimelineItem.InlineComposer,
                    ConversationTimelineItem.Empty,
                    ConversationTimelineItem.OlderHistoryLoading,
                    -> Unit
                }
            }
        },
    )
