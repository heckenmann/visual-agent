package de.heckenmann.visualagent.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.AppIdentity
import de.heckenmann.visualagent.desktop.generated.resources.Res
import de.heckenmann.visualagent.desktop.generated.resources.visual_agent
import de.heckenmann.visualagent.ui.application.StartupPhase
import de.heckenmann.visualagent.ui.application.StartupStatus
import de.heckenmann.visualagent.ui.components.ScrollableColumn
import org.jetbrains.compose.resources.painterResource

private val SplashContentShape = RoundedCornerShape(28.dp)
private val SplashStatusShape = RoundedCornerShape(18.dp)
private val SplashIconShape = RoundedCornerShape(24.dp)

/** Renders the polished server-selection experience inside the desktop splash window. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComposeStartupSplashPresentation(
    status: StartupStatus,
    bookmarks: DesktopServerBookmarkLoadResult,
    onStartLocal: () -> Unit,
    onRetry: () -> Unit,
    onCreateServer: () -> Unit,
    onEditServer: (DesktopServerBookmark) -> Unit,
    darkTheme: Boolean,
    onCloseRequest: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    ComposeStartupBackground(darkTheme = darkTheme, modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val showHero = maxWidth >= 680.dp && maxHeight >= 430.dp
            Row(
                modifier = Modifier.fillMaxSize().padding(if (showHero) 44.dp else 16.dp),
                horizontalArrangement = Arrangement.spacedBy(36.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showHero) SplashHero(modifier = Modifier.weight(0.88f).fillMaxHeight())
                Card(
                    modifier = Modifier.weight(1.12f).fillMaxHeight(),
                    shape = SplashContentShape,
                    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer.copy(alpha = 0.92f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 12.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(if (showHero) 28.dp else 16.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        ComposeStartupServerBookmarks(
                            loadResult = bookmarks,
                            onStartLocal = onStartLocal,
                            onCreateServer = onCreateServer,
                            onEditServer = onEditServer,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        )
                        SplashStatus(status = status, onRetry = onRetry)
                    }
                }
            }
        }
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = { PlainTooltip { Text("Close Visual Agent") } },
            state = rememberTooltipState(),
            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
        ) {
            IconButton(onClick = onCloseRequest) {
                Icon(Icons.Filled.Close, contentDescription = "Close Visual Agent", tint = colors.onSurface)
            }
        }
    }
}

@Composable
private fun SplashHero(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            modifier = Modifier.size(92.dp),
            shape = SplashIconShape,
            color = colors.surfaceContainer.copy(alpha = 0.72f),
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
            shadowElevation = 2.dp,
        ) {
            Image(
                painter = painterResource(Res.drawable.visual_agent),
                contentDescription = AppIdentity.DISPLAY_NAME,
                modifier = Modifier.padding(6.dp),
            )
        }
        Spacer(Modifier.height(28.dp))
        Text(
            text = "Visual Agent",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "A thoughtful workspace for capable agents.",
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = colors.tertiary)
            Spacer(Modifier.width(10.dp))
            Text(
                "Choose a Visual Agent server to begin.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SplashStatus(
    status: StartupStatus,
    onRetry: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().border(1.dp, colors.outlineVariant, SplashStatusShape),
        shape = SplashStatusShape,
        color = colors.surfaceContainerHigh.copy(alpha = 0.78f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (status.phase != StartupPhase.WAITING_FOR_SERVER_SELECTION && status.phase != StartupPhase.FAILED) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
            }
            ScrollableColumn("Startup details scrollbar", Modifier.weight(1f).heightIn(max = 88.dp)) {
                Text(
                    text = status.message(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (status.phase == StartupPhase.FAILED) colors.error else colors.onSurfaceVariant,
                )
            }
            if (status.phase == StartupPhase.FAILED) {
                Button(onClick = onRetry) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Retry")
                }
            }
        }
    }
}
