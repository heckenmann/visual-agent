package de.heckenmann.visualagent.ui.application

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import de.heckenmann.visualagent.AppIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToSvgPainter

/** Draws the canonical logo at the surface's pixel size while keeping its layout slot stable during loading. */
@Composable
fun ComposeApplicationLogo(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val painter by produceState<Painter?>(null, density) {
        value =
            try {
                withContext(Dispatchers.IO) {
                    AppIdentity::class.java.getResourceAsStream("/icons/visual-agent.svg")?.use {
                        it.readBytes().decodeToSvgPainter(density)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
    }
    Box(modifier) {
        painter?.let {
            Image(
                painter = it,
                contentDescription = AppIdentity.DISPLAY_NAME,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}
