# UC-0000034: Arrange Workspace Panels

## Goal

Let users arrange application panels in a single, horizontally scrollable workspace row inside the main application window.

## Primary Actor

Desktop user.

## Preconditions

- The Compose workspace is initialized.
- Workspace panel descriptors are available to the Compose shell.

## Main Flow

1. The user opens a panel from the left navigation rail.
2. The panel appears as a card in the horizontal workspace row. By default, the row scrolls only far enough to reveal it; if it is wider than the viewport, the row reveals its leading edge.
3. The Compose shell lays out visible panels in the user-defined order, each panel using its own stored preferred width.
4. All visible panels are placed side by side in the user-defined order, each using its own stored preferred width.
5. The user drags a panel by its header to reorder the row.
6. The user drags the resizer on the right edge of any panel, including the rightmost one, to change the panel's width; its edge follows the pointer directly during the drag, then the final width is committed once. All panels to the right shift right, and the row becomes scrollable if needed. The resizer shows a visible three-bar grip.
   Preview widths activate overflow immediately, and the workspace follows the active resizer only when its edge would leave the viewport; cancelling restores the original width without persisting it.
7. The user long-presses or right-clicks a rail button and chooses "Set width…" to adjust a panel's preferred width with a slider.
8. The user drags the inset grip on a rail button vertically to reorder panels. The grip has a wider pointer target than the visible bars and remains accessible beside the panel icon when labels are hidden. The dragged button shows a smooth preview, the other buttons animate out of the way, and the workspace row animates to the same order on release.
9. The user drags any workspace panel header horizontally to reorder the row; the rail buttons animate to the same order on release.
10. The user can hide a panel from either the left rail or the panel header close icon button.
11. Panel width changes interpolate smoothly to the new preferred width instead of jumping to the target size.
12. Opening or hiding a panel animates its horizontal expansion or collapse and fades the panel content in or out.
13. When the combined panel widths exceed the viewport, the user can scroll horizontally with a horizontal wheel or trackpad, or use the horizontal scrollbar. With edge scrolling enabled, hovering near either edge also scrolls continuously. The arrows are visual cues, not buttons.
14. Scrollable panel bodies use a shared vertical scrollbar in the common panel chrome; the canvas remains free of a generic vertical scrollbar because it has direct surface interactions.
15. Panel cards use consistent spacing, rounded chrome, subtle borders, and compact headers whose identity and action icons use the active theme's secondary accent.
16. Both the rail and the workspace row call the same reorder callback so the user-defined order stays synchronized.
17. The Compose shell exposes panel order, visibility, and preferred width through the workspace layout service.

## Scroll Near Workspace Edges

1. Move the mouse into the left or right edge zone of the workspace. The zone is 56 dp wide, reduced in narrow viewports to keep the two sides separate. Moving up to 8 dp beyond the entry threshold keeps motion from flickering.
2. Movement accelerates toward the edge, from 48 to at most 420 dp per second. It stops at a content boundary, when the pointer leaves, when a gesture owns the interaction, when the window loses focus, or during shutdown.
3. Opening, fitting, or reordering panels takes priority, including reorders from the rail or workspace layout tool. Hover does not resume at the same edge until the pointer leaves that edge and returns.
4. **Settings → Appearance → Scroll near workspace edges** is on by default and can be turned off and saved independently of automatic panel reveal. The choice survives restart. Manual scroll alternatives remain available.

## Fit a Panel to the Workspace

1. Choose **Fit** immediately to the left of **Close** in any panel header.
2. The workspace grows or shrinks that panel to the current usable width, accounting for the row spacing and resizer and respecting the normal width limits. It scrolls the panel to the leading workspace inset where possible.
3. Other panels keep their order, visibility, and preferred widths. The selected width is stored just like a manual resize. Fit is a one-shot action; after changing the window size, choose Fit again to recalculate.
4. If the user scrolls the fitted panel out of view, it does not pull the workspace back. With automatic reveal enabled, opening another panel takes priority over unfinished Fit positioning.

## Result

