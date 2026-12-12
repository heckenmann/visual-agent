# UC-0000028: Create Canvas Drawing

## Goal

Let the user create and edit structured canvas drawings with selectable figures, freehand paths, text, shapes, and images.

## Primary Actor

Desktop user.

## Preconditions

- Canvas panel is visible.
- Toolkit-neutral canvas service and Compose canvas surface are initialized.

## Main Flow

1. The user selects Select, Pen, or Pan in the canvas toolbar. In a narrow panel, the mode button shows the active mode and opens the mode choices.
2. The user draws, selects, moves, resizes, or deletes figures. The **Insert into canvas** menu provides rectangle, circle, text, and image import.
3. The text action prompts for the label before inserting it. New text and shapes use free space within the visible canvas when available.
4. The canvas model stores structured figures rather than raster-only pixels.
5. UI controls reflect current selection and zoom state.
6. Selected figures are shown with a thin, unobtrusive border instead of a large bright background so the figure and surrounding content remain visible.
7. The clear command in **Canvas actions** shows an internal confirmation modal before removing all figures.
8. The toolbar delete action and the `Delete`/`Backspace` keys remove all selected figures immediately without showing a confirmation modal.

## Result

The canvas remains editable during resize and after object insertion.

## Tool Calls

- None.

## Code Entry Points

- `de.heckenmann.visualagent.ui.canvas.CanvasPanel`
- `de.heckenmann.visualagent.ui.canvas.CanvasSurface`
- `de.heckenmann.visualagent.ui.modal.composeModalHost`
- `de.heckenmann.visualagent.ui.components.ActionIconButton`
- `de.heckenmann.visualagent.canvas.CanvasOperations`
- `de.heckenmann.visualagent.canvas.InMemoryCanvasService`

## Acceptance Criteria

- Figures can be selected, moved, and resized from the Compose canvas surface.
- Multiple figures can be selected at the same time; each selected figure is highlighted by a thin colored border.
- Selected figure backgrounds stay transparent or use their natural color.
- The delete toolbar button is enabled whenever at least one figure is selected and removes all selected figures immediately without confirmation.
- The clear toolbar button clears all figures only after internal modal confirmation.
- `Delete` and `Backspace` remove all selected figures when the Compose canvas surface has focus.
- The toolbar groups modes, insertion, view, selection, and document actions. Its buttons are icon-only and provide tooltips.
- A narrow panel provides the same commands through menus in one toolbar row.
