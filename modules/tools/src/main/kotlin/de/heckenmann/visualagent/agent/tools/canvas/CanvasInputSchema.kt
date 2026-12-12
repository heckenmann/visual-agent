package de.heckenmann.visualagent.agent.tools.canvas

import de.heckenmann.visualagent.agent.tools.api.AnnotatedToolInput
import de.heckenmann.visualagent.agent.tools.api.ToolInputContract
import de.heckenmann.visualagent.agent.tools.api.ToolInputField
import kotlinx.serialization.json.JsonObject

internal val canvasInput = AnnotatedToolInput(CanvasInput::class.java)

@ToolInputContract
private class CanvasInput(
    @ToolInputField(
        choices = [
            "get",
            "clear",
            "drawText",
            "drawRect",
            "drawLine",
            "drawStroke",
            "drawCircle",
            "importSvg",
            "insertImage",
            "select",
            "selectAt",
            "moveFigure",
            "resizeFigure",
            "deleteSelectedFigures",
            "saveDocument",
            "openDocument",
            "captureImage",
            "createMindMap",
            "addMindMapChild",
            "addMindMapSibling",
            "updateMindMapNode",
            "removeMindMapNode",
            "reparentMindMapNode",
            "toggleMindMapCollapsed",
            "relayoutMindMap",
            "clearMindMaps",
        ],
        defaultValue = "get",
    )
    val action: String?,
    @ToolInputField(description = "Required with y for drawText, drawRect and selectAt.")
    val x: Double?,
    @ToolInputField(description = "Canvas Y coordinate.")
    val y: Double?,
    @ToolInputField(description = "Required for drawText.")
    val text: String?,
    @ToolInputField(
        description = "Required with height for drawRect and resizeFigure; optional stroke width for drawLine or drawStroke.",
    )
    val width: Double?,
    @ToolInputField(description = "Height for drawRect or resizeFigure.")
    val height: Double?,
    @ToolInputField(description = "Start X; drawLine requires x1, y1, x2 and y2.")
    val x1: Double?,
    @ToolInputField
    val y1: Double?,
    @ToolInputField
    val x2: Double?,
    @ToolInputField
    val y2: Double?,
    @ToolInputField(description = "drawCircle requires centerX, centerY and radius.")
    val centerX: Double?,
    @ToolInputField
    val centerY: Double?,
    @ToolInputField
    val radius: Double?,
    @ToolInputField(description = "Required for drawStroke.")
    val points: List<CanvasInputPoint>?,
    @ToolInputField(description = "Optional color for text, line or stroke.")
    val color: String?,
    @ToolInputField(description = "Optional fill for rectangle or circle.")
    val fillColor: String?,
    @ToolInputField(description = "Optional rectangle outline.")
    val strokeColor: String?,
    @ToolInputField(description = "Managed file ID for insertImage or openDocument; alternatively use path.")
    val id: String?,
    @ToolInputField(description = "Managed relative path for insertImage or openDocument.")
    val path: String?,
    @ToolInputField(description = "Inline SVG markup for importSvg; use id or path for an existing workspace SVG.")
    val svg: String?,
    @ToolInputField(description = "Figure index for select, moveFigure or resizeFigure.")
    val index: Int?,
    @ToolInputField(description = "Select several indices instead of index.")
    val indices: List<Int>?,
    @ToolInputField(description = "Horizontal movement; moveFigure requires deltaX and deltaY.")
    val deltaX: Double?,
    @ToolInputField
    val deltaY: Double?,
    @ToolInputField(description = "Optional file name for saveDocument.")
    val name: String?,
    @ToolInputField(description = "Snapshot format for captureImage.", defaultValue = "png")
    val format: String?,
    @ToolInputField(description = "Nested root object for createMindMap: {text, notes?, marker?, style?, children?}.")
    val root: JsonObject?,
    @ToolInputField(description = "Mind-map ID returned in the canvas snapshot; optional only when one map exists.")
    val mindMapId: String?,
    @ToolInputField(description = "Stable node ID returned in the canvas snapshot.")
    val nodeId: String?,
    @ToolInputField(description = "Destination parent node ID required for reparentMindMapNode.")
    val parentId: String?,
    @ToolInputField(description = "Optional sibling node ID to insert before during reparenting.")
    val beforeNodeId: String?,
    @ToolInputField(description = "Optional node notes for createMindMap or updateMindMapNode.")
    val notes: String?,
    @ToolInputField(description = "Optional marker shown before a node title.")
    val marker: String?,
    @ToolInputField(description = "Optional #RRGGBB node fill override.")
    val style: String?,
)

@ToolInputContract
private class CanvasInputPoint(
    @ToolInputField(required = true)
    val x: Double,
    @ToolInputField(required = true)
    val y: Double,
)
