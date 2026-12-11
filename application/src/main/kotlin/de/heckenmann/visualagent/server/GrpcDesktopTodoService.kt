package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.protocol.DesktopTodoAssignmentRequest
import de.heckenmann.visualagent.protocol.DesktopTodoContractRequest
import de.heckenmann.visualagent.protocol.DesktopTodoDescriptionRequest
import de.heckenmann.visualagent.protocol.DesktopTodoStatusRequest
import de.heckenmann.visualagent.protocol.TodoPort
import de.heckenmann.visualagent.protocol.TodoUpdate
import de.heckenmann.visualagent.protocol.toDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopTodoServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopTodoValue
import io.grpc.stub.ServerCallStreamObserver
import io.grpc.stub.StreamObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.reactor.mono
import kotlinx.serialization.json.Json
import org.springframework.stereotype.Component
import reactor.core.Disposable
import java.util.concurrent.atomic.AtomicReference

/** Keeps todo operations behind the same-process desktop transport. */
@Component
class GrpcDesktopTodoService(
    private val port: TodoPort,
) : DesktopTodoServiceGrpc.DesktopTodoServiceImplBase(),
    DesktopOnlyGrpcService {
    override fun list(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) { port.list() }

    override fun deletedSnapshots(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) { port.deletedSnapshots(Json.decodeFromString<Int>(request.json)) }

    override fun responseSnapshots(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) { port.responseSnapshots(Json.decodeFromString<Set<String>>(request.json)) }

    override fun agents(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) { port.agents() }

    override fun add(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) { port.add(Json.decodeFromString<String>(request.json)) }

    override fun addContract(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<DesktopTodoContractRequest>(request.json)
        port.addContract(input.description, input.contract, input.assignedAgentId)
    }

    override fun updateDescription(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<DesktopTodoDescriptionRequest>(request.json)
        port.updateDescription(input.todoId, input.description)
    }

    override fun update(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) { port.update(Json.decodeFromString<TodoUpdate>(request.json)) }

    override fun updateStatus(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<DesktopTodoStatusRequest>(request.json)
        port.updateStatus(input.todoId, input.status)
    }

    override fun updateAssignedAgent(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<DesktopTodoAssignmentRequest>(request.json)
        port.updateAssignedAgent(input.todoId, input.agentId)
    }

    override fun start(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) { port.start(Json.decodeFromString<String>(request.json)) }

    override fun stop(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) { port.stop(Json.decodeFromString<String>(request.json)) }

    override fun startAll(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) { port.startAll() }

    override fun stopAll(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) { port.stopAll() }

    override fun reorder(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) { port.reorder(Json.decodeFromString<List<String>>(request.json)) }

    override fun remove(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = respond(responseObserver) { port.remove(Json.decodeFromString<String>(request.json)) }

    override fun watchTodos(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = subscribe(responseObserver) { publish -> port.addListener { event -> publish(payload(event)) } }

    override fun watchProgress(
        request: DesktopTodoValue,
        responseObserver: StreamObserver<DesktopTodoValue>,
    ) = subscribe(responseObserver) { publish -> port.addProgressListener { event -> publish(payload(event)) } }

    private fun subscribe(
        observer: StreamObserver<DesktopTodoValue>,
        register: ((DesktopTodoValue) -> Unit) -> AutoCloseable,
    ) {
        val stream = observer as ServerCallStreamObserver<DesktopTodoValue>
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

    private inline fun <reified T> payload(value: T): DesktopTodoValue =
        DesktopTodoValue.newBuilder().setJson(Json.encodeToString(value)).build()

    private inline fun <reified T> respond(
        observer: StreamObserver<DesktopTodoValue>,
        crossinline operation: suspend () -> T,
    ) {
        val stream = observer as ServerCallStreamObserver<DesktopTodoValue>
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
