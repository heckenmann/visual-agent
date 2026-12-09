package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.protocol.ApplicationPort
import de.heckenmann.visualagent.protocol.v1.DesktopRuntimeAck
import de.heckenmann.visualagent.protocol.v1.DesktopRuntimeInformation
import de.heckenmann.visualagent.protocol.v1.DesktopRuntimeRequest
import de.heckenmann.visualagent.protocol.v1.DesktopRuntimeServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopRuntimeState
import io.grpc.Status
import io.grpc.stub.StreamObserver
import org.springframework.stereotype.Component

/** Serves desktop lifecycle operations only over the local transport. */
@Component
class GrpcDesktopRuntimeService(
    private val application: ApplicationPort,
) : DesktopRuntimeServiceGrpc.DesktopRuntimeServiceImplBase(),
    DesktopOnlyGrpcService {
    override fun readState(
        request: DesktopRuntimeRequest,
        responseObserver: StreamObserver<DesktopRuntimeState>,
    ) = respond(responseObserver) { DesktopRuntimeState.newBuilder().setClosing(application.lifecycle.closing).build() }

    override fun beginShutdown(
        request: DesktopRuntimeRequest,
        responseObserver: StreamObserver<DesktopRuntimeAck>,
    ) = respond(responseObserver) {
        application.lifecycle.beginShutdown()
        DesktopRuntimeAck.getDefaultInstance()
    }

    override fun cancelActiveWork(
        request: DesktopRuntimeRequest,
        responseObserver: StreamObserver<DesktopRuntimeAck>,
    ) = respond(responseObserver) {
        application.cancelActiveWork()
        DesktopRuntimeAck.getDefaultInstance()
    }

    override fun readInformation(
        request: DesktopRuntimeRequest,
        responseObserver: StreamObserver<DesktopRuntimeInformation>,
    ) = respond(responseObserver) {
        val info = application.applicationInformation.current()
        DesktopRuntimeInformation
            .newBuilder()
            .setVersion(info.version)
            .setRuntimeName(info.runtimeName)
            .setRuntimeVersion(info.runtimeVersion)
            .setOperatingSystem(info.operatingSystem)
            .setOperatingSystemVersion(info.operatingSystemVersion)
            .setArchitecture(info.architecture)
            .build()
    }

    private fun <T> respond(
        observer: StreamObserver<T>,
        operation: () -> T,
    ) {
        val result =
            try {
                operation()
            } catch (_: Exception) {
                observer.onError(Status.INTERNAL.withDescription("Desktop runtime operation failed").asRuntimeException())
                return
            }
        observer.onNext(result)
        observer.onCompleted()
    }
}
