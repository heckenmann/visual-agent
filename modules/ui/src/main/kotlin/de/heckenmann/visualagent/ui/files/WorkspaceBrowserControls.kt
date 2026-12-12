package de.heckenmann.visualagent.ui.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.ui.components.ActionIconButton

/** Groups the workspace browser actions, location, filters, and result count. */
@Composable
internal fun WorkspaceBrowserControls(
    currentDirectory: String,
    query: String,
    typeFilter: String,
    compact: Boolean,
    totalFiles: Int,
    visibleFiles: Int,
    onImport: () -> Unit,
    onCreateFolder: () -> Unit,
    onOpenParent: () -> Unit,
    onNavigate: (String) -> Unit,
    onSync: () -> Unit,
    onQueryChange: (String) -> Unit,
    onTypeChange: (String) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        WorkspaceFileImportButton(onImport)
        ActionIconButton(
            icon = Icons.Filled.CreateNewFolder,
            description = "Create folder in current folder",
            onClick = onCreateFolder,
        )
        ActionIconButton(
            icon = Icons.Filled.ArrowUpward,
            description = "Open parent folder",
            enabled = currentDirectory.isNotBlank(),
            onClick = onOpenParent,
        )
        ActionIconButton(
            icon = Icons.Filled.Refresh,
            description = "Sync workspace files",
            onClick = onSync,
        )
    }
    WorkspaceBreadcrumbs(currentDirectory, onNavigate)
    WorkspaceFileFilters(query, typeFilter, compact, onQueryChange, onTypeChange)
    Text(
        text = "Folder ${currentDirectory.ifBlank { "/" }} · $totalFiles total · $visibleFiles visible",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
