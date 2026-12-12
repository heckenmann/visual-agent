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
5. Saved canvas documents preserve figure dimensions, zoom metadata, and grid metadata from the toolkit-neutral canvas model.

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
- The view keeps its zoom, grid preference, and active mode while the user works in other workspace panels. Opening another document resets the camera.
- Figures can be moved by dragging them. A completed multi-figure move is saved as one edit.
- A gesture based on an outdated document revision cannot change figures in a newer revision.
- Selected figures can be resized from the Compose canvas surface.
- Saved canvas documents preserve zoom and grid metadata from the canvas model.
