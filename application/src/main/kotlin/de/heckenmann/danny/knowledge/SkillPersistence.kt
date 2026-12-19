/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.knowledge

import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import java.time.Instant

/** Persisted reusable Markdown knowledge authored by a model or user. */
data class SkillRecord(
    /** Stable identifier of the stored skill. */
    val id: String,
    /** Human-readable skill title. */
    val title: String,
    /** Markdown instructions and reference content of the skill. */
    val content: String,
    /** Time when the skill was first stored. */
    val createdAt: Instant,
    /** Time when the skill was last changed. */
    val updatedAt: Instant,
    /** Monotonic revision used to reject stale updates. */
    val revision: Long,
    /** Number of times the model has read the skill. */
    val readCount: Long,
    /** Time of the most recent model read, or null when never read. */
    val lastReadAt: Instant?,
)

/** Bounded indexed result for a skill search. */
data class SkillSearchRecord(
    /** Stable identifier of the matching skill. */
    val id: String,
    /** Human-readable title of the matching skill. */
    val title: String,
    /** Bounded excerpt from the matching skill content. */
    val snippet: String,
    /** Time when the matching skill was last changed. */
    val updatedAt: Instant,
    /** Current revision of the matching skill. */
    val revision: Long,
    /** Number of times the model has read the matching skill. */
    val readCount: Long,
    /** Most recent model-read time, or null when never read. */
    val lastReadAt: Instant?,
)

/** Outcome of creating a skill. */
sealed interface SkillCreateResult {
    /** A new skill was stored. */
    data class Created(
        /** Newly persisted skill record. */
        val skill: SkillRecord,
    ) : SkillCreateResult

    /** An exact duplicate already exists. */
    data class Duplicate(
        /** Existing skill record that matched the submitted content. */
        val skill: SkillRecord,
    ) : SkillCreateResult
}

/** Outcome of updating a skill. */
sealed interface SkillUpdateResult {
    /** The skill was updated. */
    data class Updated(
        /** Skill record after the successful update. */
        val skill: SkillRecord,
    ) : SkillUpdateResult

    /** The supplied revision did not match the stored revision. */
    data class Conflict(
        /** Current stored record whose revision differed from the request. */
        val skill: SkillRecord,
    ) : SkillUpdateResult

    /** An exact duplicate already exists under another ID. */
    data class Duplicate(
        /** Existing skill record that duplicates the updated content. */
        val skill: SkillRecord,
    ) : SkillUpdateResult

    /** No skill exists for the requested ID. */
    data object NotFound : SkillUpdateResult
}

/** Outcome of deleting a skill. */
sealed interface SkillDeleteResult {
    /** The skill was deleted and its minimal audit record was written. */
    data class Deleted(
        /** Identifier of the deleted skill. */
        val id: String,
        /** Title retained in the deletion audit record. */
        val title: String,
        /** Final revision recorded at deletion time. */
        val revision: Long,
        /** Time when the skill was deleted. */
        val deletedAt: Instant,
    ) : SkillDeleteResult

    /** The supplied revision did not match the stored revision. */
    data class Conflict(
        /** Current stored record whose revision differed from the request. */
        val skill: SkillRecord,
    ) : SkillDeleteResult

    /** No skill exists for the requested ID. */
    data object NotFound : SkillDeleteResult
}

/** Stores, searches, reads, updates, and deletes reusable Markdown skills. */
interface SkillStore {
    /** Creates a skill or returns the existing exact duplicate. */
    fun createSkill(
        title: String,
        content: String,
    ): SkillCreateResult

    /** Searches title and Markdown content using the database FTS index. */
    fun searchSkills(
        query: String,
        limit: Int = 5,
    ): List<SkillSearchRecord>

    /** Returns a skill without recording model-read telemetry. */
    fun getSkill(id: String): SkillRecord?

    /** Returns a skill and atomically records one successful model read. */
    fun readSkill(
        id: String,
        isCancelled: () -> Boolean = { false },
    ): SkillRecord?

    /** Updates a skill only when the expected revision is current. */
    fun updateSkill(
        id: String,
        expectedRevision: Long,
        title: String,
        content: String,
    ): SkillUpdateResult

    /** Deletes a skill only when the expected revision is current. */
    fun deleteSkill(
        id: String,
        expectedRevision: Long,
    ): SkillDeleteResult

    /** Reactive counterpart of [createSkill]. */
    fun createSkillReactive(
        title: String,
        content: String,
    ): Mono<SkillCreateResult> = Mono.fromCallable { createSkill(title, content) }

    /** Reactive counterpart of [searchSkills]. */
    fun searchSkillsReactive(
        query: String,
        limit: Int = 5,
    ): Flux<SkillSearchRecord> = Flux.defer { Flux.fromIterable(searchSkills(query, limit)) }

    /** Reactive counterpart of [getSkill]. */
    fun getSkillReactive(id: String): Mono<SkillRecord> = Mono.fromCallable { getSkill(id) }

    /** Reactive counterpart of [readSkill]. */
    fun readSkillReactive(
        id: String,
        isCancelled: () -> Boolean = { false },
    ): Mono<SkillRecord> = Mono.fromCallable { readSkill(id, isCancelled) }

    /** Reactive counterpart of [updateSkill]. */
    fun updateSkillReactive(
        id: String,
        expectedRevision: Long,
        title: String,
        content: String,
    ): Mono<SkillUpdateResult> = Mono.fromCallable { updateSkill(id, expectedRevision, title, content) }

    /** Reactive counterpart of [deleteSkill]. */
    fun deleteSkillReactive(
        id: String,
        expectedRevision: Long,
    ): Mono<SkillDeleteResult> = Mono.fromCallable { deleteSkill(id, expectedRevision) }
}
