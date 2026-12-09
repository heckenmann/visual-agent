package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.CertificateTrustPort
import de.heckenmann.visualagent.protocol.DesktopImportCaRequest
import de.heckenmann.visualagent.protocol.DesktopImportEndpointRequest
import de.heckenmann.visualagent.protocol.DesktopRemoveCertificateRequest
import de.heckenmann.visualagent.protocol.PresentedCertificateChain
import de.heckenmann.visualagent.protocol.TerminalConsentPort
import de.heckenmann.visualagent.protocol.TerminalConsentSnapshot
import de.heckenmann.visualagent.protocol.TrustedCertificate
import de.heckenmann.visualagent.protocol.fromDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopAdminValue
import de.heckenmann.visualagent.protocol.v1.DesktopAdministrationServiceGrpc
import io.grpc.Channel
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit

/** Discovers optional direct-user controls over gRPC and sends only confirmed action requests. */
internal class GrpcDesktopAdministrationClient(
    channel: Channel,
) : TerminalConsentPort,
    CertificateTrustPort {
    private val stub = DesktopAdministrationServiceGrpc.newBlockingStub(channel)
    private val empty = DesktopAdminValue.getDefaultInstance()
    private val availability by lazy { call { it.capabilities(empty) } }

    val terminalOrNull: TerminalConsentPort? get() = takeIf { availability.terminal }

    val certificatesOrNull: CertificateTrustPort? get() = takeIf { availability.certificates }

    override fun snapshot(): TerminalConsentSnapshot = Json.decodeFromString(call { it.terminalSnapshot(empty).json })

    override fun setEnabled(enabled: Boolean): TerminalConsentSnapshot =
        Json.decodeFromString(call { it.setTerminalEnabled(payload(enabled)).json })

    override fun list(): List<TrustedCertificate> = Json.decodeFromString(call { it.listCertificates(empty).json })

    override fun importCa(
        alias: String,
        pem: String,
    ): TrustedCertificate = Json.decodeFromString(call { it.importCa(payload(DesktopImportCaRequest(alias, pem))).json })

    override fun exportCertificate(alias: String): String? = Json.decodeFromString(call { it.exportCertificate(payload(alias)).json })

    override fun removeCertificate(
        alias: String,
        sha256: String,
    ): Boolean = Json.decodeFromString(call { it.removeCertificate(payload(DesktopRemoveCertificateRequest(alias, sha256))).json })

    override fun reviewEndpoint(baseUrl: String): PresentedCertificateChain =
        Json.decodeFromString(call { it.reviewEndpoint(payload(baseUrl)).json })

    override fun importEndpointCertificates(
        baseUrl: String,
        reviewedFingerprints: List<String>,
        selectedFingerprints: Set<String>,
    ) {
        call { it.importEndpointCertificates(payload(DesktopImportEndpointRequest(baseUrl, reviewedFingerprints, selectedFingerprints))) }
    }

    private inline fun <reified T> payload(value: T): DesktopAdminValue =
        DesktopAdminValue.newBuilder().setJson(Json.encodeToString(value)).build()

    private fun <T> call(block: (DesktopAdministrationServiceGrpc.DesktopAdministrationServiceBlockingStub) -> T): T =
        try {
            block(stub.withDeadlineAfter(30, TimeUnit.SECONDS))
        } catch (failure: Exception) {
            throw failure.fromDesktopRpcFailure()
        }
}
