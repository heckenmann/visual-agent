package de.heckenmann.visualagent.desktop

import com.google.common.util.concurrent.ListenableFuture
import de.heckenmann.visualagent.protocol.CancellationToken
import de.heckenmann.visualagent.protocol.ConversationClearResult
import de.heckenmann.visualagent.protocol.ConversationCompletionEvent
import de.heckenmann.visualagent.protocol.ConversationHistoryPage
import de.heckenmann.visualagent.protocol.ConversationImageResolution
import de.heckenmann.visualagent.protocol.ConversationMessage
import de.heckenmann.visualagent.protocol.ConversationPort
import de.heckenmann.visualagent.protocol.ConversationPreferences
import de.heckenmann.visualagent.protocol.ConversationStreamRequest
import de.heckenmann.visualagent.protocol.ConversationStreamResult
import de.heckenmann.visualagent.protocol.ConversationStreamUpdate
import de.heckenmann.visualagent.protocol.ConversationSuggestionPort
import de.heckenmann.visualagent.protocol.ConversationSuggestionRequest
import de.heckenmann.visualagent.protocol.ConversationSuggestionResult
import de.heckenmann.visualagent.protocol.fromDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopConversationDocument
import de.heckenmann.visualagent.protocol.v1.DesktopConversationEdit
import de.heckenmann.visualagent.protocol.v1.DesktopConversationImage
import de.heckenmann.visualagent.protocol.v1.DesktopConversationOffset
import de.heckenmann.visualagent.protocol.v1.DesktopConversationRequest
import de.heckenmann.visualagent.protocol.v1.DesktopConversationServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopConversationText
import io.grpc.Channel
import io.grpc.Context
import io.grpc.Status
import io.grpc.stub.StreamObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Local conversation controls and workflows, with no direct conversation port. */
internal class GrpcDesktopConversationClient(
    channel: Channel,
) : ConversationPort,
    ConversationSuggestionPort {
    private val blocking = DesktopConversationServiceGrpc.newBlockingStub(channel)
    private val future = DesktopConversationServiceGrpc.newFutureStub(channel)
    private val request = DesktopConversationRequest.getDefaultInstance()
    private val asynchronous = DesktopConversationServiceGrpc.newStub(channel)
    private val workflow = GrpcDesktopConversationWorkflow(asynchronous)

    override suspend fun generate(
        request: ConversationSuggestionRequest,
        token: CancellationToken,
    ): ConversationSuggestionResult {
        if (token.isCancelled) throw CancellationException("Suggestion request cancelled")
        val payload = DesktopConversationDocument.newBuilder().setJson(Json.encodeToString(request)).build()
        return Json.decodeFromString(future.suggest(payload).awaitRpc(token).json)
    }

    override fun addCompletionListener(listener: (ConversationCompletionEvent) -> Unit): AutoCloseable {
        val context = Context.current().withCancellation()
        val observer =
            object : StreamObserver<DesktopConversationDocument> {
                override fun onNext(value: DesktopConversationDocument) {
                    if (!context.isCancelled) listener(Json.decodeFromString(value.json))
                }

                override fun onError(error: Throwable) {
                    val status = Status.fromThrowable(error).code
                    if (!context.isCancelled && status != Status.Code.CANCELLED) {
                        logger.warn("Desktop conversation completion updates ended: {}", status)
                    }
                    context.cancel(null)
                }

                override fun onCompleted() {
                    context.cancel(null)
                }
            }
        try {
            context.run { asynchronous.watchCompletions(request, observer) }
        } catch (failure: Exception) {
            context.cancel(null)
            throw failure
        }
        return AutoCloseable { context.cancel(null) }
    }

    override suspend fun stream(
        request: ConversationStreamRequest,
        token: CancellationToken,
        onChunk: (ConversationStreamUpdate) -> Unit,
    ): ConversationStreamResult = workflow.stream(request, token, onChunk)

    override suspend fun clearAndCreateWelcome(onCleared: suspend () -> Unit): ConversationClearResult = workflow.clear(onCleared)

    override suspend fun latest(): ConversationHistoryPage =
        Json.decodeFromString(
            future
                .withDeadlineAfter(30, TimeUnit.SECONDS)
                .latest(request)
                .awaitRpc()
                .json,
        )

    override suspend fun older(offset: Int): ConversationHistoryPage =
        Json.decodeFromString(
            future
                .withDeadlineAfter(30, TimeUnit.SECONDS)
                .older(DesktopConversationOffset.newBuilder().setOffset(offset).build())
                .awaitRpc()
                .json,
        )

    override suspend fun currentHistory(): List<ConversationMessage> =
        Json.decodeFromString(
            future
                .withDeadlineAfter(30, TimeUnit.SECONDS)
                .history(request)
                .awaitRpc()
                .json,
        )

    override suspend fun interpolate(
        draft: String,
        token: CancellationToken,
    ): String {
        if (token.isCancelled) throw CancellationException("Interpolation cancelled")
        return future.interpolate(text(draft)).awaitRpc(token).text
    }

    override suspend fun resolveImage(source: String): ConversationImageResolution {
        val image = future.withDeadlineAfter(60, TimeUnit.SECONDS).resolveImage(text(source)).awaitRpc()
        return when (checkNotNull(image.outcomeCase)) {
            DesktopConversationImage.OutcomeCase.LOADED ->
                image.loaded.let {
                    ConversationImageResolution.Loaded(it.mimeType, it.bytes.toByteArray(), it.width, it.height)
                }
            DesktopConversationImage.OutcomeCase.REJECTED -> ConversationImageResolution.Rejected(image.rejected)
            DesktopConversationImage.OutcomeCase.OUTCOME_NOT_SET -> error("Invalid conversation image response")
        }
    }

    override fun deleteMessage(id: String): Boolean = call { it.deleteMessage(text(id)).changed }

    override fun updateMessage(
        id: String,
        content: String,
    ): Boolean =
        call {
            it
                .updateMessage(
                    DesktopConversationEdit
                        .newBuilder()
                        .setId(id)
                        .setContent(content)
                        .build(),
                ).changed
        }

    override fun cancelActiveWork() {
        call { it.cancelWork(request) }
    }

    override fun preferences(): ConversationPreferences = Json.decodeFromString(call { it.readPreferences(request).json })

    override fun updatePreferences(preferences: ConversationPreferences) {
        call { it.savePreferences(DesktopConversationDocument.newBuilder().setJson(Json.encodeToString(preferences)).build()) }
    }

    private fun <T> call(block: (DesktopConversationServiceGrpc.DesktopConversationServiceBlockingStub) -> T): T =
        try {
            block(blocking.withDeadlineAfter(30, TimeUnit.SECONDS))
        } catch (failure: Exception) {
            throw failure.fromDesktopRpcFailure()
        }

    private fun text(value: String) = DesktopConversationText.newBuilder().setText(value).build()

    private companion object {
        val logger = LoggerFactory.getLogger(GrpcDesktopConversationClient::class.java)
    }
}

/** Makes a generated Java unary RPC cancellable from Kotlin without blocking its caller. */
internal suspend fun <T> ListenableFuture<T>.awaitRpc(token: CancellationToken? = null): T =
    suspendCancellableCoroutine { continuation ->
        val active = AtomicReference<ListenableFuture<T>?>(this)
        val cancel = {
            active.getAndSet(null)?.cancel(true)
            Unit
        }
        continuation.invokeOnCancellation { cancel() }
        token?.onCancelled(cancel)
        addListener(
            {
                active.set(null)
                try {
                    continuation.resume(get())
                } catch (error: ExecutionException) {
                    continuation.resumeWithException((error.cause ?: error).fromDesktopRpcFailure())
                } catch (error: java.util.concurrent.CancellationException) {
                    continuation.cancel(error)
                }
            },
            Runnable::run,
        )
    }
