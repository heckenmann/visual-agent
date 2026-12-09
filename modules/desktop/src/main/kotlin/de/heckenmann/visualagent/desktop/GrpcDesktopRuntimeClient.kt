package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.ApplicationInformation
import de.heckenmann.visualagent.protocol.ApplicationInformationPort
import de.heckenmann.visualagent.protocol.LifecyclePort
import de.heckenmann.visualagent.protocol.v1.DesktopRuntimeRequest
import de.heckenmann.visualagent.protocol.v1.DesktopRuntimeServiceGrpc
import io.grpc.Channel
import java.util.concurrent.TimeUnit

/** Client for lifecycle and runtime information; owns no application objects. */
internal class GrpcDesktopRuntimeClient(
    channel: Channel,
) : LifecyclePort,
    ApplicationInformationPort {
    private val stub = DesktopRuntimeServiceGrpc.newBlockingStub(channel)
    private val request = DesktopRuntimeRequest.getDefaultInstance()

    override val closing: Boolean
        get() = rpc().readState(request).closing

    override fun beginShutdown() {
        rpc().beginShutdown(request)
    }

    /** Cancels work through the same local transport as shutdown. */
    fun cancelActiveWork() {
        rpc().cancelActiveWork(request)
    }

    override fun current(): ApplicationInformation {
        val info = rpc().readInformation(request)
        return ApplicationInformation(
            info.version,
            info.runtimeName,
            info.runtimeVersion,
            info.operatingSystem,
            info.operatingSystemVersion,
            info.architecture,
        )
    }

    private fun rpc() = stub.withDeadlineAfter(5, TimeUnit.SECONDS)
}
