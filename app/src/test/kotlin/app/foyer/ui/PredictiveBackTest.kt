package app.foyer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PredictiveBackTest {
    @Test fun idleLeavesBothLayersUntouched() {
        val closing = predictiveBackClosingTransform(
            gestureProgress = 0f, commitProgress = 0f, committing = false,
            touchYDeltaPx = 120f, heightPx = 1280f, exitShiftPx = 96f,
            displayCornerPx = 64f, fallbackCornerPx = 56f, ltr = true,
        )
        val entering = predictiveBackEnteringTransform(
            gestureProgress = 0f, commitProgress = 0f, committing = false,
            widthPx = 574f, displayCornerPx = 64f, fallbackCornerPx = 56f, ltr = true,
        )
        assertEquals(1f, closing.scale, 1e-4f)
        assertEquals(0f, closing.translationX, 1e-4f)
        assertEquals(0f, closing.translationY, 1e-4f)
        assertEquals(1f, closing.alpha, 1e-4f)
        assertFalse(closing.clip)
        assertEquals(1f, entering.scale, 1e-4f)
        assertEquals(0f, entering.translationX, 1e-4f)
        assertFalse(entering.clip)
        assertEquals(0f, predictiveBackScrimAlpha(0f, 0f, false, PREDICTIVE_BACK_MAX_SCRIM_DARK), 1e-4f)
    }

    @Test fun preCommitCentersClosingCardAndBoundsVerticalDrift() {
        val full = predictiveBackClosingTransform(
            gestureProgress = 1f, commitProgress = 0f, committing = false,
            touchYDeltaPx = 2000f, heightPx = 1280f, exitShiftPx = 96f,
            displayCornerPx = 0f, fallbackCornerPx = 56f, ltr = true,
        )
        assertEquals(PREDICTIVE_BACK_MIN_SCALE, full.scale, 1e-4f)
        assertEquals(0f, full.translationX, 1e-4f)
        assertEquals(1f, full.alpha, 1e-4f)
        assertTrue(full.clip)
        assertEquals(56f, full.cornerRadiusPx, 1e-4f)
        // Even an extreme finger drag never pushes the card into the top or bottom screen edge.
        val halfMargin = 1280f * (1f - PREDICTIVE_BACK_MIN_SCALE) * 0.5f
        assertTrue(full.translationY > 0f)
        assertTrue(full.translationY < halfMargin * 0.5f)
    }

    @Test fun roundedDisplayPeelsFromHardwareCornerWhileFlatRampsSmoothly() {
        val rounded = predictiveBackCornerRadius(0.02f, committing = false, displayCornerPx = 80f, fallbackCornerPx = 56f)
        assertEquals(80f, rounded, 1e-4f)

        val flatStart = predictiveBackCornerRadius(0.05f, committing = false, displayCornerPx = 0f, fallbackCornerPx = 56f)
        val flatSettled = predictiveBackCornerRadius(0.20f, committing = false, displayCornerPx = 0f, fallbackCornerPx = 56f)
        assertTrue(flatStart > 0f && flatStart < 56f)
        assertEquals(56f, flatSettled, 1e-4f)
    }

    @Test fun preCommitEnteringRevealsUnderlayWithParallaxAndScrim() {
        val startLtr = predictiveBackEnteringTransform(0.1f, 0f, false, 1000f, 0f, 56f, ltr = true)
        val peakLtr = predictiveBackEnteringTransform(1f, 0f, false, 1000f, 0f, 56f, ltr = true)
        assertTrue(startLtr.translationX < peakLtr.translationX && peakLtr.translationX < 0f)
        assertTrue(startLtr.scale < peakLtr.scale && peakLtr.scale < 1f)

        val peakRtl = predictiveBackEnteringTransform(1f, 0f, false, 1000f, 0f, 56f, ltr = false)
        assertEquals(-peakLtr.translationX, peakRtl.translationX, 1e-3f)

        val scrimStart = predictiveBackScrimAlpha(0.1f, 0f, false, PREDICTIVE_BACK_MAX_SCRIM_DARK)
        val scrimPeak = predictiveBackScrimAlpha(1f, 0f, false, PREDICTIVE_BACK_MAX_SCRIM_DARK)
        assertTrue(scrimStart > scrimPeak && scrimPeak > 0.6f)
    }

    @Test fun postCommitFadesClosingEarlyAndSettlesEnteringCleanly() {
        val closingMid = predictiveBackClosingTransform(
            gestureProgress = 1f, commitProgress = 0.15f, committing = true,
            touchYDeltaPx = 0f, heightPx = 1280f, exitShiftPx = 96f,
            displayCornerPx = 64f, fallbackCornerPx = 56f, ltr = true,
        )
        val closingGone = predictiveBackClosingTransform(
            gestureProgress = 1f, commitProgress = 0.35f, committing = true,
            touchYDeltaPx = 0f, heightPx = 1280f, exitShiftPx = 96f,
            displayCornerPx = 64f, fallbackCornerPx = 56f, ltr = true,
        )
        assertTrue(closingMid.alpha in 0.1f..0.9f)
        assertTrue(closingMid.translationX > 0f)
        assertEquals(0f, closingGone.alpha, 1e-4f)

        val closingRtl = predictiveBackClosingTransform(
            gestureProgress = 1f, commitProgress = 0.15f, committing = true,
            touchYDeltaPx = 0f, heightPx = 1280f, exitShiftPx = 96f,
            displayCornerPx = 64f, fallbackCornerPx = 56f, ltr = false,
        )
        assertEquals(-closingMid.translationX, closingRtl.translationX, 1e-3f)

        val enteringDone = predictiveBackEnteringTransform(1f, 1f, true, 1000f, 64f, 56f, ltr = true)
        assertEquals(1f, enteringDone.scale, 1e-4f)
        assertEquals(0f, enteringDone.translationX, 1e-4f)
        assertFalse(enteringDone.clip)
        assertEquals(0f, predictiveBackScrimAlpha(1f, 1f, true, PREDICTIVE_BACK_MAX_SCRIM_DARK), 1e-4f)
    }

    @Test fun nonPredictiveCommitStillAnimatesFromZeroGestureProgress() {
        val closing = predictiveBackClosingTransform(
            gestureProgress = 0f, commitProgress = 0.15f, committing = true,
            touchYDeltaPx = 0f, heightPx = 1280f, exitShiftPx = 96f,
            displayCornerPx = 0f, fallbackCornerPx = 56f, ltr = true,
        )
        val enteringStart = predictiveBackEnteringTransform(0f, 0f, true, 1000f, 0f, 56f, ltr = true)
        val enteringEnd = predictiveBackEnteringTransform(0f, 1f, true, 1000f, 0f, 56f, ltr = true)
        assertTrue(closing.translationX > 0f)
        assertTrue(closing.alpha < 1f)
        assertTrue(enteringStart.translationX < 0f && enteringStart.scale < 1f)
        assertEquals(0f, enteringEnd.translationX, 1e-4f)
        assertEquals(1f, enteringEnd.scale, 1e-4f)
    }

    @Test fun scrimLevelsMatchThemeAndBackdrop() {
        assertEquals(PREDICTIVE_BACK_MAX_SCRIM_DARK, predictiveBackMaxScrim(darkTheme = true, overHome = false), 1e-4f)
        assertEquals(PREDICTIVE_BACK_MAX_SCRIM_HOME_DARK, predictiveBackMaxScrim(darkTheme = true, overHome = true), 1e-4f)
        assertEquals(PREDICTIVE_BACK_MAX_SCRIM_LIGHT, predictiveBackMaxScrim(darkTheme = false, overHome = false), 1e-4f)
        assertEquals(PREDICTIVE_BACK_MAX_SCRIM_LIGHT, predictiveBackMaxScrim(darkTheme = false, overHome = true), 1e-4f)
    }
}
