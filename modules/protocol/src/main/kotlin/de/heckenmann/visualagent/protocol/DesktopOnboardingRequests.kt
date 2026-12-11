package de.heckenmann.visualagent.protocol

import kotlinx.serialization.Serializable

/** Typed arguments of the onboarding validate RPC. */
@Serializable
data class OnboardingValidateRequest(
    val draft: OnboardingProviderDraft,
    val modelId: String,
)

/** Typed arguments of the onboarding finish RPC. */
@Serializable
data class OnboardingFinishRequest(
    val draft: OnboardingProviderDraft,
    val model: ProviderModel,
    val validationFingerprint: String,
)
