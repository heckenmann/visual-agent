package de.heckenmann.visualagent.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.heckenmann.visualagent.protocol.OnboardingPort
import de.heckenmann.visualagent.protocol.OnboardingProviderProfile
import de.heckenmann.visualagent.protocol.ProviderAdapter
import de.heckenmann.visualagent.server.GrpcDesktopOnboardingService
import de.heckenmann.visualagent.server.VisualAgentGrpcServer
import de.heckenmann.visualagent.server.VisualAgentGrpcSessionService
import de.heckenmann.visualagent.ui.onboarding.ComposeOnboardingWizard
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** Exercises the production Compose wizard through its real same-process gRPC client. */
class ComposeOnboardingGrpcTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `wizard shows providers from gRPC and persists acknowledged skip through the same channel`() {
        val onboarding = mockk<OnboardingPort>(relaxed = true)
        val name = "Provider from the gRPC fixture"
        every { onboarding.providers() } returns
            listOf(
                OnboardingProviderProfile(
                    "fixture",
                    name,
                    ProviderAdapter.OLLAMA,
                    "http://localhost",
                    credentialConfigured = false,
                    enabled = true,
                    defaultModel = "",
                    models = emptyList(),
                ),
            )
        val finished = AtomicBoolean()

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
            LocalApplicationConnection(server.inProcessServerName()).use { connection ->
                runBlocking { connection.awaitReady() }
                val port = connection.application.onboarding
                compose.setContent {
                    MaterialTheme {
                        ComposeOnboardingWizard(port, automatic = true, onFinished = { finished.set(true) })
                    }
                }
                compose.onNodeWithText("Continue").performClick()
                compose.waitUntil(5_000) { compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(name).assertIsDisplayed()

                compose.onNodeWithText("Skip setup").performClick()
                compose.onNodeWithText("Skip provider setup?").assertIsDisplayed()
                compose.onNode(hasText("Skip setup") and hasAnyAncestor(hasTestTag("Internal modal"))).performClick()
                compose.waitUntil(5_000) { finished.get() }
                verify(exactly = 1) { onboarding.providers() }
                verify(exactly = 1) { onboarding.dismiss() }
            }
        }
    }
}
