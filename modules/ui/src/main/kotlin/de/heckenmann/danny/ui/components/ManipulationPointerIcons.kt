/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon

/** Compose pointer icons supplied by the platform host for direct manipulation. */
data class ManipulationPointerIcons(
    /** Cursor shown while moving a workspace item. */
    val move: PointerIcon,
    /** Cursor shown while resizing an item horizontally. */
    val resizeHorizontal: PointerIcon,
    /** Cursor shown while resizing an item from its bottom-right corner. */
    val resizeBottomEnd: PointerIcon,
)

/** Supplies platform cursors while leaving test and non-desktop hosts toolkit-independent. */
val LocalManipulationPointerIcons =
    staticCompositionLocalOf { ManipulationPointerIcons(PointerIcon.Hand, PointerIcon.Default, PointerIcon.Default) }

internal enum class ManipulationCursor {
    MOVE,
    RESIZE_HORIZONTAL,
    RESIZE_BOTTOM_END,
}

/** Adds cursor feedback to an existing interactive hit target without changing its gestures. */
@Composable
internal fun Modifier.manipulationCursor(
    cursor: ManipulationCursor,
    enabled: Boolean = true,
): Modifier {
    if (!enabled) return this
    val icons = LocalManipulationPointerIcons.current
    val icon =
        when (cursor) {
            ManipulationCursor.MOVE -> icons.move
            ManipulationCursor.RESIZE_HORIZONTAL -> icons.resizeHorizontal
            ManipulationCursor.RESIZE_BOTTOM_END -> icons.resizeBottomEnd
        }
    return pointerHoverIcon(icon)
}
