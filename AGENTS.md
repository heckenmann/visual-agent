# AGENTS.md

## Build & Run

- Build: `./gradlew build` (or `gradle build` after regenerating the wrapper).
- Run desktop app: `./gradlew :desktop:run` (Compose desktop; starts one embedded non-web Spring context with ANSI-colored Spring logs).
- Run all tests: `./gradlew test`.
- Application database and non-database tests share `:application:test`; its default fork count is `min(4, max(1, availableProcessors / 2))` and can be overridden with `-PtestMaxParallelForks=N`.
- Verify executable JARs and the native launcher: `./gradlew verifyPackages`. The root `build` includes this task; `check` does not.
- Run one test class/method: `./gradlew test --tests "de.heckenmann.danny.<path>.<TestClass>.<method>"`.
- Run smoke tests against real Ollama: `./gradlew test -Ddanny.ollama.smoke=true` (default `false`).
- Copy dependencies to `./lib/`: `./gradlew :application:copyAllDependencies`.
- Development, compilation, tests, CI, packaging, and the native runtime use **JDK 27** (`java-toolchain` in the catalog), including the official zero-major macOS jpackage fix JDK-8380634. Bytecode/API compatibility stays at **Java 24** (`java-bytecode`): Kotlin uses `jvmTarget` plus `-Xjdk-release`, Java uses `options.release`. `verifyJavaToolchains` enforces compiler and test launcher consistency during `check`.
- The Gradle wrapper version is defined centrally in `gradle/wrapper/gradle-wrapper.properties`; CI reads that version when bootstrapping the wrapper. You only need a local Gradle installation to regenerate it.
- The application version defaults to `gradle/libs.versions.toml`. GitHub release builds pass `ORG_GRADLE_PROJECT_releaseTag`; `gradle/release-version.settings.gradle.kts` validates SemVer and overrides the shared application version (optional `v` removed). Runtime/JAR metadata keeps the full version; native installers use its numeric core. Never rewrite the catalog or patch a signed bundle to prepare a release.
- `gradle.properties` sets `org.gradle.daemon=false` (matches CI).

## Pre-Commit Quality Gates

Run the Kotlin formatter for each changed module before making any manual formatting adjustments. Use the module task, for example `./gradlew :ui:ktlintFormat` or `./gradlew :application:ktlintFormat`; there is no root `format` task. Manual formatting should only refine the formatter's result.

Always run, in this order:
```bash
./gradlew ktlintCheck check test
```
- `check` is the canonical quality gate. `ktlintCheck` runs Kotlin formatting only. See [verification task groups](docs/build-verification.md).
- `check` depends on `locAndPackageSizeCheck` (blocking, no exceptions), `unusedCodeCheck` (blocking), `desktopApiUsageCheck` (blocking), `useCaseDocumentationCheck` (blocking), `jacocoTestCoverageVerification` (≥ 0.80 LINE; UI compose classes are included in the coverage calculation).
- `tasks.test` is finalized by `jacocoTestReport` and uses JUnit Platform.
- `generateUseCaseResources` runs as part of `processResources`; use cases are packaged to `build/generated/usecase-resources/usecases/`.
- Gradle tests run with `java.awt.headless=true` and without `DISPLAY` / `WAYLAND_DISPLAY`. Compose component tests use the native offscreen test rules; do not wrap Gradle quality gates or package verification in Xvfb. Only Linux smoke tests that launch the real desktop application need a virtual display.
- PR CI runs `Gradle tests` and `Package and launch` independently. Both must pass; the package job reads the Gradle cache without writing to it.

> **Agent efficiency note:** Full `./gradlew ktlintCheck check test` is slow and produces a lot of output. During iterative development, prefer running the relevant test class/method in isolation, e.g. `./gradlew test --tests "de.heckenmann.danny.<path>.<TestClass>.<method>"`. Run the complete gate only when the change is ready for commit or when CI-like verification is needed. The full gate must still pass before any commit.

## Commit Conventions

- Conventional Commits: `type(scope): short imperative summary`. Recurring scopes: `ui`, `agent`, `todo`, `knowledge`, `workspace`, `canvas`, `orchestration`, `docs`, `build`, `ci`.
- One logical change per commit. Do not mix refactors, UI work, and docs unless tightly coupled.
- When moving files, use `git mv` so Git tracks the rename instead of treating it as a delete/add pair.
- Examples: `feat(ui): add canvas zoom controls`, `fix(todo): persist status updates`, `refactor(knowledge): move persistence to repository stores`, `docs: update agent UX docs`.

