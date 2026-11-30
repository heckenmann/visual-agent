package de.heckenmann.visualagent.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Shares navigation visuals while callers own tab selection, panel toggling, and dragging. */
@Composable
internal fun NavigationItemContent(
    label: String?,
    active: Boolean,
    interactions: MutableInteractionSource,
    modifier: Modifier = Modifier,
    arrangement: Arrangement.Horizontal = Arrangement.Center,
    verticalTabIndicator: Boolean = false,
    contentColorOverride: Color? = null,
    icon: @Composable (Color) -> Unit = {},
) {
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    val foreground = contentColorOverride ?: if (active) colors.primary else colors.onSurfaceVariant
    Row(
        modifier = if (focused) modifier.border(1.dp, colors.secondary) else modifier,
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (verticalTabIndicator) {
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .then(if (active) Modifier.background(colors.primary) else Modifier),
            )
        }
        Row(
            modifier =
                when {
                    verticalTabIndicator && label != null -> Modifier.weight(1f).padding(horizontal = 12.dp)
                    verticalTabIndicator -> Modifier.weight(1f)
                    label == null -> Modifier.fillMaxWidth()
                    else -> Modifier
                },
            horizontalArrangement = arrangement,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon(foreground)
            if (label != null) Text(label, color = foreground, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** Retains Material tab semantics and delegates label presentation to the shared navigation item. */
@Composable
internal fun NavigationTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    Tab(
        selected = selected,
        onClick = onClick,
        interactionSource = interactions,
        text = { NavigationItemContent(label, selected, interactions) },
    )
}
