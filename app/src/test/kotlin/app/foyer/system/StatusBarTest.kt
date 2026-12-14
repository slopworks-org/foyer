package app.foyer.system

import org.junit.Assert.*
import org.junit.Test

class StatusBarTest {
    private class FakeStatusBarManager {
        val calls = mutableListOf<String>()
        var failNotifications = false
        var failSettings = false

        @Suppress("unused")
        fun expandNotificationsPanel() {
            calls += "expandNotificationsPanel"
            if (failNotifications) throw SecurityException("blocked notifications")
        }

        @Suppress("unused")
        fun expandSettingsPanel() {
            calls += "expandSettingsPanel"
            if (failSettings) throw SecurityException("blocked settings")
        }

        // 1-arg overload must never be selected by 0-arg reflection.
        @Suppress("unused", "UNUSED_PARAMETER")
        fun expandSettingsPanel(subPanel: String) {
            calls += "expandSettingsPanel($subPanel)"
        }
    }

    @Test fun invokeMethodCallsZeroArgNotificationsAndQuickSettings() {
        val sbm = FakeStatusBarManager()

        assertTrue(StatusBar.invokeMethod(sbm, FakeStatusBarManager::class.java, "expandNotificationsPanel"))
        assertTrue(StatusBar.invokeMethod(sbm, FakeStatusBarManager::class.java, "expandSettingsPanel"))
        assertEquals(listOf("expandNotificationsPanel", "expandSettingsPanel"), sbm.calls)
    }

    @Test fun invokeMethodCatchesReflectionAndSecurityFailures() {
        val sbm = FakeStatusBarManager().apply { failSettings = true }
        var captured: Exception? = null

        assertFalse(
            StatusBar.invokeMethod(sbm, FakeStatusBarManager::class.java, "expandSettingsPanel") { captured = it },
        )
        assertNotNull(captured)
        assertEquals(listOf("expandSettingsPanel"), sbm.calls)

        captured = null
        assertFalse(
            StatusBar.invokeMethod(sbm, FakeStatusBarManager::class.java, "noSuchPanelMethod") { captured = it },
        )
        assertTrue(captured is NoSuchMethodException)

        assertFalse(StatusBar.invokeMethod(null, FakeStatusBarManager::class.java, "expandSettingsPanel"))
    }

    @Test fun expandQuickSettingsInvokesSettingsWithoutFallbackOnSuccess() {
        val sbm = FakeStatusBarManager()
        var fallbacks = 0

        val ok = StatusBar.expandQuickSettings(
            invoke = { method -> StatusBar.invokeMethod(sbm, FakeStatusBarManager::class.java, method) },
            onFallback = { fallbacks++ },
        )

        assertTrue(ok)
        assertEquals(0, fallbacks)
        assertEquals(listOf("expandSettingsPanel"), sbm.calls)
    }

    @Test fun expandQuickSettingsFallsBackToNotificationsWhenSettingsFails() {
        val sbm = FakeStatusBarManager().apply { failSettings = true }
        var fallbacks = 0

        val ok = StatusBar.expandQuickSettings(
            invoke = { method -> StatusBar.invokeMethod(sbm, FakeStatusBarManager::class.java, method) },
            onFallback = { fallbacks++ },
        )

        assertTrue(ok)
        assertEquals(1, fallbacks)
        assertEquals(listOf("expandSettingsPanel", "expandNotificationsPanel"), sbm.calls)
    }

    @Test fun expandQuickSettingsReturnsFalseWhenBothFail() {
        val sbm = FakeStatusBarManager().apply {
            failSettings = true
            failNotifications = true
        }
        var fallbacks = 0

        val ok = StatusBar.expandQuickSettings(
            invoke = { method -> StatusBar.invokeMethod(sbm, FakeStatusBarManager::class.java, method) },
            onFallback = { fallbacks++ },
        )

        assertFalse(ok)
        assertEquals(1, fallbacks)
        assertEquals(listOf("expandSettingsPanel", "expandNotificationsPanel"), sbm.calls)
    }

    @Test fun resolveStatusBarReturnsServiceAndClassWhenAvailable() {
        val sbm = FakeStatusBarManager()
        var errors = 0

        val resolved = StatusBar.resolveStatusBar(
            getService = { sbm },
            loadClass = { FakeStatusBarManager::class.java },
            onError = { errors++ },
        )

        assertEquals(sbm to FakeStatusBarManager::class.java, resolved)
        assertEquals(0, errors)
    }

    @Test fun resolveStatusBarReturnsNullWhenServiceMissingOrThrowsOrClassMissing() {
        var errorCalls = 0
        var lastError: Throwable? = IllegalStateException("sentinel")
        var loadClassCalls = 0

        assertNull(
            StatusBar.resolveStatusBar(
                getService = { null },
                loadClass = {
                    loadClassCalls++
                    FakeStatusBarManager::class.java
                },
                onError = {
                    errorCalls++
                    lastError = it
                },
            ),
        )
        assertEquals(1, errorCalls)
        assertNull(lastError)
        assertEquals(0, loadClassCalls)

        val serviceFailure = SecurityException("denied")
        assertNull(
            StatusBar.resolveStatusBar(
                getService = { throw serviceFailure },
                loadClass = { FakeStatusBarManager::class.java },
                onError = {
                    errorCalls++
                    lastError = it
                },
            ),
        )
        assertEquals(2, errorCalls)
        assertSame(serviceFailure, lastError)

        val classFailure = ClassNotFoundException("missing")
        assertNull(
            StatusBar.resolveStatusBar(
                getService = { FakeStatusBarManager() },
                loadClass = { throw classFailure },
                onError = {
                    errorCalls++
                    lastError = it
                },
            ),
        )
        assertEquals(3, errorCalls)
        assertSame(classFailure, lastError)
    }
}
