package de.heckenmann.visualagent.ui.workspace.rail
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.agents.*
import de.heckenmann.visualagent.ui.application.*
import de.heckenmann.visualagent.ui.canvas.*
import de.heckenmann.visualagent.ui.components.*
import de.heckenmann.visualagent.ui.components.VerticalScrollViewport
import de.heckenmann.visualagent.ui.conversation.*
import de.heckenmann.visualagent.ui.files.*
import de.heckenmann.visualagent.ui.modal.*
import de.heckenmann.visualagent.ui.settings.*
import de.heckenmann.visualagent.ui.status.*
import de.heckenmann.visualagent.ui.todo.*
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.interaction.*
import de.heckenmann.visualagent.ui.workspace.panels.*
import de.heckenmann.visualagent.ui.workspace.rail.*
import sh.calvin.reorderable.DragGestureDetector
import sh.calvin.reorderable.ReorderableColumn
import sh.calvin.reorderable.ReorderableItem
import kotlin.math.roundToInt

private const val HIDE_PANEL_LABELS = "Hide panel labels"
private const val CLOSE_APPLICATION = "Close application"
private val CompactRailWidth = 76.dp

/**
 * Left-hand rail that toggles panels, reorders them and adjusts their widths.
 *
 * Panel buttons are displayed in a vertical, animated drag-and-drop list. Each button shows a
 * ridged drag handle on its right side; dragging only that handle reorders the panel. Horizontal
 * drags on the button body adjust the panel's preferred width in 20 px steps. The application
 * close button lives at the bottom of the rail and is not part of the reorderable list.
 *
 * @param windows All workspace panels in persistent order
 * @param onToggleWindow Callback that toggles a panel's visibility
 * @param onReorderWindows Callback that receives the panels in their new order after a drag
 *   gesture settles
 * @param onPanelWidthChanged Callback that receives a new preferred width for a panel
 * @param showPanelLabels Whether panel names are shown beside their icons
 * @param workAreaWidth Available width for the navigation rail and workspace together
 * @param onTogglePanelLabels Callback that toggles the panel-name display mode
 * @param onCloseApplication Callback that closes the application
 * @param modalRequester Modal requester used to show the panel width slider dialog
 *
 * Use cases: UC-0000034, UC-0000035, UC-0000036, UC-0000070.
 */
