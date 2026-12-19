/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.workspace.rail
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
import de.heckenmann.danny.ui.workspace.interaction.*
import de.heckenmann.danny.ui.workspace.panels.*
import de.heckenmann.danny.ui.workspace.rail.*

/**
 * Stable panel order used by keyboard shortcuts and the left rail.
 */
internal val workspacePanelShortcutIds: List<String> =
    listOf("chat", "todos", "files", "agents", "settings", "canvas", "skills", "directories")

/**
 * Command metadata shown by the internal command palette.
 */
data class ComposeCommand(
    /** Stable command identifier used for lookup and filtering. */
    val id: String,
    /** User-facing command title. */
    val title: String,
    /** Short explanation shown in the command palette. */
    val description: String,
    /** Action invoked when the command is selected. */
    val action: () -> Unit,
)

/**
 * Resolves a 1-based shortcut digit to the matching workspace panel ID.
 *
 * @param digit 1-based shortcut digit from `Cmd/Ctrl+1..7`
 * @return Workspace panel ID or `null` when the digit is not mapped
 */
internal fun panelIdForShortcutDigit(digit: Int): String? = workspacePanelShortcutIds.getOrNull(digit - 1)

/**
 * Filters command palette entries by title, description, or stable ID.
 *
 * @param commands Available commands
 * @param query User-entered search query
 * @return Matching commands, preserving original ordering
 */
internal fun filterCommands(
    commands: List<ComposeCommand>,
    query: String,
): List<ComposeCommand> {
    val normalized = query.trim().lowercase()
    if (normalized.isBlank()) return commands
    return commands.filter { command ->
        command.id.contains(normalized, ignoreCase = true) ||
            command.title.contains(normalized, ignoreCase = true) ||
            command.description.contains(normalized, ignoreCase = true)
    }
}
