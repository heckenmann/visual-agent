package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.Agent
import de.heckenmann.visualagent.protocol.AgentConfig
import de.heckenmann.visualagent.protocol.AgentExecutionSnapshot
import de.heckenmann.visualagent.protocol.AgentPort
import de.heckenmann.visualagent.protocol.DesktopAgentCreateRequest
import de.heckenmann.visualagent.protocol.DesktopAgentToolSelection
import de.heckenmann.visualagent.protocol.DesktopAgentUpdateRequest
import de.heckenmann.visualagent.protocol.MainAgentToolSetting
import de.heckenmann.visualagent.protocol.ToolDefinition
import de.heckenmann.visualagent.protocol.fromDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopAgentServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopAgentValue
import io.grpc.Channel
import io.grpc.Context
import io.grpc.Status
import io.grpc.stub.StreamObserver
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.util.concurrent.TimeUnit

/** Receives agent state exclusively over the local gRPC channel. */
internal class GrpcDesktopAgentClient(
    channel: Channel,
) : AgentPort {
    private val blocking = DesktopAgentServiceGrpc.newBlockingStub(channel)
    private val future = DesktopAgentServiceGrpc.newFutureStub(channel)
    private val async = DesktopAgentServiceGrpc.newStub(channel)
    private val empty = DesktopAgentValue.getDefaultInstance()

    override fun list(): List<Agent> = Json.decodeFromString(call { it.list(empty).json })

    override fun create(
        name: String,
        role: String,
        templateName: String,
    ): Agent = Json.decodeFromString(call { it.create(payload(DesktopAgentCreateRequest(name, role, templateName))).json })

    override fun update(
        id: String,
        name: String,
        role: String,
        config: AgentConfig,
    ): Agent? = Json.decodeFromString(call { it.update(payload(DesktopAgentUpdateRequest(id, name, role, config))).json })

    override fun delete(id: String): Boolean = Json.decodeFromString(call { it.delete(payload(id)).json })

    override fun activeJobCount(agentId: String): Int = Json.decodeFromString(call { it.activeJobCount(payload(agentId)).json })

    override fun executionSnapshot(): AgentExecutionSnapshot = Json.decodeFromString(call { it.executionSnapshot(empty).json })

    override suspend fun pauseAll(): AgentExecutionSnapshot = Json.decodeFromString(future.pauseAll(empty).awaitRpc().json)

    override suspend fun resumeAll(): AgentExecutionSnapshot = Json.decodeFromString(future.resumeAll(empty).awaitRpc().json)

    override suspend fun pause(agentId: String): AgentExecutionSnapshot =
        Json.decodeFromString(future.pause(payload(agentId)).awaitRpc().json)

    override suspend fun resume(agentId: String): AgentExecutionSnapshot =
        Json.decodeFromString(future.resume(payload(agentId)).awaitRpc().json)

    override fun toolsFor(agentId: String): Set<String> = Json.decodeFromString(call { it.toolsFor(payload(agentId)).json })

    override fun toolDefinitions(): List<ToolDefinition> = Json.decodeFromString(call { it.toolDefinitions(empty).json })

    override fun mainAgentTools(): List<MainAgentToolSetting> = Json.decodeFromString(call { it.mainAgentTools(empty).json })

    override fun setMainAgentTool(
        id: String,
        selected: Boolean,
    ): Unit = Json.decodeFromString(call { it.setMainAgentTool(payload(DesktopAgentToolSelection(id, selected))).json })

    override fun approveMainCertificateTool(id: String): Unit =
        Json.decodeFromString(call { it.approveMainCertificateTool(payload(id)).json })

    override fun addExecutionListener(listener: (AgentExecutionSnapshot) -> Unit): AutoCloseable =
        watch(async::watchExecution) { listener(Json.decodeFromString(it.json)) }

    override fun addChangeListener(listener: () -> Unit): AutoCloseable = watch(async::watchChanges) { listener() }

    private fun watch(
        start: (DesktopAgentValue, StreamObserver<DesktopAgentValue>) -> Unit,
        consume: (DesktopAgentValue) -> Unit,
    ): AutoCloseable {
        val context = Context.current().withCancellation()
        val observer =
            object : StreamObserver<DesktopAgentValue> {
                override fun onNext(value: DesktopAgentValue) {
                    if (!context.isCancelled) consume(value)
                }

                override fun onError(error: Throwable) {
                    val status = Status.fromThrowable(error).code
                    if (!context.isCancelled && status != Status.Code.CANCELLED) logger.warn("Desktop agent updates ended: {}", status)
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

    private inline fun <reified T> payload(value: T): DesktopAgentValue =
        DesktopAgentValue.newBuilder().setJson(Json.encodeToString(value)).build()

    private fun <T> call(block: (DesktopAgentServiceGrpc.DesktopAgentServiceBlockingStub) -> T): T =
        try {
            block(blocking.withDeadlineAfter(30, TimeUnit.SECONDS))
        } catch (failure: Exception) {
            throw failure.fromDesktopRpcFailure()
        }

    private companion object {
        val logger = LoggerFactory.getLogger(GrpcDesktopAgentClient::class.java)
    }
}
