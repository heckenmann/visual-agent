/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.workspace

/** User-requested remote workspace download. */
data class WorkspaceDownloadRequest(
    /** Remote URL or supported source identifier to download. */
    val source: String,
    /** Optional workspace-relative destination directory. */
    val directory: String? = null,
    /** Optional destination filename, or null to derive it from the source. */
    val filename: String? = null,
)

/** Internal state for one active workspace download. */
internal data class WorkspaceDownloadJob(
    /** Stable identifier used to control and report this download. */
    val id: String,
    /** Workspace-relative destination path for the downloaded file. */
    val relativePath: String,
    /** Mutable control state for pausing, resuming, or cancelling the transfer. */
    val control: WorkspaceDownloadControl,
    /** Callback that publishes transfer status changes. */
    val onStatus: (de.heckenmann.danny.protocol.DownloadActivityStatus) -> Unit = {},
    /** Whether the active transfer is currently paused. */
    @Volatile var paused: Boolean = false,
    /** MIME type detected for the downloaded content, when available. */
    @Volatile var mimeType: String? = null,
    /** Downloaded content size in bytes, when known. */
    @Volatile var sizeBytes: Long? = null,
    /** SHA-256 digest of the downloaded content, when calculated. */
    @Volatile var sha256: String? = null,
    /** Result of content validation, when validation has completed. */
    @Volatile var validationResult: String? = null,
)

/** Content-derived MIME metadata for one managed workspace file. */
data class WorkspaceMimeTypeInfo(
    /** MIME type detected from the file content. */
    val detectedMimeType: String,
    /** MIME type currently stored with the workspace file. */
    val storedMimeType: String,
    /** Workspace file size in bytes. */
    val sizeBytes: Long,
    /** SHA-256 digest of the workspace file content. */
    val sha256: String,
)

/** Destination and source details normalized before a transfer starts. */
internal data class WorkspaceDownloadTarget(
    /** Normalized remote source URL. */
    val source: java.net.URI,
    /** Workspace directory that will contain the downloaded file. */
    val directory: java.nio.file.Path,
    /** Requested filename before destination normalization. */
    val requestedName: String,
)
