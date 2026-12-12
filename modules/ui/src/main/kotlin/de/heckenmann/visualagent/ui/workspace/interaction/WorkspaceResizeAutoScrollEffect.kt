package de.heckenmann.visualagent.ui.workspace.interaction

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.workspace.ComposeWorkspaceWindow
import de.heckenmann.visualagent.ui.workspace.WORKSPACE_PANEL_RESIZER_WIDTH
import de.heckenmann.visualagent.ui.workspace.panels.resizerScrollDelta
import de.heckenmann.visualagent.ui.workspace.panels.workspacePanelTrailingGapPx

/** Keeps the active resize handle visible while the workspace row scrolls at its viewport edge. */
@Composable
internal fun WorkspaceResizeAutoScrollEffect(
    activeResizePanelId: String?,
    activePreviewWidth: Int?,
    viewportWidth: Int,
    windows: List<ComposeWorkspaceWindow>,
    visibleWindows: List<ComposeWorkspaceWindow>,
    widthsById: Map<String, Int>,
    scrollState: LazyListState,
) {
    val density = LocalDensity.current
    LaunchedEffect(activeResizePanelId, activePreviewWidth, viewportWidth) {
        val activePanelId = activeResizePanelId ?: return@LaunchedEffect
        withFrameNanos { }
        val layoutInfo = scrollState.layoutInfo
        val activeItem = layoutInfo.visibleItemsInfo.firstOrNull { it.key == activePanelId }
        val activeIndex = windows.indexOfFirst { it.id == activePanelId }
        if (activeItem == null) {
            if (activeIndex >= 0) {
                val panelWidth = widthsById[activePanelId] ?: return@LaunchedEffect
                val panelWidthPx = with(density) { panelWidth.dp.roundToPx() }
                val itemWidthPx = with(density) { (panelWidth + WORKSPACE_PANEL_RESIZER_WIDTH).dp.roundToPx() }
                val firstVisibleIndex = layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: activeIndex
                val fallbackOffset =
                    if (activeIndex < firstVisibleIndex) {
                        panelWidthPx
                    } else {
                        (itemWidthPx - (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset)).coerceAtLeast(0)
                    }
                scrollState.scrollToItem(activeIndex, fallbackOffset)
            }
            return@LaunchedEffect
        }
        val trailingGapPx = density.workspacePanelTrailingGapPx(activePanelId == visibleWindows.lastOrNull()?.id)
        val resizerEdge = activeItem.offset + activeItem.size - trailingGapPx
        val scrollDelta =
            resizerScrollDelta(
                resizerEdge = resizerEdge,
                viewportStart = layoutInfo.viewportStartOffset,
                viewportEnd = layoutInfo.viewportEndOffset,
            )
        if (scrollDelta != 0) scrollState.scrollBy(scrollDelta.toFloat())
    }
}
