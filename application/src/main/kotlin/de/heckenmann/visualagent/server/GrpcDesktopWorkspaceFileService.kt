package de.heckenmann.visualagent.server

import com.google.protobuf.ByteString
import de.heckenmann.visualagent.protocol.DesktopWorkspaceCreateDirectory
import de.heckenmann.visualagent.protocol.DesktopWorkspaceDeleteDirectory
import de.heckenmann.visualagent.protocol.DesktopWorkspaceRename
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import de.heckenmann.visualagent.protocol.toDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopWorkspaceBytes
import de.heckenmann.visualagent.protocol.v1.DesktopWorkspaceFileServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopWorkspaceFileValue
import de.heckenmann.visualagent.protocol.v1.DesktopWorkspaceUpload
import io.grpc.stub.ServerCallStreamObserver
import io.grpc.stub.StreamObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.reactor.mono
import kotlinx.serialization.json.Json
import org.springframework.stereotype.Component
import reactor.core.Disposable
import java.util.concurrent.atomic.AtomicReference

/** Keeps workspacefile operations behind the same-process desktop transport. */
@Component
class GrpcDesktopWorkspaceFileService(
    private val port: WorkspaceFilePort,
) : DesktopWorkspaceFileServiceGrpc.DesktopWorkspaceFileServiceImplBase(),
    DesktopOnlyGrpcService {
    override fun workspaceRoot(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = respond(responseObserver) { port.workspaceRoot() }

    override fun listFiles(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = respond(responseObserver) { port.listFiles() }

    override fun listDirectories(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = respond(responseObserver) { port.listDirectories() }

    override fun createDirectory(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<DesktopWorkspaceCreateDirectory>(request.json)
        port.createDirectory(input.parentDirectory, input.name)
    }

    override fun activeDownloads(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = respond(responseObserver) { port.activeDownloads() }

    override fun pauseDownload(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = respond(responseObserver) { port.pauseDownload(Json.decodeFromString<String>(request.json)) }

    override fun resumeDownload(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = respond(responseObserver) { port.resumeDownload(Json.decodeFromString<String>(request.json)) }

    override fun cancelDownload(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = respond(responseObserver) { port.cancelDownload(Json.decodeFromString<String>(request.json)) }

    override fun syncMetadataWithFilesystem(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = respond(responseObserver) { port.syncMetadataWithFilesystem() }

    override fun renameFile(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<DesktopWorkspaceRename>(request.json)
        port.renameFile(input.id, input.requestedName)
    }

    override fun deleteFile(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = respond(responseObserver) { port.deleteFile(Json.decodeFromString<String>(request.json)) }

    override fun deleteDirectory(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = respond(responseObserver) {
        val input = Json.decodeFromString<DesktopWorkspaceDeleteDirectory>(request.json)
        port.deleteDirectory(input.relativePath, input.recursive)
    }

    override fun watchFiles(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = subscribe(responseObserver) { publish -> port.addListener { publish(DesktopWorkspaceFileValue.getDefaultInstance()) } }

    override fun watchDownloads(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = subscribe(responseObserver) { publish -> port.addDownloadListener { publish(DesktopWorkspaceFileValue.getDefaultInstance()) } }

    override fun importFile(
        request: DesktopWorkspaceUpload,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = respond(responseObserver) { port.importFile(request.directory, request.name, request.contents.toByteArray()) }

    override fun createManagedFile(
        request: DesktopWorkspaceUpload,
        responseObserver: StreamObserver<DesktopWorkspaceFileValue>,
    ) = respond(responseObserver) {
        port.createManagedFile(
            request.directory,
            request.name,
            request.contents.toByteArray(),
            request.mimeType.takeIf { request.hasMimeType() },
        )
    }

    override fun readBytes(
        request: DesktopWorkspaceFileValue,
        responseObserver: StreamObserver<DesktopWorkspaceBytes>,
    ) {
        val result =
            try {
                DesktopWorkspaceBytes
                    .newBuilder()
                    .setContents(
                        ByteString.copyFrom(port.readBytes(Json.decodeFromString(request.json))),
                    ).build()
            } catch (failure: Exception) {
                responseObserver.onError(failure.toDesktopRpcFailure())
                return
            }
        responseObserver.onNext(result)
        responseObserver.onCompleted()
    }

    private fun subscribe(
        observer: StreamObserver<DesktopWorkspaceFileValue>,
        register: ((DesktopWorkspaceFileValue) -> Unit) -> AutoCloseable,
    ) {
        val stream = observer as ServerCallStreamObserver<DesktopWorkspaceFileValue>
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
                    register { value ->
                        synchronized(lock) { if (!stream.isCancelled) stream.onNext(value) }
                    }
            } catch (failure: Exception) {
                if (!stream.isCancelled) stream.onError(failure.toDesktopRpcFailure())
            }
        }
    }

    private inline fun <reified T> payload(value: T): DesktopWorkspaceFileValue =
        DesktopWorkspaceFileValue.newBuilder().setJson(Json.encodeToString(value)).build()

    private inline fun <reified T> respond(
        observer: StreamObserver<DesktopWorkspaceFileValue>,
        crossinline operation: suspend () -> T,
    ) {
        val stream = observer as ServerCallStreamObserver<DesktopWorkspaceFileValue>
        val subscription = AtomicReference<Disposable?>()
        stream.setOnCancelHandler { subscription.getAndSet(null)?.dispose() }
        val active =
            mono(Dispatchers.IO) { payload(operation()) }.subscribe(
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
