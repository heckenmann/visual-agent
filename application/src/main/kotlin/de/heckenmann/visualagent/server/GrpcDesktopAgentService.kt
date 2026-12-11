package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.protocol.AgentPort
import de.heckenmann.visualagent.protocol.DesktopAgentCreateRequest
import de.heckenmann.visualagent.protocol.DesktopAgentToolSelection
import de.heckenmann.visualagent.protocol.DesktopAgentUpdateRequest
import de.heckenmann.visualagent.protocol.toDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopAgentServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopAgentValue
import io.grpc.stub.ServerCallStreamObserver
import io.grpc.stub.StreamObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.reactor.mono
import kotlinx.serialization.json.Json
import org.springframework.stereotype.Component
import reactor.core.Disposable
import java.util.concurrent.atomic.AtomicReference

/** Keeps agent operations behind the same-process desktop transport. */
@Component
class GrpcDesktopAgentService(
    private val port: AgentPort,
) : DesktopAgentServiceGrpc.DesktopAgentServiceImplBase(),
    DesktopOnlyGrpcService {
    override fun list(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) { port.list() }

    override fun create(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<DesktopAgentCreateRequest>(request.json)
        port.create(input.name, input.role, input.templateName)
    }

    override fun update(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<DesktopAgentUpdateRequest>(request.json)
        port.update(input.id, input.name, input.role, input.config)
    }

    override fun delete(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) { port.delete(Json.decodeFromString<String>(request.json)) }

    override fun activeJobCount(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) { port.activeJobCount(Json.decodeFromString<String>(request.json)) }

    override fun executionSnapshot(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) { port.executionSnapshot() }

    override fun pauseAll(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) { port.pauseAll() }

    override fun resumeAll(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) { port.resumeAll() }

    override fun pause(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) { port.pause(Json.decodeFromString<String>(request.json)) }

    override fun resume(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) { port.resume(Json.decodeFromString<String>(request.json)) }

    override fun toolsFor(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) { port.toolsFor(Json.decodeFromString<String>(request.json)) }

    override fun toolDefinitions(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) { port.toolDefinitions() }

    override fun mainAgentTools(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) { port.mainAgentTools() }

    override fun setMainAgentTool(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<DesktopAgentToolSelection>(request.json)
        port.setMainAgentTool(input.id, input.selected)
    }

    override fun approveMainCertificateTool(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = respond(responseObserver) { port.approveMainCertificateTool(Json.decodeFromString<String>(request.json)) }

    override fun watchExecution(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = subscribe(responseObserver) { publish -> port.addExecutionListener { event -> publish(payload(event)) } }

    override fun watchChanges(
        request: DesktopAgentValue,
        responseObserver: StreamObserver<DesktopAgentValue>,
    ) = subscribe(responseObserver) { publish -> port.addChangeListener { publish(DesktopAgentValue.getDefaultInstance()) } }

    private fun subscribe(
        observer: StreamObserver<DesktopAgentValue>,
        register: ((DesktopAgentValue) -> Unit) -> AutoCloseable,
    ) {
        val stream = observer as ServerCallStreamObserver<DesktopAgentValue>
        val lock = Any()
        var registration: AutoCloseable? = null
        stream.setOnCancelHandler {
            val active = synchronized(lock) { registration.also { registration = null } }
            active?.close()
        }
        synchronized(lock) {
            if (stream.isCancelled) return
            try {
                registration =
                    register { value ->
                        synchronized(lock) { if (!stream.isCancelled) stream.onNext(value) }
                    }
            } catch (failure: Exception) {
                if (!stream.isCancelled) stream.onError(failure.toDesktopRpcFailure())
            }
        }
    }

    private inline fun <reified T> payload(value: T): DesktopAgentValue =
        DesktopAgentValue.newBuilder().setJson(Json.encodeToString(value)).build()

    private inline fun <reified T> respond(
        observer: StreamObserver<DesktopAgentValue>,
        crossinline operation: suspend () -> T,
    ) {
        val stream = observer as ServerCallStreamObserver<DesktopAgentValue>
        val subscription = AtomicReference<Disposable?>()
        stream.setOnCancelHandler { subscription.getAndSet(null)?.dispose() }
        val active =
            mono(Dispatchers.IO) { payload(operation()) }.subscribe(
                {
                    if (!stream.isCancelled) {
                        stream.onNext(it)
                        stream.onCompleted()
                    }
                },
                { if (!stream.isCancelled) stream.onError(it.toDesktopRpcFailure()) },
            )
        subscription.set(active)
        if (stream.isCancelled) subscription.getAndSet(null)?.dispose()
    }
}
