package de.heckenmann.visualagent.ui.workspace

import androidx.compose.runtime.Composable
import de.heckenmann.visualagent.ui.agents.*
import de.heckenmann.visualagent.ui.application.*
import de.heckenmann.visualagent.ui.canvas.*
import de.heckenmann.visualagent.ui.components.*
import de.heckenmann.visualagent.ui.conversation.*
import de.heckenmann.visualagent.ui.conversation.models.ConversationWorkspacePanel
import de.heckenmann.visualagent.ui.directories.DirectoryAccessPanel
import de.heckenmann.visualagent.ui.files.*
import de.heckenmann.visualagent.ui.info.AboutPanel
import de.heckenmann.visualagent.ui.modal.*
import de.heckenmann.visualagent.ui.settings.*
import de.heckenmann.visualagent.ui.settings.navigation.SettingsWorkspacePanel
import de.heckenmann.visualagent.ui.skills.SkillsPanel
import de.heckenmann.visualagent.ui.status.*
import de.heckenmann.visualagent.ui.todo.*
import de.heckenmann.visualagent.ui.workspace.*

/**
 * Selects and renders the body for a workspace panel.
 *
 * @param window Panel descriptor
 * @param panelServices Services required by the panel body
 */
@Composable
internal fun WindowBody(
    window: ComposeWorkspaceWindow,
    panelServices: ComposePanelServices,
    canvasWorkspace: CanvasWorkspace,
) {
    when (window.id) {
        "chat" ->
            ConversationWorkspacePanel(panelServices)
        "todos" ->
            TodoPanel(
                todoPort = panelServices.todos,
                modalRequester = panelServices.modalRequester,
                lifecycle = panelServices.lifecycle,
            )
        "files" ->
            FilesPanel(
                workspaceFileService = panelServices.workspaceFiles,
                canvasOperations = panelServices.canvas,
                modalRequester = panelServices.modalRequester,
                activityPort = panelServices.activity,
                canvasWorkspace = canvasWorkspace,
            )
        "agents" ->
            SubAgentsPanel(
                agentPort = panelServices.agents,
                providerPort = panelServices.providers,
                modalRequester = panelServices.modalRequester,
                activityPort = panelServices.activity,
                todoPort = panelServices.todos,
            )
        "settings" ->
            SettingsWorkspacePanel(panelServices)
        "skills" ->
            SkillsPanel(
                skillPort = panelServices.skills,
                activityPort = panelServices.activity,
                modalRequester = panelServices.modalRequester,
            )
        "canvas" ->
            CanvasPanel(
                canvasOperations = panelServices.canvas,
                workspaceFileService = panelServices.workspaceFiles,
                modalRequester = panelServices.modalRequester,
                activityPort = panelServices.activity,
                session = canvasWorkspace.session,
                openFiles = canvasWorkspace.openFiles,
            )
        "directories" ->
            DirectoryAccessPanel(
                directoryAccess = panelServices.directoryAccess,
                clientDirectoryAccess = panelServices.clientDirectoryAccess,
                modalRequester = panelServices.modalRequester,
            )
        "about" -> AboutPanel(panelServices.applicationInformation, panelServices.openSourceLicenses)
    }
}
