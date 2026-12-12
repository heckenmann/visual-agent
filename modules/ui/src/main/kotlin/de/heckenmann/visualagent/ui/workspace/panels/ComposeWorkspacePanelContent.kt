package de.heckenmann.visualagent.ui.workspace.panels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WidthFull
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.agents.*
import de.heckenmann.visualagent.ui.application.*
import de.heckenmann.visualagent.ui.canvas.*
import de.heckenmann.visualagent.ui.components.*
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
import sh.calvin.reorderable.ReorderableCollectionItemScope

@Composable
internal fun ReorderableCollectionItemScope.SplitPanelContent(
    window: ComposeWorkspaceWindow,
    panelServices: ComposePanelServices,
    canvasWorkspace: CanvasWorkspace,
    isDragging: Boolean,
    width: Int,
    onCloseWindow: () -> Unit,
    onFitWindow: () -> Unit,
    minPanelWidth: Int,
    modifier: Modifier,
) {
    val primary = window.id == "chat"
    val onOpenSettings =
        if (window.id == "chat") {
            {
                openConversationProviderSettings(
                    modalRequester = panelServices.modalRequester,
                    settingsPort = panelServices.settings,
                    providerPort = panelServices.providers,
                    onSettingsChanged = panelServices.onSettingsChanged,
                    onManageProviders = {
                        panelServices.onOpenSettings(
                            de.heckenmann.visualagent.ui.settings.navigation.SettingsDestination.PROVIDERS,
                        )
                    },
                )
            }
        } else {
            null
        }
    val shape = RoundedCornerShape(8.dp)
    val borderColor =
        if (isDragging) {
            MaterialTheme.colorScheme.secondary
        } else if (primary) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0x99 / 255f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0x55 / 255f)
        }
    Card(
        modifier =
            modifier
                .width(width.coerceAtLeast(minPanelWidth).dp)
                .clip(shape)
                .border(
                    width = if (isDragging) 2.dp else 1.dp,
                    color = borderColor,
                    shape = shape,
                ),
        shape = shape,
        colors =
            CardDefaults.cardColors(
                containerColor =
                    if (primary) {
                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0xEE / 255f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0xE3 / 255f)
                    },
            ),
        elevation =
            CardDefaults.cardElevation(
                defaultElevation =
                    if (isDragging) {
                        12.dp
                    } else if (primary) {
                        2.dp
                    } else {
                        1.dp
                    },
            ),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            SplitPanelHeader(
                window = window,
                primary = primary,
                onOpenSettings = onOpenSettings,
                onClose = onCloseWindow,
                onFit = onFitWindow,
            )
            HorizontalDivider(color = DividerDefaults.color.copy(alpha = 0.25f))
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(10.dp),
            ) {
                WindowBody(window, panelServices, canvasWorkspace)
            }
        }
    }
}

@Composable
private fun ReorderableCollectionItemScope.SplitPanelHeader(
    window: ComposeWorkspaceWindow,
    primary: Boolean,
    onOpenSettings: (() -> Unit)?,
    onFit: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(if (primary) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerHigh)
                .draggableHandle()
                .manipulationCursor(ManipulationCursor.MOVE)
                .padding(horizontal = 10.dp, vertical = if (primary) 8.dp else 7.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PanelHeaderIdentityIcon(window, primary)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = window.title,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = window.subtitle,
                color = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        workspacePanelHeaderActions(window.title, primary, onOpenSettings, onFit, onClose)
    }
}

@Composable
internal fun PanelHeaderIdentityIcon(
    window: ComposeWorkspaceWindow,
    primary: Boolean,
) {
    Box(
        modifier =
            Modifier
                .size(if (primary) 28.dp else 26.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(
                    if (primary) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0x14 / 255f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0x12 / 255f)
                    },
                ).border(
                    1.dp,
                    if (primary) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0x40 / 255f)
                    } else {
                        MaterialTheme.colorScheme.tertiary.copy(alpha = 0x20 / 255f)
                    },
                    RoundedCornerShape(7.dp),
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = window.railIcon(),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(if (primary) 17.dp else 16.dp).testTag("workspace-panel-identity-icon"),
        )
    }
}

/** Renders the optional settings action, then Fit and Close, for one workspace panel header. */
@Composable
internal fun workspacePanelHeaderActions(
    panelTitle: String,
    primary: Boolean,
    onOpenSettings: (() -> Unit)?,
    onFit: () -> Unit,
    onClose: () -> Unit,
) {
    val buttonSize = if (primary) 28.dp else 26.dp
    val iconSize = if (primary) 18.dp else 16.dp
    onOpenSettings?.let { openSettings ->
        ActionIconButton(
            icon = Icons.Filled.Settings,
            description = "Conversation settings",
            onClick = openSettings,
            modifier = Modifier.size(buttonSize),
            iconSize = iconSize,
            tint = MaterialTheme.colorScheme.secondary,
        )
    }
    ActionIconButton(
        icon = Icons.Filled.WidthFull,
        description = "Fit $panelTitle panel to workspace width",
        onClick = onFit,
        modifier = Modifier.size(buttonSize),
        iconSize = iconSize,
        tint = MaterialTheme.colorScheme.secondary,
    )
    ActionIconButton(
        icon = Icons.Filled.Close,
        description = "Close $panelTitle panel",
        onClick = onClose,
        modifier = Modifier.size(buttonSize),
        iconSize = iconSize,
        tint = MaterialTheme.colorScheme.secondary,
    )
}
