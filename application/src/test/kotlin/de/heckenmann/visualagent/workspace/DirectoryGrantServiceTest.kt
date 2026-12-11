package de.heckenmann.visualagent.workspace

import de.heckenmann.visualagent.knowledge.DirectoryGrantRecord
import de.heckenmann.visualagent.knowledge.DirectoryGrantStore
import de.heckenmann.visualagent.protocol.ClientDirectoryCapabilityRegistration
import de.heckenmann.visualagent.protocol.ClientDirectoryEntry
import de.heckenmann.visualagent.protocol.ClientDirectoryFileAccess
import de.heckenmann.visualagent.protocol.ClientDirectoryMatch
import de.heckenmann.visualagent.protocol.DirectoryAccessMode
import de.heckenmann.visualagent.protocol.DirectoryGrantOrigin
import de.heckenmann.visualagent.server.LocalClientDirectoryGrantAdministrationPort
import de.heckenmann.visualagent.testsupport.KnowledgeDbTestFactory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

class DirectoryGrantServiceTest {
    @TempDir
    lateinit var temp: Path

    private lateinit var store: MemoryDirectoryGrantStore
    private lateinit var capabilities: ClientDirectoryCapabilityRegistry
    private lateinit var service: DirectoryGrantService

    @BeforeEach
    fun setUp() {
        store = MemoryDirectoryGrantStore()
        capabilities = ClientDirectoryCapabilityRegistry()
        service =
            DirectoryGrantService(
                store,
                capabilities,
                VisualAgentProtectedDirectoryPolicy(temp.resolve("protected/database").toString()),
            )
    }

    @Test
    fun `canonical grant supports bounded relative reads and listing`() {
        Files.writeString(temp.resolve("README.md"), "hello grant")
        val grant = service.addServerGrant(temp.toString(), "Project", DirectoryAccessMode.READ_ONLY)

        assertEquals("hello grant", service.readText(grant.id, "README.md"))
        assertEquals(listOf("README.md"), service.list(grant.id, "").map { it.path })
        assertEquals(temp.toRealPath().toString(), grant.canonicalRoot)
    }

    @Test
    fun `rejects absolute traversal and symlink escape`() {
        val outside = Files.createTempDirectory("directory-grant-outside")
        Files.writeString(outside.resolve("secret.txt"), "secret")
        val grant = service.addServerGrant(temp.toString(), "Project", DirectoryAccessMode.READ_ONLY)

        assertThrows(IllegalArgumentException::class.java) { service.readText(grant.id, "../secret.txt") }
        assertThrows(IllegalArgumentException::class.java) { service.readText(grant.id, outside.resolve("secret.txt").toString()) }
        runCatching { Files.createSymbolicLink(temp.resolve("escape"), outside) }.onSuccess {
            assertThrows(IllegalArgumentException::class.java) { service.readText(grant.id, "escape/secret.txt") }
        }
        outside.toFile().deleteRecursively()
    }

    @Test
    fun `read only denies writes and revocation denies future reads`() {
        Files.writeString(temp.resolve("note.txt"), "before")
        val grant = service.addServerGrant(temp.toString(), "Project", DirectoryAccessMode.READ_ONLY)

        val denied = assertThrows(IllegalArgumentException::class.java) { service.writeText(grant.id, "note.txt", "after") }
        assertEquals("ACCESS_DENIED: directory is read-only", denied.message)
        assertTrue(service.removeGrant(grant.id))
        assertFalse(service.removeGrant(grant.id))
        assertThrows(IllegalArgumentException::class.java) { service.readText(grant.id, "note.txt") }
    }

    @Test
    fun `read write rechecks the persisted mode before mutation`() {
        val grant = service.addServerGrant(temp.toString(), "Project", DirectoryAccessMode.READ_WRITE)
        service.writeText(grant.id, "new.txt", "created")
        service.updateGrant(grant.id, "Project", DirectoryAccessMode.READ_ONLY)

        assertEquals("created", Files.readString(temp.resolve("new.txt")))
        assertThrows(IllegalArgumentException::class.java) { service.writeText(grant.id, "new.txt", "changed") }
    }

