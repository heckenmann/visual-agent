/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.files

import de.heckenmann.danny.protocol.CANVAS_MIME_TYPE
import de.heckenmann.danny.protocol.WorkspaceDownload
import de.heckenmann.danny.protocol.WorkspaceFile

/** Snapshot used to refresh the browser from the server-owned workspace. */
internal data class WorkspaceBrowserSnapshot(
    /** Managed workspace files available to the browser. */
    val files: List<WorkspaceFile>,
    /** Workspace-relative directories available to browse. */
    val directories: List<String>,
    /** Active workspace downloads shown by the browser. */
    val downloads: List<WorkspaceDownload>,
    /** Workspace root label displayed to the user. */
    val root: String,
)

/** Filters workspace records by free-text query and file category. */
internal fun filterWorkspaceFiles(
    files: List<WorkspaceFile>,
    query: String,
    typeFilter: String,
): List<WorkspaceFile> =
    files.filter { file ->
        val matchesQuery =
            query.isBlank() ||
                file.relativePath.contains(query, ignoreCase = true) ||
                file.originalName.contains(query, ignoreCase = true) ||
                file.sha256.contains(query, ignoreCase = true)
        val matchesType =
            typeFilter == ALL_FILE_TYPES ||
                (typeFilter == CANVAS_FILE_TYPE && file.mimeType == CANVAS_MIME_TYPE) ||
                (typeFilter == OTHER_FILE_TYPE && file.mimeType != CANVAS_MIME_TYPE)
        matchesQuery && matchesType
    }

internal const val ALL_FILE_TYPES = "__all__"
internal const val CANVAS_FILE_TYPE = "canvas"
internal const val OTHER_FILE_TYPE = "other"
