package de.heckenmann.visualagent.agent.tools.canvas

import de.heckenmann.visualagent.agent.tools.AgentTool
import de.heckenmann.visualagent.agent.tools.VisualAgentTool
import de.heckenmann.visualagent.agent.tools.api.CanvasToolPort
import de.heckenmann.visualagent.agent.tools.api.ToolDefinition
import de.heckenmann.visualagent.agent.tools.api.ToolId
import de.heckenmann.visualagent.agent.tools.api.ToolResult
import de.heckenmann.visualagent.agent.tools.failure
import de.heckenmann.visualagent.agent.tools.parseObject
import de.heckenmann.visualagent.agent.tools.string
import de.heckenmann.visualagent.agent.tools.success
import de.heckenmann.visualagent.agent.tools.toFunctionName
import de.heckenmann.visualagent.model.CanvasMindMapAction
import de.heckenmann.visualagent.model.CanvasMindMapCommand
import de.heckenmann.visualagent.model.CanvasMindMapNodeInput
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * Tool that lets sub-agents inspect and edit the structured canvas.
 *
 * Use cases: UC-0000032, UC-0000033, UC-0000161.
 */
@AgentTool
class CanvasTool(
    private val canvas: CanvasToolPort,
) : VisualAgentTool {
    override val definition =
        ToolDefinition(
            id = ToolId(CanvasToolConstants.TOOL_ID),
            name = ToolId(CanvasToolConstants.TOOL_ID).toFunctionName(),
            description =
                "Inspect or edit the canvas. Use one importSvg call for a complete complex drawing, then use get before layout-sensitive edits. captureImage creates a conversation image attachment.",
            help =
                "Inspect or edit the canvas (a 2D drawing board). Actions:\n" +
                    "- get: {\"action\":\"get\"}. Returns all figures on the canvas.\n" +
                    "- clear: {\"action\":\"clear\"}. Removes all figures.\n" +
                    "- drawText: {\"action\":\"drawText\",\"text\":\"hello\",\"x\":100,\"y\":200,\"color\":\"#24292f\"}.\n" +
                    "- drawRect: {\"action\":\"drawRect\",\"x\":100,\"y\":200,\"width\":300,\"height\":150," +
                    "\"fillColor\":\"#ffffff\",\"strokeColor\":\"#1f6feb\"}.\n" +
                    "- drawLine: {\"action\":\"drawLine\",\"x1\":100,\"y1\":200,\"x2\":300,\"y2\":400," +
                    "\"color\":\"#1f6feb\",\"width\":2}.\n" +
                    "- drawStroke: {\"action\":\"drawStroke\"," +
                    "\"points\":[{\"x\":100,\"y\":200},{\"x\":150,\"y\":250}],\"color\":\"#1f6feb\",\"width\":2}.\n" +
                    "- drawCircle: {\"action\":\"drawCircle\",\"centerX\":200,\"centerY\":200," +
                    "\"radius\":50,\"fillColor\":\"#ffffff\"}.\n" +
                    "- importSvg: {\"action\":\"importSvg\",\"svg\":\"<svg viewBox=...>...</svg>\"} or " +
                    "use a managed workspace \"id\" or \"path\". Prefer one SVG import for a complete complex drawing; " +
                    "then use low-level actions for individual edits. Import warnings describe reduced fidelity.\n" +
                    "- insertImage: {\"action\":\"insertImage\",\"id\":\"managed-file-id\"} or " +
                    "{\"action\":\"insertImage\",\"path\":\"relative/path/image.png\"}.\n" +
                    "- select: {\"action\":\"select\",\"indices\":[0,1]} or {\"action\":\"select\",\"index\":0}.\n" +
                    "- selectAt: {\"action\":\"selectAt\",\"x\":100,\"y\":200}. Select figure at coordinates.\n" +
                    "- moveFigure: {\"action\":\"moveFigure\",\"index\":0,\"deltaX\":50,\"deltaY\":30}.\n" +
                    "- resizeFigure: {\"action\":\"resizeFigure\",\"index\":0,\"width\":200,\"height\":100}.\n" +
                    "- deleteSelectedFigures: {\"action\":\"deleteSelectedFigures\"}.\n" +
                    "- saveDocument: {\"action\":\"saveDocument\",\"name\":\"my.canvas\"}. Saves to workspace/canvas/.\n" +
                    "- openDocument: {\"action\":\"openDocument\",\"id\":\"...\"} or " +
                    "{\"action\":\"openDocument\",\"path\":\"...\"}.\n" +
                    "- captureImage: {\"action\":\"captureImage\",\"format\":\"png\"}. " +
                    "Saves snapshot as a conversation image attachment; " +
                    "do not invent a Markdown path or claim success if the action fails.\n" +
                    "- createMindMap: {\"action\":\"createMindMap\",\"root\":{\"text\":\"Topic\",\"children\":[{\"text\":\"Branch\"}]}}. " +
                    "Provide hierarchy only; the server assigns stable node IDs and deterministic layout.\n" +
                    "- addMindMapChild/addMindMapSibling: provide mindMapId, nodeId and text.\n" +
                    "- updateMindMapNode: provide mindMapId, nodeId and optional text, notes, marker or #RRGGBB style.\n" +
                    "- removeMindMapNode: removes that node and its descendants.\n" +
                    "- reparentMindMapNode: provide nodeId and destination parentId.\n" +
                    "- toggleMindMapCollapsed, relayoutMindMap and clearMindMaps operate on the selected map or all maps. " +
                    "Coordinates are canvas coordinates. Use get before making layout-sensitive changes.",
            input = canvasInput,
        )

    override fun execute(
        inputJson: String,
        context: Map<String, Any>,
    ): ToolResult {
        val input = parseObject(inputJson)
        return runCatching {
            when (input.string("action") ?: canvasInput.default("action")) {
                "get" -> snapshot()
                "clear" -> success(CanvasToolConstants.TOOL_ID, canvas.clear())
                "drawText" -> drawText(input)
                "drawRect" -> drawRect(input)
                "drawLine" -> drawLine(input)
                "drawStroke" -> drawStroke(input)
                "drawCircle" -> drawCircle(input)
                "importSvg" -> importSvg(input)
                "insertImage" -> insertImage(input)
                "select" -> select(input)
                "selectAt" -> selectAt(input)
                "moveFigure" -> moveFigure(input)
                "resizeFigure" -> resizeFigure(input)
                "deleteSelectedFigures" -> deleteSelectedFigures()
                "saveDocument" -> saveDocument(input)
                "openDocument" -> openDocument(input)
                "captureImage" -> CanvasCapture.captureImage(canvas, input, context)
                "createMindMap" -> mindMap(input, CanvasMindMapAction.CREATE)
                "addMindMapChild" -> mindMap(input, CanvasMindMapAction.ADD_CHILD)
                "addMindMapSibling" -> mindMap(input, CanvasMindMapAction.ADD_SIBLING)
                "updateMindMapNode" -> mindMap(input, CanvasMindMapAction.UPDATE_NODE)
                "removeMindMapNode" -> mindMap(input, CanvasMindMapAction.REMOVE_NODE)
                "reparentMindMapNode" -> mindMap(input, CanvasMindMapAction.REPARENT_NODE)
                "toggleMindMapCollapsed" -> mindMap(input, CanvasMindMapAction.TOGGLE_COLLAPSED)
                "relayoutMindMap" -> mindMap(input, CanvasMindMapAction.RELAYOUT)
                "clearMindMaps" -> mindMap(input, CanvasMindMapAction.CLEAR)
                else -> failure(CanvasToolConstants.TOOL_ID, "Unsupported canvas action")
            }
        }.getOrElse { error ->
            failure(CanvasToolConstants.TOOL_ID, error.message ?: error::class.simpleName.orEmpty())
        }
    }

    private fun snapshot(): ToolResult = success(CanvasToolConstants.TOOL_ID, canvas.snapshot())

    private fun drawText(input: JsonObject): ToolResult =
        success(
            CanvasToolConstants.TOOL_ID,
            canvas.drawText(
                text = input.requiredString("text"),
                x = input.requiredDouble("x"),
                y = input.requiredDouble("y"),
                color = input.string("color") ?: CanvasToolConstants.DEFAULT_TEXT_COLOR,
            ),
        )

    private fun drawRect(input: JsonObject): ToolResult =
        success(
            CanvasToolConstants.TOOL_ID,
            canvas.drawRect(
                x = input.requiredDouble("x"),
                y = input.requiredDouble("y"),
                width = input.requiredDouble("width"),
                height = input.requiredDouble("height"),
                fillColor = input.string("fillColor") ?: CanvasToolConstants.DEFAULT_FILL_COLOR,
                strokeColor = input.string("strokeColor"),
            ),
        )

    private fun drawLine(input: JsonObject): ToolResult =
        success(
            CanvasToolConstants.TOOL_ID,
            canvas.drawLine(
                x1 = input.requiredDouble("x1"),
                y1 = input.requiredDouble("y1"),
                x2 = input.requiredDouble("x2"),
                y2 = input.requiredDouble("y2"),
                color = input.string("color") ?: CanvasToolConstants.DEFAULT_STROKE_COLOR,
                width = input.double("width") ?: CanvasToolConstants.DEFAULT_STROKE_WIDTH,
            ),
        )

    private fun drawStroke(input: JsonObject): ToolResult =
        success(
            CanvasToolConstants.TOOL_ID,
            canvas.drawStroke(
                points = input.requiredPoints("points"),
                color = input.string("color") ?: CanvasToolConstants.DEFAULT_STROKE_COLOR,
                width = input.double("width") ?: CanvasToolConstants.DEFAULT_STROKE_WIDTH,
            ),
        )

    private fun drawCircle(input: JsonObject): ToolResult =
        success(
            CanvasToolConstants.TOOL_ID,
            canvas.drawCircle(
                centerX = input.requiredDouble("centerX"),
                centerY = input.requiredDouble("centerY"),
                radius = input.requiredDouble("radius"),
                fillColor = input.string("fillColor") ?: CanvasToolConstants.DEFAULT_FILL_COLOR,
            ),
        )

    private fun importSvg(input: JsonObject): ToolResult =
        success(
            CanvasToolConstants.TOOL_ID,
            canvas.importSvg(input.string("svg"), input.string("id"), input.string("path")),
        )

    private fun insertImage(input: JsonObject): ToolResult {
        require(input.string("id") != null || input.string("path") != null) { "Missing image id or path" }
        return success(CanvasToolConstants.TOOL_ID, canvas.insertImage(input.string("id"), input.string("path")))
    }

    private fun select(input: JsonObject): ToolResult {
        val indices =
            input["indices"]
                ?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.content.toIntOrNull() }
                ?.toSet()
                ?: input.int("index")?.let { setOf(it) }
                ?: emptySet()
        return success(CanvasToolConstants.TOOL_ID, canvas.select(indices))
    }

    private fun selectAt(input: JsonObject): ToolResult =
        success(
            CanvasToolConstants.TOOL_ID,
            canvas.selectAt(
                x = input.requiredDouble("x"),
                y = input.requiredDouble("y"),
            ),
        )

    private fun moveFigure(input: JsonObject): ToolResult =
        success(
            CanvasToolConstants.TOOL_ID,
            canvas.moveFigure(
                index = input.requiredInt("index"),
                deltaX = input.requiredDouble("deltaX"),
                deltaY = input.requiredDouble("deltaY"),
            ),
        )

    private fun resizeFigure(input: JsonObject): ToolResult =
        success(
            CanvasToolConstants.TOOL_ID,
            canvas.resizeFigure(
                index = input.requiredInt("index"),
                width = input.requiredDouble("width"),
                height = input.requiredDouble("height"),
            ),
        )

    private fun deleteSelectedFigures(): ToolResult =
        success(
            CanvasToolConstants.TOOL_ID,
            canvas.deleteSelectedFigures(),
        )

    private fun saveDocument(input: JsonObject): ToolResult =
        success(
            CanvasToolConstants.TOOL_ID,
            canvas.saveDocument(input.string("name") ?: CanvasToolConstants.DEFAULT_DOCUMENT_NAME),
        )

    private fun openDocument(input: JsonObject): ToolResult =
        success(
            CanvasToolConstants.TOOL_ID,
            canvas.openDocument(
                id = input.string("id"),
                path = input.string("path"),
            ),
        )

    private fun mindMap(
        input: JsonObject,
        action: CanvasMindMapAction,
    ): ToolResult {
        val root = input["root"]?.let { Json.decodeFromJsonElement<CanvasMindMapNodeInput>(it) }
        val command =
            CanvasMindMapCommand(
                action = action,
                root = root,
                mapId = input.string("mindMapId"),
                nodeId = input.string("nodeId"),
                parentId = input.string("parentId"),
                beforeNodeId = input.string("beforeNodeId"),
                text = input.string("text"),
                notes = input.string("notes"),
                marker = input.string("marker"),
                style = input.string("style"),
            )
        return success(CanvasToolConstants.TOOL_ID, canvas.applyMindMapCommand(Json.encodeToString(command)))
    }
}
