package de.heckenmann.visualagent.canvas

import de.heckenmann.visualagent.error.CanvasOperationException
import de.heckenmann.visualagent.knowledge.WorkspaceFileRecord
import de.heckenmann.visualagent.knowledge.WorkspaceFileStore
import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.workspace.WorkspaceFilePaths
import de.heckenmann.visualagent.workspace.WorkspaceFileService
import org.junit.jupiter.api.Test
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CanvasDocumentRevisionTest {
    @Test
    fun `failed open preserves memory and the auto-saved document`() =
        withCanvasService { service, workspace ->
            val before = service.drawText("Current document", 0.0, 0.0, "#fff")
            val invalid =
                workspace.createManagedFile(
                    directoryName = "canvas",
                    requestedName = "corrupt.canvas",
                    bytes = "invalid canvas".toByteArray(),
                    mimeType = WorkspaceFilePaths.CANVAS_MIME_TYPE,
                )
            val rejected = assertFailsWith<CanvasOperationException> { service.openDocument(invalid.id, null) }

            assertEquals("Could not open canvas document", rejected.summary)
            assertEquals(before, service.snapshot())
            assertEquals(before.figures, InMemoryCanvasService(workspace).snapshot().figures)
        }

    @Test
    fun `opening another document invalidates old transforms and freehand strokes`() =
        withCanvasService { service, workspace ->
            service.drawCircle(30.0, 30.0, 10.0, "#0f0")
            val saved = service.saveDocument("circle")
            val before = service.drawText("Current document", 0.0, 0.0, "#fff")
            val opened = service.openDocument(saved.id, null)
            val stroke = listOf(CanvasPoint(0.0, 0.0), CanvasPoint(8.0, 12.0))

            assertFailsWith<CanvasOperationException> {
                service.applyEdit(CanvasEdit(before.revision, setOf(0), deleteSelection = true))
            }
            val staleStroke =
                assertFailsWith<CanvasOperationException> {
                    service.drawStroke(stroke, "#ffffff", 2.0, expectedRevision = before.revision)
                }
            assertEquals("Canvas changed", staleStroke.summary)
            assertEquals(opened, service.snapshot())
            assertEquals(opened.figures, InMemoryCanvasService(workspace).snapshot().figures)
            assertEquals(2, service.drawStroke(stroke, "#ffffff", 2.0, expectedRevision = opened.revision).figureCount)
        }
}

internal fun withCanvasService(block: (InMemoryCanvasService, WorkspaceFileService) -> Unit) {
    val directory = createTempDirectory("visual-agent-canvas-test")
    try {
        val dbPath = directory.resolve("data/visual-agent.db").toString()
        val workspace = WorkspaceFileService(FakeCanvasWorkspaceFileStore(), dbPath)
        block(InMemoryCanvasService(workspace), workspace)
    } finally {
        directory.toFile().deleteRecursively()
    }
}

private class FakeCanvasWorkspaceFileStore : WorkspaceFileStore {
    private val records = linkedMapOf<String, WorkspaceFileRecord>()

    override fun saveWorkspaceFile(record: WorkspaceFileRecord) {
        records[record.id] = record
    }

    override fun listWorkspaceFiles(): List<WorkspaceFileRecord> = records.values.toList()

    override fun getWorkspaceFile(id: String): WorkspaceFileRecord? = records[id]

    override fun getWorkspaceFileByPath(relativePath: String): WorkspaceFileRecord? =
        records.values.firstOrNull { it.relativePath == relativePath }

    override fun deleteWorkspaceFile(id: String): Boolean = records.remove(id) != null
}
