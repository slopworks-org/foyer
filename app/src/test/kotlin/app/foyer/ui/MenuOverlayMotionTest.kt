package app.foyer.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuOverlayMotionTest {
    @Test fun initialHeightMatchesSingleAndStackedCardLayouts() {
        assertEquals(0.dp, menuInitialHeight(shortcutsCount = 0, actionsCount = 0))
        // Single actions card: 3 * 52dp + 8dp pad + 8dp tail + 4dp spacing = 176dp
        assertEquals(176.dp, menuInitialHeight(shortcutsCount = 0, actionsCount = 3))
        // Stacked cards (2 shortcuts open + 1 folded actions header):
        // (2 * 52 + 8) + (52 + 8 + 4) + 8 + 4 = 188dp
        assertEquals(188.dp, menuInitialHeight(shortcutsCount = 2, actionsCount = 6))
    }

    @Test fun cardHeightInterpolatesAndBoundsCollapseUndershoot() {
        assertEquals(120, menuCardHeightPx(foldedHeightPx = 120, expandedHeightPx = 640, expand = 0f))
        assertEquals(640, menuCardHeightPx(foldedHeightPx = 120, expandedHeightPx = 640, expand = 1f))
        assertEquals(380, menuCardHeightPx(foldedHeightPx = 120, expandedHeightPx = 640, expand = 0.5f))

        // Subtle spring overshoot expands slightly past target height.
        assertTrue(menuCardHeightPx(120, 640, expand = 1.02f) > 640)
        // Extreme negative undershoot never crushes the folded header below its floor.
        val floor = (120 * MENU_CARD_MIN_HEIGHT_FRACTION).toInt()
        assertTrue(menuCardHeightPx(120, 640, expand = -0.5f) >= floor)
    }

    @Test fun popupYKeepsAnchorPinnedAndClampsToScreenBounds() {
        // Above anchor: bottom edge stays pinned at anchorTop - gap as height grows.
        val shortY = menuPopupY(
            anchorTop = 1000f, anchorBottom = 1120f, popupHeight = 300f,
            screenHeight = 2000f, gap = 12f, margin = 24f, above = true,
        )
        val tallY = menuPopupY(
            anchorTop = 1000f, anchorBottom = 1120f, popupHeight = 600f,
            screenHeight = 2000f, gap = 12f, margin = 24f, above = true,
        )
        assertEquals(1000f - 12f, shortY + 300f, 1e-3f)
        assertEquals(1000f - 12f, tallY + 600f, 1e-3f)

        // Clamps to top margin when expanding taller than the room above the anchor.
        val clampedTop = menuPopupY(
            anchorTop = 400f, anchorBottom = 520f, popupHeight = 600f,
            screenHeight = 2000f, gap = 12f, margin = 24f, above = true,
        )
        assertEquals(24f, clampedTop, 1e-3f)

        // Below anchor: top edge stays pinned at anchorBottom + gap, clamped at bottom margin.
        val belowY = menuPopupY(
            anchorTop = 200f, anchorBottom = 320f, popupHeight = 400f,
            screenHeight = 2000f, gap = 12f, margin = 24f, above = false,
        )
        assertEquals(332f, belowY, 1e-3f)
        val clampedBottom = menuPopupY(
            anchorTop = 1600f, anchorBottom = 1720f, popupHeight = 500f,
            screenHeight = 2000f, gap = 12f, margin = 24f, above = false,
        )
        assertEquals(2000f - 500f - 24f, clampedBottom, 1e-3f)
    }

    @Test fun popupTransformEmergesFromAnchorSideAndClampsAlpha() {
        val closedAbove = menuPopupTransform(scaleProgress = 0f, alphaProgress = 0f, travelPx = 30f, above = true)
        assertEquals(MENU_MIN_SCALE, closedAbove.scale, 1e-4f)
        assertEquals(30f, closedAbove.translationY, 1e-4f)
        assertEquals(0f, closedAbove.alpha, 1e-4f)

        val closedBelow = menuPopupTransform(scaleProgress = 0f, alphaProgress = 0f, travelPx = 30f, above = false)
        assertEquals(-30f, closedBelow.translationY, 1e-4f)

        val settled = menuPopupTransform(scaleProgress = 1f, alphaProgress = 1f, travelPx = 30f, above = true)
        assertEquals(1f, settled.scale, 1e-4f)
        assertEquals(0f, settled.translationY, 1e-4f)
        assertEquals(1f, settled.alpha, 1e-4f)

        val overshoot = menuPopupTransform(scaleProgress = 1.03f, alphaProgress = 1.2f, travelPx = 30f, above = true)
        assertTrue(overshoot.scale > 1f)
        assertEquals(1f, overshoot.alpha, 1e-4f)
    }

    @Test fun cardCrossfadeClearsLeavingContentBeforeIncomingAppears() {
        assertTrue(MENU_CARD_FOLDED_OUT_MS < MENU_CARD_EXPANDED_IN_DELAY_MS)
        assertTrue(MENU_CARD_EXPANDED_OUT_MS < MENU_CARD_FOLDED_IN_DELAY_MS)
    }

    @Test fun popupXShiftsOutwardForIconsSoTailSitsOnFlatEdge() {
        val menuW = MENU_WIDTH.value
        val corner = MENU_CARD_CORNER.value
        val tailHalf = TAIL_W.value / 2f
        val minInset = TAIL_MIN_INSET.value
        val margin = 12f
        val screenW = 412f

        // Leftmost 5-column icon (48dp wide, center at 50dp): shifts left from 26dp to 16dp
        // so the tail points dead-center at the icon while its full base stays past the 28dp corner.
        val leftX = menuPopupX(26f, 74f, menuW, screenW, margin, minInset)
        val leftTail = menuTailCenterX(50f, leftX, menuW, minInset)!!
        assertEquals(50f, leftX + leftTail, 1e-3f)
        assertTrue(leftTail - tailHalf >= corner - 1e-3f)
        assertTrue(leftTail + tailHalf <= menuW - corner + 1e-3f)

        // Rightmost 5-column icon (48dp wide, center at 362dp): symmetric mirror on the right edge.
        val rightX = menuPopupX(338f, 386f, menuW, screenW, margin, minInset)
        val rightTail = menuTailCenterX(362f, rightX, menuW, minInset)!!
        assertEquals(362f, rightX + rightTail, 1e-3f)
        assertTrue(rightTail - tailHalf >= corner - 1e-3f)
        assertTrue(rightTail + tailHalf <= menuW - corner + 1e-3f)
    }

    @Test fun popupTailClampsToFlatEdgeWhenPopupHitsScreenMargin() {
        val menuW = MENU_WIDTH.value
        val corner = MENU_CARD_CORNER.value
        val tailHalf = TAIL_W.value / 2f
        val minInset = TAIL_MIN_INSET.value
        val margin = 12f
        val narrowScreenW = 360f

        // On a narrow 360dp screen the leftmost icon center (44dp) hits the 12dp screen margin,
        // leaving 32dp from popup left; the tail clamps to minInset (34dp) instead of overhanging.
        val leftX = menuPopupX(23f, 65f, menuW, narrowScreenW, margin, minInset)
        assertEquals(margin, leftX, 1e-3f)
        val leftTail = menuTailCenterX(44f, leftX, menuW, minInset)!!
        assertEquals(minInset, leftTail, 1e-3f)
        assertTrue(leftTail - tailHalf >= corner - 1e-3f)

        // Symmetric right-edge clamp.
        val rightX = menuPopupX(295f, 337f, menuW, narrowScreenW, margin, minInset)
        assertEquals(narrowScreenW - menuW - margin, rightX, 1e-3f)
        val rightTail = menuTailCenterX(316f, rightX, menuW, minInset)!!
        assertEquals(menuW - minInset, rightTail, 1e-3f)
        assertTrue(rightTail + tailHalf <= menuW - corner + 1e-3f)
    }

    @Test fun wideAnchorKeepsEdgeAlignmentAndOutOfRangeHidesTail() {
        val menuW = MENU_WIDTH.value
        val minInset = TAIL_MIN_INSET.value
        val margin = 12f
        val screenW = 412f

        // Wide widget (160dp): anchor center is already 80dp past anchorLeft, so edge stays flush.
        val widgetX = menuPopupX(20f, 180f, menuW, screenW, margin, minInset)
        assertEquals(20f, widgetX, 1e-3f)
        assertEquals(80f, menuTailCenterX(100f, widgetX, menuW, minInset)!!, 1e-3f)

        // Anchor center outside popup horizontal span omits the tail.
        assertNull(menuTailCenterX(anchorCenterX = 5f, popupX = 20f, menuWidth = menuW, tailMinInset = minInset))
        assertNull(menuTailCenterX(anchorCenterX = 250f, popupX = 20f, menuWidth = menuW, tailMinInset = minInset))
    }
}
