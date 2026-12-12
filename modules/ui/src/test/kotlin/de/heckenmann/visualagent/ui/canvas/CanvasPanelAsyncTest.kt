package de.heckenmann.visualagent.ui.canvas

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import de.heckenmann.visualagent.protocol.ActivityPort
import de.heckenmann.visualagent.protocol.CanvasFigureSnapshot
import de.heckenmann.visualagent.protocol.CanvasPort
import de.heckenmann.visualagent.protocol.CanvasSnapshot
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import de.heckenmann.visualagent.ui.modal.ComposeModalRequester
import io.mockk.every
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame

class CanvasPanelAsyncTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `blocked image reads leave canvas interactive and recomposition does not reread the file`() {
        val requested = CountDownLatch(1)
        val release = CountDownLatch(1)
        val readThread = AtomicReference<Thread>()
        val uiThread = AtomicReference<Thread>()
        val canvas = mockk<CanvasPort>()
        every { canvas.snapshot() } returns
            CanvasSnapshot(
                1,
                100,
                true,
                figures = listOf(CanvasFigureSnapshot(0, "image", 10.0, 10.0, 80.0, 60.0, content = "imports/slow.png")),
            )
        val workspace = mockk<WorkspaceFilePort>()
        every { workspace.readBytes("imports/slow.png") } answers {
            readThread.set(Thread.currentThread())
            requested.countDown()
            check(release.await(10, TimeUnit.SECONDS))
            byteArrayOf()
        }

        try {
            compose.setContent {
                MaterialTheme { CanvasPanel(canvas, workspace, ComposeModalRequester { }, mockk(relaxed = true)) }
            }
            compose.waitUntil(5_000) { requested.count == 0L }
            compose.runOnIdle { uiThread.set(Thread.currentThread()) }

            compose.onNodeWithContentDescription("Pan mode").performClick().assertIsSelected()

            assertNotSame(uiThread.get(), readThread.get())
        } finally {
            release.countDown()
        }

        compose.waitForIdle()
        compose.onNodeWithContentDescription("Pan mode").assertIsSelected()
        io.mockk.verify(exactly = 1) { workspace.readBytes("imports/slow.png") }
    }

    @Test
    fun `canvas mutations remain ordered while the first operation is blocked`() {
        val firstStarted = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val calls = mutableListOf<String>()
        val canvas = mockk<CanvasPort>()
        every { canvas.snapshot() } returns CanvasSnapshot(0, 100, true, figures = emptyList())
        every { canvas.drawRect(1.0, 2.0, 3.0, 4.0, "#fff", null) } answers {
            synchronized(calls) { calls += "rectangle" }
            firstStarted.countDown()
            check(releaseFirst.await(10, TimeUnit.SECONDS))
            CanvasSnapshot(1, 100, true, figures = emptyList())
        }
        every { canvas.drawCircle(5.0, 6.0, 7.0, "#000") } answers {
            synchronized(calls) { calls += "circle" }
            CanvasSnapshot(2, 100, true, figures = emptyList())
        }
        val activity = mockk<ActivityPort>(relaxed = true)
        var session: CanvasPanelSession? = null

        try {
            compose.setContent {
                MaterialTheme {
                    val current = rememberCanvasPanelSession(canvas, activity)
                    session = current
                    CanvasPanel(canvas, mockk(), ComposeModalRequester { }, activity, current)
                }
            }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("Figures: 0").fetchSemanticsNodes().isNotEmpty()
            }
            compose.runOnIdle {
                val current = assertNotNull(session)
                current.mutate { canvas.drawRect(1.0, 2.0, 3.0, 4.0, "#fff", null) }
                current.mutate { canvas.drawCircle(5.0, 6.0, 7.0, "#000") }
            }
            compose.waitUntil(5_000) { firstStarted.count == 0L }

            assertEquals(listOf("rectangle"), synchronized(calls) { calls.toList() })
        } finally {
            releaseFirst.countDown()
        }

        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Figures: 2").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(listOf("rectangle", "circle"), synchronized(calls) { calls.toList() })
    }
}
