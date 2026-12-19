/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.modal

import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.FocusRequester
import de.heckenmann.danny.protocol.UserFacingError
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

/**
 * Describes an internal modal rendered inside the main Compose window.
 */
sealed interface ComposeModal

/**
 * Describes an internal confirmation modal rendered inside the main Compose window.
 *
 * @property title Heading displayed in the confirmation dialog.
 * @property message Explanation shown before the user confirms or dismisses.
 * @property confirmDescription Accessibility description for the confirm action.
 * @property dismissDescription Accessibility description for the dismiss action.
 * @property onConfirm Action invoked after the user confirms.
 */
data class ComposeConfirmationModal(
    val title: String,
    val message: String,
    val confirmDescription: String,
    val dismissDescription: String = "Cancel",
    val onConfirm: () -> Unit,
) : ComposeModal

/**
 * Describes a read-only information modal rendered inside the main Compose window.
 *
 * @property title Heading displayed in the information dialog.
 * @property message Read-only information shown in the dialog body.
 * @property dismissDescription Accessibility description for the dismiss action.
 */
data class ComposeInfoModal(
    val title: String,
    val message: String,
    val dismissDescription: String = "Close",
) : ComposeModal

/**
 * Describes a modal that renders custom Compose content inside the main window.
 *
 * @property title Heading displayed above the custom content.
 * @property onDismiss Action invoked when dismissal is requested.
 * @property canDismiss Whether the current modal state permits dismissal.
 * @property initialFocus Optional focus target requested when the modal opens.
 * @property content Compose content rendered inside the modal with its dismiss callback.
 */
data class ComposeContentModal(
    val title: String,
    val onDismiss: () -> Unit = {},
    val canDismiss: () -> Boolean = { true },
    val initialFocus: FocusRequester? = null,
    val content: @Composable (dismiss: () -> Unit) -> Unit,
) : ComposeModal

/**
 * Describes a reusable global settings modal for one workspace panel.
 *
 * The modal host owns its scrim, focus boundary, and dismissal behavior. Panel implementations
 * provide only their draft-based settings content, which keeps all panel settings overlays
 * consistent.
 *
 * @property title Heading displayed above the panel settings.
 * @property content Panel settings content rendered by the modal host.
 */
data class ComposeSettingsModal(
    val title: String,
    val content: @Composable () -> Unit,
) : ComposeModal

/**
 * Describes an error modal that presents a structured [UserFacingError] with optional recovery
 * actions.
 *
 * @property userError Structured error description to display.
 * @property onDismiss Action invoked when the user closes the modal.
 * @property onRetry Action invoked when the user retries the failed operation; only shown when
 *   [UserFacingError.retryable] is true
 * @property onCopyDetails Action invoked to copy error details, when available.
 * @property dismissDescription Accessibility label for the dismiss button.
 */
internal data class ComposeErrorModal(
    val userError: UserFacingError,
    val onDismiss: () -> Unit,
    val onRetry: (() -> Unit)? = null,
    val onCopyDetails: (() -> Unit)? = null,
    val dismissDescription: String = "Close",
) : ComposeModal

/**
 * Request API passed to panels that need internal modal interactions.
 */
fun interface ComposeModalRequester {
    /**
     * Shows a modal and prevents interacting with workspace windows until it is resolved.
     *
     * @param modal Modal to render
     */
    fun request(modal: ComposeModal)
}

/**
 * Shows a confirmation modal and prevents interacting with workspace windows until it is resolved.
 *
 * @param modal Confirmation modal to render
 */
fun ComposeModalRequester.requestConfirmation(modal: ComposeConfirmationModal) = request(modal)

/**
 * Shows a read-only information modal and prevents interacting with workspace windows until it is closed.
 *
 * @param modal Information modal to render
 */
fun ComposeModalRequester.requestInfo(modal: ComposeInfoModal) = request(modal)

/** Opens a global settings modal owned by the shared modal host. */
fun ComposeModalRequester.requestSettings(modal: ComposeSettingsModal) = request(modal)

/**
 * Shows an error modal and prevents interacting with workspace windows until it is dismissed.
 *
 * @param modal Error modal to render
 */
internal fun ComposeModalRequester.requestError(modal: ComposeErrorModal) = request(modal)
