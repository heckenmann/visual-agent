package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.protocol.MainAgentMemoryPort
import de.heckenmann.visualagent.protocol.MainAgentMemorySnapshot
import de.heckenmann.visualagent.protocol.MainAgentMemoryUpdate
import de.heckenmann.visualagent.protocol.OpenSourceLicenseDocument
import de.heckenmann.visualagent.protocol.OpenSourceLicensePort
import de.heckenmann.visualagent.protocol.SkillCreateResult
import de.heckenmann.visualagent.protocol.SkillDeleteResult
import de.heckenmann.visualagent.protocol.SkillDocument
import de.heckenmann.visualagent.protocol.SkillPort
import de.heckenmann.visualagent.protocol.SkillSearchResult
import de.heckenmann.visualagent.protocol.SkillUpdateResult
import de.heckenmann.visualagent.protocol.toMemorySnapshot
import de.heckenmann.visualagent.protocol.toSearchResult
import de.heckenmann.visualagent.protocol.v1.DesktopReferenceServiceGrpc
import de.heckenmann.visualagent.protocol.v1.MemoryReplaceRequest
import de.heckenmann.visualagent.protocol.v1.ReferenceRequest
import de.heckenmann.visualagent.protocol.v1.SkillCreateRequest
import de.heckenmann.visualagent.protocol.v1.SkillDeleteRequest
import de.heckenmann.visualagent.protocol.v1.SkillIdRequest
import de.heckenmann.visualagent.protocol.v1.SkillSearchRequest
import de.heckenmann.visualagent.protocol.v1.SkillSummary
import de.heckenmann.visualagent.protocol.v1.SkillUpdateRequest
import io.grpc.Channel
import java.util.concurrent.TimeUnit

/** Client for reference documents; no direct server port is available to this adapter. */
internal class GrpcDesktopReferenceClient(
    channel: Channel,
) : MainAgentMemoryPort,
    SkillPort,
    OpenSourceLicensePort {
    private val stub = DesktopReferenceServiceGrpc.newBlockingStub(channel)

    override fun snapshot(): MainAgentMemorySnapshot = rpc().readMemory(ReferenceRequest.getDefaultInstance()).toMemorySnapshot()

    override fun replace(
        content: String,
        expectedRevision: Long,
    ): MainAgentMemoryUpdate {
        val result =
            rpc().replaceMemory(
                MemoryReplaceRequest
                    .newBuilder()
                    .setContent(content)
                    .setExpectedRevision(expectedRevision)
                    .build(),
            )
        return when {
            result.hasSaved() -> MainAgentMemoryUpdate.Saved(result.saved.toMemorySnapshot())
            result.hasConflict() -> MainAgentMemoryUpdate.Conflict(result.conflict.toMemorySnapshot())
            else -> error("Invalid memory replacement response")
        }
    }

    override fun search(
        query: String,
        limit: Int,
    ): List<SkillSearchResult> =
        rpc()
            .searchSkills(
                SkillSearchRequest
                    .newBuilder()
                    .setQuery(query)
                    .setLimit(limit)
                    .build(),
            ).skillsList
            .map(SkillSummary::toSearchResult)

    override fun get(id: String): SkillDocument? {
        val response = rpc().readSkill(SkillIdRequest.newBuilder().setId(id).build())
        return if (response.hasSummary()) SkillDocument(response.summary.toSearchResult(), response.content) else null
    }

    override fun create(
        title: String,
        content: String,
    ): SkillCreateResult {
        val result =
            rpc().createSkill(
                SkillCreateRequest
                    .newBuilder()
                    .setTitle(title)
                    .setContent(content)
                    .build(),
            )
        return when {
            result.hasCreated() -> SkillCreateResult.Created(result.created.toSearchResult())
            result.hasDuplicate() -> SkillCreateResult.Duplicate(result.duplicate.toSearchResult())
            else -> error("Invalid skill creation response")
        }
    }

    override fun update(
        id: String,
        expectedRevision: Long,
        title: String,
        content: String,
    ): SkillUpdateResult {
        val result =
            rpc().updateSkill(
                SkillUpdateRequest
                    .newBuilder()
                    .setId(id)
                    .setExpectedRevision(expectedRevision)
                    .setTitle(title)
                    .setContent(content)
                    .build(),
            )
        return when {
            result.hasUpdated() -> SkillUpdateResult.Updated(result.updated.toSearchResult())
            result.hasConflict() -> SkillUpdateResult.Conflict(result.conflict.toSearchResult())
            result.hasDuplicate() -> SkillUpdateResult.Duplicate(result.duplicate.toSearchResult())
            result.notFound -> SkillUpdateResult.NotFound
            else -> error("Invalid skill update response")
        }
    }

    override fun delete(
        id: String,
        expectedRevision: Long,
    ): SkillDeleteResult {
        val result =
            rpc().deleteSkill(
                SkillDeleteRequest
                    .newBuilder()
                    .setId(id)
                    .setExpectedRevision(expectedRevision)
                    .build(),
            )
        return when {
            result.hasDeleted() -> result.deleted.let { SkillDeleteResult.Deleted(it.id, it.title, it.revision) }
            result.hasConflict() -> SkillDeleteResult.Conflict(result.conflict.toSearchResult())
            result.notFound -> SkillDeleteResult.NotFound
            else -> error("Invalid skill deletion response")
        }
    }

    override fun documents(): List<OpenSourceLicenseDocument> =
        rpc().readLicenses(ReferenceRequest.getDefaultInstance()).documentsList.map {
            OpenSourceLicenseDocument(it.component, it.path, it.text)
        }

    private fun rpc() = stub.withDeadlineAfter(5, TimeUnit.SECONDS)
}
