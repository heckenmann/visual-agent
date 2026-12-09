# Architecture

## Project Tooling Languages

Repository-owned application, build, release, verification, and test tooling must
not use Python. This includes Python scripts, embedded snippets, generated Python,
and wrappers that invoke Python indirectly. Use Kotlin with Gradle-managed builds
and tests for structured processing, and Bash or existing PowerShell tooling for
platform command orchestration. Do not introduce a separately installed Kotlin
script runtime. Tooling dependencies must remain outside application runtime
classpaths and distributable packages.

Native package smoke tests must run without separately installed Java or Kotlin;
their harness must not depend on the application's private bundled runtime.
Executable-JAR smoke tests retain their explicit system JDK requirement.

Issue #546 migrates the existing Python tooling and its regression coverage to
this policy. Existing implementations are migration inputs, not a precedent for
new Python code. Independently maintained third-party tools and developer-machine
software are outside this repository-owned tooling rule.

## Settings Ownership And Navigation

Global Settings has Appearance, Providers, Agent and Updates destinations. The
Conversation composer owns immediate model selection; its contextual settings
dialog contains Model and Conversation preferences only. Provider administration
never implicitly changes the live main-agent selection. The presentation retains
per-destination drafts when tabs change; model and catalog events do not rewrite
the message draft, reset scrolling or restart an in-flight request.

`SettingsPort.saveSection` updates only owned configuration fields and preference
keys, rather than replaying a full stale snapshot or rewriting credentials.
`selectConversationModel` validates the selected catalog entry, resolves reported
context capacity, and updates only the provider/model selection and its context
budget. Unknown capacities remain unknown. Favorites use database compare-and-set.
`ProviderPort.replaceProfiles` compares the edited catalog's baseline in the same
database-conditional mutation, retaining concurrent active-selection changes and
authoritative OAuth references. Conflicts require reload rather than silently
discarding another client's configuration.

UI snapshots are composition-owned presentation state, not a second persistence
layer. All catalog, settings, metadata and memory I/O executes off the presentation
dispatcher. Model-selector state is held above the lazy/pinned composers so scrolling
and recomposition do not trigger new reads. Existing Material 3 components supply
navigation and selection; no new library is introduced. See UC-0000153 and issue #494.

## Direct Codex Provider

`:provider-codex-direct` supplies the separate `CODEX_DIRECT` adapter through the
existing provider router. It uses Spring AI's Responses model and the existing
permission-aware tool registry, not the Codex executable or a second agent runtime.
The existing `CODEX_CLI`, `OPENAI_COMPATIBLE`, and `OLLAMA` adapters retain their
identities. See [the design and route matrix](codex-direct-provider.md).

Each direct profile explicitly selects ChatGPT OAuth or Platform API-key billing.
Failures must never trigger another credential route. OAuth credentials stay in
owner-protected server files; protocol responses and provider profiles carry only
opaque references. Browser authorization uses a request-scoped loopback listener.
Successful authorization persists its provider reference before reporting success,
independently of the settings draft. Database-conditional catalog updates preserve
unrelated edits and reject authentication changes made during authorization.
Settings writes retain the authoritative registration rather than copying stale
references from UI drafts; explicit sign-out clears both credentials and their reference.
Adapter conversion persists a validated endpoint with the new authentication route.
Reactive post-commit refresh notifications cannot turn a successful write into a
credential rollback; notification failures produce a safe warning instead.
An external browser cannot reach a remote server's loopback address without an
explicit forwarding arrangement; no public callback listener is opened implicitly.

Native Responses replay is separate from visible conversation text and scoped to
the originating profile and model. Migration V7 persists that payload. It must not
be exposed through ordinary UI DTOs or reused after a provider/model switch.

Native attachments use the selected model's input-token counting API on the same
SDK credential/TLS lease before inference. The request-local `additionalInputTokens`
reservation remains part of initial and continuation budgets; it is neither persisted
as history nor inferred from file bytes/model names. Counting failure prevents
generation, without changing authentication routes. See the design for transfer
behavior, OAuth counting limitations, and the distinction from local text estimates.

## Overview

Visual Agent is a Compose Multiplatform desktop application with a transport boundary between presentation and Spring-managed services.
Its long-term goal is to give the model as many tools as possible so it can visualize its
own output. Today those surfaces include an editable canvas, managed workspace files, a
todo/sub-agent system, and a conversation panel; future work will add more rendering and
interaction surfaces.

### Model Capability Evidence

