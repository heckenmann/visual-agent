package de.heckenmann.visualagent.ui.application

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.ActivityPort
import de.heckenmann.visualagent.protocol.AgentPort
import de.heckenmann.visualagent.protocol.ApplicationPort
import de.heckenmann.visualagent.protocol.CanvasPort
import de.heckenmann.visualagent.protocol.ConversationHistoryPage
import de.heckenmann.visualagent.protocol.ConversationPort
import de.heckenmann.visualagent.protocol.ConversationPreferences
import de.heckenmann.visualagent.protocol.ConversationSuggestionPort
import de.heckenmann.visualagent.protocol.LayoutWindowState
import de.heckenmann.visualagent.protocol.MainAgentMemoryPort
import de.heckenmann.visualagent.protocol.MainAgentMemorySnapshot
import de.heckenmann.visualagent.protocol.ModelDetails
import de.heckenmann.visualagent.protocol.ProviderAdapter
import de.heckenmann.visualagent.protocol.ProviderModel
import de.heckenmann.visualagent.protocol.ProviderPort
import de.heckenmann.visualagent.protocol.ProviderProfile
import de.heckenmann.visualagent.protocol.SettingsPort
import de.heckenmann.visualagent.protocol.SettingsSnapshot
import de.heckenmann.visualagent.protocol.SkillPort
import de.heckenmann.visualagent.protocol.TodoPort
import de.heckenmann.visualagent.protocol.UpdatePort
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import de.heckenmann.visualagent.protocol.WorkspaceLayoutPort
import de.heckenmann.visualagent.protocol.WorkspaceLayoutSnapshot
import de.heckenmann.visualagent.ui.CompletionIdlingResource
import de.heckenmann.visualagent.ui.awaitCompletion
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Verifies that the ready workspace composes every panel through protocol ports. */
class VisualAgentComposeAppProtocolTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `workspace renders all persisted panels without application imports`() {
        val port = protocolPort()
        val allPanels =
            listOf("chat", "todos", "files", "agents", "settings", "canvas", "directories", "about").mapIndexed { index, id ->
                LayoutWindowState(id = id, order = index, visible = true, preferredWidth = 360.0)
            }

        composeTestRule.setContent {
            MaterialTheme {
                VisualAgentComposeApp(
                    deps = ComposeApplicationDependencies(port),
                    onCloseApplication = {},
                    persistedWindows = allPanels,
                )
            }
        }

