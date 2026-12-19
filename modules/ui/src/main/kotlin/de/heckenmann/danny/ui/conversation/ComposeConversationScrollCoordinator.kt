/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.ui.conversation

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import de.heckenmann.danny.ui.agents.*
import de.heckenmann.danny.ui.application.*
import de.heckenmann.danny.ui.canvas.*
import de.heckenmann.danny.ui.components.*
import de.heckenmann.danny.ui.conversation.*
import de.heckenmann.danny.ui.files.*
import de.heckenmann.danny.ui.modal.*
import de.heckenmann.danny.ui.settings.*
import de.heckenmann.danny.ui.status.*
import de.heckenmann.danny.ui.todo.*
import de.heckenmann.danny.ui.workspace.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield

/** Scrolls a reverse-layout conversation list to its visual newest end. */
internal suspend fun LazyListState.scrollToBottom() {
    if (layoutInfo.totalItemsCount == 0) return
    // Request the position for the next measurement as well as applying it now.  A newly
    // inserted Markdown row can still be measured after the first scroll call; the second
    // frame correction keeps the newest message visible instead of leaving a small gap.
    requestScrollToItem(0)
    scrollToItem(0)
    repeat(2) {
        awaitLayoutFrame()
        if (layoutInfo.totalItemsCount > 0) scrollToItem(0)
    }
}

private suspend fun awaitLayoutFrame() {
    try {
        withFrameNanos { }
    } catch (_: IllegalStateException) {
        // Unit tests and non-Compose callers have no frame clock; yielding still lets a
        // pending list mutation run without making this utility unusable there.
        yield()
    }
}

/** Cancels an active user scroll before performing an explicit jump to the newest conversation item. */
internal suspend fun LazyListState.jumpToLatest() {
    scroll(MutatePriority.PreventUserInput) {
        requestScrollToItem(0)
    }
    withFrameNanos { }
    scrollToBottom()
}

/** Describes whether conversation scrolling follows latest content or preserves user browsing. */
internal enum class ConversationScrollMode {
    FOLLOWING_LATEST,
    BROWSING_HISTORY,
    JUMPING_TO_LATEST,
    RESTORING_HISTORY_ANCHOR,
}

/**
 * Serializes conversation scroll policy around one [LazyListState].
 *
 * User navigation invalidates pending explicit jumps. Reverse-layout details remain
 * confined to this coordinator so callers express intent instead of target indices.
 */
internal class ConversationScrollCoordinator(
    private val listState: LazyListState,
) {
    var mode: ConversationScrollMode by mutableStateOf(ConversationScrollMode.FOLLOWING_LATEST)
        private set

    private var navigationGeneration = 0L
    private var userScrollStart: ConversationListPosition? = null
    private var userScrollMoved = false
    private val mutationMutex = Mutex()

    /** Marks the start of deliberate user navigation and invalidates pending jumps. */
    fun onUserScrollStarted() {
        navigationGeneration++
        userScrollStart = currentPosition()
        userScrollMoved = false
    }

    /** Marks user input as browsing only after it actually moves the list. */
    fun onUserScrollMoved() {
        userScrollMoved = true
        mode =
            if (currentPosition().isAtLatest) {
                ConversationScrollMode.FOLLOWING_LATEST
            } else {
                ConversationScrollMode.BROWSING_HISTORY
            }
    }

    /** Restores follow mode when user navigation reaches the newest end. */
    fun updateLatestPosition(
        isAtLatest: Boolean,
        position: ConversationListPosition,
    ) {
        val start = userScrollStart
        if (start != null && position != start) {
            userScrollMoved = true
            if (!isAtLatest) {
                mode = ConversationScrollMode.BROWSING_HISTORY
            }
        }
        if (isAtLatest && mode == ConversationScrollMode.BROWSING_HISTORY && userScrollMoved) {
            mode = ConversationScrollMode.FOLLOWING_LATEST
            userScrollStart = null
        }
    }

    private fun currentPosition(): ConversationListPosition = listState.conversationPosition()

    /** Starts an explicit jump and returns its completion generation without mutating user input. */
    suspend fun beginJumpToLatest(): Long =
        mutationMutex.withLock {
            navigationGeneration++
            mode = ConversationScrollMode.JUMPING_TO_LATEST
            navigationGeneration
        }

    /** Positions initial content at the reverse-layout newest end. */
    suspend fun showInitialLatest() =
        mutationMutex.withLock {
            mode = ConversationScrollMode.FOLLOWING_LATEST
            withFrameNanos { }
            listState.scrollToBottom()
        }

    /** Follows newly laid-out content only while latest content is being followed. */
    suspend fun followLatestContentChange() =
        mutationMutex.withLock {
            if (mode != ConversationScrollMode.FOLLOWING_LATEST) return@withLock
            withFrameNanos { }
            if (mode == ConversationScrollMode.FOLLOWING_LATEST) {
                listState.scrollToBottom()
            }
        }

    /** Completes an explicit latest jump unless newer user navigation invalidated it. */
    suspend fun completeJumpToLatest(generation: Long): Boolean =
        mutationMutex.withLock {
            if (generation != navigationGeneration) return@withLock finishInvalidatedJump()
            // History replacement and Markdown measurement are not reflected in layout until the next frame.
            // Jumping before that frame lets LazyColumn retain its previous key anchor after scrollToItem(0).
            withFrameNanos { }
            if (generation != navigationGeneration) return@withLock finishInvalidatedJump()
            listState.scrollToBottom()
            if (generation != navigationGeneration) return@withLock finishInvalidatedJump()
            mode = ConversationScrollMode.FOLLOWING_LATEST
            true
        }

    private fun finishInvalidatedJump(): Boolean {
        mode =
            if (currentPosition().isAtLatest) {
                ConversationScrollMode.FOLLOWING_LATEST
            } else {
                ConversationScrollMode.BROWSING_HISTORY
            }
        return false
    }

    /** Starts restoring the visible anchor after an older-history page is loaded. */
    fun beginHistoryAnchorRestore(): Long {
        navigationGeneration++
        mode = ConversationScrollMode.RESTORING_HISTORY_ANCHOR
        return navigationGeneration
    }

    /** Restores an older-history anchor unless user navigation invalidated the request. */
    suspend fun completeHistoryAnchorRestore(
        generation: Long,
        index: Int,
        offset: Int,
    ): Boolean =
        mutationMutex.withLock {
            if (generation != navigationGeneration) return@withLock false
            withFrameNanos { }
            if (generation != navigationGeneration) return@withLock false
            listState.scrollToItem(index, offset)
            if (generation != navigationGeneration) return@withLock false
            mode = ConversationScrollMode.BROWSING_HISTORY
            true
        }

    /** Leaves anchor-restoration mode when loading finishes without a position change. */
    fun finishHistoryAnchorRestore(generation: Long) {
        if (generation == navigationGeneration && mode == ConversationScrollMode.RESTORING_HISTORY_ANCHOR) {
            mode = ConversationScrollMode.BROWSING_HISTORY
        }
    }
}

