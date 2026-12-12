package de.heckenmann.visualagent.ui.application
import de.heckenmann.visualagent.ui.agents.*
import de.heckenmann.visualagent.ui.application.*
import de.heckenmann.visualagent.ui.canvas.*
import de.heckenmann.visualagent.ui.components.*
import de.heckenmann.visualagent.ui.conversation.*
import de.heckenmann.visualagent.ui.files.*
import de.heckenmann.visualagent.ui.modal.*
import de.heckenmann.visualagent.ui.settings.*
import de.heckenmann.visualagent.ui.status.*
import de.heckenmann.visualagent.ui.todo.*
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.rail.*

internal fun defaultWindows(): List<ComposeWorkspaceWindow> =
    workspacePanelShortcutIds.map { id ->
        when (id) {
            "chat" ->
                ComposeWorkspaceWindow(
                    id = "chat",
                    icon = "C",
                    title = "Conversation",
                    subtitle = "Main agent conversation and history",
                    bounds = ComposeWorkspaceWindowBounds(x = 24, y = 92, width = 520, height = 460),
                )
            "todos" ->
                ComposeWorkspaceWindow(
                    id = "todos",
                    icon = "T",
                    title = "Todos",
                    subtitle = "DB-backed task management",
                    bounds = ComposeWorkspaceWindowBounds(x = 570, y = 92, width = 420, height = 420),
                )
            "files" ->
                ComposeWorkspaceWindow(
                    id = "files",
                    icon = "F",
                    title = "Files",
                    subtitle = "Workspace import, sync, rename, delete",
                    bounds = ComposeWorkspaceWindowBounds(x = 120, y = 570, width = 540, height = 340),
                    visible = false,
                )
            "agents" ->
                ComposeWorkspaceWindow(
                    id = "agents",
                    icon = "A",
                    title = "Subagents",
                    subtitle = "Worker creation and live job counts",
                    bounds = ComposeWorkspaceWindowBounds(x = 690, y = 540, width = 460, height = 350),
                    visible = false,
                )
            "settings" ->
                ComposeWorkspaceWindow(
                    id = "settings",
                    icon = "S",
                    title = "Settings",
                    subtitle = "Provider, model, theme, font size",
                    bounds = ComposeWorkspaceWindowBounds(x = 760, y = 140, width = 420, height = 360),
                    visible = false,
                )
            "skills" ->
                ComposeWorkspaceWindow(
                    id = "skills",
                    icon = "K",
                    title = "Skills",
                    subtitle = "Searchable reusable Markdown knowledge",
                    bounds = ComposeWorkspaceWindowBounds(x = 280, y = 160, width = 620, height = 520),
                    visible = false,
                )
            "canvas" ->
                ComposeWorkspaceWindow(
                    id = "canvas",
                    icon = "D",
                    title = "Canvas",
                    subtitle = "Structured drawing and capture",
                    bounds = ComposeWorkspaceWindowBounds(x = 260, y = 170, width = 620, height = 460),
                    visible = false,
                )
            "directories" ->
                ComposeWorkspaceWindow(
                    id = "directories",
                    icon = "R",
                    title = "Directory access",
                    subtitle = "Explicit server and client filesystem grants",
                    bounds = ComposeWorkspaceWindowBounds(x = 300, y = 180, width = 520, height = 520),
                    visible = false,
                )
            else -> error("Unsupported workspace panel id: $id")
        }
    } +
        ComposeWorkspaceWindow(
            id = "about",
            icon = "I",
            title = "About",
            subtitle = "Visual Agent project information and open-source licenses",
            bounds = ComposeWorkspaceWindowBounds(x = 300, y = 180, width = 620, height = 520),
            visible = false,
        )
