package de.heckenmann.visualagent.ui.workspace.rail
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.agents.*
import de.heckenmann.visualagent.ui.application.*
import de.heckenmann.visualagent.ui.canvas.*
import de.heckenmann.visualagent.ui.components.*
import de.heckenmann.visualagent.ui.components.ScrollableMenuContent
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
import sh.calvin.reorderable.ReorderableListItemScope
import kotlin.math.abs
import kotlin.math.roundToInt

private const val RAIL_WIDTH_STEP_PX = 20f
private const val RAIL_REORDER_ANIMATION_DURATION_MILLIS = 220
internal val RAIL_DRAG_HANDLE_WIDTH = 24.dp

@Composable
internal fun ReorderableListItemScope.DraggableRailButton(
    window: ComposeWorkspaceWindow,
    reorderOffsetPx: Int,
    showLabel: Boolean,
    selected: Boolean,
    isDragging: Boolean,
    dragGestureDetector: DragGestureDetector,
    onToggle: () -> Unit,
    onWidthChange: (Int) -> Unit,
    onRequestWidthDialog: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    var menuExpanded by remember { mutableStateOf(false) }
    var horizontalOffset by remember { mutableFloatStateOf(0f) }
    val verticalOffset = remember { Animatable(0f) }
    LaunchedEffect(reorderOffsetPx) {
        if (reorderOffsetPx == 0) {
            verticalOffset.snapTo(0f)
            return@LaunchedEffect
        }
        verticalOffset.snapTo(reorderOffsetPx.toFloat())
        verticalOffset.animateTo(0f, tween(RAIL_REORDER_ANIMATION_DURATION_MILLIS))
    }
    Row(
        modifier =
            Modifier
                .height(36.dp)
                .fillMaxWidth()
                .offset { IntOffset(0, verticalOffset.value.roundToInt()) }
                .alpha(if (isDragging) 0.85f else 1f)
                .manipulationCursor(ManipulationCursor.RESIZE_HORIZONTAL)
                .pointerInput(window.id, onWidthChange) {
                    detectDragGestures(
                        onDragEnd = { horizontalOffset = 0f },
                        onDragCancel = { horizontalOffset = 0f },
                    ) { change, dragAmount ->
                        change.consume()
                        horizontalOffset += dragAmount.x
                        if (abs(horizontalOffset) >= RAIL_WIDTH_STEP_PX) {
                            val steps = (horizontalOffset / RAIL_WIDTH_STEP_PX).toInt()
                            val next =
                                (window.preferredWidth + steps * RAIL_WIDTH_STEP_PX.toInt())
                                    .coerceIn(MIN_PANEL_WIDTH, MAX_PANEL_WIDTH)
                            onWidthChange(next)
                            horizontalOffset -= steps * RAIL_WIDTH_STEP_PX
                        }
                    }
                }.semantics { contentDescription = "Toggle ${window.title}" }
                .combinedClickable(
                    interactionSource = interactions,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    role = Role.Button,
                    onClick = onToggle,
                    onLongClick = { menuExpanded = true },
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavigationItemContent(
            label = window.title.takeIf { showLabel },
            active = selected,
            interactions = interactions,
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            arrangement =
                if (showLabel) {
                    Arrangement.spacedBy(ButtonDefaults.IconSpacing)
                } else {
                    Arrangement.Center
                },
            verticalTabIndicator = true,
            icon = { tint ->
                Icon(
                    imageVector = window.railIcon(),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp).testTag("workspace-rail-panel-icon"),
                    tint = tint,
                )
            },
        )
        RailDragHandle(
            window = window,
            selected = selected,
            modifier = Modifier.draggableHandle(dragGestureDetector = dragGestureDetector),
        )
    }
    val menuScroll = rememberScrollState()
    DropdownMenu(
        expanded = menuExpanded,
        onDismissRequest = { menuExpanded = false },
        modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer),
        scrollState = menuScroll,
    ) {
        ScrollableMenuContent(menuScroll, "Panel menu scrollbar") {
            DropdownMenuItem(
                text = { Text("Set width…", color = MaterialTheme.colorScheme.onSurface) },
                onClick = {
                    menuExpanded = false
                    onRequestWidthDialog()
                },
            )
        }
    }
}

@Composable
private fun RailDragHandle(
    window: ComposeWorkspaceWindow,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val gripColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.secondary
    Box(
        modifier =
            modifier
                .width(RAIL_DRAG_HANDLE_WIDTH)
                .fillMaxHeight()
                .manipulationCursor(ManipulationCursor.MOVE)
                .semantics(mergeDescendants = true) { contentDescription = "Drag ${window.title}" },
        contentAlignment = Alignment.Center,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(4) {
                Box(
                    modifier =
                        Modifier
                            .width(10.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(gripColor),
                )
            }
        }
    }
}

@Composable
internal fun StaticRailButton(
    icon: ImageVector,
    description: String,
    selected: Boolean,
    showLabel: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    alert: Boolean = false,
) {
    val colorScheme = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    ActionTooltip(description = description) {
        Row(
            modifier =
                modifier
                    .height(36.dp)
                    .combinedClickable(
                        interactionSource = interactions,
                        indication = androidx.compose.foundation.LocalIndication.current,
                        role = Role.Button,
                        onClick = onClick,
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NavigationItemContent(
                label = description.takeIf { showLabel },
                active = selected,
                interactions = interactions,
                modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                arrangement =
                    if (showLabel) {
                        Arrangement.spacedBy(ButtonDefaults.IconSpacing)
                    } else {
                        Arrangement.Center
                    },
                contentColorOverride = colorScheme.error.takeIf { alert },
                icon = { tint ->
                    Icon(
                        imageVector = icon,
                        contentDescription = description,
                        modifier = Modifier.size(18.dp),
                        tint = tint,
                    )
                },
            )
        }
    }
}

internal fun ComposeWorkspaceWindow.railIcon(): ImageVector =
    when (id) {
        "chat" -> Icons.AutoMirrored.Filled.Chat
        "todos" -> Icons.Filled.CheckCircle
        "files" -> Icons.Filled.Folder
        "agents" -> Icons.Filled.Group
        "settings" -> Icons.Filled.Settings
        "canvas" -> Icons.Filled.Brush
        "directories" -> Icons.Filled.Folder
        "skills" -> Icons.Filled.AutoStories
        else -> Icons.Filled.Description
    }

@Composable
internal fun HorizontalDividerLine() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 10.dp))
}

internal const val MIN_PANEL_WIDTH = 200
internal const val MAX_PANEL_WIDTH = 2400
