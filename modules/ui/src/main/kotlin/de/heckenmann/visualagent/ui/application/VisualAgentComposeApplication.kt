package de.heckenmann.visualagent.ui.application
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.LayoutSize
import de.heckenmann.visualagent.protocol.LayoutWindowState
import de.heckenmann.visualagent.protocol.SettingsSnapshot
import de.heckenmann.visualagent.ui.agents.*
import de.heckenmann.visualagent.ui.application.*
import de.heckenmann.visualagent.ui.canvas.*
import de.heckenmann.visualagent.ui.components.*
import de.heckenmann.visualagent.ui.conversation.*
import de.heckenmann.visualagent.ui.files.*
import de.heckenmann.visualagent.ui.modal.*
import de.heckenmann.visualagent.ui.settings.*
import de.heckenmann.visualagent.ui.settings.navigation.SettingsNavigationState
import de.heckenmann.visualagent.ui.status.*
import de.heckenmann.visualagent.ui.theme.*
import de.heckenmann.visualagent.ui.todo.*
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.interaction.ComposerEscapeTracking
import de.heckenmann.visualagent.ui.workspace.rail.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Renders the ready workspace using only the transport boundary supplied by the desktop host. */
@Composable
fun VisualAgentComposeApp(
    deps: ComposeApplicationDependencies,
    onCloseApplication: () -> Unit,
    persistedWindows: List<LayoutWindowState>,
    onRunOnboarding: () -> Unit = {},
    layoutPersistence: WorkspaceLayoutPersistenceCoordinator =
        remember(deps.applicationPort.layout) { WorkspaceLayoutPersistenceCoordinator(deps.applicationPort.layout) },
) {
    var windows by remember { mutableStateOf(restoreWorkspaceWindows(defaultWindows(), persistedWindows)) }
    var modal by remember { mutableStateOf<ComposeModal?>(null) }
    var commandPaletteVisible by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(SettingsSnapshot()) }
    var settingsLoaded by remember { mutableStateOf(false) }
    val updateState = remember { mutableStateOf(UpdatePresentationState()) }
    val settingsNavigation = remember { SettingsNavigationState() }
    var providerRevision by remember { mutableStateOf(0) }
    val workspaceFocusRequester = remember { FocusRequester() }
    val composeScope = rememberCoroutineScope()
    val inFlight = rememberInFlightState(deps.applicationPort.activity)
    val conversationPort = rememberClientRuntimeConversationPort(deps)
    val panelServices =
        remember {
            ComposePanelServices(
                settings = deps.applicationPort.settings,
                openSourceLicenses = deps.applicationPort.openSourceLicenses,
                applicationInformation = deps.applicationPort.applicationInformation,
                updates = deps.applicationPort.updates,
                updateState = updateState,
                onUpdateStateChanged = { updateState.value = it },
                mainAgentMemory = deps.applicationPort.mainAgentMemory,
                skills = deps.applicationPort.skills,
                agents = deps.applicationPort.agents,
                providers = deps.applicationPort.providers,
                activity = deps.applicationPort.activity,
                workspaceFiles = deps.applicationPort.workspaceFiles,
                directoryAccess = deps.applicationPort.directoryAccess,
                serverTerminalConsent = deps.applicationPort.serverTerminalConsent,
                certificates = deps.applicationPort.certificates,
                canvas = deps.applicationPort.canvas,
                conversation = conversationPort,
                conversationSuggestions = deps.applicationPort.conversationSuggestions,
                clientImagePort = deps.clientImagePort,
                clientDirectoryAccess = deps.clientDirectoryAccess,
                todos = deps.applicationPort.todos,
                modalRequester = ComposeModalRequester { requested -> modal = requested },
                onSettingsChanged = {
                    composeScope.launch {
                        settings = deps.applicationPort.settings.snapshotAsync()
                        settingsLoaded = true
                    }
                },
                onRunOnboarding = onRunOnboarding,
                inFlight = inFlight,
                lifecycle = deps.applicationPort.lifecycle,
                settingsNavigation = settingsNavigation,
                onOpenSettings = { destination ->
                    settingsNavigation.destination = destination
                    windows = windows.map { if (it.id == "settings") it.copy(visible = true) else it }
                },
            )
        }
    DisposableEffect(deps.applicationPort.settings) {
        val registration =
            deps.applicationPort.settings.addChangeListener { next ->
                composeScope.launch {
                    settings = next
                    settingsLoaded = true
                }
            }
        onDispose { registration.close() }
    }
    LaunchedEffect(deps.applicationPort.settings) {
        settings = deps.applicationPort.settings.snapshotAsync()
        settingsLoaded = true
    }
    DisposableEffect(deps.applicationPort.providers) {
        val registration =
            deps.applicationPort.providers.addChangeListener {
                composeScope.launch { providerRevision += 1 }
            }
        onDispose { registration.close() }
    }
    ComposeAutomaticUpdateCheck(
        settings = settings,
        settingsLoaded = settingsLoaded,
        updates = deps.applicationPort.updates,
        onStateChanged = { updateState.value = it },
    )
    val toggleWindow: (String) -> Unit = { id ->
        windows = toggleWorkspacePanel(windows, id)
    }
    val activateWindow: (String) -> Unit = { id ->
        windows = windows.map { window -> if (window.id == id) window.copy(visible = true) else window }
    }
    val resizeWindow: (String, Int) -> Unit = { id, width ->
        windows =
            windows.map { window ->
                if (window.id == id) window.copy(preferredWidth = width) else window
            }
    }
    val reorderWindows: (List<ComposeWorkspaceWindow>) -> Unit = { visibleOrder ->
        val visibleIds = visibleOrder.map { it.id }.toSet()
        val visiblePanels = visibleOrder.mapNotNull { window -> windows.find { it.id == window.id } }
        val hiddenPanels = windows.filter { it.id !in visibleIds }
        val next = visiblePanels + hiddenPanels
        if (next != windows) {
            windows = next
        }
    }
    val commands = workspaceCommands(windows, activateWindow, onCloseApplication)
    LaunchedEffect(Unit) {
        withFrameNanos { }
        workspaceFocusRequester.requestFocus()
    }
    RegisterAgentStatusCallback(inFlight, deps.applicationPort.activity, deps.applicationPort.todos)
    DisposableEffect(deps.applicationPort.layout) {
        val handle =
            deps.applicationPort.layout.addWindowStateListener { states ->
                composeScope.launch {
                    windows = restoreWorkspaceWindows(windows, states)
                }
            }
        onDispose { handle.close() }
    }

    val darkTheme = isSystemInDarkTheme(settings.uiThemeMode)
    ApplyVisualAgentUiScale(settings.uiScalePercent) {
        VisualAgentTheme(darkTheme, settings.fontSize) {
            WorkspaceArtifactNavigation(activateWindow, darkTheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    ComposerEscapeTracking(Modifier.fillMaxSize()) {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val stage =
                                LayoutSize(
                                    width = maxWidth.value.toDouble(),
                                    height = maxHeight.value.toDouble(),
                                )
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .testTag("workspace-shell")
                                        .focusRequester(workspaceFocusRequester)
                                        .onPreviewKeyEvent { event ->
                                            when {
                                                event.isCommandPaletteShortcut() -> {
                                                    commandPaletteVisible = true
                                                    true
                                                }
                                                event.workspaceShortcutDigit() != null -> {
                                                    panelIdForShortcutDigit(event.workspaceShortcutDigit()!!)?.let(toggleWindow)
                                                    true
                                                }
                                                else -> false
                                            }
                                        }.focusable(),
                            ) {
                                ComposeRail(
                                    windows = windows,
                                    onToggleWindow = toggleWindow,
                                    onReorderWindows = reorderWindows,
                                    onPanelWidthChanged = resizeWindow,
                                    showPanelLabels = settings.showPanelLabels,
                                    workAreaWidth = stage.width.dp,
                                    onTogglePanelLabels = {
                                        if (settingsLoaded) {
                                            val next = settings.copy(showPanelLabels = !settings.showPanelLabels)
                                            settings = next
                                            composeScope.launch {
                                                withContext(Dispatchers.IO) { deps.applicationPort.settings.save(next) }
                                            }
                                        }
                                    },
                                    onCloseApplication = onCloseApplication,
                                    modalRequester = panelServices.modalRequester,
                                )
                                BoxWithConstraints(
                                    modifier =
                                        Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .testTag("workspace-content-slot")
                                            .padding(14.dp),
                                ) {
                                    val viewport =
                                        ComposeWorkspaceViewport(
                                            width = maxWidth.value.roundToInt(),
                                            height = maxHeight.value.roundToInt(),
                                        )
                                    val minPanelWidth = ComposeWorkspaceWindowBounds.MIN_WIDTH
                                    val workspaceStates = windows.mapIndexed { index, window -> window.toLayoutWindowState(index) }
                                    WorkspaceLayoutEffects(
                                        port = deps.applicationPort.layout,
                                        stage = stage,
                                        desktop = LayoutSize(width = viewport.width.toDouble(), height = viewport.height.toDouble()),
                                        windows = workspaceStates,
                                        coordinator = layoutPersistence,
                                    )
                                    val capabilityWarnings =
                                        rememberModelCapabilityWarnings(
                                            panelServices.providers,
                                            settings.contextLength,
                                            providerRevision,
                                            settings.providerId,
                                            settings.modelId,
                                        )
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        ComposeWorkspaceHeader(
                                            inFlight = inFlight.state.value,
                                            capabilityWarnings = capabilityWarnings,
                                            onStopAll = {
                                                composeScope.launch {
                                                    deps.applicationPort.cancelActiveWork()
                                                }
                                            },
                                        )
                                        ComposeSplitWorkspace(
                                            windows = windows,
                                            panelServices = panelServices,
                                            onToggleWindow = toggleWindow,
                                            onReorderWindows = reorderWindows,
                                            onResizeWindow = resizeWindow,
                                            minPanelWidth = minPanelWidth,
                                            viewport = viewport,
                                            autoRevealWorkspacePanels = settings.autoRevealWorkspacePanels,
                                            workspaceEdgeScrollingEnabled = settings.workspaceEdgeScrollingEnabled,
                                            modifier =
                                                Modifier
                                                    .weight(1f)
                                                    .fillMaxWidth()
                                                    .padding(top = 12.dp),
                                        )
                                    }
                                }
                            }
                        }
                        ComposeModalHost(modal = modal, onDismiss = { modal = null })
                        ComposeCommandPaletteHost(
                            visible = commandPaletteVisible,
                            commands = commands,
                            onDismiss = { commandPaletteVisible = false },
                        )
                    }
                }
            }
        }
    }
}
