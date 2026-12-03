package de.heckenmann.visualagent.agent

import de.heckenmann.visualagent.agent.tools.TerminalHost
import de.heckenmann.visualagent.agent.tools.TerminalSandboxRequest
import de.heckenmann.visualagent.protocol.DirectoryAccessMode
import de.heckenmann.visualagent.workspace.ServerTerminalDirectory
import de.heckenmann.visualagent.workspace.VisualAgentProtectedDirectoryPolicy
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.junit.jupiter.api.io.TempDir
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@EnabledIfEnvironmentVariable(named = "VISUAL_AGENT_TEST_BUBBLEWRAP", matches = "true")
class LinuxServerTerminalBackendTest {
    @TempDir
    lateinit var temporaryDirectory: Path

    @Test
    fun `sandbox reads its grant and rejects writes and ungranted paths`() {
        val grant = Files.createDirectory(temporaryDirectory.resolve("grant")).toRealPath()
        Files.writeString(grant.resolve("allowed"), "allowed-text")
        val outside = Files.writeString(temporaryDirectory.resolve("outside"), "outside-text")
        val invocation =
            TerminalSandboxRequest(
                TerminalHost.SERVER,
                """ls . && cat allowed && ! touch denied && ! cat ../outside && ! cat "$outside" """,
                null,
                null,
            )
        val directory = ServerTerminalDirectory(grant, grant, DirectoryAccessMode.READ_ONLY)
        val backend = backend()
        assertTrue(backend.supportsPlatform())
        val execution = assertNotNull(backend.start(invocation, directory, emptyMap()))
        try {
            val output = execution.output.bufferedReader().use { it.readText() }
            assertEquals(0, execution.awaitExit(), output)
            assertContains(output, "allowed-text")
            assertContains(output.lineSequence().toList(), "allowed")
            assertFalse(output.contains("outside-text"))
            assertFalse(Files.exists(grant.resolve("denied")))
        } finally {
            execution.cancel()
        }
    }

    @Test
    fun `sandbox runs installed system commands with a read-only runtime`() {
        val root = temporaryDirectory.toRealPath()
        val directory = ServerTerminalDirectory(root, root, DirectoryAccessMode.READ_WRITE)
        val request = TerminalSandboxRequest(TerminalHost.SERVER, "uname -s && cat /proc/self/mountinfo", null, null)
        val execution = assertNotNull(backend().start(request, directory, emptyMap()))
        try {
            val output = execution.output.bufferedReader().use { it.readText() }
            assertEquals(0, execution.awaitExit(), output)
            assertEquals("Linux", output.lineSequence().first())
            val mounts =
                output
                    .lineSequence()
                    .drop(1)
                    .filter(String::isNotBlank)
                    .map { it.split(' ') }
            assertFalse(mounts.any { it[4] == "/usr" || it[4] == "/usr/local" })
            assertContains(mounts.single { it[4] == "/usr/bin" }[5].split(','), "ro")
            assertContains(mounts.single { it[4] == "/workspace" }[5].split(','), "rw")
        } finally {
            execution.cancel()
        }
    }

    @Test
    fun `child shell cannot follow workspace symlinks to an ungranted file`() {
        val grant = Files.createDirectory(temporaryDirectory.resolve("grant")).toRealPath()
        val outsideDirectory = Files.createDirectory(temporaryDirectory.resolve("outside-directory")).toRealPath()
        val outside = Files.writeString(outsideDirectory.resolve("outside"), "outside-text")
        Files.createSymbolicLink(grant.resolve("absolute-link"), outside)
        Files.createSymbolicLink(grant.resolve("relative-link"), Path.of("../outside-directory/outside"))
        val script =
            """
            set -e
            if /bin/bash -c 'cat absolute-link' ||
               /bin/bash -c 'cat relative-link' ||
               /bin/bash -c 'printf changed > absolute-link' ||
               /bin/bash -c 'printf changed > relative-link'; then
                exit 1
            fi
            printf 'inside-text' > inside
            """.trimIndent()

        assertFalse(runCommand(grant, script).contains("outside-text"))
        assertEquals("outside-text", Files.readString(outside))
        assertEquals("inside-text", Files.readString(grant.resolve("inside")))
    }

    @Test
    fun `sandbox has a private temporary directory and a separate network namespace`() {
        val hostNetwork = Files.readSymbolicLink(Path.of("/proc/self/ns/net")).toString()
        val root = temporaryDirectory.toRealPath()
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { listener ->
            val script =
                """
                set -e
                test "${'$'}HOME" = /tmp
                test -z "${'$'}{VISUAL_AGENT_TEST_BUBBLEWRAP+x}"
                test "$(stat -f -c %T "${'$'}HOME")" = tmpfs
                scratch_file=$(mktemp "${'$'}HOME/terminal-test.XXXXXXXX")
                trap 'rm -- "${'$'}scratch_file"' EXIT
                printf 'temporary' > "${'$'}scratch_file"
                test "$(cat "${'$'}scratch_file")" = temporary
                if ( : > /dev/tcp/127.0.0.1/${listener.localPort} ); then exit 1; fi
                readlink /proc/self/ns/net
                """.trimIndent()

            val sandboxNetwork = runCommand(root, script).lineSequence().last { it.isNotBlank() }
            assertTrue(sandboxNetwork.startsWith("net:["), sandboxNetwork)
            assertNotEquals(hostNetwork, sandboxNetwork)
        }
    }

    @Test
    fun `sandbox refuses a directory replaced after it was authorized`() {
        val grant = Files.createDirectory(temporaryDirectory.resolve("grant")).toRealPath()
        val directory = ServerTerminalDirectory(grant, grant, DirectoryAccessMode.READ_ONLY)
        Files.move(grant, temporaryDirectory.resolve("original"))
        Files.createDirectory(grant)
        val request = TerminalSandboxRequest(TerminalHost.SERVER, ":", null, null)
        val execution = assertNotNull(backend().start(request, directory, emptyMap()))
        try {
            val output = execution.output.bufferedReader().use { it.readText() }
            assertEquals(1, execution.awaitExit(), output)
            assertContains(output, "The authorized terminal directory changed")
        } finally {
            execution.cancel()
        }
    }

    private fun runCommand(
        root: Path,
        command: String,
    ): String {
        val directory = ServerTerminalDirectory(root, root, DirectoryAccessMode.READ_WRITE)
        val request = TerminalSandboxRequest(TerminalHost.SERVER, command, null, null)
        val execution = assertNotNull(backend().start(request, directory, emptyMap()))
        try {
            val output = execution.output.bufferedReader().use { it.readText() }
            assertEquals(0, execution.awaitExit(), output)
            return output
        } finally {
            execution.cancel()
        }
    }

    private fun backend(): LinuxServerTerminalBackend =
        LinuxServerTerminalBackend(VisualAgentProtectedDirectoryPolicy(Files.createDirectories(temporaryDirectory.resolve("server-data"))))
}
