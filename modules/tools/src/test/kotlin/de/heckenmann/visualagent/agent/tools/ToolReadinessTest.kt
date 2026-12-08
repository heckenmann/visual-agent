package de.heckenmann.visualagent.agent.tools

import de.heckenmann.visualagent.agent.tools.api.ToolId
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Covers the distinction between discovery and runtime readiness. */
class ToolReadinessTest {
    @Test
    fun `missing backends are discoverable but never exposed as callable`() {
        val browser = ToolId("browser")
        val search = ToolId("search")
        val registry = ToolRegistry(listOf(BrowserTool(), SearchTool()), ToolEventBus())
        val ids = setOf(browser, search)

        assertEquals(ids, registry.allToolIds())
        assertEquals(ids, registry.toolDefinitions().map { it.id }.toSet())
        assertTrue(registry.toolDefinitions().all { it.description.startsWith("Unavailable:") })
        assertEquals(emptyList(), registry.resolve(ids))
    }

    @Test
    fun `help explains unavailable tools without granting access or callable schemas`() {
        val registry = ToolRegistry(listOf(BrowserTool(), SearchTool()), ToolEventBus())
        val help = ToolHelpTool { registry }
        val context = mapOf("enabledTools" to setOf("browser"))

        val list = help.execute("""{"action":"list"}""", context)
        assertContains(list.content, "Unavailable in this runtime:\n- browser: No browser backend is configured.")
        assertFalse(list.content.contains("search"))
        assertFalse(help.execute("""{"action":"show","name":"browser"}""", context).success)
        assertFalse(help.execute("""{"action":"call","name":"browser","arguments":{}}""", context).success)
    }
}
