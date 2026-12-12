package de.heckenmann.visualagent.ui.workspace.panels
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.application.ComposePanelServices
import de.heckenmann.visualagent.ui.canvas.CanvasWorkspace
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.interaction.*
import de.heckenmann.visualagent.ui.workspace.panels.*
import de.heckenmann.visualagent.ui.workspace.rail.*
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import kotlin.math.roundToInt

/** Renders the decorative background behind the workspace panel row. */
@Composable
internal fun workspaceBackdrop() {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0x55 / 255f))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0x1A / 255f), shape),
    )
}

/** Renders the empty state shown when no workspace panel is available. */
@Composable
internal fun emptyWorkspace() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = "No panels are open. Use the rail to choose a workspace panel.",
            color = MaterialTheme.colorScheme.tertiary,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** Renders one reorderable workspace panel and its direct-manipulation resizer. */
@Composable
internal fun LazyItemScope.splitPanelItem(
    state: ReorderableLazyListState,
    window: ComposeWorkspaceWindow,
    visibility: Transition<Set<String>>,
    animatePlacement: Boolean,
    panelServices: ComposePanelServices,
    canvasWorkspace: CanvasWorkspace,
    width: Int,
    isResizing: Boolean,
    isLast: Boolean,
    onPreviewWidthChanged: (Int) -> Unit,
    onWidthCommitted: (Int) -> Unit,
    onResizeCancelled: () -> Unit,
    onCloseWindow: () -> Unit,
    onFitWindow: () -> Unit,
    minPanelWidth: Int,
    rowHeight: Int,
) {
    val animatedWidth by
        animateDpAsState(
            targetValue = width.coerceAtLeast(minPanelWidth).dp,
            animationSpec = workspacePanelAnimationSpec(),
            label = "workspace panel width",
        )
    val renderedWidth = if (isResizing) width.coerceAtLeast(minPanelWidth).dp else animatedWidth
    val renderedWidthUnits = renderedWidth.value.roundToInt()
    ReorderableItem(
        state = state,
        key = window.id,
        modifier = Modifier.testTag("workspace-panel-${window.id}"),
        animateItemModifier = if (animatePlacement) Modifier.animateItem() else Modifier,
    ) { isDragging ->
        WorkspacePanelVisibility(visibility, window.id) {
            Row(
                modifier =
                    Modifier
                        .padding(vertical = WORKSPACE_PANEL_GAP.dp)
                        .height(rowHeight.dp),
            ) {
                SplitPanelContent(
                    window = window,
                    panelServices = panelServices,
                    canvasWorkspace = canvasWorkspace,
                    isDragging = isDragging,
                    width = renderedWidthUnits,
                    onCloseWindow = onCloseWindow,
                    onFitWindow = onFitWindow,
                    minPanelWidth = minPanelWidth,
                    modifier =
                        Modifier
                            .height(rowHeight.dp)
                            .testTag("workspace-panel-content-${window.id}"),
                )
                panelResizer(
                    currentWidth = width,
                    onPreviewWidthChanged = onPreviewWidthChanged,
                    onWidthCommitted = onWidthCommitted,
                    onCancelled = onResizeCancelled,
                    minPanelWidth = minPanelWidth,
                    modifier = Modifier.testTag("workspace-panel-resizer-${window.id}"),
                )
                if (!isLast) {
                    Spacer(modifier = Modifier.width(WORKSPACE_PANEL_GAP.dp))
                }
            }
        }
    }
}
