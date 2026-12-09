package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.ApplicationPort
import de.heckenmann.visualagent.protocol.CertificateTrustPort
import de.heckenmann.visualagent.protocol.ClientDirectoryCapabilityRegistration
import de.heckenmann.visualagent.protocol.ClientDirectoryGrantAdministrationPort
import de.heckenmann.visualagent.protocol.DirectoryAccessMode
import de.heckenmann.visualagent.protocol.DirectoryGrantAdministrationPort
import de.heckenmann.visualagent.protocol.DirectoryGrantOrigin
import de.heckenmann.visualagent.protocol.DirectoryGrantView
import de.heckenmann.visualagent.protocol.TerminalConsentPort
import de.heckenmann.visualagent.protocol.TerminalConsentSnapshot
import de.heckenmann.visualagent.protocol.TrustedCertificate
import de.heckenmann.visualagent.server.GrpcDesktopAdministrationService
import de.heckenmann.visualagent.server.GrpcDesktopDirectoryGrantAdministrationService
import de.heckenmann.visualagent.server.VisualAgentGrpcServer
import de.heckenmann.visualagent.server.VisualAgentGrpcSessionService
import io.grpc.StatusRuntimeException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

/** Checks that direct-user administration is transported without changing any real grants or credentials. */
class GrpcDesktopAdministrationClientTest {
    @Test
    fun `terminal certificates and directory actions cross the local channel`() =
        runBlocking {
            val terminal = mockk<TerminalConsentPort>()
            val certificates = mockk<CertificateTrustPort>()
            val capabilities = mockk<ClientDirectoryGrantAdministrationPort>(relaxed = true)
            val grants = mockk<DirectoryGrantAdministrationPort>()
            val serverApplication = mockk<ApplicationPort>()
            every { serverApplication.serverTerminalConsent } returns terminal
            every { serverApplication.certificates } returns certificates
            val consent = TerminalConsentSnapshot(false, true, "Fixture", emptyList())
            val cert = TrustedCertificate("ca", "fixture", "fixture", "before", "after", "fingerprint")
            val registration = ClientDirectoryCapabilityRegistration("grant", "fixture", "opaque")
            val grant =
                DirectoryGrantView(
                    "grant",
                    "Folder",
                    DirectoryGrantOrigin.CLIENT,
                    "Desktop",
                    DirectoryAccessMode.READ_ONLY,
                    null,
                    true,
                    null,
                )
            every { terminal.snapshot() } returns consent
            every { terminal.setEnabled(true) } returns consent.copy(enabled = true)
            every { certificates.removeCertificate("ca", "fingerprint") } returns true
            every { certificates.list() } returns listOf(cert)
            every { capabilities.prepareDirectoryGrant("/fixture", DirectoryAccessMode.READ_ONLY) } returns registration
            every { grants.addClientGrant(registration, "Folder", DirectoryAccessMode.READ_ONLY) } returns grant

            VisualAgentGrpcServer(
                sessionService = VisualAgentGrpcSessionService(mockk()),
                inProcessName = UUID.randomUUID().toString(),
                port = 0,
                certificateChain = "",
                privateKey = "",
                desktopServices =
                    listOf(
                        GrpcDesktopAdministrationService(serverApplication),
                        GrpcDesktopDirectoryGrantAdministrationService(grants, mockk(), mockk(), capabilities),
                    ),
            ).use { server ->
                server.start()
                val ui =
                    LocalApplicationConnection(server.inProcessServerName()).use {
                        it.awaitReady()
                        val application = it.application
                        val terminalPort = assertNotNull(application.serverTerminalConsent)
                        val certificatePort = assertNotNull(application.certificates)
                        assertEquals(consent, terminalPort.snapshot())
                        assertEquals(consent.copy(enabled = true), terminalPort.setEnabled(true))
                        assertEquals(listOf(cert), certificatePort.list())
                        assertEquals(true, certificatePort.removeCertificate("ca", "fingerprint"))
                        val pending = it.clientDirectoryAccess.prepareDirectoryGrant("/fixture", DirectoryAccessMode.READ_ONLY)
                        assertEquals(registration, pending)
                        assertEquals(grant, application.directoryAccess.addClientGrant(pending, "Folder", DirectoryAccessMode.READ_ONLY))
                        it.clientDirectoryAccess.revokeDirectoryGrant(pending.grantId)
                        application
                    }
                assertFailsWith<StatusRuntimeException> { ui.certificates!!.removeCertificate("ca", "fingerprint") }
                verify(exactly = 1) { certificates.removeCertificate("ca", "fingerprint") }
                verify(exactly = 1) { capabilities.revokeDirectoryGrant("grant") }
            }
        }
}
