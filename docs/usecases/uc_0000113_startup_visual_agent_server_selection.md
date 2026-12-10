# UC-0000113: Start the desktop runtime

## Goal

Start one interactive desktop application without asking the user to select a Visual Agent server. The splash remains responsive through local startup, errors and retry.

## Main Flow

1. Compose opens a splash with startup status and an accessible Close Visual Agent action.
2. The desktop host starts the bundled Spring runtime automatically in the same process, without opening a Visual Agent TCP listener.
3. The host checks readiness over in-process gRPC, then loads layout, settings and onboarding state through the gRPC client.
4. Once ready, the desktop opens onboarding or the workspace as appropriate.

## Alternatives

- If an explicit legacy remote-endpoint setting is present, show a clear error without dialing it or automatically switching profiles.
- If the previous selection was remote, keep the old bookmark and explain that its data remains on the former server. Do not boot or create the local workspace until the user explicitly chooses **Open local workspace**. Only the selected profile changes; endpoints and remote data are not removed.
- Invalid bookmark configuration blocks startup with a safe error instead of silently choosing another workspace.
- If startup fails, show a safe message and provide Retry and Close Visual Agent. Closing uses the normal lifecycle cleanup.

## Acceptance Criteria

- A normal desktop launch starts without a local/remote choice or an extra click.
- Progress, retry, and close remain accessible. The workspace never opens before readiness.
- The in-process gRPC handshake and subsequent presentation operations use the local channel. Outbound LLM provider configuration stays separate.
- Startup initially follows system appearance and switches to the saved theme once loaded. Invalid or missing images do not block startup.

## Background Assets and Dependency Decision

Splash and onboarding share the same 880 x 600 dp initial window dimensions and
the same paired 1519 x 1035 PNG resources. The generated light asset was normalized
by cropping one extra pixel of height to match the dark asset. Both resources use
Git LFS through the repository's existing PNG rule.

Use the existing Compose resources and `Image` APIs, not an additional image
loader. Library research on klibs.io and the official
[Compose resource documentation](https://kotlinlang.org/docs/multiplatform/compose-multiplatform-resources-usage.html)
confirmed that packaged byte loading and decoding are already supported.
The resource paths and safe loader live in `ComposeStartupBackground.kt`;
foreground sizing is independent of the background's intrinsic dimensions.

## Tool Calls

- None. The readiness check uses internal gRPC, not a model tool.

## Code Entry Points

- `de.heckenmann.visualagent.desktop.ComposeStartupHost`
