package app.foyer.ui

import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import app.foyer.MainActivity
import app.foyer.data.AppContent
import app.foyer.data.Edits
import app.foyer.data.HomeItem
import app.foyer.data.HomeLayout
import app.foyer.data.WidgetContent
import app.foyer.graph
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WidgetFrameGestureTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun withSelectedWidget(
        scrollable: Boolean = true,
        openMenu: Boolean = true,
        addSecondWidget: Boolean = false,
        test: (LauncherState, HomeItem, HomeItem?) -> Unit,
    ) {
        val activity = rule.activity
        val graph = activity.graph
        val saved = graph.layout.layout.value
        rule.waitUntil(10_000) { graph.apps.apps.value.isNotEmpty() }
        val app = graph.apps.apps.value.first()
        lateinit var state: LauncherState
        try {
            rule.runOnIdle {
                var base = Edits.add(HomeLayout(seeded = true), WidgetContent(widgetId = 9999, provider = "test/widget"), 1, 1, w = 2, h = 2)
                if (addSecondWidget) {
                    base = Edits.add(base, WidgetContent(widgetId = 9998, provider = "test/widget2"), 3, 1, w = 1, h = 2)
                }
                graph.layout.edit { base }
                activity.setContent {
                    val scope = rememberCoroutineScope()
                    state = remember { LauncherState(graph, scope, activity) }
                    FoyerRoot(state)
                }
            }
            rule.waitForIdle()
            if (scrollable) {
                rule.runOnIdle {
                    val farRow = ((state.viewportCoords!!.size.height / state.cellH).toInt() * 3).coerceAtLeast(12)
                    graph.layout.edit { Edits.add(it, AppContent(app.key), 0, farRow) }
                }
                rule.waitForIdle()
            }
            lateinit var widget: HomeItem
            var secondWidget: HomeItem? = null
            rule.runOnIdle {
                val widgets = graph.layout.layout.value.feed.filter { it.content is WidgetContent }
                widget = widgets.first { (it.content as WidgetContent).widgetId == 9999 }
                secondWidget = widgets.firstOrNull { (it.content as WidgetContent).widgetId == 9998 }
                state.selectedWidget = widget.id
                if (openMenu) {
                    val g = state.gridCoords!!.localToRoot(Offset.Zero)
                    state.showItemMenu(
                        widget,
                        androidx.compose.ui.geometry.Rect(
                            g.x + widget.x * state.cellW, g.y + widget.y * state.cellH,
                            g.x + (widget.x + widget.w) * state.cellW, g.y + (widget.y + widget.h) * state.cellH,
                        ),
                    )
                }
            }
            rule.waitForIdle()
            test(state, widget, secondWidget)
        } finally {
            rule.mainClock.autoAdvance = true
            rule.runOnIdle { graph.layout.edit { saved } }
        }
    }

    @Test fun swipingSelectedWidgetScrollsFeedInsteadOfDragging() = withSelectedWidget(scrollable = true) { state, widget, _ ->
        rule.runOnIdle { assertTrue(state.feedScroll.maxValue > 0) }
        rule.onNodeWithTag("widget-frame-${widget.id}").performTouchInput {
            swipeUp(startY = height * 0.75f, endY = height * 0.1f, durationMillis = 150)
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertNull(state.drag)
            assertTrue("Expected feed to scroll, value=${state.feedScroll.value}", state.feedScroll.value > 0)
            assertNull(state.selectedWidget)
            assertNull(state.menu)
            val current = state.graph.layout.layout.value.feed.first { it.id == widget.id }
            assertEquals(widget.x to widget.y, current.x to current.y)
        }
    }

    @Test fun draggingSelectedWidgetHorizontallyWithoutLongPressDoesNotDrag() = withSelectedWidget(scrollable = false) { state, widget, _ ->
        rule.onNodeWithTag("widget-frame-${widget.id}").performTouchInput {
            swipeRight(startX = width * 0.25f, endX = width * 0.85f, durationMillis = 120)
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertNull(state.drag)
            val current = state.graph.layout.layout.value.feed.first { it.id == widget.id }
            assertEquals(widget.x to widget.y, current.x to current.y)
        }
    }

    @Test fun tappingSelectedWidgetDismissesSelection() = withSelectedWidget(scrollable = false) { state, widget, _ ->
        rule.onNodeWithTag("widget-frame-${widget.id}").performTouchInput { click(center) }
        rule.waitForIdle()
        rule.runOnIdle {
            assertNull(state.selectedWidget)
            assertNull(state.menu)
        }
    }

    @Test fun longPressingSelectedWidgetReopensMenuWithoutFlicker() = withSelectedWidget(scrollable = false, openMenu = false) { state, widget, _ ->
        rule.runOnIdle { assertNull(state.menu) }
        rule.onNodeWithTag("widget-frame-${widget.id}").performTouchInput { longClick(center) }
        rule.waitForIdle()
        lateinit var firstMenu: MenuSpec
        rule.runOnIdle {
            firstMenu = requireNotNull(state.menu)
            assertEquals(widget.id, state.selectedWidget)
            assertNull(state.drag)
        }
        // Long-pressing again while its menu is already shown keeps the same MenuSpec instance.
        rule.onNodeWithTag("widget-frame-${widget.id}").performTouchInput { longClick(center) }
        rule.waitForIdle()
        rule.runOnIdle {
            assertSame(firstMenu, state.menu)
            assertEquals(widget.id, state.selectedWidget)
            assertNull(state.drag)
        }
    }

    @Test fun longPressThenDragMovesSelectedWidget() = withSelectedWidget(scrollable = false) { state, widget, _ ->
        val start = rule.onNodeWithTag("widget-frame-${widget.id}").fetchSemanticsNode().boundsInRoot.center
        rule.mainClock.autoAdvance = false
        rule.onRoot().performTouchInput { down(start) }
        rule.mainClock.advanceTimeBy(650)
        val end = start + Offset(0f, state.cellH * 2)
        rule.onRoot().performTouchInput {
            advanceEventTime(650)
            moveTo(end, 120)
        }
        rule.mainClock.advanceTimeByFrame()
        rule.runOnIdle {
            assertEquals(DragSource.Placed(widget), state.drag?.source)
            assertNull(state.menu)
        }
        rule.onRoot().performTouchInput { up() }
        rule.mainClock.autoAdvance = true
        rule.waitUntil(5_000) { state.drag == null }
        rule.runOnIdle {
            val moved = state.graph.layout.layout.value.feed.first { it.id == widget.id }
            assertEquals(widget.x, moved.x)
            assertEquals(widget.y + 2, moved.y)
            assertEquals(widget.id, state.selectedWidget)
        }
    }

    @Test fun tappingOtherWidgetDismissesSelectionAndMenu() = withSelectedWidget(scrollable = false, addSecondWidget = true) { state, _, otherWidget ->
        val other = requireNotNull(otherWidget)
        rule.onNodeWithTag("widget-dismiss-${other.id}").performTouchInput { click(center) }
        rule.waitForIdle()
        rule.runOnIdle {
            assertNull(state.selectedWidget)
            assertNull(state.menu)
        }
    }

    @Test fun tappingDockWhileWidgetSelectedDismissesWithoutOpeningSearch() = withSelectedWidget(scrollable = false) { state, _, _ ->
        rule.onNodeWithTag("dock").performTouchInput { click(Offset(width / 2f, 8f)) }
        rule.waitForIdle()
        rule.runOnIdle {
            assertNull(state.selectedWidget)
            assertNull(state.menu)
            assertFalse(state.searchOpen)
        }
    }

    @Test fun swipingOtherWidgetScrollsFeedAndDismissesSelection() = withSelectedWidget(scrollable = true, addSecondWidget = true) { state, _, otherWidget ->
        val other = requireNotNull(otherWidget)
        rule.runOnIdle { assertTrue(state.feedScroll.maxValue > 0) }
        rule.onNodeWithTag("widget-dismiss-${other.id}").performTouchInput {
            swipeUp(startY = height * 0.75f, endY = height * 0.1f, durationMillis = 150)
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertTrue("Expected feed to scroll, value=${state.feedScroll.value}", state.feedScroll.value > 0)
            assertNull(state.selectedWidget)
            assertNull(state.menu)
        }
    }

    @Test fun draggingResizeHandleAdjacentToOtherWidgetResizesSelectedWidget() = withSelectedWidget(scrollable = false, addSecondWidget = true) { state, widget, _ ->
        val handle = rule.onNodeWithTag("widget-frame-${widget.id}").fetchSemanticsNode().boundsInRoot.centerRight
        rule.onRoot().performTouchInput {
            down(handle)
            moveTo(handle - Offset(state.cellW, 0f), 150)
            up()
        }
        rule.waitForIdle()
        rule.runOnIdle {
            val resized = state.graph.layout.layout.value.feed.first { it.id == widget.id }
            assertEquals(1, resized.w)
            assertEquals(widget.id, state.selectedWidget)
        }
    }
}
