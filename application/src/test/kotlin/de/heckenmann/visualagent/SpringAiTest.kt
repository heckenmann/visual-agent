package de.heckenmann.visualagent.agent

import de.heckenmann.visualagent.agent.tools.SpringAiToolCallbacksAdapter
import de.heckenmann.visualagent.agent.tools.ToolHelpTool
import de.heckenmann.visualagent.agent.tools.ToolRegistry
import de.heckenmann.visualagent.config.AppConfigBean
import de.heckenmann.visualagent.config.AppConfigPersistenceBinder
import de.heckenmann.visualagent.knowledge.PreferenceStore
import de.heckenmann.visualagent.protocol.SettingsPort
import de.heckenmann.visualagent.protocol.SettingsSection
import de.heckenmann.visualagent.workspace.WorkspaceFileService
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Test
import org.springframework.ai.chat.model.ChatModel
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@SpringBootTest(properties = ["visual-agent.ui.enabled=false", "visual-agent.db.path=jdbc:h2:mem:test"])
class SpringAiTest {
    @Autowired
    private lateinit var chatModel: ChatModel

    @Autowired
    private lateinit var settings: SettingsPort

    @Autowired
    private lateinit var preferences: PreferenceStore

    @Autowired
    private lateinit var workspaceFiles: WorkspaceFileService

    @Autowired
    private lateinit var toolRegistry: ToolRegistry

    @Autowired
    private lateinit var toolHelp: ToolHelpTool

    @Test
    fun `every built-in tool uses the shared annotated input contract`() {
        val definitions = toolRegistry.toolDefinitions()
        val nonAnnotated = definitions.filterNot { it.usesAnnotatedInput }.map { it.name }
        assertTrue(definitions.isNotEmpty())
        assertEquals(emptyList(), nonAnnotated)
        for (definition in definitions) {
            val schema = Json.parseToJsonElement(definition.inputSchema).jsonObject
            assertEquals("object", schema.getValue("type").jsonPrimitive.content, definition.name)
            val properties = schema.getValue("properties").jsonObject
            assertTrue(schema["required"]?.jsonArray.orEmpty().all { it.jsonPrimitive.content in properties }, definition.name)
        }
    }

    @Test
    fun `native and on-demand model paths expose the same actionable schema`() {
        val ids = setOf("history", "manual", "agent:create", "browser", "search")
        val enabled = ids.map(::ToolId).toSet()
        val callbacks = SpringAiToolCallbacksAdapter(toolRegistry).functionCallbacks(enabled).associateBy { it.toolDefinition.name() }
        assertEquals(setOf("history", "manual", "agent_create"), callbacks.keys)

        val native = callbacks.getValue("history").toolDefinition.inputSchema()
        val report = toolHelp.execute("""{"action":"show","name":"history"}""", mapOf("enabledTools" to ids))
        assertTrue(report.success)
        assertEquals(Json.parseToJsonElement(native), Json.parseToJsonElement(report.content.substringAfter("Input schema:\n")))
        val properties =
            Json
                .parseToJsonElement(native)
                .jsonObject
                .getValue("properties")
                .jsonObject
        val action = properties.getValue("action").jsonObject
        assertEquals(
            setOf("load", "search"),
            action
                .getValue("enum")
                .jsonArray
                .map { it.jsonPrimitive.content }
                .toSet(),
        )
        val query =
            properties
                .getValue("query")
                .jsonObject
                .getValue("description")
                .jsonPrimitive.content
        assertTrue(query.contains("required for search"))
        val create = Json.parseToJsonElement(callbacks.getValue("agent_create").toolDefinition.inputSchema()).jsonObject
        assertEquals(
            setOf("name", "role"),
            create
                .getValue("required")
                .jsonArray
                .map { it.jsonPrimitive.content }
                .toSet(),
        )

        val capabilities =
            create
                .getValue("properties")
                .jsonObject
                .getValue("enabledCapabilities")
                .jsonObject
                .getValue("items")
                .jsonObject
                .getValue("enum")
                .jsonArray
                .map { it.jsonPrimitive.content }
                .toSet()
        assertTrue(capabilities.containsAll(setOf("CHAT", "TOOLS", "VISION")))
        val result = callbacks.getValue("manual").call("""{"action":"show","topic":"markdown"}""")
        assertTrue(
            Json
                .parseToJsonElement(result)
                .jsonObject
                .getValue("success")
                .jsonPrimitive.content == "true",
        )
    }

    @Test
    fun contextLoads() {
        assertNotNull(chatModel)
    }

    @Test
    fun `settings save persists conversation settings in the database`() {
        val original = settings.snapshot()
        val changed =
            original.copy(
                userModelInstruction = "Persisted integration test value",
                contextLength = 8192,
                loadLimit = 125,
                maxParallelSubAgents = 7,
                queueFlushMode = "ALL",
                maxAgentTurns = 31,
            )

        try {
            settings.save(changed)

            assertEquals(
                changed.userModelInstruction,
                preferences.getPreference(AppConfigBean.KEY_SESSION_USER_MODEL_INSTRUCTION),
            )
            assertEquals(changed.contextLength.toString(), preferences.getPreference(AppConfigBean.KEY_SESSION_CONTEXT_LENGTH))
            assertEquals(changed.loadLimit.toString(), preferences.getPreference(AppConfigBean.KEY_SESSION_LOAD_LIMIT))
            assertEquals(
                changed.maxParallelSubAgents.toString(),
                preferences.getPreference(AppConfigBean.KEY_SESSION_MAX_PARALLEL_SUB_AGENTS),
            )
            assertEquals(changed.queueFlushMode, preferences.getPreference(AppConfigBean.KEY_SESSION_QUEUE_FLUSH_MODE))
            assertEquals("31", preferences.getPreference(AppConfigBean.KEY_MAX_AGENT_TURNS))
        } finally {
            settings.save(original)
        }
    }

    @Test
    fun `conversation turn limit defaults to 20 and reloads from the server database`() {
        val original = settings.snapshot()
        assertEquals(20, original.maxAgentTurns)

        try {
            settings.saveSection(SettingsSection.CONVERSATION, original.copy(maxAgentTurns = 37))
            assertEquals(37, settings.snapshot().maxAgentTurns)
            assertEquals("37", preferences.getPreference(AppConfigBean.KEY_MAX_AGENT_TURNS))

            val restored = AppConfigBean(preferences)
            AppConfigPersistenceBinder(preferences, restored, "jdbc:h2:mem:test").bind()
            assertEquals(37, restored.maxAgentTurns)

            assertFailsWith<IllegalArgumentException> {
                settings.saveSection(SettingsSection.CONVERSATION, original.copy(maxAgentTurns = 0))
            }
            assertEquals(37, settings.snapshot().maxAgentTurns)
        } finally {
            settings.saveSection(SettingsSection.CONVERSATION, original)
        }
    }

    @Test
    fun `workspace delete operations reach their implementation with the reactive transaction manager`() {
        assertFalse(workspaceFiles.deleteFile("missing-workspace-file"))
        assertFailsWith<IllegalArgumentException> { workspaceFiles.deleteDirectory("", recursive = true) }
    }
}
