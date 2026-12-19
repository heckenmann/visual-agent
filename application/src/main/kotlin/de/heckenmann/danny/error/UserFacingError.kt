/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.error

/**
 * User-facing error description for UI display.
 *
 * @property category Broad error category used by the UI to choose styling and actions.
 * @property summary Short title describing what went wrong, such as "Model not available".
 * @property detail Actionable guidance describing what the user can do next.
 * @property retryable Whether the operation can reasonably be retried.
 */
internal data class UserFacingError(
    val category: ErrorCategory,
    val summary: String,
    val detail: String,
    val retryable: Boolean = false,
)
