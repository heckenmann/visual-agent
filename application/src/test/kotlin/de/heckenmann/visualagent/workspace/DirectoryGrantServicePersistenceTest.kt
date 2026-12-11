package de.heckenmann.visualagent.workspace

import de.heckenmann.visualagent.knowledge.DirectoryGrantRecord
import de.heckenmann.visualagent.protocol.DirectoryAccessMode
import de.heckenmann.visualagent.server.LocalClientDirectoryGrantAdministrationPort
import de.heckenmann.visualagent.testsupport.KnowledgeDbTestFactory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

class DirectoryGrantServicePersistenceTest {
    @Test
    fun `legacy client grant keeps its id and read only access after reselection and two restarts`(
        @TempDir temporary: Path,
    ) {
        val databasePath = temporary.resolve("profile/database").toString()
        val root = Files.createDirectory(temporary.resolve("shared"))
        Files.writeString(root.resolve("note.txt"), "shared content")
        val policy = VisualAgentProtectedDirectoryPolicy(databasePath)
        val original =
            DirectoryGrantRecord(
                id = "grant-client",
                displayName = "Shared folder",
                canonicalRoot = null,
                origin = "CLIENT",
                mode = "READ_ONLY",
                ownerClientId = "desktop-a",
                createdAt = Instant.parse("2026-01-01T00:00:00Z"),
                updatedAt = Instant.parse("2026-01-01T00:00:00Z"),
            )
        KnowledgeDbTestFactory.create(databasePath).use { it.directoryGrantStore.saveDirectoryGrant(original) }

        val reconnectCapabilities = ClientDirectoryCapabilityRegistry { "desktop-a" }
        val reconnectService =
            KnowledgeDbTestFactory.create(databasePath).use { db ->
                DirectoryGrantService(db.directoryGrantStore, reconnectCapabilities, policy).also {
                    assertFalse(it.isAvailable(original.toDomain()))
                }
            }
        val reselected =
            KnowledgeDbTestFactory.create(databasePath).use { db ->
                val service = DirectoryGrantService(db.directoryGrantStore, reconnectCapabilities, policy)
                val administration = LocalClientDirectoryGrantAdministrationPort(reconnectCapabilities, policy, "desktop-a")
                service.reactivateClientGrant(
                    administration.reactivateDirectoryGrant(original.id, root.toString(), DirectoryAccessMode.READ_ONLY),
                )
            }
        assertEquals(original.id, reselected.id)
        assertEquals(DirectoryAccessMode.READ_ONLY, reselected.mode)

        repeat(2) {
            KnowledgeDbTestFactory.create(databasePath).use { db ->
                val restarted = DirectoryGrantService(db.directoryGrantStore, ClientDirectoryCapabilityRegistry { "desktop-a" }, policy)
                val restored = restarted.listGrants().single()
                assertEquals(original.id, restored.id)
                assertEquals(DirectoryAccessMode.READ_ONLY, restored.mode)
                assertTrue(restarted.isAvailable(restored))
                assertEquals("shared content", restarted.readText(restored.id, "note.txt"))
                assertThrows(IllegalArgumentException::class.java) {
                    restarted.writeText(restored.id, "note.txt", "must not overwrite")
                }
                if (it == 0) assertThrows(IllegalArgumentException::class.java) { restarted.requireServerGrant(original.id) }
            }
        }
        assertEquals("shared content", Files.readString(root.resolve("note.txt")))

        KnowledgeDbTestFactory.create(databasePath).use { db ->
            val differentDevice = DirectoryGrantService(db.directoryGrantStore, ClientDirectoryCapabilityRegistry { "desktop-b" }, policy)
            assertFalse(differentDevice.isAvailable(reselected))
            val ownerService = DirectoryGrantService(db.directoryGrantStore, ClientDirectoryCapabilityRegistry { "desktop-a" }, policy)
            val moved = Files.move(root, temporary.resolve("moved-shared"))
            assertFalse(ownerService.isAvailable(reselected))
            assertFalse(Files.exists(root))
            assertEquals("shared content", Files.readString(moved.resolve("note.txt")))
            Files.move(moved, root)
            assertTrue(ownerService.removeGrant(original.id))
            assertThrows(IllegalArgumentException::class.java) { ownerService.readText(original.id, "note.txt") }
            assertTrue(Files.isDirectory(root))
        }
    }
}
