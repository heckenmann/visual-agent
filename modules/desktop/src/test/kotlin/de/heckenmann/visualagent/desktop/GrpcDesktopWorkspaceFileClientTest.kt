package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.WorkspaceDirectoryDeletion
import de.heckenmann.visualagent.protocol.WorkspaceFile
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import de.heckenmann.visualagent.server.GrpcDesktopWorkspaceFileService
import de.heckenmann.visualagent.server.VisualAgentGrpcServer
import de.heckenmann.visualagent.server.VisualAgentGrpcSessionService
import io.grpc.StatusRuntimeException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Checks binary transfer and filesystem mutations through the same-process desktop endpoint. */
class GrpcDesktopWorkspaceFileClientTest {
    @Test
    fun `workspace data above the network default limit does not fall back to a direct file port`() =
        runBlocking {
            val files = mockk<WorkspaceFilePort>()
            val bytes = ByteArray(5 * 1024 * 1024) { (it % 256).toByte() }
            val file =
                WorkspaceFile(
                    "fixture",
                    "directory/file.bin",
                    "file.bin",
                    "application/octet-stream",
                    bytes.size.toLong(),
                    "digest",
                    "date",
                    "date",
                )
            val removed = WorkspaceDirectoryDeletion("directory", true, 1, 1)
            val publish = CompletableFuture<() -> Unit>()
            val closed = CompletableFuture<Unit>()
            val received = CompletableFuture<Unit>()
            every { files.importFile("directory", "file.bin", any()) } answers {
                assertContentEquals(bytes, thirdArg())
                file
            }
            every { files.readBytes(file.relativePath) } returns bytes
            every { files.deleteDirectory("directory", true) } returns removed
            every { files.addListener(any()) } answers {
                publish.complete(firstArg())
                AutoCloseable { closed.complete(Unit) }
            }
            VisualAgentGrpcServer(
                sessionService = VisualAgentGrpcSessionService(mockk()),
                inProcessName = UUID.randomUUID().toString(),
                port = 0,
                certificateChain = "",
                privateKey = "",
                desktopServices =
                    listOf(
                        GrpcDesktopWorkspaceFileService(files),
                    ),
            ).use { server ->
                server.start()
                val ui =
                    LocalApplicationConnection(server.inProcessServerName()).use {
                        it.awaitReady()
                        val port = it.application.workspaceFiles
                        assertEquals(file, port.importFile("directory", "file.bin", bytes))
                        assertContentEquals(bytes, port.readBytes(file.relativePath))
                        assertEquals(removed, port.deleteDirectory("directory", recursive = true))
                        port.addListener { received.complete(Unit) }.use {
                            publish.get(3, TimeUnit.SECONDS)()
                            received.get(3, TimeUnit.SECONDS)
                        }
                        closed.get(3, TimeUnit.SECONDS)
                        port
                    }
                assertFailsWith<StatusRuntimeException> { ui.readBytes(file.relativePath) }
                assertFailsWith<StatusRuntimeException> { ui.deleteDirectory("directory", recursive = true) }
                verify(exactly = 1) { files.deleteDirectory("directory", true) }
            }
        }
}
