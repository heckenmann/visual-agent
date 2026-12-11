package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.protocol.OnboardingFinishRequest
import de.heckenmann.visualagent.protocol.OnboardingPort
import de.heckenmann.visualagent.protocol.OnboardingProviderDraft
import de.heckenmann.visualagent.protocol.OnboardingValidateRequest
import de.heckenmann.visualagent.protocol.toDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopOnboardingServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopOnboardingValue
import io.grpc.stub.ServerCallStreamObserver
import io.grpc.stub.StreamObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.reactor.mono
import kotlinx.serialization.json.Json
import org.springframework.stereotype.Component
import reactor.core.Disposable
import java.util.concurrent.atomic.AtomicReference

/** Routes desktop onboarding without disclosing any stored credentials. */
@Component
class GrpcDesktopOnboardingService(
    private val onboarding: OnboardingPort,
) : DesktopOnboardingServiceGrpc.DesktopOnboardingServiceImplBase(),
    DesktopOnlyGrpcService {
    override fun state(
        request: DesktopOnboardingValue,
        responseObserver: StreamObserver<DesktopOnboardingValue>,
    ) = respond(responseObserver) { onboarding.state() }

    override fun providers(
        request: DesktopOnboardingValue,
        responseObserver: StreamObserver<DesktopOnboardingValue>,
    ) = respond(responseObserver) { onboarding.providers() }

    override fun agents(
        request: DesktopOnboardingValue,
        responseObserver: StreamObserver<DesktopOnboardingValue>,
    ) = respond(responseObserver) { onboarding.agents() }

    override fun agentCreationAvailability(
        request: DesktopOnboardingValue,
        responseObserver: StreamObserver<DesktopOnboardingValue>,
    ) = respond(responseObserver) { onboarding.agentCreationAvailability() }

    override fun dismiss(
        request: DesktopOnboardingValue,
        responseObserver: StreamObserver<DesktopOnboardingValue>,
    ) = respond(responseObserver) { onboarding.dismiss() }

    override fun discoverModels(
        request: DesktopOnboardingValue,
        responseObserver: StreamObserver<DesktopOnboardingValue>,
    ) = respond(responseObserver) { onboarding.discoverModels(Json.decodeFromString<OnboardingProviderDraft>(request.json)) }

    override fun validate(
        request: DesktopOnboardingValue,
        responseObserver: StreamObserver<DesktopOnboardingValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<OnboardingValidateRequest>(request.json)
        onboarding.validate(input.draft, input.modelId)
    }

    override fun finish(
        request: DesktopOnboardingValue,
        responseObserver: StreamObserver<DesktopOnboardingValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<OnboardingFinishRequest>(request.json)
        onboarding.finish(input.draft, input.model, input.validationFingerprint)
    }

    override fun createAgent(
        request: DesktopOnboardingValue,
        responseObserver: StreamObserver<DesktopOnboardingValue>,
    ) = respond(responseObserver) { onboarding.createAgent(Json.decodeFromString<String>(request.json)) }

    override fun complete(
        request: DesktopOnboardingValue,
        responseObserver: StreamObserver<DesktopOnboardingValue>,
    ) = respond(responseObserver) { onboarding.complete() }

    private inline fun <reified T> respond(
        observer: StreamObserver<DesktopOnboardingValue>,
        crossinline operation: suspend () -> T,
    ) {
        val stream = observer as ServerCallStreamObserver<DesktopOnboardingValue>
        val subscription = AtomicReference<Disposable?>()
        stream.setOnCancelHandler { subscription.getAndSet(null)?.dispose() }
        val active =
            mono(Dispatchers.IO) {
                DesktopOnboardingValue.newBuilder().setJson(Json.encodeToString(operation())).build()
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
