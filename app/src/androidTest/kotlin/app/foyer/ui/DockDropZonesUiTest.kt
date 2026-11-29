package app.foyer.ui

import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import app.foyer.MainActivity
import app.foyer.data.AppContent
import app.foyer.data.AppInfo
import app.foyer.data.Edits
import app.foyer.data.FolderContent
import app.foyer.data.FolderEntry
import app.foyer.data.HomeItem
import app.foyer.data.HomeLayout
import app.foyer.data.WidgetContent
import app.foyer.graph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DockDropZonesUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun appDragRemovesWithUndoAndTriggersUninstall() {
        val graph = rule.activity.graph
        val saved = graph.layout.layout.value
        val uninstalled = mutableListOf<AppInfo>()
        lateinit var state: LauncherState
        rule.waitUntil(10_000) { graph.apps.apps.value.any { !it.isSystem } }
        val app = graph.apps.apps.value.first { !it.isSystem }
        val spyActions = object : LauncherActions by rule.activity {
            override fun uninstall(app: AppInfo) { uninstalled += app }
        }
        rule.activity.setContent {
            val scope = rememberCoroutineScope()
            state = remember { LauncherState(graph, scope, spyActions) }
            FoyerRoot(state)
        }
        try {
            rule.runOnIdle {
                graph.layout.edit { Edits.add(HomeLayout(seeded = true), AppContent(app.key), 1, 0) }
            }
            rule.waitForIdle()

            // Feed auto-scroll runs a frame loop while dragging, so drive clock frames manually during drag.
            rule.mainClock.autoAdvance = false
            rule.runOnUiThread {
                val item = graph.layout.layout.value.items.single()
                val start = state.appIconBounds.getValue(item.id).center
                state.startDrag(DragSession(DragSource.Placed(item), app.icon, Offset.Zero, start))
            }
            rule.mainClock.advanceTimeBy(300)
            rule.waitForIdle()
            rule.onNodeWithTag("dock-action-remove").assertIsDisplayed()
            rule.onNodeWithTag("dock-action-uninstall").assertIsDisplayed()

            rule.runOnUiThread {
                state.moveDrag(state.removeZoneBounds!!.center)
                assertEquals(DropTarget.Action(DockAction.Remove), state.targetFor(state.drag!!))
                state.endDrag()
            }
            rule.mainClock.autoAdvance = true
            rule.waitForIdle()
            assertTrue(graph.layout.layout.value.items.isEmpty())
            rule.onNodeWithTag("removal-undo-bar").assertIsDisplayed()

            rule.onNodeWithTag("removal-undo-button").performClick()
            rule.waitForIdle()
            assertEquals(1, graph.layout.layout.value.items.size)
            assertEquals(1 to 0, graph.layout.layout.value.items.single().let { it.x to it.y })

            // Drag app to Uninstall pill -> invokes system uninstall without deleting shortcut prematurely.
            rule.mainClock.autoAdvance = false
            rule.runOnUiThread {
                val item = graph.layout.layout.value.items.single()
                val start = state.appIconBounds.getValue(item.id).center
                state.startDrag(DragSession(DragSource.Placed(item), app.icon, Offset.Zero, start))
            }
            rule.mainClock.advanceTimeBy(300)
            rule.waitForIdle()
            rule.runOnUiThread {
                state.moveDrag(state.uninstallZoneBounds!!.center)
                assertEquals(DropTarget.Action(DockAction.Uninstall), state.targetFor(state.drag!!))
                state.endDrag()
            }
            rule.mainClock.autoAdvance = true
            rule.waitForIdle()
            assertEquals(listOf(app), uninstalled)
            assertEquals(1, graph.layout.layout.value.items.size)
        } finally {
            rule.mainClock.autoAdvance = true
            rule.runOnUiThread {
                state.cancelDrag()
                state.commitPendingUndo()
                graph.layout.edit { saved }
            }
        }
    }

    @Test fun folderAndWidgetUseFullDockRemoveWithUndo() {
        val graph = rule.activity.graph
        val saved = graph.layout.layout.value
        lateinit var state: LauncherState
        rule.waitUntil(10_000) { graph.apps.apps.value.size >= 2 }
        val apps = graph.apps.apps.value.take(2)
        rule.activity.setContent {
            val scope = rememberCoroutineScope()
            state = remember { LauncherState(graph, scope, rule.activity) }
            FoyerRoot(state)
        }
        try {
            val folderItem = HomeItem(1, FolderContent(listOf(FolderEntry(apps[0].key), FolderEntry(apps[1].key))), 0, 0)
            val widgetItem = HomeItem(2, WidgetContent(-1, "test/.Widget"), 0, 1, w = 2, h = 2)
            rule.runOnIdle {
                graph.layout.edit { HomeLayout(listOf(folderItem, widgetItem), nextId = 3, seeded = true) }
            }
            rule.waitForIdle()

            // Drag folder over dock -> full-dock Remove zone -> drop -> Undo.
            rule.mainClock.autoAdvance = false
            rule.runOnUiThread {
                val dockCenter = state.dockSurfaceCoords!!.boundsInRoot().center
                state.startDrag(DragSession(DragSource.Placed(folderItem), null, Offset.Zero, Offset(100f, 200f)))
                state.moveDrag(dockCenter)
                assertEquals(DropTarget.Action(DockAction.Remove), state.targetFor(state.drag!!))
            }
            rule.mainClock.advanceTimeBy(300)
            rule.waitForIdle()
            rule.onNodeWithTag("dock-action-full-remove").assertIsDisplayed()
            rule.runOnUiThread { state.endDrag() }
            rule.mainClock.autoAdvance = true
            rule.waitForIdle()
            assertEquals(1, graph.layout.layout.value.items.size)
            rule.onNodeWithTag("removal-undo-button").performClick()
            rule.waitForIdle()
            assertEquals(2, graph.layout.layout.value.items.size)

            // Drag widget with large anchorOffset (top-left above dock, finger inside dock).
            rule.mainClock.autoAdvance = false
            rule.runOnUiThread {
                val dockCenter = state.dockSurfaceCoords!!.boundsInRoot().center
                state.startDrag(DragSession(DragSource.Placed(widgetItem), null, Offset(-150f, -450f), Offset(200f, 500f)))
                state.moveDrag(dockCenter)
                assertEquals(DropTarget.Action(DockAction.Remove), state.targetFor(state.drag!!))
            }
            rule.mainClock.advanceTimeBy(300)
            rule.waitForIdle()
            rule.onNodeWithTag("dock-action-full-remove").assertIsDisplayed()
            rule.runOnUiThread { state.endDrag() }
            rule.mainClock.autoAdvance = true
            rule.waitForIdle()
            assertEquals(1, graph.layout.layout.value.items.size)
            rule.onNodeWithTag("removal-undo-button").performClick()
            rule.waitForIdle()
            assertEquals(2, graph.layout.layout.value.items.size)
        } finally {
            rule.mainClock.autoAdvance = true
            rule.runOnUiThread {
                state.cancelDrag()
                state.commitPendingUndo()
                graph.layout.edit { saved }
            }
        }
    }
}
