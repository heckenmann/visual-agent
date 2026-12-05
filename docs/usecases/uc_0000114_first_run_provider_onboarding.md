# UC-0000114: Complete first-run provider onboarding

## Goal

Explain Visual Agent's core concepts, configure an LLM provider/model, and offer optional
sub-agent creation and sandboxed server terminal access after the desktop client connects.

## Primary Actors

- User
- Connected Visual Agent server

## Preconditions

- A Visual Agent server protocol connection is ready.
- The server-owned onboarding state is `NOT_STARTED`.

## Main Flow

1. The desktop reads onboarding state from the connected server.
2. One welcome page briefly explains the Main Agent, specialized Sub-agents, and durable Todos.
3. If the server already has enabled provider profiles, the user selects one. If the catalog is empty, the wizard offers **Add provider** and keeps the new profile in a staged, non-persistent draft while the server discovers structured model metadata.
4. The user may refresh model discovery without persisting the draft, filters by model name or ID if needed, then selects a model and reviews the safe provider summary.
5. The server validates the exact provider/model selection.
6. After successful validation the server saves and activates the provider selection.
7. The wizard displays all existing persisted sub-agents from this server and a prefilled example request for a Researcher.
8. The wizard checks that the selected model supports tool calling and that `agent:list` and `agent:create` are enabled by the Main Agent tool settings. If the model is incompatible, the user may return to model selection. If required tools are disabled, the wizard explains the setting to change. The user may skip the optional step, including when the server cannot load its availability after saving the provider.
9. When creation is available, the user may edit the request and ask the configured Main Agent to create a sub-agent through its normal tool execution flow. It uses direct function definitions when they fit the context budget, or the existing `tool_help` fallback when enabled.
10. The wizard refreshes the persisted sub-agent list after the model request and reports when that request finishes without a successful creation tool call.
11. The user continues from the optional sub-agent step or skips it and reaches **Terminal Access**. On a supported server, the user may enable the sandboxed terminal by accepting its risks in the [terminal consent flow](uc_0000021_execute_terminal_tool.md).
12. The user selects **Finish** or **Skip terminal access**. The server marks onboarding completed, and the desktop opens the workspace.

When a wizard step exceeds the available height, its fields and messages scroll with a visible scrollbar.
Long provider, model and sub-agent lists have their own bounded scroll area. Back and Continue stay
in the wizard footer, where actions wrap at narrow widths and scroll separately in very short windows.

## Alternative Flow

### Provider uses a private CA

1. If discovery or validation fails because the issuer is untrusted, the wizard opens **Review server certificates**. The server fetches public certificates from the configured HTTPS endpoint without using provider credentials.
2. The review lists the server certificate and the intermediate CAs and root CA that the endpoint presents. Each entry shows its SHA-256 fingerprint. An eligible root CA is recommended and preselected when available. The user compares the fingerprints with a trusted source and may select any combination before confirming **Import selected certificates**.
3. The connected Visual Agent server verifies that the chain still matches the review and that TLS succeeds for the endpoint hostname with the selected trust. A CA-only selection must validate the chain through a selected CA. It saves the selection in its managed trust store (UC-0000132). A server certificate is trusted only for the reviewed hostname and port. Imported CAs apply to outbound TLS on the server.
4. **Import CA certificate** also accepts one public X.509 CA from a trusted PEM file or pasted text, including when the server omits the root CA.
5. The wizard keeps the staged provider and credentials and refreshes model discovery after a successful import in the model step. The user can then retry validation with the updated trust.

### Skip setup

1. The user chooses **Skip setup**.
2. The server stores `DISMISSED` without changing provider configuration.
3. The desktop opens the workspace.

## Manual Re-run

1. The user selects **Run onboarding again** in **Settings > Providers**.
2. The wizard loads a safe draft from the currently connected Visual Agent server.
3. Before saving, the user may select **Cancel**, close the window, or press `Esc` to discard the draft without changing onboarding state or provider configuration.
4. Saving the provider advances through the optional sub-agent and Terminal Access steps. Finishing the Terminal Access step or skipping it stores `COMPLETED`.

## Result

The selected Visual Agent server owns onboarding state, provider configuration, conversation request,
and persisted sub-agents; the desktop never reads existing credentials.

## Tool Calls

- `agent:list`: the Main Agent inspects existing sub-agents before deciding whether another is needed.
- `agent:create`: the Main Agent creates the requested sub-agent when no suitable existing agent exists.

## Code Entry Points

- `de.heckenmann.visualagent.protocol.OnboardingPort`
- `de.heckenmann.visualagent.server.SpringOnboardingPort`
- `de.heckenmann.visualagent.server.OnboardingAgentService`
- `de.heckenmann.visualagent.ui.onboarding.ComposeOnboardingWizard`
- `de.heckenmann.visualagent.ui.onboarding.OnboardingAgentStep`

## Acceptance Criteria

- Onboarding begins only after the Visual Agent server connection is ready.
- Onboarding shares the splash screen's initial 880 x 600 dp dimensions and
  decorative background resources. The connected server's theme selection
  determines the light/dark variant; System follows the OS appearance.
- The fixed 880 x 600 dp setup window keeps step instructions, validation feedback,
  and navigation visible. Provider, model, and existing sub-agent lists scroll
  independently when needed. The provider editor replaces the profile list while open.
- Reopening onboarding refreshes theme settings from the server asynchronously.
- Missing or malformed background assets do not interrupt the wizard; theme
  colors provide the fallback and all foreground/contrast treatments.
- Provider views expose credential presence but not credential values.
- A fresh server database has no provider profiles; showing or skipping onboarding does not create any.
- Adding a profile, discovering models, and validating a draft do not persist it. Finishing a valid draft saves only that profile; discarding it leaves the catalog empty across restart.
- ChatGPT sign-in for a draft uses a temporary server registration for model discovery and validation. The registration is stored with the provider only when setup saves the profile, and expires after 15 minutes if unused.
- Existing installations keep their saved legacy provider configuration when it is migrated into the provider catalog.
- Skip changes only the server-owned onboarding state.
- Manual cancellation does not change the server-owned onboarding state.
- Settings > Providers can open the manual onboarding flow for the current server.
- Provider/model validation occurs in the connected Visual Agent server environment.
- CA import is available before provider discovery and validation. After a trust error, the user can import the CA and retry in the same wizard, preserving the provider draft. Hostname mismatches continue to fail.
- Model discovery preserves provider-supplied metadata when available and can be refreshed without saving configuration.
- Existing sub-agents are shown before the optional creation request.
- The Researcher example is editable and is sent through the normal Main Agent conversation path.
- The optional sub-agent step explains when tool calling or required globally enabled tools are unavailable and remains skippable.
- A model reply that does not create a sub-agent is reported, and the persisted agent list is refreshed after each request.
- Sub-agent setup can be skipped without undoing the configured provider and model.
- Terminal Access is optional. The shared confirmation dialog scrolls long directory lists, keeps its actions visible, and handles Escape without closing onboarding or granting consent.
- No onboarding code creates a sub-agent directly; model-owned creation remains an explicit `agent:create` action.

## Dependency Decision

No new library is used. A klibs.io search was unavailable from the development environment, and a GitHub search found no maintained
Compose Multiplatform onboarding-wizard library matching this flow. The implementation therefore extends the existing Compose wizard,
protocol boundary, and Main Agent tool flow without introducing another dependency or security boundary.
The temporary OAuth registration reuses the protected credential store's existing lifecycle and locking. A general-purpose cache such as Caffeine would only supply expiration and would still need the profile-bound promotion and rollback logic.
