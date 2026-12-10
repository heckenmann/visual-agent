package de.heckenmann.visualagent.server

import io.grpc.Server
import io.grpc.inprocess.InProcessServerBuilder
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.util.concurrent.TimeUnit

/** Owns the embedded in-process gRPC server lifecycle. */
@Component
class VisualAgentGrpcServer(
    private val sessionService: VisualAgentGrpcSessionService,
    @Value("\${visualagent.server.in-process-name:visual-agent-local}") private val inProcessName: String,
    private val desktopServices: List<DesktopOnlyGrpcService> = emptyList(),
) : AutoCloseable {
    private var inProcessServer: Server? = null

    /** Starts the in-process endpoint after Spring has created all application services. */
    @jakarta.annotation.PostConstruct
    fun start() {
        if (inProcessServer != null) return
        inProcessServer =
            InProcessServerBuilder
                .forName(inProcessName)
                .directExecutor()
                .addService(sessionService)
                .apply { desktopServices.forEach { addService(it) } }
                .build()
                .start()
    }

    /** Returns the configured in-process transport name for a local desktop client. */
    fun inProcessServerName(): String = inProcessName

    /** Returns true when the local server has completed endpoint startup. */
    fun isReady(): Boolean = inProcessServer?.let { !it.isShutdown && !it.isTerminated } == true

    override fun close() {
        inProcessServer?.let { server ->
            server.shutdown()
            runCatching { server.awaitTermination(2, TimeUnit.SECONDS) }.fold(onSuccess = {}, onFailure = {})
        }
        inProcessServer = null
    }

    /** Stops the embedded gRPC server during Spring shutdown. */
    @jakarta.annotation.PreDestroy
    fun stop() = close()
}
