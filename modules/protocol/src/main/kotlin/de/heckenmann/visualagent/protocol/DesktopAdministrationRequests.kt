package de.heckenmann.visualagent.protocol

import kotlinx.serialization.Serializable

/** Arguments of an explicit import of one public CA certificate. */
@Serializable
data class DesktopImportCaRequest(
    val alias: String,
    val pem: String,
)

/** Arguments of an explicit removal, guarded by its reviewed fingerprint. */
@Serializable
data class DesktopRemoveCertificateRequest(
    val alias: String,
    val sha256: String,
)

/** Arguments of an explicit import from a reviewed endpoint. */
@Serializable
data class DesktopImportEndpointRequest(
    val baseUrl: String,
    val reviewedFingerprints: List<String>,
    val selectedFingerprints: Set<String>,
)
