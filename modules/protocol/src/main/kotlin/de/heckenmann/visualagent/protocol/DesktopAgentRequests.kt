package de.heckenmann.visualagent.protocol

import kotlinx.serialization.Serializable

/** Explicit desktop RPC arguments for DesktopAgentCreateRequest. */
@Serializable
data class DesktopAgentCreateRequest(
    val name: String,
    val role: String,
    val templateName: String,
)

/** Explicit desktop RPC arguments for DesktopAgentUpdateRequest. */
@Serializable
data class DesktopAgentUpdateRequest(
    val id: String,
    val name: String,
    val role: String,
    val config: AgentConfig,
)

/** Explicit desktop RPC arguments for DesktopAgentToolSelection. */
@Serializable
data class DesktopAgentToolSelection(
    val id: String,
    val selected: Boolean,
)
