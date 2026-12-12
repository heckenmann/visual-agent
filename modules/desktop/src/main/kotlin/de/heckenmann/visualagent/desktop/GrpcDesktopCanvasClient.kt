package de.heckenmann.visualagent.desktop

import de.heckenmann.visualagent.model.CanvasMindMapCommand
import de.heckenmann.visualagent.protocol.CanvasCircleInput
import de.heckenmann.visualagent.protocol.CanvasDocumentReference
import de.heckenmann.visualagent.protocol.CanvasEdit
import de.heckenmann.visualagent.protocol.CanvasImageSnapshot
import de.heckenmann.visualagent.protocol.CanvasLineInput
import de.heckenmann.visualagent.protocol.CanvasMoveInput
import de.heckenmann.visualagent.protocol.CanvasOpenInput
import de.heckenmann.visualagent.protocol.CanvasPoint
import de.heckenmann.visualagent.protocol.CanvasPort
import de.heckenmann.visualagent.protocol.CanvasRectangleInput
import de.heckenmann.visualagent.protocol.CanvasResizeInput
import de.heckenmann.visualagent.protocol.CanvasSnapshot
import de.heckenmann.visualagent.protocol.CanvasStrokeInput
import de.heckenmann.visualagent.protocol.CanvasSvgImportResult
import de.heckenmann.visualagent.protocol.CanvasTextInput
import de.heckenmann.visualagent.protocol.fromDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopCanvasServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopCanvasValue
import io.grpc.Channel
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit

/** Client-only adapter for canvas commands and document persistence. */
internal class GrpcDesktopCanvasClient(
    channel: Channel,
) : CanvasPort {
    private val stub = DesktopCanvasServiceGrpc.newBlockingStub(channel)
    private val empty = DesktopCanvasValue.getDefaultInstance()

    override fun snapshot(): CanvasSnapshot = Json.decodeFromString(call { it.snapshot(empty).json })

    override fun clear(): CanvasSnapshot = Json.decodeFromString(call { it.clear(empty).json })

    override fun undo(): CanvasSnapshot = Json.decodeFromString(call { it.undo(empty).json })

    override fun redo(): CanvasSnapshot = Json.decodeFromString(call { it.redo(empty).json })

    override fun applyMindMapCommand(command: CanvasMindMapCommand): CanvasSnapshot =
        Json.decodeFromString(call { it.applyMindMapCommand(payload(command)).json })

    override fun drawText(
        text: String,
        x: Double,
        y: Double,
        color: String,
    ): CanvasSnapshot = Json.decodeFromString(call { it.drawText(payload(CanvasTextInput(text, x, y, color))).json })

    override fun drawRect(
        x: Double,
        y: Double,
        width: Double,
        height: Double,
        fillColor: String,
        strokeColor: String?,
    ): CanvasSnapshot =
        Json.decodeFromString(call { it.drawRect(payload(CanvasRectangleInput(x, y, width, height, fillColor, strokeColor))).json })

    override fun drawLine(
        x1: Double,
        y1: Double,
        x2: Double,
        y2: Double,
        color: String,
        width: Double,
    ): CanvasSnapshot = Json.decodeFromString(call { it.drawLine(payload(CanvasLineInput(x1, y1, x2, y2, color, width))).json })

    override fun drawStroke(
        points: List<CanvasPoint>,
        color: String,
        width: Double,
        expectedRevision: Long,
    ): CanvasSnapshot =
        Json.decodeFromString(call { it.drawStroke(payload(CanvasStrokeInput(points, color, width, expectedRevision))).json })

    override fun drawCircle(
        centerX: Double,
        centerY: Double,
        radius: Double,
        fillColor: String,
    ): CanvasSnapshot = Json.decodeFromString(call { it.drawCircle(payload(CanvasCircleInput(centerX, centerY, radius, fillColor))).json })

    override fun importSvg(svg: String): CanvasSvgImportResult = Json.decodeFromString(call { it.importSvg(payload(svg)).json })

    override fun insertImage(path: String): CanvasSnapshot = Json.decodeFromString(call { it.insertImage(payload(path)).json })

    override fun selectFigures(indices: Set<Int>): CanvasSnapshot = Json.decodeFromString(call { it.selectFigures(payload(indices)).json })

    override fun selectAt(
        x: Double,
        y: Double,
    ): CanvasSnapshot = Json.decodeFromString(call { it.selectAt(payload(CanvasPoint(x, y))).json })

    override fun moveFigure(
        index: Int,
        deltaX: Double,
        deltaY: Double,
    ): CanvasSnapshot = Json.decodeFromString(call { it.moveFigure(payload(CanvasMoveInput(index, deltaX, deltaY))).json })

    override fun resizeFigure(
        index: Int,
        width: Double,
        height: Double,
    ): CanvasSnapshot = Json.decodeFromString(call { it.resizeFigure(payload(CanvasResizeInput(index, width, height))).json })

    override fun deleteSelectedFigures(): CanvasSnapshot = Json.decodeFromString(call { it.deleteSelectedFigures(empty).json })

    override fun applyEdit(edit: CanvasEdit): CanvasSnapshot = Json.decodeFromString(call { it.applyEdit(payload(edit)).json })

    override fun saveDocument(requestedName: String): CanvasDocumentReference =
        Json.decodeFromString(call { it.saveDocument(payload(requestedName)).json })

    override fun openDocument(
        id: String?,
        path: String?,
    ): CanvasSnapshot = Json.decodeFromString(call { it.openDocument(payload(CanvasOpenInput(id, path))).json })

    override fun captureImage(format: String): CanvasImageSnapshot =
        call {
            val image = it.captureImage(payload(format))
            CanvasImageSnapshot(image.format, image.mimeType, image.bytes.toByteArray(), image.width, image.height)
        }

    private inline fun <reified T> payload(value: T): DesktopCanvasValue =
        DesktopCanvasValue.newBuilder().setJson(Json.encodeToString(value)).build()

    private fun <T> call(block: (DesktopCanvasServiceGrpc.DesktopCanvasServiceBlockingStub) -> T): T =
        try {
            block(stub.withDeadlineAfter(30, TimeUnit.SECONDS))
        } catch (failure: Exception) {
            throw failure.fromDesktopRpcFailure()
        }
}
