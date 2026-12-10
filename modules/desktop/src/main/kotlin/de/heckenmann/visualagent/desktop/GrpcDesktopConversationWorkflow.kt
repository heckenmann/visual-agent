package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.CancellationToken
import de.heckenmann.visualagent.protocol.ClientDataRequestPort
import de.heckenmann.visualagent.protocol.ClientProcessInventoryRequest
import de.heckenmann.visualagent.protocol.ConversationClearResult
import de.heckenmann.visualagent.protocol.ConversationStreamRequest
import de.heckenmann.visualagent.protocol.ConversationStreamResult
import de.heckenmann.visualagent.protocol.ConversationStreamUpdate
import de.heckenmann.visualagent.protocol.fromDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopConversationClientReply
import de.heckenmann.visualagent.protocol.v1.DesktopConversationClientRequest
import de.heckenmann.visualagent.protocol.v1.DesktopConversationInput
import de.heckenmann.visualagent.protocol.v1.DesktopConversationOutput
import de.heckenmann.visualagent.protocol.v1.DesktopConversationRequest
import de.heckenmann.visualagent.protocol.v1.DesktopConversationSend
import de.heckenmann.visualagent.protocol.v1.DesktopConversationServiceGrpc
import io.grpc.Context
import io.grpc.Status
import io.grpc.stub.StreamObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicReference

/** Keeps the callbacks and explicitly requested diagnostics scoped to a single desktop chat stream. */
internal class GrpcDesktopConversationWorkflow(
    private val stub: DesktopConversationServiceGrpc.DesktopConversationServiceStub,
) {
    suspend fun stream(
        request: ConversationStreamRequest,
        token: CancellationToken,
        onChunk: (ConversationStreamUpdate) -> Unit,
    ): ConversationStreamResult {
        val frame =
            DesktopConversationInput
                .newBuilder()
                .setSend(
                    DesktopConversationSend
                        .newBuilder()
                        .setUserEntryId(request.userEntryId)
                        .setAssistantEntryId(request.assistantEntryId)
                        .setText(request.content)
                        .setClientDataAvailable(request.clientDataRequester != null)
                        .build(),
                ).build()
        return exchange(frame, token) { response, send ->
            when (response.payloadCase) {
                DesktopConversationOutput.PayloadCase.DELTA -> {
                    onChunk(Json.decodeFromString(response.delta.json))
                    null
                }

                DesktopConversationOutput.PayloadCase.FINISHED -> ConversationStreamResult(Json.decodeFromString(response.finished.json))
                DesktopConversationOutput.PayloadCase.CLIENT_REQUEST -> {
                    send(clientReply(response.clientRequest, request.clientDataRequester))
                    null
                }

                else -> error("Invalid desktop chat response")
            }
        }
    }

    suspend fun clear(onCleared: suspend () -> Unit): ConversationClearResult =
        exchange(
            DesktopConversationInput.newBuilder().setClear(DesktopConversationRequest.getDefaultInstance()).build(),
        ) { response, _ ->
            when (response.payloadCase) {
                DesktopConversationOutput.PayloadCase.CLEARED -> {
                    onCleared()
                    null
                }

                DesktopConversationOutput.PayloadCase.WELCOME -> Json.decodeFromString<ConversationClearResult>(response.welcome.json)
                else -> error("Invalid desktop reset response")
            }
        }

    private suspend fun clientReply(
        request: DesktopConversationClientRequest,
        requester: ClientDataRequestPort?,
    ): DesktopConversationInput {
        val json =
            if (requester == null) {
                null
            } else {
                withContext(Dispatchers.IO) {
                    try {
                        if (request.hasProcessRequestJson()) {
                            val query = Json.decodeFromString<ClientProcessInventoryRequest>(request.processRequestJson)
                            requester.requestProcessInventory(query)?.let { Json.encodeToString(it) }
                        } else {
                            requester.requestRuntimeSnapshot()?.let { Json.encodeToString(it) }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        val reply = DesktopConversationClientReply.newBuilder().setId(request.id)
        json?.let { reply.json = it }
        return DesktopConversationInput.newBuilder().setClientReply(reply.build()).build()
    }

    private suspend fun <T : Any> exchange(
        input: DesktopConversationInput,
        token: CancellationToken? = null,
        consume: suspend (DesktopConversationOutput, (DesktopConversationInput) -> Unit) -> T?,
    ): T =
        coroutineScope {
            if (token?.isCancelled == true) throw CancellationException("Conversation cancelled")
            val context = Context.current().withCancellation()
            val outgoing = Channel<DesktopConversationInput>(Channel.UNLIMITED)
            val active = AtomicReference(outgoing)
            val events = Channel<DesktopConversationOutput>(Channel.UNLIMITED)
            val observer =
                object : StreamObserver<DesktopConversationOutput> {
                    override fun onNext(value: DesktopConversationOutput) {
                        events.trySend(value)
                    }

                    override fun onError(error: Throwable) {
                        if (Status.fromThrowable(error).code == Status.Code.CANCELLED) {
                            events.close(CancellationException("Conversation cancelled"))
                        } else {
                            events.close(error.fromDesktopRpcFailure())
                        }
                    }

                    override fun onCompleted() {
                        events.close()
                    }
                }
            try {
                val requests = context.call { stub.workflow(observer) }
                requests.onNext(input)
                launch {
                    for (frame in outgoing) requests.onNext(frame)
                }
                token?.onCancelled {
                    active.get()?.trySend(
                        DesktopConversationInput.newBuilder().setCancel(DesktopConversationRequest.getDefaultInstance()).build(),
                    )
                }
                var result: T? = null
                for (event in events) {
                    check(result == null) { "Unexpected event after conversation completion" }
                    result = consume(event) { frame -> outgoing.trySend(frame).getOrThrow() }
                }
                checkNotNull(result) { "Conversation closed before its final result" }
            } finally {
                active.set(null)
                outgoing.cancel()
                context.cancel(null)
                events.cancel()
            }
        }
}
