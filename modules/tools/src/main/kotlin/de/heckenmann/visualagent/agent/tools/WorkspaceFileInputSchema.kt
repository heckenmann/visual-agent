package de.heckenmann.visualagent.agent.tools

import de.heckenmann.visualagent.agent.tools.api.AnnotatedToolInput
import de.heckenmann.visualagent.agent.tools.api.ToolInputContract
import de.heckenmann.visualagent.agent.tools.api.ToolInputField

internal val workspaceFileInput = AnnotatedToolInput(WorkspaceFileInput::class.java)

@ToolInputContract
private class WorkspaceFileInput(
    @ToolInputField(
        choices = [
            "listRoots",
            "list",
            "createDirectory",
            "search",
            "glob",
            "grep",
            "writeText",
            "edit",
            "copy",
            "move",
            "info",
            "sync",
            "delete",
            "deleteDirectory",
            "hash",
            "readText",
            "mime",
            "extractPdfText",
            "renderPdfPage",
            "imageInfo",
            "imageBytes",
            "analyzeImage",
            "analyzeFile",
        ],
        defaultValue = "list",
    )
    val action: String?,
    @ToolInputField(description = "Managed workspace or opaque grant from listRoots.")
    val rootId: String?,
    @ToolInputField(description = "Relative path under the selected root.")
    val path: String?,
    @ToolInputField(
        description = "Managed file ID for managed-file actions; a relative path is usually accepted instead.",
    )
    val id: String?,
    @ToolInputField(description = "Optional managed parent for createDirectory with name.")
    val parentDirectory: String?,
    @ToolInputField(description = "Directory name for managed createDirectory.")
    val name: String?,
    @ToolInputField(description = "Required for search and grep.")
    val query: String?,
    @ToolInputField(description = "Optional search filter.", choices = ["file", "directory"])
    val entryType: String?,
    @ToolInputField(description = "Optional file-type search filter; not for directories.")
    val mimeType: String?,
    @ToolInputField(description = "Required for glob.")
    val pattern: String?,
    @ToolInputField(description = "Required for writeText.")
    val content: String?,
    @ToolInputField(description = "Required for edit; must occur exactly once.")
    val oldText: String?,
    @ToolInputField(description = "Replacement for edit; may be empty.")
    val newText: String?,
    @ToolInputField(description = "Required root for copy or move source.")
    val sourceRootId: String?,
    @ToolInputField(description = "Required copy or move source path.")
    val sourcePath: String?,
    @ToolInputField(description = "Required root for copy or move target.")
    val targetRootId: String?,
    @ToolInputField(description = "Required copy or move destination path.")
    val targetPath: String?,
    @ToolInputField(description = "Explicitly enable recursive deletion.", defaultValue = "false")
    val recursive: Boolean?,
    @ToolInputField(description = "One-based page for renderPdfPage.", defaultValue = "1")
    val page: Int?,
    @ToolInputField(description = "Required for analyzeFile and analyzeImage.")
    val prompt: String?,
)
