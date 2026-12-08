# UC-0000044: Use Unavailable External Tools

## Goal

Show why browser and web search are unavailable until their backends are implemented.

## Primary Actor

Main Agent inspecting tool availability.

## Preconditions

- Browser or search is registered as a placeholder.
- No concrete backend is integrated.

## Main Flow

1. The catalog retains browser and search and marks their runtime readiness.
2. The Main Agent can use Tool Help's metadata-only `describe` action if Tool Help is enabled.
   The placeholders have no callable schema and are not eligible for delegation.
3. If code invokes a placeholder directly, it still returns a structured unavailable response.

## Result

The model can choose another strategy without trying a function that has no backend.

## Tool Calls

- `tool_help` with `{"action":"describe","name":"browser"}` or `name="search"` reports the reason.
- Neither `browser` nor `search` is exposed as a callable function until a backend is ready.

## Code Entry Points

- `de.heckenmann.visualagent.agent.tools.BrowserTool`
- `de.heckenmann.visualagent.agent.tools.SearchTool`

## Acceptance Criteria

- Placeholder tools do not perform hidden network/browser work.
- Runtime readiness is separate from permissions; an enabled placeholder is still not callable.
- Failure text is explicit enough for the model to choose another strategy.
