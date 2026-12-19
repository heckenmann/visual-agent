/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.workspace

import de.heckenmann.danny.protocol.ClientDirectoryCapabilityRegistration
import de.heckenmann.danny.protocol.ClientDirectoryFileAccess
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.prefs.Preferences

/**
 * Tracks live client capabilities and the local desktop selection until it is confirmed.
 *
 * A remote transport installs a proxy implementation of [ClientDirectoryFileAccess]; the local
 * desktop installs a direct adapter. Both are revoked when their connection closes.
 */
@Service
class ClientDirectoryCapabilityRegistry internal constructor(
    localClientId: () -> String,
) {
    @Autowired
    constructor() : this(::persistentDesktopClientId)

    internal val desktopClientId by lazy(localClientId)
    private val capabilities = ConcurrentHashMap<String, Capability>()

    /**
     * Registers a capability for the lifetime of its owning client connection.
     *
     * A reconnect may replace the capability only when the persisted grant remains owned by the
     * same client. A different client must never be able to take over an existing grant ID.
     */
    fun register(
        registration: ClientDirectoryCapabilityRegistration,
        access: ClientDirectoryFileAccess,
    ) = register(registration, access, null)

    internal fun registerLocal(
        registration: ClientDirectoryCapabilityRegistration,
        root: Path,
        access: ClientDirectoryFileAccess,
    ) = register(registration, access, root)

    private fun register(
        registration: ClientDirectoryCapabilityRegistration,
        access: ClientDirectoryFileAccess,
        localRoot: Path?,
    ) {
        capabilities.compute(registration.grantId) { _, current ->
            require(current == null || current.registration.clientId == registration.clientId) {
                "ACCESS_DENIED: directory grant belongs to another client"
            }
            Capability(registration, access, localRoot)
        }
    }

    /** Returns whether a currently connected client still owns the exact capability. */
    fun isAvailable(
        grantId: String,
        clientId: String,
    ): Boolean =
        capabilities[grantId]?.let { capability ->
            capability.registration.clientId == clientId && capability.access.isAvailable()
        } == true

    /** Returns whether an exact registration is live on the current client connection. */
    fun isAvailable(registration: ClientDirectoryCapabilityRegistration): Boolean =
        capabilities[registration.grantId]?.let { capability ->
            capability.registration == registration && capability.access.isAvailable()
        } == true

    /** Local roots are accepted only from the actual desktop adapter, never from the wire payload. */
    internal fun confirmedLocalRoot(registration: ClientDirectoryCapabilityRegistration): Path? =
        capabilities[registration.grantId]
            ?.takeIf { it.registration == registration && it.localRoot != null && it.registration.clientId == desktopClientId }
            ?.localRoot

    /** Resolves an active capability or fails without falling back to another client. */
    fun requireAccess(
        grantId: String,
        clientId: String,
    ): ClientDirectoryFileAccess {
        val capability = requireNotNull(capabilities[grantId]) { "CLIENT_DISCONNECTED: directory owner is unavailable" }
        require(capability.registration.clientId == clientId) { "ACCESS_DENIED: directory belongs to another client" }
        require(capability.access.isAvailable()) { "CLIENT_DISCONNECTED: directory owner is unavailable" }
        return capability.access
    }

    /** Immediately removes one capability when its grant is revoked. */
    fun revoke(grantId: String) {
        capabilities.remove(grantId)
    }

    /** Revokes every capability installed by one disconnected desktop client. */
    fun revokeClient(clientId: String) {
        capabilities.entries.removeIf { (_, capability) -> capability.registration.clientId == clientId }
    }

    /**
     * A live directory capability registered by a desktop client.
     */
    private data class Capability(
        /** Exact client registration associated with this live capability. */
        val registration: ClientDirectoryCapabilityRegistration,
        /** Active transport used to read and write the granted directory. */
        val access: ClientDirectoryFileAccess,
        /** Trusted local root supplied by the desktop adapter, when this is a local grant. */
        val localRoot: Path?,
    )
}

private fun persistentDesktopClientId(): String {
    val preferences = Preferences.userRoot().node("de.heckenmann.danny.desktop")
    return preferences.get("client.id", null) ?: UUID.randomUUID().toString().also { preferences.put("client.id", it) }
}
