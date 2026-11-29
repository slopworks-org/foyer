package app.foyer.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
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
}
