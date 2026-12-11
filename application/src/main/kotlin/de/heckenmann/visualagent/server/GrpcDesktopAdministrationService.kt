package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.protocol.ApplicationPort
import de.heckenmann.visualagent.protocol.DesktopImportCaRequest
import de.heckenmann.visualagent.protocol.DesktopImportEndpointRequest
import de.heckenmann.visualagent.protocol.DesktopRemoveCertificateRequest
import de.heckenmann.visualagent.protocol.toDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopAdminCapabilities
import de.heckenmann.visualagent.protocol.v1.DesktopAdminValue
import de.heckenmann.visualagent.protocol.v1.DesktopAdministrationServiceGrpc
import io.grpc.stub.StreamObserver
import kotlinx.serialization.json.Json
import org.springframework.stereotype.Component

/** Direct-user controls remain subject to the existing terminal and certificate policies. */
@Component
class GrpcDesktopAdministrationService(
    private val application: ApplicationPort,
) : DesktopAdministrationServiceGrpc.DesktopAdministrationServiceImplBase(),
    DesktopOnlyGrpcService {
    override fun capabilities(
        request: DesktopAdminValue,
        responseObserver: StreamObserver<DesktopAdminCapabilities>,
    ) {
        responseObserver.onNext(
            DesktopAdminCapabilities
                .newBuilder()
                .setTerminal(application.serverTerminalConsent != null)
                .setCertificates(application.certificates != null)
                .build(),
        )
        responseObserver.onCompleted()
    }

    override fun terminalSnapshot(
        request: DesktopAdminValue,
        responseObserver: StreamObserver<DesktopAdminValue>,
    ) = value(responseObserver) { terminal().snapshot() }

    override fun setTerminalEnabled(
        request: DesktopAdminValue,
        responseObserver: StreamObserver<DesktopAdminValue>,
    ) = value(responseObserver) { terminal().setEnabled(Json.decodeFromString(request.json)) }

    override fun listCertificates(
        request: DesktopAdminValue,
        responseObserver: StreamObserver<DesktopAdminValue>,
    ) = value(responseObserver) { certificates().list() }

    override fun importCa(
        request: DesktopAdminValue,
        responseObserver: StreamObserver<DesktopAdminValue>,
    ) = value(responseObserver) {
        val input = Json.decodeFromString<DesktopImportCaRequest>(request.json)
        certificates().importCa(input.alias, input.pem)
    }

    override fun exportCertificate(
        request: DesktopAdminValue,
        responseObserver: StreamObserver<DesktopAdminValue>,
    ) = value(responseObserver) { certificates().exportCertificate(Json.decodeFromString(request.json)) }

    override fun removeCertificate(
        request: DesktopAdminValue,
        responseObserver: StreamObserver<DesktopAdminValue>,
    ) = value(responseObserver) {
        val input = Json.decodeFromString<DesktopRemoveCertificateRequest>(request.json)
        certificates().removeCertificate(input.alias, input.sha256)
    }

    override fun reviewEndpoint(
        request: DesktopAdminValue,
        responseObserver: StreamObserver<DesktopAdminValue>,
    ) = value(responseObserver) { certificates().reviewEndpoint(Json.decodeFromString(request.json)) }

    override fun importEndpointCertificates(
        request: DesktopAdminValue,
        responseObserver: StreamObserver<DesktopAdminValue>,
    ) = value(responseObserver) {
        val input = Json.decodeFromString<DesktopImportEndpointRequest>(request.json)
        certificates().importEndpointCertificates(input.baseUrl, input.reviewedFingerprints, input.selectedFingerprints)
    }

    private fun terminal() = checkNotNull(application.serverTerminalConsent)

    private fun certificates() = checkNotNull(application.certificates)

    private inline fun <reified T> value(
        observer: StreamObserver<DesktopAdminValue>,
        operation: () -> T,
    ) {
        val result =
            try {
                DesktopAdminValue.newBuilder().setJson(Json.encodeToString(operation())).build()
            } catch (failure: Exception) {
                observer.onError(failure.toDesktopRpcFailure())
                return
            }
        observer.onNext(result)
        observer.onCompleted()
    }
}
