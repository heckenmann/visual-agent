/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.conversation

import de.heckenmann.danny.protocol.TodoItem
import de.heckenmann.danny.ui.todo.TodoResponseState
import de.heckenmann.danny.protocol.ConversationMessage as Message

internal sealed interface ConversationTimelineItem {
    val stableKey: String

    data object InlineComposer : ConversationTimelineItem {
        override val stableKey = "conversation-input"
    }

    /**
     * An assistant response row whose content is still arriving from the provider.
     */
    data class Streaming(
        /** Current streamed assistant response text. */
        val content: String,
        /** Stable entry identifier retained for the duration of this stream. */
        val id: String,
    ) : ConversationTimelineItem {
        /** Stable key used by Compose to retain this streamed row. */
        override val stableKey = id
    }

    /**
     * A user message row submitted locally and awaiting persistence.
     */
    data class PendingUser(
        /** Submitted user text waiting for persistence. */
        val content: String,
        /** Stable entry identifier shared with the pending submission. */
        val id: String,
    ) : ConversationTimelineItem {
        /** Stable key used by Compose to retain this pending user row. */
        override val stableKey = id
    }

    /**
     * A conversation timeline row with its chronological position and streaming state.
     */
    data class MessageEntry(
        /** Conversation message rendered by this timeline row. */
        val message: Message,
        /** Position of the message in chronological conversation order. */
        val chronologicalIndex: Int,
        /** Whether the row represents a currently streaming message. */
        val isStreaming: Boolean = false,
    ) : ConversationTimelineItem {
        /** Persisted message ID or temporary key used to retain this row in Compose. */
        override val stableKey = message.id ?: "temporary-message-$chronologicalIndex"
    }

    /**
     * A persisted conversation message represented as a timeline entry.
     */
    data class Persisted(
        /** Persisted conversation message rendered by this entry. */
        val message: Message,
        /** Position of the message in chronological conversation order. */
        val chronologicalIndex: Int,
    ) : ConversationTimelineItem {
        /** Persisted message ID or temporary key used to retain this row in Compose. */
        override val stableKey = message.id ?: "temporary-message-$chronologicalIndex"
    }

    /**
     * A grouped persisted assistant message and its attached tool calls.
     */
    data class PersistedGroup(
        /** Assistant message and its attached tool-call rows. */
        val group: ConversationMessageGroup,
    ) : ConversationTimelineItem {
        /** Stable group key used to retain the grouped rows in Compose. */
        override val stableKey = group.stableKey
    }

    /**
     * A todo snapshot and response state displayed in the conversation timeline.
     */
    data class TodoCard(
        /** Active or deleted todo displayed in the conversation timeline. */
        val todo: TodoItem,
        /** Current assistant response state associated with the todo. */
        val responseState: TodoResponseState,
        /** Whether this card represents an archived todo. */
        val deleted: Boolean,
    ) : ConversationTimelineItem {
        /** Todo ID used to retain this card in Compose. */
        override val stableKey = "todo:${todo.id}"
    }

    data object OlderHistoryLoading : ConversationTimelineItem {
        override val stableKey = "loading-older"
    }

    data object Empty : ConversationTimelineItem {
        override val stableKey = "conversation-empty"
    }
}

