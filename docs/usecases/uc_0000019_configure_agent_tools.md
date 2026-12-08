# UC-0000019: Configure Agent Tools

## Goal

Let the user enable or disable individual tools per agent so capabilities are explicit and controllable.

## Primary Actor

Desktop user.

## Preconditions

- Tool definitions are registered.
- Agent tool configuration persistence is available.

## Main Flow

1. The user opens a sub-agent's details dialog.
2. The UI shows model/runtime controls and lists registered tools with toggles.
3. The user enables or disables tools for that agent. The user can explicitly enable globally disabled capabilities such as process inventories or
   server-log diagnostics in global tool settings first. Server terminal access uses the dedicated
   consent flow in [UC-0000021](uc_0000021_execute_terminal_tool.md).
4. The agent configuration is persisted.
5. Future request contexts expose only enabled tools to that agent, after global policy filtering.

### Main Agent settings

1. Open **Settings → Agent → Main Agent tools**. The app builds the list from
   the current tool registry, not from its default selection.
2. Select or deselect a tool. The app saves the choice independently from
   sub-agent configuration. Changes apply to the next Main Agent request.
3. The list distinguishes selection from availability. Switching to a model
   without tool support does not clear saved choices. Placeholder tools are
   not callable. Terminal consent, runtime requirements and tool policy still
   apply. A selected managed certificate tool requires a separate explicit
   approval on this page before it can modify the app-managed stores. This
   does not expose it to sub-agents or alter OS-wide trust.

## Result

Agents receive only the tools allowed by persisted configuration. `system:processes` and
`system:client-processes` are globally disabled by default because their unredacted command lines can
contain credentials. `diagnostics:logs` is main-agent-only and disabled by default; if enabled, it
exposes only bounded in-memory logs after common credential redaction. Enabling any of these tools
delegates its result to the selected model when that model calls the tool.

## Tool Calls

- Tool configuration controls Internal Tool IDs. An Internal Tool ID is the stable colon-delimited identity used by configuration, UI, persistence, and audit data.
- Each enabled Internal Tool ID deterministically derives one lowercase snake-case Provider Function Name. The Provider Function Name is the only name exposed in native provider schemas and the only name a model may call.
- `agent_update` accepts provider function names in its `tools` input and translates them to registered Internal Tool IDs before persisting the configuration. The UI continues to persist Internal Tool IDs directly.

## Code Entry Points

- `de.heckenmann.visualagent.agent.AgentToolConfigService`
- `de.heckenmann.visualagent.agent.AgentConfig`
- `de.heckenmann.visualagent.agent.tools.ToolRegistry`
- `de.heckenmann.visualagent.ui.application.SubAgentsPanel`
- `de.heckenmann.visualagent.ui.modal.ComposeContentModal`

## Acceptance Criteria

- The main agent receives its explicit orchestration and server-owned tools, including the request-safe `context` tool and scoped workspace file access. Sandboxed terminal access requires dedicated server consent.
- Sub-agent tool sets can include task-specific tools like canvas or workspace files.
- The main agent can inspect any agent's tool set via `agent:list` or `agent:show` before assigning a todo.
- Disabled tools are not exposed in provider callbacks, tool schemas, or system prompt instructions.
- Model-facing prompts and function schemas never expose Internal Tool IDs; provider function names are derived rather than persisted separately.
- Per-agent tool overrides are resolved before template defaults and are still filtered by globally disabled tools.
- Tool toggles remain separate from provider/model dropdowns so capability changes are explicit.
- Model capabilities (CHAT, VISION, AUDIO_INPUT, AUDIO_OUTPUT, IMAGE_GENERATION, EMBEDDING, TOOLS) are assigned separately from tool access; granting a model capability does not enable any Internal Tool ID. See [UC-0000150](uc_0000150_assign_capability_models.md) and [UC-0000151](uc_0000151_manage_sub_agent_capabilities.md).
- Self-model changes use `model:selection` (`model_selection`). The main agent has access by default;
  sub-agents require an explicit agent or template grant. Built-in role defaults never grant it.
  See [UC-0000147](uc_0000147_switch_agent_model.md).
- Full server/client process inventories remain globally disabled until explicitly enabled; the two
  tools always identify their host scope separately.
- Server log diagnostics remain main-agent-only and globally disabled until explicitly enabled; they
  cannot read arbitrary log files and return only bounded, redacted in-memory events.
- JavaScript execution is force-disabled for every agent until the packaged runtime can enforce a
  verified `UNTRUSTED` sandbox. Existing per-agent grants and global tool settings cannot override
  this release gate.

## Task-contract integration

Optional persisted task contracts, capability routing, scoped execution and evidence-backed acceptance are specified in [UC-0000149](uc_0000149_execute_task_contracts.md). Legacy description-only tasks retain their existing behavior. Contracted tasks carry the immutable revision through worker/reviewer requests and durable attempt records; editing scope invalidates stale completion. Existing Todo/Conversation details distinguish attempts, unchecked evidence and accepted output. No implicit agent creation or dependency scheduling is added.
