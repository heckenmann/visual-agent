package de.heckenmann.visualagent.workspace

import de.heckenmann.visualagent.error.WorkspaceFileException
import de.heckenmann.visualagent.knowledge.WorkspaceFileRecord
import de.heckenmann.visualagent.protocol.DownloadActivity
import de.heckenmann.visualagent.protocol.DownloadActivityStatus
import de.heckenmann.visualagent.protocol.WorkspaceDownload
import de.heckenmann.visualagent.protocol.WorkspaceDownloadState
import mu.KotlinLogging
import org.apache.tika.Tika
import org.springframework.stereotype.Service
import reactor.core.publisher.Flux
import reactor.core.publisher.Sinks
import java.net.URI
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.fileSize
import kotlin.io.path.name

/** Coordinates secure remote downloads and registration in the managed workspace. */
@Service
class WorkspaceDownloadService(
    private val workspaceFiles: WorkspaceFileService,
    private val transfer: WorkspaceDownloadTransfer,
    private val mimeDetector: Tika = Tika(),
    private val eventBus: WorkspaceDownloadEventBus = WorkspaceDownloadEventBus(),
) {
    private val logger = KotlinLogging.logger {}
    private val jobs = ConcurrentHashMap<String, WorkspaceDownloadJob>()
    private val changeSink = Sinks.many().multicast().directBestEffort<Unit>()
    private val emissionLock = Any()
    private val lastProgressNotificationNanos = AtomicLong(0)

    /**
     * Hot stream of active-download refresh hints.
     *
     * Hints are not replayed and may be dropped for slow consumers. Callers must query
     * [activeDownloads] for the authoritative current state.
     */
    val changes: Flux<Unit> = changeSink.asFlux()

    /** Downloads, validates, atomically publishes, and registers one remote file. */
    fun download(
        request: WorkspaceDownloadRequest,
        onProgress: (Long, Long?) -> Unit = { _, _ -> },
    ): WorkspaceFileRecord = download(request, onProgress, {})

    /** Observes the same transfer lifecycle used by Files, without a separate execution or polling loop. */
    fun download(
        request: WorkspaceDownloadRequest,
        onProgress: (Long, Long?) -> Unit,
        onStatus: (DownloadActivityStatus) -> Unit,
    ): WorkspaceFileRecord {
        var temporary: Path? = null
        val target = normalizeTarget(request)
        val id = UUID.randomUUID().toString()
        lateinit var job: WorkspaceDownloadJob
        lateinit var control: WorkspaceDownloadControl
        control =
            WorkspaceDownloadControl(
                onProgress = {
                    notifyObserver { onProgress(control.downloadedBytes, control.totalBytes) }
                    notifyProgressListeners()
                },
                onTotal = {
                    notifyObserver { onProgress(control.downloadedBytes, control.totalBytes) }
                    notifyListeners()
                },
            )
        job = WorkspaceDownloadJob(id, relativePath(target), control, onStatus)
        jobs[id] = job
        publishStatus(job, DownloadActivityStatus.STARTED)
        notifyListeners()
        try {
            val temp = Files.createTempFile(target.directory, ".visual-agent-download-", ".part")
            temporary = temp
            transfer.download(target.source, temp, control)
            val size = temp.fileSize()
            require(size > 0) { "Downloaded file is empty" }
            control.awaitReady()
            val detectedMimeType = detectMimeType(temp)
            control.awaitReady()
            job.sizeBytes = size
            job.mimeType = detectedMimeType
            val sha256 = WorkspaceFilePaths.sha256(temp)
            job.sha256 = sha256
            control.awaitReady()
            job.validationResult = "validated"
            val destination = publish(temp, target)
            val registered =
                runCatching {
                    control.awaitReady()
                    workspaceFiles.registerDownloadedFile(
                        destination,
                        destination.name,
                        detectedMimeType,
                        size,
                        sha256,
                    )
                }.getOrElse { error ->
                    job.validationResult = "rejected"
                    destination.deleteIfExists()
                    throw error
                }
            job.mimeType = registered.mimeType
            job.sizeBytes = registered.sizeBytes
            job.sha256 = registered.sha256
            job.validationResult = "accepted"
            publishStatus(job, DownloadActivityStatus.COMPLETED)
            return registered
        } catch (error: WorkspaceFileException) {
            if (!control.isCancelled()) publishStatus(job, DownloadActivityStatus.FAILED, error.message)
            throw error
        } catch (_: WorkspaceDownloadCancelledException) {
            throw WorkspaceFileException("Download cancelled", "The remote download was cancelled before completion.", true)
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
            throw WorkspaceFileException("Download cancelled", "The remote download was cancelled before completion.", true)
        } catch (error: Exception) {
            if (!control.isCancelled()) publishStatus(job, DownloadActivityStatus.FAILED, safeDownloadFailure(error))
            throw WorkspaceFileException("Download failed", safeDownloadFailure(error), true)
        } finally {
            jobs.remove(id)
            notifyListeners()
            temporary?.deleteIfExists()
        }
    }

    /** Returns downloads that are currently running or paused. */
    fun activeDownloads(): List<WorkspaceDownload> =
        jobs.values
            .map { job ->
                WorkspaceDownload(
                    id = job.id,
                    relativePath = job.relativePath,
                    state = if (job.paused) WorkspaceDownloadState.PAUSED else WorkspaceDownloadState.DOWNLOADING,
                    downloadedBytes = job.control.downloadedBytes,
                    totalBytes = job.control.totalBytes,
                )
            }.sortedBy(WorkspaceDownload::relativePath)

    /** Pauses one active download. */
    fun pauseDownload(id: String) {
        jobs[id]?.let { job ->
            if (job.paused) return@let
            job.paused = true
            job.control.pause()
            publishStatus(job, DownloadActivityStatus.PAUSED)
            notifyListeners()
        }
    }

    /** Resumes one paused download. */
    fun resumeDownload(id: String) {
        jobs[id]?.let { job ->
            if (!job.paused) return@let
            job.paused = false
            job.control.resume()
            publishStatus(job, DownloadActivityStatus.RESUMED)
            notifyListeners()
        }
    }

    /** Cancels one active download and removes its partial file. */
    fun cancelDownload(id: String) {
        jobs.remove(id)?.let { job ->
            job.control.cancel()
            publishStatus(job, DownloadActivityStatus.CANCELLED)
            notifyListeners()
        }
    }

    /** Registers a listener for download progress changes. */
    fun addListener(listener: () -> Unit): AutoCloseable {
        val subscription =
            changes.subscribe(
                {
                    runCatching { listener() }
                        .onFailure { error -> logger.warn(error) { "Workspace download refresh listener failed." } }
                },
                { error -> logger.warn(error) { "Workspace download refresh stream terminated." } },
            )
        return AutoCloseable(subscription::dispose)
    }

    private fun normalizeTarget(request: WorkspaceDownloadRequest): WorkspaceDownloadTarget {
        val source = parseSource(request.source)
        val remotePath = source.path.trim()
        require(remotePath.isNotBlank()) { "Remote source path is missing" }
        val root = workspaceFiles.workspaceRoot().toAbsolutePath().normalize()
        val directory = resolveDirectory(root, request.directory)
        val requestedName = request.filename?.let(::validateFileName) ?: deriveFileName(remotePath)
        return WorkspaceDownloadTarget(source, directory, requestedName)
    }

    private fun relativePath(target: WorkspaceDownloadTarget): String =
        workspaceFiles
            .workspaceRoot()
            .relativize(target.directory.resolve(target.requestedName))
            .toString()
            .replace('\\', '/')

    private fun notifyListeners() {
        synchronized(emissionLock) {
            val result = changeSink.tryEmitNext(Unit)
            if (result != Sinks.EmitResult.OK) logger.warn { "Unable to emit workspace download refresh: $result" }
        }
    }

    private fun notifyProgressListeners() {
        val now = System.nanoTime()
        val previous = lastProgressNotificationNanos.get()
        if (now - previous < PROGRESS_NOTIFICATION_INTERVAL_NANOS || !lastProgressNotificationNanos.compareAndSet(previous, now)) return
        notifyListeners()
    }

    private fun publishStatus(
        job: WorkspaceDownloadJob,
        status: DownloadActivityStatus,
        detail: String? = null,
    ) {
        notifyObserver { job.onStatus(status) }
        eventBus.publish(
            DownloadActivity(
                id = job.id,
                relativePath = job.relativePath,
                status = status,
                downloadedBytes = job.control.downloadedBytes,
                totalBytes = job.control.totalBytes,
                detail = detail,
                mimeType = job.mimeType,
                sizeBytes = job.sizeBytes,
                sha256 = job.sha256,
                validationResult = job.validationResult,
            ),
        )
    }

    private fun parseSource(raw: String): URI {
        val source = runCatching { URI(raw.trim()) }.getOrNull() ?: throw IllegalArgumentException("Remote source is invalid")
        require(source.scheme?.lowercase() in SUPPORTED_SCHEMES) { "Download protocol is not supported" }
        require(source.fragment == null) { "Remote source fragments are not supported" }
        require(source.host.isNullOrBlank().not()) { "Remote source host is missing" }
        require(!hasDownloadCredentialQuery(source.rawQuery)) { "Credentials are not accepted in a remote source" }
        if (source.scheme.equals("http", true) || source.scheme.equals("https", true) || source.scheme.equals("ftp", true)) {
            require(source.userInfo == null) { "Credentials are not accepted in a remote source" }
        } else {
            require(source.userInfo?.contains(':') != true) { "Passwords are not accepted in a remote source" }
        }
        return source
    }

    private fun notifyObserver(observer: () -> Unit) {
        runCatching(observer).onFailure { logger.warn { "Workspace download presentation observer failed." } }
    }

    private fun resolveDirectory(
        root: Path,
        requested: String?,
    ): Path {
        val value = requested?.trim().orEmpty().ifBlank { DEFAULT_DIRECTORY }
        val normalized = value.replace('\\', '/')
        val path = Path.of(normalized)
        require(!path.isAbsolute && normalized.isNotBlank()) { "Download directory must be workspace-relative" }
        val segments = normalized.split('/').filter { it.isNotBlank() }
        require(segments.none { it == ".." || it == "." }) { "Download directory traversal is not allowed" }
        val directory = root.resolve(normalized).normalize()
        require(directory.startsWith(root)) { "Download directory escapes the workspace" }
        directory.createDirectories()
        require(directory.toRealPath().startsWith(root.toRealPath())) { "Download directory escapes the workspace" }
        return directory
    }

    private fun validateFileName(raw: String): String {
        val value = raw.trim()
        require(value.isNotBlank() && value != "." && value != "..") { "Download filename is invalid" }
        require('/' !in value && '\\' !in value && '\u0000' !in value) { "Download filename must not contain a path" }
        return WorkspaceFilePaths.safeFileName(value)
    }

    private fun deriveFileName(remotePath: String): String {
        val name = remotePath.substringAfterLast('/').ifBlank { DEFAULT_FILE_NAME }
        return validateFileName(name)
    }

    private fun detectMimeType(path: Path): String {
        val bytes = Files.newInputStream(path).use { it.readNBytes(MAX_MIME_DETECTION_BYTES) }
        require(bytes.isNotEmpty()) { "Downloaded file is empty" }
        return mimeDetector.detect(bytes).trim().ifBlank { "application/octet-stream" }
    }

    private fun publish(
        temporary: Path,
        target: WorkspaceDownloadTarget,
    ): Path =
        synchronized(destinationLock) {
            var destination = WorkspaceFilePaths.uniqueDestination(target.directory, target.requestedName)
            try {
                moveAtomically(temporary, destination)
            } catch (_: FileAlreadyExistsException) {
                destination = WorkspaceFilePaths.uniqueDestination(target.directory, target.requestedName)
                moveAtomically(temporary, destination)
            }
            destination
        }

    private fun moveAtomically(
        source: Path,
        destination: Path,
    ) {
        runCatching {
            Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE)
        }.recoverCatching {
            Files.move(source, destination)
        }.fold(onSuccess = {}, onFailure = { throw it })
    }

    private companion object {
        const val DEFAULT_DIRECTORY = "downloads"
        const val DEFAULT_FILE_NAME = "download"
        const val MAX_MIME_DETECTION_BYTES = 1024 * 1024
        val SUPPORTED_SCHEMES = setOf("http", "https", "ftp", "sftp", "scp")
        val destinationLock = Any()
        const val PROGRESS_NOTIFICATION_INTERVAL_NANOS = 100_000_000L
    }
}
