package de.heckenmann.visualagent.workspace

import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@EnabledOnOs(OS.LINUX)
class TerminalRuntimeDirectoryPolicyTest {
    @TempDir
    lateinit var temporaryDirectory: Path

    @Test
    fun `runtime mounts exclude protected subtrees and aliases outside the approved paths`() {
        val root = temporaryDirectory.toRealPath()
        val binaries = Files.createDirectory(root.resolve("bin"))
        val libraries = Files.createDirectory(root.resolve("lib"))
        val data = Files.createDirectory(libraries.resolve("visual-agent"))
        val dataChild = Files.createDirectory(data.resolve("private"))
        val configuredRoot = Files.createSymbolicLink(root.resolve("configured-data"), data)
        val libraryAlias = Files.createSymbolicLink(root.resolve("lib64"), libraries)
        val binaryAlias = Files.createSymbolicLink(root.resolve("sbin"), binaries)
        val outside = Files.createDirectory(root.resolve("private-data"))
        val outsideAlias = Files.createSymbolicLink(root.resolve("libexec"), outside)
        val missing = root.resolve("missing")
        val policy = VisualAgentProtectedDirectoryPolicy(configuredRoot)

        assertEquals(
            mapOf(binaries to binaries, binaryAlias to binaries),
            policy.terminalRuntimeSources(listOf(binaries, binaryAlias, libraries, libraryAlias, data, dataChild, outsideAlias, missing)),
        )
    }

    @Test
    fun `runtime mounts resolve the data root when called and require it to exist`() {
        val libraries = Files.createDirectory(temporaryDirectory.resolve("lib"))
        val data = libraries.resolve("visual-agent")
        val policy = VisualAgentProtectedDirectoryPolicy(data)

        assertFailsWith<NoSuchFileException> { policy.terminalRuntimeSources(listOf(libraries)) }

        Files.createDirectory(data)
        assertEquals(emptyMap(), policy.terminalRuntimeSources(listOf(libraries)))
    }
}
