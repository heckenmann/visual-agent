package de.heckenmann.visualagent.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.application
import de.heckenmann.visualagent.AppIdentity
import de.heckenmann.visualagent.protocol.LayoutPosition
import de.heckenmann.visualagent.protocol.LayoutSize
import de.heckenmann.visualagent.protocol.LayoutWindowState
import de.heckenmann.visualagent.protocol.OnboardingState
import de.heckenmann.visualagent.protocol.ThemeMode
import de.heckenmann.visualagent.protocol.WorkspaceLayoutSnapshot
import de.heckenmann.visualagent.ui.application.ComposeApplicationDependencies
import de.heckenmann.visualagent.ui.application.StartupStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory

private val logger = LoggerFactory.getLogger("de.heckenmann.visualagent.desktop.ComposeStartupHost")

/** Starts Compose before the local Spring server and keeps the splash responsive during startup. */
fun runVisualAgentComposeApplication() {
    AppIdentity.configureProcessProperties()
    val shutdownCoordinator = DesktopShutdownCoordinator()
    val renderLog = StartupRenderLog()
    try {
        application(exitProcessOnExit = false) {
            CompositionLocalProvider(LocalStartupRenderLog provides renderLog) {
                ComposeStartupHost(::exitApplication, shutdownCoordinator)
            }
        }
    } catch (failure: Throwable) {
        renderLog.nativeFailure(failure)
        throw failure
    } finally {
        renderLog.close()
        shutdownCoordinator.awaitResourceCleanup()
    }
}

@Composable
private fun ComposeStartupHost(
    exitApplication: () -> Unit,
    shutdownCoordinator: DesktopShutdownCoordinator,
) {
    val renderLog = LocalStartupRenderLog.current
    var startupAttempt by remember { mutableStateOf(0) }
    var startupStatus by remember { mutableStateOf(StartupStatus.initial()) }
    val runtime = remember { DesktopRuntimeBootstrap() }
    val legacyProfile = remember { DesktopLegacyProfileGate(DesktopServerBookmarkStore()) }
    var legacyConfirmation by remember { mutableStateOf<LegacyProfileDecision.ConfirmLocal?>(null) }
    var confirmingLocal by remember { mutableStateOf(false) }
    var dependencies by remember { mutableStateOf<ComposeApplicationDependencies?>(null) }
    var persistedLayout by remember { mutableStateOf<WorkspaceLayoutSnapshot?>(null) }
    var persistedWindows by remember { mutableStateOf<List<LayoutWindowState>>(emptyList()) }
    var onboardingState by remember { mutableStateOf<OnboardingState?>(null) }
    var manualOnboardingRequested by remember { mutableStateOf(false) }
    var mainWindowStarted by remember { mutableStateOf(false) }
    var startupThemeMode by remember { mutableStateOf(ThemeMode.SYSTEM) }
    val composeScope = rememberCoroutineScope()

    LaunchedEffect(startupAttempt) {
        startupStatus = StartupStatus.startingServer()
        legacyConfirmation = null
        dependencies = null
        persistedLayout = null
        onboardingState = null
        try {
            val legacyDecision =
                withContext(Dispatchers.IO) {
                    legacyProfile.inspect(System.getProperty(DesktopServerEndpointSelector.REMOTE_ENDPOINT_PROPERTY))
                }
            when (legacyDecision) {
                LegacyProfileDecision.Local -> Unit
                is LegacyProfileDecision.Blocked -> {
                    startupStatus = StartupStatus.failed(legacyDecision.message)
                    return@LaunchedEffect
                }
                is LegacyProfileDecision.ConfirmLocal -> {
                    legacyConfirmation = legacyDecision
                    startupStatus =
                        StartupStatus.failed(
                            "Your previous Visual Agent workspace was remote. Its data stays on that server. " +
                                "Continue only if you want to open this computer's separate local workspace.",
                        )
                    return@LaunchedEffect
                }
            }
            val session =
                runInterruptible(Dispatchers.IO) {
                    runtime.stop()
                    runtime.start()
                }
            startupStatus = StartupStatus.handshaking()
            withContext(Dispatchers.IO) { session.connection.awaitReady() }
            startupStatus = StartupStatus.loadingRuntime()
            val loadedDependencies = withContext(Dispatchers.IO) { session.loadDependencies() }
            val applicationPort = loadedDependencies.applicationPort
            val loadedLayout = withContext(Dispatchers.IO) { applicationPort.layout.report() }
            startupThemeMode = withContext(Dispatchers.IO) { applicationPort.settings.snapshot().uiThemeMode }
            dependencies = loadedDependencies
            persistedLayout = loadedLayout
            persistedWindows = loadedLayout.windows
            onboardingState = withContext(Dispatchers.IO) { applicationPort.onboarding.state() }
            renderLog.report("Desktop startup server readiness: ready")
            startupStatus = StartupStatus.ready()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val migrationFailure = failure.databaseMigrationFailure()
            if (migrationFailure == null) {
                logger.error("Could not start the desktop application", failure)
            } else {
                logger.error(
                    "Database migration failed: reason={}, backup={}, causeType={}",
                    migrationFailure.kind,
                    migrationFailure.backupDirectory,
                    migrationFailure.cause?.javaClass?.simpleName,
                )
            }
            withContext(Dispatchers.IO + NonCancellable) {
                runCatching { runtime.stop() }.onFailure { logger.error("Could not stop the desktop runtime", it) }
            }
            startupStatus = StartupStatus.failed(migrationFailure?.userMessage())
        }
    }

    DisposableEffect(runtime) {
        onDispose {
            shutdownCoordinator.closeResources(runtime::close)
        }
    }

    val readyDependencies = dependencies
    when (
        startupWindowMode(
            startupStatus,
            readyDependencies,
            onboardingState,
            manualOnboardingRequested,
            skipAutomaticOnboarding =
                DesktopStartupSmokeSupport.autoStartRequested(System.getProperty(DesktopStartupSmokeSupport.AUTO_START_PROPERTY)),
        )
    ) {
        StartupWindowMode.SPLASH ->
            ComposeStartupSplashWindow(
                themeMode = startupThemeMode,
                status = startupStatus,
                retryLabel = if (legacyConfirmation == null) "Retry" else "Open local workspace",
                onRetry = {
                    val confirmation = legacyConfirmation
                    if (confirmation == null) {
                        startupAttempt += 1
                    } else if (!confirmingLocal) {
                        confirmingLocal = true
                        composeScope.launch {
                            try {
                                withContext(Dispatchers.IO) { legacyProfile.selectLocal(confirmation) }
                                startupAttempt += 1
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                legacyConfirmation = null
                                startupStatus = StartupStatus.failed("Could not save your workspace choice. Retry to recheck the profile.")
                            } finally {
                                confirmingLocal = false
                            }
                        }
                    }
                },
                onCloseRequest = {
                    if (shutdownCoordinator.requestExit()) {
                        exitApplication()
                    }
                },
            )
        StartupWindowMode.ONBOARDING ->
            ComposeOnboardingWindow(
                themeMode = startupThemeMode,
                applicationPort = checkNotNull(readyDependencies).applicationPort,
                automatic = !manualOnboardingRequested,
                onFinished = {
                    manualOnboardingRequested = false
                    composeScope.launch {
                        onboardingState =
                            withContext(Dispatchers.IO) {
                                checkNotNull(readyDependencies).applicationPort.onboarding.state()
                            }
                    }
                },
                onCloseRequest = {
                    if (manualOnboardingRequested) {
                        manualOnboardingRequested = false
                    } else {
                        composeScope.launch {
                            val applicationPort = checkNotNull(readyDependencies).applicationPort
                            withContext(Dispatchers.IO) { applicationPort.onboarding.dismiss() }
                            onboardingState = withContext(Dispatchers.IO) { applicationPort.onboarding.state() }
                        }
                    }
                },
            )
        StartupWindowMode.MAIN -> {
            val observeStartup = remember { !mainWindowStarted }
            SideEffect { mainWindowStarted = true }
            ComposeMainWindow(
                observeStartup = observeStartup,
                dependencies = checkNotNull(readyDependencies),
                persistedLayout = checkNotNull(persistedLayout),
                persistedWindows = persistedWindows,
                onRunOnboarding = {
                    composeScope.launch {
                        startupThemeMode =
                            checkNotNull(readyDependencies)
                                .applicationPort.settings
                                .snapshotAsync()
                                .uiThemeMode
                        manualOnboardingRequested = true
                    }
                },
                onCloseApplication = { windowState, layoutPersistence ->
                    closeApplication(
                        dependencies = checkNotNull(readyDependencies),
                        windowState = windowState,
                        exitApplication = exitApplication,
                        shutdownCoordinator = shutdownCoordinator,
                        layoutPersistence = layoutPersistence,
                    )
                },
            )
        }
    }
}

