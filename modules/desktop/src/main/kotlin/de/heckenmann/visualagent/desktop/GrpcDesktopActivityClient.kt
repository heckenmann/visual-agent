package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.ActivityPort
import de.heckenmann.visualagent.protocol.AgentActivity
import de.heckenmann.visualagent.protocol.DownloadActivity
import de.heckenmann.visualagent.protocol.ToolActivity
import de.heckenmann.visualagent.protocol.v1.ActivityCancelRequest
import de.heckenmann.visualagent.protocol.v1.ActivityEvent
import de.heckenmann.visualagent.protocol.v1.ActivityRequest
import de.heckenmann.visualagent.protocol.v1.DesktopActivityServiceGrpc
import io.grpc.Channel
import io.grpc.Context
import io.grpc.Status
import io.grpc.stub.StreamObserver
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.util.concurrent.TimeUnit

/** Supplies live activity updates without retaining a direct application port. */
internal class GrpcDesktopActivityClient(
    channel: Channel,
) : ActivityPort {
    private val request = ActivityRequest.getDefaultInstance()
    private val unary = DesktopActivityServiceGrpc.newBlockingStub(channel)
    private val streaming = DesktopActivityServiceGrpc.newStub(channel)

    override fun addToolListener(listener: (ToolActivity) -> Unit): AutoCloseable =
        watch(streaming::watchTools) { listener(Json.decodeFromString(it)) }

    override fun addAgentListener(listener: (AgentActivity) -> Unit): AutoCloseable =
        watch(streaming::watchAgents) { listener(Json.decodeFromString(it)) }

    override fun addDownloadListener(listener: (DownloadActivity) -> Unit): AutoCloseable =
        watch(streaming::watchDownloads) { listener(Json.decodeFromString(it)) }

    override fun activeToolActivities(): List<ToolActivity> =
        unary
            .withDeadlineAfter(5, TimeUnit.SECONDS)
            .activeTools(request)
            .toolsList
            .map { Json.decodeFromString(it.json) }

    override fun cancelToolExecution(
        executionId: String,
        requestId: String?,
    ): Boolean =
        unary
            .withDeadlineAfter(5, TimeUnit.SECONDS)
            .cancelTool(
                ActivityCancelRequest
                    .newBuilder()
                    .setExecutionId(executionId)
                    .apply { requestId?.let { setRequestId(it) } }
                    .build(),
            ).cancelled

    private fun watch(
        start: (ActivityRequest, StreamObserver<ActivityEvent>) -> Unit,
        consume: (String) -> Unit,
    ): AutoCloseable {
        val context = Context.current().withCancellation()
        val observer =
            object : StreamObserver<ActivityEvent> {
                override fun onNext(value: ActivityEvent) {
                    if (!context.isCancelled) consume(value.json)
                }

                override fun onError(error: Throwable) {
                    val status = Status.fromThrowable(error).code
                    if (!context.isCancelled && status != Status.Code.CANCELLED) {
                        logger.warn("Desktop activity updates ended: {}", status)
                    }
                    context.cancel(null)
                }

                override fun onCompleted() {
                    context.cancel(null)
                }
            }
        try {
            context.run { start(request, observer) }
        } catch (failure: Exception) {
            context.cancel(null)
            throw failure
        }
        return AutoCloseable { context.cancel(null) }
    }

    private companion object {
        val logger = LoggerFactory.getLogger(GrpcDesktopActivityClient::class.java)
    }
}
