# UC-0000162: Create and Edit Canvas Mind Maps

## Goal

Let the user and enabled models create and edit semantic mind maps on the shared canvas.

## Primary Actor

Desktop user or enabled sub-agent.

## Preconditions

- The Canvas panel and server-owned canvas service are available.
- The canvas tool is enabled for a model caller when a model initiates the operation.

## Main Flow

1. The user chooses **Mind map actions** and creates a map by entering its root topic, or an enabled model submits a nested tree with one `createMindMap` operation.
2. The service assigns stable map and node IDs, stores parent/order relationships, computes a deterministic layout, projects editable DrawBox figures, and persists the semantic document in one mutation.
3. The user selects a node to add a child or sibling, rename it, edit its notes, collapse or expand its descendants, or delete its subtree.
4. The user can drag a node onto another node to re-parent it, drop onto a sibling to reorder it, or move it to pin an offset. The service rejects cycles and recomputes layout after structural changes.
5. The user saves or opens the normal editable canvas document, or exports the visible canvas to PNG. Models can inspect or update the hierarchy through the canvas tool.

## Result

Mind maps remain structured, editable, and shared across the desktop UI, model tools, persistence, gRPC clients, and PNG rendering.

## Tool Calls

- `canvas` with `action=createMindMap` and a nested `root` tree.
- `canvas` actions `addMindMapChild`, `addMindMapSibling`, `updateMindMapNode`, `removeMindMapNode`, `reparentMindMapNode`, `toggleMindMapCollapsed`, `relayoutMindMap`, and `clearMindMaps` with stable map and node IDs as required.
- `canvas` with `action=get` to inspect figures and stable node hierarchy.

## Code Entry Points

- `de.heckenmann.visualagent.ui.canvas.CanvasMindMapMenu`
- `de.heckenmann.visualagent.agent.tools.canvas.CanvasTool`
- `de.heckenmann.visualagent.canvas.InMemoryCanvasService`
- `de.heckenmann.visualagent.canvas.CanvasMindMapLayout`
- `de.heckenmann.visualagent.protocol.CanvasMindMap`

## Acceptance Criteria

- Creating one map persists the hierarchy and all projected figures in one canvas revision.
- Node identity, parent, sibling order, collapse state, notes, marker, and style survive default-canvas restart and named-document save/open.
- Mind-map edits participate in the same server-backed undo/redo history as other canvas and model changes.
- Layout is deterministic, bounded to 500 nodes and 32 levels, and does not overlap visible nodes.
- Add, rename, notes, collapse, relayout, delete-subtree, and re-parent actions return the updated hierarchy and figures.
- Root removal deletes the whole map; non-root removal deletes its descendants and normalizes sibling order.
- Invalid parent references, cycles, duplicate IDs, excessive depth, and excessive node count are rejected without changing the saved canvas.
- A drag dropped onto another node re-parents the selected node; unrelated canvas gestures keep their existing behavior.
- Manual node movement persists an explicit layout offset, while drops on siblings update their order.
- Creating or structurally editing a map automatically fits the full visible map into the Canvas viewport.
- The Canvas panel exposes create, add-child, add-sibling, rename, notes, collapse/expand, relayout, and delete actions for selected mind-map nodes.
- Mind-map figures remain editable with DrawBox, are included in PNG capture, and do not persist selection decoration.
- Model and desktop clients use the same typed operation and authoritative server-side hierarchy.
