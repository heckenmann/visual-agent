package de.heckenmann.visualagent.ui.components

import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.v2.ScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * Pairs a bounded viewport with the desktop scrollbar for its content's scroll state.
 * Keep the gutter stable as the viewport changes so the scrollbar cannot cover controls.
 */
@Composable
fun VerticalScrollViewport(
    adapter: ScrollbarAdapter,
    scrollbarLabel: String,
    modifier: Modifier = Modifier,
    reverseLayout: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(modifier) {
        Box(Modifier.fillMaxWidth().padding(end = 12.dp)) { content() }
        if (adapter.hasOverflow()) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                VerticalScrollbar(
                    adapter = adapter,
                    reverseLayout = reverseLayout,
                    modifier = Modifier.fillMaxHeight().semantics { contentDescription = scrollbarLabel },
                )
            }
        }
    }
}

/** Displays a vertically scrolling form or body in its parent's bounded viewport. */
@Composable
fun ScrollableColumn(
    scrollbarLabel: String,
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    VerticalScrollViewport(rememberScrollbarAdapter(scrollState), scrollbarLabel, modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(scrollState).padding(contentPadding),
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}

/** Shows the native scrollbar under an overflowing tab strip or horizontally scrolling row. */
@Composable
internal fun HorizontalScrollViewport(
    scrollState: ScrollState,
    scrollbarLabel: String,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        content()
        val adapter = rememberScrollbarAdapter(scrollState)
        if (adapter.hasOverflow()) {
            HorizontalScrollbar(
                adapter = adapter,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = scrollbarLabel },
            )
        }
    }
}

/** Adds the scrollbar inside a Material menu while retaining the menu's own scrolling and focus behavior. */
@Composable
internal fun ScrollableMenuContent(
    state: ScrollState,
    scrollbarLabel: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box {
        Column(Modifier.padding(end = 12.dp), content = content)
        // The menu scrolls this whole box. Keep the track at the viewport's edge.
        ViewportHeightScrollbar(state, scrollbarLabel, Modifier.align(Alignment.TopEnd).offset { IntOffset(0, state.value) })
    }
}

/** Fits a draggable scrollbar to the text viewport inside an outlined field's trailing slot. */
@Composable
internal fun TextFieldScrollbar(
    state: ScrollState,
    label: String,
) {
    ViewportHeightScrollbar(state, label, Modifier)
}

@Composable
private fun ViewportHeightScrollbar(
    state: ScrollState,
    label: String,
    modifier: Modifier,
) {
    val adapter = rememberScrollbarAdapter(state)
    if (adapter.hasOverflow()) {
        val viewportHeight = with(LocalDensity.current) { adapter.viewportSize.toFloat().toDp() }
        VerticalScrollbar(
            adapter = adapter,
            modifier = modifier.height(viewportHeight).semantics { contentDescription = label },
        )
    }
}

/** Gives a wrapped action area a scrollable viewport without consuming the entire form. */
@Composable
internal fun ScrollableActionFooter(
    scrollbarLabel: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints {
        val maximumHeight = (maxHeight * 0.48f).coerceAtLeast(48.dp)
        ScrollableColumn(scrollbarLabel, Modifier.heightIn(max = maximumHeight), content = content)
    }
}

private fun ScrollbarAdapter.hasOverflow(): Boolean = viewportSize > 0 && contentSize > viewportSize
