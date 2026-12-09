package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.protocol.UpdatePort
import de.heckenmann.visualagent.protocol.UpdateRequest
import de.heckenmann.visualagent.protocol.v1.DesktopInstallRequest
import de.heckenmann.visualagent.protocol.v1.DesktopUpdateRequest
import de.heckenmann.visualagent.protocol.v1.DesktopUpdateResult
import de.heckenmann.visualagent.protocol.v1.DesktopUpdateServiceGrpc
import io.grpc.Status
import io.grpc.stub.StreamObserver
import kotlinx.serialization.json.Json
import org.springframework.stereotype.Component

/** Uses the runtime's existing release validation and managed staging implementation. */
@Component
class GrpcDesktopUpdateService(
    private val updates: UpdatePort,
) : DesktopUpdateServiceGrpc.DesktopUpdateServiceImplBase(),
    DesktopOnlyGrpcService {
    override fun check(
        request: DesktopUpdateRequest,
        responseObserver: StreamObserver<DesktopUpdateResult>,
    ) = respond(responseObserver) { Json.encodeToString(updates.check(request.toUpdateRequest())) }

    override fun download(
        request: DesktopUpdateRequest,
        responseObserver: StreamObserver<DesktopUpdateResult>,
    ) = respond(responseObserver) { Json.encodeToString(updates.download(request.toUpdateRequest())) }

    override fun install(
        request: DesktopInstallRequest,
        responseObserver: StreamObserver<DesktopUpdateResult>,
    ) = respond(responseObserver) { Json.encodeToString(updates.install(request.stagedId)) }

    private fun respond(
        observer: StreamObserver<DesktopUpdateResult>,
        operation: () -> String,
    ) {
        val result =
            try {
                DesktopUpdateResult.newBuilder().setJson(operation()).build()
            } catch (_: Exception) {
                observer.onError(Status.INTERNAL.withDescription("Desktop update operation failed").asRuntimeException())
                return
            }
        observer.onNext(result)
        observer.onCompleted()
    }

    private fun DesktopUpdateRequest.toUpdateRequest() =
        UpdateRequest(
            includePrerelease,
            packageType.takeIf { hasPackageType() },
            releaseTag.takeIf { hasReleaseTag() },
            assetName.takeIf { hasAssetName() },
        )
}
