/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.protocol

import io.grpc.Metadata
import io.grpc.Status
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val safeErrorKey = Metadata.Key.of("danny-error-bin", Metadata.BINARY_BYTE_MARSHALLER)

/**
 * Structured error details carried across the desktop RPC boundary.
 */
@Serializable
private data class DesktopRpcError(
    /** Structured failure details safe to display in the desktop client. */
    val error: UserFacingError,
    /** Whether certificate trust needs attention before retrying. */
    val certificateTrustRequired: Boolean,
)

/** Encodes only explicitly user-safe error details; raw backend errors are not sent to the desktop. */
fun Throwable.toDesktopRpcFailure(): RuntimeException {
    if (this is ProtocolOperationException) {
        val safe = DesktopRpcError(error, certificateTrustRequired)
        val trailers = Metadata().apply { put(safeErrorKey, Json.encodeToString(safe).encodeToByteArray()) }
        return Status.FAILED_PRECONDITION.withDescription("Application operation did not complete").asRuntimeException(trailers)
    }
    return when (this) {
        is IllegalArgumentException -> Status.INVALID_ARGUMENT.withDescription("Invalid application request").asRuntimeException()
        else -> Status.INTERNAL.withDescription("Application operation failed").asRuntimeException()
    }
}

/** Restores structured UI errors while preserving other gRPC status failures unchanged. */
fun Throwable.fromDesktopRpcFailure(): Throwable =
    Status.trailersFromThrowable(this)?.get(safeErrorKey)?.let { bytes ->
        runCatching { Json.decodeFromString<DesktopRpcError>(bytes.decodeToString()) }
            .getOrNull()
            ?.let { ProtocolOperationException(it.error, certificateTrustRequired = it.certificateTrustRequired) }
    } ?: this
