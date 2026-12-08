package de.heckenmann.visualagent.ui.settings.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.SettingsSection
import de.heckenmann.visualagent.ui.application.ComposePanelServices
import de.heckenmann.visualagent.ui.components.HorizontalScrollViewport
import de.heckenmann.visualagent.ui.components.NavigationTab
import de.heckenmann.visualagent.ui.components.ScrollableColumn
import de.heckenmann.visualagent.ui.settings.TaskModelSettingsPanel
import de.heckenmann.visualagent.ui.settings.TaskModelSettingsState
import de.heckenmann.visualagent.ui.settings.agent.AgentSettingsPage
import de.heckenmann.visualagent.ui.settings.agent.MainAgentMemoryDraft
import de.heckenmann.visualagent.ui.settings.agent.TerminalAccessPage
import de.heckenmann.visualagent.ui.settings.certificates.CertificatesPanel
import de.heckenmann.visualagent.ui.settings.providers.ProviderManagementPanel
import de.heckenmann.visualagent.ui.settings.providers.ProviderManagementState
import de.heckenmann.visualagent.ui.settings.settingsPanel

/** Gives global configuration stable, discoverable destinations without another workspace panel. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsWorkspacePanel(services: ComposePanelServices) {
    val navigation = services.settingsNavigation
    val pages = remember(services.settings) { SettingsDestination.entries.associateWith { SettingsPageDraft() } }
    val providers = remember(services.providers) { ProviderManagementState() }
    val taskModels = remember(services.providers) { TaskModelSettingsState() }
    val memory = remember(services.mainAgentMemory) { MainAgentMemoryDraft() }
    Column(Modifier.fillMaxSize()) {
        val tabScrollState = rememberScrollState()
        HorizontalScrollViewport(tabScrollState, "Settings tabs scrollbar") {
            PrimaryScrollableTabRow(
                scrollState = tabScrollState,
                selectedTabIndex = navigation.destination.ordinal,
                edgePadding = 0.dp,
            ) {
                SettingsDestination.entries.forEach { destination ->
                    NavigationTab(
                        selected = destination == navigation.destination,
                        onClick = { navigation.destination = destination },
                        label = destination.label,
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when (navigation.destination) {
                SettingsDestination.TASK_MODELS -> TaskModelSettingsPanel(services.providers, taskModels)
                SettingsDestination.PROVIDERS ->
                    ProviderManagementPanel(
                        services.settings,
                        services.providers,
                        providers,
                        onSaved = services.onSettingsChanged,
                        onRunOnboarding = services.onRunOnboarding,
                    )
                SettingsDestination.AGENT ->
                    AgentSettingsPage(
                        services.settings,
                        services.mainAgentMemory,
                        pages.getValue(SettingsDestination.AGENT),
                        memoryDraft = memory,
                        agents = services.agents,
                        onSaved = services.onSettingsChanged,
                    )
                SettingsDestination.TERMINAL_ACCESS ->
                    ScrollableColumn("Terminal access scrollbar") {
                        TerminalAccessPage(services.serverTerminalConsent, services.modalRequester)
                    }
                SettingsDestination.CERTIFICATES -> CertificatesPanel(services.certificates, services.modalRequester)
                else ->
                    settingsPanel(
                        settingsPort = services.settings,
                        onSettingsChanged = services.onSettingsChanged,
                        updatePort = services.updates,
                        updateState = services.updateState.value,
                        onUpdateStateChanged = services.onUpdateStateChanged,
                        section =
                            if (navigation.destination ==
                                SettingsDestination.UPDATES
                            ) {
                                SettingsSection.UPDATES
                            } else {
                                SettingsSection.APPEARANCE
                            },
                        state = pages.getValue(navigation.destination),
                    )
            }
        }
    }
}
