package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.MainAgentMemoryPort
import de.heckenmann.visualagent.protocol.MainAgentMemorySnapshot
import de.heckenmann.visualagent.protocol.MainAgentMemoryUpdate
import de.heckenmann.visualagent.protocol.OpenSourceLicenseDocument
import de.heckenmann.visualagent.protocol.OpenSourceLicensePort
import de.heckenmann.visualagent.protocol.SkillCreateResult
import de.heckenmann.visualagent.protocol.SkillDeleteResult
import de.heckenmann.visualagent.protocol.SkillDocument
import de.heckenmann.visualagent.protocol.SkillPort
import de.heckenmann.visualagent.protocol.SkillSearchResult
import de.heckenmann.visualagent.protocol.SkillUpdateResult
import de.heckenmann.visualagent.server.GrpcDesktopReferenceService
import de.heckenmann.visualagent.server.VisualAgentGrpcServer
import de.heckenmann.visualagent.server.VisualAgentGrpcSessionService
import io.grpc.Status
import io.grpc.StatusRuntimeException
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** Verifies reference operations using the desktop connection rather than a direct port. */
class GrpcDesktopReferenceClientTest {
    @Test
    fun `reference requests preserve revisions and fail after the local channel closes`(): Unit =
        runBlocking {
            val state = MainAgentMemorySnapshot("new", 3, 10, 7)
            val summary = SkillSearchResult("skill", "Title", "demo", "today", 5, 0, null)
            val document = SkillDocument(summary, "# Test")
            val license = OpenSourceLicenseDocument("component", "LICENSE", "test license")
            val memory = mockk<MainAgentMemoryPort>()
            val skills = mockk<SkillPort>()
            val licenses = mockk<OpenSourceLicensePort>()
            every { memory.snapshot() } returns state
            every { memory.replace("new", 6) } returns MainAgentMemoryUpdate.Saved(state)
            every { memory.replace("old", 2) } returns MainAgentMemoryUpdate.Conflict(state)
            every { skills.search("demo", 25) } returns listOf(summary)
            every { skills.get("skill") } returns document
            every { skills.get("missing") } returns null
            every { skills.create("Title", "# Test") } returns SkillCreateResult.Duplicate(summary)
            every { skills.update("skill", 4, "Title", "# Test") } returns SkillUpdateResult.Conflict(summary)
            every { skills.delete("skill", 5) } returns SkillDeleteResult.Deleted("skill", "Title", 5)
            every { licenses.documents() } returns listOf(license)

            VisualAgentGrpcServer(
                sessionService = VisualAgentGrpcSessionService(mockk()),
                inProcessName = UUID.randomUUID().toString(),
                port = 0,
                certificateChain = "",
                privateKey = "",
                desktopServices =
                    listOf(
                        GrpcDesktopReferenceService(memory, skills, licenses),
                    ),
            ).use { server ->
                server.start()
                val ui =
                    LocalApplicationConnection(server.inProcessServerName()).use {
                        it.awaitReady()
                        it.application.also { ports ->
                            assertEquals(state, ports.mainAgentMemory.snapshot())
                            assertEquals(MainAgentMemoryUpdate.Saved(state), ports.mainAgentMemory.replace("new", 6))
                            assertEquals(MainAgentMemoryUpdate.Conflict(state), ports.mainAgentMemory.replace("old", 2))
                            assertEquals(listOf(summary), ports.skills.search("demo"))
                            assertEquals(document, ports.skills.get("skill"))
                            assertNull(ports.skills.get("missing"))
                            assertEquals(SkillCreateResult.Duplicate(summary), ports.skills.create("Title", "# Test"))
                            assertEquals(SkillUpdateResult.Conflict(summary), ports.skills.update("skill", 4, "Title", "# Test"))
                            assertEquals(SkillDeleteResult.Deleted("skill", "Title", 5), ports.skills.delete("skill", 5))
                            assertEquals(listOf(license), ports.openSourceLicenses.documents())
                        }
                    }
                assertEquals(Status.Code.UNAVAILABLE, assertFailsWith<StatusRuntimeException> { ui.skills.get("skill") }.status.code)
                assertFailsWith<StatusRuntimeException> { ui.mainAgentMemory.replace("unavailable", 7) }
                assertFailsWith<StatusRuntimeException> { ui.openSourceLicenses.documents() }
            }
        }
}
