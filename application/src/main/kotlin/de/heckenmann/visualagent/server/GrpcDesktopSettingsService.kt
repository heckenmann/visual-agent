package de.heckenmann.visualagent.server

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
import io.grpc.Status
import io.grpc.stub.ServerCallStreamObserver
import io.grpc.stub.StreamObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.reactor.mono
import kotlinx.serialization.json.Json
import org.springframework.stereotype.Component
import reactor.core.Disposable
import java.util.concurrent.atomic.AtomicReference

/** Exposes the existing settings policy only to the same-process desktop connection. */
@Component
class GrpcDesktopSettingsService(
    private val settings: SettingsPort,
) : DesktopSettingsServiceGrpc.DesktopSettingsServiceImplBase(),
    DesktopOnlyGrpcService {
    override fun readSettings(
        request: DesktopSettingsRequest,
        responseObserver: StreamObserver<DesktopSettingsState>,
    ) = respond(responseObserver) { settings.snapshot().toWire() }

    override fun saveSettings(
        request: DesktopSettingsSaveRequest,
        responseObserver: StreamObserver<DesktopSettingsAck>,
    ) = respond(responseObserver) {
        require(request.hasSettings())
        val providers =
            request.providerConfigurationJson
                .takeIf { request.hasProviderConfigurationJson() }
                ?.let { Json.decodeFromString<ProviderConfiguration>(it) }
        settings.save(request.settings.toSnapshot(), providers)
        ack
    }

    override fun saveSection(
        request: DesktopSettingsSectionRequest,
        responseObserver: StreamObserver<DesktopSettingsAck>,
    ) = respond(responseObserver) {
        require(request.hasSettings())
        settings.saveSection(SettingsSection.valueOf(request.section), request.settings.toSnapshot())
        ack
    }

    override fun selectModel(
        request: DesktopSettingsModelRequest,
        responseObserver: StreamObserver<DesktopSettingsAck>,
    ) {
        val stream = responseObserver as ServerCallStreamObserver<DesktopSettingsAck>
        val subscription = AtomicReference<Disposable?>()
        stream.setOnCancelHandler { subscription.getAndSet(null)?.dispose() }
        val active =
            mono(Dispatchers.IO) {
                settings.selectConversationModel(request.providerId, request.modelId)
                ack
            }.subscribe(
                {
                    if (!stream.isCancelled) {
                        stream.onNext(it)
                        stream.onCompleted()
                    }
                },
                { if (!stream.isCancelled) stream.onError(settingsError(it)) },
            )
        subscription.set(active)
        if (stream.isCancelled) subscription.getAndSet(null)?.dispose()
    }

    override fun setFavorite(
        request: DesktopSettingsFavoriteRequest,
        responseObserver: StreamObserver<DesktopSettingsAck>,
    ) = respond(responseObserver) {
        settings.setModelFavorite(request.modelId, request.favorite)
        ack
    }

    override fun watchSettings(
        request: DesktopSettingsRequest,
        responseObserver: StreamObserver<DesktopSettingsState>,
    ) {
        val stream = responseObserver as ServerCallStreamObserver<DesktopSettingsState>
        val lock = Any()
        var registration: AutoCloseable? = null
        stream.setOnCancelHandler {
            val active = synchronized(lock) { registration.also { registration = null } }
            active?.close()
        }
        synchronized(lock) {
            if (stream.isCancelled) return
            try {
                registration =
                    settings.addChangeListener {
                        synchronized(lock) { if (!stream.isCancelled) stream.onNext(it.toWire()) }
                    }
            } catch (failure: Exception) {
                if (!stream.isCancelled) stream.onError(settingsError(failure))
            }
        }
    }

    private val ack get() = DesktopSettingsAck.getDefaultInstance()

    private fun <T> respond(
        observer: StreamObserver<T>,
        operation: () -> T,
    ) {
        val response =
            try {
                operation()
            } catch (failure: Exception) {
                observer.onError(settingsError(failure))
                return
            }
        observer.onNext(response)
        observer.onCompleted()
    }

    // Request bodies can contain staged credentials; never include exception text in the response.
    private fun settingsError(failure: Throwable) =
        if (failure is IllegalArgumentException) {
            Status.INVALID_ARGUMENT.withDescription("Invalid desktop settings").asRuntimeException()
        } else {
            Status.INTERNAL.withDescription("Desktop settings operation failed").asRuntimeException()
        }

    private fun SettingsSnapshot.toWire() = DesktopSettingsState.newBuilder().setSnapshotJson(Json.encodeToString(this)).build()

    private fun DesktopSettingsState.toSnapshot(): SettingsSnapshot = Json.decodeFromString(snapshotJson)
}
