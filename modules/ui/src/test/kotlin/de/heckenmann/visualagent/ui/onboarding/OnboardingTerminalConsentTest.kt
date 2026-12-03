package de.heckenmann.visualagent.ui.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.TerminalConsentPort
import de.heckenmann.visualagent.protocol.TerminalConsentSnapshot
import de.heckenmann.visualagent.ui.awaitCompletion
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertFalse

class OnboardingTerminalConsentTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `terminal confirmation remains usable with many directory grants in onboarding`() {
        val onboarding = TestOnboardingPort()
        var finished = false
        val terminal = mockk<TerminalConsentPort>()
        val grants = List(60) { "Project directory $it" }
        val disabled = TerminalConsentSnapshot(false, true, "Server account", grants)
        every { terminal.snapshot() } returns disabled
        every { terminal.setEnabled(true) } returns disabled.copy(enabled = true)

        composeTestRule.setContent {
            MaterialTheme {
                Box(Modifier.size(880.dp, 600.dp)) {
                    ComposeOnboardingWizard(
                        onboarding,
                        automatic = false,
                        onFinished = { finished = true },
                        terminalConsent = terminal,
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("Continue").performClick()
        composeTestRule.onNodeWithText("Add provider").performClick()
        composeTestRule.awaitCompletion(onboarding.modelDiscovery) {
            composeTestRule.onNodeWithText("Continue").performClick()
        }
        composeTestRule.onNodeWithText("Discovered model").assertIsDisplayed()
        composeTestRule.onNodeWithText("Continue").performClick()
        composeTestRule.onNodeWithText("Review").assertIsDisplayed()
        composeTestRule.awaitCompletion(onboarding.providerSaved) {
            composeTestRule.onNodeWithText("Save and continue").performClick()
        }
        composeTestRule.onNodeWithText("Skip agent setup").performClick()
        val switch = "Allow terminal on Application server"
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithContentDescription(switch).fetchSemanticsNodes().isNotEmpty()
        }
        val toggle = composeTestRule.onNodeWithContentDescription(switch)
        val confirmationTitle = composeTestRule.onNodeWithText("Enable terminal on Application server?")
        toggle.performClick()
        confirmationTitle.assertIsDisplayed()
        composeTestRule.onNodeWithText("Finish").assertIsNotEnabled()
        confirmationTitle.performKeyInput { pressKey(Key.Escape) }
        confirmationTitle.assertDoesNotExist()
        composeTestRule.runOnIdle { assertFalse(finished) }
        verify(exactly = 0) { terminal.setEnabled(any()) }

        toggle.performClick()
        confirmationTitle.assertIsDisplayed()
        composeTestRule.onNodeWithText(grants.last()).performScrollTo().assertIsDisplayed()
        composeTestRule
            .onNodeWithText("I understand and accept the risks.")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.onNodeWithText("Enable terminal").assertIsDisplayed().performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            runCatching { verify(exactly = 1) { terminal.setEnabled(true) } }.isSuccess
        }
    }
}
