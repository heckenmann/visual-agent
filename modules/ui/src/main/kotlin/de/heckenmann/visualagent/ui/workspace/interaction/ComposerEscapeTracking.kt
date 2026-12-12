package de.heckenmann.visualagent.ui.workspace.interaction
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import de.heckenmann.visualagent.ui.conversation.input.ComposerEscapeKey
import de.heckenmann.visualagent.ui.conversation.input.LocalComposerEscapeKey
import de.heckenmann.visualagent.ui.workspace.*
import de.heckenmann.visualagent.ui.workspace.interaction.*
import de.heckenmann.visualagent.ui.workspace.panels.*
import de.heckenmann.visualagent.ui.workspace.rail.*

/** Observes Escape across workspace focus changes without handling it globally. */
@Composable
internal fun ComposerEscapeTracking(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val key = remember { ComposerEscapeKey() }
    CompositionLocalProvider(LocalComposerEscapeKey provides key) {
        Box(
            modifier =
                modifier.onPreviewKeyEvent { event ->
                    key.observe(event)
                    false
                },
        ) {
            content()
        }
    }
}
