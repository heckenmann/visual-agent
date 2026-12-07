package de.heckenmann.visualagent.ui.conversation

import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import de.heckenmann.visualagent.ui.components.TextFieldScrollbar
import kotlin.math.roundToInt

/** Keeps the scrollbar outside the text field's pointer hierarchy so dragging does not move the caret. */
@Composable
internal fun ConversationDraftScrollbarLayout(
    scrollState: ScrollState,
    field: @Composable (scrollbarGutter: Modifier) -> Unit,
) {
    var fieldOrigin by remember { mutableStateOf<Offset?>(null) }
    var gutterAnchor by remember { mutableStateOf<Offset?>(null) }
    Box(Modifier.onGloballyPositioned { fieldOrigin = it.positionInRoot() }) {
        // The zero-height slot is centered in the trailing row. Its fixed width prevents reflow.
        field(Modifier.width(LocalScrollbarStyle.current.thickness).onGloballyPositioned { gutterAnchor = it.positionInRoot() })
        val anchor = gutterAnchor
        val origin = fieldOrigin
        if (anchor != null && origin != null) {
            Box(
                Modifier.absoluteOffset {
                    val relative = anchor - origin
                    IntOffset(relative.x.roundToInt(), relative.y.roundToInt() - scrollState.viewportSize / 2)
                },
            ) {
                TextFieldScrollbar(scrollState, "Draft scrollbar")
            }
        }
    }
}
