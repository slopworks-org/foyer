package app.foyer.ui

import androidx.compose.ui.geometry.Rect
import app.foyer.data.AppContent
import app.foyer.data.AppKey
import app.foyer.data.FolderContent
import app.foyer.data.FolderEntry
import app.foyer.data.HomeItem
import app.foyer.data.HomeLayout
import app.foyer.data.ShortcutContent
import app.foyer.data.WidgetContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GestureReturnTest {
    private val screen = Rect(0f, 0f, 1080f, 2400f)
    private val feedTop = 100f
    private val dockTop = 1900f

    private fun bounds(
        appIcons: Map<Long, Rect> = emptyMap(),
        shortcutIcons: Map<Long, Rect> = emptyMap(),
        folderSurfaces: Map<Long, Rect> = emptyMap(),
        memberIcons: Map<Pair<Long, String>, Rect> = emptyMap(),
        widgets: Map<Long, Rect> = emptyMap(),
    ) = ReturnBounds(
        appIcons = appIcons,
        shortcutIcons = shortcutIcons,
        folderSurfaces = folderSurfaces,
        memberIcons = memberIcons,
        widgets = widgets,
        feedViewportTop = feedTop,
        feedViewportBottom = dockTop,
        screenRect = screen,
    )

    @Test
    fun prefersLastLaunchedWhenMultipleVisibleCopiesExist() {
        val key = AppKey("com.spotify.music", "com.spotify.music.MainActivity", 0L)
        val dockItem = HomeItem(1, AppContent(key), x = 0, y = 0, dock = true)
        val feedItem = HomeItem(2, AppContent(key), x = 1, y = 1, dock = false)
        val layout = HomeLayout(items = listOf(dockItem, feedItem))
        val dockRect = Rect(40f, 2000f, 200f, 2160f)
        val feedRect = Rect(240f, 500f, 400f, 660f)

        val target = resolveGestureReturnTarget(
            pkg = key.pkg,
            cls = key.cls,
            userSerial = 0L,
            layout = layout,
            bounds = bounds(appIcons = mapOf(1L to dockRect, 2L to feedRect)),
            lastLaunched = GestureTargetId.Item(2L),
        )

        assertEquals(GestureTargetId.Item(2L), target?.id)
        assertEquals(feedRect, target?.bounds)
    }

    @Test
    fun fallsBackToPackageMatchWhenClosingActivityDiffersFromLauncherClass() {
        val key = AppKey("com.google.android.gm", "com.google.android.gm.ConversationListActivityGmail", 0L)
        val item = HomeItem(1, AppContent(key), x = 0, y = 0, dock = false)
        val rect = Rect(40f, 400f, 200f, 560f)

        val target = resolveGestureReturnTarget(
            pkg = key.pkg,
            cls = "com.google.android.gm.ComposeActivityGmail",
            userSerial = 0L,
            layout = HomeLayout(items = listOf(item)),
            bounds = bounds(appIcons = mapOf(1L to rect)),
        )

        assertEquals(GestureTargetId.Item(1L), target?.id)
        assertEquals(rect, target?.bounds)
    }

    @Test
    fun ignoresFeedIconHiddenUnderDockOrScrolledOffTop() {
        val key = AppKey("org.mozilla.firefox", "org.mozilla.firefox.App", 0L)
        val underDock = HomeItem(1, AppContent(key), x = 0, y = 8, dock = false)
        val offTop = HomeItem(2, AppContent(key), x = 1, y = 0, dock = false)
        val layout = HomeLayout(items = listOf(underDock, offTop))

        val target = resolveGestureReturnTarget(
            pkg = key.pkg,
            cls = key.cls,
            userSerial = 0L,
            layout = layout,
            bounds = bounds(
                appIcons = mapOf(
                    1L to Rect(40f, 1860f, 200f, 2020f), // only 25% above dock
                    2L to Rect(240f, 0f, 400f, 80f), // clipped at top edge
                ),
            ),
        )

        assertNull(target)
    }

    @Test
    fun matchesLargeFolderMemberIconDirectly() {
        val key = AppKey("com.x8bit.bitwarden", "com.x8bit.bitwarden.MainActivity", 0L)
        val entry = FolderEntry(key, id = "e1", slot = 0)
        val folder = HomeItem(10, FolderContent(entries = listOf(entry), large = true), x = 0, y = 0, w = 2, h = 2)
        val memberRect = Rect(120f, 420f, 240f, 540f)

        val target = resolveGestureReturnTarget(
            pkg = key.pkg,
            cls = key.cls,
            userSerial = 0L,
            layout = HomeLayout(items = listOf(folder)),
            bounds = bounds(memberIcons = mapOf((10L to "e1") to memberRect)),
        )

        assertEquals(GestureTargetId.FolderMember(10L, "e1"), target?.id)
        assertEquals(memberRect, target?.bounds)
    }

    @Test
    fun returnsCompactFolderSurfaceWhenAppLivesInClosedFolder() {
        val key = AppKey("com.example.chat", "com.example.chat.Main", 0L)
        val entry = FolderEntry(key, id = "e1")
        val folder = HomeItem(11, FolderContent(entries = listOf(entry), large = false), x = 0, y = 0)
        val surface = Rect(100f, 600f, 260f, 760f)

        val target = resolveGestureReturnTarget(
            pkg = key.pkg,
            cls = key.cls,
            userSerial = 0L,
            layout = HomeLayout(items = listOf(folder)),
            bounds = bounds(folderSurfaces = mapOf(11L to surface)),
            lastLaunched = GestureTargetId.FolderMember(11L, "e1"),
        )

        assertEquals(GestureTargetId.Item(11L), target?.id)
        assertEquals(surface, target?.bounds)
        assertNull(target?.icon)
    }

    @Test
    fun fallsBackToVisibleWidgetClippedToFeedViewport() {
        val widget = HomeItem(
            id = 20,
            content = WidgetContent(widgetId = 42, provider = "com.google.android.calendar/.CalendarWidget"),
            x = 0,
            y = 0,
            w = 4,
            h = 3,
        )
        // Partially scrolled behind the dock (70% still visible above dockTop = 1900).
        val rawWidgetRect = Rect(40f, 1550f, 800f, 2050f)

        val target = resolveGestureReturnTarget(
            pkg = "com.google.android.calendar",
            cls = "com.android.calendar.AllInOneActivity",
            userSerial = 0L,
            layout = HomeLayout(items = listOf(widget)),
            bounds = bounds(widgets = mapOf(20L to rawWidgetRect)),
            widgetUserSerial = { 0L },
        )

        assertEquals(GestureTargetId.Item(20L), target?.id)
        assertEquals(Rect(40f, 1550f, 800f, dockTop), target?.bounds)
        assertNull(target?.icon)
    }

    @Test
    fun respectsUserProfileSeparation() {
        val workApp = AppKey("com.slack", "com.slack.Main", user = 10L)
        val item = HomeItem(1, AppContent(workApp), x = 0, y = 0, dock = true)
        val rect = Rect(40f, 2000f, 200f, 2160f)

        val personalClose = resolveGestureReturnTarget(
            pkg = workApp.pkg,
            cls = workApp.cls,
            userSerial = 0L,
            layout = HomeLayout(items = listOf(item)),
            bounds = bounds(appIcons = mapOf(1L to rect)),
        )
        assertNull(personalClose)

        val workClose = resolveGestureReturnTarget(
            pkg = workApp.pkg,
            cls = workApp.cls,
            userSerial = 10L,
            layout = HomeLayout(items = listOf(item)),
            bounds = bounds(appIcons = mapOf(1L to rect)),
        )
        assertEquals(GestureTargetId.Item(1L), workClose?.id)
    }

    @Test
    fun matchesPinnedShortcutWhenAppIconIsNotOnScreen() {
        val shortcut = HomeItem(
            id = 30,
            content = ShortcutContent(pkg = "org.telegram.messenger", shortcutId = "chat_1", user = 0L, label = "Chat"),
            x = 0,
            y = 0,
            dock = false,
        )
        val rect = Rect(40f, 500f, 200f, 660f)

        val target = resolveGestureReturnTarget(
            pkg = "org.telegram.messenger",
            cls = "org.telegram.ui.LaunchActivity",
            userSerial = 0L,
            layout = HomeLayout(items = listOf(shortcut)),
            bounds = bounds(shortcutIcons = mapOf(30L to rect)),
        )

        assertEquals(GestureTargetId.Item(30L), target?.id)
        assertEquals(rect, target?.bounds)
    }
}
