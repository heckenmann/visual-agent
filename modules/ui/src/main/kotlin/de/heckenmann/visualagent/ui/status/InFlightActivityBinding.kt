package de.heckenmann.visualagent.ui.status

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import de.heckenmann.visualagent.protocol.ActivityPort
import de.heckenmann.visualagent.protocol.ToolActivity
import de.heckenmann.visualagent.protocol.ToolActivityPhase
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

/**
 * Creates and remembers an [InFlightStateHolder] that listens to [activityPort]
 * and keeps its tool-call set in sync.
 *
 * The holder is owned by the caller. Tool events flow through a coroutine on the
 * Compose main dispatcher so the underlying `mutableStateOf` writes happen on
 * the recomposition thread.
 *
 * @param activityPort Transport-owned activity events
 * @return Mutable holder that panels can update
 */
@Composable
fun rememberInFlightState(activityPort: ActivityPort): InFlightStateHolder {
    val holder = remember { InFlightStateHolder() }
    val collector = remember { MutableSharedFlow<ToolActivity>(extraBufferCapacity = 64) }
    val scope = rememberCoroutineScope()
    DisposableEffect(activityPort, holder) {
        val handle =
            activityPort.addToolListener { event ->
                if (event.phase != ToolActivityPhase.UPDATED) collector.tryEmit(event)
            }
        val job =
            scope.launch {
                collector.collect { event -> holder.onToolEvent(event) }
            }
        onDispose {
            job.cancel()
            handle.close()
        }
    }
    return holder
}
