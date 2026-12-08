package de.heckenmann.visualagent.agent.tools

import de.heckenmann.visualagent.agent.AgentConfig
import de.heckenmann.visualagent.agent.AgentManager
import de.heckenmann.visualagent.agent.SubAgent
import de.heckenmann.visualagent.agent.ToolId
import de.heckenmann.visualagent.agent.config.AgentToolConfigService
import de.heckenmann.visualagent.agent.config.catalogWorkers
import de.heckenmann.visualagent.knowledge.SubAgentConfigStore
import de.heckenmann.visualagent.task.TaskModelCapabilities
import io.mockk.every
import io.mockk.mockk
import org.springframework.beans.factory.ObjectProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import de.heckenmann.visualagent.agent.tools.api.ToolId as RegistryToolId

/** Covers the catalog's handoff to the per-agent discovery tools. */
class AgentCatalogCapabilityTest {
    @Test
    fun `agent discovery reports effective tools without losing the configured tools`() {
        val config = AgentConfig(tools = listOf("system:time", "browser", "missing-tool"))
        val capable = SubAgent(id = "capable", name = "Capable", role = "Research", config = config)
        val incapable = SubAgent(id = "incapable", name = "Text only", role = "Research", config = config)
        val capabilities = mockk<TaskModelCapabilities>()
        every { capabilities.supportsTools(capable) } returns true
        every { capabilities.supportsTools(incapable) } returns false
        val registry = mockk<ToolRegistry>()
        every { registry.allToolIds() } returns setOf(RegistryToolId("system:time"), RegistryToolId("browser"))
        every { registry.unavailableTools() } returns mapOf(RegistryToolId("browser") to "No browser backend.")
        val registryProvider = mockk<ObjectProvider<ToolRegistry>>()
        every { registryProvider.ifAvailable } returns registry
        val tools =
            AgentToolConfigService(
                mockk<SubAgentConfigStore>(relaxed = true),
                registry = registryProvider,
                modelCapabilities = capabilities,
            )
        val manager = mockk<AgentManager>()
        every { manager.getSubAgents() } returns listOf(capable, incapable)
        every { manager.getSubAgent(capable.id) } returns capable
        every { manager.getSubAgent(incapable.id) } returns incapable
        every { manager.getSubAgentJobQueueSnapshot() } returns mockk(relaxed = true)
        val adapter = AgentToolPortAdapter(manager, tools, mockk(relaxed = true))

        val result = AgentListTool(adapter).execute("{}")
        val capableLine = result.content.lineSequence().single { it.startsWith("- capable |") }
        val incapableLine = result.content.lineSequence().single { it.startsWith("- incapable |") }

        assertTrue("tools=[system_time]" in capableLine, capableLine)
        assertTrue("tools=[]" in incapableLine, incapableLine)
        assertEquals(config.tools, adapter.get(incapable.id)?.config?.tools)
        assertEquals(
            mapOf(ToolId("system:time") to listOf(capable.id)),
            tools.catalogWorkers(listOf(capable, incapable), setOf(ToolId("system:time"), ToolId("browser"))),
        )
    }
}
