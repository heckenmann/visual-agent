package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.protocol.ActivityPort
import de.heckenmann.visualagent.protocol.v1.ActivityCancelRequest
import de.heckenmann.visualagent.protocol.v1.ActivityCancelResponse
import de.heckenmann.visualagent.protocol.v1.ActivityEvent
import de.heckenmann.visualagent.protocol.v1.ActivityRequest
import de.heckenmann.visualagent.protocol.v1.ActivitySnapshot
import de.heckenmann.visualagent.protocol.v1.DesktopActivityServiceGrpc
import io.grpc.Status
import io.grpc.stub.ServerCallStreamObserver
import io.grpc.stub.StreamObserver
import kotlinx.serialization.json.Json
import org.springframework.stereotype.Component

/** Supplies live application events only to the same-process desktop client. */
@Component
class GrpcDesktopActivityService(
    private val activity: ActivityPort,
) : DesktopActivityServiceGrpc.DesktopActivityServiceImplBase(),
    DesktopOnlyGrpcService {
    override fun watchTools(
        request: ActivityRequest,
        responseObserver: StreamObserver<ActivityEvent>,
    ) = subscribe(responseObserver, activity::addToolListener) { event(Json.encodeToString(it)) }

    override fun watchAgents(
        request: ActivityRequest,
        responseObserver: StreamObserver<ActivityEvent>,
    ) = subscribe(responseObserver, activity::addAgentListener) { event(Json.encodeToString(it)) }

    override fun watchDownloads(
        request: ActivityRequest,
        responseObserver: StreamObserver<ActivityEvent>,
    ) = subscribe(responseObserver, activity::addDownloadListener) { event(Json.encodeToString(it)) }

    override fun activeTools(
        request: ActivityRequest,
        responseObserver: StreamObserver<ActivitySnapshot>,
    ) = respond(responseObserver) {
        ActivitySnapshot.newBuilder().addAllTools(activity.activeToolActivities().map { event(Json.encodeToString(it)) }).build()
    }

    override fun cancelTool(
        request: ActivityCancelRequest,
        responseObserver: StreamObserver<ActivityCancelResponse>,
    ) = respond(responseObserver) {
        val requestId = request.requestId.takeIf { request.hasRequestId() }
        val cancelled = activity.cancelToolExecution(request.executionId, requestId)
        ActivityCancelResponse.newBuilder().setCancelled(cancelled).build()
    }

    private fun event(json: String): ActivityEvent = ActivityEvent.newBuilder().setJson(json).build()

    private fun <T> subscribe(
        observer: StreamObserver<ActivityEvent>,
        register: ((T) -> Unit) -> AutoCloseable,
        encode: (T) -> ActivityEvent,
    ) {
        val stream = observer as ServerCallStreamObserver<ActivityEvent>
        val lock = Any()
        var subscription: AutoCloseable? = null
        stream.setOnCancelHandler {
            val active = synchronized(lock) { subscription.also { subscription = null } }
            active?.close()
        }
        synchronized(lock) {
            if (stream.isCancelled) return
            try {
                subscription =
                    register { item ->
                        synchronized(lock) {
                            if (!stream.isCancelled) stream.onNext(encode(item))
                        }
                    }
            } catch (_: Exception) {
                if (!stream.isCancelled) stream.onError(activityFailure())
            }
        }
    }

    private fun <T> respond(
        observer: StreamObserver<T>,
        operation: () -> T,
    ) {
        val result =
            try {
                operation()
            } catch (_: Exception) {
                observer.onError(activityFailure())
                return
            }
        observer.onNext(result)
        observer.onCompleted()
    }

    private fun activityFailure() = Status.INTERNAL.withDescription("Desktop activity operation failed").asRuntimeException()
}