## Pull Requests

- Create one focused PR per logical branch/change; do not open mega-PRs.
- Every manually created PR must be configured to **delete the source branch on merge** (`delete_branch_on_merge: true`).
- Dependabot PRs that meet all of the following conditions are auto-merged via the `dependabot-automerge` job in `dependabot-automerge.yml`:
  - Author is `dependabot[bot]`.
  - CI (`test` job) is green.
  - The update is a patch or minor bump (not major).
  - The package ecosystem is Gradle (not GitHub Actions).
  - Only dependency files (`**/build.gradle*`, `**/gradle.properties`, `**/libs.versions.toml`, `.github/workflows/*.yml`) are touched.
  - The PR does not have the `dependabot: no-auto-merge` label.
  - Auto-merge uses squash-merge and deletes the source branch.
- Other automated PRs (e.g. release-please) are left to their own lifecycle.
- Before creating a PR, verify the branch is not already merged into `master` and that no duplicate open PR exists for it.

## Issue Conventions

- Every issue must be created with at least one label. Never create an unlabeled issue.
- Available labels (see `.github/` or `gh label list`): `bug`, `enhancement`, `documentation`, `ui`, `dependencies`, `github_actions`, `status: research`, `status: in progress`, `good first issue`, `help wanted`, `duplicate`, `invalid`, `wontfix`.
- **`ui`** must be added to every issue that involves Compose desktop UI changes (new panels, modified panels, layout changes, theme/styling, animations, indicators). This includes issues whose primary work is backend but have a UI Changes section.
- **`enhancement`** is the default label for new features and improvements (the `improvement` label does not exist; use `enhancement`).
- **`bug`** is for defects in existing behavior.
- **`dependencies`** is for dependency-version-bump issues and Dependabot-related CI.
- **`status: research`** is used when the issue is an audit or investigation before implementation.
- Do **not** use the `java` label — the project is Kotlin-only and every issue touches Kotlin code, so the label carries no information.
- Issue titles use Conventional Commits format: `type(scope): short imperative summary`.

## Disk and Temporary Data Hygiene

- Before downloading, extracting, packaging, or building large runtimes or native artifacts, inspect available disk space and estimate peak temporary plus final-output usage. Keep at least 5 GiB free after the operation; if that reserve cannot be maintained, use the existing GitHub workflow or ask before proceeding.
- Do not start Colima, Docker, or another VM/container runtime for a release check until the disk-space preflight passes and the local run is necessary. Prefer the existing platform CI jobs for native package validation.
- Put generated build outputs under the repository's ignored `build/` directories. Put scratch data in one uniquely named temporary directory per run, install cleanup traps immediately, and remove only that exact directory on success, failure, or interruption.
- Do not accumulate run-numbered, platform-specific, or duplicate evidence directories in system temporary locations. Keep only small, necessary, reproducible evidence in the repository; large package images, extracted runtimes, and downloaded archives must be deleted after the check unless the user explicitly asks to retain them.
- Never clean broad system, application, Gradle, or user cache directories as a disk-space workaround. Remove only artifacts created by the current task and verify the target paths before deletion.
- After a large task, verify that its scratch directory was removed and report the remaining free space. Do not claim a cleanup unless `df` and the target-directory check confirm it.

## Development Workflow

- **No Python**: repository-owned application, build, release, verification, and test tooling must not use Python, including embedded/generated snippets or indirect wrappers. Use Gradle-managed Kotlin for structured processing and Bash/existing PowerShell for platform orchestration. Preserve native smoke tests without external Java/Kotlin. See `docs/architecture.md` and issue #546; existing Python files are migration inputs only.

