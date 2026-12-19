/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import de.heckenmann.danny.protocol.MainAgentMemorySnapshot
import de.heckenmann.danny.protocol.ModelStatus
import de.heckenmann.danny.protocol.ProviderModel
import de.heckenmann.danny.protocol.ProviderProfile
import de.heckenmann.danny.protocol.SettingsSnapshot
import de.heckenmann.danny.protocol.capabilityKey
import de.heckenmann.danny.ui.components.PanelInfoBox
import de.heckenmann.danny.ui.components.PanelSection

/** Renders a revision-aware draft for the main agent's durable reference document. */
@Composable
internal fun mainAgentMemorySection(
    content: String,
    snapshot: MainAgentMemorySnapshot,
    limit: Int,
    onContentChange: (String) -> Unit,
) {
    val size = content.codePointCount(0, content.length)
    PanelSection(title = "Main-agent memory") {
        OutlinedTextField(
            value = content,
            onValueChange = onContentChange,
            label = { Text("Durable model reference") },
            supportingText = { Text("Revision ${snapshot.revision} · $size / $limit characters") },
            isError = size > limit,
            minLines = 5,
            modifier = Modifier.fillMaxWidth(),
        )
        PanelInfoBox("Danny receives this durable reference on every request. Do not store secrets or credentials here.")
    }
}

/** Creates the empty memory snapshot shown while the overlay is loading. */
internal fun initialMainAgentMemorySnapshot(): MainAgentMemorySnapshot =
    MainAgentMemorySnapshot(content = "", contentLength = 0, limit = 12_000, revision = 0)

/** Holds the complete local provider edit until the settings overlay is saved or reset. */
internal data class ProviderSettingsDraft(
    /** Provider profiles currently staged in the settings editor. */
    val providers: List<ProviderProfile> = emptyList(),
    /** Identifier of the staged provider selection. */
    val providerId: String = "",
    /** Identifier of the staged model selection for that provider. */
    val modelId: String = "",
    /** Model identifiers marked as favorites in the staged settings. */
    val favoriteModels: Set<String> = emptySet(),
    /** Other conversation settings retained alongside provider edits. */
    val conversationSettings: SettingsSnapshot = SettingsSnapshot(),
)

/** Creates a staged provider draft from persisted settings and the provider catalog. */
internal fun providerSettingsDraft(
    settings: SettingsSnapshot,
    providers: List<ProviderProfile>,
): ProviderSettingsDraft =
    ProviderSettingsDraft(
        providers = providers,
        providerId = settings.providerId,
        modelId = settings.modelId,
        favoriteModels = settings.favoriteModels.toSet(),
        conversationSettings = settings,
    )

/** Replaces one staged profile and retains a valid enabled provider/model selection. */
internal fun ProviderSettingsDraft.upsert(profile: ProviderProfile): ProviderSettingsDraft =
    copy(providers = providers.filterNot { it.id == profile.id } + profile).normalizeSelection()

/** Removes a staged provider and retains a valid enabled provider/model selection. */
internal fun ProviderSettingsDraft.remove(providerId: String): ProviderSettingsDraft =
    copy(providers = providers.filterNot { it.id == providerId }).normalizeSelection()

/** Keeps the draft selection aligned with an enabled provider and one of its selectable models. */
internal fun ProviderSettingsDraft.normalizeSelection(): ProviderSettingsDraft {
    val nextProvider =
        providerId.takeIf { id -> providers.any { it.id == id && it.enabled } }
            ?: providers.firstOrNull(ProviderProfile::enabled)?.id.orEmpty()
    val selectableModels = providers.firstOrNull { it.id == nextProvider }?.selectableModels().orEmpty()
    val nextModel = modelId.takeIf { id -> selectableModels.any { it.id == id } } ?: selectableModels.firstOrNull()?.id.orEmpty()
    return copy(providerId = nextProvider, modelId = nextModel)
}

/** Replaces the discovered models for one staged provider and preserves a valid selection. */
internal fun ProviderSettingsDraft.withModels(
    providerId: String,
    models: List<ProviderModel>,
    preferredModelId: String? = null,
): ProviderSettingsDraft {
    val updated =
        providers.map { profile ->
            if (profile.id != providerId) {
                profile
            } else {
                profile.copy(
                    models =
                        models.map { discovered ->
                            val current = profile.models.firstOrNull { it.id == discovered.id }
                            if (current == null) {
                                discovered
                            } else {
                                discovered.copy(
                                    capabilityOverrides = current.capabilityOverrides,
                                    capabilities =
                                        if (discovered.capabilitiesOverridden &&
                                            !current.capabilitiesOverridden
                                        ) {
                                            current.capabilities
                                        } else {
                                            discovered.capabilities
                                        },
                                    capabilitiesComplete =
                                        if (discovered.capabilitiesOverridden &&
                                            !current.capabilitiesOverridden
                                        ) {
                                            current.capabilitiesComplete
                                        } else {
                                            discovered.capabilitiesComplete
                                        },
                                    capabilitiesOverridden = current.capabilitiesOverridden,
                                )
                            }
                        },
                )
            }
        }
    if (this.providerId != providerId) return copy(providers = updated)
    val selectable = updated.firstOrNull { it.id == providerId }?.selectableModels().orEmpty()
    val selectedModel =
        listOfNotNull(preferredModelId, modelId)
            .firstOrNull { id -> selectable.any { it.id == id } }
            ?: selectable.firstOrNull()?.id.orEmpty()
    return copy(providers = updated, modelId = selectedModel)
}

/** Stages user-edited capability metadata for the selected provider model. */
internal fun ProviderSettingsDraft.withModelCapabilities(
    providerId: String,
    modelId: String,
    capability: String,
    supported: Boolean?,
): ProviderSettingsDraft =
    copy(
        providers =
            providers.map { provider ->
                if (provider.id == providerId) {
                    provider.copy(
                        models =
                            provider.models.map { model ->
                                if (model.id == modelId) {
                                    model.copy(
                                        capabilityOverrides =
                                            model.capabilityOverrides.toMutableMap().apply {
                                                val key = capabilityKey(capability)
                                                if (supported == null) remove(key) else put(key, supported)
                                            },
                                    )
                                } else {
                                    model
                                }
                            },
                    )
                } else {
                    provider
                }
            },
    )

/** Applies a discovered model context limit, optionally adopting it as the new user setting. */
internal fun ProviderSettingsDraft.withModelContextLimit(
    limit: Int,
    adoptLimit: Boolean,
): ProviderSettingsDraft {
    if (limit <= 0) return this
    val contextLength =
        if (adoptLimit) {
            limit
        } else {
            conversationSettings.contextLength.coerceAtMost(limit)
        }
    return copy(conversationSettings = conversationSettings.copy(contextLength = contextLength))
}

/** Returns models that are enabled by the profile's allow and block lists. */
internal fun ProviderProfile.selectableModels(): List<ProviderModel> =
    models.filter { model ->
        model.id !in modelBlacklist &&
            (modelWhitelist.isEmpty() || model.id in modelWhitelist) &&
            model.status != ModelStatus.DEPRECATED &&
            model.status != ModelStatus.DISABLED
    }
