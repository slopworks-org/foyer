package app.foyer.ui

import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.foyer.MainActivity
import app.foyer.data.AppContent
import app.foyer.data.HomeLayout
import app.foyer.graph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

class SearchDragUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun searchDragGhostSlidesFromRowIconUnderFingerAndDropsAtPointer() {
        val graph = rule.activity.graph
        val saved = graph.layout.layout.value
        lateinit var state: LauncherState
        rule.waitUntil(10_000) { graph.apps.apps.value.isNotEmpty() }
        val app = graph.apps.apps.value.first()
        rule.activity.setContent {
            val scope = rememberCoroutineScope()
            state = remember { LauncherState(graph, scope, rule.activity) }
            FoyerRoot(state)
        }
        try {
            rule.runOnIdle {
                graph.layout.edit { HomeLayout(seeded = true) }
            }
            rule.waitForIdle()

            // Feed auto-scroll runs a frame loop while dragging, so drive clock frames manually.
            rule.mainClock.autoAdvance = false
            val iconCenter = Offset(110f, 1500f)
            val grabPointer = Offset(760f, 1500f)
            val dragPointer = Offset(620f, 800f)

            rule.runOnUiThread {
                val session = searchDragSession(
                    content = AppContent(app.key),
                    icon = app.icon,
                    iconCenter = iconCenter,
                    pointer = grabPointer,
                    sourceIconSize = 40.dp,
                    homeIconSize = state.iconSize,
                )
                state.startDrag(session)
                state.moveDrag(dragPointer)
            }
            rule.mainClock.advanceTimeByFrame()
            rule.waitForIdle()

            // Drop target immediately follows the finger while the ghost begins near the search icon.
            val initialBounds = rule.onNodeWithTag("drag-ghost").getUnclippedBoundsInRoot()
            val initialCenterX = with(rule.density) { ((initialBounds.left + initialBounds.right) / 2).toPx() }
            assertEquals(Offset.Zero, state.drag!!.anchorOffset)
            assertEquals(dragPointer, state.drag!!.anchor)
            assertTrue("Expected ghost to start left of pointer, got x=$initialCenterX vs ${dragPointer.x}", initialCenterX < dragPointer.x - 100f)

            // After the pickup spring settles, the ghost sits directly under the finger.
            rule.mainClock.advanceTimeBy(500)
            rule.waitForIdle()
            val settledBounds = rule.onNodeWithTag("drag-ghost").getUnclippedBoundsInRoot()
            val settledCenterX = with(rule.density) { ((settledBounds.left + settledBounds.right) / 2).toPx() }
            val settledCenterY = with(rule.density) { ((settledBounds.top + settledBounds.bottom) / 2).toPx() }
            assertTrue("Expected ghost X ($settledCenterX) near pointer X (${dragPointer.x})", abs(settledCenterX - dragPointer.x) < 4f)
            assertTrue("Expected ghost Y ($settledCenterY) near pointer Y (${dragPointer.y})", abs(settledCenterY - dragPointer.y) < 4f)

            // Releasing lands the icon in the column under the finger, not column 0.
            val expectedTarget = state.targetFor(state.drag!!) as DropTarget.Feed
            assertTrue("Expected drop column > 0 for pointer at x=${dragPointer.x}, got ${expectedTarget.x}", expectedTarget.x > 0)
            rule.runOnUiThread { state.endDrag() }
            rule.mainClock.autoAdvance = true
            rule.waitForIdle()

            val landed = graph.layout.layout.value.items.single()
            assertEquals(expectedTarget.x, landed.x)
            assertEquals(expectedTarget.y, landed.y)
        } finally {
            rule.mainClock.autoAdvance = true
            rule.runOnUiThread {
                state.cancelDrag()
                graph.layout.edit { saved }
            }
        }
    }
}
