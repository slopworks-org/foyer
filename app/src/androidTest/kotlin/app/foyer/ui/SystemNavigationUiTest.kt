package app.foyer.ui

import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.espresso.Espresso
import androidx.test.espresso.action.ViewActions
import androidx.test.espresso.matcher.RootMatchers
import androidx.test.espresso.matcher.ViewMatchers
import app.foyer.MainActivity
import app.foyer.R
import app.foyer.data.AppContent
import app.foyer.data.FolderContent
import app.foyer.data.HomeItem
import app.foyer.data.HomeLayout
import app.foyer.data.WidgetContent
import app.foyer.graph
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SystemNavigationUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun withContent(
        layoutBuilder: (List<app.foyer.data.AppInfo>) -> HomeLayout = { apps ->
            HomeLayout(items = listOf(HomeItem(1, AppContent(apps.first().key), 0, 0)), nextId = 2, seeded = true)
        },
        test: (LauncherState) -> Unit,
    ) {
        val activity = rule.activity
        val graph = activity.graph
        val saved = graph.layout.layout.value
        rule.waitUntil(10_000) { graph.apps.apps.value.isNotEmpty() }
        var state: LauncherState? = null
        try {
            rule.runOnIdle {
                graph.layout.edit { layoutBuilder(graph.apps.apps.value) }
                activity.setContent {
                    val scope = rememberCoroutineScope()
                    val created = remember { LauncherState(graph, scope, activity) }
                    state = created
                    FoyerRoot(created)
                }
            }
            rule.waitForIdle()
            test(state!!)
        } finally {
            rule.runOnUiThread {
                state?.cancelDrag()
                state?.dismissOverlays()
                state?.aliasEditor = null
                state?.widgetPickerAt = null
                state?.settingsOpen = false
                state?.closeSearch(animated = false)
                graph.layout.edit { saved }
            }
            rule.mainClock.autoAdvance = true
        }
    }

    private fun scrollableLayout(apps: List<app.foyer.data.AppInfo>, rowsDown: Int = 24): HomeLayout {
        val key = apps.first().key
        return HomeLayout(
            items = listOf(
                HomeItem(1, AppContent(key), 0, 0),
                HomeItem(2, AppContent(key), 0, rowsDown),
            ),
            nextId = 3,
            seeded = true,
        )
    }

    @Test fun backOnIdleAndScrolledHomeIsANoOpAndNeverFinishesActivity() {
        withContent(::scrollableLayout) { state ->
            rule.runOnIdle { assertTrue(state.isHomeIdle) }
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.waitForIdle()
            assertFalse(rule.activity.isFinishing)
            assertFalse(rule.activity.isDestroyed)
            assertTrue(state.isHomeIdle)
            assertEquals(0, state.feedScroll.value)

            rule.runOnIdle {
                assertTrue(state.feedScroll.maxValue > 0)
                runBlocking { state.feedScroll.scrollTo(state.feedScroll.maxValue) }
            }
            val scrolled = state.feedScroll.value
            assertTrue(scrolled > 0)

            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.waitForIdle()
            assertFalse(rule.activity.isFinishing)
            assertFalse(rule.activity.isDestroyed)
            assertTrue(state.isHomeIdle)
            assertEquals(scrolled, state.feedScroll.value)
        }
    }

    @Test fun backClosesOverlaysInPriorityOrderAndNeverFallsThroughWhileClosing() {
        withContent { state ->
            val app = state.graph.apps.apps.value.first()

            // Menu over Search closes only the menu first, then Search, then idle no-op.
            rule.runOnIdle {
                state.openSearch()
                state.showSearchMenu(AppContent(app.key), Rect(0f, 0f, 100f, 100f))
            }
            rule.waitUntil(5_000) { state.searchProgress.value > 0.99f && state.menu != null }
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.runOnIdle {
                assertNull(state.menu)
                assertTrue(state.searchOpen)
            }
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.waitUntil(5_000) { !state.searchOpen && !state.searchActive && state.searchProgress.value <= 0.001f }
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            assertFalse(rule.activity.isFinishing)

            // Settings closing animation must not fall through to finish MainActivity on repeated Back.
            rule.mainClock.autoAdvance = false
            rule.runOnIdle { state.openSettings() }
            rule.mainClock.advanceTimeByFrame()
            rule.runOnIdle { assertTrue(state.settingsOpen) }
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.mainClock.advanceTimeBy(60)
            rule.runOnIdle {
                assertTrue(state.settingsClosing)
                rule.activity.onBackPressedDispatcher.onBackPressed()
            }
            assertFalse(rule.activity.isFinishing)
            rule.mainClock.autoAdvance = true
            rule.waitUntil(5_000) { !state.settingsOpen }

            // WidgetPicker closing animation must not fall through to finish MainActivity on repeated Back.
            rule.mainClock.autoAdvance = false
            rule.runOnIdle { state.widgetPickerAt = 0 to 0 }
            rule.mainClock.advanceTimeByFrame()
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.mainClock.advanceTimeBy(60)
            rule.runOnIdle {
                assertNotNull(state.widgetPickerAt)
                rule.activity.onBackPressedDispatcher.onBackPressed()
            }
            assertFalse(rule.activity.isFinishing)
            rule.mainClock.autoAdvance = true
            rule.waitUntil(5_000) { state.widgetPickerAt == null }

            // AliasDialog dismisses cleanly on Back without finishing MainActivity.
            rule.runOnIdle { state.aliasEditor = app }
            rule.onNodeWithText(rule.activity.getString(R.string.save)).assertIsDisplayed()
            Espresso.onView(ViewMatchers.isRoot())
                .inRoot(RootMatchers.isDialog())
                .perform(ViewActions.closeSoftKeyboard(), ViewActions.pressBack())
            rule.waitUntil(5_000) { state.aliasEditor == null }
            assertFalse(rule.activity.isFinishing)
        }
    }

    @Test fun backClosesCompactFolderAndCancelsDragInOrder() {
        withContent(
            layoutBuilder = { apps ->
                val k = apps.first().key
                HomeLayout(
                    items = listOf(HomeItem(1, FolderContent(listOf(k, k)), 0, 0)),
                    nextId = 2,
                    seeded = true,
                )
            },
        ) { state ->
            rule.runOnIdle { state.openFolder = 1L }
            rule.waitForIdle()
            rule.runOnIdle {
                state.showItemMenu(state.layout.items.single(), Rect(0f, 0f, 100f, 100f))
            }
            rule.waitForIdle()

            // Menu over open folder closes menu first, leaving folder open.
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.runOnIdle {
                assertNull(state.menu)
                assertEquals(1L, state.openFolder)
            }

            // Back closes the compact folder.
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.waitUntil(5_000) { state.openFolder == null }
            assertFalse(rule.activity.isFinishing)

            // Active drag cancels cleanly on Back.
            val widgetItem = HomeItem(99, WidgetContent(99, "pkg/cls"), 0, 0, w = 2, h = 2)
            rule.mainClock.autoAdvance = false
            rule.runOnIdle {
                state.startDrag(DragSession(DragSource.New(widgetItem.content), null, Offset.Zero, Offset(100f, 100f)))
                assertNotNull(state.drag)
            }
            rule.mainClock.advanceTimeByFrame()
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.mainClock.autoAdvance = true
            rule.runOnIdle { assertNull(state.drag) }
            assertFalse(rule.activity.isFinishing)
        }
    }

    @Test fun homeButtonDismissesAllTransientStatesAndScrollsFeedWhenVisibleAndIdle() {
        withContent(::scrollableLayout) { state ->
            val app = state.graph.apps.apps.value.first()
            rule.runOnIdle {
                assertTrue(state.feedScroll.maxValue > 0)
                runBlocking { state.feedScroll.scrollTo(state.feedScroll.maxValue) }
            }
            val scrolled = state.feedScroll.value
            assertTrue(scrolled > 0)

            // Partially dragged Search is dismissed and blocks feed scroll-to-top.
            rule.runOnIdle {
                state.beginSearchDrag(opening = true)
                state.dragSearch(0.35f)
            }
            rule.waitForIdle()
            rule.runOnIdle { state.onHomePressed(wasVisible = true) }
            rule.waitUntil(5_000) { !state.searchActive && state.searchProgress.value <= 0.001f }
            assertEquals(scrolled, state.feedScroll.value)

            // Alias editor is dismissed and blocks feed scroll-to-top.
            rule.runOnIdle { state.aliasEditor = app }
            rule.waitForIdle()
            rule.runOnIdle { state.onHomePressed(wasVisible = true) }
            rule.runOnIdle {
                assertNull(state.aliasEditor)
                assertEquals(scrolled, state.feedScroll.value)
            }

            // Widget selection + active edge resize state are both cleared.
            rule.runOnIdle {
                state.selectedWidget = 5L
                state.draggingWidgetEdge = ResizeEdge.Right
                state.onHomePressed(wasVisible = true)
            }
            rule.runOnIdle {
                assertNull(state.selectedWidget)
                assertNull(state.draggingWidgetEdge)
                assertEquals(scrolled, state.feedScroll.value)
            }

            // Settings + WidgetPicker dismiss cleanly.
            rule.runOnIdle {
                state.widgetPickerAt = 1 to 1
                state.openSettings()
                state.onHomePressed(wasVisible = true)
            }
            rule.runOnIdle {
                assertFalse(state.settingsOpen)
                assertNull(state.widgetPickerAt)
                assertEquals(scrolled, state.feedScroll.value)
            }

            // Returning from another app (wasVisible = false) on idle home does not scroll feed.
            rule.runOnIdle { state.onHomePressed(wasVisible = false) }
            rule.waitForIdle()
            assertEquals(scrolled, state.feedScroll.value)

            // Pressing Home while already visible on idle home scrolls feed smoothly back to top.
            rule.runOnIdle { state.onHomePressed(wasVisible = true) }
            rule.waitUntil(5_000) { state.feedScroll.value == 0 }
            assertTrue(state.isHomeIdle)
        }
    }

    @Test fun standaloneNonDefaultLaunchAllowsBackExitAfterDismissingOverlays() {
        withContent { state ->
            rule.runOnIdle {
                state.isDefaultHome = false
                state.openSettings()
            }
            rule.waitUntil(5_000) { state.settingsOpen }
            rule.runOnIdle {
                assertTrue(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
                rule.activity.onBackPressedDispatcher.onBackPressed()
            }
            rule.waitUntil(5_000) { !state.settingsOpen }

            // On the bare feed of a standalone non-default launch, Back is not swallowed so
            // visitors can return to their previous launcher or screen.
            rule.runOnIdle {
                assertTrue(state.isHomeIdle)
                assertFalse(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
            }

            // Once Foyer becomes the default home app, the root Back handler activates again.
            rule.runOnIdle { state.isDefaultHome = true }
            rule.waitForIdle()
            rule.runOnIdle {
                assertTrue(rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
                rule.activity.onBackPressedDispatcher.onBackPressed()
            }
            assertFalse(rule.activity.isFinishing)
            assertFalse(rule.activity.isDestroyed)
        }
    }

    @Test fun realMainActivityMatchesDefaultHomeBackBehavior() {
        rule.waitForIdle()
        val settingsTitle = rule.activity.getString(R.string.settings_themed_icons)
        // If Settings opened because the test APK is not default HOME, dismiss Settings with Back first.
        if (rule.onAllNodesWithText(settingsTitle).fetchSemanticsNodes().isNotEmpty()) {
            rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.waitUntil(5_000) {
                rule.onAllNodesWithText(settingsTitle).fetchSemanticsNodes().isEmpty()
            }
        }
        val isDefaultHome = app.foyer.system.DefaultHome.isDefault(rule.activity)
        rule.runOnIdle {
            assertEquals(isDefaultHome, rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
        }
    }
}
