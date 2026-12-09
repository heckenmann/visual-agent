package de.heckenmann.visualagent.protocol

import de.heckenmann.visualagent.protocol.v1.MemoryState
import de.heckenmann.visualagent.protocol.v1.SkillSummary

/** Serializes the revision, bounds, and content of main agent memory. */
fun MainAgentMemorySnapshot.toWire(): MemoryState =
    MemoryState
        .newBuilder()
        .setContent(content)
        .setContentLength(contentLength)
        .setLimit(limit)
        .setRevision(revision)
        .build()

/** Reconstructs main agent memory from the local response. */
fun MemoryState.toMemorySnapshot(): MainAgentMemorySnapshot = MainAgentMemorySnapshot(content, contentLength, limit, revision)

/** Serializes one skill summary without losing optional read timestamps. */
fun SkillSearchResult.toWire(): SkillSummary =
    SkillSummary
        .newBuilder()
        .setId(id)
        .setTitle(title)
        .setSnippet(snippet)
        .setUpdatedAt(updatedAt)
        .setRevision(revision)
        .setReadCount(readCount)
        .apply { this@toWire.lastReadAt?.let { lastReadAt = it } }
        .build()

/** Reconstructs the skill summary used by the desktop. */
fun SkillSummary.toSearchResult(): SkillSearchResult =
    SkillSearchResult(id, title, snippet, updatedAt, revision, readCount, lastReadAt.takeIf { hasLastReadAt() })
