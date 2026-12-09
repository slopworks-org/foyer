package app.foyer.ui

import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import app.foyer.MainActivity
import app.foyer.R
import app.foyer.data.HomeLayout
import app.foyer.data.LayoutStore
import app.foyer.data.Settings
import app.foyer.graph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class EnterWebSearchUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun withFoyer(
        initialSettings: Settings = Settings(),
        block: (LauncherState, MutableList<String>) -> Unit,
    ) {
        val activity = rule.activity
        val graph = activity.graph
        val saved = graph.layout.layout.value
        val webSearches = mutableListOf<String>()
        rule.waitUntil(10_000) { graph.apps.apps.value.isNotEmpty() }
        lateinit var state: LauncherState
        val actions = object : LauncherActions by activity {
            override fun webSearch(query: String) {
                webSearches += query
            }
        }
        try {
            rule.runOnUiThread {
                graph.layout.edit { HomeLayout(seeded = true, settings = initialSettings) }
                activity.setContent {
                    val scope = rememberCoroutineScope()
                    state = remember { LauncherState(graph, scope, actions) }
                    FoyerRoot(state)
                }
            }
            rule.waitForIdle()
            block(state, webSearches)
        } finally {
            rule.mainClock.autoAdvance = true
            rule.runOnUiThread {
                state.closeSearch(animated = false)
                state.settingsOpen = false
                graph.layout.edit { saved }
            }
        }
    }

    private fun openSearchAndWait(state: LauncherState) {
        rule.runOnIdle { state.openSearch() }
        rule.waitUntil(5_000) { state.searchOpen && state.searchProgress.value > 0.99f }
    }

    private fun waitForPrompt() {
        rule.waitUntil(2_000) {
            rule.onAllNodesWithTag("enter_web_search_prompt").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("enter_web_search_prompt").assertIsDisplayed()
    }

    private fun waitForPersistedEnterWebSearch(expected: Boolean) {
        val file = File(rule.activity.filesDir, "home.json")
        rule.waitUntil(10_000) {
            !File(file.path + ".new").exists() && !File(file.path + ".bak").exists() &&
                runCatching { file.readText().contains("\"enterWebSearch\":$expected") }.getOrDefault(false)
        }
        rule.runOnIdle {
            assertEquals(
                expected,
                LayoutStore(rule.activity, CoroutineScope(Dispatchers.Main)).layout.value.settings.enterWebSearch,
            )
        }
    }

    @Test fun promptAppearsWhenUnansweredAndReappearsAfterClearing() = withFoyer { state, webSearches ->
        val noResultsQuery = "zzzxq_no_such_app_1"
        openSearchAndWait(state)

        rule.onNode(hasSetTextAction()).performTextInput(noResultsQuery)
        waitForPrompt()
        rule.onNodeWithTag("web_search_row").assertIsDisplayed()
        rule.onNodeWithTag("web_search_enter_badge").assertDoesNotExist()

        // Pressing Enter while unanswered nudges the prompt and does not launch web search.
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.waitForIdle()
        assertTrue(webSearches.isEmpty())
        assertNull(rule.activity.graph.layout.layout.value.settings.enterWebSearch)

        // Clearing query hides the prompt without answering; re-entering shows it again after pause.
        rule.onNode(hasSetTextAction()).performTextReplacement("")
        rule.waitForIdle()
        rule.onNodeWithTag("enter_web_search_prompt").assertDoesNotExist()

        rule.onNode(hasSetTextAction()).performTextInput(noResultsQuery)
        waitForPrompt()
        assertNull(rule.activity.graph.layout.layout.value.settings.enterWebSearch)
    }

    @Test fun acceptingPromptPersistsShowsConfirmationHighlightsRowAndEnablesEnter() = withFoyer { state, webSearches ->
        val noResultsQuery = "zzzxq_no_such_app_2"
        openSearchAndWait(state)

        rule.onNode(hasSetTextAction()).performTextInput(noResultsQuery)
        waitForPrompt()

        rule.onNodeWithText(rule.activity.getString(R.string.search_enter_web_prompt_yes)).performClick()
        rule.waitForIdle()

        // Accepting persists true, shows Settings hint, highlights WebSearchRow, and does not open browser yet.
        assertEquals(true, rule.activity.graph.layout.layout.value.settings.enterWebSearch)
        assertTrue(webSearches.isEmpty())
        rule.onNodeWithTag("enter_web_search_prompt").assertDoesNotExist()
        rule.onNodeWithTag("enter_web_search_confirmation").assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.search_enter_web_enabled_hint)).assertIsDisplayed()
        rule.onNodeWithTag("web_search_enter_badge").assertIsDisplayed()
        waitForPersistedEnterWebSearch(true)

        // Pressing Enter now runs web search with the query.
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.waitForIdle()
        assertEquals(listOf(noResultsQuery), webSearches)

        // Clearing and typing another no-results query does not show the prompt again.
        rule.onNode(hasSetTextAction()).performTextReplacement("")
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput("zzzxq_no_such_app_next")
        rule.waitForIdle()
        rule.onNodeWithTag("enter_web_search_prompt").assertDoesNotExist()
        rule.onNodeWithTag("enter_web_search_confirmation").assertDoesNotExist()
        rule.onNodeWithTag("web_search_enter_badge").assertIsDisplayed()
    }

    @Test fun decliningPromptPersistsShowsConfirmationHidesPromptAndKeepsEnterDisabled() = withFoyer { state, webSearches ->
        val noResultsQuery = "zzzxq_no_such_app_3"
        openSearchAndWait(state)

        rule.onNode(hasSetTextAction()).performTextInput(noResultsQuery)
        waitForPrompt()

        rule.onNodeWithText(rule.activity.getString(R.string.search_enter_web_prompt_no)).performClick()
        rule.waitForIdle()

        assertEquals(false, rule.activity.graph.layout.layout.value.settings.enterWebSearch)
        assertTrue(webSearches.isEmpty())
        rule.onNodeWithTag("enter_web_search_prompt").assertDoesNotExist()
        rule.onNodeWithTag("enter_web_search_confirmation").assertIsDisplayed()
        rule.onNodeWithText(rule.activity.getString(R.string.search_enter_web_disabled_hint)).assertIsDisplayed()
        rule.onNodeWithTag("web_search_enter_badge").assertDoesNotExist()
        waitForPersistedEnterWebSearch(false)

        // Pressing Enter keeps doing nothing when declined.
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.waitForIdle()
        assertTrue(webSearches.isEmpty())

        // Clearing and typing another no-results query keeps the prompt hidden.
        rule.onNode(hasSetTextAction()).performTextReplacement("")
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextInput("zzzxq_no_such_app_next")
        rule.waitForIdle()
        rule.onNodeWithTag("enter_web_search_prompt").assertDoesNotExist()
        rule.onNodeWithTag("enter_web_search_confirmation").assertDoesNotExist()
        rule.onNodeWithTag("web_search_enter_badge").assertDoesNotExist()
    }

    @Test fun settingsToggleUpdatesEnterWebSearchAndPersistsToHomeJson() = withFoyer { state, _ ->
        val graph = rule.activity.graph
        assertNull(graph.layout.layout.value.settings.enterWebSearch)

        rule.runOnIdle { state.settingsOpen = true }
        rule.waitForIdle()

        val title = rule.activity.getString(R.string.settings_enter_web_search)
        rule.onNodeWithText(title).assertIsDisplayed().performClick()
        rule.runOnIdle {
            assertEquals(true, graph.layout.layout.value.settings.enterWebSearch)
        }
        waitForPersistedEnterWebSearch(true)

        rule.onNodeWithText(title).performClick()
        rule.runOnIdle {
            assertEquals(false, graph.layout.layout.value.settings.enterWebSearch)
        }
        waitForPersistedEnterWebSearch(false)

        rule.runOnIdle {
            state.settingsOpen = false
            assertFalse(state.settingsOpen)
        }
    }

    @Test fun confirmationAutoDismissesWhileNoResultsQueryRemainsActive() = withFoyer { state, _ ->
        val noResultsQuery = "zzzxq_no_such_app_auto_dismiss"
        openSearchAndWait(state)

        rule.onNode(hasSetTextAction()).performTextInput(noResultsQuery)
        waitForPrompt()

        rule.onNodeWithText(rule.activity.getString(R.string.search_enter_web_prompt_yes)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("enter_web_search_confirmation").assertIsDisplayed()

        rule.waitUntil(7_000) {
            rule.onAllNodesWithTag("enter_web_search_confirmation").fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithTag("enter_web_search_confirmation").assertDoesNotExist()
        rule.onNodeWithTag("enter_web_search_prompt").assertDoesNotExist()
        rule.onNodeWithTag("web_search_enter_badge").assertIsDisplayed()
        assertEquals(noResultsQuery, state.query)
    }

    @Test fun confirmationDoesNotReappearAfterEditingThroughMatchingQuery() = withFoyer { state, _ ->
        val matchingQuery = rule.activity.graph.apps.apps.value.first { it.label.isNotBlank() }.label
        val noResultsQuery = "zzzxq_no_such_app_match_reset"
        openSearchAndWait(state)

        rule.onNode(hasSetTextAction()).performTextInput(noResultsQuery)
        waitForPrompt()

        rule.onNodeWithText(rule.activity.getString(R.string.search_enter_web_prompt_no)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("enter_web_search_confirmation").assertIsDisplayed()

        // Editing to a matching query clears transient confirmation feedback without clearing the field.
        rule.onNode(hasSetTextAction()).performTextReplacement(matchingQuery)
        rule.waitForIdle()
        rule.onNodeWithTag("enter_web_search_confirmation").assertDoesNotExist()

        // Returning to a no-results query does not resurrect the stale confirmation.
        rule.onNode(hasSetTextAction()).performTextReplacement("zzzxq_no_such_app_after_match")
        rule.waitForIdle()
        rule.onNodeWithTag("enter_web_search_confirmation").assertDoesNotExist()
        rule.onNodeWithTag("enter_web_search_prompt").assertDoesNotExist()
    }

    @Test fun promptWaitsForTypingPauseStaysAcrossEmptyEditsAndHidesImmediatelyOnMatch() = withFoyer { state, _ ->
        val matchingQuery = rule.activity.graph.apps.apps.value.first { it.label.isNotBlank() }.label
        openSearchAndWait(state)

        rule.mainClock.autoAdvance = false
        try {
            // Quick edit to no-results and immediately back before debounce should not flash the prompt.
            rule.runOnUiThread { state.query = "zzzxq_typo" }
            rule.mainClock.advanceTimeBy(ENTER_WEB_PROMPT_DEBOUNCE_MS - 100)
            rule.onNodeWithTag("enter_web_search_prompt").assertDoesNotExist()
            rule.runOnUiThread { state.query = matchingQuery }
            rule.mainClock.advanceTimeBy(ENTER_WEB_PROMPT_DEBOUNCE_MS + 100)
            rule.onNodeWithTag("enter_web_search_prompt").assertDoesNotExist()

            // Pausing on a no-results query shows the prompt only after the debounce elapses.
            rule.runOnUiThread { state.query = "zzzxq_pause_1" }
            rule.mainClock.advanceTimeBy(ENTER_WEB_PROMPT_DEBOUNCE_MS - 100)
            rule.onNodeWithTag("enter_web_search_prompt").assertDoesNotExist()
            rule.mainClock.advanceTimeBy(400)
            rule.onNodeWithTag("enter_web_search_prompt").assertIsDisplayed()

            // Editing to another no-results query keeps the prompt visible without blinking off.
            rule.runOnUiThread { state.query = "zzzxq_pause_2" }
            rule.mainClock.advanceTimeByFrame()
            rule.onNodeWithTag("enter_web_search_prompt").assertIsDisplayed()

            // Switching back to a matching query removes the prompt on the very next frame (no exit animation drain).
            rule.runOnUiThread { state.query = matchingQuery }
            rule.mainClock.advanceTimeByFrame()
            rule.onNodeWithTag("enter_web_search_prompt").assertDoesNotExist()
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun pressingEnterBeforeDebounceRevealsPromptImmediately() = withFoyer { state, webSearches ->
        val noResultsQuery = "zzzxq_enter_before_debounce"
        openSearchAndWait(state)

        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread { state.query = noResultsQuery }
            rule.mainClock.advanceTimeByFrame()
            rule.onNodeWithTag("enter_web_search_prompt").assertDoesNotExist()

            // Pressing Enter before the 350ms debounce elapses reveals the prompt immediately.
            rule.onNode(hasSetTextAction()).performImeAction()
            rule.mainClock.advanceTimeByFrame()
            assertTrue(webSearches.isEmpty())
            assertNull(rule.activity.graph.layout.layout.value.settings.enterWebSearch)
            rule.onNodeWithTag("enter_web_search_prompt").assertExists()

            // Still well before the 350ms debounce, the prompt finishes entering and is displayed.
            rule.mainClock.advanceTimeBy(160)
            rule.onNodeWithTag("enter_web_search_prompt").assertIsDisplayed()
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun webSearchBadgeUpdatesInSingleFrameWhenEnterWebSearchEnabled() = withFoyer(
        initialSettings = Settings(enterWebSearch = true),
    ) { state, _ ->
        val matchingQuery = rule.activity.graph.apps.apps.value.first { it.label.isNotBlank() }.label
        val noResultsQuery = "zzzxq_badge_snap"
        openSearchAndWait(state)

        rule.mainClock.autoAdvance = false
        try {
            rule.runOnUiThread { state.query = matchingQuery }
            rule.mainClock.advanceTimeByFrame()
            rule.onNodeWithTag("web_search_enter_badge").assertDoesNotExist()

            rule.runOnUiThread { state.query = noResultsQuery }
            rule.mainClock.advanceTimeByFrame()
            rule.onNodeWithTag("web_search_enter_badge").assertIsDisplayed()

            rule.runOnUiThread { state.query = matchingQuery }
            rule.mainClock.advanceTimeByFrame()
            rule.onNodeWithTag("web_search_enter_badge").assertDoesNotExist()
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }
}