    @Test
    fun `server grant supports bounded bytes search and glob`() {
        Files.writeString(temp.resolve("notes.txt"), "Needle in a text file")
        Files.writeString(temp.resolve("other.md"), "No match")
        val grant = service.addServerGrant(temp.toString(), "Project", DirectoryAccessMode.READ_ONLY)

        assertEquals("Needle in a text file", service.readBytes(grant.id, "notes.txt", 100).decodeToString())
        assertEquals("notes.txt", service.glob(grant.id, "", "*.txt").single().path)
        val matches = service.search(grant.id, "needle")
        assertEquals(1, matches.size)
        assertEquals("notes.txt", matches.single().path)
        assertThrows(IllegalArgumentException::class.java) { service.readBytes(grant.id, "notes.txt", 5) }
    }

    @Test
    fun `copy and move transfer files across server grant ids`() {
        val sourceDirectory = temp.resolve("source")
        val targetDirectory = temp.resolve("target")
        Files.createDirectories(sourceDirectory)
        Files.createDirectories(targetDirectory)
        Files.writeString(sourceDirectory.resolve("report.md"), "copy me")
        Files.writeString(sourceDirectory.resolve("draft.md"), "move me")
        val readOnlySource = service.addServerGrant(sourceDirectory.toString(), "Source", DirectoryAccessMode.READ_ONLY)
        val readWriteSource = service.addServerGrant(temp.toString(), "Parent", DirectoryAccessMode.READ_WRITE)
        val target = service.addServerGrant(targetDirectory.toString(), "Target", DirectoryAccessMode.READ_WRITE)

        assertEquals("report-copy.md", service.copy(readOnlySource.id, "report.md", target.id, "report-copy.md"))
        assertEquals("copy me", Files.readString(targetDirectory.resolve("report-copy.md")))
        assertEquals("draft-moved.md", service.move(readWriteSource.id, "source/draft.md", target.id, "draft-moved.md"))
        assertEquals("move me", Files.readString(targetDirectory.resolve("draft-moved.md")))
        assertFalse(Files.exists(sourceDirectory.resolve("draft.md")))
    }

    @Test
    fun `client grant delegates only to its registered owner and never persists a local root`() {
        val registration = ClientDirectoryCapabilityRegistration("grant-client", "desktop-a", "capability-a")
        val access = FakeClientDirectoryAccess()
        capabilities.register(registration, access)

        val grant = service.addClientGrant(registration, "Local documents", DirectoryAccessMode.READ_ONLY)

        assertEquals(DirectoryGrantOrigin.CLIENT, grant.origin)
        assertNull(grant.canonicalRoot)
        assertEquals("desktop-a", grant.ownerClientId)
        assertEquals(0, access.contentRequestCount)
        assertEquals("client content", service.readText(grant.id, "notes.txt"))
        assertEquals(listOf("notes.txt"), service.list(grant.id, "").map { it.path })
        assertEquals(2, access.contentRequestCount)
        assertThrows(IllegalArgumentException::class.java) { service.writeText(grant.id, "notes.txt", "changed") }
        assertFalse(access.writeCalled)
    }

    @Test
    fun `client grant cannot be rebound by another client and is revoked immediately`() {
        val registration = ClientDirectoryCapabilityRegistration("grant-client", "desktop-a", "capability-a")
        capabilities.register(registration, FakeClientDirectoryAccess())
        val grant = service.addClientGrant(registration, "Local documents", DirectoryAccessMode.READ_WRITE)

        assertThrows(IllegalArgumentException::class.java) {
            capabilities.register(
                ClientDirectoryCapabilityRegistration(grant.id, "desktop-b", "capability-b"),
                FakeClientDirectoryAccess(),
            )
        }

        assertTrue(service.removeGrant(grant.id))
        assertFalse(capabilities.isAvailable(registration))
        assertThrows(IllegalArgumentException::class.java) { service.readText(grant.id, "notes.txt") }
    }

