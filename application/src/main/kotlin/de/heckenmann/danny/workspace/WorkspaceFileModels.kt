/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.workspace

import de.heckenmann.danny.knowledge.WorkspaceFileRecord

/** Search result for workspace files. */
data class WorkspaceSearchResult(
    /** Search text used to find the matching workspace files. */
    val query: String,
    /** Matching files in the result order. */
    val matches: List<WorkspaceSearchMatch>,
)

/** One workspace search hit. */
data class WorkspaceSearchMatch(
    /** Workspace file record that contains the match. */
    val record: WorkspaceFileRecord,
    /** Kind of match that selected the file, such as a name or content match. */
    val matchType: String,
    /** Bounded text excerpt showing the match. */
    val snippet: String,
)

/** Filesystem/DB reconciliation report. */
data class WorkspaceSyncResult(
    /** Number of files added to the workspace index. */
    val added: Int,
    /** Number of existing file records updated during reconciliation. */
    val updated: Int,
    /** Number of records removed because their files no longer exist. */
    val removed: Int,
    /** Total number of indexed files after reconciliation. */
    val total: Int,
)

/** Extracted text result with cache state. */
data class WorkspaceFileText(
    /** Extracted text content returned for the workspace file. */
    val text: String,
    /** Whether the text was served from the extraction cache. */
    val cached: Boolean,
)

/** Image metadata returned to tools and UI consumers. */
data class WorkspaceImageInfo(
    /** Image width in pixels. */
    val width: Int,
    /** Image height in pixels. */
    val height: Int,
    /** Detected image MIME type. */
    val mimeType: String,
    /** Original image file size in bytes. */
    val sizeBytes: Long,
    /** SHA-256 digest of the original image bytes. */
    val sha256: String,
)

/** Bounded base64 image payload. */
data class WorkspaceImageBytes(
    /** MIME type of the encoded image payload. */
    val mimeType: String,
    /** Base64-encoded image bytes. */
    val base64: String,
)
