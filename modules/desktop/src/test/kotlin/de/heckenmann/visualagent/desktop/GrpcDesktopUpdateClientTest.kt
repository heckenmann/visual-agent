package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.StagedUpdate
import de.heckenmann.visualagent.protocol.UpdateAsset
import de.heckenmann.visualagent.protocol.UpdateDownloadResult
import de.heckenmann.visualagent.protocol.UpdateInstallResult
import de.heckenmann.visualagent.protocol.UpdatePort
import de.heckenmann.visualagent.protocol.UpdateRequest
import de.heckenmann.visualagent.protocol.UpdateStatus
import de.heckenmann.visualagent.server.GrpcDesktopUpdateService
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

/** Verifies that update selection and explicit install requests stay on the local channel. */
class GrpcDesktopUpdateClientTest {
    @Test
    fun `update client preserves selected assets without falling back after disconnect`() =
        runBlocking {
            val updates = mockk<UpdatePort>()
            val request = UpdateRequest(true, "dmg", "v1.2.3-beta", "asset.dmg")
            val asset = UpdateAsset("asset.dmg", 42, null)
            val state =
                UpdateStatus(
                    currentVersion = "1.0",
                    latestVersion = "1.2.3-beta",
                    releaseTag = "v1.2.3-beta",
                    updateAvailable = true,
                    channel = "preview",
                    releaseName = null,
                    releaseNotes = "notes",
                    releaseUrl = null,
                    selectedAsset = asset,
                    availableAssets = listOf(asset),
                )
            val staged = UpdateDownloadResult(StagedUpdate("staged", "1.2.3-beta", asset))
            val install = UpdateInstallResult(true, "started")
            every { updates.check(request) } returns state
            every { updates.download(request) } returns staged
            every { updates.install("staged") } returns install

            VisualAgentGrpcServer(
                sessionService = VisualAgentGrpcSessionService(mockk()),
                inProcessName = UUID.randomUUID().toString(),
                port = 0,
                certificateChain = "",
                privateKey = "",
                desktopServices =
                    listOf(
                        GrpcDesktopUpdateService(updates),
                    ),
            ).use { server ->
                server.start()
                val ui =
                    LocalApplicationConnection(server.inProcessServerName()).use {
                        it.awaitReady()
                        val port = it.application.updates
                        assertEquals(state, port.check(request))
                        assertEquals(staged, port.download(request))
                        assertEquals(install, port.install("staged"))
                        port
                    }
                assertFailsWith<StatusRuntimeException> { ui.install("staged") }
                verify(exactly = 1) { updates.install("staged") }
            }
        }
}
