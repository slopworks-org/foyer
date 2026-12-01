package app.foyer.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import app.foyer.data.HomeItem

/** Callbacks for something you can tap, long-press for a menu, and then drag away. */
class ItemGestureCallbacks(
    val onTap: (windowBounds: android.graphics.Rect) -> Unit,
    val onLongPress: (rootBounds: Rect) -> Unit,
    /** [pointer] = where the finger went down, [bounds] = the item, both in root px. */
    val onDragStart: (pointer: Offset, bounds: Rect) -> Unit,
    val onDrag: (pointer: Offset) -> Unit,
    val onDragEnd: (Offset) -> Unit,
    val onDragCancel: () -> Unit,
)

/**
 * Tap / long-press / long-press-then-drag, all in root coordinates. Nothing is consumed
 * before the long press fires, so the feed can still scroll and the search swipe still works.
 */
fun Modifier.itemGestures(
    callbacks: ItemGestureCallbacks,
    enabled: () -> Boolean = { true },
    onPressedChange: (Boolean) -> Unit = {},
): Modifier = composed {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val cb by rememberUpdatedState(callbacks)
    val isEnabled by rememberUpdatedState(enabled)
    val haptics = LocalHapticFeedback.current
    this
        .onGloballyPositioned { coords = it }
        .pointerInput(Unit) {
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = true)
                if (!isEnabled()) return@awaitEachGesture
                onPressedChange(true)
                // 1 = tap, 2 = cancelled, null = long press
                val outcome: Int? = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    var r = 0
                    while (r == 0) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        r = when {
                            c == null -> 2
                            c.changedToUpIgnoreConsumed() -> if (c.isConsumed) 2 else 1
                            c.isConsumed || (c.position - down.position).getDistance() > slop -> 2
                            else -> 0
                        }
                    }
                    r
                }
                onPressedChange(false)
                if (!isEnabled()) return@awaitEachGesture
                val lc = coords ?: return@awaitEachGesture
                when (outcome) {
                    1 -> {
                        currentEvent.changes.forEach { it.consume() }
                        val b = lc.boundsInWindow()
                        cb.onTap(android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()))
                    }
                    2 -> Unit
                    else -> {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        cb.onLongPress(lc.boundsInRoot())
                        var dragging = false
                        var released = false
                        val tracker = ReleaseVelocity()
                        try {
                            while (true) {
                                val ev = awaitPointerEvent()
                                val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                                // Compose sends cancellation as an already-consumed synthetic up.
                                val wasConsumed = c.isConsumed
                                c.consume()
                                val now = coords ?: lc
                                val position = now.localToRoot(c.position)
                                for (sample in c.historical) tracker.add(sample.uptimeMillis, now.localToRoot(sample.position))
                                tracker.add(c.uptimeMillis, position)
                                if (!c.pressed) {
                                    if (dragging) cb.onDrag(position)
                                    released = c.changedToUpIgnoreConsumed() && !wasConsumed
                                    break
                                }
                                if (!dragging && (c.position - down.position).getDistance() > slop) {
                                    dragging = true
                                    cb.onDragStart(now.localToRoot(down.position), now.boundsInRoot())
                                }
                                if (dragging) cb.onDrag(position)
                            }
                            if (dragging) {
                                dragging = false
                                if (released) {
                                    cb.onDragEnd(tracker.velocity())
                                } else cb.onDragCancel()
                            }
                        } finally {
                            if (dragging) cb.onDragCancel()
                        }
                    }
                }
            }
        }
}

/** A selected item follows the first drag past touch slop. A tap exits selection. */
@Composable
internal fun Modifier.selectedItemGestures(
    state: LauncherState,
    item: HomeItem,
    anchor: (LayoutCoordinates) -> Offset,
): Modifier {
    var frameCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return this.onGloballyPositioned { frameCoords = it }
        .pointerInput(item) {
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = true)
                var dragging = false
                var released = false
                val tracker = ReleaseVelocity()
                try {
                    while (true) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                        val wasConsumed = c.isConsumed
                        val now = frameCoords ?: break
                        val position = now.localToRoot(c.position)
                        for (sample in c.historical) tracker.add(sample.uptimeMillis, now.localToRoot(sample.position))
                        tracker.add(c.uptimeMillis, position)
                        if (!c.pressed) {
                            if (dragging) {
                                c.consume()
                                state.moveDrag(position)
                                released = c.changedToUpIgnoreConsumed() && !wasConsumed
                            } else if (!wasConsumed && c.changedToUpIgnoreConsumed()) {
                                c.consume()
                                state.dismissOverlays()
                            }
                            break
                        }
                        if (wasConsumed) break
                        if (!dragging && (c.position - down.position).getDistance() > slop) {
                            dragging = true
                            c.consume()
                            val start = now.localToRoot(down.position)
                            state.startDrag(DragSession(DragSource.Placed(item), null, anchor(now) - start, start))
                        }
                        if (dragging) {
                            c.consume()
                            state.moveDrag(position)
                        }
                    }
                    if (dragging) {
                        dragging = false
                        if (released) state.endDrag(tracker.velocity()) else state.cancelDrag()
                    }
                } finally {
                    if (dragging) state.cancelDrag()
                }
            }
        }
}

