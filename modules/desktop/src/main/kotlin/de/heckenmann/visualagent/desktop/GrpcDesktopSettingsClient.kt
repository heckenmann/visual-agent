package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.ProviderConfiguration
import de.heckenmann.visualagent.protocol.SettingsPort
import de.heckenmann.visualagent.protocol.SettingsSection
import de.heckenmann.visualagent.protocol.SettingsSnapshot
import de.heckenmann.visualagent.protocol.v1.DesktopSettingsAck
import de.heckenmann.visualagent.protocol.v1.DesktopSettingsFavoriteRequest
import de.heckenmann.visualagent.protocol.v1.DesktopSettingsModelRequest
import de.heckenmann.visualagent.protocol.v1.DesktopSettingsRequest
import de.heckenmann.visualagent.protocol.v1.DesktopSettingsSaveRequest
import de.heckenmann.visualagent.protocol.v1.DesktopSettingsSectionRequest
import de.heckenmann.visualagent.protocol.v1.DesktopSettingsServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopSettingsState
import io.grpc.Channel
import io.grpc.Context
import io.grpc.Status
import io.grpc.stub.StreamObserver
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Sends all presentation settings requests through the local channel. */
internal class GrpcDesktopSettingsClient(
    channel: Channel,
) : SettingsPort {
    private val blocking = DesktopSettingsServiceGrpc.newBlockingStub(channel)
    private val async = DesktopSettingsServiceGrpc.newStub(channel)
    private val request = DesktopSettingsRequest.getDefaultInstance()

    override fun snapshot(): SettingsSnapshot = rpc().readSettings(request).toSnapshot()

    override fun save(
        settings: SettingsSnapshot,
        providerConfiguration: ProviderConfiguration?,
    ) {
        val save = DesktopSettingsSaveRequest.newBuilder().setSettings(settings.toWire())
        providerConfiguration?.let { save.providerConfigurationJson = Json.encodeToString(it) }
        rpc().saveSettings(save.build())
    }

    override fun saveSection(
        section: SettingsSection,
        settings: SettingsSnapshot,
    ) {
        rpc().saveSection(
            DesktopSettingsSectionRequest
                .newBuilder()
                .setSection(section.name)
                .setSettings(settings.toWire())
                .build(),
        )
    }

    override suspend fun selectConversationModel(
        providerId: String,
        modelId: String,
    ) {
        suspendCancellableCoroutine<Unit> { continuation ->
            val context = Context.current().withCancellation()
            continuation.invokeOnCancellation { context.cancel(it) }
            val model =
                DesktopSettingsModelRequest
                    .newBuilder()
                    .setProviderId(providerId)
                    .setModelId(modelId)
                    .build()
            context.run {
                // The provider owns its timeout; closing the UI still cancels the RPC.
                async.selectModel(
                    model,
                    object : StreamObserver<DesktopSettingsAck> {
                        override fun onNext(value: DesktopSettingsAck) = Unit

                        override fun onError(error: Throwable) {
                            continuation.resumeWithException(error)
                            context.cancel(null)
                        }

                        override fun onCompleted() {
                            continuation.resume(Unit)
                            context.cancel(null)
                        }
                    },
                )
            }
        }
    }

    override fun setModelFavorite(
        modelId: String,
        favorite: Boolean,
    ) {
        rpc().setFavorite(
            DesktopSettingsFavoriteRequest
                .newBuilder()
                .setModelId(modelId)
                .setFavorite(favorite)
                .build(),
        )
    }

    override fun addChangeListener(listener: (SettingsSnapshot) -> Unit): AutoCloseable {
        val context = Context.current().withCancellation()
        val observer =
            object : StreamObserver<DesktopSettingsState> {
                override fun onNext(value: DesktopSettingsState) {
                    if (!context.isCancelled) listener(value.toSnapshot())
                }

                override fun onError(error: Throwable) {
                    val status = Status.fromThrowable(error).code
                    if (!context.isCancelled && status != Status.Code.CANCELLED) logger.warn("Desktop settings updates ended: {}", status)
                    context.cancel(null)
                }

                override fun onCompleted() {
                    context.cancel(null)
                }
            }
        try {
            context.run { async.watchSettings(request, observer) }
        } catch (failure: Exception) {
            context.cancel(null)
            throw failure
        }
        return AutoCloseable { context.cancel(null) }
    }

    private fun rpc() = blocking.withDeadlineAfter(30, TimeUnit.SECONDS)

    private fun SettingsSnapshot.toWire() = DesktopSettingsState.newBuilder().setSnapshotJson(Json.encodeToString(this)).build()

    private fun DesktopSettingsState.toSnapshot(): SettingsSnapshot = Json.decodeFromString(snapshotJson)

    private companion object {
        val logger = LoggerFactory.getLogger(GrpcDesktopSettingsClient::class.java)
    }
}
