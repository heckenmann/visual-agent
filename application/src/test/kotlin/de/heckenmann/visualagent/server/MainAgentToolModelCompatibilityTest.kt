package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.agent.AgentManager
import de.heckenmann.visualagent.agent.config.AgentToolConfigService
import de.heckenmann.visualagent.agent.provider.ProviderCatalogService
import de.heckenmann.visualagent.agent.tools.ToolRegistry
import de.heckenmann.visualagent.agent.tools.api.ToolDefinition
import de.heckenmann.visualagent.agent.tools.api.ToolId
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Covers the Settings distinction between saved selection and current model capability. */
class MainAgentToolModelCompatibilityTest {
    @Test
    fun `model without tool calling shows a restriction without clearing the selection`() {
        val tools = mockk<ToolRegistry>()
        every { tools.toolDefinitions() } returns listOf(ToolDefinition(ToolId("manual"), "manual", "Displays help", "{}"))
        val model = mockk<ProviderCatalogService>()
        every { model.activeModelSupportsToolCalling() } returnsMany listOf(false, true)
        val manager = mockk<AgentManager>()
        every { manager.providerCatalog } returns model
        val config = mockk<AgentToolConfigService>()
        every { config.mainToolSelected("manual") } returns true
        every { config.mainToolRestriction("manual") } returns null
        every { config.canApproveMainCertificateTool("manual") } returns false
        val settings = SpringAgentPort(manager, config, tools, mockk())

        val unavailable = settings.mainAgentTools().single()
        assertTrue(unavailable.selected)
        assertEquals("The active model does not support tool calls.", unavailable.restriction)
        val available = settings.mainAgentTools().single()
        assertTrue(available.selected)
        assertNull(available.restriction)
    }
}
