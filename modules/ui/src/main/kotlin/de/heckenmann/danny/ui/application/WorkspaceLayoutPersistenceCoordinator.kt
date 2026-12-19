/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.application

import de.heckenmann.danny.protocol.LayoutSize
import de.heckenmann.danny.protocol.LayoutWindowState
import de.heckenmann.danny.protocol.WorkspaceLayoutPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Owns pending presentation layout updates and their ordered shutdown flush. */
class WorkspaceLayoutPersistenceCoordinator(
    private val port: WorkspaceLayoutPort,
) {
    private val pending = MutableStateFlow<WorkspaceLayoutUpdate?>(null)
    private val writes = Mutex()
    private var published: WorkspaceLayoutUpdate? = null
    private var persistedWindows: List<LayoutWindowState>? = null
    private var finished = false

    internal val updates: StateFlow<WorkspaceLayoutUpdate?> = pending

    /** Publishes presentation state without performing protocol or database work. */
    fun update(
        stage: LayoutSize,
        desktop: LayoutSize,
        windows: List<LayoutWindowState>,
    ) {
        pending.value = WorkspaceLayoutUpdate(stage, desktop, windows.toList())
    }

    internal suspend fun publishLatest() =
        withContext(Dispatchers.IO) {
            writes.withLock {
                if (!finished) publishPending()
            }
        }

    internal suspend fun flush() =
        withContext(Dispatchers.IO + NonCancellable) {
            writes.withLock {
                if (!finished) publishPending()
            }
        }

    /** Flushes the latest accepted state before closing protocol/server resources and stops future writes. */
    suspend fun finish() =
        withContext(Dispatchers.IO + NonCancellable) {
            writes.withLock {
                if (!finished) {
                    try {
                        publishPending()
                    } finally {
                        finished = true
                    }
                }
            }
        }

    private fun publishPending() {
        val update = pending.value ?: return
        if (update == published) return
        port.bind(update.stage, update.desktop, update.windows)
        if (update.windows != persistedWindows) {
            port.applyWindowStates(update.windows, notifyListeners = false)
            persistedWindows = update.windows
        }
        published = update
    }
}

/** Immutable pending presentation geometry and panel configuration. */
internal data class WorkspaceLayoutUpdate(
    /** Main stage size accepted from the desktop layout. */
    val stage: LayoutSize,
    /** Full desktop viewport size accepted from the host. */
    val desktop: LayoutSize,
    /** Ordered workspace panel states accepted for persistence. */
    val windows: List<LayoutWindowState>,
)
