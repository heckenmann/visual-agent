package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.UpdateDownloadResult
import de.heckenmann.visualagent.protocol.UpdateInstallResult
import de.heckenmann.visualagent.protocol.UpdatePort
import de.heckenmann.visualagent.protocol.UpdateRequest
import de.heckenmann.visualagent.protocol.UpdateStatus
import de.heckenmann.visualagent.protocol.v1.DesktopInstallRequest
import de.heckenmann.visualagent.protocol.v1.DesktopUpdateRequest
import de.heckenmann.visualagent.protocol.v1.DesktopUpdateServiceGrpc
import io.grpc.Channel
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit

/** Sends update actions to the runtime without a direct provider reference. */
internal class GrpcDesktopUpdateClient(
    channel: Channel,
) : UpdatePort {
    private val stub = DesktopUpdateServiceGrpc.newBlockingStub(channel)

    override fun check(request: UpdateRequest): UpdateStatus =
        Json.decodeFromString(stub.withDeadlineAfter(30, TimeUnit.SECONDS).check(request.toWire()).json)

    override fun download(request: UpdateRequest): UpdateDownloadResult =
        Json.decodeFromString(stub.withDeadlineAfter(11, TimeUnit.MINUTES).download(request.toWire()).json)

    override fun install(stagedId: String): UpdateInstallResult =
        Json.decodeFromString(
            stub
                .withDeadlineAfter(30, TimeUnit.SECONDS)
                .install(DesktopInstallRequest.newBuilder().setStagedId(stagedId).build())
                .json,
        )

    private fun UpdateRequest.toWire(): DesktopUpdateRequest =
        DesktopUpdateRequest
            .newBuilder()
            .setIncludePrerelease(includePrerelease)
            .apply {
                this@toWire.packageType?.let { packageType = it }
                this@toWire.releaseTag?.let { releaseTag = it }
                this@toWire.assetName?.let { assetName = it }
            }.build()
}
