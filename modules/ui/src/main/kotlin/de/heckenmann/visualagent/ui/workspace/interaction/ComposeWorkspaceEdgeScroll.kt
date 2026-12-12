package de.heckenmann.visualagent.ui.workspace.interaction
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.interaction.*
import de.heckenmann.visualagent.ui.workspace.panels.*
import de.heckenmann.visualagent.ui.workspace.rail.*
import kotlinx.coroutines.isActive

private val edgeZoneWidth = 56.dp
private val edgeExitBand = 8.dp
private const val MIN_SPEED_DP_PER_SECOND = 48f
private const val MAX_SPEED_DP_PER_SECOND = 420f
private const val NANOS_PER_SECOND = 1_000_000_000f
private const val MAX_FRAME_SECONDS = 0.05f

internal enum class WorkspaceEdge(
    val direction: Int,
) {
    LEFT(-1),
    RIGHT(1),
}

/** Returns the active edge or null, holding the current edge slightly beyond its entry threshold. */
internal fun workspaceHoverEdge(
    x: Float,
    viewportWidth: Float,
    zoneWidth: Float,
    exitBand: Float,
    previous: WorkspaceEdge?,
): WorkspaceEdge? {
    if (!x.isFinite() || x < 0f || x >= viewportWidth || viewportWidth <= 0f) return null
    val zone = zoneWidth.coerceAtMost(viewportWidth / 4f)
    val holdZone = (zone + exitBand).coerceAtMost(viewportWidth / 3f)
    return when {
        previous == WorkspaceEdge.LEFT && x <= holdZone -> WorkspaceEdge.LEFT
        previous == WorkspaceEdge.RIGHT && viewportWidth - x <= holdZone -> WorkspaceEdge.RIGHT
        x <= zone -> WorkspaceEdge.LEFT
        viewportWidth - x <= zone -> WorkspaceEdge.RIGHT
        else -> null
    }
}

/** Computes a capped dp-per-second speed from the pointer's distance to the chosen edge. */
internal fun workspaceEdgeSpeed(
    distanceFromEdge: Float,
    zoneWidth: Float,
): Float {
    val proximity = (1f - distanceFromEdge / zoneWidth).coerceIn(0f, 1f)
    return MIN_SPEED_DP_PER_SECOND + (MAX_SPEED_DP_PER_SECOND - MIN_SPEED_DP_PER_SECOND) * proximity * proximity
}

/** Observes mouse hover without consuming gestures or introducing another scroll state. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun workspaceEdgeScrollModifier(
    scrollState: LazyListState,
    enabled: Boolean,
    panelOrder: List<String>,
    interactionBlocked: Boolean,
    isClosing: () -> Boolean,
): Modifier {
    val density = LocalDensity.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val latestClosing by rememberUpdatedState(isClosing)
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val width = viewportSize.width.toFloat()
    var pointerX by remember { mutableStateOf<Float?>(null) }
    var previousEdge by remember { mutableStateOf<WorkspaceEdge?>(null) }
    var suspendedEdge by remember { mutableStateOf<WorkspaceEdge?>(null) }
    var mousePressed by remember { mutableStateOf(false) }
    var previousPanelOrder by remember { mutableStateOf(panelOrder) }
    val blocked = interactionBlocked || previousPanelOrder != panelOrder
    val zonePx = with(density) { edgeZoneWidth.toPx() }
    val exitPx = with(density) { edgeExitBand.toPx() }
    val hover = pointerX?.let { workspaceHoverEdge(it, width, zonePx, exitPx, previousEdge) }
    val edge = hover.takeIf { enabled && focused && !mousePressed && !blocked && it != suspendedEdge }
    SideEffect {
        previousEdge = hover
        previousPanelOrder = panelOrder
        if (!focused || !enabled) {
            pointerX = null
            suspendedEdge = null
            mousePressed = false
        } else if (blocked && hover != null) {
            // Changes to the layout can redispatch a stationary mouse; require leaving its edge before resuming.
            suspendedEdge = hover
        }
    }

    val x = pointerX ?: 0f
    val distance = if (edge == WorkspaceEdge.LEFT) x else width - x
    val speed by rememberUpdatedState(
        if (edge == null) 0f else workspaceEdgeSpeed(distance, zonePx.coerceAtMost(width / 4f)) * density.density,
    )
    val canMove = if (edge == WorkspaceEdge.LEFT) scrollState.canScrollBackward else scrollState.canScrollForward
    LaunchedEffect(scrollState, edge, canMove) {
        if (edge == null || !canMove || latestClosing()) return@LaunchedEffect
        var previousFrame = withFrameNanos { it }
        while (isActive) {
            val now = withFrameNanos { it }
            val elapsed = ((now - previousFrame) / NANOS_PER_SECOND).coerceIn(0f, MAX_FRAME_SECONDS)
            previousFrame = now
            if (latestClosing()) break
            if (scrollState.isScrollInProgress) continue
            val allowed = if (edge == WorkspaceEdge.LEFT) scrollState.canScrollBackward else scrollState.canScrollForward
            if (!allowed) break
            scrollState.scrollBy(edge.direction * elapsed * speed)
        }
    }

    /** Updates hover tracking without claiming the pointer event. */
    fun observe(event: androidx.compose.ui.input.pointer.PointerEvent) {
        if (!enabled || !focused) return
        val mouse = event.changes.firstOrNull { it.type == PointerType.Mouse } ?: return
        mousePressed = mouse.pressed
        pointerX = mouse.position.x
        val suspended = suspendedEdge
        if (!blocked &&
            suspended != null &&
            workspaceHoverEdge(mouse.position.x, width, zonePx, exitPx, suspended) != suspended
        ) {
            suspendedEdge = null
        }
    }

    return Modifier
        .onSizeChanged { viewportSize = it }
        .onPointerEvent(PointerEventType.Enter, PointerEventPass.Initial) { observe(it) }
        .onPointerEvent(PointerEventType.Move, PointerEventPass.Initial) { observe(it) }
        .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { observe(it) }
        .onPointerEvent(PointerEventType.Release, PointerEventPass.Initial) { observe(it) }
        .onPointerEvent(PointerEventType.Exit, PointerEventPass.Initial) { event ->
            val position = event.changes.firstOrNull { it.type == PointerType.Mouse }?.position
            // A genuine exit is outside the viewport; layout can also redispatch Exit at an unchanged position.
            if (position != null &&
                (position.x < 0 || position.x >= viewportSize.width || position.y < 0 || position.y >= viewportSize.height)
            ) {
                suspendedEdge = null
            }
            pointerX = null
        }
}

/** Draws decorative arrows without click, focus, or gesture handlers. */
@Composable
internal fun BoxScope.WorkspaceEdgeIndicators(scrollState: LazyListState) {
    val shape = RoundedCornerShape(10.dp)
    for (edge in WorkspaceEdge.entries) {
        val left = edge == WorkspaceEdge.LEFT
        val available = if (left) scrollState.canScrollBackward else scrollState.canScrollForward
        Box(
            modifier =
                Modifier
                    .align(if (left) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(start = if (left) 12.dp else 0.dp, end = if (left) 0.dp else 12.dp)
                    .size(44.dp, 64.dp)
                    .testTag(if (left) "workspace-edge-left" else "workspace-edge-right")
                    .alpha(if (available) 1f else 0.35f)
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.8f), shape)
                    .border(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.33f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector =
                    if (left) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
