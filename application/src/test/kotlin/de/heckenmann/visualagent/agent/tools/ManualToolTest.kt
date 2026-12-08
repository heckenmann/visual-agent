package de.heckenmann.visualagent.agent.tools

import io.mockk.mockk
import org.junit.jupiter.api.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Unit tests for the built-in manual tool.
 */
class ManualToolTest {
    @Test
    fun `manual explains missing runtime without advertising a function schema`() {
        val manual = ManualTool(listOf(BrowserTool()))
        val page = manual.execute("""{"action":"show","topic":"browser"}""", mapOf("enabledTools" to setOf("browser")))
        assertTrue(page.success)
        assertContains(page.content, "Unavailable: No browser backend is configured.")
        assertFalse(page.content.contains("Input Schema"))
    }

    @Test
    fun `todo manual and tool help share details not sent in the normal description`() {
        val todo = TodosTool(mockk())
        val manual = ManualTool(listOf(todo))
        val registry = ToolRegistry(listOf(todo), ToolEventBus())
        val help = ToolHelpTool { registry }
        val context = mapOf("enabledTools" to setOf("todos"))
        val page = manual.execute("""{"action":"show","topic":"todos"}""", context)
        val detail = help.execute("""{"action":"show","name":"todos"}""", context)

        assertTrue(todo.definition.description.length < 220)
        assertContains(todo.definition.description, "read-only")
        for (result in listOf(page, detail)) {
            assertTrue(result.success)
            assertContains(result.content, "SOURCE_QUOTE")
            assertContains(result.content, "nextOffset")
        }
    }

    /**
     * Ensures that markdown documentation can be retrieved for the model.
     */
    @Test
    fun `show markdown returns markdown format reference`() {
        val tool = ManualTool()

        val result = tool.execute("""{"action":"show","topic":"markdown"}""")

        assertTrue(result.success)
        assertEquals("manual", result.toolId)
        assertTrue(result.content.contains("Markdown Quick Reference"))
        assertTrue(result.content.contains("CommonMark"))
        assertTrue(result.content.contains("```kotlin"))
        assertTrue(result.content.contains("Conversation Image Sources"))
        assertTrue(result.content.contains("![diagram](workspace:generated/diagram.png)"))
        assertTrue(result.content.contains("visual-agent-file://<root-id>/generated/diagram.png"))
    }

    /**
     * Ensures unknown manual topics return a structured error.
     */
    @Test
    fun `unknown topic returns failure with available topics`() {
        val tool = ManualTool()

        val result = tool.execute("""{"action":"show","topic":"does-not-exist"}""")

        assertTrue(!result.success)
        assertEquals("manual", result.toolId)
        assertTrue(result.error?.contains("Available topics") == true)
    }
}
