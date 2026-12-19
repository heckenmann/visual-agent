/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import de.heckenmann.danny.protocol.DirectProviderAuthMode
import de.heckenmann.danny.protocol.ProviderAdapter
import de.heckenmann.danny.protocol.ProviderModel
import de.heckenmann.danny.protocol.ProviderProfile
import de.heckenmann.danny.ui.components.PanelCheckbox
import de.heckenmann.danny.ui.components.PanelDropdownField
import de.heckenmann.danny.ui.components.PanelSelectOption
import de.heckenmann.danny.ui.modal.ModalDialogLayout
import de.heckenmann.danny.ui.modal.modalPrimaryButton
import de.heckenmann.danny.ui.modal.modalSaveButton
import de.heckenmann.danny.ui.modal.modalSecondaryButton
import java.util.UUID

/** Mutable form state for creating or editing a provider profile. */
internal data class ProviderProfileFormState(
    /** Stable provider profile identifier, or an empty value before assignment. */
    val id: String = "",
    /** User-facing provider profile name. */
    val name: String = "",
    /** API adapter used to connect to the provider. */
    val adapter: ProviderAdapter = ProviderAdapter.OPENAI_COMPATIBLE,
    /** Provider endpoint URL entered in the form. */
    val baseUrl: String = "",
    /** Credential entered in the form, held only in this local draft. */
    val apiKey: String = "",
    /** Whether the profile is available for model selection. */
    val enabled: Boolean = true,
    /** Default model identifier for this provider profile. */
    val defaultModel: String = "",
    /** Newline-separated provider options entered in the form. */
    val optionsText: String = "",
    /** Authentication mode selected for direct Codex provider access. */
    val directAuthMode: DirectProviderAuthMode = DirectProviderAuthMode.API_KEY,
)

