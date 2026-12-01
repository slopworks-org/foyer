package app.foyer.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.foyer.MainActivity
import app.foyer.data.HomeLayout
import app.foyer.graph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DockGestureUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun withHome(test: (LauncherState, Float) -> Unit) {
        val activity = rule.activity
        val graph = activity.graph
        val saved = graph.layout.layout.value
        rule.waitUntil(10_000) { graph.apps.apps.value.isNotEmpty() }
        lateinit var state: LauncherState
        try {
            rule.runOnIdle {
                graph.layout.edit { HomeLayout(seeded = true) }
                activity.setContent {
                    val scope = rememberCoroutineScope()
                    state = remember { LauncherState(graph, scope, activity) }
                    FoyerRoot(state)
                }
            }
            rule.waitForIdle()
            var bottomInsetPx = 0f
            rule.runOnIdle {
                val insets = ViewCompat.getRootWindowInsets(activity.window.decorView)
                bottomInsetPx = if (insets != null) {
                    maxOf(
                        insets.getInsets(WindowInsetsCompat.Type.systemGestures()).bottom,
                        insets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures()).bottom,
                        insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom,
                    ).toFloat()
                } else {
                    0f
                }
            }
            test(state, bottomInsetPx)
        } finally {
            rule.runOnIdle {
                state.closeSearch(animated = false)
                graph.layout.edit { saved }
            }
        }
    }

    private fun dispatchWindowMotion(state: LauncherState, downTime: Long, eventTime: Long, action: Int, rootPoint: Offset) {
        rule.runOnUiThread {
            val windowOrigin = state.rootCoords!!.localToWindow(Offset.Zero)
            val event = MotionEvent.obtain(downTime, eventTime, action, rootPoint.x + windowOrigin.x, rootPoint.y + windowOrigin.y, 0)
            try {
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                rule.activity.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
        }
    }

    @Test fun bottomSystemGestureZoneSwipeDoesNotMoveDockOrOpenSearch() = withHome { state, bottomInsetPx ->
        assertTrue("Expected positive bottom system gesture inset on emulator, got $bottomInsetPx", bottomInsetPx > 0f)
        val dockBounds = rule.onNodeWithTag("dock").fetchSemanticsNode().boundsInRoot
        val startY = (dockBounds.bottom - bottomInsetPx * 0.5f).coerceAtLeast(dockBounds.bottom - bottomInsetPx + 2f)
        val downTime = SystemClock.uptimeMillis()
        val x = dockBounds.center.x

        var maxObservedProgress = 0f
        dispatchWindowMotion(state, downTime, downTime, MotionEvent.ACTION_DOWN, Offset(x, startY))
        for (step in 1..10) {
            SystemClock.sleep(16)
            val y = startY - step * 45f
            dispatchWindowMotion(state, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, Offset(x, y))
            rule.runOnIdle {
                maxObservedProgress = maxOf(maxObservedProgress, state.searchProgress.value)
            }
        }
        dispatchWindowMotion(state, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, Offset(x, startY - 450f))
        rule.waitForIdle()

        rule.runOnIdle {
            assertEquals("Dock should not move during bottom system gesture", 0f, maxObservedProgress, 0.0001f)
            assertFalse(state.searchOpen)
            assertFalse(state.searchActive)
            assertEquals(0f, state.searchProgress.value, 0.0001f)
        }
    }

    @Test fun bottomSystemGestureZoneTapDoesNotOpenSearch() = withHome { state, bottomInsetPx ->
        assertTrue("Expected positive bottom system gesture inset on emulator, got $bottomInsetPx", bottomInsetPx > 0f)
        val dock = rule.onNodeWithTag("dock")
        val dockHeight = dock.fetchSemanticsNode().size.height.toFloat()
        dock.performTouchInput {
            click(Offset(centerX, dockHeight - bottomInsetPx * 0.5f))
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertFalse(state.searchOpen)
            assertEquals(0f, state.searchProgress.value, 0.0001f)
        }
    }

    @Test fun tapStartingInBottomGestureZoneAndEndingAboveBoundaryDoesNotOpenSearch() = withHome { state, bottomInsetPx ->
        assertTrue("Expected positive bottom system gesture inset on emulator, got $bottomInsetPx", bottomInsetPx > 0f)
        val dock = rule.onNodeWithTag("dock")
        val dockHeight = dock.fetchSemanticsNode().size.height.toFloat()
        val boundaryY = dockHeight - bottomInsetPx
        dock.performTouchInput {
            // Down just inside the system gesture zone, slight move within touch slop to just above it.
            down(Offset(centerX, boundaryY + 2f))
            moveTo(Offset(centerX, boundaryY - 4f))
            up()
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertFalse(state.searchOpen)
            assertEquals(0f, state.searchProgress.value, 0.0001f)
        }
    }

    @Test fun dockSwipeAboveSystemGestureZoneOpensSearch() = withHome { state, bottomInsetPx ->
        val dock = rule.onNodeWithTag("dock")
        val dockHeight = dock.fetchSemanticsNode().size.height.toFloat()
        val startY = (dockHeight - bottomInsetPx - 40f).coerceAtLeast(dockHeight * 0.25f)
        dock.performTouchInput {
            swipeUp(startY = startY, endY = startY - 420f, durationMillis = 150)
        }
        rule.waitUntil(5_000) { state.searchOpen && state.searchProgress.value > 0.99f }
        rule.runOnIdle { assertTrue(state.searchOpen) }
    }

    @Test fun dockTapAboveSystemGestureZoneOpensSearch() = withHome { state, bottomInsetPx ->
        val dock = rule.onNodeWithTag("dock")
        val dockHeight = dock.fetchSemanticsNode().size.height.toFloat()
        val tapY = (dockHeight - bottomInsetPx - 40f).coerceAtLeast(dockHeight * 0.25f)
        dock.performTouchInput {
            click(Offset(centerX, tapY))
        }
        rule.waitUntil(5_000) { state.searchOpen && state.searchProgress.value > 0.99f }
        rule.runOnIdle { assertTrue(state.searchOpen) }
    }

    @Test fun cancelledDockSwipeRevertsInsteadOfOpeningSearch() = withHome { state, bottomInsetPx ->
        val dockBounds = rule.onNodeWithTag("dock").fetchSemanticsNode().boundsInRoot
        val startY = (dockBounds.bottom - bottomInsetPx - 50f).coerceAtLeast(dockBounds.top + 16f)
        val x = dockBounds.center.x
        val downTime = SystemClock.uptimeMillis()

        // Drag rapidly past 35% of the screen so a normal release would open search, then cancel.
        val dragDistance = state.screenHeight * 0.38f
        dispatchWindowMotion(state, downTime, downTime, MotionEvent.ACTION_DOWN, Offset(x, startY))
        for (step in 1..6) {
            SystemClock.sleep(16)
            val y = startY - dragDistance * (step / 6f)
            dispatchWindowMotion(state, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, Offset(x, y))
        }
        rule.waitUntil(3_000) { state.searchProgress.value > 0.25f }
        dispatchWindowMotion(state, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, Offset(x, startY - dragDistance))

        rule.waitUntil(5_000) { !state.searchOpen && !state.searchActive && state.searchProgress.value <= 0.001f }
        rule.runOnIdle {
            assertFalse(state.searchOpen)
            assertFalse(state.searchActive)
            assertEquals(0f, state.searchProgress.value, 0.001f)
        }
    }

    @Test fun cancelledCloseSearchSwipeKeepsSearchOpen() = withHome { state, _ ->
        rule.runOnIdle { state.openSearch() }
        rule.waitUntil(5_000) { state.searchOpen && state.searchProgress.value > 0.99f }

        // Start on the search field itself so SearchPanel.verticalSwipe owns the downward drag.
        val fieldBounds = rule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        val x = fieldBounds.center.x
        val startY = fieldBounds.center.y
        val dragDistance = state.screenHeight * 0.35f
        val downTime = SystemClock.uptimeMillis()

        dispatchWindowMotion(state, downTime, downTime, MotionEvent.ACTION_DOWN, Offset(x, startY))
        for (step in 1..6) {
            SystemClock.sleep(16)
            val y = startY + dragDistance * (step / 6f)
            dispatchWindowMotion(state, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, Offset(x, y))
        }
        rule.waitUntil(3_000) { state.searchProgress.value < 0.85f }
        dispatchWindowMotion(state, downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, Offset(x, startY + dragDistance))

        rule.waitUntil(5_000) { state.searchOpen && state.searchProgress.value > 0.99f }
        rule.runOnIdle { assertTrue(state.searchOpen) }
    }
}
