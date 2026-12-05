package de.heckenmann.visualagent.ui.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.ProviderModel
import de.heckenmann.visualagent.ui.CompletionIdlingResource
import de.heckenmann.visualagent.ui.awaitCompletion
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Verifies that the onboarding wizard keeps navigation usable through the complete setup flow. */
class ComposeOnboardingWizardTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `wizard completes setup with a selectable provider and model`() {
        var finished = false
        val onboarding = TestOnboardingPort()

        composeTestRule.setContent {
            MaterialTheme {
                ComposeOnboardingWizard(
                    onboarding = onboarding,
                    automatic = false,
                    onFinished = { finished = true },
                )
            }
        }

        composeTestRule.onNodeWithText("Welcome").assertExists()
        composeTestRule.onNodeWithText("Main Agent — understands your request", substring = true).assertExists()
        composeTestRule.onNodeWithText("Sub-agents — specialized helpers", substring = true).assertExists()
        composeTestRule.onNodeWithText("Todos — durable work items", substring = true).assertExists()
        composeTestRule.onNodeWithText("Continue").performClick()
        composeTestRule.onNodeWithText("LLM provider").assertExists()
        composeTestRule.onNodeWithText("Add provider").performClick()
        composeTestRule.onNodeWithText("New provider").assertExists()
        composeTestRule.awaitCompletion(onboarding.modelDiscovery) {
            composeTestRule.onNodeWithText("Continue").performClick()
        }
        composeTestRule.onNodeWithText("Discovered model").assertExists()
        composeTestRule.onNodeWithText("Continue").performClick()
        composeTestRule.onNodeWithText("Review").assertExists()
        composeTestRule.awaitCompletion(onboarding.providerSaved) {
            composeTestRule.onNodeWithText("Save and continue").performClick()
        }
        composeTestRule.onNodeWithText("Existing agent").assertExists()
        composeTestRule.onNodeWithText(DEFAULT_RESEARCHER_REQUEST).assertExists()
        composeTestRule.awaitCompletion(onboarding.agentCreation) {
            composeTestRule.onNodeWithText("Ask model to create sub-agent").performClick()
        }
        composeTestRule
            .onNodeWithText("Created Researcher", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Continue").assertIsDisplayed()
        composeTestRule.onNodeWithText("Continue").performClick()
        composeTestRule.onNodeWithText("Terminal Access").assertExists()
        composeTestRule.awaitCompletion(onboarding.completion) {
            composeTestRule.onNodeWithText("Finish").performClick()
        }

        assertTrue(onboarding.finished)
        assertTrue(onboarding.completed)
    }

