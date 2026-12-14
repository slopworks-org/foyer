package app.foyer

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MainActivityIntentTest {
    @Test fun applicationPreferencesIntentOpensSettings() {
        assertTrue(isSettingsLaunchIntent(Intent.ACTION_APPLICATION_PREFERENCES, hasLauncherCategory = false))
        assertTrue(isSettingsLaunchIntent(Intent.ACTION_APPLICATION_PREFERENCES, hasLauncherCategory = true))
    }

    @Test fun mainIntentRequiresLauncherCategory() {
        assertTrue(isSettingsLaunchIntent(Intent.ACTION_MAIN, hasLauncherCategory = true))
        assertFalse(isSettingsLaunchIntent(Intent.ACTION_MAIN, hasLauncherCategory = false))
    }

    @Test fun nullAndUnrelatedActionsDoNotOpenSettings() {
        assertFalse(isSettingsLaunchIntent(action = null, hasLauncherCategory = false))
        assertFalse(isSettingsLaunchIntent(action = null, hasLauncherCategory = true))
        assertFalse(isSettingsLaunchIntent(action = "", hasLauncherCategory = true))
        assertFalse(isSettingsLaunchIntent(action = Intent.ACTION_VIEW, hasLauncherCategory = false))
        assertFalse(isSettingsLaunchIntent(action = Intent.ACTION_VIEW, hasLauncherCategory = true))
    }

    @Test fun nullIntentReturnsFalse() {
        assertFalse(isSettingsLaunchIntent(null))
    }

    @Test fun homeVisibilityTrackerRequiresResumedSinceStopAndWindowFocus() {
        val tracker = HomeVisibilityTracker()
        assertFalse(tracker.isAlreadyHome(hasWindowFocus = true))
        assertFalse(tracker.isAlreadyHome(hasWindowFocus = false))

        // Resumed and focused: pressing Home while already on Foyer counts as already home.
        tracker.onResume()
        assertTrue(tracker.isAlreadyHome(hasWindowFocus = true))

        // Resumed without focus (e.g. translucent system dialog, notification shade, or recents):
        // returning via Home must not reset feed scroll.
        assertFalse(tracker.isAlreadyHome(hasWindowFocus = false))

        // Leaving for another full-screen app stops MainActivity; even if onStart runs before
        // onNewIntent on return, onResume has not run yet so it must not count as already home.
        tracker.onStop()
        assertFalse(tracker.isAlreadyHome(hasWindowFocus = true))
        assertFalse(tracker.isAlreadyHome(hasWindowFocus = false))

        tracker.onResume()
        assertTrue(tracker.isAlreadyHome(hasWindowFocus = true))
    }
}
