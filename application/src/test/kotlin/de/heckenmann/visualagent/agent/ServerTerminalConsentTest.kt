package de.heckenmann.visualagent.agent

import de.heckenmann.visualagent.agent.config.AgentToolConfigService
import de.heckenmann.visualagent.agent.tools.TerminalHost
import de.heckenmann.visualagent.agent.tools.TerminalSandboxExecution
import de.heckenmann.visualagent.agent.tools.TerminalSandboxRequest
import de.heckenmann.visualagent.knowledge.PreferenceStore
import de.heckenmann.visualagent.workspace.DirectoryGrantService
import de.heckenmann.visualagent.workspace.ServerTerminalDirectories
import de.heckenmann.visualagent.workspace.ServerTerminalDirectory
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerTerminalConsentTest {
    @Test
    fun `unavailable sandbox cannot turn on consent`() {
        val preferences = mockk<PreferenceStore>()
        every { preferences.getPreference(any()) } returns null
        val backend = mockk<LinuxServerTerminalBackend>()
        every { backend.supportsPlatform() } returns false
        val grants = mockk<DirectoryGrantService>()
        every { grants.listGrants() } returns emptyList()
        val administration = LocalServerTerminalAdministration(ServerTerminalConsent(preferences), grants, backend)

        assertFalse(administration.snapshot().canEnable)
        assertFailsWith<IllegalStateException> { administration.setEnabled(true) }
        assertFalse(administration.snapshot().enabled)
        verify(exactly = 0) { preferences.setPreference(any(), any()) }
    }

    @Test
    fun `changing a directory grant stops its executions before saving`() {
        val preferences = mockk<PreferenceStore>()
        every { preferences.getPreference(any()) } returns "true"
        val consent = ServerTerminalConsent(preferences)
        val affected = mockk<TerminalSandboxExecution>(relaxUnitFun = true)
        val otherGrant = mockk<TerminalSandboxExecution>(relaxUnitFun = true)
        val workspace = mockk<TerminalSandboxExecution>(relaxUnitFun = true)
        val save = mockk<() -> String>()
        every { save() } returns "saved"
        assertNotNull(consent.launch("project") { affected })
        assertNotNull(consent.launch("other") { otherGrant })
        assertNotNull(consent.launch(null) { workspace })

        assertEquals("saved", consent.changeGrant("project", save))

        verifyOrder {
            affected.cancel()
            save().let {}
        }
        verify(exactly = 0) { otherGrant.cancel() }
        verify(exactly = 0) { workspace.cancel() }
    }

    @Test
    fun `dedicated terminal consent takes precedence over legacy tool preferences and survives service recreation`() {
        val values = mutableMapOf("tools.disabled.global" to "terminal\nsystem:time")
        val preferences = mockk<PreferenceStore>()
        every { preferences.getPreference(any()) } answers { values[firstArg<String>()] }
        every { preferences.setPreference(any(), any()) } answers {
            values[firstArg<String>()] = secondArg<String>()
        }

        val consent = ServerTerminalConsent(preferences)
        val platform = mockk<LinuxServerTerminalBackend>()
        val grants = mockk<DirectoryGrantService>()
        every { platform.supportsPlatform() } returns true
        every { grants.listGrants() } returns emptyList()
        val administration = LocalServerTerminalAdministration(consent, grants, platform)
        val config = AgentToolConfigService(mockk(relaxed = true), preferences, terminalConsent = consent)
        val terminal = ToolId("terminal")
        val execution = mockk<TerminalSandboxExecution>(relaxUnitFun = true)
        val directories = mockk<ServerTerminalDirectories>()
        every { directories.resolve(any()) } returns mockk<ServerTerminalDirectory>()
        val router = TerminalExecutionRouter(consent, directories, ServerTerminalBackend { _, _, _ -> execution })
        val request = TerminalSandboxRequest(TerminalHost.SERVER, "pwd", null, null)
        assertFalse(consent.isEnabled())
        assertNull(router.launch(request, emptyMap()))

        assertTrue(administration.snapshot().canEnable)
        assertFalse(terminal in config.mainAgentTools())
        assertTrue(administration.setEnabled(true).enabled)
        assertTrue(terminal in config.mainAgentTools())
        assertFalse(config.isToolGloballyEnabled("system:time"))
        assertTrue(ServerTerminalConsent(preferences).isEnabled())
        assertNotNull(router.launch(request, emptyMap()))
        assertNull(router.launch(request.copy(target = TerminalHost.CLIENT), emptyMap()))

        assertFalse(administration.setEnabled(false).enabled)
        assertFalse(terminal in config.mainAgentTools())
        verify(exactly = 1) { execution.cancel() }
        assertFalse(ServerTerminalConsent(preferences).isEnabled())
        assertNull(router.launch(request, emptyMap()))
    }
}
