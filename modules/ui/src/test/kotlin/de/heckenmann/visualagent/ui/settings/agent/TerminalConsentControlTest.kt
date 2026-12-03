package de.heckenmann.visualagent.ui.settings.agent

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.heckenmann.visualagent.protocol.TerminalConsentPort
import de.heckenmann.visualagent.protocol.TerminalConsentSnapshot
import de.heckenmann.visualagent.ui.modal.ComposeModal
import de.heckenmann.visualagent.ui.modal.ComposeModalHost
import de.heckenmann.visualagent.ui.modal.ComposeModalRequester
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.assertEquals

class TerminalConsentControlTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `terminal switch stays off when the sandbox is unavailable`() {
        val changes = mutableListOf<Boolean>()
        setModalContent { requester ->
            TerminalConsentControl("server", "Server account", emptyList(), false, false, false, null, requester) {
                changes.add(it)
            }
        }

        compose.onNodeWithContentDescription("Allow terminal on server").assertIsOff().assertIsNotEnabled()
        compose.onNodeWithText("Terminal commands cannot be enabled on this server.").assertIsDisplayed()
        compose.onNodeWithText("Enable terminal").assertDoesNotExist()
        compose.runOnIdle { assertEquals(emptyList(), changes) }
    }

    @Test
    fun `terminal activation requires fresh acceptance of the risks`() {
        val changes = mutableListOf<Boolean>()
        setModalContent { requester ->
            TerminalConsentControl("server", "Server account", emptyList(), false, true, false, null, requester) {
                changes.add(it)
            }
        }

        fun openDialog() = compose.onNodeWithContentDescription("Allow terminal on server").performClick()
        val confirm = compose.onNodeWithText("Enable terminal")
        val acceptance = compose.onNodeWithText("I understand and accept the risks.")

        openDialog()
        confirm.assertIsNotEnabled()
        acceptance.performClick()
        compose.onNodeWithText("Cancel").performClick()

        openDialog()
        confirm.assertIsNotEnabled()
        acceptance.performClick()
        confirm.performClick()

        compose.runOnIdle { assertEquals(listOf(true), changes) }
    }

    @Test
    fun `settings reflect saved consent and recover from a failed opt in`() {
        val changes = CopyOnWriteArrayList<Boolean>()
        val savedConsent = AtomicBoolean(false)
        val failFirst = AtomicBoolean(true)
        val port =
            object : TerminalConsentPort {
                override fun snapshot() = TerminalConsentSnapshot(savedConsent.get(), true, "Server account", listOf("Project (read only)"))

                override fun setEnabled(enabled: Boolean): TerminalConsentSnapshot {
                    changes.add(enabled)
                    check(!failFirst.getAndSet(false)) { "Temporary save failure" }
                    savedConsent.set(enabled)
                    return snapshot()
                }
            }

        setModalContent { requester ->
            TerminalConsentSettings("server", port, requester)
        }

        val switch = compose.onNodeWithContentDescription("Allow terminal on server")

        fun waitForSwitch(state: ToggleableState) {
            val matcher =
                hasContentDescription("Allow terminal on server") and
                    SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, state) and isEnabled()
            compose.waitUntil(timeoutMillis = 5_000) {
                compose.onAllNodes(matcher).fetchSemanticsNodes().size == 1
            }
        }

        fun confirmEnable() {
            switch.performClick()
            compose.onNodeWithText("Project (read only)").assertIsDisplayed()
            compose.onNodeWithText("I understand and accept the risks.").performClick()
            compose.onNodeWithText("Enable terminal").performClick()
        }

        waitForSwitch(ToggleableState.Off)
        confirmEnable()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Operation failed").fetchSemanticsNodes().isNotEmpty()
        }
        waitForSwitch(ToggleableState.Off)
        assertEquals(listOf(true), changes.toList())

        confirmEnable()
        waitForSwitch(ToggleableState.On)
        compose.onNodeWithText("Operation failed").assertDoesNotExist()
        switch.performClick()
        waitForSwitch(ToggleableState.Off)
        compose.onNodeWithText("Enable terminal").assertDoesNotExist()
        assertEquals(listOf(true, true, false), changes.toList())
    }

    private fun setModalContent(content: @Composable (ComposeModalRequester) -> Unit) {
        compose.setContent {
            var modal by remember { mutableStateOf<ComposeModal?>(null) }
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    content(ComposeModalRequester { modal = it })
                    ComposeModalHost(modal, onDismiss = { modal = null })
                }
            }
        }
    }
}
