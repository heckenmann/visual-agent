# UC-0000001: Start Desktop Application

## Goal

Start Visual Agent as a Compose Multiplatform desktop application with an immediate splash screen, a server session, persisted settings, database-backed stores, and the main workspace window available to the user.

## Primary Actor

Desktop user.

## Preconditions

- Java 21 or newer is available.
- Application dependencies are present.
- The desktop can read or create its client-local bootstrap/configuration directory.
- The selected server can read or create its own server data directory and H2 database.
- For a release package, the user runs a supported native build: macOS (Apple Silicon or Intel), Windows x64, or Linux x86_64 (DEB, RPM, or AppImage).
- For the platform-specific executable JAR, Java 24 is available on the matching operating system.

## Main Flow

1. The user starts the application.
2. The Compose Multiplatform launcher creates a dedicated, centered, frameless splash window and shows startup status.
3. The desktop host loads client-local Visual Agent server bookmarks before contacting any server.
4. The desktop host resolves the selected endpoint without resolving or transmitting a server database path.
5. With no remote endpoint, it starts the local Spring Boot server in the same JVM; with a remote endpoint, it performs a TLS gRPC handshake and never falls back to local startup.
6. The server resolves its own data root, then initializes configuration, persistence, activity, and protocol port adapters.
7. The server creates the default managed workspace directory below its own data root.
8. The desktop host resolves the protocol application port and loads the initial workspace snapshot through the server boundary.
9. UI panels are wired, the splash window is disposed, and a separate main application window is created.

For release smoke tests only, the opt-in system property `visualagent.startup.auto-start-local=true` requests the same local-start action as the splash button. Automatic onboarding is hidden without changing its persisted status. After the server connection, initial layout, and onboarding state are loaded and the main window has been composed with restored geometry, the desktop host emits `VISUAL_AGENT_DESKTOP_READY`. Normal launches do not auto-start or emit this smoke marker.

The desktop host logs UI exception and responsiveness diagnostics separately from server readiness. It observes the splash, automatic onboarding when shown, and the first main window. Startup and smoke signals leave visual integrity unknown. See [desktop rendering diagnostics](../desktop-rendering-diagnostics.md) for the opt-in capture check and reproduction steps.

## Result

The user sees the Visual Agent main window and can interact with chat, session settings, todos, sub-agents, files, and canvas panels.

## Tool Calls

- None.

## Code Entry Points

- `de.heckenmann.visualagent.desktop.DesktopMain`
- `de.heckenmann.visualagent.VisualAgentApplicationKt` (server-only entry point)
- `de.heckenmann.visualagent.VisualAgentApplication`
- `de.heckenmann.visualagent.desktop.ComposeStartupHost`
- `de.heckenmann.visualagent.desktop.LocalApplicationConnection`
- `de.heckenmann.visualagent.ui.application.VisualAgentComposeApp`

## Acceptance Criteria

- Starting via the desktop host opens a splash screen before the main window.
- The splash and main application are distinct native window instances; the splash has no frame and never owns main-window geometry.
- Local startup does not open a TCP listener unless a remote server port is explicitly configured.
- A configured remote endpoint is never silently replaced by a local server.
- A protocol incompatibility or server failure is shown as a safe startup error with an explicit retry action.
- The main workspace is created only after the local or remote readiness handshake and initial layout snapshot succeed.
- A startup failure keeps only the actionable splash window open; retry does not create a main window prematurely.
- Closing either window requests shutdown at most once and releases the server session without orphaned resources.
- Startup does not lose persisted runtime state.
- Local startup creates the managed workspace root alongside the default server data before the main workspace is shown.
- Automated release smoke can opt into local startup and observe readiness without changing normal interactive startup behavior.
- Client bootstrap configuration remains client-owned and server runtime data remains server-owned, including when both run in one JVM.
- The UI never opens H2 or receives a server filesystem path; server-owned settings are accessed through protocol ports after readiness.
- The portable Linux AppImage starts without installation and provides the same Visual Agent desktop window as the DEB and RPM packages.
- The matching executable JAR starts with `java -jar` on its target platform and Java 24.
- Native packaging uses the same Java 24 toolchain as compilation and tests, regardless of the JVM running Gradle. The bundled runtime, `keytool`, and installer `jpackage` tools come from that toolchain; package verification checks the runtime's declared Java version.
- The splash, workspace header, native windows, and packaged launchers display the F2 Facette identity from the existing icon resources; see `docs/branding.md` for the SVG source and automatically generated Gradle assets.
- The splash and workspace header keep their logical logo size and render the canonical artwork at 100%, 150%, and 200% display scales without resampling a fixed bitmap.
- The Gradle desktop run task can resolve native icon locations during configuration before branding generation runs. Its native application dependency generates the actual assets before launch; package CI also verifies the run task graph with `:desktop:run --dry-run`.
