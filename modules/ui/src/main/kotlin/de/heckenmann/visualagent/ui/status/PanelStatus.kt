package de.heckenmann.visualagent.ui.status

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.components.ScrollableColumn

/** Renders compact status text for feature panels with a bounded viewport. */
@Composable
internal fun PanelStatus(status: String) {
    ScrollableColumn("Panel status scrollbar", Modifier.heightIn(max = 72.dp)) {
        Text(status, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
    }
}
