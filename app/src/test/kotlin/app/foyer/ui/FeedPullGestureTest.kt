package app.foyer.ui

import org.junit.Assert.*
import org.junit.Test

class FeedPullGestureTest {
    @Test fun reversalUnwindsBeforeScrollingAndKeepsTheOriginalEdgeUntilLift() {
        for (edge in PullEdge.entries) {
            var haptics = 0
            val pull = FeedPullGesture(100f, .1f) { haptics++ }
            val sign = edge.sign.toFloat()
            pull.begin(true)
            assertEquals(120f * sign, pull.overscroll(120f * sign, true), 0f)
            assertEquals(0f, pull.unwind(5f * sign), 0f)
            assertEquals(-20f * sign, pull.unwind(-20f * sign), 0f)
            assertEquals(-100f * sign, pull.unwind(-150f * sign), 0f)
            assertEquals(0f, pull.overscroll(-50f * sign, true), 0f)
            assertEquals(0f, pull.distance, 0f)
            assertEquals(1, haptics)
            (if (edge == PullEdge.Top) pull.shade else pull.search).finishDismissal()
            pull.overscroll(100f * sign, true)
            assertEquals(PullRelease(edge, true), pull.end())
            assertEquals(2, haptics)
            assertTrue(pull.shade.cancelled && pull.search.cancelled)
            assertEquals(0f, pull.overscroll(-120f * sign, true), 0f)
            pull.begin(true)
            pull.overscroll(-120f * sign, true)
            assertNotEquals(edge, pull.end()!!.edge)
        }
    }

    @Test fun releaseRequiresArmingAndRejectsVelocityBackIntoTheFeed() {
        for (edge in PullEdge.entries) {
            val sign = edge.sign.toFloat()
            val pull = FeedPullGesture(100f, .1f) {}
            fun release(distance: Float, reversal: Float = 0f): PullRelease {
                pull.begin(true)
                pull.overscroll(sign * distance, true)
                pull.unwind(-sign * reversal)
                return pull.end()!!
            }
            assertFalse(release(99f).accepts(2000f * sign))
            assertFalse(release(110f, 20f).accepts(0f))
            val armed = release(100f)
            assertTrue(armed.accepts(0f))
            assertTrue(armed.accepts(-499f * sign))
            assertFalse(armed.accepts(-500f * sign))
            pull.begin(true)
            pull.overscroll(120f * sign, true)
            assertFalse(pull.end(cancelled = true)!!.accepts(0f))
            assertTrue((if (edge == PullEdge.Top) pull.shade else pull.search).retracting)
        }
    }

    @Test fun searchMustBeEnabledAtTouchDownAndAtTheEdge() {
        val pull = FeedPullGesture(100f, .1f) {}
        pull.begin(false)
        assertEquals(0f, pull.overscroll(-120f, true), 0f)
        assertNull(pull.end())
        pull.begin(true)
        assertEquals(0f, pull.overscroll(-120f, false), 0f)
        assertEquals(120f, pull.overscroll(120f, false), 0f)
        assertEquals(PullRelease(PullEdge.Top, true), pull.end())
    }

    @Test fun resolveTopPullActionCoversSplitSwapRtlAndBoundaryValues() {
        // Split shade disabled always opens notifications regardless of side, swap, or RTL.
        for (x in listOf(0f, 0.25f, 0.5f, 0.99f, Float.NaN)) {
            for (swap in listOf(false, true)) {
                for (rtl in listOf(false, true)) {
                    assertEquals(TopPullAction.Notifications, resolveTopPullAction(x, splitShade = false, swapSides = swap, isRtl = rtl))
                }
            }
        }

        // LTR, swap = false: left (< 0.5) = Notifications, right (>= 0.5) = QuickSettings.
        assertEquals(TopPullAction.Notifications, resolveTopPullAction(0f, splitShade = true, swapSides = false, isRtl = false))
        assertEquals(TopPullAction.Notifications, resolveTopPullAction(0.499f, splitShade = true, swapSides = false, isRtl = false))
        assertEquals(TopPullAction.QuickSettings, resolveTopPullAction(0.5f, splitShade = true, swapSides = false, isRtl = false))
        assertEquals(TopPullAction.QuickSettings, resolveTopPullAction(1f, splitShade = true, swapSides = false, isRtl = false))
        assertEquals(TopPullAction.QuickSettings, resolveTopPullAction(Float.NaN, splitShade = true, swapSides = false, isRtl = false))

        // LTR, swap = true: left = QuickSettings, right = Notifications.
        assertEquals(TopPullAction.QuickSettings, resolveTopPullAction(0f, splitShade = true, swapSides = true, isRtl = false))
        assertEquals(TopPullAction.QuickSettings, resolveTopPullAction(0.499f, splitShade = true, swapSides = true, isRtl = false))
        assertEquals(TopPullAction.Notifications, resolveTopPullAction(0.5f, splitShade = true, swapSides = true, isRtl = false))
        assertEquals(TopPullAction.Notifications, resolveTopPullAction(1f, splitShade = true, swapSides = true, isRtl = false))

        // RTL, swap = false: left = QuickSettings, right = Notifications.
        assertEquals(TopPullAction.QuickSettings, resolveTopPullAction(0.25f, splitShade = true, swapSides = false, isRtl = true))
        assertEquals(TopPullAction.Notifications, resolveTopPullAction(0.75f, splitShade = true, swapSides = false, isRtl = true))

        // RTL, swap = true: left = Notifications, right = QuickSettings.
        assertEquals(TopPullAction.Notifications, resolveTopPullAction(0.25f, splitShade = true, swapSides = true, isRtl = true))
        assertEquals(TopPullAction.QuickSettings, resolveTopPullAction(0.75f, splitShade = true, swapSides = true, isRtl = true))
    }

