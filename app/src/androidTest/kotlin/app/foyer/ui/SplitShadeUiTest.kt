package app.foyer.ui

import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.LayoutDirection
import app.foyer.MainActivity
import app.foyer.R
import app.foyer.data.HomeLayout
import app.foyer.data.LayoutStore
import app.foyer.data.Settings
import app.foyer.graph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import java.io.File

class SplitShadeUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val json = Json { ignoreUnknownKeys = true; classDiscriminator = "type" }

    private fun withFoyer(
        initialSettings: Settings = Settings(),
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        block: (LauncherState, MutableList<TopPullAction>) -> Unit,
    ) {
        val activity = rule.activity
        val graph = activity.graph
        val saved = graph.layout.layout.value
        val pulls = mutableListOf<TopPullAction>()
        rule.waitUntil(10_000) { graph.apps.apps.value.isNotEmpty() }
        var state: LauncherState? = null
        val actions = object : LauncherActions by activity {
            override fun expandNotifications() {
                pulls += TopPullAction.Notifications
            }

            override fun expandQuickSettings() {
                pulls += TopPullAction.QuickSettings
            }
        }
        val initial = HomeLayout(seeded = true, settings = initialSettings)
        try {
            rule.runOnUiThread {
                graph.layout.edit { initial }
                activity.setContent {
                    val scope = rememberCoroutineScope()
                    val created = remember { LauncherState(graph, scope, actions) }
                    state = created
                    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                        FoyerRoot(created)
                    }
                }
            }
            rule.waitForIdle()
            awaitPersisted(initial)
            block(checkNotNull(state), pulls)
        } finally {
            rule.runOnUiThread {
                state?.settingsOpen = false
                graph.layout.edit { saved }
            }
            awaitPersisted(saved)
        }
    }

    private fun swipeDownAt(xFraction: Float) {
        val feed = rule.onNode(hasScrollAction() and SemanticsMatcher.keyNotDefined(SemanticsActions.ScrollToIndex))
        feed.performTouchInput {
            val x = width * xFraction
            swipe(start = Offset(x, height * 0.2f), end = Offset(x, height * 0.6f), durationMillis = 200)
        }
        rule.waitForIdle()
    }

    private fun awaitPersisted(expected: HomeLayout) {
        val file = File(rule.activity.filesDir, "home.json")
        rule.waitUntil(10_000) {
            !File(file.path + ".new").exists() && !File(file.path + ".bak").exists() &&
                runCatching { json.decodeFromString<HomeLayout>(file.readText()) == expected }.getOrDefault(false)
        }
    }

    @Test fun disabledSplitShadeExpandsNotificationsFromBothSides() = withFoyer(
        initialSettings = Settings(splitShade = false, swapSplitShade = false),
    ) { _, pulls ->
        swipeDownAt(0.25f)
        swipeDownAt(0.75f)
        rule.runOnIdle {
            assertEquals(listOf(TopPullAction.Notifications, TopPullAction.Notifications), pulls)
        }
    }

    @Test fun enabledSplitShadeDispatchesNotificationsLeftAndQuickSettingsRight() = withFoyer(
        initialSettings = Settings(splitShade = true, swapSplitShade = false),
    ) { _, pulls ->
        swipeDownAt(0.25f)
        swipeDownAt(0.75f)
        rule.runOnIdle {
            assertEquals(listOf(TopPullAction.Notifications, TopPullAction.QuickSettings), pulls)
        }
    }

    @Test fun swappedSplitShadeDispatchesQuickSettingsLeftAndNotificationsRight() = withFoyer(
        initialSettings = Settings(splitShade = true, swapSplitShade = true),
    ) { _, pulls ->
        swipeDownAt(0.25f)
        swipeDownAt(0.75f)
        rule.runOnIdle {
            assertEquals(listOf(TopPullAction.QuickSettings, TopPullAction.Notifications), pulls)
        }
    }

    @Test fun rtlSplitShadeMirrorsQuickSettingsLeftAndNotificationsRight() = withFoyer(
        initialSettings = Settings(splitShade = true, swapSplitShade = false),
        layoutDirection = LayoutDirection.Rtl,
    ) { state, pulls ->
        swipeDownAt(0.25f)
        swipeDownAt(0.75f)
        rule.runOnIdle {
            assertEquals(listOf(TopPullAction.QuickSettings, TopPullAction.Notifications), pulls)
            state.settingsOpen = true
        }
        rule.waitForIdle()
        val splitTitle = rule.activity.getString(R.string.settings_split_shade)
        val quickSettingsLeftSubtitle = rule.activity.getString(R.string.settings_split_shade_quick_settings_left)
        rule.onNodeWithText(splitTitle).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(quickSettingsLeftSubtitle).assertIsDisplayed()
    }

    @Test fun settingsTogglesShowSwapOptionUpdateSubtitleAndPersistToHomeJson() = withFoyer(
        initialSettings = Settings(splitShade = false, swapSplitShade = false),
    ) { state, pulls ->
        val graph = rule.activity.graph
        val splitTitle = rule.activity.getString(R.string.settings_split_shade)
        val swapTitle = rule.activity.getString(R.string.settings_split_shade_swap)
        val notificationsLeftSubtitle = rule.activity.getString(R.string.settings_split_shade_notifications_left)
        val quickSettingsLeftSubtitle = rule.activity.getString(R.string.settings_split_shade_quick_settings_left)

        rule.runOnIdle { state.settingsOpen = true }
        rule.waitForIdle()

        rule.onNodeWithText(splitTitle).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(notificationsLeftSubtitle).assertIsDisplayed()
        rule.onNodeWithText(swapTitle).assertDoesNotExist()

        rule.onNodeWithText(splitTitle).performClick()
        rule.waitForIdle()

        val afterSplitOn = HomeLayout(seeded = true, settings = Settings(splitShade = true, swapSplitShade = false))
        rule.runOnIdle { assertEquals(afterSplitOn, graph.layout.layout.value) }
        awaitPersisted(afterSplitOn)

        rule.onNodeWithText(swapTitle).performScrollTo().assertIsDisplayed().performClick()
        rule.waitForIdle()

        val afterSwapOn = HomeLayout(seeded = true, settings = Settings(splitShade = true, swapSplitShade = true))
        rule.runOnIdle { assertEquals(afterSwapOn, graph.layout.layout.value) }
        awaitPersisted(afterSwapOn)
        rule.onNodeWithText(quickSettingsLeftSubtitle).assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(afterSwapOn, LayoutStore(rule.activity, CoroutineScope(Dispatchers.Main)).layout.value)
        }

        // Close Settings and verify live pull-down dispatch reflects the updated settings in Feed.
        rule.runOnIdle { state.settingsOpen = false }
        rule.waitForIdle()
        swipeDownAt(0.25f)
        swipeDownAt(0.75f)
        rule.runOnIdle {
            assertEquals(listOf(TopPullAction.QuickSettings, TopPullAction.Notifications), pulls)
        }

        // Re-open Settings, disable split shade, and verify Swap sides hides and splitShade = false persists.
        rule.runOnIdle { state.settingsOpen = true }
        rule.waitForIdle()
        rule.onNodeWithText(splitTitle).performScrollTo().assertIsDisplayed().performClick()
        rule.waitForIdle()

        val afterSplitOff = HomeLayout(seeded = true, settings = Settings(splitShade = false, swapSplitShade = true))
        rule.runOnIdle {
            assertFalse(graph.layout.layout.value.settings.splitShade)
            assertEquals(afterSplitOff, graph.layout.layout.value)
        }
        awaitPersisted(afterSplitOff)
        rule.onNodeWithText(swapTitle).assertDoesNotExist()
        rule.onNodeWithText(notificationsLeftSubtitle).assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(afterSplitOff, LayoutStore(rule.activity, CoroutineScope(Dispatchers.Main)).layout.value)
        }
    }
}