Under **Settings → Appearance**, the user can turn off **Automatically reveal opened panels** and save. This applies immediately, is remembered after restart, and does not change manual scrolling or scroll assistance while resizing. Re-enabling it applies to future panel openings.

The user can keep multiple panels visible and ordered for the current task without overlap, with each panel keeping its own width across reordering.

## Tool Calls

- Fit has no tool call.

- `workspace:layout get` returns the current horizontal row state (panel IDs, `order`, `visible`, `preferredWidth`).
- `workspace:layout set` updates panel `order`, `visible`, and `preferredWidth` from a model request.

## Code Entry Points

- `de.heckenmann.visualagent.ui.application.VisualAgentComposeApp`
- `de.heckenmann.visualagent.ui.workspace.ComposeSplitWorkspace`
- `de.heckenmann.visualagent.ui.workspace.ComposeWorkspaceComponents`
- `de.heckenmann.visualagent.ui.workspace.ComposeWorkspaceModels`
- `de.heckenmann.visualagent.ui.workspace.ComposeWorkspaceNavigation`
- `de.heckenmann.visualagent.ui.components.ActionIconButton`
- `de.heckenmann.visualagent.workspace.layout.WorkspaceLayoutService`
- `sh.calvin.reorderable.ReorderableRow`

## Acceptance Criteria

- Workspace panels stay inside the visible horizontal row.
- Each registered panel can be opened through navigation.
- Selected navigation buttons and user conversation cards use the same
  theme-derived user-message panel color, with theme-derived foreground and accent colors.
- Each visible panel can be hidden from its own panel header or the rail.
- Dragging a panel header reorders the user-defined panel order with an animated settle. The header and rail grip show the move cursor, and width resize targets show the horizontal resize cursor.
- Dragging a rail button vertically reorders the user-defined panel order with an animated preview and settle.
- Reordering already visible panels from the rail or layout tool preserves the horizontal viewport offset instead of following the former first panel.
- Cancelling a rail drag preserves panel order and visibility. A completed drag preserves visibility and the new order is restored after restart.
- Reordering from either location updates the other view with an animated transition.
- Opening and hiding panels uses a smooth horizontal expand/collapse and fade transition. Neighboring panels follow the animated width without overlapping. Reorder placement animations are used when no visibility transition is running.
- During an active resizer drag, the panel follows the pointer directly without an interpolation delay or persisted intermediate widths; external and rail-driven width changes may animate to their persisted preferred width.
- Panel heights follow main-window geometry directly, without a separate size animation that trails continuous native-window resizing.
- Active preview widths participate in overflow calculation immediately. If the active resizer would leave the viewport, the horizontal row follows it directly without an animation; the user's scroll position is unchanged while the handle remains visible.
- Panel widths are attached to the panel identity, not to its position; reordering does not change panel widths.
- Dragging a resizer on any panel's right edge, including the rightmost panel, changes only that panel's width and shifts all panels to the right instead of shrinking a neighbour; the resizer shows a visible three-bar grip.
- Panel width changes can be made through a slider reachable from the rail button context menu.
- Fit is adjacent to Close and resizes only its panel to the usable viewport. It aligns the panel at the leading inset and remains available when automatic reveal is off.
- Horizontal wheel, trackpad, and scrollbar remain usable for an overflowing row. Edge hover is optional, does not capture clicks, and yields to explicit panel positioning and gestures.
- Visible panels do not overlap.
- Large panel contents remain scrollable without expensive desktop chrome effects being recalculated.
- Scrollable panel bodies register their adapters with the shared workspace-panel scrollbar host instead of rendering separate scrollbars.
- The canvas panel does not receive a generic vertical scrollbar.
- Panel cards remain visually separable through spacing, borders, and header contrast; top, bottom, and left workspace-edge spacing use the shared panel-gap token, while the gap between adjacent panels remains unchanged.
- All panel-header identity and action icons use the active theme's secondary accent without hard-coded colors.
- The `workspace:layout` tool exposes and accepts order, visibility, and preferred width.
