package app.foyer.ui

import android.content.pm.ShortcutInfo
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.foyer.MainActivity
import app.foyer.R
import app.foyer.data.ShortcutEntry
import app.foyer.graph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MenuOverlayAnimationTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun sampleMenu(): MenuSpec {
        val ctx = rule.activity
        val shortcuts = listOf(
            ShortcutEntry(
                key = "s/0/${ctx.packageName}/event",
                info = ShortcutInfo.Builder(ctx, "event").setShortLabel("New event").build(),
                userSerial = 0L,
                appLabel = "Calendar",
            ),
            ShortcutEntry(
                key = "s/0/${ctx.packageName}/task",
                info = ShortcutInfo.Builder(ctx, "task").setShortLabel("New task").build(),
                userSerial = 0L,
                appLabel = "Calendar",
            ),
        )
        val actions = listOf(
            MenuAction(R.string.action_app_info, MenuIcons.Info) {},
            MenuAction(R.string.action_aliases, MenuIcons.Edit) {},
            MenuAction(R.string.action_widgets, MenuIcons.Widgets) {},
            MenuAction(R.string.action_remove, MenuIcons.Close) {},
            MenuAction(R.string.action_uninstall, MenuIcons.Delete) {},
        )
        // Anchor near lower-right of the screen so the popup opens above it.
        return MenuSpec(Rect(620f, 1300f, 780f, 1460f), shortcuts = shortcuts, actions = actions, onIcon = true)
    }

    @Test fun popupAnimatesOpenSwapsCardsWithPinnedAnchorAndAnimatesClose() {
        val graph = rule.activity.graph
        lateinit var state: LauncherState

        rule.activity.setContent {
            val scope = rememberCoroutineScope()
            state = remember { LauncherState(graph, scope, rule.activity) }
            FoyerTheme(themedIcons = false) {
                MenuOverlay(state)
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false

        val actionsHeader = rule.activity.getString(R.string.menu_actions)
        val shortcutsHeader = rule.activity.getString(R.string.menu_shortcuts)
        val appInfo = rule.activity.getString(R.string.action_app_info)
        val uninstall = rule.activity.getString(R.string.action_uninstall)

        // Open the popup and sample mid-open vs settled geometry.
        rule.runOnUiThread { state.menu = sampleMenu() }
        rule.mainClock.advanceTimeBy(32)
        rule.waitForIdle()
        val openingBounds = rule.onNodeWithText("New event").fetchSemanticsNode().boundsInRoot

        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
        val settledShortcutsBounds = rule.onNodeWithText("New event").fetchSemanticsNode().boundsInRoot
        val settledHeaderBounds = rule.onNodeWithText(actionsHeader).fetchSemanticsNode().boundsInRoot
        val initialBottom = rule.onNodeWithText("New task").fetchSemanticsNode().boundsInRoot.bottom
        assertTrue(
            "Popup should grow from smaller scale during open: opening=${openingBounds.width} settled=${settledShortcutsBounds.width}",
            openingBounds.width < settledShortcutsBounds.width,
        )
        // Actions rows are not composed while folded.
        assertTrue(rule.onAllNodesWithText(appInfo).fetchSemanticsNodes().isEmpty())

        // Swap to Actions: cards morph smoothly without jumping to final height in one frame.
        rule.onNodeWithText(actionsHeader).performClick()
        rule.mainClock.advanceTimeBy(110)
        rule.waitForIdle()
        val midSwapAppInfoTop = rule.onNodeWithText(appInfo).fetchSemanticsNode().boundsInRoot.top

        rule.mainClock.advanceTimeBy(450)
        rule.waitForIdle()
        rule.onNodeWithText(appInfo).assertIsDisplayed()
        rule.onNodeWithText(uninstall).assertIsDisplayed()
        rule.onNodeWithText(shortcutsHeader).assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("New event").fetchSemanticsNodes().isEmpty())

        val settledAppInfoTop = rule.onNodeWithText(appInfo).fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            "Actions card should expand progressively upward: initialHeaderTop=${settledHeaderBounds.top}, mid=$midSwapAppInfoTop, settled=$settledAppInfoTop",
            midSwapAppInfoTop < settledHeaderBounds.top && midSwapAppInfoTop > settledAppInfoTop,
        )
        // Bottom edge stays pinned above the icon across the swap.
        val afterSwapBottom = rule.onNodeWithText(shortcutsHeader).fetchSemanticsNode().boundsInRoot.bottom
        assertEquals(initialBottom, afterSwapBottom, 6f)

        // Swap back to Shortcuts and settle.
        rule.onNodeWithText(shortcutsHeader).performClick()
        rule.mainClock.advanceTimeBy(550)
        rule.waitForIdle()
        rule.onNodeWithText("New event").assertIsDisplayed()
        rule.onNodeWithText(actionsHeader).assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText(appInfo).fetchSemanticsNodes().isEmpty())

        // Dismiss: popup remains visible while animating out, shrinks, then unmounts cleanly.
        val beforeCloseBounds = rule.onNodeWithText("New event").fetchSemanticsNode().boundsInRoot
        rule.runOnUiThread { state.menu = null }
        rule.mainClock.advanceTimeBy(96)
        rule.waitForIdle()
        val closingBounds = rule.onNodeWithText("New event").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Popup should shrink while closing: before=${beforeCloseBounds.width} closing=${closingBounds.width}",
            closingBounds.width < beforeCloseBounds.width,
        )

        rule.mainClock.advanceTimeBy(250)
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("New event").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText(actionsHeader).fetchSemanticsNodes().isEmpty())
    }

    @Test fun openingNewMenuWhileClosingSwitchesImmediately() {
        val graph = rule.activity.graph
        lateinit var state: LauncherState

        rule.activity.setContent {
            val scope = rememberCoroutineScope()
            state = remember { LauncherState(graph, scope, rule.activity) }
            FoyerTheme(themedIcons = false) {
                MenuOverlay(state)
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false

        rule.runOnUiThread { state.menu = sampleMenu() }
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
        rule.onNodeWithText("New event").assertIsDisplayed()

        // Start closing, then immediately open a different single-card menu mid-close.
        rule.runOnUiThread { state.menu = null }
        rule.mainClock.advanceTimeBy(64)
        rule.waitForIdle()

        val replacement = MenuSpec(
            Rect(200f, 1200f, 360f, 1360f),
            actions = listOf(MenuAction(R.string.action_settings, MenuIcons.Settings) {}),
            onIcon = true,
        )
        rule.runOnUiThread { state.menu = replacement }
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()

        rule.onNodeWithText(rule.activity.getString(R.string.action_settings)).assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("New event").fetchSemanticsNodes().isEmpty())
    }
}
