package de.heckenmann.visualagent.desktop

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import de.heckenmann.visualagent.ui.application.StartupStatus
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

/** Verifies that startup failures and progress states are visible in the desktop splash. */
class ComposeStartupSplashTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `close action stays available during startup and failure`() {
        val status = mutableStateOf(StartupStatus.initial())
        var closeRequests = 0
        composeTestRule.setContent {
            ComposeStartupSplash(
                status = status.value,
                onRetry = {},
                onCloseRequest = { closeRequests += 1 },
            )
        }
        listOf(StartupStatus.initial(), StartupStatus.startingServer(), StartupStatus.failed("Unavailable"))
            .forEachIndexed { index, next ->
                composeTestRule.runOnIdle { status.value = next }
                composeTestRule.onNodeWithContentDescription("Close Visual Agent").assertIsDisplayed().performClick()
                composeTestRule.runOnIdle { kotlin.test.assertEquals(index + 1, closeRequests) }
            }
    }

    @Test
    fun `progress state shows application name and status`() {
        composeTestRule.setContent {
            MaterialTheme {
                ComposeStartupSplash(status = StartupStatus.startingServer(), onRetry = {})
            }
        }

        composeTestRule.onNodeWithText("Visual Agent").assertExists()
        composeTestRule.waitUntil(
            5_000,
        ) { composeTestRule.onAllNodesWithContentDescription("Visual Agent").fetchSemanticsNodes().isNotEmpty() }
        composeTestRule.onNodeWithText("Starting the local runtime").assertExists()
    }

    @Test
    fun `splash logo preserves its artwork and eighty dp size at three display scales`() {
        val scale = mutableFloatStateOf(1f)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(scale.floatValue)) {
                MaterialTheme { ComposeSplashBrandMark() }
            }
        }

        for (density in listOf(1f, 1.5f, 2f)) {
            composeTestRule.runOnIdle { scale.floatValue = density }
            composeTestRule.waitUntil(
                5_000,
            ) { composeTestRule.onAllNodesWithContentDescription("Visual Agent").fetchSemanticsNodes().isNotEmpty() }
            val pixels = composeTestRule.onNodeWithContentDescription("Visual Agent").captureToImage().toPixelMap()
            val extent = (80 * density).toInt()
            assertEquals(extent, pixels.width)
            assertEquals(extent, pixels.height)
            assertEquals(0xFFD0BCFF.toInt(), pixels[extent / 2, extent / 2].toArgb())
            assertEquals(0xFF141218.toInt(), pixels[extent / 8, extent / 3].toArgb())
        }
    }

    @Test
    fun `failure state lets the user retry startup`() {
        var retries = 0
        composeTestRule.setContent {
            MaterialTheme {
                ComposeStartupSplash(status = StartupStatus.failed("Local runtime unavailable"), onRetry = { retries += 1 })
            }
        }

        composeTestRule.onNodeWithText("Local runtime unavailable").assertExists()
        composeTestRule.onNodeWithText("Retry").performClick()
        composeTestRule.runOnIdle { assertEquals(1, retries) }
    }

    @Test
    fun `startup does not offer a server selector`() {
        composeTestRule.setContent { ComposeStartupSplash(status = StartupStatus.initial(), onRetry = {}) }

        composeTestRule.onNodeWithText("Starting the user interface").assertExists()
        composeTestRule.onNodeWithText("Add server").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Local Visual Agent server").assertDoesNotExist()
    }

    @Test
    fun `legacy profile notice shows an explicit local workspace action`() {
        var requests = 0
        composeTestRule.setContent {
            ComposeStartupSplash(
                status = StartupStatus.failed("The previous workspace was remote"),
                onRetry = { requests += 1 },
                retryLabel = "Open local workspace",
            )
        }

        composeTestRule.onNodeWithText("Retry").assertDoesNotExist()
        composeTestRule.onNodeWithText("Open local workspace").assertIsDisplayed().performClick()
        composeTestRule.runOnIdle { assertEquals(1, requests) }
    }
}
