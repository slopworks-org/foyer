package app.foyer.system

import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.activity.compose.setContent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.foyer.MainActivity
import app.foyer.ui.WidgetDismissOverlay
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class FoyerWidgetHostViewTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun mountWidgetInFeed(
        setupChild: (FoyerWidgetHostView) -> Unit,
    ): Mounted {
        val scroll = ScrollState(0)
        var longPresses = 0
        var dragStarts = 0
        var dragMoves = 0
        val dragEnds = mutableListOf<Boolean>()
        lateinit var host: FoyerWidgetHostView

        rule.activity.setContent {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll),
            ) {
                Box(Modifier.fillMaxWidth().height(260.dp).testTag("widget")) {
                    AndroidView(
                        factory = { ctx ->
                            FoyerWidgetHostView(ctx).apply {
                                setupChild(this)
                                onLongPress = { longPresses++ }
                                onDragStart = { _, _ -> dragStarts++ }
                                onDragMove = { _, _ -> dragMoves++ }
                                onDragEnd = { completed -> dragEnds += completed }
                                host = this
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(Modifier.fillMaxWidth().height(1600.dp))
            }
        }
        rule.waitForIdle()
        return Mounted(
            scroll = scroll,
            host = { host },
            longPresses = { longPresses },
            dragStarts = { dragStarts },
            dragMoves = { dragMoves },
            dragEnds = { dragEnds.toList() },
        )
    }

    private class Mounted(
        val scroll: ScrollState,
        val host: () -> FoyerWidgetHostView,
        val longPresses: () -> Int,
        val dragStarts: () -> Int,
        val dragMoves: () -> Int,
        val dragEnds: () -> List<Boolean>,
    )

    @Test fun liftAfterLongPressDoesNotGrabOnNextScroll() {
        var childClicks = 0
        val mounted = mountWidgetInFeed { host ->
            val child = View(host.context).apply {
                isClickable = true
                setOnClickListener { childClicks++ }
            }
            host.addView(child, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        val holdMs = ViewConfiguration.getLongPressTimeout().toLong() + 150L
        val widget = rule.onNodeWithTag("widget")

        // Long-press and lift without dragging (the exact sequence that used to leave longPressed stuck).
        widget.performTouchInput { down(center) }
        Thread.sleep(holdMs)
        rule.waitForIdle()
        widget.performTouchInput { up() }
        rule.waitForIdle()

        assertEquals(1, mounted.longPresses())
        assertEquals(0, mounted.dragStarts())
        assertEquals(0, childClicks)

        // Immediately swipe vertically on the same widget to scroll the feed.
        widget.performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.1f, durationMillis = 120) }
        rule.waitForIdle()

        assertEquals(0, mounted.dragStarts())
        assertTrue("Expected feed to scroll, value=${mounted.scroll.value}", mounted.scroll.value > 0)
    }

    @Test fun tappingNonClickableWidgetAreaDoesNotTriggerDelayedLongPressOrGhostDrag() {
        val mounted = mountWidgetInFeed { host ->
            val inert = View(host.context).apply { isClickable = false }
            host.addView(inert, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        val holdMs = ViewConfiguration.getLongPressTimeout().toLong() + 150L
        val widget = rule.onNodeWithTag("widget")

        // Brief tap on a non-clickable part of the widget, then wait past the long-press timeout.
        widget.performTouchInput { click(center) }
        Thread.sleep(holdMs)
        rule.waitForIdle()

        assertEquals(0, mounted.longPresses())
        assertEquals(0, mounted.dragStarts())

        // A subsequent swipe must scroll cleanly instead of grabbing the widget.
        widget.performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.1f, durationMillis = 120) }
        rule.waitForIdle()

        assertEquals(0, mounted.dragStarts())
        assertTrue("Expected feed to scroll, value=${mounted.scroll.value}", mounted.scroll.value > 0)
    }

    @Test fun scrollableChildDisallowingInterceptCancelsLongPressOnMoveAndUp() {
        val mounted = mountWidgetInFeed { host ->
            val scrollableChild = object : View(host.context) {
                override fun onTouchEvent(event: MotionEvent): Boolean {
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    return true
                }
            }
            host.addView(scrollableChild, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        val holdMs = ViewConfiguration.getLongPressTimeout().toLong() + 150L
        val widget = rule.onNodeWithTag("widget")

        widget.performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f, durationMillis = 120) }
        Thread.sleep(holdMs)
        rule.waitForIdle()

        assertEquals(0, mounted.longPresses())
        assertEquals(0, mounted.dragStarts())

        // Touching again must not start dragging immediately.
        widget.performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f, durationMillis = 120) }
        rule.waitForIdle()

        assertEquals(0, mounted.dragStarts())
    }

    @Test fun longPressThenDragStillWorksAndCleansUpAfterwards() {
        val mounted = mountWidgetInFeed { host ->
            val child = View(host.context).apply { isClickable = true }
            host.addView(child, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        val holdMs = ViewConfiguration.getLongPressTimeout().toLong() + 150L
        val widget = rule.onNodeWithTag("widget")

        widget.performTouchInput { down(center) }
        Thread.sleep(holdMs)
        rule.waitForIdle()
        widget.performTouchInput {
            moveBy(Offset(0f, 120f))
            moveBy(Offset(40f, 40f))
            up()
        }
        rule.waitForIdle()

        assertEquals(1, mounted.longPresses())
        assertEquals(1, mounted.dragStarts())
        assertTrue(mounted.dragMoves() >= 1)
        assertEquals(listOf(true), mounted.dragEnds())

        // Following swipe scrolls normally instead of re-entering drag.
        widget.performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.1f, durationMillis = 120) }
        rule.waitForIdle()

        assertEquals(1, mounted.dragStarts())
        assertTrue("Expected feed to scroll, value=${mounted.scroll.value}", mounted.scroll.value > 0)
    }

    private class DismissMounted(
        val scroll: ScrollState,
        val isBlocked: () -> Boolean,
        val dismissCount: () -> Int,
        val childClicks: () -> Int,
    )

    private fun mountWithDismissOverlay(setupChild: (FoyerWidgetHostView, () -> Unit) -> Unit): DismissMounted {
        val scroll = ScrollState(0)
        var blocked by mutableStateOf(true)
        var dismissCount = 0
        var childClicks = 0

        rule.activity.setContent {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll),
            ) {
                Box(Modifier.fillMaxWidth().height(260.dp).testTag("widget")) {
                    AndroidView(
                        factory = { ctx ->
                            FoyerWidgetHostView(ctx).apply {
                                setupChild(this) { childClicks++ }
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (blocked) {
                        WidgetDismissOverlay(
                            onDismiss = {
                                dismissCount++
                                blocked = false
                            },
                            modifier = Modifier.testTag("dismiss-overlay"),
                        )
                    }
                }
                Spacer(Modifier.fillMaxWidth().height(1600.dp))
            }
        }
        rule.waitForIdle()
        return DismissMounted(
            scroll = scroll,
            isBlocked = { blocked },
            dismissCount = { dismissCount },
            childClicks = { childClicks },
        )
    }

    @Test fun dismissOverlayInterceptsClickableWidgetAndPassesThroughAfterDismiss() {
        val mounted = mountWithDismissOverlay { host, onChildClick ->
            val child = View(host.context).apply {
                isClickable = true
                setOnClickListener { onChildClick() }
            }
            host.addView(child, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }

        val widget = rule.onNodeWithTag("widget")
        widget.performTouchInput { click(center) }
        rule.waitForIdle()
        assertEquals(1, mounted.dismissCount())
        assertFalse(mounted.isBlocked())
        assertEquals(0, mounted.childClicks())

        widget.performTouchInput { click(center) }
        rule.waitForIdle()
        assertEquals(1, mounted.dismissCount())
        assertEquals(1, mounted.childClicks())
    }

    @Test fun dismissOverlayAllowsParentScrollOverScrollableWidgetWithoutDismissing() {
        val mounted = mountWithDismissOverlay { host, onChildClick ->
            val scrollableChild = object : View(host.context) {
                init {
                    isClickable = true
                    setOnClickListener { onChildClick() }
                }

                override fun onTouchEvent(event: MotionEvent): Boolean {
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    return true
                }
            }
            host.addView(scrollableChild, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }

        rule.onNodeWithTag("widget").performTouchInput {
            swipeUp(startY = height * 0.8f, endY = height * 0.1f, durationMillis = 120)
        }
        rule.waitForIdle()

        assertTrue("Expected feed to scroll, value=${mounted.scroll.value}", mounted.scroll.value > 0)
        assertTrue(mounted.isBlocked())
        assertEquals(0, mounted.dismissCount())
        assertEquals(0, mounted.childClicks())
    }
}
