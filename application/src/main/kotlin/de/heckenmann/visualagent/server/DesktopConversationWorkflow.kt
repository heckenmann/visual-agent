package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.protocol.CancellationTokenImpl
import de.heckenmann.visualagent.protocol.ClientDataRequestPort
import de.heckenmann.visualagent.protocol.ClientProcessInventoryRequest
import de.heckenmann.visualagent.protocol.ClientProcessInventorySnapshot
import de.heckenmann.visualagent.protocol.ClientRuntimeSnapshot
import de.heckenmann.visualagent.protocol.ConversationPort
import de.heckenmann.visualagent.protocol.ConversationStreamRequest
import de.heckenmann.visualagent.protocol.toDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopConversationAck
import de.heckenmann.visualagent.protocol.v1.DesktopConversationClientRequest
import de.heckenmann.visualagent.protocol.v1.DesktopConversationDocument
import de.heckenmann.visualagent.protocol.v1.DesktopConversationInput
import de.heckenmann.visualagent.protocol.v1.DesktopConversationOutput
import io.grpc.Status
import io.grpc.stub.ServerCallStreamObserver
import io.grpc.stub.StreamObserver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.reactor.mono
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import reactor.core.Disposable
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Owns one desktop chat or clear request and the callbacks belonging to its stream. */
internal class DesktopConversationWorkflow(
    private val conversation: ConversationPort,
    private val stream: ServerCallStreamObserver<DesktopConversationOutput>,
) : StreamObserver<DesktopConversationInput> {
    private val started = AtomicBoolean()
    private val closed = AtomicBoolean()
    private val subscription = AtomicReference<Disposable?>()
    private val token = CancellationTokenImpl()
    private val clearAck = CompletableDeferred<Unit>()
    private val expectsClearAck = AtomicBoolean()
    private val pending = ConcurrentHashMap<String, CompletableFuture<String?>>()
    private val sendLock = Any()

    init {
        stream.setOnCancelHandler { terminate() }
    }

    override fun onNext(frame: DesktopConversationInput) {
        if (closed.get()) return
        when (checkNotNull(frame.payloadCase)) {
            DesktopConversationInput.PayloadCase.SEND ->
                begin {
                    val send = frame.send
                    val request =
                        ConversationStreamRequest(
                            send.userEntryId,
                            send.assistantEntryId,
                            send.text,
                            if (send.clientDataAvailable) clientData() else null,
                        )
                    val result =
                        conversation.stream(request, token) { update ->
                            emit { delta = document(Json.encodeToString(update)) }
                        }
                    emit { finished = document(Json.encodeToString(result.assistantMessage)) }
                }

            DesktopConversationInput.PayloadCase.CLEAR ->
                begin {
                    val result =
                        conversation.clearAndCreateWelcome {
                            expectsClearAck.set(true)
                            emit { cleared = DesktopConversationAck.getDefaultInstance() }
                            withTimeout(30_000) { clearAck.await() }
                        }
                    emit { welcome = document(Json.encodeToString(result)) }
                }

            DesktopConversationInput.PayloadCase.CLEAR_ACK -> {
                if (expectsClearAck.compareAndSet(true, false)) clearAck.complete(Unit) else invalid("Unexpected clear acknowledgement")
            }

            DesktopConversationInput.PayloadCase.CLIENT_REPLY -> {
                val reply = frame.clientReply
                val response = pending.remove(reply.id)
                if (response != null) response.complete(reply.json.takeIf { reply.hasJson() })
            }

            DesktopConversationInput.PayloadCase.PAYLOAD_NOT_SET -> invalid("Missing conversation request")
        }
    }

    override fun onError(error: Throwable) {
        terminate()
    }

    override fun onCompleted() {
        if (!closed.get()) finish(Status.CANCELLED.withDescription("Desktop conversation ended").asRuntimeException())
    }

    private fun begin(operation: suspend () -> Unit) {
        if (!started.compareAndSet(false, true)) {
            invalid("Only one operation is allowed per conversation stream")
            return
        }
        val active =
            mono(Dispatchers.IO) { operation() }.subscribe(
                { finish(null) },
                { finish(it.toDesktopRpcFailure()) },
            )
        subscription.set(active)
        if (closed.get()) subscription.getAndSet(null)?.dispose()
    }

    private fun clientData(): ClientDataRequestPort =
        object : ClientDataRequestPort {
            override fun requestRuntimeSnapshot(): ClientRuntimeSnapshot? =
                requestClient(null)?.let { Json.decodeFromString<ClientRuntimeSnapshot>(it) }

            override fun requestProcessInventory(request: ClientProcessInventoryRequest): ClientProcessInventorySnapshot? =
                requestClient(Json.encodeToString(request))?.let { Json.decodeFromString<ClientProcessInventorySnapshot>(it) }
        }

    private fun requestClient(processJson: String?): String? {
        if (closed.get()) return null
        val id = UUID.randomUUID().toString()
        val response = CompletableFuture<String?>()
        pending[id] = response
        if (closed.get()) response.complete(null)
        try {
            val request = DesktopConversationClientRequest.newBuilder().setId(id)
            processJson?.let { request.processRequestJson = it }
            emit { clientRequest = request.build() }
            return response.get(10, TimeUnit.SECONDS)
        } catch (_: TimeoutException) {
            return null
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            return null
        } finally {
            pending.remove(id)
        }
    }

    private fun emit(configure: DesktopConversationOutput.Builder.() -> Unit) {
        synchronized(sendLock) {
            if (!closed.get() && !stream.isCancelled) {
                stream.onNext(DesktopConversationOutput.newBuilder().apply(configure).build())
            }
        }
    }

    private fun invalid(reason: String) = finish(Status.INVALID_ARGUMENT.withDescription(reason).asRuntimeException())

    private fun finish(failure: Throwable?) {
        if (!terminate()) return
        synchronized(sendLock) {
            if (!stream.isCancelled) {
                if (failure == null) stream.onCompleted() else stream.onError(failure)
            }
        }
    }

    private fun terminate(): Boolean {
        if (!closed.compareAndSet(false, true)) return false
        token.cancel()
        clearAck.cancel()
        pending.values.forEach { it.complete(null) }
        pending.clear()
        subscription.getAndSet(null)?.dispose()
        return true
    }

    private fun document(json: String) = DesktopConversationDocument.newBuilder().setJson(json).build()
}
