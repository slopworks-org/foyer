package app.foyer.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetSelectionTest {
    @Test fun idleDoesNotInterceptWidgetTap() {
        assertFalse(shouldInterceptWidgetTap(hasItemSelection = false, hasMenu = false, selectedWidgetId = null, itemId = 1L))
    }

    @Test fun selectedWidgetInterceptsOtherWidgetsOnly() {
        assertFalse(shouldInterceptWidgetTap(hasItemSelection = true, hasMenu = false, selectedWidgetId = 1L, itemId = 1L))
        assertFalse(shouldInterceptWidgetTap(hasItemSelection = true, hasMenu = true, selectedWidgetId = 1L, itemId = 1L))
        assertTrue(shouldInterceptWidgetTap(hasItemSelection = true, hasMenu = false, selectedWidgetId = 1L, itemId = 2L))
        assertTrue(shouldInterceptWidgetTap(hasItemSelection = true, hasMenu = true, selectedWidgetId = 1L, itemId = 2L))
    }

    @Test fun selectedFolderInterceptsWidgetTap() {
        assertTrue(shouldInterceptWidgetTap(hasItemSelection = true, hasMenu = false, selectedWidgetId = null, itemId = 1L))
        assertTrue(shouldInterceptWidgetTap(hasItemSelection = true, hasMenu = true, selectedWidgetId = null, itemId = 1L))
    }

    @Test fun openMenuWithoutSelectionInterceptsWidgetTap() {
        assertTrue(shouldInterceptWidgetTap(hasItemSelection = false, hasMenu = true, selectedWidgetId = null, itemId = 1L))
    }
}
