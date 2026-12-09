package app.foyer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchEnterActionTest {
    @Test fun hitsAlwaysLaunchBestRegardlessOfSetting() {
        for (setting in listOf(null, false, true)) {
            assertEquals(
                SearchEnterAction.LaunchBest,
                resolveSearchEnterAction(query = "cam", hasHits = true, enterWebSearch = setting),
            )
        }
    }

    @Test fun blankQueryDoesNothingRegardlessOfSetting() {
        for (query in listOf("", "   ")) {
            for (setting in listOf(null, false, true)) {
                assertEquals(
                    SearchEnterAction.None,
                    resolveSearchEnterAction(query = query, hasHits = false, enterWebSearch = setting),
                )
            }
        }
    }

    @Test fun emptyHitsWithNonBlankQueryResolveFromSetting() {
        assertEquals(
            SearchEnterAction.WebSearch,
            resolveSearchEnterAction(query = "weather", hasHits = false, enterWebSearch = true),
        )
        assertEquals(
            SearchEnterAction.NudgePrompt,
            resolveSearchEnterAction(query = "weather", hasHits = false, enterWebSearch = null),
        )
        assertEquals(
            SearchEnterAction.None,
            resolveSearchEnterAction(query = "weather", hasHits = false, enterWebSearch = false),
        )
    }

    @Test fun bannerStateReflectsQueryHitsSettingAndFeedback() {
        assertEquals(
            EnterWebSearchBannerState.Hidden,
            resolveEnterWebSearchBannerState(query = "", hasHits = false, enterWebSearch = null, choiceFeedback = null),
        )
        assertEquals(
            EnterWebSearchBannerState.Hidden,
            resolveEnterWebSearchBannerState(query = "app", hasHits = true, enterWebSearch = null, choiceFeedback = true),
        )
        assertEquals(
            EnterWebSearchBannerState.Prompt,
            resolveEnterWebSearchBannerState(query = "zzzz", hasHits = false, enterWebSearch = null, choiceFeedback = null),
        )
        assertEquals(
            EnterWebSearchBannerState.Confirmed(enabled = true),
            resolveEnterWebSearchBannerState(query = "zzzz", hasHits = false, enterWebSearch = true, choiceFeedback = true),
        )
        assertEquals(
            EnterWebSearchBannerState.Confirmed(enabled = false),
            resolveEnterWebSearchBannerState(query = "zzzz", hasHits = false, enterWebSearch = false, choiceFeedback = false),
        )
        assertEquals(
            EnterWebSearchBannerState.Hidden,
            resolveEnterWebSearchBannerState(query = "zzzz", hasHits = false, enterWebSearch = true, choiceFeedback = null),
        )
        assertEquals(
            EnterWebSearchBannerState.Hidden,
            resolveEnterWebSearchBannerState(query = "zzzz", hasHits = false, enterWebSearch = false, choiceFeedback = null),
        )
    }

    @Test fun bannerPromptRespectsPromptReadyFlag() {
        assertEquals(
            EnterWebSearchBannerState.Hidden,
            resolveEnterWebSearchBannerState(
                query = "zzzz",
                hasHits = false,
                enterWebSearch = null,
                choiceFeedback = null,
                promptReady = false,
            ),
        )
        assertEquals(
            EnterWebSearchBannerState.Prompt,
            resolveEnterWebSearchBannerState(
                query = "zzzz",
                hasHits = false,
                enterWebSearch = null,
                choiceFeedback = null,
                promptReady = true,
            ),
        )
        assertEquals(
            EnterWebSearchBannerState.Confirmed(enabled = true),
            resolveEnterWebSearchBannerState(
                query = "zzzz",
                hasHits = false,
                enterWebSearch = true,
                choiceFeedback = true,
                promptReady = false,
            ),
        )
        assertEquals(
            EnterWebSearchBannerState.Confirmed(enabled = false),
            resolveEnterWebSearchBannerState(
                query = "zzzz",
                hasHits = false,
                enterWebSearch = false,
                choiceFeedback = false,
                promptReady = false,
            ),
        )
    }

    @Test fun shouldAwaitPromptOnlyWhenSearchOpenWithNonBlankEmptyHitsAndUnsetSetting() {
        assertTrue(
            shouldAwaitEnterWebSearchPrompt(
                searchOpen = true,
                query = "zzzz",
                hasHits = false,
                enterWebSearch = null,
            ),
        )
        assertFalse(
            shouldAwaitEnterWebSearchPrompt(
                searchOpen = false,
                query = "zzzz",
                hasHits = false,
                enterWebSearch = null,
            ),
        )
        assertFalse(
            shouldAwaitEnterWebSearchPrompt(
                searchOpen = true,
                query = "   ",
                hasHits = false,
                enterWebSearch = null,
            ),
        )
        assertFalse(
            shouldAwaitEnterWebSearchPrompt(
                searchOpen = true,
                query = "cam",
                hasHits = true,
                enterWebSearch = null,
            ),
        )
        assertFalse(
            shouldAwaitEnterWebSearchPrompt(
                searchOpen = true,
                query = "zzzz",
                hasHits = false,
                enterWebSearch = true,
            ),
        )
        assertFalse(
            shouldAwaitEnterWebSearchPrompt(
                searchOpen = true,
                query = "zzzz",
                hasHits = false,
                enterWebSearch = false,
            ),
        )
    }
}
