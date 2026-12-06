package de.heckenmann.visualagent.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.application.StartupStatus
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals

/** Verifies that startup failures and progress states are visible in the desktop splash. */
class ComposeStartupSplashTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `close action stays available during selection startup and failure`() {
        val status = mutableStateOf(StartupStatus.waitingForServerSelection())
        var closeRequests = 0
        composeTestRule.setContent {
            ComposeStartupSplash(
                status = status.value,
                onRetry = {},
                onCloseRequest = { closeRequests += 1 },
            )
        }
        listOf(StartupStatus.waitingForServerSelection(), StartupStatus.startingServer(), StartupStatus.failed("Unavailable"))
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
        composeTestRule.onNodeWithText("Starting the local server").assertExists()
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
    fun `failure state shows retry action`() {
        composeTestRule.setContent {
            MaterialTheme {
                ComposeStartupSplash(status = StartupStatus.failed("Remote server unavailable"), onRetry = {})
            }
        }

        composeTestRule.onNodeWithText("Remote server unavailable").assertExists()
        composeTestRule.onNodeWithText("Retry").assertExists()
    }

    @Test
    fun `startup shows local and saved Visual Agent servers while remote connection is unavailable`() {
        val bookmark =
            DesktopServerBookmark(
                id = "0fea1ab9-61b1-4ad3-9a77-c193d1bf6b89",
                name = "Build server",
                visualAgentServerEndpoint = "grpcs://build.example:7443",
            )
        composeTestRule.setContent {
            MaterialTheme {
                ComposeStartupSplash(
                    status = StartupStatus.startingServer(),
                    bookmarks =
                        DesktopServerBookmarkLoadResult.Loaded(
                            DesktopServerBookmarkState(visualAgentServerBookmarks = listOf(bookmark)),
                        ),
                    onRetry = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Local").assertExists()
        composeTestRule.onNodeWithText("Build server").assertExists()
        composeTestRule.onNodeWithText("Connection available later", substring = true).assertExists()
    }

    @Test
    fun `add server opens a clearly labelled Visual Agent server form`() {
        composeTestRule.setContent {
            MaterialTheme {
                ComposeStartupSplash(status = StartupStatus.startingServer(), onRetry = {})
            }
        }

        composeTestRule.onNodeWithText("Add server").performClick()

        composeTestRule.onNodeWithText("Add Visual Agent server").assertExists()
        composeTestRule.onNodeWithText("Visual Agent server endpoint").assertExists()
        composeTestRule.onNodeWithText("not an LLM provider endpoint", substring = true).assertExists()
    }

    @Test
    fun `add server remains available with many saved server bookmarks`() {
        val bookmarks =
            (1..5).map { index ->
                DesktopServerBookmark(
                    id = "00000000-0000-4000-8000-00000000000$index",
                    name = "Server $index",
                    visualAgentServerEndpoint = "grpcs://server$index.example:7443",
                )
            }
        composeTestRule.setContent {
            MaterialTheme {
                ComposeStartupSplash(
                    status = StartupStatus.waitingForServerSelection(),
                    bookmarks = DesktopServerBookmarkLoadResult.Loaded(DesktopServerBookmarkState(visualAgentServerBookmarks = bookmarks)),
                    onRetry = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Add server").assertIsDisplayed()
    }

    @Test
    fun `local selection does not start a server until the local row is clicked`() {
        var started = false
        composeTestRule.setContent {
            MaterialTheme {
                ComposeStartupSplash(
                    status = StartupStatus.waitingForServerSelection(),
                    onStartLocal = { started = true },
                    onRetry = {},
                )
            }
        }

        composeTestRule.runOnIdle { kotlin.test.assertFalse(started) }
        composeTestRule.onNodeWithContentDescription("Local Visual Agent server").performClick()
        composeTestRule.runOnIdle { kotlin.test.assertTrue(started) }
    }

    @Test
    fun `compact bookmark list scrolls to the final server while add stays visible`() {
        var edited: DesktopServerBookmark? = null
        val bookmarks = List(20) { index -> DesktopServerBookmark("server-$index", "Server $index", "grpcs://server.example:7443") }
        composeTestRule.setContent {
            MaterialTheme {
                Box(Modifier.size(360.dp, 245.dp)) {
                    ComposeStartupServerBookmarks(
                        DesktopServerBookmarkLoadResult.Loaded(DesktopServerBookmarkState(visualAgentServerBookmarks = bookmarks)),
                        onStartLocal = {},
                        onCreateServer = {},
                        onEditServer = { edited = it },
                    )
                }
            }
        }

        composeTestRule.onNodeWithContentDescription("Server list scrollbar").assertIsDisplayed()
        composeTestRule.onNode(hasScrollToIndexAction()).performScrollToIndex(bookmarks.size + 1)
        composeTestRule.onNodeWithText(bookmarks.last().name).assertIsDisplayed().performClick()
        composeTestRule.onNodeWithText("Add server").assertIsDisplayed()
        assertEquals(bookmarks.last(), edited)
    }
}