@Composable
internal fun ComposeRail(
    windows: List<ComposeWorkspaceWindow>,
    onToggleWindow: (String) -> Unit,
    onReorderWindows: (List<ComposeWorkspaceWindow>) -> Unit,
    onPanelWidthChanged: (String, Int) -> Unit,
    showPanelLabels: Boolean = true,
    onTogglePanelLabels: () -> Unit = {},
    onCloseApplication: () -> Unit,
    modalRequester: ComposeModalRequester,
    workAreaWidth: Dp = Dp.Infinity,
) {
    val preferredRailWidth = navigationRailWidth(windows, showPanelLabels)
    val labelsVisible = showPanelLabels && workAreaWidth - preferredRailWidth >= ComposeWorkspaceWindowBounds.MIN_WIDTH.dp + 28.dp
    val railWidth = if (labelsVisible) preferredRailWidth else CompactRailWidth
    val animatedRailWidth by animateDpAsState(targetValue = railWidth, label = "navigation rail width")
    val railItemStridePx = with(LocalDensity.current) { RAIL_ITEM_STRIDE.toPx().roundToInt() }
    var previousWindowIds by remember { mutableStateOf(windows.map(ComposeWorkspaceWindow::id)) }
    var reorderOffsets by remember { mutableStateOf(emptyMap<String, Int>()) }
    var settledWindowIds by remember { mutableStateOf<List<String>?>(null) }
    val scrollState = rememberScrollState()
    var reorderGeneration by remember { mutableIntStateOf(0) }
    LaunchedEffect(windows, railItemStridePx) {
        val windowIds = windows.map(ComposeWorkspaceWindow::id)
        reorderOffsets = railReorderOffsets(previousWindowIds, windowIds, settledWindowIds, railItemStridePx)
        if (settledWindowIds == windowIds) {
            settledWindowIds = null
        }
        previousWindowIds = windowIds
    }
    Column(
        modifier =
            Modifier
                .width(animatedRailWidth)
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val generation = reorderGeneration
        VerticalScrollViewport(rememberScrollbarAdapter(scrollState), "Panel navigation scrollbar", Modifier.weight(1f)) {
            key(generation) {
                val dragGestureDetector =
                    remember {
                        railDragGestureDetector {
                            if (reorderGeneration == generation) reorderGeneration++
                        }
                    }
                ReorderableColumn(
                    list = windows,
                    onSettle = { fromIndex, toIndex ->
                        if (reorderGeneration != generation) return@ReorderableColumn
                        val reordered = windows.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
                        settledWindowIds = reordered.map(ComposeWorkspaceWindow::id)
                        onReorderWindows(reordered)
                    },
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .animateContentSize(),
                ) { _, window, isDragging ->
                    key(window.id) {
                        ReorderableItem {
                            DraggableRailButton(
                                window = window,
                                reorderOffsetPx = reorderOffsets[window.id] ?: 0,
                                showLabel = labelsVisible,
                                selected = window.visible,
                                isDragging = isDragging,
                                dragGestureDetector = dragGestureDetector,
                                onToggle = { onToggleWindow(window.id) },
                                onWidthChange = { width -> onPanelWidthChanged(window.id, width) },
                                onRequestWidthDialog = {
                                    modalRequester.request(
                                        ComposeContentModal(
                                            title = "Width: ${window.title}",
                                            content = { dismiss ->
                                                PanelWidthSlider(
                                                    current = window.preferredWidth,
                                                    onWidthChange = { onPanelWidthChanged(window.id, it) },
                                                    onDismiss = dismiss,
                                                )
                                            },
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
        Box(Modifier.padding(end = 12.dp)) { HorizontalDividerLine() }
        Column(
            modifier = Modifier.fillMaxWidth().padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StaticRailButton(
                icon = Icons.Filled.TextFields,
                description = if (showPanelLabels) HIDE_PANEL_LABELS else "Show panel labels",
                selected = showPanelLabels,
                showLabel = labelsVisible,
                onClick = onTogglePanelLabels,
                modifier = Modifier.fillMaxWidth(),
            )
            StaticRailButton(
                icon = Icons.Filled.Close,
                description = CLOSE_APPLICATION,
                selected = false,
                showLabel = labelsVisible,
                onClick = onCloseApplication,
                modifier = Modifier.fillMaxWidth(),
                alert = true,
            )
        }
    }
}

// The library settles cancelled gestures as drops. Discard its transient state before it can commit.
private fun railDragGestureDetector(onCancel: () -> Unit): DragGestureDetector =
    DragGestureDetector { start, end, cancel, drag ->
        with(DragGestureDetector.Press) {
            detect(
                onDragStart = start,
                onDragEnd = end,
                onDragCancel = {
                    onCancel()
                    cancel()
                },
                onDrag = drag,
            )
        }
    }

private val RAIL_ITEM_STRIDE = 46.dp

/**
 * Calculates visual position offsets for an externally reordered rail list.
 *
 * A reordered list returned by [ReorderableColumn] has already been animated while the user was
 * dragging it, so that specific state update must not start a second animation.
 */
internal fun railReorderOffsets(
    previousWindowIds: List<String>,
    windowIds: List<String>,
    settledWindowIds: List<String>?,
    itemStridePx: Int,
): Map<String, Int> {
    if (settledWindowIds == windowIds) return emptyMap()
    val previousIndexes = previousWindowIds.withIndex().associate { (index, id) -> id to index }
    return windowIds
        .mapIndexed { index, id -> id to ((previousIndexes[id] ?: index) - index) * itemStridePx }
        .toMap()
}

@Composable
private fun navigationRailWidth(
    windows: List<ComposeWorkspaceWindow>,
    showPanelLabels: Boolean,
): Dp {
    if (!showPanelLabels) return CompactRailWidth
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelStyle = MaterialTheme.typography.labelLarge
    val widestLabel =
        (windows.map(ComposeWorkspaceWindow::title) + listOf(HIDE_PANEL_LABELS, CLOSE_APPLICATION))
            .maxOf { label -> textMeasurer.measure(AnnotatedString(label), style = labelStyle).size.width }
    val fixedContentWidth =
        18.dp +
            ButtonDefaults.IconSpacing +
            RAIL_DRAG_HANDLE_WIDTH +
            ButtonDefaults.ContentPadding.calculateLeftPadding(LayoutDirection.Ltr) +
            ButtonDefaults.ContentPadding.calculateRightPadding(LayoutDirection.Ltr) +
            24.dp
    return with(density) { (widestLabel.toDp() + fixedContentWidth).coerceAtLeast(60.dp) }
}
