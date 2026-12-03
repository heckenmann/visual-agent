package de.heckenmann.visualagent.ui.onboarding

import de.heckenmann.visualagent.protocol.OnboardingAgent
import de.heckenmann.visualagent.protocol.OnboardingAgentCreationAvailability
import de.heckenmann.visualagent.protocol.OnboardingAgentCreationResult
import de.heckenmann.visualagent.protocol.OnboardingPort
import de.heckenmann.visualagent.protocol.OnboardingProviderDraft
import de.heckenmann.visualagent.protocol.OnboardingProviderProfile
import de.heckenmann.visualagent.protocol.OnboardingState
import de.heckenmann.visualagent.protocol.OnboardingStatus
import de.heckenmann.visualagent.protocol.OnboardingValidationCode
import de.heckenmann.visualagent.protocol.OnboardingValidationResult
import de.heckenmann.visualagent.protocol.ProviderModel
import de.heckenmann.visualagent.ui.CompletionIdlingResource
import java.util.concurrent.CopyOnWriteArrayList

internal class TestOnboardingPort(
    private val failFirstValidation: Boolean = false,
    private val failAgentAvailability: Boolean = false,
) : OnboardingPort {
    var finished = false
    var discoveryCalled = false
    var creationCalled = false
    var completed = false
    val modelDiscovery = CompletionIdlingResource("model discovery")
    val providerSaved = CompletionIdlingResource("provider save")
    val agentCreation = CompletionIdlingResource("agent creation")
    val completion = CompletionIdlingResource("onboarding completion")
    val validationRequests = CopyOnWriteArrayList<Pair<OnboardingProviderDraft, String>>()
    val savedConfigurations = CopyOnWriteArrayList<Triple<OnboardingProviderDraft, String, String>>()

    override fun state() = OnboardingState(OnboardingStatus.NOT_STARTED, version = 1)

    override fun providers() = emptyList<OnboardingProviderProfile>()

    override fun agents() = listOf(OnboardingAgent("existing", "Existing agent", "Existing role"))

    override fun agentCreationAvailability(): OnboardingAgentCreationAvailability {
        check(!failAgentAvailability) { "Sub-agent settings unavailable" }
        return OnboardingAgentCreationAvailability(available = true)
    }

    override fun dismiss() = Unit

    override suspend fun discoverModels(draft: OnboardingProviderDraft): List<ProviderModel> {
        discoveryCalled = true
        modelDiscovery.complete()
        return listOf(ProviderModel(id = "discovered", name = "Discovered model"))
    }

    override suspend fun validate(
        draft: OnboardingProviderDraft,
        modelId: String,
    ): OnboardingValidationResult {
        validationRequests += draft to modelId
        return if (failFirstValidation && validationRequests.size == 1) {
            OnboardingValidationResult(false, OnboardingValidationCode.ENDPOINT_UNAVAILABLE, "The provider is temporarily unavailable.")
        } else {
            OnboardingValidationResult(true, OnboardingValidationCode.SUCCESS, "Ready", "fingerprint")
        }
    }

    override suspend fun finish(
        draft: OnboardingProviderDraft,
        model: ProviderModel,
        validationFingerprint: String,
    ) {
        savedConfigurations += Triple(draft, model.id, validationFingerprint)
        finished = true
        providerSaved.complete()
    }

    override suspend fun createAgent(description: String): OnboardingAgentCreationResult {
        creationCalled = true
        agentCreation.complete()
        return OnboardingAgentCreationResult(
            "Created Researcher\n" + "Researcher setup details.\n".repeat(100),
            agents() + OnboardingAgent("researcher", "Researcher", "Research topics"),
            agentCreated = true,
        )
    }

    override fun complete() {
        completed = true
        completion.complete()
    }
}