        composeTestRule.waitForIdle()
        assertEquals(2, composeTestRule.onAllNodesWithText("Conversation").fetchSemanticsNodes().size)
        assertEquals(2, composeTestRule.onAllNodesWithText("Todos").fetchSemanticsNodes().size)
        assertTrue(composeTestRule.onAllNodesWithText("Files").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithText("Subagents").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithText("Settings").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithText("Canvas").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithText("Directory access").fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeTestRule.onAllNodesWithText("About").fetchSemanticsNodes().isNotEmpty())
        val shellBounds = composeTestRule.onNodeWithTag("workspace-shell").getUnclippedBoundsInRoot()
        val contentBounds = composeTestRule.onNodeWithTag("workspace-content-slot").getUnclippedBoundsInRoot()
        assertTrue(contentBounds.left > shellBounds.left)
        assertEquals(shellBounds.right, contentBounds.right)
    }

    @Test
    fun `a narrow workspace collapses rail labels before they can consume the panel viewport`() {
        val port = protocolPort()
        val panels = listOf(LayoutWindowState(id = "chat", order = 0, visible = true, preferredWidth = 480.0))
        composeTestRule.setContent {
            Box(Modifier.size(246.dp, 420.dp)) {
                VisualAgentComposeApp(
                    deps = ComposeApplicationDependencies(port),
                    onCloseApplication = {},
                    persistedWindows = panels,
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Toggle Conversation").assertIsDisplayed()
        val body = composeTestRule.onNodeWithTag("workspace-content-slot").getUnclippedBoundsInRoot()
        assertTrue(body.right - body.left >= 160.dp)
        composeTestRule.onNodeWithTag("workspace-horizontal-scrollbar").assertIsDisplayed()
    }

    @Test
    fun `all workspace panels expose a body control while scrolling across a compact workspace`() {
        val actions =
            linkedMapOf(
                "chat" to "Clear conversation",
                "todos" to "Add todo",
                "files" to "Create folder in current folder",
                "agents" to "Create sub-agent",
                "settings" to "UI scale",
                "canvas" to "Drawing mode: Select",
                "skills" to "Create skill",
                "directories" to "Grant directory access",
                "about" to "Overview",
            )
        val port = protocolPort()
        val panels = actions.keys.mapIndexed { index, id -> LayoutWindowState(id, order = index, visible = true, preferredWidth = 280.0) }
        composeTestRule.setContent {
            Box(Modifier.size(440.dp, 380.dp)) {
                VisualAgentComposeApp(
                    deps = ComposeApplicationDependencies(port),
                    onCloseApplication = {},
                    persistedWindows = panels,
                )
            }
        }

        val horizontalList =
            composeTestRule.onNode(
                hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange),
            )
        for ((index, entry) in actions.entries.withIndex()) {
            horizontalList.performScrollToIndex(index)
            val (panel, action) = entry
            if (panel in listOf("settings", "directories", "about")) {
                composeTestRule.onNodeWithText(action).performScrollTo().assertIsDisplayed()
            } else {
                composeTestRule.onNodeWithContentDescription(action).performScrollTo().assertIsDisplayed()
            }
        }
    }

    @Test
    fun `fit saves only the chosen panel width and a recreated workspace restores it`() {
        val port = protocolPort()
        val initial =
            listOf(LayoutWindowState("chat", preferredWidth = 320.0), LayoutWindowState("todos", order = 1, preferredWidth = 300.0))
        val saved = AtomicReference<List<LayoutWindowState>>(initial)
        val layout = port.layout
        every { layout.applyWindowStates(any(), false) } answers { saved.set(firstArg()) }
        val restored = mutableStateOf<List<LayoutWindowState>?>(null)
        composeTestRule.setContent {
            MaterialTheme {
                Box(Modifier.size(900.dp, 600.dp)) {
                    key(restored.value != null) {
                        VisualAgentComposeApp(ComposeApplicationDependencies(port), {}, restored.value ?: initial)
                    }
                }
            }
        }

        composeTestRule.onNodeWithContentDescription("Fit Conversation panel to workspace width").performClick()
        composeTestRule.waitUntil(10_000) { saved.get().first { it.id == "chat" }.preferredWidth > 320.0 }
        val panel = composeTestRule.onNodeWithTag("workspace-panel-content-chat")
        val fittedWidth = panel.getUnclippedBoundsInRoot().let { it.right - it.left }
        val persisted = saved.get()
        assertEquals(300.0, persisted.first { it.id == "todos" }.preferredWidth)

        composeTestRule.runOnIdle { restored.value = persisted }
        assertEquals(fittedWidth, panel.getUnclippedBoundsInRoot().let { it.right - it.left })
    }

    @Test
    fun `workspace loads the active model context limit for capability warnings`() {
        val modelDetailsLoaded = CompletionIdlingResource("active model details")
        val port =
            protocolPort(
                activeProvider =
                    ProviderProfile(
                        id = "ollama",
                        name = "Ollama",
                        adapter = ProviderAdapter.OLLAMA,
                        baseUrl = "http://localhost:11434",
                        models = listOf(ProviderModel("llama")),
                    ),
                modelDetails = ModelDetails(model = "llama", modifiedAt = "now", contextLimit = 2048),
                onModelDetails = modelDetailsLoaded::complete,
            )

        composeTestRule.awaitCompletion(modelDetailsLoaded) {
            composeTestRule.setContent {
                MaterialTheme {
                    VisualAgentComposeApp(
                        deps = ComposeApplicationDependencies(port),
                        onCloseApplication = {},
                        persistedWindows = emptyList(),
                    )
                }
            }
        }
        assertTrue(composeTestRule.onAllNodesWithText("Context 2048").fetchSemanticsNodes().isNotEmpty())
    }

    private fun protocolPort(
        activeProvider: ProviderProfile? = null,
        modelDetails: ModelDetails = ModelDetails(model = "llama", modifiedAt = ""),
        onModelDetails: () -> Unit = {},
    ): ApplicationPort {
        val conversation = mockk<ConversationPort>(relaxed = true)
        coEvery { conversation.currentHistory() } returns emptyList()
        every { conversation.preferences() } returns ConversationPreferences()
        coEvery { conversation.latest() } returns ConversationHistoryPage(emptyList(), 0, false)
        coEvery { conversation.older(any()) } returns ConversationHistoryPage(emptyList(), 0, false)

        val todos = mockk<TodoPort>(relaxed = true)
        every { todos.list() } returns emptyList()
        every { todos.agents() } returns emptyList()
        every { todos.addListener(any()) } returns AutoCloseable { }
        every { todos.addProgressListener(any()) } returns AutoCloseable { }

        val agents = mockk<AgentPort>(relaxed = true)
        every { agents.list() } returns emptyList()
        every { agents.addExecutionListener(any()) } returns AutoCloseable { }
        every { agents.addChangeListener(any()) } returns AutoCloseable { }
        every { agents.executionSnapshot() } returns
            de.heckenmann.visualagent.protocol
                .AgentExecutionSnapshot(false)

        val providers = mockk<ProviderPort>(relaxed = true)
        every { providers.activeProviderId() } returns "ollama"
        every { providers.activeModelId() } returns "llama"
        every { providers.getProvider("ollama") } returns activeProvider
        coEvery { providers.modelDetails("ollama", "llama") } answers {
            onModelDetails()
            modelDetails
        }
        every { providers.enabledProviders() } returns emptyList()
        every { providers.addChangeListener(any()) } returns AutoCloseable { }

        val settings = mockk<SettingsPort>(relaxed = true)
        every { settings.snapshot() } returns SettingsSnapshot()
        coEvery { settings.snapshotAsync() } returns SettingsSnapshot()
        every { settings.addChangeListener(any()) } returns AutoCloseable { }

        val mainAgentMemory = mockk<MainAgentMemoryPort>(relaxed = true)
        every { mainAgentMemory.snapshot() } returns MainAgentMemorySnapshot("", 0, 12_000, 0)

        val files = mockk<WorkspaceFilePort>(relaxed = true)
        every { files.listFiles() } returns emptyList()
        every { files.workspaceRoot() } returns "workspace"
        every { files.addListener(any()) } returns AutoCloseable { }

        val canvas = mockk<CanvasPort>(relaxed = true)
        every { canvas.snapshot() } returns
            de.heckenmann.visualagent.protocol
                .CanvasSnapshot(0, 100, true, figures = emptyList())
        val layout = mockk<WorkspaceLayoutPort>(relaxed = true)
        every { layout.report() } returns WorkspaceLayoutSnapshot()
        every { layout.addWindowStateListener(any()) } returns AutoCloseable { }
        val activity = mockk<ActivityPort>(relaxed = true)
        every { activity.addToolListener(any()) } returns AutoCloseable { }
        every { activity.addAgentListener(any()) } returns AutoCloseable { }
        val application = mockk<ApplicationPort>()
        every { application.serverTerminalConsent } returns null
        every { application.certificates } returns null
        every { application.conversation } returns conversation
        every { application.conversationSuggestions } returns mockk<ConversationSuggestionPort>(relaxed = true)
        every { application.todos } returns todos
        every { application.agents } returns agents
        every { application.providers } returns providers
        every { application.settings } returns settings
        every { application.openSourceLicenses } returns mockk(relaxed = true)
        every { application.applicationInformation } returns mockk(relaxed = true)
        every { application.updates } returns mockk<UpdatePort>(relaxed = true)
        every { application.skills } returns mockk<SkillPort>(relaxed = true)
        every { application.mainAgentMemory } returns mainAgentMemory
        every { application.workspaceFiles } returns files
        every { application.directoryAccess } returns mockk(relaxed = true)
        every { application.canvas } returns canvas
        every { application.layout } returns layout
        every { application.activity } returns activity
        every { application.lifecycle } returns mockk(relaxed = true)
        return application
    }
}
