package app.foyer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FullHomeSettingsHelperTest {
    @Test fun searchEmptyHintAlphaFadesBetweenThirtyAndSeventyPercent() {
        assertEquals(0f, searchEmptyHintAlpha(-0.2f), 0.0001f)
        assertEquals(0f, searchEmptyHintAlpha(0f), 0.0001f)
        assertEquals(0f, searchEmptyHintAlpha(0.3f), 0.0001f)
        assertEquals(0.5f, searchEmptyHintAlpha(0.5f), 0.0001f)
        assertEquals(1f, searchEmptyHintAlpha(0.7f), 0.0001f)
        assertEquals(1f, searchEmptyHintAlpha(1f), 0.0001f)
        assertEquals(1f, searchEmptyHintAlpha(1.2f), 0.0001f)
    }

    @Test fun dockHomeMenuLongPressRequiresIdleHomeState() {
        assertTrue(
            canOpenDockHomeMenu(
                hasDrag = false,
                hasMenu = false,
                hasItemSelection = false,
                searchOpen = false,
                searchProgress = 0f,
            ),
        )
        assertFalse(canOpenDockHomeMenu(hasDrag = true, hasMenu = false, hasItemSelection = false, searchOpen = false, searchProgress = 0f))
        assertFalse(canOpenDockHomeMenu(hasDrag = false, hasMenu = true, hasItemSelection = false, searchOpen = false, searchProgress = 0f))
        assertFalse(canOpenDockHomeMenu(hasDrag = false, hasMenu = false, hasItemSelection = true, searchOpen = false, searchProgress = 0f))
        assertFalse(canOpenDockHomeMenu(hasDrag = false, hasMenu = false, hasItemSelection = false, searchOpen = true, searchProgress = 0f))
        assertFalse(canOpenDockHomeMenu(hasDrag = false, hasMenu = false, hasItemSelection = false, searchOpen = false, searchProgress = 0.01f))
    }
}
