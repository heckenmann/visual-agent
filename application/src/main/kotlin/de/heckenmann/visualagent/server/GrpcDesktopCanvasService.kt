package de.heckenmann.visualagent.server

import com.google.protobuf.ByteString
import de.heckenmann.visualagent.protocol.CanvasCircleInput
import de.heckenmann.visualagent.protocol.CanvasLineInput
import de.heckenmann.visualagent.protocol.CanvasMoveInput
import de.heckenmann.visualagent.protocol.CanvasOpenInput
import de.heckenmann.visualagent.protocol.CanvasPoint
import de.heckenmann.visualagent.protocol.CanvasPort
import de.heckenmann.visualagent.protocol.CanvasRectangleInput
import de.heckenmann.visualagent.protocol.CanvasResizeInput
import de.heckenmann.visualagent.protocol.CanvasStrokeInput
import de.heckenmann.visualagent.protocol.CanvasTextInput
import de.heckenmann.visualagent.protocol.toDesktopRpcFailure
import de.heckenmann.visualagent.protocol.v1.DesktopCanvasImage
import de.heckenmann.visualagent.protocol.v1.DesktopCanvasServiceGrpc
import de.heckenmann.visualagent.protocol.v1.DesktopCanvasValue
import io.grpc.stub.StreamObserver
import kotlinx.serialization.json.Json
import org.springframework.stereotype.Component

/** Serves the existing canvas policy only to the same-process desktop client. */
@Component
class GrpcDesktopCanvasService(
    private val canvas: CanvasPort,
) : DesktopCanvasServiceGrpc.DesktopCanvasServiceImplBase(),
    DesktopOnlyGrpcService {
    override fun snapshot(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) { canvas.snapshot() }

    override fun clear(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) { canvas.clear() }

    override fun undo(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) { canvas.undo() }

    override fun redo(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) { canvas.redo() }

    override fun applyMindMapCommand(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) { canvas.applyMindMapCommand(Json.decodeFromString(request.json)) }

    override fun drawText(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) {
        val input = Json.decodeFromString<CanvasTextInput>(request.json)
        canvas.drawText(input.text, input.x, input.y, input.color)
    }

    override fun drawRect(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) {
        val input = Json.decodeFromString<CanvasRectangleInput>(request.json)
        canvas.drawRect(input.x, input.y, input.width, input.height, input.fillColor, input.strokeColor)
    }

    override fun drawLine(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) {
        val input = Json.decodeFromString<CanvasLineInput>(request.json)
        canvas.drawLine(input.x1, input.y1, input.x2, input.y2, input.color, input.width)
    }

    override fun drawStroke(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) {
        val input = Json.decodeFromString<CanvasStrokeInput>(request.json)
        canvas.drawStroke(input.points, input.color, input.width, input.expectedRevision)
    }

    override fun drawCircle(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) {
        val input = Json.decodeFromString<CanvasCircleInput>(request.json)
        canvas.drawCircle(input.centerX, input.centerY, input.radius, input.fillColor)
    }

    override fun importSvg(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) {
        canvas.importSvg(Json.decodeFromString(request.json))
    }

    override fun insertImage(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) { canvas.insertImage(Json.decodeFromString<String>(request.json)) }

    override fun selectFigures(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) { canvas.selectFigures(Json.decodeFromString<Set<Int>>(request.json)) }

    override fun selectAt(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) {
        val input = Json.decodeFromString<CanvasPoint>(request.json)
        canvas.selectAt(input.x, input.y)
    }

    override fun moveFigure(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) {
        val input = Json.decodeFromString<CanvasMoveInput>(request.json)
        canvas.moveFigure(input.index, input.deltaX, input.deltaY)
    }

    override fun resizeFigure(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) {
        val input = Json.decodeFromString<CanvasResizeInput>(request.json)
        canvas.resizeFigure(input.index, input.width, input.height)
    }

    override fun deleteSelectedFigures(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) { canvas.deleteSelectedFigures() }

    override fun applyEdit(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) { canvas.applyEdit(Json.decodeFromString(request.json)) }

    override fun saveDocument(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) { canvas.saveDocument(Json.decodeFromString<String>(request.json)) }

    override fun openDocument(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasValue>,
    ) = value(responseObserver) {
        val input = Json.decodeFromString<CanvasOpenInput>(request.json)
        canvas.openDocument(input.id, input.path)
    }

    override fun captureImage(
        request: DesktopCanvasValue,
        responseObserver: StreamObserver<DesktopCanvasImage>,
    ) = respond(responseObserver) {
        val result = canvas.captureImage(Json.decodeFromString(request.json))
        DesktopCanvasImage
            .newBuilder()
            .setFormat(result.format)
            .setMimeType(result.mimeType)
            .setBytes(ByteString.copyFrom(result.bytes))
            .setWidth(result.width)
            .setHeight(result.height)
            .build()
    }

    private inline fun <reified T> value(
        observer: StreamObserver<DesktopCanvasValue>,
        crossinline operation: () -> T,
    ) = respond(observer) { DesktopCanvasValue.newBuilder().setJson(Json.encodeToString(operation())).build() }

    private fun <T> respond(
        observer: StreamObserver<T>,
        operation: () -> T,
    ) {
        val result =
            try {
                operation()
            } catch (failure: Exception) {
                observer.onError(failure.toDesktopRpcFailure())
                return
            }
        observer.onNext(result)
        observer.onCompleted()
    }
}
