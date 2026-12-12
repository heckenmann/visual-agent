package de.heckenmann.visualagent.ui.canvas

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import de.heckenmann.visualagent.protocol.ActivityPort
import de.heckenmann.visualagent.protocol.CanvasPort
import de.heckenmann.visualagent.protocol.CanvasSnapshot
import de.heckenmann.visualagent.protocol.CanvasSvgImportResult
import de.heckenmann.visualagent.ui.components.toUiErrorMessage
import de.heckenmann.visualagent.ui.status.ToolEventRefreshEffect
import io.ak1.drawbox.domain.model.Mode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class CanvasWorkspace(
    val session: CanvasPanelSession,
    val reveal: () -> Unit,
    val openFiles: () -> Unit,
)

@Composable
internal fun rememberCanvasPanelSession(
    canvas: CanvasPort,
    activity: ActivityPort,
): CanvasPanelSession {
    val scope = rememberCoroutineScope()
    val session = remember(canvas, scope) { CanvasPanelSession(canvas, scope) }
    ToolEventRefreshEffect(activity, setOf("canvas"), onRefresh = session::refresh)
    return session
}

internal class CanvasPanelSession(
    private val canvas: CanvasPort,
    private val scope: CoroutineScope,
) {
    private val operations = Mutex()
    private var pending by mutableStateOf(0)
    private var gridOverride by mutableStateOf<Boolean?>(null)

    val editor = DrawBoxGestures()
    var mode: Mode by mutableStateOf(Mode.SELECT)
    var snapshot: CanvasSnapshot? by mutableStateOf(null)
        private set
    var status by mutableStateOf("Loading canvas…")
        private set

    val busy: Boolean
        get() = pending > 0

    val editable: Boolean
        get() = !busy && snapshot != null

    val gridVisible: Boolean
        get() = gridOverride ?: snapshot?.gridVisible ?: true

    fun toggleGrid() {
        gridOverride = !gridVisible
    }

    fun refresh() = mutate(canvas::snapshot)

    fun loadIfNeeded() {
        if (snapshot != null) return
        submit(operation = { canvas.snapshot() }, accept = ::showSnapshot, shouldRun = { snapshot == null })
    }

    fun openDocument(
        fileId: String,
        onOpened: () -> Unit,
        onFailure: (String) -> Unit,
    ) {
        submit(
            operation = { canvas.openDocument(fileId, null) },
            accept = { next ->
                editor.resetView()
                showSnapshot(next)
                onOpened()
            },
            fail = onFailure,
        )
    }

    fun mutate(operation: () -> CanvasSnapshot) {
        submit(
            operation = {
                try {
                    operation()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    // A rejected gesture can mean the agent changed the scene in the meantime.
                    val latest = runCatching { canvas.snapshot() }.getOrNull()
                    if (latest != null) withContext(Dispatchers.Main) { snapshot = latest }
                    throw failure
                }
            },
            accept = ::showSnapshot,
        )
    }

    fun importSvg(readSource: () -> String) {
        submit(
            operation = { canvas.importSvg(readSource()) },
            accept = { result: CanvasSvgImportResult ->
                showSnapshot(result.snapshot)
                status =
                    if (result.warnings.isEmpty()) {
                        "Imported SVG with ${result.snapshot.figureCount} figures"
                    } else {
                        "Imported SVG with warnings: ${result.warnings.joinToString("; ")}"
                    }
            },
            progress = "Importing SVG…",
        )
    }

    fun save(
        progress: String,
        operation: () -> String,
    ) {
        submit(operation = { operation() }, accept = { path -> status = "Saved $path" }, progress = progress)
    }

    private fun showSnapshot(next: CanvasSnapshot) {
        snapshot = next
        val count = next.selectedFigureIndices.size
        status = if (count == 0) "Figures: ${next.figureCount}" else "Figures: ${next.figureCount} · selected $count"
    }

    private fun <T> submit(
        operation: suspend () -> T,
        accept: (T) -> Unit,
        fail: (String) -> Unit = { status = it },
        shouldRun: () -> Boolean = { true },
        progress: String? = null,
    ) {
        pending++
        scope.launch {
            try {
                operations.withLock {
                    if (!shouldRun()) return@withLock
                    try {
                        if (progress != null) status = progress
                        accept(withContext(Dispatchers.IO) { operation() })
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        fail(failure.toUiErrorMessage())
                    }
                }
            } finally {
                pending--
            }
        }
    }
}
