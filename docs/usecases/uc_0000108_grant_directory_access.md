# UC-0000108: Grant directory access

## Goal

Let a user explicitly approve an additional local directory with a persistent, least-privilege access mode.

## Primary Actors

- User
- Desktop client
- Application server

## Preconditions

- The selected filesystem owner can resolve and read the proposed directory.

## Main Flow

1. The user opens **Directory access** and chooses **Browse local directories**.
2. The embedded runtime validates folder selections through the existing paged picker. The desktop does not offer a remote host.
3. The filesystem owner rejects missing, relative, unreadable, non-directory, duplicate, traversal, symlink-escaping, Visual-Agent-data, Visual-Agent-configuration, and ancestor roots.
4. The user supplies a display name and chooses **Read only** or **Read and write**.
5. The runtime persists an opaque grant ID, validated canonical root, and mode. Existing local grants retain their IDs and modes. Legacy client grants with no retained root remain unavailable until the user expressly reselects the directory. Explicit reselection retains the approved canonical path on the same desktop while preserving the original ID, mode and client-only access; it does not grant terminal access.
6. The panel shows its origin, access mode, display name, and current availability without exposing a native root path.
7. The user may explicitly save a new name or mode and may revoke access through a confirmation modal.
8. When a client grant becomes unavailable after reconnect or restart, the card offers **Reconnect directory**. The owning desktop persists the explicitly selected local root for the existing grant ID and validates it on subsequent restarts. It never recreates a missing folder or follows a replacement root symlink.

## Result

Only the persisted validated root or the live client capability is available to grant-aware operations; revocation affects all future authorization checks immediately. The model cannot create, change, reconnect, or revoke a grant.

A server-owned grant can serve as the working context for an enabled [sandboxed terminal](uc_0000021_execute_terminal_tool.md). The user confirms server terminal consent separately in the desktop UI. Before changing the mode of a server grant or revoking it, the application stops active terminal executions that use that grant.

## Tool Calls

- None. Grant creation, changes, and revocation are direct-user protocol actions and are never exposed to a model.

## Code Entry Points

- `de.heckenmann.visualagent.workspace.DirectoryGrantService`
- `de.heckenmann.visualagent.server.SpringDirectoryGrantAdministrationPort`
- `de.heckenmann.visualagent.ui.directories.DirectoryAccessPanel`

## Design Decision

FileKit supplies the existing native client directory picker. Java NIO supplies server-side canonical path, symlink, containment, and bounded stream primitives, while the R2DBC store and versioned schema runner supply transactional persistence. Adding a general filesystem library would broaden the dependency and attack surfaces without improving the required owner-side authorization checks.
