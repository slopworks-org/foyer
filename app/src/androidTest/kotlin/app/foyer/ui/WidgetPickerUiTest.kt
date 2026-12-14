package app.foyer.ui

import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import app.foyer.MainActivity
import app.foyer.R
import app.foyer.data.HomeLayout
import app.foyer.graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.text.Collator

class WidgetPickerUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun inWidgetList(label: String) = hasText(label) and hasAnyAncestor(hasTestTag("widget-picker-list"))

    @Test fun widgetPickerLoadsRealProvidersFiltersSearchAndHidesHyperOsPromptOnStockAndroid() {
        val activity = rule.activity
        val graph = activity.graph
        val saved = graph.layout.layout.value
        rule.waitUntil(10_000) { graph.apps.loaded.value && graph.apps.apps.value.isNotEmpty() }

        val widgets = runBlocking(Dispatchers.IO) { graph.loadWidgets() }
        assertTrue("Expected at least one widget provider on emulator", widgets.isNotEmpty())
        val collator = Collator.getInstance()
        val firstGroupLabel = widgets
            .groupBy { "${it.userSerial}/${it.info.provider.packageName}" }
            .values
            .map { it.first().appLabel }
            .sortedWith(collator)
            .first()

        var state: LauncherState? = null
        try {
            rule.runOnIdle {
                graph.layout.edit { HomeLayout(seeded = true) }
                activity.setContent {
                    val scope = rememberCoroutineScope()
                    val remembered = remember { LauncherState(graph, scope, activity) }
                    state = remembered
                    FoyerRoot(remembered)
                }
            }
            rule.waitForIdle()

            rule.runOnIdle { checkNotNull(state).widgetPickerAt = 0 to 0 }
            rule.waitUntil(10_000) {
                rule.onAllNodesWithTag("widget-picker-list").fetchSemanticsNodes().isNotEmpty() &&
                    rule.onAllNodes(inWidgetList(firstGroupLabel)).fetchSemanticsNodes().isNotEmpty()
            }

            val nothingFound = activity.getString(R.string.search_no_results)
            val permissionTitle = activity.getString(R.string.widgets_permission_title)
            val permissionAction = activity.getString(R.string.widgets_permission_action)

            rule.onNodeWithText(activity.getString(R.string.action_widgets)).assertIsDisplayed()
            rule.onNodeWithText(nothingFound).assertDoesNotExist()
            rule.onNodeWithText(permissionTitle).assertDoesNotExist()
            rule.onNodeWithText(permissionAction).assertDoesNotExist()
            rule.onAllNodes(inWidgetList(firstGroupLabel)).onFirst().assertIsDisplayed()

            rule.onNodeWithTag("widget-search-field").performTextReplacement(firstGroupLabel)
            rule.waitForIdle()
            rule.onAllNodes(inWidgetList(firstGroupLabel)).onFirst().assertIsDisplayed()
            rule.onNodeWithText(nothingFound).assertDoesNotExist()

            rule.onNodeWithTag("widget-search-field").performTextReplacement("zzzz_no_such_widget_999")
            rule.waitForIdle()
            rule.onNodeWithText(nothingFound).assertIsDisplayed()
            rule.onNodeWithText(permissionTitle).assertDoesNotExist()
            rule.onNodeWithText(permissionAction).assertDoesNotExist()
        } finally {
            rule.runOnIdle {
                state?.let {
                    it.widgetPickerAt = null
                    it.dismissOverlays()
                    it.settingsOpen = false
                    it.closeSearch(animated = false)
                }
                graph.layout.edit { saved }
            }
        }
    }
}
