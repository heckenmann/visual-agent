package de.heckenmann.visualagent.protocol

import kotlinx.serialization.Serializable

/** Explicit desktop RPC arguments for DesktopWorkspaceCreateDirectory. */
@Serializable
data class DesktopWorkspaceCreateDirectory(
    val parentDirectory: String,
    val name: String,
)

/** Explicit desktop RPC arguments for DesktopWorkspaceRename. */
@Serializable
data class DesktopWorkspaceRename(
    val id: String,
    val requestedName: String,
)

/** Explicit desktop RPC arguments for DesktopWorkspaceDeleteDirectory. */
@Serializable
data class DesktopWorkspaceDeleteDirectory(
    val relativePath: String,
    val recursive: Boolean,
)
