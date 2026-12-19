/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.agent.provider

/** The provider-qualified active model and its safe display labels. */
data class ActiveModelDisplay(
    /** Stable identifier of the provider that owns the selected model. */
    val providerId: String,
    /** Provider-specific identifier of the selected model. */
    val modelId: String,
    /** User-facing provider label, with the identifier as a fallback. */
    val providerName: String,
    /** User-facing model label, with the identifier as a fallback. */
    val modelName: String,
) {
    /** Provider and model identifiers combined for stable internal comparisons. */
    internal val key: Pair<String, String> get() = providerId to modelId
}
