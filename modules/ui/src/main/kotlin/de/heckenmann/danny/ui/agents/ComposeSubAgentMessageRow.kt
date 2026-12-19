/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.agents

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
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
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import de.heckenmann.danny.protocol.ConversationMessage as Message

/**
 * Secondary conversation row for a sub-agent result.
 *
 * Renders as a compact summary with a vertical accent bar. The full result
 * content is collapsed by default. While the sub-agent is still running an
 * animated "is working…" chip is shown in addition to the summary.
 *
 * @param message Conversation message carrying sub-agent metadata
 * @param isDeleting Whether the row is currently animating out
 * @param isRunning Whether the sub-agent is currently executing a job
 * @param onDelete Callback invoked when delete is requested
 * @param modifier Modifier applied to the row
 */
@Composable
internal fun SubAgentMessageRow(
    message: Message,
    isDeleting: Boolean,
    isRunning: Boolean,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val metadata = remember(message.metadata) { parseSubAgentMetadata(message.metadata) }
    var expanded by remember { mutableStateOf(false) }
    val workType = if (metadata.todoId.isNullOrBlank()) "job" else "todo"
    val completion = if (metadata.success) "completed" else "failed"
    val summary = "Expert \"${metadata.agentName ?: "Expert"}\" $completion a $workType"
    val accentColor =
        if (metadata.success) {
            MaterialTheme.colorScheme.tertiary
        } else {
            MaterialTheme.colorScheme.error
        }
    AnimatedVisibility(
        visibleState = rememberConversationMessageVisibility(isVisible = !isDeleting),
        enter = conversationMessageEnterTransition(),
        exit = conversationMessageDeleteTransition(),
        modifier = modifier.fillMaxWidth().animateContentSize(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest, shape = MaterialTheme.shapes.small)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .width(2.dp)
                        .background(accentColor)
                        .padding(vertical = 2.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (message.id != null) {
                        ActionIconButton(
                            icon = Icons.Filled.Delete,
                            description = "Delete Expert message",
                            modifier = Modifier.size(22.dp),
                            onClick = onDelete,
                        )
                    }
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "Collapse Expert details" else "Expand Expert details",
                        modifier = Modifier.size(18.dp).alpha(0.7f),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isRunning) {
                    SubAgentRunningChip(agentName = metadata.agentName ?: "Expert")
                }
                AnimatedVisibility(
                    visible = expanded,
                    enter = fadeIn(animationSpec = tween(180)),
                    exit = fadeOut(animationSpec = tween(180)),
                ) {
                    SelectionContainer {
                        ComposeMarkdown(message.content)
                    }
                }
            }
        }
    }
}

/**
 * Structured sub-agent identity and status extracted from message text.
 */
internal data class ParsedSubAgentMetadata(
    /** Identifier of the sub-agent job represented by the message. */
    val jobId: String,
    /** Whether the job completed successfully. */
    val success: Boolean,
    /** Identifier of the worker agent, when present in the metadata. */
    val agentId: String?,
    /** Display name of the worker agent, when present in the metadata. */
    val agentName: String?,
    /** Identifier of the todo associated with the job, when present. */
    val todoId: String?,
    /** Whether the metadata explicitly contains a completion status. */
    val hasCompletionStatus: Boolean,
)

internal fun parseSubAgentMetadata(metadata: String?): ParsedSubAgentMetadata {
    val json =
        metadata
            ?.let {
                runCatching {
                    kotlinx.serialization.json.Json
                        .parseToJsonElement(it)
                        .jsonObject
                }.getOrNull()
            }
    return ParsedSubAgentMetadata(
        jobId = json?.get("jobId")?.jsonPrimitive?.content ?: "",
        success = json?.get("success")?.jsonPrimitive?.booleanOrNull ?: false,
        agentId = json?.get("agentId")?.jsonPrimitive?.content,
        agentName = json?.get("agentName")?.jsonPrimitive?.content,
        todoId = json?.get("todoId")?.jsonPrimitive?.content,
        hasCompletionStatus = json?.get("success") != null,
    )
}

@Composable
internal fun DetailBlock(
    label: String,
    content: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = content,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
