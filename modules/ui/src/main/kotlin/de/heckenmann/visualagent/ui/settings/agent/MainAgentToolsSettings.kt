package de.heckenmann.visualagent.ui.settings.agent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.AgentPort
import de.heckenmann.visualagent.protocol.MainAgentToolSetting
import de.heckenmann.visualagent.ui.components.PanelSection
import de.heckenmann.visualagent.ui.components.toUiErrorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Offers registry-derived Main Agent choices without granting rights to other agents. */
@Composable
internal fun MainAgentToolsSettings(agents: AgentPort) {
    var tools by remember(agents) { mutableStateOf<List<MainAgentToolSetting>>(emptyList()) }
    var busy by remember(agents) { mutableStateOf(true) }
    var status by remember(agents) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    /** Reloads the registry after applying an optional user action. */
    suspend fun refresh(action: (() -> Unit)? = null) {
        busy = true
        status = null
        try {
            tools =
                withContext(Dispatchers.IO) {
                    action?.invoke()
                    agents.mainAgentTools()
                }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            status = error.toUiErrorMessage()
        } finally {
            busy = false
        }
    }

    LaunchedEffect(agents) { refresh() }
    PanelSection("Main Agent tools") {
        Text("Changes apply to new requests. A selected tool can still require a runtime or permission.")
        if (tools.isEmpty() && !busy && status == null) Text("No tools were reported by this runtime.")
        tools.forEach { tool ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(tool.definition.id, style = MaterialTheme.typography.titleSmall)
                    Text(tool.definition.description, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    tool.restriction?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (tool.canApproveCertificateAccess) {
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                if (!busy) scope.launch { refresh { agents.approveMainCertificateTool(tool.definition.id) } }
                            },
                        ) {
                            Text("Allow managed certificate access")
                        }
                    }
                }
                Switch(
                    checked = tool.selected,
                    enabled = !busy,
                    onCheckedChange = { selected ->
                        if (!busy) scope.launch { refresh { agents.setMainAgentTool(tool.definition.id, selected) } }
                    },
                    modifier = Modifier.semantics { contentDescription = tool.definition.id },
                )
            }
        }
        status?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
