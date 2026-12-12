package de.heckenmann.visualagent.ui.files

import de.heckenmann.visualagent.protocol.CANVAS_MIME_TYPE
import de.heckenmann.visualagent.protocol.WorkspaceDownload
import de.heckenmann.visualagent.protocol.WorkspaceFile

/** Snapshot used to refresh the browser from the server-owned workspace. */
internal data class WorkspaceBrowserSnapshot(
    val files: List<WorkspaceFile>,
    val directories: List<String>,
    val downloads: List<WorkspaceDownload>,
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