/** Edits one provider profile without exposing application or Spring types to the UI module. */
@Composable
internal fun ProviderProfileEditor(
    initial: ProviderProfileFormState,
    existing: ProviderProfile?,
    canDisable: Boolean,
    onCancel: () -> Unit,
    onSave: (ProviderProfile) -> Unit,
    formState: MutableState<ProviderProfileFormState> = remember { mutableStateOf(initial) },
) {
    var state by formState
    val apiKeyState = remember { TextFieldState(state.apiKey) }
    var apiKeyVisible by remember { mutableStateOf(false) }
    val validation = state.validationError()
    ModalDialogLayout(
        body = {
            OutlinedTextField(
                value = state.name,
                onValueChange = { state = state.copy(name = it) },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            PanelDropdownField(
                label = "Adapter",
                selectedValue = state.adapter.name,
                options = ProviderAdapter.entries.map { PanelSelectOption(it.name, it.name.replace('_', ' ')) },
                onSelected = { selected ->
                    val adapter = ProviderAdapter.valueOf(selected)
                    if (adapter == ProviderAdapter.CODEX_CLI) {
                        apiKeyState.edit { replace(0, length, "") }
                        apiKeyVisible = false
                    }
                    state =
                        state.copy(
                            adapter = adapter,
                            baseUrl =
                                if (adapter == ProviderAdapter.CODEX_DIRECT) {
                                    "https://api.openai.com"
                                } else if (adapter ==
                                    ProviderAdapter.CODEX_CLI
                                ) {
                                    ""
                                } else {
                                    state.baseUrl
                                },
                        )
                },
            )
            if (state.adapter == ProviderAdapter.CODEX_DIRECT) {
                DirectProviderAuthenticationFields(state.directAuthMode) { mode ->
                    state = state.copy(directAuthMode = mode)
                }
            }
            if (state.adapter != ProviderAdapter.CODEX_CLI) {
                OutlinedTextField(
                    value = state.baseUrl,
                    onValueChange = { state = state.copy(baseUrl = it) },
                    label = { Text("Base URL") },
                    singleLine = true,
                    readOnly = state.adapter == ProviderAdapter.CODEX_DIRECT,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.adapter != ProviderAdapter.CODEX_DIRECT || state.directAuthMode == DirectProviderAuthMode.API_KEY) {
                    OutlinedSecureTextField(
                        state = apiKeyState,
                        label = { Text("API key") },
                        textObfuscationMode = if (apiKeyVisible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                        trailingIcon = {
                            TextButton(
                                onClick = { apiKeyVisible = !apiKeyVisible },
                            ) {
                                Icon(
                                    imageVector = if (apiKeyVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = null,
                                )
                                Text(if (apiKeyVisible) "Hide" else "Show")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            OutlinedTextField(
                value = state.defaultModel,
                onValueChange = { state = state.copy(defaultModel = it) },
                label = { Text("Default model") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.adapter != ProviderAdapter.CODEX_CLI) {
                OutlinedTextField(
                    value = state.optionsText,
                    onValueChange = { state = state.copy(optionsText = it) },
                    label = { Text("Provider options (key=value per line)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            PanelCheckbox(
                label = "Enabled",
                checked = state.enabled,
                enabled = canDisable,
                onCheckedChange = { state = state.copy(enabled = it) },
            )
            validation?.let { Text(it) }
        },
        footer = {
            modalSecondaryButton(label = "Cancel", onClick = onCancel)
            if (existing == null) {
                modalPrimaryButton(
                    label = "Create provider",
                    enabled = validation == null,
                    onClick = { onSave(state.copy(apiKey = apiKeyState.text.toString()).toProviderProfile(existing)) },
                )
            } else {
                modalSaveButton(
                    enabled = validation == null,
                    onClick = { onSave(state.copy(apiKey = apiKeyState.text.toString()).toProviderProfile(existing)) },
                )
            }
        },
    )
}

internal fun ProviderProfile.toFormState(): ProviderProfileFormState =
    ProviderProfileFormState(id, name, adapter, baseUrl, apiKey, enabled, defaultModel, options.toSettingsMapText(), directAuthMode)

internal fun newProviderFormState(): ProviderProfileFormState =
    ProviderProfileFormState(
        id = "provider-${UUID.randomUUID()}",
        name = "New provider",
        adapter = ProviderAdapter.OPENAI_COMPATIBLE,
        baseUrl = "https://api.example.com",
    )

private fun ProviderProfileFormState.validationError(): String? =
    when {
        name.isBlank() -> "Name is required."
        adapter != ProviderAdapter.CODEX_CLI && baseUrl.isBlank() -> "Base URL is required."
        else -> null
    }

private fun ProviderProfileFormState.toProviderProfile(existing: ProviderProfile?): ProviderProfile =
    defaultModel.trim().let { selectedDefault ->
        val existingModels = existing?.models.orEmpty()
        val models =
            if (selectedDefault.isNotBlank() && existingModels.none { it.id == selectedDefault }) {
                existingModels + ProviderModel(selectedDefault)
            } else {
                existingModels
            }
        ProviderProfile(
            id = existing?.id ?: id.trim(),
            name = name.trim(),
            adapter = adapter,
            baseUrl = baseUrl.trim(),
            apiKey =
                if (adapter == ProviderAdapter.CODEX_DIRECT &&
                    directAuthMode == DirectProviderAuthMode.CHATGPT_OAUTH
                ) {
                    ""
                } else {
                    apiKey.trim()
                },
            enabled = enabled,
            defaultModel = selectedDefault,
            options = optionsText.toSettingsMap(),
            models = models,
            modelWhitelist = existing?.modelWhitelist.orEmpty(),
            modelBlacklist = existing?.modelBlacklist.orEmpty(),
            directAuthMode = if (adapter == ProviderAdapter.CODEX_DIRECT) directAuthMode else DirectProviderAuthMode.API_KEY,
            credentialReference =
                existing?.credentialReference?.takeIf {
                    adapter == ProviderAdapter.CODEX_DIRECT && directAuthMode == DirectProviderAuthMode.CHATGPT_OAUTH
                },
        )
    }

internal fun Map<String, String>.toSettingsMapText(): String =
    entries.sortedBy { it.key }.joinToString("\n") { (key, value) -> "$key=$value" }

internal fun String.toSettingsMap(): Map<String, String> =
    lineSequence()
        .map(String::trim)
        .filter(String::isNotEmpty)
        .filter { it.contains('=') }
        .associate { line -> line.substringBefore('=').trim() to line.substringAfter('=').trim() }
        .filterKeys(String::isNotBlank)