/** Exposes semantic viewport positions without leaking reverse-layout calculations. */
internal class ConversationViewport(
    private val listState: LazyListState,
) {
    val isAtLatest: Boolean
        get() = listState.conversationPosition().isAtLatest

    val isAtOldest: Boolean
        get() = listState.isAtOldestConversationEnd()
}

/** Gives deliberate wheel and drag navigation priority over pending automatic scrolls. */
internal class ConversationUserScrollConnection(
    private val coordinator: ConversationScrollCoordinator,
) : NestedScrollConnection {
    override fun onPreScroll(
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (source == NestedScrollSource.UserInput && available != Offset.Zero) {
            coordinator.onUserScrollStarted()
        }
        return Offset.Zero
    }

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (source == NestedScrollSource.UserInput && consumed != Offset.Zero) {
            coordinator.onUserScrollMoved()
        }
        return Offset.Zero
    }
}

@Composable
internal fun ConversationLatestPositionEffect(
    listState: LazyListState,
    coordinator: ConversationScrollCoordinator,
) {
    LaunchedEffect(listState, coordinator) {
        snapshotFlow {
            val position =
                ConversationListPosition(
                    index = listState.firstVisibleItemIndex,
                    offset = listState.firstVisibleItemScrollOffset,
                    canScrollBackward = listState.canScrollBackward,
                )
            position to coordinator.mode
        }.distinctUntilChanged()
            .collect { (position, _) ->
                coordinator.updateLatestPosition(
                    isAtLatest = position.isAtLatest,
                    position = position,
                )
            }
    }
}

/**
 * The visible item index and offset in the reverse-layout conversation list.
 */
internal data class ConversationListPosition(
    /** Index of the first visible item in the reverse-layout list. */
    val index: Int,
    /** Scroll offset of the first visible item in pixels. */
    val offset: Int,
    /** Whether the reverse-layout list can scroll back toward index zero, the newest end. */
    val canScrollBackward: Boolean,
) {
    /** Whether the viewport is positioned at the newest conversation end. */
    val isAtLatest: Boolean
        get() = index == 0 && offset == 0 && !canScrollBackward
}

/** Captures the viewport state used consistently by the controller and its UI affordances. */
internal fun LazyListState.conversationPosition(): ConversationListPosition =
    ConversationListPosition(
        index = firstVisibleItemIndex,
        offset = firstVisibleItemScrollOffset,
        canScrollBackward = canScrollBackward,
    )

/** Reports whether the reverse-layout list currently exposes its oldest item. */
internal fun LazyListState.isAtOldestConversationEnd(): Boolean {
    val layoutInfo = layoutInfo
    val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()
    return lastVisibleItem != null &&
        lastVisibleItem.index == layoutInfo.totalItemsCount - 1 &&
        lastVisibleItem.offset >= layoutInfo.viewportStartOffset
}
