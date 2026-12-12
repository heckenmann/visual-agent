# UC-0000029: Maintain Canvas Viewport And Figure Sizing

## Goal

Keep the editable canvas coordinate surface stable while the user resizes the canvas panel or individual figures.

## Primary Actor

Desktop user.

## Preconditions

- Canvas panel is visible.

## Main Flow

1. The user opens the canvas panel.
2. The user pans or zooms the DrawBox surface, drags a figure, or drags a selected figure resize handle. Toolbar zoom keeps the center of the visible area anchored.
3. DrawBox keeps the preview in world coordinates during interaction.
4. On release the client submits a single edit against the observed document revision. The canvas service persists the updated figures. A cancelled gesture restores the previous geometry.
5. The active panel session keeps its camera, grid preference, and drawing mode while the user works in other panels. Opening a named document resets the camera. The panel can then fit the drawing automatically when the mind maps change. It can also fit the drawing when first shown or reopened with a mind map. Persisted per-document view state is tracked in #666.

## Result

Workspace panel resizing does not move drawings into inaccessible space or blur the structured canvas.

## Tool Calls

- None.

## Code Entry Points

- `de.heckenmann.visualagent.ui.canvas.CanvasPanel`
- `de.heckenmann.visualagent.ui.workspace.ComposeSplitWorkspace`
- `de.heckenmann.visualagent.canvas.InMemoryCanvasService`
- `de.heckenmann.visualagent.canvas.CanvasOperations`
- `io.ak1.drawbox.DrawBox`

## Acceptance Criteria

- Workspace layout changes do not cause canvas jitter.
- The editable canvas surface supports pan and zoom through DrawBox and the canvas viewport controls.
- **Canvas view** fits the drawing into the visible panel, resets the camera, and shows or hides the grid for the current view. At compact widths it also contains zoom in and out.
- The view keeps its grid preference and active mode while the user works in other workspace panels.
- Figures can be moved by dragging them. A completed multi-figure move is saved as one edit.
- A gesture based on an outdated document revision cannot change figures in a newer revision.
- Selected figures can be resized from the Compose canvas surface.
- Zoom and grid controls remain available at compact widths.
- Named documents preserve figure geometry; the current panel's camera and grid preferences are not serialized as live view state.
- Opening a named document resets the camera. Reopening the panel in the same workspace session retains the camera unless the panel automatically fits the drawing. This fit can also change the camera after a document load that changes the mind maps.
