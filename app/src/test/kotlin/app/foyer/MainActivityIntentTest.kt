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
}
