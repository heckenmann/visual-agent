package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.protocol.LayoutWindowState
import de.heckenmann.visualagent.protocol.WorkspaceLayoutPort
import de.heckenmann.visualagent.protocol.toLayoutPosition
import de.heckenmann.visualagent.protocol.toLayoutSize
import de.heckenmann.visualagent.protocol.toLayoutWindow
import de.heckenmann.visualagent.protocol.toWire
import de.heckenmann.visualagent.protocol.v1.DesktopLayoutWindow
import de.heckenmann.visualagent.protocol.v1.DesktopWorkspaceLayoutServiceGrpc
import de.heckenmann.visualagent.protocol.v1.WorkspaceLayoutAck
import de.heckenmann.visualagent.protocol.v1.WorkspaceLayoutApplyRequest
import de.heckenmann.visualagent.protocol.v1.WorkspaceLayoutBindRequest
import de.heckenmann.visualagent.protocol.v1.WorkspaceLayoutReportRequest
import de.heckenmann.visualagent.protocol.v1.WorkspaceLayoutReportResponse
import de.heckenmann.visualagent.protocol.v1.WorkspaceLayoutSaveStageRequest
import de.heckenmann.visualagent.protocol.v1.WorkspaceLayoutWindowStates
import io.grpc.Status
import io.grpc.stub.ServerCallStreamObserver
import io.grpc.stub.StreamObserver
import org.springframework.stereotype.Component

/** Serves desktop layout requests on the in-process endpoint only. */
@Component
class GrpcDesktopWorkspaceLayoutService(
    private val layout: WorkspaceLayoutPort,
) : DesktopWorkspaceLayoutServiceGrpc.DesktopWorkspaceLayoutServiceImplBase(),
    DesktopOnlyGrpcService {
    override fun report(
        request: WorkspaceLayoutReportRequest,
        responseObserver: StreamObserver<WorkspaceLayoutReportResponse>,
    ) = respond(responseObserver) { layout.report().toWire() }

    override fun bind(
        request: WorkspaceLayoutBindRequest,
        responseObserver: StreamObserver<WorkspaceLayoutAck>,
    ) = respond(responseObserver) {
        require(request.hasStage() && request.hasDesktop())
        layout.bind(
            request.stage.toLayoutSize(),
            request.desktop.toLayoutSize(),
            request.windowsList.map(DesktopLayoutWindow::toLayoutWindow),
        )
        WorkspaceLayoutAck.getDefaultInstance()
    }

    override fun apply(
        request: WorkspaceLayoutApplyRequest,
        responseObserver: StreamObserver<WorkspaceLayoutAck>,
    ) = respond(responseObserver) {
        layout.applyWindowStates(request.windowsList.map(DesktopLayoutWindow::toLayoutWindow), request.notifyListeners)
        WorkspaceLayoutAck.getDefaultInstance()
    }

    override fun saveStage(
        request: WorkspaceLayoutSaveStageRequest,
        responseObserver: StreamObserver<WorkspaceLayoutAck>,
    ) = respond(responseObserver) {
        require(request.hasStage())
        layout.saveStage(request.stage.toLayoutSize(), request.position.takeIf { request.hasPosition() }?.toLayoutPosition())
        WorkspaceLayoutAck.getDefaultInstance()
    }

    override fun watch(
        request: WorkspaceLayoutReportRequest,
        responseObserver: StreamObserver<WorkspaceLayoutWindowStates>,
    ) {
        val stream = responseObserver as ServerCallStreamObserver<WorkspaceLayoutWindowStates>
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
                    layout.addWindowStateListener { states ->
                        synchronized(lock) {
                            if (!stream.isCancelled) {
                                stream.onNext(
                                    WorkspaceLayoutWindowStates.newBuilder().addAllWindows(states.map(LayoutWindowState::toWire)).build(),
                                )
                            }
                        }
                    }
            } catch (_: Exception) {
                if (!stream.isCancelled) stream.onError(layoutFailure())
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
            } catch (_: IllegalArgumentException) {
                observer.onError(Status.INVALID_ARGUMENT.withDescription("Invalid workspace layout").asRuntimeException())
                return
            } catch (_: Exception) {
                observer.onError(layoutFailure())
                return
            }
        observer.onNext(result)
        observer.onCompleted()
    }

    private fun layoutFailure() = Status.INTERNAL.withDescription("Workspace layout operation failed").asRuntimeException()
}
