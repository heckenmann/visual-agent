package de.heckenmann.visualagent.workspace

import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.stereotype.Service
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path

/**
 * Rejects directory grants that would expose Visual Agent's own configuration or data.
 *
 * A root is unsafe both when it is one of the protected directories and when it is an ancestor
 * of one. The latter prevents indirectly exposing the database and its credentials by
 * granting a parent such as the application working directory.
 */
@Service
class VisualAgentProtectedDirectoryPolicy
    @Autowired
    constructor(
        @Qualifier("serverDataRoot") private val serverDataRoot: Path,
    ) {
        private val protectedRoots = protectedRoots(serverDataRoot)

        /** Compatibility constructor for direct tests and legacy callers. */
        constructor(databasePath: String) : this(WorkspaceFilePaths.serverDataRootFromDatabasePath(databasePath))

        /** Fails when [directory] is or contains a Visual Agent-owned protected directory. */
        fun requireGrantable(directory: Path) {
            val root = directory.toRealPath()
            require(protectedRoots.none { protected -> root == protected || protected.startsWith(root) }) {
                "ACCESS_DENIED: Visual Agent configuration and data directories cannot be granted"
            }
        }

        /** Resolves installed runtime paths without including an ancestor or descendant of a protected directory. */
        internal fun terminalRuntimeSources(targets: List<Path>): Map<Path, Path> {
            val roots = protectedRoots + listOf(serverDataRoot.toRealPath())
            return buildMap {
                for (target in targets) {
                    val source =
                        try {
                            target.toRealPath()
                        } catch (_: NoSuchFileException) {
                            continue
                        }
                    if (targets.any(source::startsWith) && roots.none { root -> source.startsWith(root) || root.startsWith(source) }) {
                        put(target, source)
                    }
                }
            }
        }

        private fun protectedRoots(serverDataRoot: Path): Set<Path> =
            buildSet {
                serverDataRoot
                    .toAbsolutePath()
                    .normalize()
                    .existingCanonicalDirectory()
                    ?.let(::add)
                Path.of("application", "src", "main", "resources", "config").existingCanonicalDirectory()?.let(::add)
            }

        private fun Path.existingCanonicalDirectory(): Path? = takeIf { Files.isDirectory(it) }?.toRealPath()
    }
