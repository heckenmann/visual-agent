/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.application

import de.heckenmann.danny.protocol.ApplicationPort
import de.heckenmann.danny.protocol.ClientDirectoryCapabilityRegistration
import de.heckenmann.danny.protocol.ClientDirectoryGrantAdministrationPort
import de.heckenmann.danny.protocol.ClientImagePort
import de.heckenmann.danny.protocol.ClientProcessInventoryDiagnosticsPort
import de.heckenmann.danny.protocol.ClientRuntimeDiagnosticsPort
import de.heckenmann.danny.protocol.ConversationImageResolution
import de.heckenmann.danny.protocol.DirectoryAccessMode

/** Protocol-only dependencies supplied by the desktop host to the Compose shell. */
data class ComposeApplicationDependencies(
    /** Server-facing protocol boundary used by the desktop Compose application. */
    val applicationPort: ApplicationPort,
    /** Number of Spring bean definitions observed by the desktop host. */
    val beanDefinitionCount: Int = 0,
    /** Client-owned image resolver supplied by the active desktop connection. */
    val clientImagePort: ClientImagePort = UnavailableClientImagePort,
    /** Client-owned directory grant administration supplied by the desktop host. */
    val clientDirectoryAccess: ClientDirectoryGrantAdministrationPort = UnavailableClientDirectoryGrantAdministrationPort,
    /** Optional request-scoped client runtime diagnostics provider. */
    val clientRuntimeDiagnostics: ClientRuntimeDiagnosticsPort = ClientRuntimeDiagnosticsPort { null },
    /** Optional request-scoped client process inventory diagnostics provider. */
    val clientProcessInventoryDiagnostics: ClientProcessInventoryDiagnosticsPort = ClientProcessInventoryDiagnosticsPort { null },
)

private object UnavailableClientImagePort : ClientImagePort {
    override suspend fun resolveImage(source: String): ConversationImageResolution =
        ConversationImageResolution.Rejected("Client image loading is not available")
}

private object UnavailableClientDirectoryGrantAdministrationPort : ClientDirectoryGrantAdministrationPort {
    override fun prepareDirectoryGrant(
        absolutePath: String,
        mode: DirectoryAccessMode,
    ): ClientDirectoryCapabilityRegistration = error("Client directory access is not available")

    override fun reactivateDirectoryGrant(
        grantId: String,
        absolutePath: String,
        mode: DirectoryAccessMode,
    ): ClientDirectoryCapabilityRegistration = error("Client directory access is not available")

    override fun revokeDirectoryGrant(grantId: String) = Unit
}
