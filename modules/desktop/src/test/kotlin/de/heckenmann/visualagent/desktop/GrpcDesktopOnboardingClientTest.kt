package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.CredentialUpdate
import de.heckenmann.visualagent.protocol.OnboardingPort
import de.heckenmann.visualagent.protocol.OnboardingProviderDraft
import de.heckenmann.visualagent.protocol.OnboardingState
import de.heckenmann.visualagent.protocol.OnboardingStatus
import de.heckenmann.visualagent.protocol.OnboardingValidationCode
import de.heckenmann.visualagent.protocol.OnboardingValidationResult
import de.heckenmann.visualagent.protocol.ProviderAdapter
import de.heckenmann.visualagent.protocol.ProviderModel
import de.heckenmann.visualagent.server.GrpcDesktopOnboardingService
import de.heckenmann.visualagent.server.VisualAgentGrpcServer
import de.heckenmann.visualagent.server.VisualAgentGrpcSessionService
import io.grpc.StatusRuntimeException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Checks that first-run state and confirmed provider setup stay on the desktop channel. */
class GrpcDesktopOnboardingClientTest {
    @Test
    fun `validated onboarding preserves write-only credential instructions and has no fallback`() =
        runBlocking {
            val state = OnboardingState(OnboardingStatus.NOT_STARTED, 1)
            val draft =
                OnboardingProviderDraft(
                    "test",
                    "Fixture",
                    ProviderAdapter.OLLAMA,
                    "http://localhost",
                    CredentialUpdate.Replace("fixture-only"),
                )
            val model = ProviderModel("model")
            val validation = OnboardingValidationResult(true, OnboardingValidationCode.SUCCESS, "Ready", "fingerprint")
            val onboarding = mockk<OnboardingPort>(relaxed = true)
            every { onboarding.state() } returns state
            coEvery { onboarding.discoverModels(draft) } returns listOf(model)
            coEvery { onboarding.validate(draft, model.id) } returns validation

            VisualAgentGrpcServer(
                sessionService = VisualAgentGrpcSessionService(mockk()),
                inProcessName = UUID.randomUUID().toString(),
                port = 0,
                certificateChain = "",
                privateKey = "",
                desktopServices =
                    listOf(
                        GrpcDesktopOnboardingService(onboarding),
                    ),
            ).use { server ->
                server.start()
                val ui =
                    LocalApplicationConnection(server.inProcessServerName()).use {
                        it.awaitReady()
                        val port = it.application.onboarding
                        assertEquals(state, port.state())
                        assertEquals(listOf(model), port.discoverModels(draft))
                        assertEquals(validation, port.validate(draft, model.id))
                        port.finish(draft, model, "fingerprint")
                        port.complete()
                        port
                    }
                assertFailsWith<StatusRuntimeException> { ui.finish(draft, model, "fingerprint") }
                coVerify(exactly = 1) { onboarding.finish(draft, model, "fingerprint") }
                verify(exactly = 1) { onboarding.complete() }
            }
        }
}
