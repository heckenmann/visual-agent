package de.heckenmann.visualagent.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.workspace.VisualAgentTheme
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertTrue

/** Checks that dragging the track and scrolling with the wheel affect the same body. */
class ScrollableViewportTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `dragging the scrollbar reaches the last row and the wheel scrolls back`() {
        val state = ScrollState(0)
        compose.setContent {
            MaterialTheme {
                ScrollableColumn(
                    scrollbarLabel = "Example scrollbar",
                    modifier = Modifier.size(240.dp, 120.dp).testTag("Example body"),
                    scrollState = state,
                ) {
                    repeat(16) { Text("Row $it", Modifier.height(32.dp)) }
                }
            }
        }

        compose.onNodeWithContentDescription("Example scrollbar").performMouseInput {
            moveTo(Offset(center.x, 6f))
            press()
            moveTo(Offset(center.x, height - 3f))
            release()
        }
        compose.onNodeWithText("Row 15").assertIsDisplayed()
        val draggedPosition = compose.runOnIdle { state.value }

        compose.onNodeWithTag("Example body").performMouseInput {
            moveTo(center)
            scroll(-4f)
        }

        compose.runOnIdle { assertTrue(state.value < draggedPosition) }
    }

    @Test
    fun `idle scrollbar contrasts with the light and dark surfaces`() {
        val dark = mutableStateOf(false)
        compose.setContent {
            VisualAgentTheme(dark.value, fontSize = 14) {
                ScrollableColumn(
                    scrollbarLabel = "Example scrollbar",
                    modifier = Modifier.size(240.dp, 120.dp).background(MaterialTheme.colorScheme.surface),
                ) {
                    repeat(16) { Text("Row $it", Modifier.height(32.dp)) }
                }
            }
        }

        for (darkTheme in listOf(false, true)) {
            compose.runOnIdle { dark.value = darkTheme }
            val pixels = compose.onNodeWithContentDescription("Example scrollbar").captureToImage().toPixelMap()
            val thumb = pixels[pixels.width / 2, 8].luminance()
            val background = pixels[pixels.width / 2, pixels.height - 8].luminance()
            val contrast = (maxOf(thumb, background) + 0.05f) / (minOf(thumb, background) + 0.05f)
            assertTrue(contrast >= 3f, "Idle scrollbar contrast was $contrast in dark theme=$darkTheme")
        }
    }

    @Test
    fun `dragging a reverse-layout list scrollbar up exposes older entries`() {
        compose.setContent {
            MaterialTheme {
                val state = rememberLazyListState()
                VerticalScrollViewport(
                    adapter = rememberScrollbarAdapter(state),
                    scrollbarLabel = "History scrollbar",
                    modifier = Modifier.size(240.dp, 120.dp),
                    reverseLayout = true,
                ) {
                    LazyColumn(Modifier.fillMaxSize(), state = state, reverseLayout = true) {
                        items(16) { Text("History row $it", Modifier.height(32.dp)) }
                    }
                }
            }
        }

        compose.onNodeWithText("History row 0").assertIsDisplayed()
        compose.onNodeWithContentDescription("History scrollbar").performMouseInput {
            moveTo(Offset(center.x, height - 6f))
            press()
            moveTo(Offset(center.x, 3f))
            release()
        }
        compose.onNodeWithText("History row 15").assertIsDisplayed()
    }
}
