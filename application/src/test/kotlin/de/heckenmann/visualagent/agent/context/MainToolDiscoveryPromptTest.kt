package de.heckenmann.visualagent.agent.context

import de.heckenmann.visualagent.agent.ToolId
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MainToolDiscoveryPromptTest {
    @Test
    fun `registered tools occur exactly once with independent main and worker access`() {
        val registry = ids("neither", "worker-only", "main-only", "both")
        val prompt = MainToolDiscoveryPrompt.compose(registry, ids("both", "main-only", "not-registered"), ids("both", "worker-only"))

        assertEquals(
            listOf(
                "main=true subagent=true: both",
                "main=true subagent=false: main-only",
                "main=false subagent=true: worker-only",
                "main=false subagent=false: neither",
            ),
            prompt.lineSequence().filter { it.startsWith("main=") }.toList(),
        )
        assertFalse("not-registered" in prompt)
        assertTrue("Only supplied native schemas authorize direct calls" in prompt)
    }

    @Test
    fun `a model without tools can still see the complete inventory`() {
        val prompt = MainToolDiscoveryPrompt.compose(ids("b", "a"), emptySet(), ids("b"))

        assertTrue("main=false subagent=true: b" in prompt)
        assertTrue("main=false subagent=false: a" in prompt)
        assertFalse("main=true" in prompt)
    }

    private fun ids(vararg names: String): Set<ToolId> = names.map(::ToolId).toSet()
}
