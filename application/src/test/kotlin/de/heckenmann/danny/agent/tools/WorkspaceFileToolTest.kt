/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.agent.tools

import de.heckenmann.danny.agent.ChatResponse
import de.heckenmann.danny.agent.LLMProvider
import de.heckenmann.danny.agent.Message
import de.heckenmann.danny.agent.ShowResponse
import de.heckenmann.danny.agent.tools.api.DirectoryToolPort
import de.heckenmann.danny.agent.tools.api.ToolDirectoryEntry
import de.heckenmann.danny.agent.tools.api.ToolDirectoryGrant
import de.heckenmann.danny.agent.tools.api.ToolDirectoryMatch
import de.heckenmann.danny.agent.tools.api.ToolDirectoryMimeType
import de.heckenmann.danny.testsupport.TestPng
import de.heckenmann.danny.workspace.WorkspaceFileService
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.junit.jupiter.api.Test
import org.springframework.beans.BeansException
import org.springframework.beans.factory.ObjectProvider
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import java.nio.file.Files
import java.nio.file.Path
import java.util.stream.Stream
import kotlin.io.path.writeText
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorkspaceFileToolTest {
    @Test
    fun `workspace file tool lists reads hashes and analyzes images`() {
        val dbPath = tempDir().resolve("data/danny.db").toString()
        val service = WorkspaceFileService(FakeWorkspaceFileStore(), dbPath)
        val textFile = tempDir().resolve("notes.txt")
        Files.writeString(textFile, "Alpha")
        val imageFile = tempDir().resolve("pixel.png")
        TestPng.write(imageFile, 1, 1)
        val text = service.importFile(textFile.toFile())
        val image = service.importFile(imageFile.toFile())
        val tool = workspaceFileTool(service, SingleObjectProvider(FakeVisionProvider()))

        val help = checkNotNull(tool.definition.help)
        assertTrue(help.contains("![alt text](workspace:<path>)"))
        assertTrue(help.contains("Do not invent paths"))
        assertTrue(help.contains("native filesystem sandbox is read-only"))
        assertTrue(help.contains("do not run native or terminal permission preflight checks"))
        assertTrue(help.contains("its result is authoritative"))
        assertTrue(tool.definition.description.contains("do not invent paths"))
        assertTrue(tool.definition.description.contains("do not use terminal permission checks"))
        assertTrue(tool.definition.description.contains("analyzeFile sends content to the selected model"))

        val list = tool.execute("""{"action":"list"}""")
        val read = tool.execute("""{"action":"readText","id":"${text.id}"}""")
        val hash = Json.parseToJsonElement(tool.execute("""{"action":"hash","path":"${text.relativePath}"}""").content).jsonObject
        val info = Json.parseToJsonElement(tool.execute("""{"action":"imageInfo","id":"${image.id}"}""").content).jsonObject
        val analysis = tool.execute("""{"action":"analyzeImage","id":"${image.id}","prompt":"describe"}""")

        assertTrue(list.content.contains(text.relativePath))
        assertTrue(list.content.contains("imports"))
        assertTrue(read.content.contains("Alpha"))
        assertEquals("sha256", hash["algorithm"]!!.jsonPrimitive.content)
        assertEquals("1", info["width"]!!.jsonPrimitive.content)
        assertTrue(analysis.content.contains("vision ok"))
    }

    @Test
    fun `workspace file tool extracts pdf renders page preview and handles invalid actions`() {
        val dbPath = tempDir().resolve("data/danny.db").toString()
        val service = WorkspaceFileService(FakeWorkspaceFileStore(), dbPath)
        val pdfFile = tempDir().resolve("sample.pdf")
        writePdf(pdfFile, "Tool PDF")
        val pdf = service.importFile(pdfFile.toFile())
        val tool = workspaceFileTool(service, SingleObjectProvider(FakeVisionProvider()))

        val info = tool.execute("""{"action":"info","id":"${pdf.id}"}""")
        val text = tool.execute("""{"action":"extractPdfText","path":"${pdf.relativePath}"}""")
        val page = Json.parseToJsonElement(tool.execute("""{"action":"renderPdfPage","id":"${pdf.id}","page":1}""").content).jsonObject
        val unsupported = tool.execute("""{"action":"missing"}""")

        assertTrue(info.content.contains("application/pdf"))
        assertTrue(text.content.contains("Tool PDF"))
        assertEquals("generated/sample-page-1.png", page["path"]!!.jsonPrimitive.content)
        assertEquals("image/png", page["mimeType"]!!.jsonPrimitive.content)
        assertFalse(unsupported.success)
    }

    @Test
    fun `workspace file tool searches and syncs workspace files`() {
        val dbPath = tempDir().resolve("data/danny.db").toString()
        val service = WorkspaceFileService(FakeWorkspaceFileStore(), dbPath)
        val imported = service.createManagedFile("imports", "notes.txt", "Needle content".toByteArray(), "text/plain")
        val unmanaged = service.workspaceRoot().resolve("imports/manual.txt")
        unmanaged.parent.toFile().mkdirs()
        unmanaged.writeText("manual")
        val tool = workspaceFileTool(service, SingleObjectProvider(FakeVisionProvider()))

        service.createDirectory("", "needle-directory")
        val search = tool.execute("""{"action":"search","query":"needle"}""")
        val directorySearch = tool.execute("""{"action":"search","query":"needle","entryType":"directory"}""")
        val mimeSearch = tool.execute("""{"action":"search","query":"needle","entryType":"file","mimeType":"text/plain"}""")
        val nonMatchingMimeSearch =
            tool.execute("""{"action":"search","query":"needle","entryType":"file","mimeType":"image/png"}""")
        val sync = Json.parseToJsonElement(tool.execute("""{"action":"sync"}""").content).jsonObject

        assertTrue(search.content.contains(imported.relativePath))
        assertTrue(search.content.contains("needle-directory"))
        assertTrue(directorySearch.content.contains("needle-directory"))
        assertFalse(directorySearch.content.contains(imported.relativePath))
        assertTrue(mimeSearch.content.contains(imported.relativePath))
        assertFalse(nonMatchingMimeSearch.content.contains(imported.relativePath))
        assertEquals("1", sync["added"]!!.jsonPrimitive.content)
    }

    @Test
    fun `workspace MIME search limits results after filtering`() {
        val service = WorkspaceFileService(FakeWorkspaceFileStore(), tempDir().resolve("data/danny.db").toString())
        repeat(50) { index ->
            service.createManagedFile("imports", "match-$index.bin", byteArrayOf(1), "application/octet-stream")
        }
        val text = service.createManagedFile("imports", "match-text.txt", "content".toByteArray(), "text/plain")
        val tool = workspaceFileTool(service, SingleObjectProvider(FakeVisionProvider()))

        val result = tool.execute("""{"action":"search","query":"match","mimeType":"text/plain"}""")

        assertTrue(result.content.contains(text.relativePath))
    }

    @Test
    fun `workspace writes reject skill documents so skills remain database owned`() {
        val service = WorkspaceFileService(FakeWorkspaceFileStore(), tempDir().resolve("data/danny.db").toString())

        val error = assertFailsWith<IllegalArgumentException> { service.writeText("skills/SKILL.md", "# Wrong storage") }

        assertTrue(error.message!!.contains("SKILL_DOCUMENT_NOT_ALLOWED"))
        assertFalse(Files.exists(service.workspaceRoot().resolve("skills/SKILL.md")))
    }

    @Test
    fun `workspace file delete uses the server tool and removes metadata`() {
        val dbPath = tempDir().resolve("data/danny.db").toString()
        val service = WorkspaceFileService(FakeWorkspaceFileStore(), dbPath)
        val source = tempDir().resolve("remove-me.txt")
        Files.writeString(source, "remove")
        val imported = service.importFile(source.toFile())
        val tool = workspaceFileTool(service, SingleObjectProvider(FakeVisionProvider()))

        val result = Json.parseToJsonElement(tool.execute("""{"action":"delete","id":"${imported.id}"}""").content).jsonObject

        assertEquals("true", result["deleted"]!!.jsonPrimitive.content)
        assertFalse(Files.exists(service.workspaceRoot().resolve(imported.relativePath)))
        assertTrue(service.listFiles().none { it.id == imported.id })
    }

    @Test
    fun `workspace file tool deletes directories only when recursion is explicit`() {
        val dbPath = tempDir().resolve("data/danny.db").toString()
        val service = WorkspaceFileService(FakeWorkspaceFileStore(), dbPath)
        val imported = service.importFile("remove-me/nested", "file.txt", "remove".toByteArray())
        val tool = workspaceFileTool(service, SingleObjectProvider(FakeVisionProvider()))

        val result =
            Json
                .parseToJsonElement(tool.execute("""{"action":"deleteDirectory","path":"remove-me","recursive":true}""").content)
                .jsonObject

        assertEquals("true", result["recursive"]!!.jsonPrimitive.content)
        assertEquals("1", result["deletedFiles"]!!.jsonPrimitive.content)
        assertTrue(service.listFiles().none { it.id == imported.id })
    }

    @Test
    fun `workspace file tool uses opaque roots for directory grants without host paths`() {
        val tool = WorkspaceFileTool(mockk(relaxed = true), FakeDirectoryToolPort())

        val roots = tool.execute("""{"action":"listRoots"}""")
        val read = tool.execute("""{"action":"readText","rootId":"grant-client","path":"notes.txt"}""")
        val write =
            tool.execute(
                """{"action":"writeText","rootId":"grant-client","path":"notes.txt","content":"updated"}""",
            )

        assertTrue(roots.success)
        assertTrue(roots.content.contains("grant-client"))
        assertFalse(roots.content.contains("/home/"))
        assertTrue(read.content.contains("client content"))
        assertTrue(write.content.contains("notes.txt"))
    }

    @Test
    fun `workspace file tool transfers files across grant ids`() {
        val directories = FakeDirectoryToolPort()
        val tool = WorkspaceFileTool(mockk(relaxed = true), directories)

        val copy =
            tool.execute(
                """{"action":"copy","sourceRootId":"grant-source","sourcePath":"report.md","targetRootId":"grant-target","targetPath":"archive/report.md"}""",
            )
        val move =
            tool.execute(
                """{"action":"move","sourceRootId":"grant-source","sourcePath":"draft.md","targetRootId":"grant-target","targetPath":"published/draft.md"}""",
            )

        assertTrue(copy.success)
        assertTrue(move.success)
        assertEquals(Transfer("grant-source", "report.md", "grant-target", "archive/report.md"), directories.copyRequest)
        assertEquals(Transfer("grant-source", "draft.md", "grant-target", "published/draft.md"), directories.moveRequest)
    }

    private fun tempDir(): Path = Files.createTempDirectory("danny-workspace-tool-test")

    private fun writePdf(
        path: Path,
        text: String,
    ) {
        PDDocument().use { document ->
            val page = PDPage()
            document.addPage(page)
            PDPageContentStream(document, page).use { stream ->
                stream.beginText()
                stream.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), 12f)
                stream.newLineAtOffset(72f, 720f)
                stream.showText(text)
                stream.endText()
            }
            document.save(path.toFile())
        }
    }

    private class FakeVisionProvider : LLMProvider {
        override fun chatReactive(messages: List<Message>): Mono<ChatResponse> =
            Mono.just(ChatResponse(model = "fake", message = Message("assistant", "chat"), done = true))

        override fun streamReactive(messages: List<Message>): Flux<ChatResponse> = Flux.empty()

        override fun visionReactive(
            image: ByteArray,
            prompt: String,
        ): Mono<ChatResponse> =
            Mono.just(ChatResponse(model = "vision-model", message = Message("assistant", "vision ok: $prompt"), done = true))

        override fun embeddingsReactive(text: String): Mono<List<Double>> = Mono.just(emptyList())

        override fun isConnected(): Boolean = true

        override fun checkConnectionReactive(): Mono<Boolean> = Mono.just(true)

        override fun getModelsReactive(): Mono<List<String>> = Mono.just(listOf("vision-model"))

        override fun getModelDetailsReactive(modelName: String): Mono<ShowResponse> = Mono.just(ShowResponse(modelName, ""))
    }

    private class SingleObjectProvider<T : Any>(
        private val value: T,
    ) : ObjectProvider<T> {
        override fun getObject(): T = value

        override fun getObject(vararg args: Any?): T = value

        override fun getIfAvailable(): T = value

        override fun getIfUnique(): T = value

        override fun iterator(): MutableIterator<T> = mutableListOf(value).iterator()

        @Throws(BeansException::class)
        override fun stream(): Stream<T> = Stream.of(value)

        @Throws(BeansException::class)
        override fun orderedStream(): Stream<T> = stream()
    }

    private class FakeDirectoryToolPort : DirectoryToolPort {
        var copyRequest: Transfer? = null
        var moveRequest: Transfer? = null

        override fun listGrants(): List<ToolDirectoryGrant> =
            listOf(ToolDirectoryGrant("grant-client", "Client documents", "CLIENT", "READ_WRITE", available = true))

        override fun list(
            grantId: String,
            path: String,
        ): List<ToolDirectoryEntry> = listOf(ToolDirectoryEntry("notes.txt", directory = false, sizeBytes = 14))

        override fun readText(
            grantId: String,
            path: String,
        ): String = "client content"

        override fun detectMimeType(
            grantId: String,
            path: String,
        ): ToolDirectoryMimeType = ToolDirectoryMimeType("text/plain", 14)

        override fun search(
            grantId: String,
            query: String,
            path: String,
        ): List<ToolDirectoryMatch> = emptyList()

        override fun glob(
            grantId: String,
            path: String,
            pattern: String,
        ): List<ToolDirectoryEntry> = emptyList()

        override fun writeText(
            grantId: String,
            path: String,
            content: String,
        ): String = path

        override fun editText(
            grantId: String,
            path: String,
            oldText: String,
            newText: String,
        ): String = path

        override fun createDirectory(
            grantId: String,
            path: String,
        ): String = path

        override fun delete(
            grantId: String,
            path: String,
            recursive: Boolean,
        ) = Unit

        override fun copy(
            sourceGrantId: String,
            sourcePath: String,
            targetGrantId: String,
            targetPath: String,
        ): String = targetPath.also { copyRequest = Transfer(sourceGrantId, sourcePath, targetGrantId, targetPath) }

        override fun move(
            sourceGrantId: String,
            sourcePath: String,
            targetGrantId: String,
            targetPath: String,
        ): String = targetPath.also { moveRequest = Transfer(sourceGrantId, sourcePath, targetGrantId, targetPath) }
    }

    /**
     * The source and destination grants and paths for a file-transfer test.
     */
    private data class Transfer(
        /** Identifier of the source directory grant. */
        val sourceRootId: String,
        /** Grant-relative path copied from the source directory. */
        val sourcePath: String,
        /** Identifier of the destination directory grant. */
        val targetRootId: String,
        /** Grant-relative path written under the destination directory. */
        val targetPath: String,
    )
}
