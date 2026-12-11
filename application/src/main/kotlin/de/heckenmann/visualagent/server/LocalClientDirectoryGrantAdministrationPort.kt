package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.protocol.ClientDirectoryCapabilityRegistration
import de.heckenmann.visualagent.protocol.ClientDirectoryGrantAdministrationPort
import de.heckenmann.visualagent.protocol.DirectoryAccessMode
import de.heckenmann.visualagent.workspace.ClientDirectoryCapabilityRegistry
import de.heckenmann.visualagent.workspace.LocalClientDirectoryFileAccess
import de.heckenmann.visualagent.workspace.VisualAgentProtectedDirectoryPolicy
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.UUID

/**
 * Owns client-local directory roots selected by the user and exposes only capability-scoped access
 * to the embedded application server.
 */
internal class LocalClientDirectoryGrantAdministrationPort(
    private val capabilities: ClientDirectoryCapabilityRegistry,
    private val protectedDirectories: VisualAgentProtectedDirectoryPolicy,
    private val clientId: String = capabilities.desktopClientId,
) : ClientDirectoryGrantAdministrationPort {
    override fun prepareDirectoryGrant(
        absolutePath: String,
        mode: DirectoryAccessMode,
    ): ClientDirectoryCapabilityRegistration = registerDirectoryGrant("grant-${UUID.randomUUID()}", absolutePath, mode)

    override fun reactivateDirectoryGrant(
        grantId: String,
        absolutePath: String,
        mode: DirectoryAccessMode,
    ): ClientDirectoryCapabilityRegistration = registerDirectoryGrant(grantId, absolutePath, mode)

    private fun registerDirectoryGrant(
        grantId: String,
        absolutePath: String,
        mode: DirectoryAccessMode,
    ): ClientDirectoryCapabilityRegistration {
        val root = canonicalDirectory(absolutePath).also(protectedDirectories::requireGrantable)
        val registration =
            ClientDirectoryCapabilityRegistration(
                grantId = grantId,
                clientId = clientId,
                capabilityId = UUID.randomUUID().toString(),
            )
        capabilities.registerLocal(registration, root, LocalClientDirectoryFileAccess(root, mode))
        return registration
    }

    override fun revokeDirectoryGrant(grantId: String) {
        capabilities.revoke(grantId)
    }

    private companion object {
        fun canonicalDirectory(absolutePath: String): Path {
            require(absolutePath.none { it == '\u0000' || it.code < 0x20 }) { "Path contains control characters" }
            val requested = Path.of(absolutePath)
            require(requested.isAbsolute()) { "Client directory path must be absolute" }
            val root = requested.toRealPath()
            require(Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) { "Client path is not a directory" }
            require(Files.isReadable(root)) { "Client directory is not readable" }
            return root
        }
    }
}
