package app.foyer.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import app.foyer.data.AppContent
import app.foyer.data.AppKey
import app.foyer.data.Edits
import app.foyer.data.FolderContent
import app.foyer.data.FolderEntry
import app.foyer.data.HomeItem
import app.foyer.data.HomeLayout
import app.foyer.data.ShortcutContent
import app.foyer.data.WidgetContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DockDropZonesTest {
    private val appA = AppKey("com.example.a", "Main", 0)
    private val appB = AppKey("com.example.b", "Main", 0)

    @Test
    fun placedRemovableAppShowsBothPillsWithoutFullDock() {
        val item = HomeItem(1, AppContent(appA), 0, 0)
        val config = dockDropConfig(DragSource.Placed(item), canUninstall = true)
        assertEquals(listOf(DockAction.Remove, DockAction.Uninstall), config.actions)
        assertFalse(config.fullDock)
    }

    @Test
    fun placedSystemAppAndShortcutShowOnlyRemovePill() {
        val appItem = HomeItem(1, AppContent(appA), 0, 0)
        val shortcutItem = HomeItem(2, ShortcutContent("com.example.a", "s1", 0, "Chat"), 1, 0)
        assertEquals(DockDropConfig(listOf(DockAction.Remove), fullDock = false), dockDropConfig(DragSource.Placed(appItem), canUninstall = false))
        assertEquals(DockDropConfig(listOf(DockAction.Remove), fullDock = false), dockDropConfig(DragSource.Placed(shortcutItem), canUninstall = true))
    }

    @Test
    fun placedFolderAndWidgetUseFullDockRemove() {
        val folder = HomeItem(1, FolderContent(listOf(FolderEntry(appA), FolderEntry(appB))), 0, 0)
        val widget = HomeItem(2, WidgetContent(42, "com.example/.Widget"), 0, 1, w = 3, h = 2)
        assertEquals(DockDropConfig(listOf(DockAction.Remove), fullDock = true), dockDropConfig(DragSource.Placed(folder), canUninstall = false))
        assertEquals(DockDropConfig(listOf(DockAction.Remove), fullDock = true), dockDropConfig(DragSource.Placed(widget), canUninstall = false))
    }

    @Test
    fun folderMemberMatchesAppUninstallCapability() {
        val member = DragSource.Member(folderId = 1, key = appA, entryId = "e1")
        assertEquals(DockDropConfig(listOf(DockAction.Remove, DockAction.Uninstall), fullDock = false), dockDropConfig(member, canUninstall = true))
        assertEquals(DockDropConfig(listOf(DockAction.Remove), fullDock = false), dockDropConfig(member, canUninstall = false))
    }

    @Test
    fun newDragFromSearchOnlyOffersUninstallForRemovableApps() {
        val newApp = DragSource.New(AppContent(appA))
        val newShortcut = DragSource.New(ShortcutContent("com.example.a", "s1", 0, "Chat"))
        assertEquals(DockDropConfig(listOf(DockAction.Uninstall), fullDock = false), dockDropConfig(newApp, canUninstall = true))
        assertFalse(dockDropConfig(newApp, canUninstall = false).active)
        assertFalse(dockDropConfig(newShortcut, canUninstall = true).active)
    }

    @Test
    fun dockActionAtResolvesPillsAndBottomGestureMargin() {
        val config = DockDropConfig(listOf(DockAction.Remove, DockAction.Uninstall), fullDock = false)
        val dock = Rect(0f, 800f, 400f, 1000f)
        val remove = Rect(20f, 900f, 195f, 952f)
        val uninstall = Rect(205f, 900f, 380f, 952f)

        assertNull(dockActionAt(Offset(100f, 850f), config, dock, remove, uninstall))
        assertEquals(DockAction.Remove, dockActionAt(Offset(100f, 925f), config, dock, remove, uninstall))
        assertEquals(DockAction.Remove, dockActionAt(Offset(100f, 990f), config, dock, remove, uninstall))
        assertEquals(DockAction.Uninstall, dockActionAt(Offset(290f, 925f), config, dock, remove, uninstall))
        assertEquals(DockAction.Uninstall, dockActionAt(Offset(290f, 990f), config, dock, remove, uninstall))
    }

    @Test
    fun dockActionAtFullDockCoversWholeDockCard() {
        val config = DockDropConfig(listOf(DockAction.Remove), fullDock = true)
        val dock = Rect(0f, 800f, 400f, 1000f)

        assertNull(dockActionAt(Offset(200f, 790f), config, dock, null, null))
        assertEquals(DockAction.Remove, dockActionAt(Offset(200f, 820f), config, dock, null, null))
        assertEquals(DockAction.Remove, dockActionAt(Offset(200f, 980f), config, dock, null, null))
    }

    @Test
    fun restoreItemReturnsToOriginalCellOrFallback() {
        val item = HomeItem(5, AppContent(appA), 2, 1)
        val removed = Edits.remove(HomeLayout(items = listOf(item), nextId = 6), 5)
        val restored = Edits.restoreItem(removed, item)
        assertEquals(listOf(item), restored.items)

        val blocker = HomeItem(6, AppContent(appB), 2, 1)
        val fallback = Edits.restoreItem(removed.copy(items = listOf(blocker), nextId = 7), item)
        assertEquals(2, fallback.items.size)
        val placed = fallback.items.first { it.id == 5L }
        assertTrue(placed.x != 2 || placed.y != 1)
    }

    @Test
    fun restoreFolderRebuildsCollapsedSingleton() {
        val original = HomeItem(3, FolderContent(listOf(FolderEntry(appA, "e1"), FolderEntry(appB, "e2"))), 1, 2)
        val layout = HomeLayout(items = listOf(original), nextId = 4)
        val collapsed = Edits.folderChange(layout, 3, (original.content as FolderContent).withoutEntry("e1")).layout
        assertEquals(AppContent(appB), collapsed.items.single().content)

        val restored = Edits.restoreFolder(collapsed, original)
        assertEquals(listOf(original), restored.items)
    }
}