    @Test
    fun `availability lookup failure after saving leaves the optional step skippable`() {
        val onboarding = TestOnboardingPort(failAgentAvailability = true)
        composeTestRule.setContent {
            MaterialTheme {
                ComposeOnboardingWizard(onboarding, automatic = false, onFinished = {})
            }
        }
        composeTestRule.onNodeWithText("Continue").performClick()
        composeTestRule.onNodeWithText("Add provider").performClick()
        composeTestRule.awaitCompletion(onboarding.modelDiscovery) {
            composeTestRule.onNodeWithText("Continue").performClick()
        }
        composeTestRule.onNodeWithText("Continue").performClick()
        composeTestRule.onNodeWithText("Review").assertIsDisplayed()
        composeTestRule.awaitCompletion(onboarding.providerSaved) {
            composeTestRule.onNodeWithText("Save and continue").performClick()
        }

        val notice = "Your provider and model are saved"
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText(notice, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText(notice, substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("Ask model to create sub-agent").assertIsNotEnabled()
        composeTestRule.onNodeWithText("Skip agent setup").performClick()
        composeTestRule.onNodeWithText("Terminal Access").assertIsDisplayed()
        assertEquals(1, onboarding.savedConfigurations.size)
    }

    @Test
    fun `failed validation preserves the provider draft and model for a successful retry`() {
        val onboarding = TestOnboardingPort(failFirstValidation = true)
        composeTestRule.setContent {
            MaterialTheme {
                ComposeOnboardingWizard(onboarding, automatic = false, onFinished = {})
            }
        }
        composeTestRule.onNodeWithText("Continue").performClick()
        composeTestRule.onNodeWithText("Add provider").performClick()
        composeTestRule.onNodeWithText("Provider name").performTextReplacement("Retry provider")
        composeTestRule.awaitCompletion(onboarding.modelDiscovery) {
            composeTestRule.onNodeWithText("Continue").performClick()
        }
        composeTestRule.onNodeWithText("Continue").performClick()
        composeTestRule.onNodeWithText("Save and continue").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            onboarding.validationRequests.isNotEmpty() &&
                composeTestRule.onAllNodesWithText("The provider is temporarily unavailable.").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("The provider is temporarily unavailable.").assertIsDisplayed()
        val firstAttempt = onboarding.validationRequests.single()
        assertEquals("Retry provider", firstAttempt.first.name)
        assertEquals("discovered", firstAttempt.second)
        assertTrue(onboarding.savedConfigurations.isEmpty())
        assertFalse(onboarding.completed)
        composeTestRule.onNodeWithText("Discovered model").assertIsSelected()

        composeTestRule.onNodeWithText("Continue").performClick()
        composeTestRule.onNodeWithText("Review").assertIsDisplayed()
        composeTestRule.awaitCompletion(onboarding.providerSaved) {
            composeTestRule.onNodeWithText("Save and continue").performClick()
        }
        composeTestRule.onNodeWithText("Create your first sub-agent").assertIsDisplayed()
        assertEquals(listOf(firstAttempt, firstAttempt), onboarding.validationRequests.toList())
        assertEquals(Triple(firstAttempt.first, firstAttempt.second, "fingerprint"), onboarding.savedConfigurations.single())
    }

    @Test
    fun `model list scrolls independently at larger font scale`() {
        val models =
            List(40) { ProviderModel("model-$it") } +
                ProviderModel("long-model", "A model with a long display name that wraps across lines at larger font sizes")
        val selection = mutableStateOf<ProviderModel?>(null)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 1.5f)) {
                MaterialTheme(colorScheme = androidx.compose.material3.darkColorScheme()) {
                    Column(Modifier.size(640.dp, 320.dp)) {
                        OnboardingModelStep(
                            draft = null,
                            models = models,
                            selectedModel = selection.value,
                            loading = false,
                            error = "The server could not validate this model. Select another model or retry.",
                            onSelect = { selection.value = it },
                            onRefresh = {},
                            listHeight = 120.dp,
                        )
                    }
                }
            }
        }
        composeTestRule.onNodeWithContentDescription("Models scrollbar").assertIsDisplayed()
        composeTestRule.onNode(hasScrollToIndexAction()).performScrollToIndex(models.lastIndex)
        composeTestRule
            .onNodeWithText(models.last().name)
            .assertIsDisplayed()
            .performClick()
            .assertIsSelected()
        composeTestRule.onNodeWithText("Search models").performTextReplacement("no matching model")
        composeTestRule.onNodeWithText("No models match your search.").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Models scrollbar").assertDoesNotExist()
        composeTestRule.onNodeWithText("Selected model: ${models.last().name}").assertIsDisplayed()
        composeTestRule.onNodeWithText("Search models").performTextReplacement("LONG-MODEL")
        composeTestRule.onNodeWithText(models.last().name).assertIsDisplayed().assertIsSelected()
        composeTestRule.onNodeWithText("Refresh models").assertIsDisplayed()
        composeTestRule.onNodeWithText("The server could not validate", substring = true).assertIsDisplayed()
    }

    @Test
    fun `short wizard scrolls to provider credentials without moving the navigation`() {
        val onboarding = TestOnboardingPort()
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 1.4f)) {
                MaterialTheme {
                    Box(Modifier.size(340.dp, 350.dp)) {
                        ComposeOnboardingWizard(onboarding, automatic = false, onFinished = {})
                    }
                }
            }
        }

        composeTestRule.onNodeWithText("Continue").performClick()
        composeTestRule.onNodeWithText("Add provider").performScrollTo().performClick()
        val credentials = composeTestRule.onNodeWithText("API key (optional)")
        composeTestRule.onNodeWithContentDescription("Onboarding step scrollbar").assertIsDisplayed()
        credentials.assertIsNotDisplayed().performScrollTo().assertIsDisplayed()
        composeTestRule
            .onNodeWithText("Back to providers")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.onNodeWithText("Add provider").assertExists()
        composeTestRule.onNodeWithText("Continue").assertIsDisplayed()
    }

    @Test
    fun `short wizard shows a scrollable skip confirmation over the complete window`() {
        val finished = CompletionIdlingResource("skip confirmation")
        val onboarding = TestOnboardingPort()
        composeTestRule.setContent {
            MaterialTheme {
                Box(Modifier.size(350.dp, 333.dp)) {
                    ComposeOnboardingWizard(onboarding, automatic = true, onFinished = finished::complete)
                }
            }
        }

        composeTestRule.onNodeWithText("Skip setup").performClick()
        composeTestRule.onNodeWithText("Skip provider setup?").assertIsDisplayed()
        val confirm = composeTestRule.onNode(hasText("Skip setup") and hasAnyAncestor(hasTestTag("Internal modal")))
        confirm.assertIsDisplayed()
        composeTestRule.awaitCompletion(finished) { confirm.performClick() }
    }
}
