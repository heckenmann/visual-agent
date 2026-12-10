package de.heckenmann.visualagent.desktop

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Covers upgrade decisions using actual persisted bookmark files. */
class DesktopLegacyProfileGateTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val directory: Path get() = temporaryFolder.root.toPath()

    @Test
    fun `a previous remote selection is retained until the local workspace is explicitly opened`() {
        val primary = directory.resolve("config/startup-servers.json")
        val legacy = directory.resolve("legacy/startup-servers.json")
        val bookmark = DesktopServerBookmark(UUID.randomUUID().toString(), "Previous", "grpcs://server.example:7443")
        val remote =
            DesktopServerBookmarkState(visualAgentServerBookmarks = listOf(bookmark), lastSelectedVisualAgentServerId = bookmark.id)
        val oldStore = DesktopServerBookmarkStore(legacy)
        oldStore.save(remote)
        val store = DesktopServerBookmarkStore(primary, legacy)
        val gate = DesktopLegacyProfileGate(store)

        val decision = assertIs<LegacyProfileDecision.ConfirmLocal>(gate.inspect(null))
        assertEquals(remote, decision.state)
        assertEquals(DesktopServerBookmarkLoadResult.Loaded(remote), store.load())

        gate.selectLocal(decision)

        assertEquals(LegacyProfileDecision.Local, gate.inspect(null))
        assertEquals(DesktopServerBookmarkLoadResult.Loaded(remote.copy(lastSelectedVisualAgentServerId = LOCAL_SERVER_ID)), store.load())
        assertEquals(DesktopServerBookmarkLoadResult.Loaded(remote), oldStore.load())
        store.save(remote.copy(visualAgentServerBookmarks = listOf(bookmark.copy(name = "Externally updated"))))
        assertFailsWith<IllegalStateException> { gate.selectLocal(decision) }
    }

    @Test
    fun `clean starts are automatic and unreadable configuration never silently falls back`() {
        val file = directory.resolve("startup-servers.json")
        val gate = DesktopLegacyProfileGate(DesktopServerBookmarkStore(file))
        assertEquals(LegacyProfileDecision.Local, gate.inspect(null))
        assertTrue(Files.notExists(file))
        assertIs<LegacyProfileDecision.Blocked>(gate.inspect("grpcs://server.example:7443"))
        Files.writeString(file, "invalid")
        assertIs<LegacyProfileDecision.Blocked>(gate.inspect(null))
        assertEquals("invalid", Files.readString(file))
    }
}
