/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.workspace.interaction
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.v2.ScrollbarAdapter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import de.heckenmann.danny.ui.workspace.*
import de.heckenmann.danny.ui.workspace.interaction.*
import de.heckenmann.danny.ui.workspace.panels.*
import de.heckenmann.danny.ui.workspace.rail.*

/** Uses known pane widths instead of extrapolating the current LazyRow sample to hidden slots. */
@Composable
internal fun rememberWorkspaceScrollbarAdapter(
    scrollState: LazyListState,
    windows: List<ComposeWorkspaceWindow>,
    widthsById: Map<String, Int>,
): ScrollbarAdapter {
    val density = LocalDensity.current
    val lastVisible = windows.lastOrNull { it.visible }?.id
    val geometry =
        rememberUpdatedState(
            with(density) {
                WorkspaceScrollbarGeometry(
                    leadingInset = WORKSPACE_PANEL_GAP.dp.roundToPx(),
                    panes =
                        windows.map { window ->
                            val width = widthsById[window.id]
                            val pitch =
                                if (width == null) 0 else width.dp.roundToPx() + workspacePanelChromePx(window.id == lastVisible)
                            WorkspaceScrollbarPane(window.id, pitch)
                        },
                )
            },
        )
    return remember(scrollState) { WorkspaceScrollbarAdapter(scrollState, geometry) }
}

/**
 * A workspace panel identifier and its settled width in pixels.
 */
private data class WorkspaceScrollbarPane(
    /** Stable workspace panel identifier. */
    val id: String,
    /** Panel width after layout settles, in pixels. */
    val settledWidth: Int,
)

/**
 * The measured horizontal geometry used to position a workspace scrollbar.
 */
private data class WorkspaceScrollbarGeometry(
    /** Leading padding before the first workspace panel, in pixels. */
    val leadingInset: Int,
    /** Ordered panels used to calculate the horizontal scroll range. */
    val panes: List<WorkspaceScrollbarPane>,
)

private class WorkspaceScrollbarAdapter(
    private val scrollState: LazyListState,
    private val geometry: State<WorkspaceScrollbarGeometry>,
) : ScrollbarAdapter {
    override val viewportSize: Double
        get() =
            scrollState.layoutInfo.viewportSize.width
                .toDouble()

    override val contentSize: Double
        get() {
            val current = geometry.value
            return (current.leadingInset + itemWidths(current).sum()).toDouble()
        }

    override val scrollOffset: Double
        get() {
            val current = geometry.value
            val widths = itemWidths(current)
            val index = scrollState.firstVisibleItemIndex.coerceAtMost(widths.size)
            val offset = widths.take(index).sum() + scrollState.firstVisibleItemScrollOffset
            val maxOffset = (current.leadingInset + widths.sum() - viewportSize).coerceAtLeast(0.0)
            return offset.toDouble().coerceIn(0.0, maxOffset)
        }

    override suspend fun scrollTo(scrollOffset: Double) {
        scrollState.scrollBy((scrollOffset - this.scrollOffset).toFloat())
    }

    private fun itemWidths(current: WorkspaceScrollbarGeometry): List<Int> {
        // The layout can measure a transitional width during an opening, closing, or resize.
        // For offscreen slots use their own known target width, never a viewport average.
        val measured = scrollState.layoutInfo.visibleItemsInfo.associate { it.key to it.size }
        return current.panes.map { measured[it.id] ?: it.settledWidth }
    }
}
