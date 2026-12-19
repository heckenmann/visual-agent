/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.conversation
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.heckenmann.danny.ui.agents.*
import de.heckenmann.danny.ui.application.*
import de.heckenmann.danny.ui.canvas.*
import de.heckenmann.danny.ui.components.*
import de.heckenmann.danny.ui.conversation.*
import de.heckenmann.danny.ui.conversation.input.*
import de.heckenmann.danny.ui.files.*
import de.heckenmann.danny.ui.modal.*
import de.heckenmann.danny.ui.settings.*
import de.heckenmann.danny.ui.status.*
import de.heckenmann.danny.ui.todo.*
import de.heckenmann.danny.ui.workspace.*
import de.heckenmann.danny.protocol.ConversationMessage as Message

@Composable
internal fun MessageRow(
    message: Message,
    isStreamingPlaceholder: Boolean,
    isStreaming: Boolean,
    canRetry: Boolean,
    canEdit: Boolean,
    canDelete: Boolean,
    isDeleting: Boolean,
    onCopied: () -> Unit = {},
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isUser = message.role == "user"
    val accent = ConversationMessageColors.accent(message.role, MaterialTheme.colorScheme)
    val background =
        ConversationMessageColors
            .background(message.role, MaterialTheme.colorScheme)
            .let { if (isUser) it.copy(alpha = 0.3f) else it }
    AnimatedVisibility(
        visibleState = rememberConversationMessageVisibility(isVisible = !isDeleting),
        enter = conversationMessageEnterTransition(),
        exit = conversationMessageDeleteTransition(),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().background(background, shape = MaterialTheme.shapes.medium).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(8.dp).background(accent, CircleShape))
                Text(
                    text = if (isUser) "You" else "Assistant",
                    color = accent,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                conversationMessageActionMenu(
                    message = message,
                    canEdit = canEdit,
                    canDelete = canDelete,
                    canRetry = canRetry,
                    onEdit = onEdit,
                    onDelete = onDelete,
                    onRetry = onRetry,
                    onCopied = onCopied,
                )
            }
            ConversationMessageContent(message, isStreamingPlaceholder, isStreaming)
        }
    }
}

@Composable
internal fun ConversationMessageContent(
    message: Message,
    isStreamingPlaceholder: Boolean,
    isStreaming: Boolean,
    modifier: Modifier = Modifier,
) {
    val parsed = parseThinkingMarkup(message.content)
    val thinking =
        if (isStreaming) {
            listOfNotNull(message.reasoning, parsed.thinking.takeIf(String::isNotBlank)).joinToString("\n\n").trim()
        } else {
            ""
        }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (thinking.isNotBlank()) {
            ThinkingRow(content = thinking, isStreaming = isStreaming)
        }
        if (isStreamingPlaceholder) {
            Text(
                text = "Thinking…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (isStreaming) {
            SelectionContainer {
                ComposeStreamingMarkdown(
                    markdown = parsed.answer,
                    streamKey = message.id ?: "streaming-assistant-response",
                )
            }
        } else {
            SelectionContainer { ComposeMarkdown(parsed.answer) }
        }
        ConversationImageAttachments(message.images.orEmpty())
        ResponseTelemetryFooter(message.telemetry)
    }
}

/**
 * Thinking text and visibility metadata extracted from an assistant response.
 */
internal data class ParsedThinkingMarkup(
    /** Text extracted from completed and currently open thinking blocks. */
    val thinking: String,
    /** User-facing answer text with thinking markup removed. */
    val answer: String,
)

internal fun parseThinkingMarkup(content: String): ParsedThinkingMarkup {
    val thinking = THINKING_BLOCK_PATTERN.findAll(content).map { it.groupValues[1] }.toMutableList()
    var answer = content.replace(THINKING_BLOCK_PATTERN, "")
    val openTag = OPEN_THINKING_TAG_PATTERN.find(answer)
    if (openTag != null) {
        thinking += answer.substring(openTag.range.last + 1)
        answer = answer.substring(0, openTag.range.first)
    }
    answer = answer.replace(CLOSE_THINKING_TAG_PATTERN, "")
    return ParsedThinkingMarkup(thinking.joinToString("\n\n").trim(), answer.trim())
}

private val THINKING_BLOCK_PATTERN = Regex("(?is)<think>(.*?)</think>")
private val OPEN_THINKING_TAG_PATTERN = Regex("(?i)<think>")
private val CLOSE_THINKING_TAG_PATTERN = Regex("(?i)</think>")

@Composable
internal fun SystemMessageRow(
    message: Message,
    modifier: Modifier = Modifier,
) {
    Text(
        text = message.content,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
    )
}

@Composable
internal fun EditMessageForm(
    content: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var edited by remember { mutableStateOf(content) }
    ModalDialogLayout(
        body = {
            OutlinedTextField(
                value = edited,
                onValueChange = { edited = it },
                label = { Text("Content") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        footer = {
            modalSecondaryButton(label = "Cancel", onClick = onDismiss)
            modalSaveButton(
                label = "Save message",
                enabled = edited.isNotBlank(),
                onClick = { onSave(edited) },
            )
        },
    )
}

internal const val MESSAGE_TRANSITION_DURATION_MS = 240
internal const val DELETE_ANIMATION_DURATION_MS = 220

/** Keeps a row's first appearance animated while preserving its deletion transition. */
@Composable
internal fun rememberConversationMessageVisibility(
    isVisible: Boolean,
    animateInitial: Boolean = true,
): MutableTransitionState<Boolean> =
    remember { MutableTransitionState(if (animateInitial) false else isVisible) }
        .also { visibility -> visibility.targetState = isVisible }

/** Fades in newly added content without a displacement proportional to its height. */
internal fun conversationMessageEnterTransition() =
    fadeIn(animationSpec = tween(MESSAGE_TRANSITION_DURATION_MS, easing = FastOutSlowInEasing))

/** Fades in a new card without animating its measured height or shifting neighboring messages. */
internal fun conversationMessageGroupEnterTransition() = conversationMessageEnterTransition()

/** Fades a deleted conversation row before its height collapses. */
internal fun conversationMessageDeleteTransition() =
    fadeOut(animationSpec = tween(DELETE_ANIMATION_DURATION_MS)) +
        shrinkVertically(animationSpec = tween(DELETE_ANIMATION_DURATION_MS))
