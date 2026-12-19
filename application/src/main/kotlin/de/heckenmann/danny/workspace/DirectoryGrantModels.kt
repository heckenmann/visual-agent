/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.workspace

import de.heckenmann.danny.protocol.DirectoryAccessMode
import de.heckenmann.danny.protocol.DirectoryGrantOrigin
import java.time.Instant

/** Authorized directory grant used inside the server boundary. */
data class DirectoryGrant(
    /** Stable identifier assigned to this authorization grant. */
    val id: String,
    /** Safe name shown to the user for the granted directory. */
    val displayName: String,
    /** Canonical server-side root, or null for a client-owned directory. */
    val canonicalRoot: String?,
    /** Source that created the authorization grant. */
    val origin: DirectoryGrantOrigin,
    /** Operations permitted by this grant. */
    val mode: DirectoryAccessMode,
    /** Client that owns the directory, or null for a server-owned root. */
    val ownerClientId: String?,
    /** Time when the grant was created. */
    val createdAt: Instant,
    /** Time when the grant was last updated. */
    val updatedAt: Instant,
)

/** Safe grant-relative entry metadata exposed to model tools. */
data class GrantedDirectoryEntry(
    /** Grant-relative path of the entry. */
    val path: String,
    /** Whether the entry is a directory rather than a file. */
    val directory: Boolean,
    /** File size in bytes, or null when the entry is a directory or size is unavailable. */
    val sizeBytes: Long?,
)

/** One bounded text-search match inside a granted root. */
data class GrantedDirectoryMatch(
    /** Grant-relative path of the file containing the match. */
    val path: String,
    /** One-based line number containing the match. */
    val line: Int,
    /** Bounded text excerpt around the matching line. */
    val snippet: String,
)
