package de.heckenmann.visualagent.workspace

import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

/** Validates opaque grant-relative paths and enforces real-path containment. */
internal class DirectoryGrantPathPolicy {
    /** Validates and canonicalizes an existing readable server directory. */
    fun inspectServerDirectory(
        absolutePath: String,
        protectedDirectories: VisualAgentProtectedDirectoryPolicy,
    ): Path {
        requireSafePathText(absolutePath)
        val requested = Path.of(absolutePath)
        require(requested.isAbsolute()) { "Directory path must be absolute" }
        val root = requested.toRealPath()
        require(Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) { "Path is not a directory" }
        require(Files.isReadable(root)) { "Directory is not readable by the server" }
        protectedDirectories.requireGrantable(root)
        return root
    }

    fun resolveRelative(
        grant: DirectoryGrant,
        relativePath: String,
    ): Path {
        requireSafePathText(relativePath)
        val relative = Path.of(relativePath.ifBlank { "." })
        require(!relative.isAbsolute()) { "Grant paths must be relative" }
        require(relative.none { it.toString() == ".." }) { "Parent traversal is not allowed" }
        return Path.of(requireNotNull(grant.canonicalRoot)).resolve(relative).normalize()
    }

    fun requireContained(
        grant: DirectoryGrant,
        candidate: Path,
    ) {
        val root = Path.of(requireNotNull(grant.canonicalRoot)).toRealPath()
        require(candidate.startsWith(root)) { "ACCESS_DENIED: path escapes granted directory" }
    }

    fun requireSafePathText(value: String) {
        require(value.none { it == '\u0000' || it.code < 0x20 }) { "Path contains control characters" }
    }
}
