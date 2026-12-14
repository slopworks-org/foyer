package app.foyer.ui

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import app.foyer.MainActivity
import app.foyer.R
import app.foyer.data.AppContent
import app.foyer.data.AppInfo
import app.foyer.data.HomeItem
import app.foyer.data.HomeLayout
import app.foyer.graph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FullHomeSettingsUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun fullHomeLayout(apps: List<AppInfo>): HomeLayout {
        val columns = 5
        val rows = 7
        var id = 1L
        val items = buildList {
            for (y in 0 until rows) {
                for (x in 0 until columns) {
                    val app = apps[(y * columns + x) % apps.size]
                    add(HomeItem(id++, AppContent(app.key), x, y))
                }
            }
            for (slot in 0 until columns) {
                val app = apps[slot % apps.size]
                add(HomeItem(id++, AppContent(app.key), slot, 0, dock = true))
            }
        }
        return HomeLayout(items = items, nextId = id, seeded = true)
    }

    private fun withFullHome(test: (LauncherState, Float) -> Unit) {
        val activity = rule.activity
        val graph = activity.graph
        val saved = graph.layout.layout.value
        rule.waitUntil(10_000) { graph.apps.apps.value.isNotEmpty() }
        lateinit var state: LauncherState
        try {
            rule.runOnIdle {
                graph.layout.edit { fullHomeLayout(graph.apps.apps.value) }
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
                state.dismissOverlays()
                state.settingsOpen = false
                state.closeSearch(animated = false)
                graph.layout.edit { saved }
            }
        }
    }

    private fun inMenu(label: String) = hasText(label) and hasAnyAncestor(hasTestTag("menu-overlay"))

    @Test fun searchSettingsButtonOpensSettingsAndHidesWhileTyping() = withFullHome { state, bottomInsetPx ->
        val settingsLabel = rule.activity.getString(R.string.action_settings)
        val themedIconsLabel = rule.activity.getString(R.string.settings_themed_icons)

        val dockBar = rule.onNodeWithTag("dock-search-bar")
        val barBounds = dockBar.fetchSemanticsNode().boundsInRoot
        val rootHeight = rule.onRoot().fetchSemanticsNode().size.height.toFloat()
        val safeRootY = minOf(barBounds.center.y, rootHeight - bottomInsetPx - 8f).coerceAtLeast(barBounds.top + 4f)
        dockBar.performTouchInput { click(Offset(centerX, safeRootY - barBounds.top)) }
        rule.waitUntil(5_000) { state.searchOpen && state.searchProgress.value > 0.99f }

        rule.onNodeWithTag("search-settings-button")
            .assertIsDisplayed()
            .assert(hasContentDescription(settingsLabel))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

        rule.onNode(hasSetTextAction()).performTextInput("a")
        rule.waitForIdle()
        rule.onNodeWithTag("search-settings-button").assertDoesNotExist()
        rule.onNodeWithText("✕").assertIsDisplayed()

        rule.onNodeWithText("✕").performTouchInput { click() }
        rule.waitUntil(5_000) { state.query.isEmpty() }
        rule.onNodeWithTag("search-settings-button").assertIsDisplayed()

        rule.onNodeWithTag("search-settings-button").performClick()
        rule.waitUntil(5_000) {
            state.settingsOpen && !state.searchOpen && !state.searchActive && state.searchProgress.value <= 0.001f
        }
        rule.onNodeWithText(themedIconsLabel).assertIsDisplayed()
        assertFalse(state.searchOpen)
        assertEquals(0f, state.searchProgress.value, 0.001f)
    }

    @Test fun longPressDockSearchBarAboveGestureZoneOpensHomeMenuAndSettings() = withFullHome { state, bottomInsetPx ->
        val widgetsLabel = rule.activity.getString(R.string.action_widgets)
        val wallpaperLabel = rule.activity.getString(R.string.action_wallpaper_style)
        val settingsLabel = rule.activity.getString(R.string.action_settings)
        val themedIconsLabel = rule.activity.getString(R.string.settings_themed_icons)

        val dockBar = rule.onNodeWithTag("dock-search-bar")
        val barBounds = dockBar.fetchSemanticsNode().boundsInRoot
        val rootHeight = rule.onRoot().fetchSemanticsNode().size.height.toFloat()
        val safeRootY = minOf(barBounds.center.y, rootHeight - bottomInsetPx - 8f).coerceAtLeast(barBounds.top + 4f)

        dockBar.performTouchInput { longClick(Offset(centerX, safeRootY - barBounds.top)) }
        rule.waitUntil(5_000) { state.menu != null }
        rule.waitForIdle()

        assertFalse(state.searchOpen)
        assertEquals(0f, state.searchProgress.value, 0.001f)
        rule.onNode(inMenu(widgetsLabel)).assertIsDisplayed()
        rule.onNode(inMenu(wallpaperLabel)).assertIsDisplayed()
        rule.onNode(inMenu(settingsLabel)).assertIsDisplayed()

        rule.onNode(inMenu(settingsLabel)).performClick()
        rule.waitUntil(5_000) { state.settingsOpen && state.menu == null }
        rule.onNodeWithText(themedIconsLabel).assertIsDisplayed()
    }

    @Test fun longPressDockHandleOpensHomeMenuWithoutOpeningSearch() = withFullHome { state, _ ->
        val widgetsLabel = rule.activity.getString(R.string.action_widgets)
        val wallpaperLabel = rule.activity.getString(R.string.action_wallpaper_style)
        val settingsLabel = rule.activity.getString(R.string.action_settings)

        rule.onNodeWithTag("dock-handle").performTouchInput { longClick(center) }
        rule.waitUntil(5_000) { state.menu != null }
        rule.waitForIdle()

        assertFalse(state.searchOpen)
        assertEquals(0f, state.searchProgress.value, 0.001f)
        rule.onNode(inMenu(widgetsLabel)).assertIsDisplayed()
        rule.onNode(inMenu(wallpaperLabel)).assertIsDisplayed()
        rule.onNode(inMenu(settingsLabel)).assertIsDisplayed()
    }

    @Test fun longPressInBottomSystemGestureZoneDoesNotOpenHomeMenuOrSearch() = withFullHome { state, bottomInsetPx ->
        assertTrue("Expected positive bottom system gesture inset on emulator, got $bottomInsetPx", bottomInsetPx > 0f)
        val dockBar = rule.onNodeWithTag("dock-search-bar")
        val barBounds = dockBar.fetchSemanticsNode().boundsInRoot
        val dock = rule.onNodeWithTag("dock")
        val dockBounds = dock.fetchSemanticsNode().boundsInRoot
        val rootHeight = rule.onRoot().fetchSemanticsNode().size.height.toFloat()
        val gestureTop = rootHeight - bottomInsetPx

        if (barBounds.bottom > gestureTop + 2f) {
            val targetRootY = (gestureTop + (barBounds.bottom - gestureTop) * 0.5f).coerceIn(barBounds.top + 2f, barBounds.bottom - 2f)
            dockBar.performTouchInput { longClick(Offset(centerX, targetRootY - barBounds.top)) }
        } else {
            val targetRootY = (dockBounds.bottom - bottomInsetPx * 0.5f).coerceAtLeast(gestureTop + 2f)
            dock.performTouchInput { longClick(Offset(centerX, targetRootY - dockBounds.top)) }
        }
        rule.waitForIdle()

        rule.runOnIdle {
            assertEquals(null, state.menu)
            assertFalse(state.searchOpen)
            assertEquals(0f, state.searchProgress.value, 0.001f)
        }
    }

    @Test fun longPressDockIconOpensOnlyItemMenuNotHomeMenu() = withFullHome { state, _ ->
        val removeLabel = rule.activity.getString(R.string.action_remove)
        val widgetsLabel = rule.activity.getString(R.string.action_widgets)
        val wallpaperLabel = rule.activity.getString(R.string.action_wallpaper_style)

        val dockItem = rule.activity.graph.layout.layout.value.dock.first()
        val iconCenter = rule.runOnIdle { state.appIconBounds.getValue(dockItem.id).center }

        rule.onRoot().performTouchInput { longClick(iconCenter) }
        rule.waitUntil(5_000) { state.menu != null }
        rule.waitForIdle()

        assertTrue(state.isMenuFor(dockItem.id))
        assertFalse(state.searchOpen)
        assertEquals(0f, state.searchProgress.value, 0.001f)
        rule.onNode(inMenu(removeLabel)).assertIsDisplayed()
        rule.onNode(inMenu(widgetsLabel)).assertDoesNotExist()
        rule.onNode(inMenu(wallpaperLabel)).assertDoesNotExist()
    }

    @Test fun dockHomeMenuLongPressRejectsBottomGestureZoneAndOpensAboveIt() {
        val activity = rule.activity
        val graph = activity.graph
        lateinit var state: LauncherState
        var bottomGesturePx = 0f

        rule.runOnIdle {
            activity.setContent {
                val scope = rememberCoroutineScope()
                state = remember { LauncherState(graph, scope, activity) }
                bottomGesturePx = with(LocalDensity.current) { 60.dp.toPx() }
                Box(
                    Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { state.dockSurfaceCoords = it },
                ) {
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(120.dp)
                            .testTag("dock-gesture-surface")
                            .dockHomeMenuLongPress(state) { bottomGesturePx },
                    )
                }
            }
        }
        rule.waitForIdle()

        try {
            val surface = rule.onNodeWithTag("dock-gesture-surface")
            val height = surface.fetchSemanticsNode().size.height.toFloat()

            surface.performTouchInput {
                longClick(Offset(centerX, height - bottomGesturePx * 0.5f))
            }
            rule.waitForIdle()
            rule.runOnIdle { assertNull(state.menu) }

            surface.performTouchInput {
                longClick(Offset(centerX, (height - bottomGesturePx - 24f).coerceAtLeast(8f)))
            }
            rule.waitUntil(5_000) { state.menu != null }
            rule.runOnIdle { assertNotNull(state.menu) }
        } finally {
            rule.runOnIdle {
                state.dismissOverlays()
                state.dockSurfaceCoords = null
            }
        }
    }

    @Test fun applicationPreferencesIntentResolvesToMainActivityAndOpensSettingsOnNewIntent() {
        @Suppress("DEPRECATION")
        val resolved = rule.activity.packageManager.resolveActivity(
            Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(rule.activity.packageName),
            0,
        )
        assertEquals(MainActivity::class.java.name, resolved?.activityInfo?.name)

        val themedIconsLabel = rule.activity.getString(R.string.settings_themed_icons)
        val previousIntent = rule.activity.intent
        try {
            rule.waitForIdle()
            if (rule.onAllNodesWithText(themedIconsLabel).fetchSemanticsNodes().isNotEmpty()) {
                rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
                rule.waitUntil(5_000) {
                    rule.onAllNodesWithText(themedIconsLabel).fetchSemanticsNodes().isEmpty()
                }
            }
            assertTrue(rule.onAllNodesWithText(themedIconsLabel).fetchSemanticsNodes().isEmpty())

            rule.runOnUiThread {
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(
                    rule.activity,
                    Intent(Intent.ACTION_APPLICATION_PREFERENCES),
                )
            }
            rule.waitUntil(5_000) {
                rule.onAllNodesWithText(themedIconsLabel).fetchSemanticsNodes().isNotEmpty()
            }
            rule.onNodeWithText(themedIconsLabel).assertIsDisplayed()
        } finally {
            if (rule.onAllNodesWithText(themedIconsLabel).fetchSemanticsNodes().isNotEmpty()) {
                rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
                rule.waitUntil(5_000) {
                    rule.onAllNodesWithText(themedIconsLabel).fetchSemanticsNodes().isEmpty()
                }
            }
            rule.runOnUiThread { rule.activity.intent = previousIntent }
        }
    }

    @Test fun openingSettingsDuringSearchPullKeepsSearchClosedAfterReleaseOrCancel() = withFullHome { state, _ ->
        rule.runOnIdle { state.openSearch() }
        rule.waitUntil(5_000) { state.searchOpen && state.searchProgress.value > 0.99f }

        rule.runOnIdle {
            state.beginSearchDrag(opening = false)
            state.dragSearch(-0.1f)
            assertTrue(state.searchOpen)
            state.openSettings()
            // Subsequent deltas, release, or cancel from the interrupted pull must be ignored.
            state.dragSearch(-0.05f)
            state.releaseSearchDrag(0f, opening = false)
            state.cancelSearchDrag(opening = false)
        }
        rule.waitUntil(5_000) { state.settingsOpen && !state.searchOpen && state.searchProgress.value <= 0.001f }
        rule.runOnIdle {
            assertTrue(state.settingsOpen)
            assertFalse(state.searchOpen)
            assertFalse(state.searchActive)
            assertEquals(0f, state.searchProgress.value, 0.001f)
        }
    }

    @Test fun repeatedOpenSettingsPreservesActiveSettingsSession() = withFullHome { state, _ ->
        var initialSession = 0
        rule.runOnIdle {
            state.openSettings()
            initialSession = state.settingsSessionId
            state.openSettings()
        }
        rule.waitForIdle()
        rule.runOnIdle {
            assertTrue(state.settingsOpen)
            assertEquals(initialSession, state.settingsSessionId)
        }
    }

    @Test fun openSettingsReplacesClosingSettingsSession() = withFullHome { state, _ ->
        var initialSession = 0
        rule.runOnIdle {
            state.openSettings()
            initialSession = state.settingsSessionId
        }
        rule.waitForIdle()

        // Pause the Compose clock so we can invoke openSettings() mid-exit after predictive back commits.
        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.mainClock.advanceTimeBy(50)
            rule.waitForIdle()
            assertTrue("Expected settings session to be closing after back commit", state.settingsClosing)

            rule.runOnUiThread { state.openSettings() }
            rule.mainClock.advanceTimeBy(450)
            rule.waitForIdle()

            assertTrue("Expected Settings to stay open after replacing the closing session", state.settingsOpen)
            assertFalse(state.settingsClosing)
            assertEquals(initialSession + 1, state.settingsSessionId)
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }
}
