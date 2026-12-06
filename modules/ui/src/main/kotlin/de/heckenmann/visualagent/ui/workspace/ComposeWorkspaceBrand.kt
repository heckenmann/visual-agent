package de.heckenmann.visualagent.ui.workspace

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.AppIdentity
import de.heckenmann.visualagent.ui.application.ComposeApplicationLogo
import de.heckenmann.visualagent.ui.components.ActionTooltip

/** Displays the non-interactive application identity without shifting the header during loading. */
@Composable
internal fun ComposeWorkspaceBrand() {
    ActionTooltip(description = AppIdentity.DISPLAY_NAME) {
        ComposeApplicationLogo(Modifier.size(40.dp))
    }
}
