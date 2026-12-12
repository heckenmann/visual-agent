# UC-0000161: Create Canvas Drawing From SVG Via Tool

## Goal

Allow an enabled agent to add a complete SVG drawing to the shared Canvas in one high-level tool call.

## Primary Actor

Enabled agent with the Canvas tool.

## Preconditions

- The agent is authorized to use the Canvas tool.
- Inline SVG or a managed workspace SVG file is available.

## Main Flow

1. The agent generates or selects a complete SVG drawing.
2. The agent calls `canvas` with `action=importSvg` and exactly one of inline `svg`, managed workspace `id`, or managed workspace `path`.
3. The server validates and converts supported SVG elements using the same importer as the desktop UI.
4. The server appends the figures in one persisted mutation and returns the new snapshot and fidelity warnings.
5. The agent inspects the result and may use low-level Canvas actions for targeted edits.

## Result

The agent creates a multi-element drawing with one import action while each supported primitive remains a normal editable Canvas figure.

## Tool Calls

- `canvas` with `action=importSvg` and exactly one of `svg`, `id`, or `path`.
- Optional `canvas` with `action=get` to inspect the resulting composition before further edits.

## Code Entry Points

- `de.heckenmann.visualagent.agent.tools.canvas.CanvasTool`
- `de.heckenmann.visualagent.agent.tools.CanvasToolPortAdapter`
- `de.heckenmann.visualagent.canvas.svg.SvgImportService`
- `de.heckenmann.visualagent.canvas.InMemoryCanvasService`

## Acceptance Criteria

- One `importSvg` call can create a complete composition without a sequence of primitive calls.
- Inline SVG, managed file ID, and managed relative path share the same secure conversion path as user imports.
- The response includes the resulting Canvas snapshot and deterministic reduced-fidelity warnings.
- The import is one persisted mutation and selects all newly imported figures.
- The main agent does not receive Canvas tools unless its profile explicitly grants them.
- Unsupported SVG resource access is rejected and bounded geometry cannot exceed configured import limits.
