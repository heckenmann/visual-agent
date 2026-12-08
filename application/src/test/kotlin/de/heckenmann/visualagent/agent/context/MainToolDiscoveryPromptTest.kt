package de.heckenmann.visualagent.agent.context

import de.heckenmann.visualagent.agent.ToolId
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MainToolDiscoveryPromptTest {
    @Test
    fun `each tool has its own main flag and list of eligible sub-agents`() {
        val catalog = ids("workspace:file", "system:time", "terminal")
        val workers =
            mapOf(
                ToolId("workspace:file") to listOf("bravo", "alpha", "alpha"),
                ToolId("system:time") to listOf("bravo"),
                ToolId("not-registered") to listOf("unrelated"),
            )
        val prompt = MainToolDiscoveryPrompt.compose(catalog, ids("workspace:file"), workers)

        assertTrue("1=\"alpha\", 2=\"bravo\"" in prompt, prompt)
        assertTrue("workspace:file [+] [1,2]" in prompt, prompt)
        assertTrue("system:time [-] [2]" in prompt, prompt)
        assertTrue("terminal [-] []" in prompt, prompt)
        assertFalse("unrelated" in prompt)
    }

    @Test
    fun `registered tools occur exactly once with independent main and worker access`() {
        val registry = ids("neither", "worker-only", "main-only", "both")
        val workers = mapOf(ToolId("both") to listOf("worker"), ToolId("worker-only") to listOf("worker"))
        val prompt = MainToolDiscoveryPrompt.compose(registry, ids("both", "main-only", "not-registered"), workers)

        assertEquals(
            listOf(
                "- both [+] [1]",
                "- main-only [+] []",
                "- neither [-] []",
                "- worker-only [-] [1]",
            ),
            prompt.lineSequence().filter { it.startsWith("- ") }.toList(),
        )
        assertFalse("not-registered" in prompt)
        assertTrue("Only supplied native schemas authorize direct calls" in prompt)
    }

    @Test
    fun `a model without tools can still see the complete inventory`() {
        val prompt = MainToolDiscoveryPrompt.compose(ids("b", "a"), emptySet(), mapOf(ToolId("b") to listOf("worker")))

        assertTrue("- b [-] [1]" in prompt)
        assertTrue("- a [-] []" in prompt)
        assertFalse(prompt.lineSequence().any { it.startsWith("- ") && " [+] " in it })
        assertFalse("use agent capability details" in prompt.lowercase())
        assertFalse("describe action" in prompt)
    }

    @Test
    fun `catalog directs models only to discovery tools they can call`() {
        val registry = ids("workspace:file", "tool:help", "agent:show")
        val workers = mapOf(ToolId("workspace:file") to listOf("worker"))
        val helpOnly =
            MainToolDiscoveryPrompt.compose(
                registry,
                ids("tool:help"),
                workers,
            ) { error("Descriptions are available on demand") }
        val agentDetailsOnly = MainToolDiscoveryPrompt.compose(registry, ids("agent:show"), workers)

        assertTrue("describe action" in helpOnly)
        assertTrue("use tool_help show or call" in helpOnly)
        assertFalse("use agent capability details" in helpOnly.lowercase())
        assertTrue("use agent capability details" in agentDetailsOnly.lowercase())
        assertFalse("describe action" in agentDetailsOnly)
        assertFalse("use tool_help show or call" in agentDetailsOnly)
    }

    @Test
    fun `missing backend stays visible with reason but no access flags`() {
        val browser = ToolId("browser")
        val prompt =
            MainToolDiscoveryPrompt.compose(
                registered = ids("tool:help", "browser"),
                main = ids("tool:help", "browser"),
                workersByTool = mapOf(browser to listOf("worker")),
                unavailable = mapOf(browser to "No browser backend is configured."),
            )
        assertTrue("- browser [-] []: Unavailable: No browser backend is configured." in prompt)
        assertFalse("worker" in prompt)
    }

    private fun ids(vararg names: String): Set<ToolId> = names.map(::ToolId).toSet()
}
