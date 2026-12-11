package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.protocol.ProviderCapabilityRequest
import de.heckenmann.visualagent.protocol.ProviderModelSelection
import de.heckenmann.visualagent.protocol.ProviderPort
import de.heckenmann.visualagent.protocol.ProviderProfile
import de.heckenmann.visualagent.protocol.ProviderProfilesReplacement
import de.heckenmann.visualagent.protocol.TaskModelAssignmentsReplacement
import de.heckenmann.visualagent.protocol.toDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopProviderServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopProviderValue
import io.grpc.stub.ServerCallStreamObserver
import io.grpc.stub.StreamObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.reactor.mono
import kotlinx.serialization.json.Json
import org.springframework.stereotype.Component
import reactor.core.Disposable
import java.util.concurrent.atomic.AtomicReference

/** Handles provider administration only over the in-process desktop endpoint. */
@Component
class GrpcDesktopProviderService(
    private val providers: ProviderPort,
) : DesktopProviderServiceGrpc.DesktopProviderServiceImplBase(),
    DesktopOnlyGrpcService {
    override fun listProviders(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.listProviders() }

    override fun enabledProviders(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.enabledProviders() }

    override fun getProvider(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.getProvider(Json.decodeFromString<String>(request.json)) }

    override fun selectableModels(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.selectableModels(Json.decodeFromString<String>(request.json)) }

    override fun activeProviderId(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.activeProviderId() }

    override fun activeModelId(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.activeModelId() }

    override fun setActiveProvider(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.setActiveProvider(Json.decodeFromString<String>(request.json)) }

    override fun setActiveSelection(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<ProviderModelSelection>(request.json)
        providers.setActiveSelection(input.providerId, input.modelId)
    }

    override fun saveProvider(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.saveProvider(Json.decodeFromString<ProviderProfile>(request.json)) }

    override fun replaceProfiles(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<ProviderProfilesReplacement>(request.json)
        providers.replaceProfiles(input.profiles, input.expectedProfiles)
    }

    override fun taskModelAssignments(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.taskModelAssignments() }

    override fun replaceTaskModelAssignments(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<TaskModelAssignmentsReplacement>(request.json)
        providers.replaceTaskModelAssignments(input.assignments, input.expectedAssignments)
    }

    override fun deleteProvider(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.deleteProvider(Json.decodeFromString<String>(request.json)) }

    override fun refreshModels(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.refreshModels(Json.decodeFromString<String>(request.json)) }

    override fun discoverModels(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.discoverModels(Json.decodeFromString<ProviderProfile>(request.json)) }

    override fun modelDetails(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<ProviderModelSelection>(request.json)
        providers.modelDetails(input.providerId, input.modelId)
    }

    override fun probeModelCapability(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<ProviderCapabilityRequest>(request.json)
        providers.probeModelCapability(input.providerId, input.modelId, input.capability)
    }

    override fun beginDirectSignIn(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.beginDirectSignIn(Json.decodeFromString<ProviderProfile>(request.json)) }

    override fun beginStagedDirectSignIn(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.beginStagedDirectSignIn(Json.decodeFromString<ProviderProfile>(request.json)) }

    override fun awaitDirectSignIn(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.awaitDirectSignIn(Json.decodeFromString<String>(request.json)) }

    override fun cancelDirectSignIn(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.cancelDirectSignIn(Json.decodeFromString<String>(request.json)) }

    override fun signOutDirectProvider(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) = respond(responseObserver) { providers.signOutDirectProvider(Json.decodeFromString<ProviderProfile>(request.json)) }

    override fun watchProviders(
        request: DesktopProviderValue,
        responseObserver: StreamObserver<DesktopProviderValue>,
    ) {
        val stream = responseObserver as ServerCallStreamObserver<DesktopProviderValue>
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
                    providers.addChangeListener {
                        synchronized(lock) { if (!stream.isCancelled) stream.onNext(DesktopProviderValue.getDefaultInstance()) }
                    }
            } catch (failure: Exception) {
                if (!stream.isCancelled) stream.onError(failure.toDesktopRpcFailure())
            }
        }
    }

    private inline fun <reified T> respond(
        observer: StreamObserver<DesktopProviderValue>,
        crossinline operation: suspend () -> T,
    ) {
        val stream = observer as ServerCallStreamObserver<DesktopProviderValue>
        val subscription = AtomicReference<Disposable?>()
        stream.setOnCancelHandler { subscription.getAndSet(null)?.dispose() }
        val active =
            mono(Dispatchers.IO) {
                DesktopProviderValue.newBuilder().setJson(Json.encodeToString(operation())).build()
            }.subscribe(
                {
                    if (!stream.isCancelled) {
                        stream.onNext(it)
                        stream.onCompleted()
                    }
                },
                { if (!stream.isCancelled) stream.onError(it.toDesktopRpcFailure()) },
            )
        subscription.set(active)
        if (stream.isCancelled) subscription.getAndSet(null)?.dispose()
    }
}
