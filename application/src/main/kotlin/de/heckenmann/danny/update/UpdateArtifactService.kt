/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.update

import de.heckenmann.danny.branding.APP_NAME
import de.heckenmann.danny.config.AppConfigBean
import de.heckenmann.danny.protocol.StagedUpdate
import de.heckenmann.danny.protocol.UpdateAsset
import de.heckenmann.danny.protocol.UpdateDownloadResult
import de.heckenmann.danny.protocol.UpdateInstallResult
import org.springframework.core.io.buffer.DataBufferUtils
import org.springframework.stereotype.Component
import reactor.core.publisher.Mono
import reactor.core.scheduler.Schedulers
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Duration
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** Downloads verified release assets outside the database and workspace. */
@Component
internal class UpdateArtifactService(
    private val config: AppConfigBean,
    private val releases: GitHubReleaseClient,
    private val processLauncher: (List<String>) -> Unit = { command -> ProcessBuilder(command).start() },
) {
    private val stagedFiles = ConcurrentHashMap<String, StagedArtifact>()

    /**
     * Downloads one asset, verifies its GitHub SHA-256 digest, and returns a staging handle.
     *
     * This synchronous method is retained for the toolkit-neutral update port. The actual
     * download and verification pipeline is [downloadReactive].
     */
    fun download(
        version: String,
        asset: GitHubReleaseAsset,
    ): UpdateDownloadResult =
        runCatching {
            downloadReactive(version, asset).block(DOWNLOAD_TIMEOUT) ?: UpdateDownloadResult(error = "Update download failed")
        }.getOrElse { error ->
            UpdateDownloadResult(error = error.message ?: "Update download failed")
        }

    /** Downloads and verifies one asset without blocking the Reactor pipeline. */
    fun downloadReactive(
        version: String,
        asset: GitHubReleaseAsset,
    ): Mono<UpdateDownloadResult> {
        val expectedDigest =
            asset.digest
                ?.removePrefix("sha256:")
                ?.lowercase()
                ?.takeIf { it.matches(SHA256_PATTERN) }
                ?: return Mono.just(UpdateDownloadResult(error = "The selected release asset has no valid SHA-256 digest"))
        if (asset.sizeBytes !in 1..MAX_ASSET_SIZE) {
            return Mono.just(UpdateDownloadResult(error = "The selected release asset exceeds the supported size limit"))
        }
        val id = UUID.randomUUID().toString()
        val directory = stagingRoot().resolve(version).normalize()
        val partial = directory.resolve("$id.part")
        val verified = directory.resolve("$id.${asset.name.substringAfterLast('.', "bin")}")
        val downloadedBytes = AtomicLong()
        val stream =
            releases
                .download(asset)
                .doOnNext { buffer ->
                    if (downloadedBytes.addAndGet(buffer.readableByteCount().toLong()) > MAX_ASSET_SIZE) {
                        throw IllegalStateException("The downloaded release asset exceeds the supported size limit")
                    }
                }
        return Mono
            .fromCallable { Files.createDirectories(directory) }
            .then(DataBufferUtils.write(stream, partial))
            .then(
                Mono.fromCallable {
                    require(Files.size(partial) == asset.sizeBytes) { "The downloaded release asset size does not match GitHub metadata" }
                    require(sha256(partial) == expectedDigest) { "The downloaded release asset failed SHA-256 verification" }
                    Files.move(partial, verified)
                    stagedFiles[id] = StagedArtifact(verified, UpdateAsset(asset.name, asset.sizeBytes, expectedDigest))
                    UpdateDownloadResult(
                        staged = StagedUpdate(id, version, UpdateAsset(asset.name, asset.sizeBytes, expectedDigest)),
                    )
                },
            ).subscribeOn(Schedulers.boundedElastic())
            .doOnCancel { cleanupStagingFiles(id, partial, verified) }
            .onErrorResume { error ->
                Mono
                    .fromCallable {
                        cleanupStagingFiles(id, partial, verified)
                        UpdateDownloadResult(error = error.message ?: "Update download failed")
                    }.subscribeOn(Schedulers.boundedElastic())
            }
    }

    private fun cleanupStagingFiles(
        id: String,
        partial: Path,
        verified: Path,
    ) {
        stagedFiles.remove(id)
        runCatching { Files.deleteIfExists(partial) }.fold(onSuccess = {}, onFailure = {})
        runCatching { Files.deleteIfExists(verified) }.fold(onSuccess = {}, onFailure = {})
    }

    /** Starts the platform helper for a verified package after explicit user confirmation. */
    fun install(stagedId: String): UpdateInstallResult {
        val artifact =
            stagedFiles[stagedId]
                ?: return UpdateInstallResult(false, "The staged update is no longer available")
        val file = artifact.path
        val stillVerified =
            runCatching {
                Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) &&
                    Files.size(file) == artifact.asset.sizeBytes &&
                    sha256(file) == artifact.asset.sha256
            }.getOrDefault(false)
        if (!stillVerified) {
            stagedFiles.remove(stagedId)
            return UpdateInstallResult(false, "The staged update failed verification before installation")
        }
        val command =
            installationCommand(file)
                ?: return UpdateInstallResult(
                    false,
                    "This package must be installed manually: ${file.fileName}",
                )
        return runCatching {
            processLauncher(command)
            stagedFiles.remove(stagedId)
            UpdateInstallResult(
                true,
                "The verified update installer was started. Complete the installation and restart $APP_NAME when prompted.",
            )
        }.getOrElse { error -> UpdateInstallResult(false, error.message ?: "Could not start the update installer") }
    }

    private fun stagingRoot(): Path {
        val database = config.databasePath.removePrefix("jdbc:h2:file:").substringBefore(';')
        val databasePath = Path.of(database).toAbsolutePath().normalize()
        return databasePath.parent.resolve("updates").normalize()
    }

    private fun installationCommand(file: Path): List<String>? =
        when {
            file.fileName.toString().endsWith(".msi", ignoreCase = true) -> listOf("msiexec", "/i", file.toString(), "/passive")
            file.fileName.toString().endsWith(".dmg", ignoreCase = true) -> listOf("open", file.toString())
            file.fileName.toString().endsWith(".deb", ignoreCase = true) ||
                file.fileName.toString().endsWith(".rpm", ignoreCase = true) ||
                file.fileName.toString().endsWith(".AppImage", ignoreCase = true) -> listOf("xdg-open", file.toString())
            else -> null
        }

    private fun sha256(path: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(path).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
    }

    /**
     * A downloaded update artifact staged for digest verification and installation.
     */
    private data class StagedArtifact(
        /** Local file to verify again before starting the installer. */
        val path: Path,
        /** Expected size and digest used to recheck the staged file. */
        val asset: UpdateAsset,
    )

    private companion object {
        const val MAX_ASSET_SIZE = 1_073_741_824L
        val DOWNLOAD_TIMEOUT: Duration = Duration.ofMinutes(10)
        val SHA256_PATTERN = Regex("[0-9a-f]{64}")
    }
}
