/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.knowledge

import reactor.core.publisher.Mono
import java.time.Instant

/** Durable, revisioned reference document owned by the main agent. */
data class MainAgentLongTermMemory(
    /** User-authored reference text added to each main-agent request. */
    val content: String,
    /** Number of Unicode code points in [content]. */
    val contentLength: Int,
    /** Current monotonic revision of the persisted document. */
    val revision: Long,
    /** Time when this revision was last saved. */
    val updatedAt: Instant,
)

/** Result of an optimistic main-agent memory replacement. */
sealed interface MainAgentLongTermMemoryEdit {
    /** Successfully persisted replacement. */
    data class Saved(
        /** Snapshot containing the newly persisted revision. */
        val memory: MainAgentLongTermMemory,
    ) : MainAgentLongTermMemoryEdit

    /** The supplied revision is stale. */
    data class Conflict(
        /** Current snapshot that conflicted with the replacement request. */
        val memory: MainAgentLongTermMemory,
    ) : MainAgentLongTermMemoryEdit
}

/** Stores one bounded, durable document that is injected into main-agent requests. */
interface MainAgentLongTermMemoryStore {
    /** Returns the current durable memory snapshot. */
    fun snapshot(): MainAgentLongTermMemory

    /** Replaces the document only when [expectedRevision] remains current. */
    fun replace(
        content: String,
        expectedRevision: Long,
        maxCodePoints: Int,
    ): MainAgentLongTermMemoryEdit

    /** Reactive counterpart of [snapshot]. */
    fun snapshotReactive(): Mono<MainAgentLongTermMemory> = Mono.fromCallable { snapshot() }

    /** Reactive counterpart of [replace]. */
    fun replaceReactive(
        content: String,
        expectedRevision: Long,
        maxCodePoints: Int,
    ): Mono<MainAgentLongTermMemoryEdit> = Mono.fromCallable { replace(content, expectedRevision, maxCodePoints) }
}

/** In-memory implementation used only by the legacy test-oriented manager constructor. */
internal class InMemoryMainAgentLongTermMemoryStore : MainAgentLongTermMemoryStore {
    private var current = MainAgentLongTermMemory("", 0, 0, Instant.EPOCH)

    @Synchronized
    override fun snapshot(): MainAgentLongTermMemory = current

    @Synchronized
    override fun replace(
        content: String,
        expectedRevision: Long,
        maxCodePoints: Int,
    ): MainAgentLongTermMemoryEdit {
        val contentLength = content.codePointCount(0, content.length)
        require(contentLength <= maxCodePoints) { "Main-agent memory exceeds its configured limit" }
        if (expectedRevision != current.revision) return MainAgentLongTermMemoryEdit.Conflict(current)
        current = MainAgentLongTermMemory(content, contentLength, current.revision + 1, Instant.now())
        return MainAgentLongTermMemoryEdit.Saved(current)
    }

    override fun snapshotReactive(): Mono<MainAgentLongTermMemory> = Mono.fromCallable { snapshot() }

    override fun replaceReactive(
        content: String,
        expectedRevision: Long,
        maxCodePoints: Int,
    ): Mono<MainAgentLongTermMemoryEdit> = Mono.fromCallable { replace(content, expectedRevision, maxCodePoints) }
}
