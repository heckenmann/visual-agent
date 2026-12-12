package de.heckenmann.visualagent.ui.status

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.components.ActionTooltip

/**
 * Header activity indicator. Renders nothing when [state.totalActive] is zero so
 * no layout space is reserved. Fades in and out as activities start and end.
 *
 * The pulse period scales with the number of in-flight activities: a single
 * activity pulses at 900 ms, two or three at 600 ms, and four or more at
 * 400 ms so a busy session is more visually salient.
 *
 * A tooltip reveals the concrete list of streams, sub-agents, tool calls, and
 * the settings refresh state. The container is announced as a status region
 * to screen readers.
 *
 * @param state Aggregated in-flight state
 * @param modifier Modifier applied to the indicator row
 * @param onStopAll Callback invoked by the global stop-all button
 *
 * Use cases: UC-0000072, UC-0000080.
 */
@Composable
internal fun InFlightIndicator(
    state: InFlightState,
    modifier: Modifier = Modifier,
    onStopAll: () -> Unit = {},
) {
    val active = state.totalActive
    AnimatedVisibility(
        visible = active > 0,
        enter = fadeIn(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)),
        exit = fadeOut(animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)),
        modifier = modifier,
    ) {
        val description = remember(active) { "Agent busy: ${state.describe()}" }
        InFlightIndicatorContent(
            state = state,
            contentDescription = description,
            onStopAll = onStopAll,
        )
    }
}

@Composable
private fun InFlightIndicatorContent(
    state: InFlightState,
    contentDescription: String,
    onStopAll: () -> Unit,
) {
    val active = state.totalActive
    val pulseDuration =
        when {
            active >= 4 -> 400
            active >= 2 -> 600
            else -> 900
        }
    val transition = rememberInfiniteTransition(label = "in-flight")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = pulseDuration, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
        label = "in-flight-pulse",
    )
    val dotCount = active.coerceIn(1, 3)
    val accent = MaterialTheme.colorScheme.primary
    ActionTooltip(
        description = state.describe(),
        modifier =
            Modifier
                .semantics(mergeDescendants = true) {
                    liveRegion = LiveRegionMode.Polite
                    this.contentDescription = contentDescription
                },
    ) {
        Row(
            modifier =
                Modifier
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), CircleShape)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InFlightGlyph(accent = accent, pulse = pulse)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(dotCount) { index ->
                    Box(
                        modifier =
                            Modifier
                                .size(width = 14.dp, height = 2.dp)
                                .alpha(((pulse - index * 0.18f).coerceIn(0.25f, 1f)))
                                .background(accent.copy(alpha = 0.8f), CircleShape),
                    )
                }
            }
            IconButton(
                onClick = onStopAll,
                modifier = Modifier.padding(start = 4.dp).size(18.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Stop,
                    contentDescription = "Stop all running actions",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun InFlightGlyph(
    accent: Color,
    pulse: Float,
) {
    val haloAlpha = 0.25f + pulse * 0.35f
    Box(
        modifier = Modifier.size(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(14.dp)
                    .alpha(haloAlpha)
                    .background(accent.copy(alpha = 0.35f), CircleShape),
        )
        Box(
            modifier =
                Modifier
                    .size(8.dp)
                    .alpha(pulse)
                    .background(accent, CircleShape),
        )
    }
}
