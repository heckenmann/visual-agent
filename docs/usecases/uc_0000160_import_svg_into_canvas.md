# UC-0000160: Import SVG Into Canvas

## Goal

Let a desktop user turn a managed or locally selected SVG document into editable Canvas figures.

## Primary Actor

Desktop user.

## Preconditions

- The Canvas panel and server-backed Canvas port are available.
- The selected SVG is within the importer size and complexity limits.

## Main Flow

1. The user chooses **Import SVG** from the Canvas toolbar or selects **Import SVG into canvas** for an SVG in the Files panel.
2. The UI reads the selected file on an I/O dispatcher and sends the source through the Canvas port.
3. The server validates and converts supported SVG elements using the shared importer.
4. The server appends all converted figures in one persisted mutation and selects them.
5. The Canvas panel shows the updated figures and any reduced-fidelity warnings.

## Result

Supported SVG geometry becomes editable Canvas objects fitted to the visible import bounds. The user can continue to move, resize, select, and delete the imported figures.

## Tool Calls

- None. The user imports through the Canvas and Files UI.

## Code Entry Points

- `de.heckenmann.visualagent.ui.canvas.CanvasPanelSession`
- `de.heckenmann.visualagent.ui.canvas.ComposeCanvasPanel`
- `de.heckenmann.visualagent.ui.files.ComposeFilesPanel`
- `de.heckenmann.visualagent.canvas.svg.SvgImportService`
- `de.heckenmann.visualagent.canvas.InMemoryCanvasService`

## Acceptance Criteria

- Both the local file picker and Files panel use the same server importer as the model tool.
- The importer supports common shapes, text, path commands, nested groups, viewBox fitting, and translate, scale, rotate, and matrix transforms.
- Unsupported SVG features produce a clear fidelity warning or a deterministic rejection.
- A single import persists all figures together and selects the imported set, including when the canvas already contains figures.
- Imported figures survive default-document restoration and server PNG capture.
- XML entities, scripts, event handlers, external references, oversized input, and excessive geometry are rejected without external resource access.
