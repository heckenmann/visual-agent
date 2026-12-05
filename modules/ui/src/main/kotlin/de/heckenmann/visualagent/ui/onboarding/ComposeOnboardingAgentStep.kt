package de.heckenmann.visualagent.ui.onboarding

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.OnboardingAgent
import de.heckenmann.visualagent.protocol.OnboardingAgentCreationAvailability
import de.heckenmann.visualagent.ui.components.TextFieldScrollbar
import de.heckenmann.visualagent.ui.components.VerticalScrollViewport

internal const val DEFAULT_RESEARCHER_REQUEST =
    "Create a Researcher sub-agent that can investigate topics, find reliable sources, " +
        "compare information, and summarize its findings clearly."

/** Renders the optional model-assisted first sub-agent creation step. */
@Composable
internal fun OnboardingAgentStep(
    agents: List<OnboardingAgent>,
    description: TextFieldState,
    creating: Boolean,
    resultMessage: String?,
    error: String?,
    availability: OnboardingAgentCreationAvailability?,
    onCreate: () -> Unit,
    onSelectModel: () -> Unit,
    listHeight: Dp = 280.dp,
) {
    Text("Create your first sub-agent", style = MaterialTheme.typography.titleLarge)
    Text("Describe a helper for the main model to create. You can also do this later in the conversation.")
    availability?.takeUnless { it.available }?.let { unavailable ->
        Text(unavailable.reason.orEmpty(), color = MaterialTheme.colorScheme.error)
        if (unavailable.canSelectAnotherModel) {
            Button(onClick = onSelectModel) { Text("Choose another model") }
        }
    }
    if (agents.isNotEmpty()) {
        Text("Existing sub-agents", style = MaterialTheme.typography.titleMedium)
        val state = rememberLazyListState()
        VerticalScrollViewport(rememberScrollbarAdapter(state), "Sub-agents scrollbar", Modifier.heightIn(max = listHeight)) {
            LazyColumn(Modifier.fillMaxWidth(), state = state) {
                items(agents) { agent ->
                    ListItem(headlineContent = { Text(agent.name) }, supportingContent = { Text(agent.role) })
                }
            }
        }
    }
    val descriptionScroll = rememberScrollState()
    OutlinedTextField(
        state = description,
        scrollState = descriptionScroll,
        label = { Text("Describe the sub-agent") },
        supportingText = { Text("This text is sent to the main model as a normal conversation request.") },
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 3),
        trailingIcon = { TextFieldScrollbar(descriptionScroll, "Sub-agent description scrollbar") },
        modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = onCreate, enabled = description.text.isNotBlank() && !creating && availability?.available != false) {
        if (creating) CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
        Text(if (creating) "Creating…" else "Ask model to create sub-agent")
    }
    resultMessage?.let { message ->
        Text(
            message,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}