    @Test fun topPullIndicatorFractionCentersWhenOffAndAlignsSidesWhenSplit() {
        assertEquals(0.5f, topPullIndicatorFraction(false, TopPullAction.Notifications, swapSides = false, isRtl = false), 0f)
        assertEquals(0.5f, topPullIndicatorFraction(false, TopPullAction.QuickSettings, swapSides = true, isRtl = true), 0f)

        // LTR normal: Notifications on left (0.25), QuickSettings on right (0.75).
        assertEquals(0.25f, topPullIndicatorFraction(true, TopPullAction.Notifications, swapSides = false, isRtl = false), 0f)
        assertEquals(0.75f, topPullIndicatorFraction(true, TopPullAction.QuickSettings, swapSides = false, isRtl = false), 0f)

        // LTR swapped: QuickSettings on left (0.25), Notifications on right (0.75).
        assertEquals(0.25f, topPullIndicatorFraction(true, TopPullAction.QuickSettings, swapSides = true, isRtl = false), 0f)
        assertEquals(0.75f, topPullIndicatorFraction(true, TopPullAction.Notifications, swapSides = true, isRtl = false), 0f)

        // RTL normal: QuickSettings on left (0.25), Notifications on right (0.75).
        assertEquals(0.25f, topPullIndicatorFraction(true, TopPullAction.QuickSettings, swapSides = false, isRtl = true), 0f)
        assertEquals(0.75f, topPullIndicatorFraction(true, TopPullAction.Notifications, swapSides = false, isRtl = true), 0f)

        // RTL swapped: Notifications on left (0.25), QuickSettings on right (0.75).
        assertEquals(0.25f, topPullIndicatorFraction(true, TopPullAction.Notifications, swapSides = true, isRtl = true), 0f)
        assertEquals(0.75f, topPullIndicatorFraction(true, TopPullAction.QuickSettings, swapSides = true, isRtl = true), 0f)
    }

    @Test fun shadeActionAndFractionLatchOnTopOverscrollAndPreserveAcrossNonPullTaps() {
        val pull = FeedPullGesture(100f, .1f) {}

        // Pull down on the right side for Quick Settings.
        pull.begin(searchEnabled = true, topAction = TopPullAction.QuickSettings, topIndicatorFraction = 0.75f)
        pull.overscroll(110f, searchEnabled = true)
        assertEquals(TopPullAction.QuickSettings, pull.shadeAction)
        assertEquals(0.75f, pull.shadeFraction, 0f)
        assertEquals(PullRelease(PullEdge.Top, armed = true, topAction = TopPullAction.QuickSettings), pull.end())

        // Tapping or pulling bottom search on the opposite side must not jump the fading top pill.
        pull.begin(searchEnabled = true, topAction = TopPullAction.Notifications, topIndicatorFraction = 0.25f)
        assertNull(pull.end())
        assertEquals(TopPullAction.QuickSettings, pull.shadeAction)
        assertEquals(0.75f, pull.shadeFraction, 0f)

        pull.begin(searchEnabled = true, topAction = TopPullAction.Notifications, topIndicatorFraction = 0.25f)
        pull.overscroll(-110f, searchEnabled = true)
        assertEquals(TopPullAction.QuickSettings, pull.shadeAction)
        assertEquals(0.75f, pull.shadeFraction, 0f)
        assertEquals(PullRelease(PullEdge.Bottom, armed = true, topAction = TopPullAction.Notifications), pull.end())

        // Pulling down at the top edge updates shadeAction and shadeFraction to the new side.
        pull.begin(searchEnabled = true, topAction = TopPullAction.Notifications, topIndicatorFraction = 0.25f)
        pull.overscroll(110f, searchEnabled = true)
        assertEquals(TopPullAction.Notifications, pull.shadeAction)
        assertEquals(0.25f, pull.shadeFraction, 0f)
        assertEquals(PullRelease(PullEdge.Top, armed = true, topAction = TopPullAction.Notifications), pull.end())
    }
}
