package app.foyer.ui

import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.foyer.MainActivity
import app.foyer.R
import app.foyer.graph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PredictiveBackUpdatesUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun settingsUpdatesBackTransitionReturnsCleanlyAndSettingsClosesToHome() {
        val graph = rule.activity.graph
        lateinit var state: LauncherState
        rule.activity.setContent {
            val scope = rememberCoroutineScope()
            state = remember {
                LauncherState(graph, scope, rule.activity).apply {
                    settingsOpen = true
                    isDefaultHome = true
                }
            }
            FoyerRoot(state)
        }

        val settingsTitle = rule.activity.getString(R.string.action_settings)
        val themedIcons = rule.activity.getString(R.string.settings_themed_icons)
        val updatesTitle = rule.activity.getString(R.string.updates_title)
        val updatesBackDesc = rule.activity.getString(R.string.action_back)

        val originalHeader = rule.onAllNodesWithText(settingsTitle)
            .fetchSemanticsNodes().minBy { it.boundsInRoot.top }.boundsInRoot

        // Open Updates subpage: Settings underneath is not composed at rest.
        rule.onNodeWithText(updatesTitle).performScrollTo().performClick()
        rule.onNodeWithContentDescription(updatesBackDesc).assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText(themedIcons).fetchSemanticsNodes().isEmpty())

        // Back press commits Updates -> Settings smoothly and settles Settings at its exact resting position.
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitUntil(5000) {
            rule.onAllNodesWithContentDescription(updatesBackDesc).fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithText(themedIcons).assertIsDisplayed()
        val settledHeader = rule.onAllNodesWithText(settingsTitle)
            .fetchSemanticsNodes().minBy { it.boundsInRoot.top }.boundsInRoot
        assertEquals(originalHeader.left, settledHeader.left, 1f)
        assertTrue(state.settingsOpen)

        // Back press on Settings commits Settings -> Home.
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitUntil(5000) { !state.settingsOpen }
        assertFalse(state.settingsOpen)
    }
}
