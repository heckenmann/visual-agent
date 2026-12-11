package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.ModelDetails
import de.heckenmann.visualagent.protocol.ProviderCapabilityRequest
import de.heckenmann.visualagent.protocol.ProviderModel
import de.heckenmann.visualagent.protocol.ProviderModelSelection
import de.heckenmann.visualagent.protocol.ProviderPort
import de.heckenmann.visualagent.protocol.ProviderProfile
import de.heckenmann.visualagent.protocol.ProviderProfilesReplacement
import de.heckenmann.visualagent.protocol.ProviderSignInResult
import de.heckenmann.visualagent.protocol.ProviderSignInSession
import de.heckenmann.visualagent.protocol.TaskModelAssignment
import de.heckenmann.visualagent.protocol.TaskModelAssignmentsReplacement
import de.heckenmann.visualagent.protocol.fromDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopProviderServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopProviderValue
import io.grpc.Channel
import io.grpc.Context
import io.grpc.Status
import io.grpc.stub.StreamObserver
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.util.concurrent.TimeUnit

/** Sends provider operations through the desktop RPC contract, never a direct provider object. */
internal class GrpcDesktopProviderClient(
    channel: Channel,
) : ProviderPort {
    private val blocking = DesktopProviderServiceGrpc.newBlockingStub(channel)
    private val future = DesktopProviderServiceGrpc.newFutureStub(channel)
    private val async = DesktopProviderServiceGrpc.newStub(channel)
    private val empty = DesktopProviderValue.getDefaultInstance()

    override fun listProviders(): List<ProviderProfile> = Json.decodeFromString(call { it.listProviders(empty).json })

    override fun enabledProviders(): List<ProviderProfile> = Json.decodeFromString(call { it.enabledProviders(empty).json })

    override fun getProvider(id: String): ProviderProfile? = Json.decodeFromString(call { it.getProvider(payload(id)).json })

    override fun selectableModels(providerId: String): List<ProviderModel> =
        Json.decodeFromString(call { it.selectableModels(payload(providerId)).json })

    override fun activeProviderId(): String = Json.decodeFromString(call { it.activeProviderId(empty).json })

    override fun activeModelId(): String = Json.decodeFromString(call { it.activeModelId(empty).json })

    override fun setActiveProvider(providerId: String): Unit =
        Json.decodeFromString(call { it.setActiveProvider(payload(providerId)).json })

    override fun setActiveSelection(
        providerId: String,
        modelId: String,
    ): Unit = Json.decodeFromString(call { it.setActiveSelection(payload(ProviderModelSelection(providerId, modelId))).json })

    override fun saveProvider(profile: ProviderProfile): Unit = Json.decodeFromString(call { it.saveProvider(payload(profile)).json })

    override fun replaceProfiles(
        profiles: List<ProviderProfile>,
        expectedProfiles: List<ProviderProfile>,
    ): Unit = Json.decodeFromString(call { it.replaceProfiles(payload(ProviderProfilesReplacement(profiles, expectedProfiles))).json })

    override fun taskModelAssignments(): List<TaskModelAssignment> = Json.decodeFromString(call { it.taskModelAssignments(empty).json })

    override fun replaceTaskModelAssignments(
        assignments: List<TaskModelAssignment>,
        expectedAssignments: List<TaskModelAssignment>,
    ): Unit =
        Json.decodeFromString(
            call {
                it.replaceTaskModelAssignments(payload(TaskModelAssignmentsReplacement(assignments, expectedAssignments))).json
            },
        )

    override fun deleteProvider(providerId: String): Boolean = Json.decodeFromString(call { it.deleteProvider(payload(providerId)).json })

    override suspend fun refreshModels(providerId: String): List<ProviderModel> =
        Json.decodeFromString(future.refreshModels(payload(providerId)).awaitRpc().json)

    override suspend fun discoverModels(profile: ProviderProfile): List<ProviderModel> =
        Json.decodeFromString(future.discoverModels(payload(profile)).awaitRpc().json)

    override suspend fun modelDetails(
        providerId: String,
        modelId: String,
    ): ModelDetails = Json.decodeFromString(future.modelDetails(payload(ProviderModelSelection(providerId, modelId))).awaitRpc().json)

    override suspend fun probeModelCapability(
        providerId: String,
        modelId: String,
        capability: String,
    ): String =
        Json.decodeFromString(
            future.probeModelCapability(payload(ProviderCapabilityRequest(providerId, modelId, capability))).awaitRpc().json,
        )

    override suspend fun beginDirectSignIn(profile: ProviderProfile): ProviderSignInSession =
        Json.decodeFromString(future.beginDirectSignIn(payload(profile)).awaitRpc().json)

    override suspend fun beginStagedDirectSignIn(profile: ProviderProfile): ProviderSignInSession =
        Json.decodeFromString(future.beginStagedDirectSignIn(payload(profile)).awaitRpc().json)

    override suspend fun awaitDirectSignIn(sessionId: String): ProviderSignInResult =
        Json.decodeFromString(future.awaitDirectSignIn(payload(sessionId)).awaitRpc().json)

    override suspend fun cancelDirectSignIn(sessionId: String): Unit =
        Json.decodeFromString(future.cancelDirectSignIn(payload(sessionId)).awaitRpc().json)

    override suspend fun signOutDirectProvider(profile: ProviderProfile): Boolean =
        Json.decodeFromString(future.signOutDirectProvider(payload(profile)).awaitRpc().json)

    override fun addChangeListener(listener: () -> Unit): AutoCloseable {
        val context = Context.current().withCancellation()
        val observer =
            object : StreamObserver<DesktopProviderValue> {
                override fun onNext(value: DesktopProviderValue) {
                    if (!context.isCancelled) listener()
                }

                override fun onError(error: Throwable) {
                    val status = Status.fromThrowable(error).code
                    if (!context.isCancelled && status != Status.Code.CANCELLED) logger.warn("Desktop provider updates ended: {}", status)
                    context.cancel(null)
                }

                override fun onCompleted() {
                    context.cancel(null)
                }
            }
        try {
            context.run { async.watchProviders(empty, observer) }
        } catch (failure: Exception) {
            context.cancel(null)
            throw failure
        }
        return AutoCloseable { context.cancel(null) }
    }

    private inline fun <reified T> payload(value: T): DesktopProviderValue =
        DesktopProviderValue.newBuilder().setJson(Json.encodeToString(value)).build()

    private fun <T> call(block: (DesktopProviderServiceGrpc.DesktopProviderServiceBlockingStub) -> T): T =
        try {
            block(blocking.withDeadlineAfter(30, TimeUnit.SECONDS))
        } catch (failure: Exception) {
            throw failure.fromDesktopRpcFailure()
        }

    private companion object {
        val logger = LoggerFactory.getLogger(GrpcDesktopProviderClient::class.java)
    }
}
