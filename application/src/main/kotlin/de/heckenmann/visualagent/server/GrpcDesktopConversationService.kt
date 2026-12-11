package de.heckenmann.visualagent.server

import com.google.protobuf.ByteString
import de.heckenmann.visualagent.protocol.CancellationTokenImpl
import de.heckenmann.visualagent.protocol.ConversationImageResolution
import de.heckenmann.visualagent.protocol.ConversationPort
import de.heckenmann.visualagent.protocol.ConversationPreferences
import de.heckenmann.visualagent.protocol.ConversationSuggestionPort
import de.heckenmann.visualagent.protocol.ConversationSuggestionRequest
import de.heckenmann.visualagent.protocol.toDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopConversationAck
import de.heckenmann.visualagent.protocol.v1.DesktopConversationChanged
import de.heckenmann.visualagent.protocol.v1.DesktopConversationDocument
import de.heckenmann.visualagent.protocol.v1.DesktopConversationEdit
import de.heckenmann.visualagent.protocol.v1.DesktopConversationImage
import de.heckenmann.visualagent.protocol.v1.DesktopConversationImagePayload
import de.heckenmann.visualagent.protocol.v1.DesktopConversationInput
import de.heckenmann.visualagent.protocol.v1.DesktopConversationOffset
import de.heckenmann.visualagent.protocol.v1.DesktopConversationOutput
import de.heckenmann.visualagent.protocol.v1.DesktopConversationRequest
import de.heckenmann.visualagent.protocol.v1.DesktopConversationServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopConversationText
import io.grpc.stub.ServerCallStreamObserver
import io.grpc.stub.StreamObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.reactor.mono
import kotlinx.serialization.json.Json
import org.springframework.stereotype.Component
import reactor.core.Disposable
import java.util.concurrent.atomic.AtomicReference

/** Local conversation controls. The desktop receives only values, not the Spring conversation port. */
@Component
class GrpcDesktopConversationService(
    private val conversation: ConversationPort,
    private val suggestions: ConversationSuggestionPort? = null,
) : DesktopConversationServiceGrpc.DesktopConversationServiceImplBase(),
    DesktopOnlyGrpcService {
    override fun workflow(responseObserver: StreamObserver<DesktopConversationOutput>): StreamObserver<DesktopConversationInput> =
        DesktopConversationWorkflow(conversation, responseObserver as ServerCallStreamObserver<DesktopConversationOutput>)

    override fun suggest(
        request: DesktopConversationDocument,
        responseObserver: StreamObserver<DesktopConversationDocument>,
    ) = conversationCall(responseObserver) { token ->
        val input = Json.decodeFromString<ConversationSuggestionRequest>(request.json)
        document(Json.encodeToString(checkNotNull(suggestions).generate(input, token)))
    }

    override fun watchCompletions(
        request: DesktopConversationRequest,
        responseObserver: StreamObserver<DesktopConversationDocument>,
    ) {
        val stream = responseObserver as ServerCallStreamObserver<DesktopConversationDocument>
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
                    checkNotNull(suggestions).addCompletionListener {
                        synchronized(lock) { if (!stream.isCancelled) stream.onNext(document(Json.encodeToString(it))) }
                    }
            } catch (failure: Exception) {
                if (!stream.isCancelled) stream.onError(failure.toDesktopRpcFailure())
            }
        }
    }

    override fun latest(
        request: DesktopConversationRequest,
        responseObserver: StreamObserver<DesktopConversationDocument>,
    ) = conversationCall(responseObserver) { document(Json.encodeToString(conversation.latest())) }

    override fun older(
        request: DesktopConversationOffset,
        responseObserver: StreamObserver<DesktopConversationDocument>,
    ) = conversationCall(responseObserver) { document(Json.encodeToString(conversation.older(request.offset))) }

    override fun history(
        request: DesktopConversationRequest,
        responseObserver: StreamObserver<DesktopConversationDocument>,
    ) = conversationCall(responseObserver) { document(Json.encodeToString(conversation.currentHistory())) }

    override fun interpolate(
        request: DesktopConversationText,
        responseObserver: StreamObserver<DesktopConversationText>,
    ) = conversationCall(responseObserver) { token ->
        DesktopConversationText.newBuilder().setText(conversation.interpolate(request.text, token)).build()
    }

    override fun resolveImage(
        request: DesktopConversationText,
        responseObserver: StreamObserver<DesktopConversationImage>,
    ) = conversationCall(responseObserver) {
        val result = conversation.resolveImage(request.text)
        DesktopConversationImage
            .newBuilder()
            .apply {
                when (result) {
                    is ConversationImageResolution.Loaded ->
                        loaded =
                            DesktopConversationImagePayload
                                .newBuilder()
                                .setMimeType(result.mimeType)
                                .setBytes(ByteString.copyFrom(result.bytes))
                                .setWidth(result.width)
                                .setHeight(result.height)
                                .build()
                    is ConversationImageResolution.Rejected -> rejected = result.reason
                }
            }.build()
    }

    override fun deleteMessage(
        request: DesktopConversationText,
        responseObserver: StreamObserver<DesktopConversationChanged>,
    ) = conversationCall(responseObserver) { changed(conversation.deleteMessage(request.text)) }

    override fun updateMessage(
        request: DesktopConversationEdit,
        responseObserver: StreamObserver<DesktopConversationChanged>,
    ) = conversationCall(responseObserver) { changed(conversation.updateMessage(request.id, request.content)) }

    override fun cancelWork(
        request: DesktopConversationRequest,
        responseObserver: StreamObserver<DesktopConversationAck>,
    ) = conversationCall(responseObserver) {
        conversation.cancelActiveWork()
        DesktopConversationAck.getDefaultInstance()
    }

    override fun readPreferences(
        request: DesktopConversationRequest,
        responseObserver: StreamObserver<DesktopConversationDocument>,
    ) = conversationCall(responseObserver) { document(Json.encodeToString(conversation.preferences())) }

    override fun savePreferences(
        request: DesktopConversationDocument,
        responseObserver: StreamObserver<DesktopConversationAck>,
    ) = conversationCall(responseObserver) {
        conversation.updatePreferences(Json.decodeFromString<ConversationPreferences>(request.json))
        DesktopConversationAck.getDefaultInstance()
    }

    private fun document(json: String) = DesktopConversationDocument.newBuilder().setJson(json).build()

    private fun changed(changed: Boolean) = DesktopConversationChanged.newBuilder().setChanged(changed).build()

    private fun <T : Any> conversationCall(
        observer: StreamObserver<T>,
        operation: suspend (CancellationTokenImpl) -> T,
    ) {
        val stream = observer as ServerCallStreamObserver<T>
        val subscription = AtomicReference<Disposable?>()
        val token = CancellationTokenImpl()
        stream.setOnCancelHandler {
            token.cancel()
            subscription.getAndSet(null)?.dispose()
        }
        val active =
            mono(Dispatchers.IO) { operation(token) }.subscribe(
                {
                    if (!stream.isCancelled) {
                        stream.onNext(it)
                        stream.onCompleted()
                    }
                },
                { if (!stream.isCancelled) stream.onError(it.toDesktopRpcFailure()) },
            )
        subscription.set(active)
        if (stream.isCancelled) {
            token.cancel()
            subscription.getAndSet(null)?.dispose()
        }
    }
}
