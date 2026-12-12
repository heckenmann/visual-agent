# UC-0000028: Create Canvas Drawing

## Goal

Let the user create and edit structured canvas drawings with selectable figures, freehand paths, text, shapes, and images.

## Primary Actor

Desktop user.

## Preconditions

- Canvas panel is visible.
- Toolkit-neutral canvas service and Compose canvas surface are initialized.

## Main Flow

1. The user selects Select, Pen, or Pan in the canvas toolbar. In a narrow panel, the mode button shows the active mode and opens the mode choices. A dedicated eraser mode is tracked in #666; until then, the user selects figures and uses **Delete selected figures**.
2. The user draws, selects, moves, resizes, or deletes figures. The **Insert into canvas** menu provides rectangle, circle, text, image import, and SVG import.
3. The text action prompts for the label before inserting it. New text and shapes use free space within the visible canvas when available.
4. The canvas model stores structured figures rather than raster-only pixels.
5. Rectangles preserve their fill and optional stroke as separate visual properties, and circles preserve their requested fill color.
6. Lines render as thin segments between their stored endpoints, leaving the surrounding bounding box transparent.
7. UI controls reflect current selection and zoom state.
8. Selected figures are shown with a thin, hollow, theme-aware border and resize handles; selection leaves the figure appearance, stacking, and surrounding content unchanged.
9. The clear command in **Canvas actions** shows an internal confirmation modal before removing all figures.
10. The toolbar delete action and the `Delete`/`Backspace` keys remove all selected figures immediately without showing a confirmation modal.
11. Showing the Canvas panel leaves focus with the active control; clicking the canvas gives it keyboard focus for canvas shortcuts.
12. The user chooses an SVG from the file picker or the Files panel; the shared server importer converts supported elements to editable Canvas figures and reports any reduced-fidelity features.
13. The user chooses **Mind map actions** to create a root topic, then adds child or sibling nodes, edits titles or notes, collapses branches, reorders by dropping a node onto another node, relayouts, or removes a selected subtree.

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
- Multiple figures can be selected at the same time; each selected figure is highlighted by a theme-aware border and hollow resize handles.
- Selection is editor-only and does not add a fill, change figure appearance or z-order, or obscure overlapping figures.
- Selected figure backgrounds stay transparent or use their natural color in light and dark themes.
- Selection decoration is not persisted in canvas documents or included in PNG captures.
- Rectangle fill and stroke colors render independently, whether the rectangle is selected or not.
- A rectangle's explicit stroke remains separate from its fill after the canvas document is restored.
- A circle's requested fill color remains unchanged in its snapshot, after document restoration, and in the editor and PNG capture.
- Diagonal, horizontal, and vertical lines render as segments with transparent bounding-box space and usable selection, move, and resize behavior.
- The editor and PNG capture agree on each line's endpoint orientation, color, and stroke width.
- Both diagonal directions, reversed endpoints, and horizontal and vertical lines preserve their geometry after endpoint edits, default-canvas restart, and named-document save/open.
- Canvas and workspace operations run off the Compose UI thread in order; a blocked image read does not prevent canvas controls from responding, and recomposition does not reread unchanged image files.
- Pointer samples stay local during a gesture and one revisioned edit is persisted after release.
- Pen taps and gestures whose adjacent samples normalize to fewer than two distinct points are harmless no-ops; valid strokes retain their normalized points and protocol limit.
- The delete toolbar button is enabled whenever at least one figure is selected and removes all selected figures immediately without confirmation.
- Selection deletion is revision-checked and server-backed, so user and agent mutations share document state and undo history.
- The clear toolbar button clears all figures only after internal modal confirmation.
- `Delete` and `Backspace` remove all selected figures when the Compose canvas surface has focus.
- Composing or opening the Canvas panel does not take focus from the Conversation input or a file name field.
- Clicking the Canvas surface transfers focus to DrawBox, enabling its keyboard controls without stealing focus during composition.
- Canvas deletion keys are handled after focused child inputs have had a chance to process them.
- The toolbar groups modes, insertion, view, selection, and document actions. Its buttons are icon-only and provide tooltips.
- A narrow panel provides the same commands through menus in one toolbar row.
- Importing an SVG uses the same server conversion path as the model tool, fits its viewBox to the canvas, and appends all converted figures in one saved mutation.
- Supported translate, scale, rotate, and matrix transforms are applied across nested groups; unsupported SVG resources are rejected or reported.
- Mind-map nodes keep stable IDs and parent/order relationships across edits, restart, and named-document save/open; all visible nodes are editable figures and appear in PNG capture.
