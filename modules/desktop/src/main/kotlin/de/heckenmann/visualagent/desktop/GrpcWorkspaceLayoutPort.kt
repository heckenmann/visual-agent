package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.LayoutPosition
import de.heckenmann.visualagent.protocol.LayoutSize
import de.heckenmann.visualagent.protocol.LayoutWindowState
import de.heckenmann.visualagent.protocol.WorkspaceLayoutPort
import de.heckenmann.visualagent.protocol.WorkspaceLayoutSnapshot
import de.heckenmann.visualagent.protocol.toLayoutWindow
import de.heckenmann.visualagent.protocol.toSnapshot
import de.heckenmann.visualagent.protocol.toWire
import de.heckenmann.visualagent.protocol.v1.DesktopLayoutWindow
import de.heckenmann.visualagent.protocol.v1.DesktopWorkspaceLayoutServiceGrpc
import de.heckenmann.visualagent.protocol.v1.WorkspaceLayoutApplyRequest
import de.heckenmann.visualagent.protocol.v1.WorkspaceLayoutBindRequest
import de.heckenmann.visualagent.protocol.v1.WorkspaceLayoutReportRequest
import de.heckenmann.visualagent.protocol.v1.WorkspaceLayoutSaveStageRequest
import de.heckenmann.visualagent.protocol.v1.WorkspaceLayoutWindowStates
import io.grpc.Channel
import io.grpc.Context
import io.grpc.Status
import io.grpc.stub.StreamObserver
import org.slf4j.LoggerFactory
import java.util.concurrent.TimeUnit

/** Client-only layout port; no application implementation can be passed to this adapter. */
internal class GrpcWorkspaceLayoutPort(
    private val channel: Channel,
) : WorkspaceLayoutPort {
    private val rpc = DesktopWorkspaceLayoutServiceGrpc.newBlockingStub(channel)

    override fun report(): WorkspaceLayoutSnapshot = unary().report(WorkspaceLayoutReportRequest.getDefaultInstance()).toSnapshot()

    override fun bind(
        stage: LayoutSize,
        desktop: LayoutSize,
        windows: List<LayoutWindowState>,
    ) {
        unary().bind(
            WorkspaceLayoutBindRequest
                .newBuilder()
                .setStage(stage.toWire())
                .setDesktop(desktop.toWire())
                .addAllWindows(windows.map(LayoutWindowState::toWire))
                .build(),
        )
    }

    override fun applyWindowStates(
        states: List<LayoutWindowState>,
        notifyListeners: Boolean,
    ) {
        unary().apply(
            WorkspaceLayoutApplyRequest
                .newBuilder()
                .addAllWindows(states.map(LayoutWindowState::toWire))
                .setNotifyListeners(notifyListeners)
                .build(),
        )
    }

    override fun saveStage(
        stage: LayoutSize,
        position: LayoutPosition?,
    ) {
        val request = WorkspaceLayoutSaveStageRequest.newBuilder().setStage(stage.toWire())
        position?.let { request.position = it.toWire() }
        unary().saveStage(request.build())
    }

    override fun addWindowStateListener(listener: (List<LayoutWindowState>) -> Unit): AutoCloseable {
        val context = Context.current().withCancellation()
        val observer =
            object : StreamObserver<WorkspaceLayoutWindowStates> {
                override fun onNext(value: WorkspaceLayoutWindowStates) {
                    if (!context.isCancelled) listener(value.windowsList.map(DesktopLayoutWindow::toLayoutWindow))
                }

                override fun onError(error: Throwable) {
                    val status = Status.fromThrowable(error).code
                    if (!context.isCancelled && status != Status.Code.CANCELLED) {
                        logger.warn("Desktop layout updates ended: {}", status)
                    }
                    context.cancel(null)
                }

                override fun onCompleted() {
                    context.cancel(null)
                }
            }
        try {
            context.run {
                DesktopWorkspaceLayoutServiceGrpc.newStub(channel).watch(WorkspaceLayoutReportRequest.getDefaultInstance(), observer)
            }
        } catch (failure: Exception) {
            context.cancel(null)
            throw failure
        }
        return AutoCloseable { context.cancel(null) }
    }

    private fun unary() = rpc.withDeadlineAfter(5, TimeUnit.SECONDS)

    private companion object {
        val logger = LoggerFactory.getLogger(GrpcWorkspaceLayoutPort::class.java)
    }
}
