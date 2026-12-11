package de.heckenmann.visualagent.protocol

import kotlinx.serialization.Serializable

/** Explicit desktop RPC arguments for DesktopDirectoryChildren. */
@Serializable
data class DesktopDirectoryChildren(
    val selectionId: String,
    val pageToken: String?,
)

/** Explicit desktop RPC arguments for DesktopServerGrant. */
@Serializable
data class DesktopServerGrant(
    val selectionId: String,
    val displayName: String,
    val mode: DirectoryAccessMode,
)

/** Explicit desktop RPC arguments for DesktopClientGrant. */
@Serializable
data class DesktopClientGrant(
    val registration: ClientDirectoryCapabilityRegistration,
    val displayName: String,
    val mode: DirectoryAccessMode,
)

/** Explicit desktop RPC arguments for DesktopUpdateGrant. */
@Serializable
data class DesktopUpdateGrant(
    val id: String,
    val displayName: String,
    val mode: DirectoryAccessMode,
)

/** Explicit desktop RPC arguments for DesktopPrepareGrant. */
@Serializable
data class DesktopPrepareGrant(
    val absolutePath: String,
    val mode: DirectoryAccessMode,
)

/** Explicit desktop RPC arguments for DesktopReactivateGrant. */
@Serializable
data class DesktopReactivateGrant(
    val grantId: String,
    val absolutePath: String,
    val mode: DirectoryAccessMode,
)
