# UC-0000031: Save And Open Canvas Workspace File

## Goal

Save canvas documents as managed workspace files and reopen them through the same workspace file management capabilities as other files.

## Primary Actor

Desktop user.

## Preconditions

- Canvas panel and files panel are available.
- Workspace file service is available.

## Main Flow

1. The user selects **Save canvas document** from **Canvas actions**.
2. The user enters or accepts a canvas document filename in the dialog and saves the document to the workspace.
3. The canvas document is written under the managed workspace canvas directory.
4. Metadata is stored with the canvas MIME type and SHA-256.
5. The user can reach the Files panel through **Browse workspace files** in **Canvas actions** and find the saved document under `canvas/`.
6. The user selects **Open canvas document** in the Files panel. The client opens the document in the background. On success it reveals the Canvas panel and displays the returned revision, even if the panel was closed.
7. The same save/open behavior can be invoked through enabled canvas tool calls.

## Result

Canvas objects can be stored, searched, renamed, deleted, hashed, and reopened like other workspace files.

## Tool Calls

- `canvas` actions: `saveDocument`, `openDocument`.

## Code Entry Points

- `de.heckenmann.visualagent.ui.canvas.CanvasPanel`
- `de.heckenmann.visualagent.ui.files.FilesPanel`
- `de.heckenmann.visualagent.ui.components.ActionIconButton`
- `de.heckenmann.visualagent.canvas.InMemoryCanvasService`
- `de.heckenmann.visualagent.canvas.CanvasDocumentCodec`
- `de.heckenmann.visualagent.agent.tools.canvas.CanvasTool`
- `de.heckenmann.visualagent.workspace.WorkspaceFileService.createManagedFile`

## Acceptance Criteria

- Saved canvas files use `application/vnd.visual-agent.canvas+xml`.
- Reopened documents remain editable.
- Workspace management actions apply to saved canvas files.
- Canvas files are stored as toolkit-neutral `.canvas` JSON documents.
- The UI save action is disabled until a non-blank document filename is available.
- Opening a file replaces the visible drawing or reveals a closed or offscreen Canvas panel. An explicit open reveals the canvas regardless of the automatic panel reveal preference.
- Opening a file runs off the UI thread. A failed operation reports an actionable error in Files and preserves the active document.
- An edit based on the previous revision cannot change the reopened document.
