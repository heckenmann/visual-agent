package de.heckenmann.visualagent.ui.workspace

import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/** Reveals panels on visibility changes only, using the same state as manual scrolling. */
@Composable
internal fun RevealNewWorkspacePanel(
    windows: List<ComposeWorkspaceWindow>,
    widthsById: Map<String, Int>,
    scrollState: LazyListState,
) {
    val visibleIds = windows.filter { it.visible }.map { it.id }
    val observed = remember { WorkspacePanelVisibilityHistory(visibleIds.toSet()) }
    var pendingId by remember { mutableStateOf<String?>(null) }
    SideEffect {
        // A hide-only update must not discard a reveal for a panel that is still open.
        // If several panels open together, use the last one in workspace order.
        pendingId = observed.update(visibleIds) ?: pendingId?.takeIf { it in visibleIds }
    }

    val id = pendingId ?: return
    val width = widthsById[id] ?: return
    val index = windows.indexOfFirst { it.id == id }
    val density = LocalDensity.current
    val panelWidth = with(density) { width.dp.roundToPx() }
    val chromeWidth =
        with(density) {
            WORKSPACE_PANEL_RESIZER_WIDTH.dp.roundToPx() +
                workspacePanelTrailingGapPx(id == visibleIds.last())
        }
    LaunchedEffect(id, index, panelWidth, chromeWidth, visibleIds, scrollState) {
        withFrameNanos { }
        scrollState.revealWorkspacePanel(id, index, panelWidth, chromeWidth, visibleIds.toSet())
        if (pendingId == id) pendingId = null
    }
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

private suspend fun LazyListState.revealWorkspacePanel(
    id: String,
    index: Int,
    panelWidth: Int,
    chromeWidth: Int,
    visibleIds: Set<String>,
) {
    val initial = layoutInfo
    if (initial.viewportEndOffset <= initial.viewportStartOffset) return
    if (initial.visibleItemsInfo.none { it.key == id }) {
        val towardEnd = index > firstVisibleItemIndex
        val fits = panelWidth <= initial.viewportEndOffset - initial.viewportStartOffset
        val desiredStart = if (towardEnd && fits) initial.viewportEndOffset - panelWidth else initial.viewportStartOffset
        // An uncomposed LazyRow item has no bounds yet. Anchor at the nearest edge first.
        scrollToItem(index, -desiredStart)
    }
    val delta =
        snapshotFlow {
            val layout = layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull { it.key == id } ?: return@snapshotFlow null
            // Wait for the width expansion, not a time delay. These widths are rounded separately.
            if (abs(item.size - panelWidth - chromeWidth) > 1) return@snapshotFlow null
            // A closing predecessor still occupies space and will move the target as it shrinks.
            if (layout.visibleItemsInfo.any { it.index < item.index && it.size > 0 && it.key !in visibleIds }) {
                return@snapshotFlow null
            }
            workspacePanelRevealDelta(
                panelStart = item.offset,
                panelWidth = item.size - chromeWidth,
                viewportStart = layout.viewportStartOffset,
                viewportEnd = layout.viewportEndOffset,
            )
        }.filterNotNull().first()
    if (delta != 0) scrollBy(delta.toFloat())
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
