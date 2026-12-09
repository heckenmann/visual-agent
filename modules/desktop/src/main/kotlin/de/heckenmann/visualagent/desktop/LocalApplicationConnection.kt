package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.ApplicationConnection
import de.heckenmann.visualagent.protocol.ApplicationPort
import de.heckenmann.visualagent.protocol.ClientDirectoryGrantAdministrationPort
import io.grpc.inprocess.InProcessChannelBuilder

/** Owns a same-process desktop channel without a direct application port or Spring object. */
internal class LocalApplicationConnection(
    private val serverName: String,
) : ApplicationConnection {
    @Volatile
    private var ready = false
    private val channel = InProcessChannelBuilder.forName(serverName).directExecutor().build()
    private val directory = GrpcDesktopDirectoryGrantAdministrationClient(channel)
    private val connected = GrpcDesktopApplicationPort(channel, directory)

    override val application: ApplicationPort
        get() {
            check(ready && !channel.isShutdown) { "The application connection is not ready" }
            return connected
        }

    /** File-picker operations use the same local transport as the other desktop ports. */
    val clientDirectoryAccess: ClientDirectoryGrantAdministrationPort
        get() {
            check(ready && !channel.isShutdown) { "The application connection is not ready" }
            return directory
        }

    override suspend fun awaitReady() {
        check(!channel.isShutdown) { "The application connection is closed" }
        awaitProtocolHandshake(DesktopServerEndpoint.LocalInProcess(serverName))
        check(!channel.isShutdown) { "The application connection is closed" }
        ready = true
    }

    override fun close() {
        ready = false
        channel.shutdownNow()
    }
}
