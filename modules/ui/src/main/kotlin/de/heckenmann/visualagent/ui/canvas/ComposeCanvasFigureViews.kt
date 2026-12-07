package de.heckenmann.visualagent.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.heckenmann.visualagent.protocol.CanvasFigureSnapshot
import de.heckenmann.visualagent.protocol.parseHexColor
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
import org.jetbrains.skia.Image as SkiaImage

/**
 * Renders a single canvas figure.
 *
 * Selected figures are indicated by a thin accent border; the figure keeps its
 * natural background so surrounding figures remain visible.
 *
 * @param figure Figure snapshot to render
 * @param selected True when this figure is the currently selected one
 * @param imageBytesForPath Resolver for imported image bytes
 * @param onResize Callback invoked from the resize handle when selected
 */
@Composable
internal fun FigureNode(
    figure: CanvasFigureSnapshot,
    selected: Boolean,
    imageBytesForPath: (String) -> ByteArray?,
    onResize: (Double, Double) -> Unit,
) {
    val shape: Shape = if (figure.type == "circle") CircleShape else RoundedCornerShape(8.dp)
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(figureColor(figure, scheme))
                .border(if (selected) 1.5.dp else 0.dp, if (selected) MaterialTheme.colorScheme.tertiary else Color.Transparent, shape)
                .padding(6.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (figure.type) {
            "text" ->
                Text(
                    text = figure.content.ifBlank { "Text" },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            "stroke" -> StrokeFigure(figure)
            "image" -> ImageFigure(figure, imageBytesForPath)
        }
        if (selected) {
            FigureResizeHandle(
                initialWidth = figure.width,
                initialHeight = figure.height,
                onResize = onResize,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }
}

@Composable
internal fun FigureResizeHandle(
    initialWidth: Double,
    initialHeight: Double,
    onResize: (Double, Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    var width by remember(initialWidth) { mutableStateOf(initialWidth) }
    var height by remember(initialHeight) { mutableStateOf(initialHeight) }
    Box(
        modifier =
            modifier
                .size(12.dp)
                .background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(4.dp))
                .manipulationCursor(ManipulationCursor.RESIZE_BOTTOM_END)
                .pointerInput(initialWidth, initialHeight) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        width += dragAmount.x.toDouble()
                        height += dragAmount.y.toDouble()
                        onResize(width, height)
                    }
                },
    )
}

@Composable
internal fun StrokeFigure(figure: CanvasFigureSnapshot) {
    val scheme = MaterialTheme.colorScheme
    Canvas(modifier = Modifier.fillMaxSize()) {
        figure.points.zipWithNext().forEach { (start, end) ->
            drawLine(
                color = figure.color.toComposeColor(scheme.onSurface),
                start =
                    androidx.compose.ui.geometry.Offset(
                        start.x.toFloat(),
                        start.y.toFloat(),
                    ),
                end =
                    androidx.compose.ui.geometry.Offset(
                        end.x.toFloat(),
                        end.y.toFloat(),
                    ),
                strokeWidth = figure.strokeWidth.toFloat().coerceAtLeast(1f),
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
internal fun ImageFigure(
    figure: CanvasFigureSnapshot,
    imageBytesForPath: (String) -> ByteArray?,
) {
    // This product includes DNG technology under license by Adobe.
    val imageBitmap =
        remember(figure.content) {
            imageBytesForPath(figure.content)
                ?.let { bytes -> runCatching { SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull() }
        }
    if (imageBitmap == null) {
        Text(
            text = "Image",
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    } else {
        Image(bitmap = imageBitmap, contentDescription = null, modifier = Modifier.fillMaxSize())
    }
}

internal fun figureColor(
    figure: CanvasFigureSnapshot,
    scheme: androidx.compose.material3.ColorScheme,
): Color =
    when (figure.type) {
        "circle" -> figure.color.toComposeColor(scheme.secondary)
        "line" -> figure.color.toComposeColor(scheme.tertiary)
        "stroke" -> Color.Transparent
        "text" -> figure.color.toComposeColor(scheme.primary)
        "image" -> scheme.primaryContainer
        else -> figure.color.toComposeColor(scheme.outline)
    }

internal fun String.toComposeColor(defaultColor: Color): Color {
    val argb = parseHexColor(this) ?: return defaultColor
    return Color(argb)
}
