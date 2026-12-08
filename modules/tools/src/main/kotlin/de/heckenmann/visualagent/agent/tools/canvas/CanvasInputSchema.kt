package de.heckenmann.visualagent.agent.tools.canvas

/** Provider-facing argument shapes; action validation remains in the tool handler. */
internal val CANVAS_INPUT_SCHEMA =
    """
    {
      "type":"object",
      "properties":{
        "action":{"type":"string","enum":["get","clear","drawText","drawRect","drawLine","drawStroke","drawCircle","insertImage","select","selectAt","moveFigure","resizeFigure","deleteSelectedFigures","saveDocument","openDocument","captureImage"],"default":"get"},
        "x":{"type":"number","description":"Required with y for drawText, drawRect and selectAt."},
        "y":{"type":"number","description":"Canvas Y coordinate."},
        "text":{"type":"string","description":"Required for drawText."},
        "width":{"type":"number","description":"Required with height for drawRect and resizeFigure; optional stroke width for drawLine or drawStroke."},
        "height":{"type":"number","description":"Height for drawRect or resizeFigure."},
        "x1":{"type":"number","description":"Start X; drawLine requires x1, y1, x2 and y2."},
        "y1":{"type":"number"},
        "x2":{"type":"number"},
        "y2":{"type":"number"},
        "centerX":{"type":"number","description":"drawCircle requires centerX, centerY and radius."},
        "centerY":{"type":"number"},
        "radius":{"type":"number"},
        "points":{"type":"array","description":"Required for drawStroke.","items":{"type":"object","properties":{"x":{"type":"number"},"y":{"type":"number"}},"required":["x","y"]}},
        "color":{"type":"string","description":"Optional color for text, line or stroke."},
        "fillColor":{"type":"string","description":"Optional fill for rectangle or circle."},
        "strokeColor":{"type":"string","description":"Optional rectangle outline."},
        "id":{"type":"string","description":"Managed file ID for insertImage or openDocument; alternatively use path."},
        "path":{"type":"string","description":"Managed relative path for insertImage or openDocument."},
        "index":{"type":"integer","description":"Figure index for select, moveFigure or resizeFigure."},
        "indices":{"type":"array","items":{"type":"integer"},"description":"Select several indices instead of index."},
        "deltaX":{"type":"number","description":"Horizontal movement; moveFigure requires deltaX and deltaY."},
        "deltaY":{"type":"number"},
        "name":{"type":"string","description":"Optional file name for saveDocument."},
        "format":{"type":"string","default":"png","description":"Snapshot format for captureImage."}
      },
      "additionalProperties":true
    }
    """.trimIndent()
