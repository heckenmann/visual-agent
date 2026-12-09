package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.VisualAgentApplication
import de.heckenmann.visualagent.protocol.ApplicationConnection
import de.heckenmann.visualagent.server.VisualAgentGrpcServer
import de.heckenmann.visualagent.ui.application.ComposeApplicationDependencies
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder

/** Owns the embedded runtime; the presentation never receives its Spring context. */
internal class DesktopRuntimeBootstrap(
    private val open: () -> DesktopRuntimeSession = ::openEmbeddedRuntime,
) : AutoCloseable {
    private var session: DesktopRuntimeSession? = null
    private var closed = false

    /** Starts the local runtime once per attempt. Call off the UI thread. */
    @Synchronized
    fun start(): DesktopRuntimeSession {
        check(!closed) { "The desktop runtime has already closed" }
        return session ?: open().also { session = it }
    }

    /** Stops the current attempt without preventing a retry. */
    @Synchronized
    fun stop() {
        val active = session
        session = null
        active?.close()
    }

    /** Stops the runtime permanently when the desktop session ends. */
    @Synchronized
    override fun close() {
        closed = true
        stop()
    }
}

/** Internal startup handle; the Compose UI receives only the completed dependencies. */
internal class DesktopRuntimeSession(
    val connection: ApplicationConnection,
    val loadDependencies: () -> ComposeApplicationDependencies,
    private val closeRuntime: () -> Unit,
) : AutoCloseable {
    override fun close() {
        try {
            connection.close()
        } finally {
            closeRuntime()
        }
    }
}

private fun openEmbeddedRuntime(): DesktopRuntimeSession {
    val endpoint = selectEndpoint() as DesktopServerEndpoint.LocalInProcess
    val context =
        SpringApplicationBuilder(VisualAgentApplication::class.java)
            .web(WebApplicationType.NONE)
            .properties("visualagent.server.in-process-name=${endpoint.name}")
            .run("--visualagent.server.port=0")
    try {
        val server = context.getBean(VisualAgentGrpcServer::class.java)
        val connection = LocalApplicationConnection(server.inProcessServerName())
        return DesktopRuntimeSession(
            connection = connection,
            loadDependencies = {
                ComposeApplicationDependencies(
                    applicationPort = connection.application,
                    beanDefinitionCount = context.beanDefinitionCount,
                    clientImagePort = LocalClientImagePort(),
                    clientRuntimeDiagnostics = JvmClientRuntimeDiagnosticsPort(),
                    clientProcessInventoryDiagnostics = JvmClientProcessInventoryDiagnosticsPort(),
                    clientDirectoryAccess = connection.clientDirectoryAccess,
                )
            },
            closeRuntime = context::close,
        )
    } catch (failure: Exception) {
        try {
            context.close()
        } catch (cleanupFailure: Exception) {
            failure.addSuppressed(cleanupFailure)
        }
        throw failure
    }
}
