package de.heckenmann.visualagent.ui.modal

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertTrue

/** Exercises scroll and action reachability in a compact modal. */
class CompactModalLayoutTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `short narrow modal scrolls to the final field and keeps both actions usable`() {
        var activated = false
        var saved = false
        composeTestRule.setContent {
            MaterialTheme {
                Box(Modifier.size(290.dp, 380.dp)) {
                    ComposeModalHost(
                        ComposeContentModal("Edit configuration") { dismiss ->
                            ModalDialogLayout(
                                body = {
                                    repeat(15) { Text("Configuration setting $it") }
                                    OutlinedButton(onClick = { activated = true }) { Text("Use last option") }
                                },
                                footer = {
                                    modalSecondaryButton("Discard all changes", onClick = dismiss)
                                    modalPrimaryButton("Apply configuration", onClick = { saved = true })
                                },
                            )
                        },
                        onDismiss = {},
                    )
                }
            }
        }

        composeTestRule.onNodeWithContentDescription("Modal scrollbar").assertIsDisplayed()
        composeTestRule
            .onNodeWithText("Use last option")
            .assertIsNotDisplayed()
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeTestRule.onNodeWithText("Discard all changes").assertIsDisplayed()
        composeTestRule.onNodeWithText("Apply configuration").assertIsDisplayed().performClick()
        assertTrue(activated && saved)
    }

    @Test
    fun `stacked actions scroll independently when they would otherwise crowd out a short dialog body`() {
        var applied = false
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 1.4f)) {
                MaterialTheme {
                    Box(Modifier.size(295.dp, 280.dp)) {
                        ComposeModalHost(
                            ComposeContentModal("Review") {
                                ModalDialogLayout(
                                    body = { Text("Review the information before continuing.") },
                                    footer = {
                                        modalSecondaryButton("Copy full diagnostics", onClick = {})
                                        modalSecondaryButton("Refresh current settings", onClick = {})
                                        modalPrimaryButton("Apply configuration", onClick = { applied = true })
                                    },
                                )
                            },
                            onDismiss = {},
                        )
                    }
                }
            }
        }

        composeTestRule.onNodeWithContentDescription("Modal actions scrollbar").assertIsDisplayed()
        composeTestRule.onNodeWithText("Review the information before continuing.").assertIsDisplayed()
        composeTestRule
            .onNodeWithText("Apply configuration")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(applied)
    }
}
