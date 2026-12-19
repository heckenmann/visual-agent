/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.workspace.interaction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import de.heckenmann.danny.ui.workspace.*
import de.heckenmann.danny.ui.workspace.interaction.*
import de.heckenmann.danny.ui.workspace.panels.*
import de.heckenmann.danny.ui.workspace.rail.*

/** Keeps the viewport at its pixel offset when the rail or layout tools reorder existing panes. */
@Composable
internal fun PreserveWorkspaceReorderViewport(
    windows: List<ComposeWorkspaceWindow>,
    widthsById: Map<String, Int>,
    scrollState: LazyListState,
    positioningOrDragging: Boolean,
) {
    val density = LocalDensity.current
    val lastVisible = windows.lastOrNull { it.visible }?.id
    val panels =
        with(density) {
            windows.mapIndexedNotNull { index, window ->
                val width = widthsById[window.id]?.takeIf { window.visible } ?: return@mapIndexedNotNull null
                val pitch = width.dp.roundToPx() + workspacePanelChromePx(window.id == lastVisible)
                ReorderViewportPanel(window.id, index, pitch)
            }
        }
    val anchor = remember(scrollState) { WorkspaceReorderViewport() }
    SideEffect { anchor.update(panels, scrollState, positioningOrDragging) }
}

/**
 * A panel position and size used to keep workspace reordering in view.
 */
private data class ReorderViewportPanel(
    /** Stable identifier used to match the pane across reorder operations. */
    val id: String,
    /** Pane position in the current workspace order. */
    val index: Int,
    /** Pane width and trailing workspace chrome in pixels. */
    val pitch: Int,
)

private class WorkspaceReorderViewport {
    private var previous: List<ReorderViewportPanel> = emptyList()

    fun update(
        panels: List<ReorderViewportPanel>,
        scrollState: LazyListState,
        positioningOrDragging: Boolean,
    ) {
        val old = previous
        previous = panels
        if (positioningOrDragging || old == panels) return

        val oldIds = old.map(ReorderViewportPanel::id)
        val newIds = panels.map(ReorderViewportPanel::id)
        // Opening/closing and in-row drags retain their own positioning rules.
        if (oldIds == newIds || oldIds.toSet() != newIds.toSet()) return

        val firstIndex = scrollState.firstVisibleItemIndex
        var remaining =
            old.takeWhile { it.index < firstIndex }.sumOf(ReorderViewportPanel::pitch) +
                scrollState.firstVisibleItemScrollOffset
        for (panel in panels) {
            if (remaining < panel.pitch || panel == panels.last()) {
                // Override LazyRow's default key anchoring for the next measurement only.
                scrollState.requestScrollToItem(panel.index, remaining)
                return
            }
            remaining -= panel.pitch
        }
    }
}
