package de.heckenmann.visualagent.agent

import de.heckenmann.visualagent.agent.config.AgentToolConfigService
import de.heckenmann.visualagent.agent.config.MainAgentToolSelection
import de.heckenmann.visualagent.agent.tools.ToolRegistry
import de.heckenmann.visualagent.knowledge.PreferenceStore
import de.heckenmann.visualagent.knowledge.SubAgentConfigStore
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.ObjectProvider
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import de.heckenmann.visualagent.agent.tools.api.ToolId as RegistryToolId

class MainAgentToolSelectionTest {
    @Test
    fun `new tool stays off until user selects it and explicit settings survive recreation`() {
        val storage = preferences()
        val selection = MainAgentToolSelection(storage)
        val registered = setOf("system:time", "registered:new")
        assertEquals(setOf("system:time"), selection.selected(registered))

        selection.setSelected("system:time", false)
        selection.setSelected("registered:new", true)

        assertEquals(setOf("registered:new"), MainAgentToolSelection(storage).selected(registered))
        assertEquals(emptySet(), MainAgentToolSelection(storage).selected(setOf("system:time")))
    }

    @Test
    fun `main selection never overrides hard or global policies`() {
        val storage = preferences()
        val registry = mockk<ToolRegistry>()
        every { registry.unavailableTools() } returns emptyMap()
        every { registry.allToolIds() } returns
            setOf(
                "system:time",
                "browser",
                "javascript:execute",
                "security:keystore",
                "workspace:layout",
            ).mapTo(mutableSetOf(), ::RegistryToolId)
        val provider = mockk<ObjectProvider<ToolRegistry>>()
        every { provider.ifAvailable } returns registry
        val config = mockk<SubAgentConfigStore>(relaxed = true)
        val service = AgentToolConfigService(config, storage, provider)
        val blocked = listOf("browser", "security:keystore")
        val previousGlobal = service.disabledToolIds()

        blocked.forEach { id ->
            service.setMainToolSelected(id, true)
            assertTrue(service.mainToolSelected(id))
            assertTrue(service.mainToolRestriction(id) != null)
            assertFalse(ToolId(id) in service.mainAgentTools())
        }

        service.setMainToolSelected("system:time", false)
        service.setMainToolSelected("workspace:layout", true)
        assertEquals(setOf(ToolId("workspace:layout")), service.mainAgentTools())
        assertEquals(previousGlobal, service.disabledToolIds())
        assertFailsWith<IllegalArgumentException> { service.setMainToolSelected("unknown:tool", true) }
        assertFailsWith<IllegalArgumentException> { service.approveMainCertificateTool("javascript:execute") }
        assertTrue(service.canApproveMainCertificateTool("security:keystore"))
        service.approveMainCertificateTool("security:keystore")
        assertTrue(ToolId("security:keystore") in service.mainAgentTools())
        assertFalse(service.canApproveMainCertificateTool("security:keystore"))
        service.setMainToolSelected("security:keystore", false)
        assertFalse(ToolId("security:keystore") in service.mainAgentTools())
    }

    private fun preferences(): PreferenceStore {
        val values = mutableMapOf<String, String>()
        return mockk<PreferenceStore>().also { store ->
            every { store.getPreference(any()) } answers { values[firstArg()] }
            every { store.setPreference(any(), any()) } answers {
                values[firstArg()] = secondArg()
            }
        }
    }
}
