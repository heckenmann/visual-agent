package de.heckenmann.visualagent.ui.workspace.panels
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.interaction.*
import de.heckenmann.visualagent.ui.workspace.panels.*
import de.heckenmann.visualagent.ui.workspace.rail.*
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt

/** Uses one workspace scroll state for visibility reactions and explicit Fit positioning. */
@Composable
internal fun PositionWorkspacePanels(
    windows: List<ComposeWorkspaceWindow>,
    widthsById: Map<String, Int>,
    scrollState: LazyListState,
    autoReveal: Boolean,
    fitPanelId: String?,
    onFitComplete: (String) -> Unit,
    revealPanelId: String?,
    onRevealComplete: (String) -> Unit,
): Boolean {
    val visibleIds = windows.filter { it.visible }.map { it.id }
    val observed = remember { WorkspacePanelVisibilityHistory(visibleIds.toSet()) }
    var pendingId by remember { mutableStateOf<String?>(null) }
    SideEffect {
        // A hide-only update must not discard a reveal for a panel that is still open.
        // If several panels open together, use the last one in workspace order.
        val newlyVisible = observed.update(visibleIds).takeIf { autoReveal }
        pendingId =
            if (revealPanelId != null) {
                null
            } else {
                newlyVisible ?: pendingId?.takeIf { autoReveal && fitPanelId == null && it in visibleIds }
            }
        // Opening a different panel is a newer navigation action than finishing an earlier Fit.
        if (fitPanelId != null && (newlyVisible != null || fitPanelId !in visibleIds)) onFitComplete(fitPanelId)
        if (revealPanelId != null && revealPanelId !in visibleIds) onRevealComplete(revealPanelId)
    }

    val id = revealPanelId ?: fitPanelId ?: pendingId?.takeIf { autoReveal } ?: return false
    val isFit = revealPanelId == null && fitPanelId != null
    val width = widthsById[id] ?: return false
    val index = windows.indexOfFirst { it.id == id }
    val density = LocalDensity.current
    val panelWidth = with(density) { width.dp.roundToPx() }
    val chromeWidth =
        with(density) {
            workspacePanelChromePx(id == visibleIds.last())
        }
    val expectedItemSizes =
        with(density) {
            widthsById.mapValues { (panelId, width) ->
                width.dp.roundToPx() + workspacePanelChromePx(panelId == visibleIds.last())
            }
        }
    LaunchedEffect(id, index, panelWidth, chromeWidth, expectedItemSizes, scrollState, isFit, revealPanelId) {
        withFrameNanos { }
        scrollState.positionWorkspacePanel(id, index, panelWidth, chromeWidth, expectedItemSizes, isFit)
        when {
            revealPanelId != null -> onRevealComplete(id)
            isFit -> onFitComplete(id)
            pendingId == id -> pendingId = null
        }
    }
    return true
}

private class WorkspacePanelVisibilityHistory(
    private var previous: Set<String>,
) {
    fun update(visibleIds: List<String>): String? {
        val newlyVisible = visibleIds.lastOrNull { it !in previous }
        previous = visibleIds.toSet()
        return newlyVisible
    }
}

private suspend fun LazyListState.positionWorkspacePanel(
    id: String,
    index: Int,
    panelWidth: Int,
    chromeWidth: Int,
    expectedItemSizes: Map<String, Int>,
    alignToLeadingEdge: Boolean,
) {
    val initial = layoutInfo
    if (initial.viewportEndOffset <= initial.viewportStartOffset) return
    if (initial.visibleItemsInfo.none { it.key == id }) {
        // Fit starts from a rendered header. If the panel has left view, do not pull it back.
        if (alignToLeadingEdge) return
        val towardEnd = index > firstVisibleItemIndex
        val fits = panelWidth <= initial.viewportEndOffset - initial.viewportStartOffset
        val desiredStart =
            when {
                towardEnd && fits -> initial.viewportEndOffset - panelWidth
                else -> initial.viewportStartOffset
            }
        // An uncomposed LazyRow item has no bounds yet. Anchor at the nearest edge first.
        scrollToItem(index, -desiredStart)
    }
    val delta =
        snapshotFlow {
            val layout = layoutInfo
            // The user can scroll the fitted panel out of view during its width animation.
            val item = layout.visibleItemsInfo.firstOrNull { it.key == id } ?: return@snapshotFlow if (alignToLeadingEdge) 0 else null
            // Wait for the width expansion, not a time delay. These widths are rounded separately.
            if (abs(item.size - panelWidth - chromeWidth) > 1) return@snapshotFlow null
            // A closing or resizing predecessor can still move the target after its own animation ends.
            val unstablePredecessor =
                layout.visibleItemsInfo.any { predecessor ->
                    val expectedSize = (predecessor.key as? String)?.let(expectedItemSizes::get) ?: 0
                    predecessor.index < item.index && abs(predecessor.size - expectedSize) > 1
                }
            if (unstablePredecessor) {
                return@snapshotFlow null
            }
            if (alignToLeadingEdge) {
                item.offset - layout.workspaceStartOffset
            } else {
                workspacePanelRevealDelta(
                    panelStart = item.offset,
                    panelWidth = item.size - chromeWidth,
                    viewportStart = layout.viewportStartOffset,
                    viewportEnd = layout.viewportEndOffset,
                )
            }
        }.filterNotNull().first()
    if (delta != 0) scrollBy(delta.toFloat())
}

/** Measured leading inset for the fitted panel, preserving the workspace's left spacing. */
internal val LazyListLayoutInfo.workspaceStartOffset: Int
    get() = viewportStartOffset + beforeContentPadding

/** Returns the combined measured width of a pane's resizer and its trailing gap. */
internal fun Density.workspacePanelChromePx(isLast: Boolean): Int =
    WORKSPACE_PANEL_RESIZER_WIDTH.dp.roundToPx() + workspacePanelTrailingGapPx(isLast)

/** Fits the card and its chrome into the measured viewport, using the normal resize limits. */
internal fun Density.workspaceFitWidth(
    availablePx: Int,
    isLast: Boolean,
    minPanelWidth: Int,
): Int {
    val bodyPx = (availablePx - workspacePanelChromePx(isLast)).coerceAtLeast(0)
    val nearestWidth = bodyPx.toDp().value.roundToInt()
    val fittingWidth = if (nearestWidth.dp.roundToPx() > bodyPx) nearestWidth - 1 else nearestWidth
    return resizePanelWidth(fittingWidth, 0, minPanelWidth, MAX_PANEL_WIDTH)
}

/** Returns the shortest scroll that reveals the panel body, or its leading edge when oversized. */
internal fun workspacePanelRevealDelta(
    panelStart: Int,
    panelWidth: Int,
    viewportStart: Int,
    viewportEnd: Int,
): Int =
    when {
        panelWidth > viewportEnd - viewportStart || panelStart < viewportStart -> panelStart - viewportStart
        panelStart + panelWidth > viewportEnd -> panelStart + panelWidth - viewportEnd
        else -> 0
    }
