package de.heckenmann.visualagent.agent

import de.heckenmann.visualagent.agent.config.AgentToolConfigService
import de.heckenmann.visualagent.agent.config.catalogWorkers
import de.heckenmann.visualagent.knowledge.PreferenceStore
import de.heckenmann.visualagent.knowledge.SubAgentConfigStore
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Covers bounded preference reads without caching permission changes across requests. */
class ToolAvailabilitySnapshotTest {
    @Test
    fun `main tool selection reads the disabled list once and observes later changes`() {
        val preferences = mockk<PreferenceStore>(relaxed = true)
        var disabled = "workspace:file"
        every { preferences.getPreference(any()) } returns "true"
        every { preferences.getPreference("tools.disabled.global") } answers { disabled }
        val service = AgentToolConfigService(mockk<SubAgentConfigStore>(relaxed = true), preferences)
        clearMocks(preferences, answers = false)

        assertFalse(ToolId("workspace:file") in service.mainAgentTools())
        verify(exactly = 1) { preferences.getPreference("tools.disabled.global") }

        disabled = ""
        assertTrue(ToolId("workspace:file") in service.mainAgentTools())
        assertTrue(service.isToolGloballyEnabled("workspace:file"))
        verify(exactly = 3) { preferences.getPreference("tools.disabled.global") }
    }

    @Test
    fun `main and worker catalog share a request snapshot while new checks see revocation`() {
        val preferences = mockk<PreferenceStore>(relaxed = true)
        var disabled = ""
        every { preferences.getPreference(any()) } returns "true"
        every { preferences.getPreference("tools.disabled.global") } answers { disabled }
        val service = AgentToolConfigService(mockk<SubAgentConfigStore>(relaxed = true), preferences)
        val access = service.toolAvailability()
        val file = ToolId("workspace:file")
        val worker = SubAgent("worker", "Worker", "Research", config = AgentConfig(tools = listOf(file.value)))

        assertTrue(file in service.mainAgentTools(access))
        disabled = file.value
        assertEquals(mapOf(file to listOf("worker")), service.catalogWorkers(listOf(worker), setOf(file), access))
        verify(exactly = 1) { preferences.getPreference("tools.disabled.global") }

        assertFalse(service.isToolGloballyEnabled(file.value))
        assertTrue(service.catalogWorkers(listOf(worker), setOf(file)).isEmpty())
    }
}
