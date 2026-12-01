package app.foyer.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DockGestureTest {
    @Test fun zeroOrNegativeInsetNeverExcludesTouches() {
        assertFalse(inBottomSystemGestureZone(y = 2400f, height = 2400f, systemGestureInsetPx = 0f))
        assertFalse(inBottomSystemGestureZone(y = 2399f, height = 2400f, systemGestureInsetPx = 0f))
        assertFalse(inBottomSystemGestureZone(y = 2400f, height = 2400f, systemGestureInsetPx = -10f))
    }

    @Test fun bottomInsetExcludesOnlyTouchesAtOrBelowTheGestureBoundary() {
        val height = 2400f
        val inset = 84f // 32dp at 420dpi
        val boundary = height - inset // 2316f

        assertFalse(inBottomSystemGestureZone(y = 0f, height = height, systemGestureInsetPx = inset))
        assertFalse(inBottomSystemGestureZone(y = 2230f, height = height, systemGestureInsetPx = inset))
        assertFalse(inBottomSystemGestureZone(y = boundary - 0.5f, height = height, systemGestureInsetPx = inset))

        assertTrue(inBottomSystemGestureZone(y = boundary, height = height, systemGestureInsetPx = inset))
        assertTrue(inBottomSystemGestureZone(y = boundary + 20f, height = height, systemGestureInsetPx = inset))
        assertTrue(inBottomSystemGestureZone(y = height, height = height, systemGestureInsetPx = inset))
        assertTrue(inBottomSystemGestureZone(y = height + 4f, height = height, systemGestureInsetPx = inset))
    }
}