Provider-reported capabilities and targeted user overrides are separate persisted values. The shared pure Kotlin resolver in the dependency-free `model-core` module returns supported, unsupported or unknown for each feature independently. The protocol exposes these states to the UI; the provider core uses the same resolver without depending on the protocol. An override affects only that feature; omission from partial metadata remains unknown. Chat selection and native tool availability permit unknown support; specialized agent assignments require positive evidence. UI dropdowns, warnings and server validation use this same resolution. Refresh replaces provider evidence without erasing targeted overrides. Legacy whole-list overrides retain their existing meaning until explicit user reset; never infer intent from model names or silently repair user catalogs (issue #486, UC-0000007/0000009/0000150).

The runtime uses Spring AI for model interaction and tool-calling, and Spring Data R2DBC over embedded H2 for persistent state. Spring Boot Flyway applies ordered, transactional SQL resources through a JDBC-only migration data source before any R2DBC store is created.
The desktop host is launched from `:desktop` and the server-only `:application` entry point can
run without Compose. In desktop mode, `:desktop` starts exactly one non-web Spring context from
the `:application` module in the same JVM; it does not start a second server. The standalone
`:application` entry point is an alternative process for deployments that do not use Compose.
`:protocol` owns the versioned request, event, streaming, lifecycle, and gRPC session contracts.
The UI receives only protocol ports; it never receives Spring beans.

## Runtime Layers

1. Presentation: Compose Multiplatform shell in `:ui`, started by the `:desktop` host. It
   depends only on `:protocol` and renders through `ApplicationPort` and its child ports.
2. Protocol: `:protocol` contains the generated gRPC contract and stable version/error enums.
3. Application: `AgentManager` orchestrates chat, streaming, history, todos,
   sub-agents, and the autonomous loop. It is composed of three internal
   ops classes (`AgentManagerConversationOps`, `AgentManagerLifecycleOps`,
   `AgentManagerAutonomyOps`).
4. Provider: `ConfiguredLLMProvider` is the `@Primary` Spring `LLMProvider` bean.
   Its server-facing chat, stream, vision, discovery, connectivity, model-detail,
   and embedding contracts use Reactor `Mono` / `Flux`. It resolves each request through the H2-backed
   `agent/provider/ProviderCatalogService` (preference key
   `llm.provider.catalog.v1`) and dispatches to `OllamaClient` or
   `OpenAiClient`. Provider adapters: `OLLAMA`, `OPENAI_COMPATIBLE`.
5. Tools: every tool is a `@Component` implementing
   `agent/tools/VisualAgentTool`. `ToolRegistry` adapts them to Spring AI
   `ToolCallback`s with STARTED/FINISHED events on
   `agent/tools/ToolEventBus`. `VisualAgentTool.managesExecution = true`
   opts out of the generic async/timeout wrapper (used by the
   sub-agent execution tools).
6. Orchestration: `orchestration/AutonomousCoordinator` runs the
   autonomous loop, reachable only through `AgentManagerAutonomyOps`. It
   uses `AutonomousTaskPlanner` (todo expansion + worker selection) and
   `UxSeedTasks.all()` as the default UX backlog. Concurrency is gated by
   `SubAgentJobScheduler` keyed off `AppConfig.maxParallelSubAgents`.
7. Persistence: reactive R2DBC stores on embedded H2, with Flyway managing the
   versioned baseline (`db/migration-h2/V1__initial_h2_schema.sql`) and bounded
   database-neutral search. Flyway runs through a JDBC-only migration data source
   before the R2DBC store beans are created; runtime reads and writes remain R2DBC.

   The runtime transaction manager is reactive (`R2dbcTransactionManager`). A
   synchronous method returning `void`, a value, or a collection must not use
   Spring's `@Transactional`: Spring rejects the call before the method body with
   `Cannot apply reactive transaction to non-reactive return type`. Use reactive
   `Mono`/`Flux` operations composed with `TransactionalOperator` for work that
   needs a transaction, and cover Spring-proxied service methods with an
   integration test; direct unit tests do not exercise transaction interception.
   See Spring's [transaction interceptor documentation](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/tx-decl-explained.html).

## UI Thread and I/O Boundary

Database reads and writes, network operations, filesystem access, and long-running
work must never execute on the presentation/UI thread. This includes indirect
access through protocol ports, provider catalog getters, preferences, and layout
services, as well as DNS/TLS requests, downloads, provider calls, parsing,
rendering, and other expensive computation. This invariant applies even to I/O
that normally finishes quickly and when the local server shares the desktop JVM.

Compose composition, `remember` calculations, measurement, placement, drawing,
and resize/drag callbacks only consume presentation state. Load authoritative
data asynchronously in lifecycle-keyed effects or event handlers. Synchronous
port calls and blocking network/filesystem work must run on `Dispatchers.IO`;
CPU-intensive work must run on `Dispatchers.Default`. Publish results on
`Dispatchers.Main` and keep UI-thread updates short. Merely declaring a function `suspend`, or putting a blocking
getter inside `LaunchedEffect`, does not move the work off the UI thread.
`block()`, `runBlocking`, and blocking waits for I/O are forbidden there.

The desktop host explicitly includes `kotlinx-coroutines-swing` as a runtime dependency,
using the same version catalog entry as coroutine core. It supplies `Dispatchers.Main`
for Compose Desktop's event thread; Compose alone does not install that dispatcher.
This is runtime integration, not permission to add Swing/AWT widgets or toolkit imports.
An isolated JVM regression test exercises the production runtime classpath without
Compose test rules, which would otherwise mask a missing main dispatcher.
Gradle's built-in `WriteProperties` task generates the probe classpath before tests run.
Only the generated file path crosses the test-worker command line; the probe itself
also uses a Java argument file. Neither process launch embeds the full dependency
classpath in its command line, avoiding the Windows process-command length limit.
See the [official dispatcher documentation](https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines/-dispatchers/-main.html).

Presentation snapshots are refreshed on source-change events or explicit reload,
not on every frame, resize, or recomposition. These snapshots are display state,
not a replacement for the database as the authoritative source. Server-side
operations remain Reactor-native; presentation and protocol remain Reactor-free.

Regression tests must use synchronization events rather than elapsed-time success
criteria to prove that blocked I/O or long-running work does not block UI progress and that
resize/recomposition does not repeat database reads.

## Current Implemented Flow

1. The desktop shell opens immediately and renders a safe, centered, frameless splash window. The main window is not created until startup is ready.
2. The host starts the local Spring server on a background dispatcher in the same JVM, resolves
   one `ApplicationPort`, and passes only protocol DTOs/ports to `:ui`. A future remote endpoint
   can replace this local adapter without changing panel code.
3. The user types a message in the conversation panel and presses
   `Enter` or clicks the send button.
4. `ConversationPanel` calls the protocol-owned conversation port, whose
   Spring adapter delegates to the application service and maps application
   models to UI DTOs. Every stream delta carries its assistant-turn ID, so
   chunks from separate provider rounds update separate temporary turns. The
   in-flight activity indicator in the header pulses for the duration
   of the request.
5. `AgentManager` builds a `ChatRequestContext` with:
   - stable system context prompt from `MainSystemPromptComposer` (policy,
     execution rules, durable preferences, and recovery policy);
   - optional low-priority reference sections for durable memory and current
     runtime state, including interrupted-request presence, placed after prior
     history and immediately before the latest user turn;
   - a history projection from persisted dialogue and individually summarized
     execution events; the active provider applies one model-aware token budget that
     prioritizes the latest user message, ten recent assistant answers, then native
     tool schemas, execution references, and remaining history, while the complete
     history remains available through the `history` tool;
   - tool-name guard system message from the active provider's prompt
     factory;
   - `enabledTools = agentToolConfigService.mainAgentTools()`;
   - metadata: `sessionId=main`, `agent=main`, optional `requestId`.
6. The active provider maps context to its Spring AI prompt and model
   options and dispatches to the underlying `ChatModel`.

### Context and mutation boundaries

The conversation database is both the complete user-visible audit timeline and the
source for provider context, but those concerns are deliberately separated. Each
record has a `context_policy`: `DIALOGUE` records preserve user requests and visible
assistant outcomes, `SUMMARY_SOURCE` records contribute compact execution summaries,
and `AUDIT_ONLY` records remain visible to the UI without being copied to the model.
`MainAgentContextAssembler` projects user turns and deduplicates todo, tool, sub-agent,
and workspace events. The provider's `RequestContextBudgeter` applies the token budget
without evicting the current user request. Both are used for normal requests,
streaming, retries, resume, and autonomous terminal reviews.

The [context transport decision](context-transport.md) records why native Responses
replay must survive the dedicated main-agent database loader, why changing reference
snapshots follow the stable history prefix, and why selected schemas have deterministic
provider-function-name ordering. Current snapshots are explicitly labelled as data,
not prior assistant speech or instructions. All provider routes, including Codex
CLI/app-server, remain stateless; HTTP resource reuse is not conversation-state reuse.
Reported Responses input/cache usage is counted only once per completed round and
without request-content or identity labels.

Request budgeting prioritizes the complete latest user message, then completed assistant
answers from newest to oldest through the tenth answer, retaining each answer with its
initiating user message. The minimal `tool_help` callback and one-line JSON example are
reserved when the helper is enabled on a tooling-capable request. Full tool schemas use
only the budget remaining after this dialogue history. If those schemas do not fit, the
enabled `tool_help` lists, documents, and invokes only tools callable for that request.
History or tool-schema reduction
is reported to the conversation UI as a request-scoped warning.

Only static application policy is sent with the `system` role. Runtime state, durable
memory, historical execution summaries, and omitted-history notices use low-priority
reference messages. Historical content cannot become a higher-priority instruction by
being reloaded from the database, and the newest user message remains the authoritative
request for the current turn.

Provider adapters must preserve the role and order of messages in the bounded
`ChatRequestContext`; historical assistant messages must not be flattened into user text
with role-like prefixes. The Codex app-server adapter sends completed turns as native
Responses API message items through `thread/inject_items`, then submits the current turn
through `turn/start`. System instructions remain `baseInstructions`, and the latest user
turn remains separate from imported history. This follows Spring AI's role-bearing
`Prompt` model while adapting to the app-server's user-input-only `turn/start` contract.

Todo edits use one combined command for description, assignment, and status. The
manager persists the candidate once and emits one change event only after the store
operation succeeds; no-op updates allocate no new activity sequence. The event
contains the previous status, so terminal review is triggered only for a genuine
non-terminal to `COMPLETED` or `CANCELLED` transition. Position-only reorders do not
create activity entries. Retry attempts are separate structured conversation records
and never replace the todo's stable objective description.

Conversation auto-scroll observes immutable content snapshots of the rendered timeline,
not only persisted chat rows. Messages, grouped tool results, todo cards, and streamed
output use one always-latest policy regardless of the previous scroll position. New
activity requests the newest position for the next Compose measurement without suspending.
Older-page loading, index changes, and presentation regrouping do not count as new activity
and preserve the visible anchor. Mutable todo-response holders are copied into immutable
observations so a delta cannot mutate an already recorded comparison snapshot.

Automatic worker completion uses one main-model review, with a focused task/result
prompt and a strictly validated JSON verdict (`APPROVED` or `RETRY`) plus non-blank
user-facing feedback. The todo remains in progress
until the complete review approves it. Its trusted server-side transition event carries
the approved feedback to the conversation publisher, which persists that feedback and
emits the normal assistant-completion event without requesting a second model review.
The Conversation panel also observes persisted assistant-completion events for an
asynchronous latest-page refresh, independently of follow-up suggestion settings.
Todo status notifications may precede feedback persistence and are not a substitute
for this post-persistence notification. No synthetic tool activity is required.

The feedback is persisted as conversation history, not cached global state. Manual
completion and cancellation without a prior review keep their existing follow-up path.
Worker stream completion and the transient reviewing phase are distinct protocol facts;
Todo, Conversation and response overlays stop streaming at that boundary. Neither an
elapsed-time heuristic nor an early `COMPLETED` transition substitutes for approval.
Approved feedback retains the original worker request ID. No new conversation request
is created during publication, so a reset between approval and publication invalidates
all delayed writes as well.

Malformed review output receives one correction of the same evaluation, not another worker
execution. Exhausted format correction, incomplete responses and provider failures are
`REVIEW_FAILED`; only a valid business `RETRY` consumes a worker retry. Cancellation
propagates through the review request and prevents correction or late approval.
`ChatRequestContext.responseSchema` is a provider-neutral contract; native schema payloads
are included in token budgeting, including subsequent Spring AI tool-loop rounds.
Codex uses its documented turn-level `outputSchema`. OpenAI-compatible and Ollama native
output require positive `structured_outputs` capability evidence or explicit provider/model
option `structuredOutput.native=true`; absence is unknown, not supported or unsupported.
An explicit `false` disables native output for every adapter. Unknown endpoints use the
same JSON prompt and strict validation. Never infer schema support from model names,
endpoint substrings or tool support, and never execute review JSON as a tool invocation.

Workspace and download lifecycle messages are retained for audit and presentation.
Starts, pauses, resumes, cancellations, and progress are `AUDIT_ONLY`; successful
completions and failures are `SUMMARY_SOURCE` records with a normalized path and
available MIME, size, checksum, and validation metadata. These passive notifications never trigger the main
agent by themselves; the next user turn consumes their coalesced summary.

`ProviderCatalogService` is the authoritative source for dynamic provider
profiles and model metadata. It persists a versioned JSON catalog in
   H2, migrates legacy settings, filters unavailable models, and
resolves `providerId/modelId` references. When the persisted
`defaultModel` is no longer available on the configured endpoint,
`resolve()` falls back to the first selectable model instead of
forwarding a stale id that would produce 404s from the upstream API.

Sub-agents can override the session provider, model, and variant.
Options are merged in provider, model, agent, then variant order.
Shared generation parameters are translated to Spring AI options,
while supported provider-specific values remain available through an
open options map.

### Provider-neutral response handling

Provider adapters convert transport payloads into provider-neutral response types. The shared
response boundary removes only standard chat-protocol framing artifacts, such as a leading
assistant role marker accidentally serialized as response text, before a response is rendered,
persisted, or reused as provider context. It does not contain branches for concrete model names,
model families, or prompt templates. Capability metadata, declared provider options, and structured
response fields are the only supported inputs for provider or model behavior; unsupported behavior
must fail explicitly rather than being hidden by a model-specific workaround.

7. Spring AI executes tool calls through registered `ToolCallback`s.
   Each STARTED/FINISHED event is published on the `ToolEventBus`; the
   in-flight activity indicator increments while a tool is in flight.
8. Tool events are persisted into conversation history as compact
   "Tool `<id>` · <status> · <first line>" entries with structured
   metadata (tool id, function name, status, duration, input, result). Every
   tool row stores a foreign-key parent to the exact assistant turn that
   declared it, plus provider declaration order; history never reconstructs
   these relationships from row adjacency or metadata JSON.
9. UI reflects streaming text, tool activity, in-flight indicator, and
   stored history. Intermediate assistant prose, tool rounds, and final text
   remain separate ordered turns, with their tool rows rendered under the
   corresponding parent.

## In-Flight Activity Indicator

`:ui` hosts `InFlightStateHolder`, the single mutable holder for "agent
is waiting on something" that aggregates protocol activity sources:

- `ConversationPanel` chat streams (`markStreamStart/End` around the
  conversation protocol port)
- `SubAgentsPanel` jobs (`markAgentStart/End` from the
  `onRunningChanged` callback)
- `ActivityPort` STARTED/FINISHED events, kept in sync by the UI
- settings and provider refreshes reported through protocol callbacks

The header `InFlightIndicator` renders 1–3 pulsing dots when
`InFlightState.totalActive > 0` and nothing when it is zero, so no
layout space is reserved while the system is idle. The pulse period
shortens with the number of in-flight activities (1 → 900 ms, 2–3 →
600 ms, 4+ → 400 ms).

## Ollama Client Configuration

`agent/ollama/OllamaApiConfiguration` provides the shared `OllamaApi`
bean. Provider-profile requests create endpoint-specific Spring AI
clients so URL and key changes apply without restart.

- `ollama.local.url` selects the endpoint when the bean is created.
- `ollama.api.key` is optional.
- A non-blank key is sent as `Authorization: Bearer` header on
  synchronous and reactive requests.
- The current key is read for every request, so key changes do not
  require a restart.
- Base URL changes require a restart.
- Raw credentials are not included in model context, tool output, logs,
  or configuration exports.

## Persistence Model

DB-first behavior is used app-wide:

- conversation messages are persisted and reloaded on restart
- todo state is persisted and surfaced to both UI and agent context
- tool call history entries are persisted and rendered in conversation
- sub-agent configurations are loaded from DB and maintained via CRUD
- persistence access is routed through typed stores, not a JDBC facade
- workspace file metadata is persisted in DB while the file bytes live
  on disk under the server-owned platform data root's `workspace/` directory

Values are not treated as long-lived in-memory truth; the database is
the authoritative source.

## Tooling Architecture

Tools retain canonical Internal Tool IDs for configuration, UI, persistence,
and audit events, while `ToolRegistry` maps each ID deterministically to one
lowercase snake-case Provider Function Name. Model-facing prompts, provider
schemas, strict guards, and callback dispatch use Provider Function Names for invocation.
The read-only Main Agent inventory may show Internal Tool IDs as reference labels;
those IDs cannot be used as function names or grant access.

### Tool definition and input schema

- Implement a focused, registered `VisualAgentTool` with a stable Tool ID and one
  provider-neutral `ToolDefinition`. Derive the function name from the ID and do not
  maintain a separate name or action list in the UI.
- Keep the model-facing description to the purpose and the constraints needed before
  calling, including material data transfers or destructive effects. Put types and
  defaults in the schema. Put examples, prerequisites and recovery guidance in the
  shared on-demand reference rendered by Tool Help and the built-in manual.
- All built-in tools define their model-facing inputs through the shared, provider-neutral
  `AnnotatedToolInput` API and the typed `ToolDefinition` constructor. Mark input objects
  with `@ToolInputContract`; declare model-facing fields using `@ToolInputField`. The same
  generator covers argument-free tools, nested inputs, bounds, defaults and required
  alternatives. Extend the shared contract when new metadata is needed. Do not write
  parallel schema JSON or per-tool generators. Runtime validation and authorization
  remain in the handler.
- Generate a top-level JSON Schema object with explicit `properties`. Multi-action tools
  declare supported operations in an `action` enum. Use `required` for fields mandatory
  on every call. Document action-specific requirements and alternatives on their
  properties and enforce them in the handler. Describe defaults, optional and nullable
  values precisely; do not silently make accepted inputs invalid. Model nested inputs
  explicitly where supported and retain open maps where the contract needs them.
- The registry adds common `timeoutSeconds` and `async` fields, restricting `async` to
  false for tools that must be awaited. Avoid root unions and
  blanket strict transformations. Before adding provider-specific constraints, verify
  serialized definitions, native calls and helper-only calls through the relevant
  adapters. Include denied targets and omitted optional fields in compatibility tests.
- Keep registration, permissions and runtime readiness distinct. A tool without a
  backend can remain visible with a short unavailable reason, but has no callable
  schema and cannot be selected as an eligible delegate. Discovery never replaces
  dispatch authorization, consent, sandboxing or input validation. Return structured,
  sanitized results through the registry.

See [UC-0000118](usecases/uc_0000118_tool_help_and_context_budget.md) for the discovery
and fallback flow. The full inventory lives in `AGENTS.md`; the runtime split is:

Agent inventory tools return Provider Function Names. `agent_update` validates
those names against the registry and stores the corresponding Internal Tool IDs;
unknown names fail without modifying the agent.

Main-agent tool set (`agentToolConfigService.mainAgentTools()`):
`agent:list`, `agent:show`, `agent:create`, `agent:update`, `agent:delete`,
`agent:log`, `todos`, `workspace:file`,
`workspace:download`, `memory`, and `skills`. JavaScript execution is temporarily unavailable pending a compatible untrusted-code sandbox.

Self-model selection uses `model:selection` (provider function `model_selection`). Main-agent calls
update the active Conversation selection and publish the catalog's existing change notification.
Sub-agents require an explicit grant and can change only their own persisted provider/model override.
Caller identity comes from trusted request metadata, never tool arguments. In-flight provider requests
are immutable; switching applies to the next agent request. Validation uses selectable catalog models,
not adapter-specific heuristics. See [UC-0000147](usecases/uc_0000147_switch_agent_model.md).

Sub-agent role-based sets (`AgentToolConfigService.toolsFor(agent)`,
default templates `researcher`, `coder`, `analyst`): `todos` plus the
non-agent tool IDs applicable to the configured role.

Globally disabled tools are kept in the `tools.disabled.global`
preference as a newline-separated blocklist.

Common tools: `ui`, `history`, `todos`, `context`, `manual`,
`usecases`, `sleep`, `browser` (placeholder
that returns "not configured"), `search` (placeholder that returns
"not configured"), `workspace:layout`, `workspace:file`,
`workspace:download`, `canvas`.
The `skills` tool is main-agent-only by default; sub-agents require an explicit
role or agent override. Skill content is stored in the database and is never
automatically injected into prompts.
`javascript:execute` is not exposed to any model request, including agents with
previously persisted per-agent grants. Global enablement is rejected until a
runtime supporting Graal's `UNTRUSTED` policy is available and verified. The
current JDK 27/GraalJS combination cannot initialize the required isolate; its
`CONSTRAINED` fallback is documented by Graal for trusted, potentially buggy
code, while model-supplied scripts are untrusted. Re-enable this tool only after
the sandbox and its resource limits are verified against the packaged runtime.

### Sandboxed JavaScript tool execution

`javascript:execute` is implemented in the application server with a fresh
GraalJS context for every request. The context exposes only request-scoped
`tools.call`, `tools.list`, `tools.describe`, a hardened `workspace.write/read/delete`
file API, and bounded simulated console methods. The nested API exposes and accepts
only provider function names, not internal tool IDs. Calls are delegated through the existing `ToolRegistry`, preserving
the normal allowlist, lifecycle events, cancellation, and tool safeguards.
The context denies host classes, arbitrary host objects, IO, native access, process
creation, networking, and polyglot access. Result, timeout, tool-call,
concurrency, logging, bounded workspace reads, and recursion limits are enforced before the final
return value is sent to the model; script source length is not capped.
The current packaged JDK 27 and GraalJS 25.5 combination cannot initialize the
required `UNTRUSTED` isolate. The implementation has a constrained fallback for
local compatibility tests, but the model-facing tool is globally gated and
cannot be re-enabled through persisted configuration. Do not treat the fallback
as an untrusted-code security boundary or as a hard guest-memory limit.
Intermediate tool responses stay inside the guest runtime. The tool may load a
workspace-relative JavaScript file through the hardened, byte-bounded workspace boundary and execute
it in the same sandbox; absolute paths and traversal components are rejected.

Managed workspace mutations are performed by server-owned workspace tools or the hardened
JavaScript workspace file API. In particular,
`workspace:file` deletion removes the filesystem entry and its metadata; `deleteDirectory` only
removes empty directories unless `recursive=true` is explicitly requested. Model runtimes must
not delete registered workspace files through shell commands.

## UI/Application Runtime Boundary

`ApplicationConnection` is the desktop lifecycle boundary; it performs readiness before exposing
the `ApplicationPort` consumed by the presentation. Its children cover conversation
request/response and streaming, todos, agents, providers/settings,
workspace files, canvas operations, activity events, layout persistence, and lifecycle/cancel
commands. Spring adapters in `application/server/` translate application services and internal
event buses into these contracts. The local connection performs a gRPC in-process hello/readiness
exchange without a network hop. After readiness it exposes only a gRPC-backed
`ApplicationPort`, with no direct delegate to the Spring application.

### Desktop-only target (issue #611)

The desktop bootstrap owns the Spring context and the in-process gRPC server and client
lifecycles. Presentation receives a gRPC-backed client implementing the protocol ports,
never a Spring context, a Spring-backed port, or another application implementation object.
Readiness, ordinary requests, streaming, cancellation, and request-scoped desktop data
must use the in-process protocol. This does not open a Visual Agent TCP listener.

The local transport registers desktop business services separately from the legacy network
session. The server validates locally selected grants with the existing protected-directory
and filesystem-capability policies. Paths entered in the local picker travel only over the
same-process channel, and capability registration does not enumerate or disclose file contents.

Keep the existing Gradle modules. The `:ui` project depends on `:protocol`, not on
`:application` or Spring. Only `:desktop` assembles the presentation and runtime;
it must not pass runtime implementation objects into the presentation. Enforce these
dependencies and imports in the build. No Java module descriptors or launcher changes
are required for this boundary. It is not a security sandbox inside the JVM.

Exercise real UI requests, streaming and cancellation in integration tests. After the
in-process channel closes, a UI request must fail instead of falling back to a direct
runtime call. A readiness-only smoke test does not meet this requirement.

The dependency direction is enforced by `verifyModuleDependencies`, `verifyReactorBoundaries`, and source-import scans:

```text
:desktop ──► :application + :ui ──► :protocol
```

`:application` never imports Compose classes, and `:ui` never imports Spring, JDBC, providers,
tools, persistence, application implementation types, or Project Reactor. `:protocol` is also
Reactor-free. Server services may expose `Mono` and `Flux` internally; Spring adapters translate
them to protocol callbacks and gRPC frames before the desktop/UI boundary.

Model-callable tools follow the same boundary: `ToolRegistry.executeReactive` is the server
execution contract, `VisualAgentTool.executeReactive` permits native non-blocking implementations,
and `ToolEventBus.events` exposes lifecycle notifications as a hot `Flux`. The synchronous Spring
AI callback uses the deliberately named `executeBlocking` adapter because Spring AI's callback SPI
returns `String`.

Tools may implement `LiveVisualAgentTool` to publish semantic execution snapshots. The runtime
replaces status, deadline and measured progress in place; it never derives log entries from
those refreshes. Log-producing tools provide their ordered retained log entries separately
in each complete snapshot, so countdown and transfer updates cannot flood the log.
The runtime
assigns an execution UUID, revisions and terminal state; producer-supplied identities are never
trusted. Snapshots use shared serializable model-core data, while the runtime uses Reactor and
the ActivityPort/UI remain Reactor-free. Intermediate `UPDATED` events never write history or
cause database refreshes. Only the final bounded snapshot is stored in the existing tool-call
metadata, so paging and restart reuse the authoritative conversation store. The first update is
immediate; subsequent updates are coalesced per invocation without delaying completion.
UI cancellation resolves an active execution UUID and matching request identity on the server;
it cannot turn arbitrary presentation data into a tool invocation. Clearing Conversation
invalidates presentation subscriptions to already-started executions. See UC-0000154 and #495.

Every connection outside the presentation process is proxied by the server: provider/network
requests, persistence, workspace filesystem access, tool execution, and remote services are
owned by `:application` and exposed through protocol ports. The UI does not open those
connections itself.

When `visualagent.server.remote-endpoint=grpcs://host:port` is configured, the desktop host
selects that endpoint, performs a TLS gRPC protocol handshake, and reports a safe failure if
the remote transport is unavailable. It never silently starts a local server in that mode.
The complete remote `ApplicationPort` client is intentionally a follow-up deployment step;
local operation uses the same protocol boundary with an in-process adapter.

The standalone gRPC server is disabled by default (`visualagent.server.port=0`). If explicitly
enabled, it binds to loopback unless a future authenticated listener is configured; non-loopback
binding is rejected rather than exposing an unauthenticated service.

Server-owned TLS material is stored as separate managed PKCS#12 trust and key stores under the
server data root. Spring Boot SslBundle is the common API for exposing these stores and their
managers. The outbound trust bundle combines explicitly imported CA roots with platform JVM roots
and retains normal certificate-chain and hostname verification. Server-side HTTPS clients,
including providers, workspace downloads, remote conversation images, update checks, and network
diagnostics, explicitly derive their TLS configuration from that bundle; Spring does not apply it
automatically to arbitrary clients. Long-lived clients load store changes after a server restart.
The optional remote gRPC listener uses a key bundle for the configured managed key-store alias
when PEM certificate files are not configured; generated server certificates must be signed by a
managed CA entry. The external Codex CLI and SSH-based SFTP/SCP use their own process or SSH host-key
trust configuration and do not consume the server JVM's TLS bundles.

The desktop and server have separate storage ownership. Before a connection exists, `:desktop`
loads client-local server bookmarks from its platform config directory. After the selected
`ApplicationPort` is ready, server-owned settings and runtime data are read through that port;
the UI never opens the server database directly. A remote server resolves its own data root from
its operating-system environment and server-side overrides.

Gradle desktop and standalone-server tasks explicitly opt into the repository-local database for
development, while packaged launches use the server's platform data-root resolver. Those tasks
also set `spring.output.ansi.enabled=ALWAYS`, because Gradle's child JVM does not expose an
interactive `System.console()` even when its output is attached to a terminal.

## UI Architecture Notes

- Main shell: `VisualAgentComposeApp` with a left rail, a
  header that shows Provider, Model, Beans, and the in-flight
  activity indicator, and a single horizontal row of workspace
  panels whose visibility, user-defined order, and individual
  widths are persisted.
- The six panels are Conversation, Todos, Files, Subagents, Settings,
  and Canvas. Each is rendered as a Compose `PanelSection` /
  `PanelContentCard` from the shared widgets in
  `modules/ui/src/main/kotlin/de/heckenmann/visualagent/ui/workspace/ComposePanelControls.kt`.
- `ComposeSplitWorkspace` lays out visible panels in one horizontally
  scrollable `ReorderableRow`. Each panel keeps its own
  `preferredWidth`; dragging a panel header reorders the row;
  dragging the resizer between two panels changes only the left
  panel's width and pushes all panels to the right. When the
  combined widths exceed the viewport, the row scrolls horizontally
  via mouse wheel, scroll arrows, or a horizontal scrollbar.
  `WORKSPACE_PANEL_GAP = 16`.
- `Cmd/Ctrl+1..6` focuses panels; `Cmd/Ctrl+K` opens the internal
  command palette; `Esc` closes the palette.
- Buttons should include an icon that directly represents their action. A button
  without an icon is an explicit exception, limited to cases where a standard,
  unambiguous text label communicates the action more clearly (for example,
  modal confirmation and cancellation). Icon-only workspace actions must also
  provide descriptive tooltips and accessibility descriptions.
- Repeated semantic actions use shared Compose components. In particular,
  save actions use the theme-provided green checkmark button and reset actions
  use the theme-provided yellow close button; individual panels must not
  redefine their colors, icons, or spacing.
- Internal modals (`ComposeModalHost` with `ComposeConfirmationModal`,
  `ComposeInfoModal`, `ComposeContentModal`) replace native dialogs
  for destructive confirmations.
- Markdown rendering: messages are passed 1:1 to CommonMark with
  `AutolinkExtension`; no pre-normalization, rewriting, or heuristic
  transformation. Image nodes are resolved through the server-owned
  `ConversationMediaResolver`; Apache Tika validates the payload MIME type
  before the UI decodes it. `workspace:` and `server-file:` identify
  server-managed files (unprefixed paths use the same server route), while
  `client-file:` is the only source resolved by the desktop client. Persisted
  canvas snapshots cross the same protocol boundary as validated image
  attachments.
- Workspace layout persistence is toolkit-neutral under
  `workspace/layout/`. Preference key `ui.workspace.layout.v1` stores a
  versioned JSON document. The `workspace:layout` tool is the
  model-side accessor.

### Canvas Editor

The toolkit-neutral canvas contract is in `canvas/CanvasOperations.kt`,
implemented by `canvas/InMemoryCanvasService.kt` (the current
Compose-migration backend). `canvas/CanvasPngRenderer.kt` rasterizes
figures to PNG; `canvas/CanvasDocumentCodec.kt` encodes editable
`.canvas` JSON (versioned). The default document lives at
`<server-data-root>/workspace/canvas/current.canvas` and is auto-saved on every
mutation; explicit saves use `canvas.saveDocument(name)` to write a
named managed workspace file under `<server-data-root>/workspace/canvas/`.

Canvas captures use Skiko's AWT-free Skia CPU raster API, with the same pinned
version as Compose. Glyph shaping, image decoding and PNG encoding stay server-owned;
no Compose node, window or desktop toolkit is involved. Registered image references
are authorized by `WorkspaceFileService`, not opened as arbitrary filesystem paths.
`CanvasCaptureLimits` rejects non-finite geometry, dimensions above 4096 and rasters
above 4,194,304 pixels before allocation. Encoded images are limited to 8 MiB and
their authoritative Skia Codec dimensions are validated before allocating the decoded
32-bit bitmap. Codec pixel-read failures, including incomplete/corrupt compressed
data, abort capture rather than silently drawing an empty deferred image. Glyphs
use Skia Paragraph's width-aware two-line wrapping and ellipsis, clipped to the
figure bounds. Infinite editing coordinates
are not truncated to fit a capture; an oversized capture fails with an actionable error.

`image/RgbaPngEncoder.kt` remains the in-house AWT-free encoder for generated test
images and `workspace/PdfPagePreviewRenderer.kt` text-only PDF page previews.
`workspace/ImageHeaderReader.kt` inspects PNG/JPEG/GIF dimensions. PDFBox is used
only for text extraction; `pdfbox.rendering` remains forbidden by `desktopApiUsageCheck`.

The Compose canvas surface uses `io.github.xingray:compose-infinite-canvas-core`
for pan/zoom, with a top-level `Canvas` overlay for the pen drawing mode
that maps screen coordinates to canvas coordinates through
`InfiniteCanvasState.viewport.screenToWorld`/`worldToScreen`.

The main orchestration agent does not receive direct canvas tools. It
must create or message a sub-agent, and that sub-agent can use the
`canvas` tool when its configured tool set allows it.

## Current Constraints

### Code Quality Constraints

`@Suppress` annotations are permitted only in test sources. Production code must address the
underlying warning or violation through an explicit implementation, API, or structural change;
it must not silence it.

The build includes automated `locAndPackageSizeCheck` during `check` and blocks files above the
300 effective-LOC limit. `desktopApiUsageCheck` blocks any new `java.awt`/`javax.swing`/
JavaFX/AWT image I/O source references. Exact `jvmArgs` lines setting
`java.awt.headless` are allowed only as build configuration, not as permission
to use toolkit APIs. Gradle test JVMs run headless with display environment
variables removed; Compose test rules render offscreen. Native desktop launch
tasks use non-headless mode for screen discovery. Linux packaged desktop smoke
tests retain a virtual display because they exercise real operating-system windows.

Autonomous todo execution is Reactor-native end to end through worker calls, tool continuation,
review, capacity admission, pause gates, decomposition and retry timers (issue #375).
`verifyAutonomousReactorContracts` checks these implementation contracts in addition to the
existing client dependency checks. Imperative lifecycle lock sections and synchronous agent/
conversation callbacks remain isolated on bounded-elastic; native R2DBC conditional transitions
and provider streams remain composed without blocking. Coroutine adaptation belongs to the
existing transport-facing facades and test harness, not the autonomous pipeline.
