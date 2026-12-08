# UC-0000087: Main Agent Execution Policy

## Goal

Define when the main agent delegates work to sub-agents, how it chooses sub-agent roles, when it searches conversation history, and how it handles failures.

## Primary Actor

Main orchestration agent.

## Preconditions

- The main agent is configured with `agent:*`, `todos`, `context`, `workspace:file`, and other explicitly enabled server-owned tools.
- Sub-agents with role-based tool sets (`researcher`, `coder`, `analyst`) exist.
- The autonomous coordinator processes assigned todos.

## Main Flow

1. The user sends a request to the main agent.
2. The main agent evaluates the request against its available tools and current context.
3. The main agent uses every tool it has directly where appropriate, including `workspace:file`; it creates a todo only when delegation or long-running work is beneficial.
4. If the request references information from earlier in the conversation that is not in the current context, the main agent delegates a sub-agent to search the history.
5. If the request is a simple question answerable from current context (todos, recent messages), the main agent answers directly without creating a todo.
6. If a sub-agent fails, the main agent reads the error, adjusts the instruction, and retries. After two failures, it explains the problem to the user.

## Result

The main agent reliably delegates work that requires tools it does not have, searches history when context is missing, and handles failures gracefully.

## Tool Calls

- `agent:list` — inspect available sub-agents and their tool sets
- `agent:show` — inspect a specific sub-agent's details and log
- `agent:create` — create a new sub-agent configuration
- `agent:update` — update an existing sub-agent configuration
- `agent:delete` — delete a sub-agent
- `agent:log` — read a sub-agent's work history
- `todos` — create, update, reorder, and query todos
- `context` — inspect request-safe runtime, provider, model, and workspace context

## Code Entry Points

- `de.heckenmann.visualagent.agent.context.MainSystemPromptComposer`
- `de.heckenmann.visualagent.agent.AgentToolConfigService`
- `de.heckenmann.visualagent.agent.conversation.AgentManagerConversationOps`

## Acceptance Criteria

- The system prompt explicitly lists the main agent's available tools and their authorization constraints.
- The prompt contains a concrete delegation decision tree (when to delegate vs. answer directly).
- The prompt contains sub-agent role guidance with the tool sets for `researcher`, `coder`, and `analyst`.
- The prompt instructs the model to search history (via a sub-agent) when information is missing from the current context.
- The prompt contains failure-recovery rules (retry with adjusted instruction, then explain to user).
- The prompt contains todo-driven execution guidance (create todos for non-trivial requests, assign to sub-agents).
- The role-based tool sets documented in the prompt match the actual tool sets configured in `AgentToolConfigService`.
- The main agent no longer aborts with generic "I cannot do this" when the task requires sub-agent delegation.

## Task-contract integration

Optional persisted task contracts, capability routing, scoped execution and evidence-backed acceptance are specified in [UC-0000149](uc_0000149_execute_task_contracts.md). Legacy description-only tasks retain their existing behavior. Contracted tasks carry the immutable revision through worker/reviewer requests and durable attempt records; editing scope invalidates stale completion. Existing Todo/Conversation details distinguish attempts, unchecked evidence and accepted output. No implicit agent creation or dependency scheduling is added.

## Request time

The provider boundary captures the application's current local date, time, and UTC offset when it constructs a logical model request. The value is rendered as one system/developer instruction (for example `Current date and time: 2026-08-27T15:42:00+02:00`) and budgeted before transport. Internal tool rounds and provider recovery for the same request retain it; a new request captures a new value. The instruction is not stored in dialogue, and embeddings, discovery, and connectivity probes do not receive it.

## Tool discovery

Each main-agent request includes a compact reference inventory of all registered tool IDs. Each entry has a flag for direct access in the current request and its own list of eligible existing sub-agents; numeric references resolve to stable agent IDs in the inventory. A tool with no eligible sub-agents has an empty list. When tool help is available, the main agent can retrieve a short description by catalog ID. Otherwise the inventory includes bounded descriptions inline. Discovery never adds native callable schemas or changes invocation, consent, or per-task rules.

An answer-finalization request that does not allow tools still sees the inventory, but no tools are marked eligible for direct calls. Agent list and detail results report worker eligibility from the registered tools, effective policy, and model support instead of presenting unregistered or unusable configured tools as available.