/** Keeps a restored window position within the usable bounds of its current screen. */
internal fun clampWindowPosition(
    position: LayoutPosition,
    windowSize: LayoutSize,
    screenBounds: ScreenBounds,
): LayoutPosition {
    val maxX = (screenBounds.x + screenBounds.width - windowSize.width).coerceAtLeast(screenBounds.x)
    val maxY = (screenBounds.y + screenBounds.height - windowSize.height).coerceAtLeast(screenBounds.y)
    return LayoutPosition(
        x = position.x.coerceIn(screenBounds.x, maxX),
        y = position.y.coerceIn(screenBounds.y, maxY),
    )
}

/** Usable screen bounds in Compose desktop density-independent coordinates. */
data class ScreenBounds(
    val x: Double,
    val y: Double,
    val width: Double,
    val height: Double,
)

internal fun selectEndpoint(): DesktopServerEndpoint {
    val properties =
        System.getProperties().stringPropertyNames().associateWith { key ->
            System.getProperty(key).orEmpty()
        }
    return DesktopServerEndpointSelector.select(properties)
}

internal suspend fun closeApplication(
    dependencies: ComposeApplicationDependencies,
    windowState: androidx.compose.ui.window.WindowState,
    exitApplication: () -> Unit,
    shutdownCoordinator: DesktopShutdownCoordinator = DesktopShutdownCoordinator(),
    layoutPersistence: de.heckenmann.visualagent.ui.application.WorkspaceLayoutPersistenceCoordinator? = null,
) {
    if (!shutdownCoordinator.requestExit()) return
    try {
        layoutPersistence?.finish()
        val size = windowState.size
        val position =
            windowState.position.takeIf { it.isSpecified }?.let {
                LayoutPosition(it.x.value.toDouble(), it.y.value.toDouble())
            }
        withContext(Dispatchers.IO + NonCancellable) {
            dependencies.applicationPort.lifecycle.beginShutdown()
            dependencies.applicationPort.cancelActiveWork()
            dependencies.applicationPort.layout.saveStage(
                LayoutSize(size.width.value.toDouble(), size.height.value.toDouble()),
                position,
            )
        }
    } catch (_: Exception) {
        // A shutdown failure must not keep the native window or the Compose application alive.
    } finally {
        // Exit only after the final layout write; composition disposal then closes the server.
        exitApplication()
    }
}
