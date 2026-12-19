/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.settings

import de.heckenmann.danny.protocol.ProviderModel
import de.heckenmann.danny.protocol.ProviderPort
import de.heckenmann.danny.protocol.ProviderProfile
import de.heckenmann.danny.ui.components.PanelSelectOption
import de.heckenmann.danny.ui.modal.ComposeContentModal
import de.heckenmann.danny.ui.modal.ComposeModalRequester

/** Snapshot of provider data needed by the settings presentation. */
internal data class ProviderSettingsState(
    /** Provider profiles returned by the settings protocol. */
    val providers: List<ProviderProfile>,
    /** Active provider identifier selected for the conversation. */
    val providerId: String,
    /** Active model identifier selected for that provider. */
    val modelId: String,
    /** Models selectable from the active provider profile. */
    val models: List<ProviderModel>,
)

/** Loads provider profiles and a valid active model through the protocol port. */
internal fun readProviderSettings(
    providerPort: ProviderPort,
    preferredProviderId: String,
): ProviderSettingsState {
    val providers = providerPort.listProviders()
    val enabled = providers.filter(ProviderProfile::enabled)
    val providerId = preferredProviderId.takeIf { id -> enabled.any { it.id == id } } ?: enabled.firstOrNull()?.id.orEmpty()
    val models = providerPort.selectableModels(providerId)
    val modelId = providerPort.activeModelId().takeIf { it in models.map(ProviderModel::id) } ?: models.firstOrNull()?.id.orEmpty()
    return ProviderSettingsState(providers, providerId, modelId, models)
}

/** Returns the supported queue delivery modes. */
internal fun queueFlushOptions(): List<PanelSelectOption> =
    listOf(PanelSelectOption("ONE_BY_ONE", "One by one"), PanelSelectOption("ALL_AT_ONCE", "All at once"))

/** Opens the protocol-only provider profile editor in the shared modal host. */
internal fun ComposeModalRequester.requestProviderProfileDialog(
    profile: ProviderProfile?,
    canDisable: Boolean,
    onSave: (ProviderProfile) -> Unit,
) {
    request(
        ComposeContentModal(title = if (profile == null) "New provider" else "Edit provider") { dismiss ->
            ProviderProfileEditor(
                initial = profile?.toFormState() ?: newProviderFormState(),
                existing = profile,
                canDisable = canDisable,
                onCancel = dismiss,
                onSave = { saved ->
                    onSave(saved)
                    dismiss()
                },
            )
        },
    )
}
