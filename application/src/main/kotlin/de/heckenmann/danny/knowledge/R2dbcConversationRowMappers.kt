/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.knowledge

import de.heckenmann.danny.agent.ConversationContextPolicy
import de.heckenmann.danny.agent.ProviderReplayState
import io.r2dbc.spi.Row
import kotlinx.serialization.json.Json
import java.time.Instant

/** Identity fields used to validate idempotent conversation inserts. */
internal data class ConversationIdentity(
    /** Session that owns the persisted message. */
    val sessionId: String,
    /** Persisted message role. */
    val role: String,
    /** Persisted message content. */
    val content: String,
    /** Optional presentation or tool metadata. */
    val metadata: String?,
    /** Model-context policy associated with the message. */
    val contextPolicy: ConversationContextPolicy,
    /** Parent assistant turn for a tool row, when present. */
    val parentAssistantTurnId: String?,
    /** Provider declaration order within the parent assistant turn. */
    val turnOrder: Int?,
    /** Whether the assistant row structurally owns tool-call rows. */
    val assistantToolTurn: Boolean,
    /** Request that produced the assistant turn, when present. */
    val conversationRequestId: String?,
    /** Native provider replay state persisted with the message, when available. */
    val providerReplay: ProviderReplayState?,
)

/** Maps the identity columns used by idempotent conversation inserts. */
internal fun Row.toConversationIdentity(): ConversationIdentity =
    ConversationIdentity(
        sessionId = R2dbcPersistenceSupport.requiredText(this, "session_id"),
        role = R2dbcPersistenceSupport.requiredText(this, "role"),
        content = R2dbcPersistenceSupport.requiredText(this, "content"),
        metadata = R2dbcPersistenceSupport.text(this, "metadata"),
        contextPolicy =
            runCatching { ConversationContextPolicy.valueOf(R2dbcPersistenceSupport.requiredText(this, "context_policy")) }
                .getOrDefault(ConversationContextPolicy.SUMMARY_SOURCE),
        parentAssistantTurnId = R2dbcPersistenceSupport.text(this, "parent_assistant_turn_id"),
        turnOrder = R2dbcPersistenceSupport.integer(this, "turn_order"),
        assistantToolTurn = R2dbcPersistenceSupport.requiredText(this, "assistant_tool_turn").toBoolean(),
        conversationRequestId = R2dbcPersistenceSupport.text(this, "conversation_request_id"),
        providerReplay = R2dbcPersistenceSupport.text(this, "provider_replay_json")?.let { Json.decodeFromString<ProviderReplayState>(it) },
    )

/** Maps a conversation row into the persistence domain record. */
internal fun Row.toConversationRecord(): ConversationRecord =
    ConversationRecord(
        id = R2dbcPersistenceSupport.requiredText(this, "id"),
        role = R2dbcPersistenceSupport.requiredText(this, "role"),
        content = R2dbcPersistenceSupport.requiredText(this, "content"),
        metadata = R2dbcPersistenceSupport.text(this, "metadata"),
        createdAt = R2dbcPersistenceSupport.instant(this, "created_at") ?: Instant.EPOCH,
        timelineSequence = R2dbcPersistenceSupport.long(this, "timeline_sequence") ?: 0L,
        contextPolicy =
            runCatching { ConversationContextPolicy.valueOf(R2dbcPersistenceSupport.requiredText(this, "context_policy")) }
                .getOrDefault(ConversationContextPolicy.SUMMARY_SOURCE),
        parentAssistantTurnId = R2dbcPersistenceSupport.text(this, "parent_assistant_turn_id"),
        turnOrder = R2dbcPersistenceSupport.integer(this, "turn_order"),
        assistantToolTurn = R2dbcPersistenceSupport.requiredText(this, "assistant_tool_turn").toBoolean(),
        conversationRequestId = R2dbcPersistenceSupport.text(this, "conversation_request_id"),
        providerReplay = R2dbcPersistenceSupport.text(this, "provider_replay_json")?.let { Json.decodeFromString<ProviderReplayState>(it) },
    )
