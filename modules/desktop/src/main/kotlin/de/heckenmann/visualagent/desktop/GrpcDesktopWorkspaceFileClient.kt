package de.heckenmann.visualagent.desktop

import com.google.protobuf.ByteString
import de.heckenmann.visualagent.protocol.DesktopWorkspaceCreateDirectory
import de.heckenmann.visualagent.protocol.DesktopWorkspaceDeleteDirectory
import de.heckenmann.visualagent.protocol.DesktopWorkspaceRename
import de.heckenmann.visualagent.protocol.WorkspaceDirectoryDeletion
import de.heckenmann.visualagent.protocol.WorkspaceDownload
import de.heckenmann.visualagent.protocol.WorkspaceFile
import de.heckenmann.visualagent.protocol.WorkspaceFilePort
import de.heckenmann.visualagent.protocol.WorkspaceSyncResult
import de.heckenmann.visualagent.protocol.fromDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopWorkspaceFileServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopWorkspaceFileValue
import de.heckenmann.visualagent.protocol.v1.DesktopWorkspaceUpload
import io.grpc.Channel
import io.grpc.Context
import io.grpc.Status
import io.grpc.stub.StreamObserver
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.util.concurrent.TimeUnit

/** Receives workspacefile state exclusively over the local gRPC channel. */
internal class GrpcDesktopWorkspaceFileClient(
    channel: Channel,
) : WorkspaceFilePort {
    private val blocking = DesktopWorkspaceFileServiceGrpc.newBlockingStub(channel)
    private val async = DesktopWorkspaceFileServiceGrpc.newStub(channel)
    private val empty = DesktopWorkspaceFileValue.getDefaultInstance()

    override fun workspaceRoot(): String = Json.decodeFromString(call { it.workspaceRoot(empty).json })

    override fun listFiles(): List<WorkspaceFile> = Json.decodeFromString(call { it.listFiles(empty).json })

    override fun listDirectories(): List<String> = Json.decodeFromString(call { it.listDirectories(empty).json })

    override fun createDirectory(
        parentDirectory: String,
        name: String,
    ): String = Json.decodeFromString(call { it.createDirectory(payload(DesktopWorkspaceCreateDirectory(parentDirectory, name))).json })

    override fun activeDownloads(): List<WorkspaceDownload> = Json.decodeFromString(call { it.activeDownloads(empty).json })

    override fun pauseDownload(id: String): Unit = Json.decodeFromString(call { it.pauseDownload(payload(id)).json })

    override fun resumeDownload(id: String): Unit = Json.decodeFromString(call { it.resumeDownload(payload(id)).json })

    override fun cancelDownload(id: String): Unit = Json.decodeFromString(call { it.cancelDownload(payload(id)).json })

    override fun syncMetadataWithFilesystem(): WorkspaceSyncResult =
        Json.decodeFromString(call { it.syncMetadataWithFilesystem(empty).json })

    override fun renameFile(
        id: String,
        requestedName: String,
    ): WorkspaceFile = Json.decodeFromString(call { it.renameFile(payload(DesktopWorkspaceRename(id, requestedName))).json })

    override fun deleteFile(id: String): Boolean = Json.decodeFromString(call { it.deleteFile(payload(id)).json })

    override fun deleteDirectory(
        relativePath: String,
        recursive: Boolean,
    ): WorkspaceDirectoryDeletion =
        Json.decodeFromString(call { it.deleteDirectory(payload(DesktopWorkspaceDeleteDirectory(relativePath, recursive))).json })

    override fun addListener(listener: () -> Unit): AutoCloseable = watch(async::watchFiles) { listener() }

    override fun addDownloadListener(listener: () -> Unit): AutoCloseable = watch(async::watchDownloads) { listener() }

    override fun importFile(
        directory: String,
        name: String,
        bytes: ByteArray,
    ): WorkspaceFile = Json.decodeFromString(call { it.importFile(upload(directory, name, bytes, null)).json })

    override fun createManagedFile(
        directoryName: String,
        requestedName: String,
        bytes: ByteArray,
        mimeType: String?,
    ): WorkspaceFile = Json.decodeFromString(call { it.createManagedFile(upload(directoryName, requestedName, bytes, mimeType)).json })

    override fun readBytes(relativePath: String): ByteArray = call { it.readBytes(payload(relativePath)).contents.toByteArray() }

    private fun upload(
        directory: String,
        name: String,
        bytes: ByteArray,
        mimeType: String?,
    ): DesktopWorkspaceUpload =
        DesktopWorkspaceUpload
            .newBuilder()
            .setDirectory(directory)
            .setName(name)
            .setContents(ByteString.copyFrom(bytes))
            .apply { mimeType?.let { setMimeType(it) } }
            .build()

    private fun watch(
        start: (DesktopWorkspaceFileValue, StreamObserver<DesktopWorkspaceFileValue>) -> Unit,
        consume: (DesktopWorkspaceFileValue) -> Unit,
    ): AutoCloseable {
        val context = Context.current().withCancellation()
        val observer =
            object : StreamObserver<DesktopWorkspaceFileValue> {
                override fun onNext(value: DesktopWorkspaceFileValue) {
                    if (!context.isCancelled) consume(value)
                }

                override fun onError(error: Throwable) {
                    val status = Status.fromThrowable(error).code
                    if (!context.isCancelled &&
                        status != Status.Code.CANCELLED
                    ) {
                        logger.warn("Desktop workspacefile updates ended: {}", status)
                    }
                    context.cancel(null)
                }

                override fun onCompleted() {
                    context.cancel(null)
                }
            }
        try {
            context.run { start(empty, observer) }
        } catch (failure: Exception) {
            context.cancel(null)
            throw failure
        }
        return AutoCloseable { context.cancel(null) }
    }

    private inline fun <reified T> payload(value: T): DesktopWorkspaceFileValue =
        DesktopWorkspaceFileValue.newBuilder().setJson(Json.encodeToString(value)).build()

    private fun <T> call(block: (DesktopWorkspaceFileServiceGrpc.DesktopWorkspaceFileServiceBlockingStub) -> T): T =
        try {
            block(blocking.withDeadlineAfter(30, TimeUnit.SECONDS))
        } catch (failure: Exception) {
            throw failure.fromDesktopRpcFailure()
        }

    private companion object {
        val logger = LoggerFactory.getLogger(GrpcDesktopWorkspaceFileClient::class.java)
    }
}