- Prefer database-level guarantees for consistency, ordering, locking, and persistence races whenever the database can solve the problem. Do not add a UI or Spring-server workaround for a problem that is already solvable at the database layer.
- Before starting work on a problem, check whether a GitHub issue and a documented use case exist for it. Link both in the PR description and commit messages where applicable.
- Before implementing any new function, research [klibs.io](https://klibs.io) and GitHub to determine whether a maintained library already implements the required capability. Evaluate protocol coverage, license, release maturity, compatibility with this project, and security implications before deciding to add a dependency or write a custom implementation. Record the decision in the relevant issue or use case when it materially affects the design.
- All changes must be developed on a topic branch (`codex/issue-<number>-short-description` or similar) and merged into `master` through a pull request. Never commit directly to `master`.
- When moving files, use `git mv` so Git tracks the rename instead of treating it as a delete/add pair.
- Project language is **English**. All code comments, documentation, commit messages, PR descriptions, issue comments, and use-case files must be written in English.
- Before committing and pushing, perform a manual smoke test of the changes and get explicit user confirmation that they are ready.
- After creating a commit that addresses an issue, update the issue with a comment summarizing what was implemented and what remains open.
- Never revert changes whose origin you do not know, but that make sense and are not obviously broken. If you are unsure, ask the user before reverting.

### Security

Never commit API keys, tokens, passwords, private keys, or user PII. Provider API keys (`ollama.api.key`, `openai.api.key`) are intentionally stored plaintext in H2 by product decision; never expose them through `AppConfig.exportTo()`. The explicitly opt-in `system:processes`, `system:client-processes`, and `system:env` tools are user-authorized exceptions: process tools return complete OS-reported command lines and arguments, and `system:env` returns actual server-process environment values, without redaction; these can contain credentials. Keep them globally disabled by default, do not write their results to general application logs, and disclose this risk in their use cases. Environment values are returned only when the user enables `system:env` and an agent explicitly calls it; the resulting tool output may be retained in conversation history.

The same tool-call history persistence applies to unredacted server and client process results. The client-data requester itself is request-scoped and not persisted, but its returned tool result can remain in the server database and later model context.

## Prerequisites

- JDK 27 for development/builds; toolchains can auto-resolve it. Application JARs retain the Java-24 bytecode/API target.
- A local Gradle installation is only needed to regenerate `gradlew`; the wrapper version is defined in `gradle/wrapper/gradle-wrapper.properties`.
- Ollama running (`ollama serve`) when using local Ollama, or a reachable remote Ollama endpoint.
- Optional: Ollama API key (bearer) when the endpoint requires authentication; non-blank keys are sent as `Authorization: Bearer <key>` on every request and apply live without restart (Base URL changes still require restart).

## Optional CodeGraph Workflow

CodeGraph is an optional local MCP service for structural code intelligence. It must not replace source review, compilation, tests, or the Gradle quality gates.

- Use the official [`colbymchenry/codegraph`](https://github.com/colbymchenry/codegraph) release bundle. Configure it as a project-scoped STDIO MCP server with an absolute path to its bundled `bin/codegraph` executable. The server must receive this repository as `--path`, not the parent directory.
- A minimal Codex MCP entry is equivalent to:

  ```toml
  [mcp_servers.codegraph]
  command = "/path/to/codegraph-darwin-arm64/bin/codegraph"
  args = ["serve", "--mcp", "--path", "/path/to/danny"]
  cwd = "/path/to/danny"
  ```

- For privacy and predictable process ownership, `DO_NOT_TRACK = "1"`, `CODEGRAPH_NO_UPDATE_CHECK = "1"`, and `CODEGRAPH_NO_DAEMON = "1"` may be set in the MCP entry. Do not run `codegraph install` here: it can install globally and modify agent configuration files.
- For an initial or forced index, run from the repository:

  ```bash
  /path/to/codegraph-darwin-arm64/bin/codegraph init --yes /path/to/danny
  # Later, rebuild from scratch with:
  /path/to/codegraph-darwin-arm64/bin/codegraph index /path/to/danny
  ```

- Recommended investigation flow: use `codegraph_explore` for architecture, flow, and symbol questions; use `codegraph_node` for one file or symbol; use `codegraph_callers`, `codegraph_callees`, and `codegraph_impact` when tracing dependencies or change risk. `codegraph_status` reports index health.
- Treat parser warnings and incomplete indexing as limitations. A successful build or test run remains authoritative; CodeGraph does not validate runtime behavior.

See the [CodeGraph README](https://github.com/colbymchenry/codegraph/blob/main/README.md) for current commands and tool details.

## Kotlin and Gradle MCP Workflow

- When available, prefer `kotlin-lib-mcp` for inspecting published Kotlin and
  Java library sources, API signatures, and KDoc. Use the dependency version
  declared or resolved by the project.
- When available, prefer `gradle-mcp` for inspecting this project's Gradle
  modules, tasks, and dependencies and for running Gradle tasks. Use this
  checkout as the project root and follow the quality gates above.
- Keep machine-specific MCP configuration in the user-level Codex
  configuration. If either server is unavailable, use published library
  sources or the project's Gradle wrapper as appropriate.

## Compose Hot Reload MCP Workflow

For runtime inspection and smoke checks of the Compose desktop UI, use the
[Compose Hot Reload MCP setup](docs/setup.md#compose-hot-reload-mcp). Launch the
app with `:desktop:hotRun` and an isolated database. The MCP client runs
`:desktop:hotMcpServer` from the same checkout.

Confirm the connection with `status`, select the target window with
`list_windows`, and use `get_semantic_tree` to locate controls before interacting
with them. Read the tree again to verify the resulting state and use
`take_screenshot` when checking layout. Report the UI flows actually exercised
and run the applicable Gradle quality checks separately.

## Project Layout (essentials)

```text
application/src/main/kotlin/de/heckenmann/danny/
├── DannyApplication.kt        # @SpringBootApplication for the embedded runtime
├── agent/                           # AgentManager, sub-agents, tools, conversation
│   ├── context/                     # MainSystemPromptComposer
│   ├── conversation/                # AgentConversationHistoryOps
│   ├── text/                        # AgentResponseCoordinator, ResponseRepetitionGuard
│   └── tools/                       # DannyTool, ToolRegistry, ToolEventBus, all tools
├── orchestration/                   # AutonomousCoordinator, AutonomousTaskPlanner, UxSeedTasks
├── canvas/                          # CanvasOperations + InMemoryCanvasService + PNG/document codec
├── config/                          # AppConfig singleton, properties mapping, theme stylesheet IDs
├── image/                           # In-house RgbaPngEncoder (no AWT)
├── knowledge/                       # Domain models, reactive R2DBC stores, schema migrations
├── todo/                            # Todo/TodoPriority/TodoStatus + TodoManager + Spring wiring
├── workspace/                       # File service, image header reader, PDF page renderer
│   └── layout/                      # Toolkit-neutral panel layout service + persistence
└── server/                          # Protocol ports and gRPC server adapters

modules/ui/src/main/kotlin/de/heckenmann/danny/
├── AppIdentity.kt                   # desktop identity and icon constants
└── ui/                              # Compose presentation-only panels (no ViewModel layer)

modules/desktop/src/main/kotlin/de/heckenmann/danny/desktop/
├── DesktopMain.kt                   # Compose desktop entry point
└── ComposeStartupHost.kt            # splash, endpoint selection, and local server ownership

modules/providers/src/main/kotlin/de/heckenmann/danny/agent/
├── LLMProvider.kt                   # unified chat/stream/vision/embeddings/getModels/getModelDetails
├── ConfiguredLLMProvider.kt         # @Primary provider router
├── provider/                        # ProviderCatalogService + catalog models + error messages
├── openai/                          # OpenAI-compatible adapter
└── ollama/                          # Ollama API client + bearer-auth filter

modules/provider-openai-codex/src/main/kotlin/de/heckenmann/danny/agent/
└── codex/                           # OpenAI Codex CLI subscription provider

modules/ui/src/main/kotlin/de/heckenmann/danny/ui/
└── ui/application/DannyComposeApplication.kt # protocol-only Compose shell
```

See `README.md` for the full tree and the feature status table.

## Architecture (essentials)

New or changed model-callable tools and JSON input schemas must follow the
[tool definition and input schema rules](docs/architecture.md#tool-definition-and-input-schema).

- **Entry point**: `de.heckenmann.danny.desktop.DesktopMain` launches Compose from `:desktop`. It starts one non-web Spring context from `:application` in the same JVM behind in-process gRPC. Tests may bootstrap the context without Compose.
- **Agent core**: `agent/AgentManager.kt` is the facade (conversation ops + lifecycle ops + autonomy ops). `modules/providers/.../agent/ConfiguredLLMProvider.kt` is the `@Primary` Spring `LLMProvider`; it routes via `modules/providers/.../agent/provider/ProviderCatalogService` (DB-backed preference `llm.provider.catalog.v1`) to Ollama, OpenAI-compatible, or injected profile-aware provider adapters. The OpenAI Codex CLI adapter lives in `:provider-openai-codex`. Provider adapters: `OLLAMA`, `OPENAI_COMPATIBLE`, `CODEX_CLI`.
- **Tooling**: every tool is a `@Component` implementing `agent/tools/DannyTool`. `ToolRegistry` adapts them to Spring AI `ToolCallback`s with STARTED/FINISHED events on `ToolEventBus`. `DannyTool.managesExecution = true` opts out of the generic async/timeout wrapper (used by sub-agent execution tools).
- **Tool inventory** (Internal Tool IDs): `ui`, `history`, `todos`, `context`, `system:time`, `system:threads`, `system:gc`, `system:process`, `system:processes`, `system:client-processes`, `system:env`, `system:filesystem`, `system:client-runtime`, `diagnostics:config`, `diagnostics:database`, `diagnostics:provider`, `diagnostics:health`, `diagnostics:connectors`, `diagnostics:logs`, `network:dns`, `network:reverse-dns`, `network:tcp`, `network:ping`, `network:traceroute`, `network:interfaces`, `network:routes`, `network:http`, `network:tls`, `pwd`, `manual`, `usecases`, `skills`, `file:read`, `file:list`, `file:glob`, `file:grep`, `file:write`, `file:edit`, `terminal`, `sleep`, `browser` (placeholder, returns "not configured"), `search` (placeholder, returns "not configured"), `workspace:layout`, `workspace:file`, `workspace:mime`, `workspace:download`, `update:check`, `javascript:execute`, `canvas`, `agent:list`, `agent:show`, `agent:create`, `agent:update`, `agent:delete`, `agent:log`. Internal Tool IDs are stable configuration, UI, persistence, and audit identities. `ToolId.toFunctionName()` derives the sole model-callable Provider Function Name in lowercase snake case; Use provider function names in schemas and dispatch. The read-only Main Agent inventory may show internal IDs as reference labels, never as callable names. The main agent gets `agent:*` definition tools, `todos`, `update:check`, `skills`, safe server configuration diagnostics, explicit desktop-client diagnostics, and server-owned workspace transfer tools; sub-agents get role-based sets from `AgentToolConfigService` (default: `researcher`, `coder`, `analyst`), with `skills` enabled only by explicit configuration. Time, network, JVM, GC, and current-server-process diagnostics are enabled by default only for researcher and analyst profiles. Full server/client process inventories and server environment inspection are globally disabled by default because their unredacted values may contain secrets; process tools identify host role. `system:env` is available only after explicit global enablement and is not part of any default agent profile. `diagnostics:config`, `diagnostics:database`, `diagnostics:provider`, `diagnostics:health`, `diagnostics:connectors`, and `diagnostics:logs` are main-agent-only. These tools avoid raw secrets and application records; log diagnostics search only a bounded in-memory buffer and redact common credential forms before retention. Provider diagnostics perform an explicit live model-catalog request without mutating persisted provider state. `diagnostics:health` aggregates database, provider, and configuration statuses with stable, non-sensitive reason codes. `diagnostics:connectors` reports that connector diagnostics are not available until the modular connector framework in issue #52 exists. `system:client-runtime` and `system:client-processes` collect client data only when their enabled server-side tool explicitly requests it; ordinary chats contain no client diagnostics. `tools.disabled.global` (preference) is a newline-separated blocklist applied to all agents.
- **JavaScript sandbox release gate**: `javascript:execute` remains in the implementation inventory but is force-disabled for all model requests while packaged JDK 27/GraalJS cannot enforce a verified `UNTRUSTED` policy. Persisted per-agent grants do not override the gate.
- **Request-scoped client diagnostics**: `system:client-runtime` and `system:client-processes` are main-agent-only. Sub-agent jobs do not retain a live desktop-client data channel and must not advertise these tools.
- **Orchestration**: `orchestration/AutonomousCoordinator.kt` (constructed by `AgentManager`, reachable only through `AgentManagerAutonomyOps`). It uses `AutonomousTaskPlanner` (todo expansion + worker selection) and `UxSeedTasks.all()` (default UX backlog). Per-job retry loop is bounded by `agent.config.maxRetries`; result review calls the main LLM and expects `APPROVED` / `RETRY`. Concurrency is gated by `SubAgentJobScheduler` keyed off `AppConfig.maxParallelSubAgents`.
- **Persistence**: `knowledge/PersistenceStores.kt` defines domain `data class`es + `*Store` interfaces. The `R2dbc*Store` adapters use Spring Data R2DBC with embedded H2, while Spring Boot Flyway manages versioned schema migrations through a JDBC-only migration data source. `ServerDataPathResolver` resolves the packaged server data root through AppDirs before H2 starts; `application/src/main/resources/config/app.properties` is documentation-only. Runtime config is in H2 `user_preferences`. Conversation and skill search use bounded database queries without engine-specific full-text extensions.
- **Conversation turn structure**: persist each provider assistant turn independently. A tool-call row must carry an explicit foreign-key parent assistant-turn ID and provider declaration order; never infer ownership from adjacent rows or metadata JSON. Streaming deltas, retry replay, history paging, and local/remote protocol DTOs must preserve assistant-turn identity. Legacy rows without a parent ID remain ungrouped.
- **Stable data root**: Packaged desktop launches use the per-user platform server data root (`Danny/server`), independent of process working directory. `danny.db.path` remains the explicit override. Gradle development tasks opt into the repository-local `data/danny.db`; do not create module-local `application/data` or `modules/desktop/data` stores.
- **Workspace files**: `workspace/WorkspaceFileService.kt` imports/reads files below the server-owned data root's `workspace/` directory. `workspace/ImageHeaderReader.kt` reads PNG/JPEG/GIF dimensions without AWT. `workspace/PdfPagePreviewRenderer.kt` renders PDF page text to PNG using a built-in 5×7 bitmap font + `image/RgbaPngEncoder.kt` (in-house RGBA encoder).
- **Workspace layout**: `workspace/layout/WorkspaceLayoutService.kt` + `WorkspaceLayoutPersistence.kt` keep the toolkit-neutral panel layout under preference key `ui.workspace.layout.v1` (JSON, versioned).
- **Canvas**: `canvas/CanvasOperations.kt` is the toolkit-neutral model-facing contract. `InMemoryCanvasService` is the current Compose-migration backend; `CanvasPngRenderer` rasterizes figures, `CanvasDocumentCodec` encodes editable `.canvas` JSON (versioned). The default document lives at `<server-data-root>/workspace/canvas/current.canvas` and is auto-saved on every mutation.
- **UI**: `modules/ui/.../ui/` contains the protocol-only Compose shell. There is no `ViewModel` layer; panels receive a `ComposePanelServices` bundle containing only protocol ports and presentation state. The desktop host resolves the server-side `ApplicationPort` and supplies that boundary to the UI. `ComposeSplitWorkspace` lays out panels deterministically (1 = full, 2–4 = stage + right inspector, 5+ = balanced columns, 16 dp gap). `Cmd/Ctrl+1..8` focuses panels, with Skills on 7, `Cmd/Ctrl+K` opens the command palette, `Esc` closes it.
- **Server proxy boundary**: every connection outside the presentation process (provider/network calls, persistence, workspace filesystem, tools, and remote services) is owned by `:application` and exposed through `:protocol` ports. Explicit user submissions, including chat text and selected file imports, travel to the server immediately with the user action. When the server needs other client-owned data, such as diagnostics or granted-directory contents, it must first issue a specific authorized request; the client transfers only the requested data. Never attach unrelated client state to ordinary control or streaming frames. `:ui` must never access those systems directly. `:desktop` may only select and connect to the configured local in-process or remote server endpoint; it must not duplicate server-side adapters or provider access.
- **In-flight indicator**: `InFlightStateHolder` is the UI-owned holder for "agent is waiting on something". Activity and agent lifecycle events arrive through `ActivityPort`; chat and todo progress use protocol callbacks. The header `InFlightIndicator` renders nothing when `totalActive == 0` and shows 1–3 pulsing dots whose period shortens with the number of in-flight activities.

## Patterns & Conventions

- **Long-running work**: the UI-thread prohibition applies equally to network operations and expensive computation, not just database access. Run blocking network/filesystem/port work on `Dispatchers.IO` and CPU-intensive parsing, rendering, or analysis on `Dispatchers.Default`. UI callbacks may launch background work but must never perform it inline or wait synchronously for completion; result publication on `Dispatchers.Main` must remain short.

- **Self-model selection**: `model:selection` (`model_selection`) is available to the main agent
  and explicitly granted sub-agents. It updates the active Conversation selection or only the calling
  sub-agent's persisted override. Caller identity must come from trusted server context. Changes apply
  to subsequent agent requests, never rewrite in-flight requests, and preserve unrelated settings.

- **Threading**: all database reads and writes, network requests, file I/O, and any operation that may take longer than ~1ms must run off the UI thread. This includes indirect database access through protocol ports, provider catalog getters, preferences, and layout services, regardless of how fast the query normally is. Compose composition, `remember` calculations, measurement, placement, drawing, and resize/drag callbacks must never execute database operations or blocking protocol calls. Load data asynchronously through lifecycle-keyed effects or event handlers; move synchronous port calls to `Dispatchers.IO` and publish presentation state on `Dispatchers.Main`. A `suspend` declaration or `LaunchedEffect` alone does not move blocking work off the UI thread. Do not call `block()`, `runBlocking`, or wait for I/O on the UI thread. Refresh presentation snapshots when their authoritative source changes, not on every resize or recomposition. The `onChunk` callback in streaming paths is called from a background dispatcher and must use `withContext(Dispatchers.Main)` for any Compose state writes. Add event-driven regression tests proving that blocked I/O leaves UI progress possible and that resize/recomposition does not trigger extra database reads.
- **Network and long-running work**: the UI-thread prohibition applies to DNS/TLS requests, downloads, provider calls, and all other network operations, as well as expensive parsing, rendering, and computation. Use `Dispatchers.IO` for blocking I/O and `Dispatchers.Default` for CPU-intensive work; publish only short presentation-state updates on `Dispatchers.Main`. An asynchronous API must not hide blocking work on the UI thread.
- **Constructor DI**: required dependencies are direct `private val`/`private var` constructor properties; never reassign them in the class body.
- **Spring-managed beans**: every class that holds state or provides a service must be a Spring `@Component`, `@Service`, or `@Configuration` bean with constructor injection. No `object` singletons, no `lateinit var` for collaborators, no `AppConfig.instance` outside the bootstrap path. Exceptions: pure-Kotlin stateless utilities (`object` with only `const val` or pure functions), per-composition UI holders (`remember { }`), and data class factories.
- **R2DBC transactions**: the runtime transaction manager is reactive. Never put `@Transactional` on a synchronous method; Spring rejects it before executing the method body. Compose reactive store operations with `TransactionalOperator` when a transaction is required, and add a Spring-proxied integration test because direct unit tests do not cover transaction interception.
- **DB-first reads**: history, todos, sub-agents, workspace files, preferences are loaded from DB on demand — no long-lived in-memory caches.
- **Tests**: only modify or delete existing tests when there is a clear reason (changed behavior, removed feature, or test is no longer correct). Every test deletion must be justified; do not drop tests simply because they fail after a change.
- **Markdown 1:1**: pass conversation message text straight to the `multiplatform-markdown-renderer` library (`com.mikepenz.markdown.m3.Markdown`); do not pre-normalize, rewrite, or heuristically transform before parsing. The library uses its own Markdown parser internally.
- **Icon-only actions**: Compose workspace action buttons use icons with descriptive tooltips and accessibility descriptions; do not reintroduce text-only action controls where an existing icon-only pattern applies.
- **No legacy desktop toolkit**: do not add `java.awt` / `javax.swing` / `javafx` / `pdfbox.rendering` / `apple.awt` imports. `desktopApiUsageCheck` will fail the build. Exact `jvmArgs` lines configuring `java.awt.headless` for offscreen tests or native desktop launches are allowed; this does not permit toolkit imports.
- **No AWT-based image I/O**: use `image/RgbaPngEncoder.kt` and `workspace/ImageHeaderReader.kt` instead of `ImageIO` / `BufferedImage`. PDFBox is used only for text extraction; `pdfbox.rendering` is forbidden.
- **API-key handling**: never log, return, or include API keys in tool results or model context. `SettingsTool` reports only "configured / not configured". `AppConfig.exportTo()` strips API keys.
- **Provider key live updates**: non-blank `ollama.api.key` is sent as `Authorization: Bearer <key>` on every request; key changes apply without restart. Base URL changes still require restart.
- **Tool-name guard**: `OllamaPromptFactory` and `OpenAiPromptFactory` emit a system message listing the exact allowed function names for the request, so the model cannot invent variants.
- **File LOC policy**: 300 effective LOC per `.kt` file, 3000 per package. `locAndPackageSizeCheck` blocks on violations; no grandfathering or exceptions are allowed. Split files before they exceed the limit.
- **KDoc required**: document public Kotlin classes, interfaces, objects, and functions with `/** ... */`. Every handwritten Kotlin `data class` also needs a non-blank English class-level KDoc summary, including internal declarations and test sources. Every directly declared property needs its own non-blank description, including private properties and test sources. Use a matching `@property` entry in the class KDoc or KDoc directly above the property. A class summary does not document properties, and property tags do not replace the class summary. Describe the class purpose and each field's meaning; include units, valid ranges, or null semantics where relevant. Detekt checks these requirements through `./gradlew check`; overrides can inherit the contract they implement.
- **No suppressions in production code**: `@Suppress` annotations are allowed only in test sources. Address warnings and static-analysis violations through code or API changes instead.
- **kotlinx.serialization**: data classes passed through `Json.encodeToString` / `decodeFromString` must be annotated `@Serializable`. After `parseToJsonElement()`, navigate with `.jsonObject` / `.jsonArray` / `.jsonPrimitive` extensions.

## Model Context Payload

The model does not receive arbitrary global state. The main agent gets a request-scoped `ChatRequestContext` built in `AgentManager.buildMainRequest(...)` with:

- Stable system policy from `MainSystemPromptComposer`, including durable user preferences from `AppConfig` and recovery rules.
- DB-backed, chronologically projected history with matching native Responses replay. `RequestContextBudgeter` prioritizes the latest user request and up to ten recent final answers, then tool schemas and lower-priority history, within the resolved model window.
- Labelled optional memory/runtime reference snapshots immediately before the latest user turn, not at the start of the reusable history prefix. Interrupted-request presence is runtime data rather than changing system policy.
- Tool-name guard system message from the active provider's prompt factory.
- `enabledTools = agentToolConfigService.mainAgentTools()`.
- Metadata: `sessionId=main`, `agent=main`, optional `requestId`.

Sub-agents get their own `chatHistory + new turn`, `agentId/agentName/agentRole` metadata, and a role-based tool set.

All adapters remain stateless, including Codex CLI/app-server: do not introduce thread reuse, `previous_response_id`, or provider-side conversations as a cache optimization. Sort selected provider tool callbacks by function name without widening their allowlist. Preserve native replay through database-to-context mapping; display text alone cannot preserve encrypted reasoning. See `docs/context-transport.md` for the dated API/framework research and design rationale.

## Use-Case Documentation

Every new user-visible function (toolbar button, panel button, menu action, command-palette action, tool call, autonomous workflow, persisted state change) must create or update a use-case under `docs/usecases/`. Filename pattern: `uc_\\d{7}_[a-z0-9_]+\\.md` (enforced by `useCaseDocumentationCheck`). Each file must include a `## Tool Calls` section before `## Code Entry Points`; write `- None.` when no tool-call path exists. The catalog is packaged into the build and exposed to enabled sub-agents through the `usecases` tool (`list`, `show`, `search`).
- Use `./scripts/next-use-case.sh <description>` to generate the next free filename. The script considers both existing files and deleted files in Git history and will never reuse a number.

## KDoc Example

Public APIs in this repo look like the real `LLMProvider` interface in `agent/LLMProvider.kt`:

```kotlin
/**
 * LLM provider interface for chat, streaming, vision, and embedding capabilities.
 *
 * @see OllamaClient for the local Ollama implementation
 * @see OpenAiClient for the OpenAI-compatible implementation
 */
interface LLMProvider {
    /**
     * Send a chat request with model, tool, and metadata context.
     *
     * @param request Complete request context for the provider
     * @return Complete chat response from the LLM
     * @throws Exception if the request fails or model is unavailable
     */
    suspend fun chat(request: ChatRequestContext): ChatResponse
}
```

## Status

The Compose migration is complete. The current desktop runtime is Compose Multiplatform and the desktop JavaFX/FXML/JHotDraw path has been removed. See `docs/compose-migration-audit.md` for the historical requirement audit and remaining follow-up work.

## Known Bugs

1. `browser` and `search` tools are placeholders that always return "not configured" until a real backend is wired (issues #16, #40).

## Gotchas

- Never use `sleep` in bash commands — use polling with `gh run view --json status` or similar non-blocking approaches instead.

- H2 lock files: if a crashed process leaves the H2 database locked, make sure no Danny process is still running before restarting. Gradle development tasks use the repository-local `data/` override.
- GitHub CLI comment formatting: when posting issue/PR comments with `gh issue comment` / `gh pr comment`, use `--body-file path/to/file.md` (or pipe from stdin) instead of `--body "$(cat <<'EOF' ... EOF)"`. The latter double-escapes newlines and backticks, producing a single unformatted paragraph on GitHub.
- Tool error text comes from `agent/provider/ProviderErrorMessages.kt` (matches `429`/`403`/`401`/`timeout`/`connection refused`); do not embed raw SDK exception messages in tool results.
- `ProviderCatalogService` is the single source of truth for provider/model/variant at runtime; the legacy `AppConfig.ollama*` / `openai*` properties are still loaded but migrated into the catalog on first init.
- Spring AI's `Flux` and R2DBC `Mono`/`Flux` remain Reactor-native inside server modules. Convert to Kotlin `Flow` only at a desktop/client or other external boundary; `:protocol` and `:ui` must remain Reactor-free.

## Documentation Language

All documentation and code comments are in **English**.

## Development Philosophy

Write software you would be happy to use yourself. Intuitive UI/UX, clear code, thoughtful error handling, performance that doesn't frustrate, and features that deliver real value.