internal fun buildConversationTimeline(
    history: List<Message>,
    pendingUserMessage: String?,
    streamingContent: String,
    requestActive: Boolean,
    showOlderHistoryLoading: Boolean,
    includeInlineComposer: Boolean,
    todos: List<TodoItem> = emptyList(),
    deletedTodoSnapshots: Map<String, TodoItem> = emptyMap(),
    todoResponses: Map<String, TodoResponseState> = emptyMap(),
    streamingEntryId: String? = null,
    pendingUserEntryId: String? = null,
    streamingMessages: List<Message> = emptyList(),
): List<ConversationTimelineItem> =
    buildList {
        if (includeInlineComposer) add(ConversationTimelineItem.InlineComposer)
        val uniqueHistory = history.distinctPersistedMessages()
        val persistedIds = uniqueHistory.mapNotNull { message -> message.id }.toSet()
        val activeStreamingMessages =
            streamingMessages.ifEmpty {
                if (streamingContent.isNotEmpty() && streamingEntryId != null) {
                    listOf(Message("assistant", streamingContent, id = streamingEntryId))
                } else {
                    emptyList()
                }
            }
        activeStreamingMessages.forEachIndexed { index, message ->
            if (message.id != null && message.id !in persistedIds) {
                add(ConversationTimelineItem.MessageEntry(message, -2 - index, true))
            }
        }
        if (pendingUserMessage != null && pendingUserEntryId != null && pendingUserEntryId !in persistedIds) {
            add(ConversationTimelineItem.MessageEntry(Message("user", pendingUserMessage, id = pendingUserEntryId), -1))
        }
        val toolMessagesByParent =
            uniqueHistory
                .filter {
                    it.role == "tool" && it.parentAssistantTurnId != null
                }.groupBy { it.parentAssistantTurnId }
        val structuredTurnIds = uniqueHistory.filter { it.role == "assistant" && it.assistantToolTurn }.mapNotNull { it.id }.toSet()
        val attachedToolIds =
            toolMessagesByParent
                .filterKeys { it in structuredTurnIds }
                .values
                .flatten()
                .mapNotNull { it.id }
                .toSet()
        val persisted: List<ConversationTimelineItem> =
            uniqueHistory.indices.reversed().mapNotNull { index ->
                val message = uniqueHistory[index]
                val parentId = message.id
                when {
                    message.role == "assistant" &&
                        message.content.isBlank() &&
                        message.images.isNullOrEmpty() &&
                        (!message.assistantToolTurn || toolMessagesByParent[parentId].isNullOrEmpty()) -> null
                    message.id != null && message.id in attachedToolIds -> null
                    message.role == "assistant" && message.assistantToolTurn && parentId != null -> {
                        val parent = ConversationTimelineItem.Persisted(message, index)
                        val tools =
                            toolMessagesByParent[parentId]
                                .orEmpty()
                                .sortedWith(compareBy({ it.turnOrder ?: Int.MAX_VALUE }, { it.timelineSequence ?: Long.MAX_VALUE }))
                                .map { tool ->
                                    ConversationTimelineItem.Persisted(
                                        tool,
                                        uniqueHistory.indexOfFirst { it.id == tool.id }.coerceAtLeast(0),
                                    )
                                }
                        ConversationTimelineItem.PersistedGroup(ConversationMessageGroup(listOf(parent) + tools))
                    }
                    else -> ConversationTimelineItem.Persisted(message, index)
                }
            }
        val cards =
            (todos.map { todo -> todo to false } + deletedTodoSnapshots.values.map { todo -> todo to true })
                .distinctBy { (todo, _) -> todo.id }
                .map { (todo, deleted) ->
                    ConversationTimelineItem.TodoCard(
                        todo = todo,
                        responseState = todoResponses[todo.id] ?: TodoResponseState(),
                        deleted = deleted,
                    )
                }
        val messageEntries: List<TimelineEntry<ConversationTimelineItem>> =
            persisted.mapIndexed { index, item ->
                val message =
                    when (item) {
                        is ConversationTimelineItem.Persisted -> item.message
                        is ConversationTimelineItem.PersistedGroup ->
                            item.group.messages
                                .first()
                                .message
                        else -> error("Unexpected timeline item in persisted history")
                    }
                TimelineEntry<ConversationTimelineItem>(
                    sequence = message.timelineSequence ?: 0,
                    timestamp = message.createdAtEpochMillis ?: Long.MIN_VALUE + (persisted.size - index),
                    typeRank = 0,
                    fallbackOrder = index,
                    item = item,
                )
            }
        val todoEntries: List<TimelineEntry<ConversationTimelineItem>> =
            cards.mapIndexed { index, item ->
                TimelineEntry<ConversationTimelineItem>(
                    sequence = item.todo.timelineSequence,
                    timestamp =
                        item.todo.updatedAt?.toEpochMilli()
                            ?: item.todo.createdAt?.toEpochMilli()
                            ?: Long.MIN_VALUE / 2 + index,
                    typeRank = 1,
                    fallbackOrder = index,
                    item = item,
                )
            }
        val entries = messageEntries + todoEntries
        val merged =
            entries
                .sortedWith(
                    compareByDescending<TimelineEntry<ConversationTimelineItem>> { it.sequence }
                        .thenByDescending { it.timestamp }
                        .thenByDescending { it.typeRank }
                        .thenBy { it.fallbackOrder },
                ).map { it.item }
        var userRun = mutableListOf<ConversationTimelineItem.Persisted>()

        /** Emits the current adjacent user-message run as one presentation group. */
        fun flushUserRun() {
            when (userRun.size) {
                0 -> Unit
                1 -> add(ConversationTimelineItem.MessageEntry(userRun.single().message, userRun.single().chronologicalIndex))
                else -> add(ConversationTimelineItem.PersistedGroup(ConversationMessageGroup(userRun.toList())))
            }
            userRun = mutableListOf()
        }
        merged.forEach { item ->
            if (item is ConversationTimelineItem.Persisted && item.message.role == "user") {
                userRun += item
            } else {
                flushUserRun()
                when (item) {
                    is ConversationTimelineItem.Persisted ->
                        when {
                            item.message.role == "assistant" && !item.message.assistantToolTurn ->
                                add(ConversationTimelineItem.MessageEntry(item.message, item.chronologicalIndex))
                            item.message.role == "assistant" ->
                                add(ConversationTimelineItem.PersistedGroup(ConversationMessageGroup(listOf(item))))
                            else -> add(item)
                        }
                    else -> add(item)
                }
            }
        }
        flushUserRun()
        if (showOlderHistoryLoading) {
            add(ConversationTimelineItem.OlderHistoryLoading)
        } else if (none { it != ConversationTimelineItem.InlineComposer } &&
            pendingUserMessage == null &&
            streamingContent.isEmpty() &&
            !requestActive
        ) {
            add(ConversationTimelineItem.Empty)
        }
    }

/**
 * A timeline item paired with its ordering sequence and stable key.
 */
private data class TimelineEntry<T>(
    /** Monotonic timeline sequence used for primary ordering. */
    val sequence: Long,
    /** Event timestamp used to order entries without a sequence. */
    val timestamp: Long,
    /** Entry-kind precedence used when sequence and timestamp are equal. */
    val typeRank: Int,
    /** Stable source-order fallback for otherwise equal entries. */
    val fallbackOrder: Int,
    /** Timeline item associated with the ordering metadata. */
    val item: T,
)
