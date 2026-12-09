package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.ClientDirectoryCapabilityRegistration
import de.heckenmann.visualagent.protocol.ClientDirectoryGrantAdministrationPort
import de.heckenmann.visualagent.protocol.DesktopClientGrant
import de.heckenmann.visualagent.protocol.DesktopDirectoryChildren
import de.heckenmann.visualagent.protocol.DesktopPrepareGrant
import de.heckenmann.visualagent.protocol.DesktopReactivateGrant
import de.heckenmann.visualagent.protocol.DesktopServerGrant
import de.heckenmann.visualagent.protocol.DesktopUpdateGrant
import de.heckenmann.visualagent.protocol.DirectoryAccessMode
import de.heckenmann.visualagent.protocol.DirectoryGrantAdministrationPort
import de.heckenmann.visualagent.protocol.DirectoryGrantView
import de.heckenmann.visualagent.protocol.ServerDirectoryPickerPage
import de.heckenmann.visualagent.protocol.fromDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopDirectoryGrantAdministrationServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopDirectoryGrantAdministrationValue
import io.grpc.Channel
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit

/** Receives directorygrantadministration state exclusively over the local gRPC channel. */
internal class GrpcDesktopDirectoryGrantAdministrationClient(
    channel: Channel,
) : DirectoryGrantAdministrationPort,
    ClientDirectoryGrantAdministrationPort {
    private val blocking = DesktopDirectoryGrantAdministrationServiceGrpc.newBlockingStub(channel)
    private val empty = DesktopDirectoryGrantAdministrationValue.getDefaultInstance()

    override fun listGrants(): List<DirectoryGrantView> = Json.decodeFromString(call { it.listGrants(empty).json })

    override fun listServerDirectoryRoots(pageToken: String?): ServerDirectoryPickerPage =
        Json.decodeFromString(call { it.listServerDirectoryRoots(payload(pageToken)).json })

    override fun listServerDirectoryChildren(
        selectionId: String,
        pageToken: String?,
    ): ServerDirectoryPickerPage =
        Json.decodeFromString(call { it.listServerDirectoryChildren(payload(DesktopDirectoryChildren(selectionId, pageToken))).json })

    override fun addServerGrant(
        selectionId: String,
        displayName: String,
        mode: DirectoryAccessMode,
    ): DirectoryGrantView =
        Json.decodeFromString(call { it.addServerGrant(payload(DesktopServerGrant(selectionId, displayName, mode))).json })

    override fun addClientGrant(
        registration: ClientDirectoryCapabilityRegistration,
        displayName: String,
        mode: DirectoryAccessMode,
    ): DirectoryGrantView =
        Json.decodeFromString(call { it.addClientGrant(payload(DesktopClientGrant(registration, displayName, mode))).json })

    override fun reactivateClientGrant(registration: ClientDirectoryCapabilityRegistration): DirectoryGrantView =
        Json.decodeFromString(call { it.reactivateClientGrant(payload(registration)).json })

    override fun updateGrant(
        id: String,
        displayName: String,
        mode: DirectoryAccessMode,
    ): DirectoryGrantView = Json.decodeFromString(call { it.updateGrant(payload(DesktopUpdateGrant(id, displayName, mode))).json })

    override fun removeGrant(id: String): Boolean = Json.decodeFromString(call { it.removeGrant(payload(id)).json })

    override fun prepareDirectoryGrant(
        absolutePath: String,
        mode: DirectoryAccessMode,
    ): ClientDirectoryCapabilityRegistration =
        Json.decodeFromString(call { it.prepareDirectoryGrant(payload(DesktopPrepareGrant(absolutePath, mode))).json })

    override fun reactivateDirectoryGrant(
        grantId: String,
        absolutePath: String,
        mode: DirectoryAccessMode,
    ): ClientDirectoryCapabilityRegistration =
        Json.decodeFromString(call { it.reactivateDirectoryGrant(payload(DesktopReactivateGrant(grantId, absolutePath, mode))).json })

    override fun revokeDirectoryGrant(grantId: String): Unit =
        Json.decodeFromString(call { it.revokeDirectoryGrant(payload(grantId)).json })

    private inline fun <reified T> payload(value: T): DesktopDirectoryGrantAdministrationValue =
        DesktopDirectoryGrantAdministrationValue.newBuilder().setJson(Json.encodeToString(value)).build()

    private fun <T> call(
        block: (DesktopDirectoryGrantAdministrationServiceGrpc.DesktopDirectoryGrantAdministrationServiceBlockingStub) -> T,
    ): T =
        try {
            block(blocking.withDeadlineAfter(30, TimeUnit.SECONDS))
        } catch (failure: Exception) {
            throw failure.fromDesktopRpcFailure()
        }
}
