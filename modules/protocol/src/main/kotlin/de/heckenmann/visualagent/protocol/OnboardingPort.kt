package de.heckenmann.visualagent.protocol

import kotlinx.serialization.Serializable

/** Server-owned progress state for the versioned first-run provider onboarding. */
enum class OnboardingStatus {
    NOT_STARTED,
    DISMISSED,
    COMPLETED,
}

/** Versioned onboarding state read only after a Visual Agent server connection is ready. */
@Serializable
data class OnboardingState(
    val status: OnboardingStatus,
    val version: Int,
)

/** Safe provider information that never contains an existing credential. */
@Serializable
data class OnboardingProviderProfile(
    val id: String,
    val name: String,
    val adapter: ProviderAdapter,
    val baseUrl: String,
    val credentialConfigured: Boolean,
    val enabled: Boolean,
    val defaultModel: String,
    val models: List<ProviderModel>,
    val directAuthMode: DirectProviderAuthMode = DirectProviderAuthMode.API_KEY,
    val credentialReference: String? = null,
)

/** Write-only instruction for the credential of one staged provider configuration. */
@Serializable
sealed interface CredentialUpdate {
    /** Keeps the currently configured credential on the selected Visual Agent server. */
    @Serializable
    data object Unchanged : CredentialUpdate

    /** Removes the credential from the selected Visual Agent server. */
    @Serializable
    data object Clear : CredentialUpdate

    /** Replaces the credential with a value that exists only in the transient client draft. */
    @Serializable
    data class Replace(
        val value: String,
    ) : CredentialUpdate
}

/** One staged provider profile sent to the connected Visual Agent server for onboarding. */
@Serializable
data class OnboardingProviderDraft(
    val id: String,
    val name: String,
    val adapter: ProviderAdapter,
    val baseUrl: String,
    val credential: CredentialUpdate = CredentialUpdate.Unchanged,
    val enabled: Boolean = true,
    val defaultModel: String = "",
    val directAuthMode: DirectProviderAuthMode = DirectProviderAuthMode.API_KEY,
    val credentialReference: String? = null,
)

/** Safe result of validating a staged provider or selected model. */
@Serializable
data class OnboardingValidationResult(
    val success: Boolean,
    val code: OnboardingValidationCode,
    val message: String,
    val validationFingerprint: String? = null,
    val certificateTrustRequired: Boolean = false,
)

/** Safe sub-agent summary shown during onboarding. */
@Serializable
data class OnboardingAgent(
    val id: String,
    val name: String,
    val role: String,
)

/** Result of asking the configured main model to create an onboarding sub-agent. */
@Serializable
data class OnboardingAgentCreationResult(
    val message: String,
    val agents: List<OnboardingAgent>,
    val agentCreated: Boolean = false,
)

/** Describes whether onboarding can ask the configured main model to create a sub-agent. */
@Serializable
data class OnboardingAgentCreationAvailability(
    val available: Boolean,
    val reason: String? = null,
    val canSelectAnotherModel: Boolean = false,
)

/** Provider readiness outcomes exposed without raw SDK exceptions or secret values. */
enum class OnboardingValidationCode {
    SUCCESS,
    AUTHENTICATION_FAILED,
    ENDPOINT_UNAVAILABLE,
    TLS_VERIFICATION_FAILED,
    INVALID_CONFIGURATION,
    PREREQUISITE_UNAVAILABLE,
    MODEL_UNAVAILABLE,
    VALIDATION_UNSUPPORTED,
}

/** Transport-neutral contract for the onboarding state and staged provider setup. */
interface OnboardingPort {
    /** Reads the current versioned onboarding state from the connected Visual Agent server. */
    fun state(): OnboardingState

    /** Returns safe provider views without returning stored credential values. */
    fun providers(): List<OnboardingProviderProfile>

    /** Returns the current persisted sub-agent inventory without provider credentials or execution logs. */
    fun agents(): List<OnboardingAgent>

    /** Reports model and globally configured tool availability for the optional creation step. */
    fun agentCreationAvailability(): OnboardingAgentCreationAvailability

    /** Marks automatic onboarding as dismissed without changing provider configuration. */
    fun dismiss()

    /** Discovers structured selectable models for a staged provider without persisting the draft. */
    suspend fun discoverModels(draft: OnboardingProviderDraft): List<ProviderModel>

    /** Validates the staged provider and selected model without persisting the draft. */
    suspend fun validate(
        draft: OnboardingProviderDraft,
        modelId: String,
    ): OnboardingValidationResult

    /** Commits a previously validated provider/model configuration so the model can be used by the next onboarding step. */
    suspend fun finish(
        draft: OnboardingProviderDraft,
        model: ProviderModel,
        validationFingerprint: String,
    )

    /** Sends a natural-language creation request to the configured main model and returns the refreshed inventory. */
    suspend fun createAgent(description: String): OnboardingAgentCreationResult

    /** Marks onboarding completed after the optional sub-agent creation step. */
    fun complete()
}