    @Test
    fun `legacy client grant keeps its id and read only access after reselection and two restarts`() {
        val root = Files.createDirectory(temp.resolve("shared"))
        Files.writeString(root.resolve("note.txt"), "shared content")
        val policy = VisualAgentProtectedDirectoryPolicy(temp.resolve("protected/database").toString())
        val originalClient = LocalClientDirectoryGrantAdministrationPort(capabilities, policy, "desktop-a")
        val original =
            service.addClientGrant(
                originalClient.prepareDirectoryGrant(root.toString(), DirectoryAccessMode.READ_ONLY),
                "Shared folder",
                DirectoryAccessMode.READ_ONLY,
            )

        val reconnectCapabilities = ClientDirectoryCapabilityRegistry { "desktop-a" }
        val reconnectService = DirectoryGrantService(store, reconnectCapabilities, policy)
        val reconnectClient = LocalClientDirectoryGrantAdministrationPort(reconnectCapabilities, policy, "desktop-a")
        assertFalse(reconnectService.isAvailable(original))
        val reselected =
            reconnectService.reactivateClientGrant(
                reconnectClient.reactivateDirectoryGrant(original.id, root.toString(), original.mode),
            )
        assertEquals(original.id, reselected.id)
        assertEquals(original.mode, reselected.mode)

        repeat(2) {
            val restarted = DirectoryGrantService(store, ClientDirectoryCapabilityRegistry { "desktop-a" }, policy)
            val restored = restarted.listGrants().single()
            assertEquals(original.id, restored.id)
            assertEquals(DirectoryAccessMode.READ_ONLY, restored.mode)
            assertTrue(restarted.isAvailable(restored))
            assertEquals("shared content", restarted.readText(restored.id, "note.txt"))
            assertThrows(IllegalArgumentException::class.java) {
                restarted.writeText(restored.id, "note.txt", "must not overwrite")
            }
        }
        assertEquals("shared content", Files.readString(root.resolve("note.txt")))
        val restarted = DirectoryGrantService(store, ClientDirectoryCapabilityRegistry { "desktop-a" }, policy)
        assertThrows(IllegalArgumentException::class.java) { restarted.requireServerGrant(original.id) }
        val differentDevice = DirectoryGrantService(store, ClientDirectoryCapabilityRegistry { "desktop-b" }, policy)
        assertFalse(differentDevice.isAvailable(reselected))

        // The folder can disappear independently of the persisted grant. Do not recreate it.
        val moved = Files.move(root, temp.resolve("moved-shared"))
        assertFalse(restarted.isAvailable(reselected))
        assertFalse(Files.exists(root))
        assertEquals("shared content", Files.readString(moved.resolve("note.txt")))
        Files.move(moved, root)

        assertTrue(restarted.removeGrant(original.id))
        assertThrows(IllegalArgumentException::class.java) { restarted.readText(original.id, "note.txt") }
        assertTrue(Files.isDirectory(root))
    }

    @Test
    fun `existing and newly created folders retain their physical paths across database reopen`() {
        val databasePath = temp.resolve("profile/database").toString()
        val policy = VisualAgentProtectedDirectoryPolicy(databasePath)
        val existingRoot = Files.createDirectory(temp.resolve("existing"))
        val workspaceRoot = Files.createDirectory(temp.resolve("workspace"))
        val createdRoot = workspaceRoot.resolve("created")
        val (legacy, workspace) =
            KnowledgeDbTestFactory.create(databasePath).use { db ->
                val registry = ClientDirectoryCapabilityRegistry { "desktop-a" }
                val grants = DirectoryGrantService(db.directoryGrantStore, registry, policy)
                val picker = LocalClientDirectoryGrantAdministrationPort(registry, policy)
                val first =
                    grants.addClientGrant(
                        picker.prepareDirectoryGrant(existingRoot.toString(), DirectoryAccessMode.READ_ONLY),
                        "Existing folder",
                        DirectoryAccessMode.READ_ONLY,
                    )
                val second = grants.addServerGrant(workspaceRoot.toString(), "Workspace", DirectoryAccessMode.READ_WRITE)
                grants.createDirectory(second.id, "created")
                grants.writeText(second.id, "created/sentinel.txt", "created by Visual Agent")
                first to second
            }

        assertTrue(Files.isDirectory(existingRoot))
        assertEquals("created by Visual Agent", Files.readString(createdRoot.resolve("sentinel.txt")))

        KnowledgeDbTestFactory.create(databasePath).use { db ->
            val registry = ClientDirectoryCapabilityRegistry { "desktop-a" }
            val grants = DirectoryGrantService(db.directoryGrantStore, registry, policy)
            val picker = LocalClientDirectoryGrantAdministrationPort(registry, policy)
            assertFalse(grants.isAvailable(legacy))
            grants.reactivateClientGrant(picker.reactivateDirectoryGrant(legacy.id, existingRoot.toString(), legacy.mode))
        }

        repeat(2) {
            KnowledgeDbTestFactory.create(databasePath).use { db ->
                val grants = DirectoryGrantService(db.directoryGrantStore, ClientDirectoryCapabilityRegistry { "desktop-a" }, policy)
                val restored = grants.listGrants().associateBy { it.id }
                assertEquals(legacy.mode, restored.getValue(legacy.id).mode)
                assertEquals(workspace.mode, restored.getValue(workspace.id).mode)
                assertTrue(grants.isAvailable(restored.getValue(legacy.id)))
                assertTrue(Files.isDirectory(existingRoot))
                assertEquals("created by Visual Agent", Files.readString(createdRoot.resolve("sentinel.txt")))
                assertEquals("created by Visual Agent", grants.readText(workspace.id, "created/sentinel.txt"))
            }
        }
    }

