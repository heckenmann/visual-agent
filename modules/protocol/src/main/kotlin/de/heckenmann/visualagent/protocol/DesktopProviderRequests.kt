package de.heckenmann.visualagent.protocol

import kotlinx.serialization.Serializable

/** Typed arguments of the provider model selection RPC. */
@Serializable
data class ProviderModelSelection(
    val providerId: String,
    val modelId: String,
)

/** Typed arguments of the provider profiles replacement RPC. */
@Serializable
data class ProviderProfilesReplacement(
    val profiles: List<ProviderProfile>,
    val expectedProfiles: List<ProviderProfile>,
)

/** Typed arguments of the task model assignments replacement RPC. */
@Serializable
data class TaskModelAssignmentsReplacement(
    val assignments: List<TaskModelAssignment>,
    val expectedAssignments: List<TaskModelAssignment>,
)

/** Typed arguments of the provider capability request RPC. */
@Serializable
data class ProviderCapabilityRequest(
    val providerId: String,
    val modelId: String,
    val capability: String,
)
