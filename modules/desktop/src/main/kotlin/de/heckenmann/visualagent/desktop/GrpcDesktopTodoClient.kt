package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.AgentSummary
import de.heckenmann.visualagent.protocol.DesktopTodoAssignmentRequest
import de.heckenmann.visualagent.protocol.DesktopTodoContractRequest
import de.heckenmann.visualagent.protocol.DesktopTodoDescriptionRequest
import de.heckenmann.visualagent.protocol.DesktopTodoStatusRequest
import de.heckenmann.visualagent.protocol.TodoChange
import de.heckenmann.visualagent.protocol.TodoItem
import de.heckenmann.visualagent.protocol.TodoPort
import de.heckenmann.visualagent.protocol.TodoProgress
import de.heckenmann.visualagent.protocol.TodoResponseSnapshot
import de.heckenmann.visualagent.protocol.TodoState
import de.heckenmann.visualagent.protocol.TodoUpdate
import de.heckenmann.visualagent.protocol.fromDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopTodoServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopTodoValue
import de.heckenmann.visualagent.task.TaskContract
import io.grpc.Channel
import io.grpc.Context
import io.grpc.Status
import io.grpc.stub.StreamObserver
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.util.concurrent.TimeUnit

/** Receives todo state exclusively over the local gRPC channel. */
internal class GrpcDesktopTodoClient(
    channel: Channel,
) : TodoPort {
    private val blocking = DesktopTodoServiceGrpc.newBlockingStub(channel)
    private val async = DesktopTodoServiceGrpc.newStub(channel)
    private val empty = DesktopTodoValue.getDefaultInstance()

    override fun list(): List<TodoItem> = Json.decodeFromString(call { it.list(empty).json })

    override fun deletedSnapshots(limit: Int): List<TodoItem> = Json.decodeFromString(call { it.deletedSnapshots(payload(limit)).json })

    override fun responseSnapshots(todoIds: Set<String>): List<TodoResponseSnapshot> =
        Json.decodeFromString(call { it.responseSnapshots(payload(todoIds)).json })

    override fun agents(): List<AgentSummary> = Json.decodeFromString(call { it.agents(empty).json })

    override fun add(description: String): TodoItem = Json.decodeFromString(call { it.add(payload(description)).json })

    override fun addContract(
        description: String,
        contract: TaskContract,
        assignedAgentId: String?,
    ): TodoItem =
        Json.decodeFromString(call { it.addContract(payload(DesktopTodoContractRequest(description, contract, assignedAgentId))).json })

    override fun updateDescription(
        todoId: String,
        description: String,
    ): Boolean = Json.decodeFromString(call { it.updateDescription(payload(DesktopTodoDescriptionRequest(todoId, description))).json })

    override fun update(update: TodoUpdate): Boolean = Json.decodeFromString(call { it.update(payload(update)).json })

    override fun updateStatus(
        todoId: String,
        status: TodoState,
    ): Boolean = Json.decodeFromString(call { it.updateStatus(payload(DesktopTodoStatusRequest(todoId, status))).json })

    override fun updateAssignedAgent(
        todoId: String,
        agentId: String?,
    ): Boolean = Json.decodeFromString(call { it.updateAssignedAgent(payload(DesktopTodoAssignmentRequest(todoId, agentId))).json })

    override fun start(todoId: String): Boolean = Json.decodeFromString(call { it.start(payload(todoId)).json })

    override fun stop(todoId: String): Boolean = Json.decodeFromString(call { it.stop(payload(todoId)).json })

    override fun startAll(): Unit = Json.decodeFromString(call { it.startAll(empty).json })

    override fun stopAll(): Unit = Json.decodeFromString(call { it.stopAll(empty).json })

    override fun reorder(orderedIds: List<String>): Boolean = Json.decodeFromString(call { it.reorder(payload(orderedIds)).json })

    override fun remove(todoId: String): Boolean = Json.decodeFromString(call { it.remove(payload(todoId)).json })

    override fun addListener(listener: (TodoChange) -> Unit): AutoCloseable =
        watch(async::watchTodos) { listener(Json.decodeFromString(it.json)) }

    override fun addProgressListener(listener: (TodoProgress) -> Unit): AutoCloseable =
        watch(async::watchProgress) { listener(Json.decodeFromString(it.json)) }

    private fun watch(
        start: (DesktopTodoValue, StreamObserver<DesktopTodoValue>) -> Unit,
        consume: (DesktopTodoValue) -> Unit,
    ): AutoCloseable {
        val context = Context.current().withCancellation()
        val observer =
            object : StreamObserver<DesktopTodoValue> {
                override fun onNext(value: DesktopTodoValue) {
                    if (!context.isCancelled) consume(value)
                }

                override fun onError(error: Throwable) {
                    val status = Status.fromThrowable(error).code
                    if (!context.isCancelled && status != Status.Code.CANCELLED) logger.warn("Desktop todo updates ended: {}", status)
                    context.cancel(null)
                }

                override fun onCompleted() {
                    context.cancel(null)
                }
            }
        try {
            context.run { start(empty, observer) }
        } catch (failure: Exception) {
            context.cancel(null)
            throw failure
        }
        return AutoCloseable { context.cancel(null) }
    }

    private inline fun <reified T> payload(value: T): DesktopTodoValue =
        DesktopTodoValue.newBuilder().setJson(Json.encodeToString(value)).build()

    private fun <T> call(block: (DesktopTodoServiceGrpc.DesktopTodoServiceBlockingStub) -> T): T =
        try {
            block(blocking.withDeadlineAfter(30, TimeUnit.SECONDS))
        } catch (failure: Exception) {
            throw failure.fromDesktopRpcFailure()
        }

    private companion object {
        val logger = LoggerFactory.getLogger(GrpcDesktopTodoClient::class.java)
    }
}
