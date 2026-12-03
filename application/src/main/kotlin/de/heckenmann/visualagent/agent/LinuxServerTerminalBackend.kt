package de.heckenmann.visualagent.agent

import de.heckenmann.visualagent.agent.tools.TerminalSandboxExecution
import de.heckenmann.visualagent.agent.tools.TerminalSandboxRequest
import de.heckenmann.visualagent.protocol.DirectoryAccessMode
import de.heckenmann.visualagent.workspace.ServerTerminalDirectory
import de.heckenmann.visualagent.workspace.VisualAgentProtectedDirectoryPolicy
import org.springframework.stereotype.Component
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** Runs a server terminal command in a Bubblewrap filesystem, process and network namespace. */
@Component
internal class LinuxServerTerminalBackend(
    private val protectedDirectories: VisualAgentProtectedDirectoryPolicy,
) : ServerTerminalBackend {
    override fun start(
        request: TerminalSandboxRequest,
        directory: ServerTerminalDirectory,
        context: Map<String, Any>,
    ): TerminalSandboxExecution? {
        if (!hasRuntime()) return null
        val runtime =
            protectedDirectories.terminalRuntimeSources(runtimePaths).flatMap { (target, source) ->
                listOf("--ro-bind", source.toString(), target.toString())
            }
        val workspace = "/workspace"
        val workingDirectory = Path.of(workspace).resolve(directory.root.relativize(directory.workingDirectory)).toString()
        val command =
            listOf(
                "/usr/bin/bash",
                "-c",
                PIN_DIRECTORY,
                "visual-agent-terminal",
                directory.root.toString(),
                directory.identity,
                BUBBLEWRAP,
                "--unshare-all",
                "--unshare-user",
                "--disable-userns",
                "--die-with-parent",
                "--new-session",
                "--cap-drop",
                "ALL",
                "--clearenv",
                "--setenv",
                "PATH",
                "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
                "--setenv",
                "HOME",
                "/tmp",
            ) + runtime +
                listOf(
                    "--proc",
                    "/proc",
                    "--dev",
                    "/dev",
                    "--tmpfs",
                    "/tmp",
                    if (directory.mode == DirectoryAccessMode.READ_WRITE) "--bind-fd" else "--ro-bind-fd",
                    "9",
                    workspace,
                    "--chdir",
                    workingDirectory,
                    "--seccomp",
                    "0",
                    "--",
                    "/usr/bin/bash",
                    "-c",
                    request.command,
                )
        val builder = ProcessBuilder(command).redirectErrorStream(true)
        builder.environment().clear()
        val process = builder.start()
        val execution = BubblewrapExecution(process)
        try {
            // Bubblewrap consumes the filter before executing Bash. EOF leaves terminal input closed.
            process.outputStream.use { it.write(TerminalSeccompFilter.x86Filter()) }
            return execution
        } catch (failure: Exception) {
            // An early launch failure can close stdin before the filter is written. Expose its output and exit status.
            if (failure is IOException && !process.isAlive) return execution
            runCatching { execution.cancel() }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
    }

    private fun hasRuntime(): Boolean =
        System.getProperty("os.name") == "Linux" &&
            System.getProperty("os.arch") in setOf("amd64", "x86_64") &&
            Files.isExecutable(Path.of(BUBBLEWRAP)) &&
            Files.isExecutable(Path.of("/usr/bin/bash"))

    /** Runs a directory listing under the same namespaces, mount setup and seccomp filter as a real command. */
    fun supportsPlatform(): Boolean =
        runCatching {
            val root = Path.of("/usr/bin").toRealPath()
            val request = TerminalSandboxRequest(de.heckenmann.visualagent.agent.tools.TerminalHost.SERVER, "ls -d .", null, null)
            val execution =
                start(request, ServerTerminalDirectory(root, root, DirectoryAccessMode.READ_ONLY), emptyMap())
                    as? BubblewrapExecution ?: return false
            try {
                execution.exitsSuccessfullyWithin(5)
            } finally {
                execution.cancel()
                execution.output.close()
            }
        }.getOrDefault(false)

    private class BubblewrapExecution(
        private val process: Process,
    ) : TerminalSandboxExecution {
        override val output get() = process.inputStream

        override fun awaitExit(): Int = process.waitFor()

        fun exitsSuccessfullyWithin(seconds: Long): Boolean = process.waitFor(seconds, TimeUnit.SECONDS) && process.exitValue() == 0

        override fun cancel() {
            // Bubblewrap links its PID namespace lifetime to the supervisor.
            process.destroyForcibly()
            check(process.waitFor(5, TimeUnit.SECONDS)) { "Bubblewrap did not stop after cancellation." }
        }
    }
}

private const val BUBBLEWRAP = "/usr/bin/bwrap"

private val runtimePaths =
    listOf(
        "/usr/bin",
        "/usr/sbin",
        "/usr/lib",
        "/usr/lib64",
        "/usr/libexec",
        "/usr/share",
        "/usr/local/bin",
        "/usr/local/sbin",
        "/usr/local/lib",
        "/usr/local/lib64",
        "/usr/local/libexec",
        "/usr/local/share",
        "/bin",
        "/sbin",
        "/lib",
        "/lib64",
        "/etc/alternatives",
        "/etc/ld.so.cache",
    ).map { Path.of(it) }

// Bubblewrap mounts the open descriptor, preserving identity across later pathname changes.
private val PIN_DIRECTORY =
    """
    set -eu
    exec 9< "$1"
    if ! test -d /proc/self/fd/9 || ! test "$(/usr/bin/readlink -- /proc/self/fd/9)" = "$1" ||
        ! test "$(/usr/bin/stat -Lc %d:%i -- /proc/self/fd/9)" = "$2"; then
        printf "%s\n" "The authorized terminal directory changed before launch." >&2
        exit 1
    fi
    shift 2
    exec "$@"
    """.trimIndent()