    @Test
    fun `configuration and data roots cannot be granted directly or through a parent`() {
        val protectedData = temp.resolve("data")
        Files.createDirectories(protectedData)
        val protectedPolicy = VisualAgentProtectedDirectoryPolicy(protectedData.resolve("visual-agent.db").toString())
        val protectedService = DirectoryGrantService(store, capabilities, protectedPolicy)
        val sibling = temp.resolve("project")
        Files.createDirectory(sibling)

        assertThrows(IllegalArgumentException::class.java) {
            protectedService.addServerGrant(protectedData.toString(), "Data", DirectoryAccessMode.READ_ONLY)
        }
        assertThrows(IllegalArgumentException::class.java) {
            protectedService.addServerGrant(temp.toString(), "Parent", DirectoryAccessMode.READ_ONLY)
        }
        assertEquals("Project", protectedService.addServerGrant(sibling.toString(), "Project", DirectoryAccessMode.READ_ONLY).displayName)
    }
}

private class FakeClientDirectoryAccess : ClientDirectoryFileAccess {
    var writeCalled = false
    var contentRequestCount = 0

    override fun isAvailable(): Boolean = true

    override fun list(relativePath: String): List<ClientDirectoryEntry> {
        contentRequestCount++
        return listOf(ClientDirectoryEntry("notes.txt", directory = false, sizeBytes = 14))
    }

    override fun readText(relativePath: String): String {
        contentRequestCount++
        return "client content"
    }

    override fun readBytes(
        relativePath: String,
        maximumBytes: Long,
    ): ByteArray {
        contentRequestCount++
        return "client content".encodeToByteArray()
    }

    override fun search(
        query: String,
        path: String,
    ): List<ClientDirectoryMatch> = emptyList()

    override fun glob(
        path: String,
        pattern: String,
    ): List<ClientDirectoryEntry> = emptyList()

    override fun writeText(
        relativePath: String,
        content: String,
    ): String {
        writeCalled = true
        return relativePath
    }

    override fun createDirectory(relativePath: String): String = relativePath

    override fun delete(
        relativePath: String,
        recursive: Boolean,
    ) = Unit
}

private class MemoryDirectoryGrantStore : DirectoryGrantStore {
    private val records = linkedMapOf<String, DirectoryGrantRecord>()

    override fun saveDirectoryGrant(record: DirectoryGrantRecord) {
        records[record.id] = record
    }

    override fun updateDirectoryGrant(record: DirectoryGrantRecord): Boolean = records.replace(record.id, record) != null

    override fun bindClientDirectoryRoot(
        id: String,
        ownerClientId: String,
        canonicalRoot: String,
        updatedAt: Instant,
    ): Boolean {
        val existing = records[id] ?: return false
        if (existing.origin != "CLIENT" || existing.ownerClientId != ownerClientId) return false
        records[id] = existing.copy(canonicalRoot = canonicalRoot, updatedAt = updatedAt)
        return true
    }

    override fun listDirectoryGrants(): List<DirectoryGrantRecord> = records.values.toList()

    override fun getDirectoryGrant(id: String): DirectoryGrantRecord? = records[id]

    override fun getDirectoryGrantByCanonicalRoot(canonicalRoot: String): DirectoryGrantRecord? =
        records.values.firstOrNull { it.canonicalRoot == canonicalRoot }

    override fun deleteDirectoryGrant(id: String): Boolean = records.remove(id) != null
}
