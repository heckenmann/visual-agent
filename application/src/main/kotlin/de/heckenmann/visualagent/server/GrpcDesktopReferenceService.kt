package de.heckenmann.visualagent.server

import de.heckenmann.visualagent.protocol.MainAgentMemoryPort
import de.heckenmann.visualagent.protocol.MainAgentMemoryUpdate
import de.heckenmann.visualagent.protocol.OpenSourceLicensePort
import de.heckenmann.visualagent.protocol.SkillCreateResult
import de.heckenmann.visualagent.protocol.SkillDeleteResult
import de.heckenmann.visualagent.protocol.SkillPort
import de.heckenmann.visualagent.protocol.SkillSearchResult
import de.heckenmann.visualagent.protocol.SkillUpdateResult
import de.heckenmann.visualagent.protocol.toWire
import de.heckenmann.visualagent.protocol.v1.DeletedSkill
import de.heckenmann.visualagent.protocol.v1.DesktopReferenceServiceGrpc
import de.heckenmann.visualagent.protocol.v1.LicenseDocument
import de.heckenmann.visualagent.protocol.v1.LicenseDocumentsResponse
import de.heckenmann.visualagent.protocol.v1.MemoryReplaceRequest
import de.heckenmann.visualagent.protocol.v1.MemoryReplaceResponse
import de.heckenmann.visualagent.protocol.v1.MemoryState
import de.heckenmann.visualagent.protocol.v1.ReferenceRequest
import de.heckenmann.visualagent.protocol.v1.SkillCreateRequest
import de.heckenmann.visualagent.protocol.v1.SkillDeleteRequest
import de.heckenmann.visualagent.protocol.v1.SkillIdRequest
import de.heckenmann.visualagent.protocol.v1.SkillMutationResponse
import de.heckenmann.visualagent.protocol.v1.SkillReadResponse
import de.heckenmann.visualagent.protocol.v1.SkillSearchRequest
import de.heckenmann.visualagent.protocol.v1.SkillSearchResponse
import de.heckenmann.visualagent.protocol.v1.SkillUpdateRequest
import io.grpc.Status
import io.grpc.stub.StreamObserver
import org.springframework.stereotype.Component

/** Serves reference operations over the same-process transport, preserving optimistic revisions. */
@Component
class GrpcDesktopReferenceService(
    private val memory: MainAgentMemoryPort,
    private val skills: SkillPort,
    private val licenses: OpenSourceLicensePort,
) : DesktopReferenceServiceGrpc.DesktopReferenceServiceImplBase(),
    DesktopOnlyGrpcService {
    override fun readMemory(
        request: ReferenceRequest,
        responseObserver: StreamObserver<MemoryState>,
    ) = respond(responseObserver) { memory.snapshot().toWire() }

    override fun replaceMemory(
        request: MemoryReplaceRequest,
        responseObserver: StreamObserver<MemoryReplaceResponse>,
    ) = respond(responseObserver) {
        val result = memory.replace(request.content, request.expectedRevision)
        MemoryReplaceResponse
            .newBuilder()
            .apply {
                when (result) {
                    is MainAgentMemoryUpdate.Saved -> saved = result.snapshot.toWire()
                    is MainAgentMemoryUpdate.Conflict -> conflict = result.snapshot.toWire()
                }
            }.build()
    }

    override fun searchSkills(
        request: SkillSearchRequest,
        responseObserver: StreamObserver<SkillSearchResponse>,
    ) = respond(responseObserver) {
        SkillSearchResponse
            .newBuilder()
            .addAllSkills(
                skills.search(request.query, request.limit).map(SkillSearchResult::toWire),
            ).build()
    }

    override fun readSkill(
        request: SkillIdRequest,
        responseObserver: StreamObserver<SkillReadResponse>,
    ) = respond(responseObserver) {
        val skill = skills.get(request.id)
        if (skill == null) {
            SkillReadResponse.getDefaultInstance()
        } else {
            SkillReadResponse
                .newBuilder()
                .setSummary(skill.summary.toWire())
                .setContent(skill.content)
                .build()
        }
    }

    override fun createSkill(
        request: SkillCreateRequest,
        responseObserver: StreamObserver<SkillMutationResponse>,
    ) = respond(responseObserver) {
        val result = skills.create(request.title, request.content)
        SkillMutationResponse
            .newBuilder()
            .apply {
                when (result) {
                    is SkillCreateResult.Created -> created = result.skill.toWire()
                    is SkillCreateResult.Duplicate -> duplicate = result.skill.toWire()
                }
            }.build()
    }

    override fun updateSkill(
        request: SkillUpdateRequest,
        responseObserver: StreamObserver<SkillMutationResponse>,
    ) = respond(responseObserver) {
        val result = skills.update(request.id, request.expectedRevision, request.title, request.content)
        SkillMutationResponse
            .newBuilder()
            .apply {
                when (result) {
                    is SkillUpdateResult.Updated -> updated = result.skill.toWire()
                    is SkillUpdateResult.Conflict -> conflict = result.skill.toWire()
                    is SkillUpdateResult.Duplicate -> duplicate = result.skill.toWire()
                    SkillUpdateResult.NotFound -> notFound = true
                }
            }.build()
    }

    override fun deleteSkill(
        request: SkillDeleteRequest,
        responseObserver: StreamObserver<SkillMutationResponse>,
    ) = respond(responseObserver) {
        val result = skills.delete(request.id, request.expectedRevision)
        SkillMutationResponse
            .newBuilder()
            .apply {
                when (result) {
                    is SkillDeleteResult.Deleted ->
                        deleted =
                            DeletedSkill
                                .newBuilder()
                                .setId(result.id)
                                .setTitle(result.title)
                                .setRevision(result.revision)
                                .build()
                    is SkillDeleteResult.Conflict -> conflict = result.skill.toWire()
                    SkillDeleteResult.NotFound -> notFound = true
                }
            }.build()
    }

    override fun readLicenses(
        request: ReferenceRequest,
        responseObserver: StreamObserver<LicenseDocumentsResponse>,
    ) = respond(responseObserver) {
        LicenseDocumentsResponse
            .newBuilder()
            .addAllDocuments(
                licenses.documents().map {
                    LicenseDocument
                        .newBuilder()
                        .setComponent(it.component)
                        .setPath(it.path)
                        .setText(it.text)
                        .build()
                },
            ).build()
    }

    private fun <T> respond(
        observer: StreamObserver<T>,
        operation: () -> T,
    ) {
        val result =
            try {
                operation()
            } catch (_: IllegalArgumentException) {
                observer.onError(Status.INVALID_ARGUMENT.withDescription("Invalid desktop reference request").asRuntimeException())
                return
            } catch (_: Exception) {
                observer.onError(Status.INTERNAL.withDescription("Desktop reference operation failed").asRuntimeException())
                return
            }
        observer.onNext(result)
        observer.onCompleted()
    }
}
