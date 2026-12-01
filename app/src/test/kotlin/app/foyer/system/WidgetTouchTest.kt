package app.foyer.system

import org.junit.Assert.*
import org.junit.Test

class WidgetTouchTest {
    private class Harness(slop: Float = 16f) {
        var scheduled = false
        var longPresses = 0
        val dragStarts = mutableListOf<Pair<Float, Float>>()
        val dragMoves = mutableListOf<Pair<Float, Float>>()
        val dragEnds = mutableListOf<Boolean>()

        val controller = WidgetTouchController(
            slop = slop,
            scheduleLongPress = { scheduled = true },
            cancelScheduledLongPress = { scheduled = false },
            onLongPress = { longPresses++ },
            onDragStart = { x, y -> dragStarts += x to y },
            onDragMove = { x, y -> dragMoves += x to y },
            onDragEnd = { dragEnds += it },
        )

        fun fireTimeout(): Boolean = if (scheduled) {
            scheduled = false
            controller.onLongPressTimeout()
        } else false
    }

    @Test fun liftAfterLongPressClearsStateSoNextSwipeDoesNotDrag() {
        val h = Harness()

        // First gesture: long-press and lift without dragging.
        h.controller.onDown(pointerId = 0, rawX = 100f, rawY = 200f)
        assertTrue(h.fireTimeout())
        assertEquals(1, h.longPresses)
        assertTrue(h.controller.longPressed)
        assertTrue(h.controller.consumeChildCancel())
        assertTrue(h.controller.onUp())
        assertFalse(h.controller.longPressed)
        assertTrue(h.dragStarts.isEmpty())
        assertTrue(h.dragEnds.isEmpty())

        // Second gesture: touch elsewhere and swipe immediately (scroll attempt).
        h.controller.onDown(pointerId = 0, rawX = 120f, rawY = 500f)
        assertFalse(h.controller.longPressed)
        assertFalse(h.controller.onMove(120f, 440f))
        assertFalse(h.scheduled)
        assertFalse(h.controller.onUp())
        assertTrue(h.dragStarts.isEmpty())
        assertEquals(1, h.longPresses)
    }

    @Test fun cancelAfterLongPressClearsStateBeforeNextTouch() {
        val h = Harness()

        h.controller.onDown(pointerId = 0, rawX = 100f, rawY = 200f)
        assertTrue(h.fireTimeout())
        assertTrue(h.controller.onCancel())
        assertFalse(h.controller.longPressed)

        h.controller.onDown(pointerId = 0, rawX = 150f, rawY = 400f)
        assertFalse(h.controller.onMove(150f, 350f))
        assertTrue(h.dragStarts.isEmpty())
    }

    @Test fun freshDownResetsStaleLongPressAndActiveDrag() {
        val h = Harness()

        h.controller.onDown(pointerId = 0, rawX = 100f, rawY = 200f)
        assertTrue(h.fireTimeout())
        assertTrue(h.controller.onMove(100f, 240f))
        assertEquals(listOf(100f to 200f), h.dragStarts)

        // Simulate a missing UP/CANCEL followed by a fresh DOWN.
        h.controller.onDown(pointerId = 1, rawX = 300f, rawY = 600f)
        assertEquals(listOf(false), h.dragEnds)
        assertFalse(h.controller.longPressed)
        assertFalse(h.controller.onMove(300f, 550f))
        assertEquals(1, h.dragStarts.size)
    }

    @Test fun rejectedDownCancelsPendingLongPress() {
        val h = Harness()

        h.controller.onDown(pointerId = 0, rawX = 100f, rawY = 200f)
        assertTrue(h.scheduled)
        h.controller.onDownRejected()
        assertFalse(h.scheduled)
        assertFalse(h.controller.onLongPressTimeout())
        assertEquals(0, h.longPresses)
        assertFalse(h.controller.longPressed)
    }

    @Test fun movePastSlopCancelsLongPressBeforeTimeout() {
        val h = Harness(slop = 16f)

        h.controller.onDown(pointerId = 0, rawX = 100f, rawY = 200f)
        assertFalse(h.controller.onMove(100f, 210f))
        assertTrue(h.scheduled)
        assertFalse(h.controller.onMove(100f, 225f))
        assertFalse(h.scheduled)
        assertFalse(h.fireTimeout())
        assertEquals(0, h.longPresses)
    }

    @Test fun longPressThenDragStartsFromDownAndEndsOnUp() {
        val h = Harness(slop = 16f)

        h.controller.onDown(pointerId = 0, rawX = 100f, rawY = 200f)
        assertTrue(h.fireTimeout())
        assertTrue(h.controller.consumeChildCancel())
        assertFalse(h.controller.consumeChildCancel())

        assertTrue(h.controller.onMove(105f, 205f))
        assertTrue(h.dragStarts.isEmpty())

        assertTrue(h.controller.onMove(100f, 230f))
        assertEquals(listOf(100f to 200f), h.dragStarts)
        assertEquals(listOf(100f to 230f), h.dragMoves)

        assertTrue(h.controller.onUp())
        assertEquals(listOf(true), h.dragEnds)
        assertFalse(h.controller.longPressed)
    }

    @Test fun secondaryPointerCancelsPendingLongPressAndActivePointerUpFinishesDrag() {
        val h = Harness(slop = 16f)

        h.controller.onDown(pointerId = 0, rawX = 100f, rawY = 200f)
        assertFalse(h.controller.onPointerDown())
        assertFalse(h.scheduled)
        assertFalse(h.controller.onUp())

        h.controller.onDown(pointerId = 0, rawX = 100f, rawY = 200f)
        assertTrue(h.fireTimeout())
        assertTrue(h.controller.onMove(100f, 240f))
        assertTrue(h.controller.onPointerDown())
        assertTrue(h.controller.onPointerUp(pointerId = 0))
        assertEquals(listOf(true), h.dragEnds)
        assertFalse(h.controller.longPressed)
    }

    @Test fun cancelPendingLongPressLeavesActiveDragIntact() {
        val h = Harness(slop = 16f)

        h.controller.onDown(pointerId = 0, rawX = 100f, rawY = 200f)
        assertTrue(h.fireTimeout())
        assertTrue(h.controller.onMove(100f, 240f))
        h.controller.cancelPendingLongPress()
        assertTrue(h.controller.longPressed)
        assertTrue(h.controller.onMove(100f, 280f))
        assertEquals(listOf(100f to 240f, 100f to 280f), h.dragMoves)
    }
}