/**
 * Whether a touch starting at [y] within a surface of height [height] falls inside the bottom
 * [systemGestureInsetPx] strip reserved for system navigation gestures (Home / Recent Apps).
 */
internal fun inBottomSystemGestureZone(
    y: Float,
    height: Float,
    systemGestureInsetPx: Float,
): Boolean = systemGestureInsetPx > 0f && y >= height - systemGestureInsetPx

internal fun LayoutCoordinates?.inBottomSystemGestureZone(
    localPosition: Offset,
    fallbackHeight: Float,
    systemGestureInsetPx: Float,
): Boolean {
    if (systemGestureInsetPx <= 0f) return false
    val attached = this?.takeIf { it.isAttached }
    val (y, height) = if (attached != null) {
        attached.localToRoot(localPosition).y to attached.findRootCoordinates().size.height.toFloat()
    } else {
        localPosition.y to fallbackHeight
    }
    return inBottomSystemGestureZone(y, height, systemGestureInsetPx)
}

/**
 * Vertical swipe that follows the finger. [direction] -1 reacts to upward swipes only,
 * +1 to downward ones. Gives way to anything below that already took the gesture (lists).
 */
fun Modifier.verticalSwipe(
    enabled: () -> Boolean,
    direction: Int,
    onStart: () -> Unit,
    onDelta: (Float) -> Unit,
    onEnd: (velocity: Float) -> Unit,
    onCancel: () -> Unit = { onEnd(0f) },
    excludeBottomPx: () -> Float = { 0f },
): Modifier = composed {
    // The swiped panel usually moves with the finger, so local positions barely change.
    // Track the finger on screen instead, or the drag (and its velocity) gets eaten.
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val isEnabled by rememberUpdatedState(enabled)
    val onStartNow by rememberUpdatedState(onStart)
    val onDeltaNow by rememberUpdatedState(onDelta)
    val onEndNow by rememberUpdatedState(onEnd)
    val onCancelNow by rememberUpdatedState(onCancel)
    val excludeBottom by rememberUpdatedState(excludeBottomPx)
    this
        .onGloballyPositioned { coords = it }
        .pointerInput(Unit) {
            fun screenY(local: Offset) = coords?.takeIf { it.isAttached }?.localToRoot(local)?.y ?: local.y
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!isEnabled()) return@awaitEachGesture
                if (coords.inBottomSystemGestureZone(down.position, size.height.toFloat(), excludeBottom())) {
                    return@awaitEachGesture
                }
                var overSlop = 0f
                val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                    if (over * direction > 0) {
                        overSlop = over
                        change.consume()
                    }
                } ?: return@awaitEachGesture
                val tracker = VelocityTracker()
                var lastY = screenY(start.position)
                tracker.addPosition(start.uptimeMillis, Offset(0f, lastY))
                var started = false
                var finished = false
                try {
                    started = true
                    onStartNow()
                    onDeltaNow(overSlop)
                    // Once the swipe is ours, every movement counts, including the one that
                    // arrives together with lifting the finger.
                    var completed = false
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == start.id } ?: break
                        // Compose delivers pointer cancellation (e.g. system gesture pilfering)
                        // as an already-consumed synthetic up.
                        val wasConsumed = c.isConsumed
                        if (!c.pressed) {
                            if (!wasConsumed && c.changedToUpIgnoreConsumed()) {
                                val y = screenY(c.position)
                                tracker.addPosition(c.uptimeMillis, Offset(0f, y))
                                if (y != lastY) onDeltaNow(y - lastY)
                                c.consume()
                                completed = true
                            }
                            break
                        }
                        if (wasConsumed) break
                        val y = screenY(c.position)
                        tracker.addPosition(c.uptimeMillis, Offset(0f, y))
                        if (y != lastY) onDeltaNow(y - lastY)
                        lastY = y
                        c.consume()
                    }
                    finished = true
                    if (completed) onEndNow(tracker.calculateVelocity().y) else onCancelNow()
                } finally {
                    if (started && !finished) onCancelNow()
                }
            }
        }
}
