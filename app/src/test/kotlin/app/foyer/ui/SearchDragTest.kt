package app.foyer.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import app.foyer.data.AppContent
import app.foyer.data.AppKey
import app.foyer.data.HomeItem
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchDragTest {
    private val app = AppKey("com.example.clock", "Main", 0)

    @Test
    fun searchDragSessionTargetsPointerWhileStartingVisualAtIcon() {
        val iconCenter = Offset(96f, 1200f)
        val pointer = Offset(780f, 1210f)
        val session = searchDragSession(
            content = AppContent(app),
            icon = null,
            iconCenter = iconCenter,
            pointer = pointer,
            sourceIconSize = 40.dp,
            homeIconSize = 60.dp,
        )

        assertEquals(Offset.Zero, session.anchorOffset)
        assertEquals(pointer, session.anchor)
        assertEquals(iconCenter - pointer, session.pickupOffset)
        assertEquals(iconCenter, session.origin)
        assertEquals(iconCenter, session.visualAnchor)
        assertEquals(40f / 60f, session.initialScale, 1e-4f)
        assertEquals(40f / 60f, session.visualScale, 1e-4f)

        val moved = Offset(540f, 800f)
        session.pointer = moved
        assertEquals(moved, session.anchor)
        session.visualOffset = Offset.Zero
        assertEquals(moved, session.visualAnchor)
    }

    @Test
    fun searchDragSessionClampsInitialScale() {
        val tiny = searchDragSession(AppContent(app), null, Offset.Zero, Offset.Zero, 20.dp, 80.dp)
        assertEquals(0.5f, tiny.initialScale, 1e-4f)

        val oversized = searchDragSession(AppContent(app), null, Offset.Zero, Offset.Zero, 72.dp, 56.dp)
        assertEquals(1f, oversized.initialScale, 1e-4f)

        val zeroHome = searchDragSession(AppContent(app), null, Offset.Zero, Offset.Zero, 40.dp, 0.dp)
        assertEquals(1f, zeroHome.initialScale, 1e-4f)
    }

    @Test
    fun placedDragSessionPreservesAnchorOffsetWithoutPickup() {
        val item = HomeItem(1, AppContent(app), 2, 1)
        val offset = Offset(-18f, -12f)
        val pointer = Offset(400f, 500f)
        val session = DragSession(DragSource.Placed(item), null, offset, pointer)

        assertEquals(offset, session.anchorOffset)
        assertEquals(Offset.Zero, session.pickupOffset)
        assertEquals(pointer + offset, session.anchor)
        assertEquals(pointer + offset, session.visualAnchor)
        assertEquals(pointer + offset, session.origin)
        assertEquals(1f, session.initialScale, 1e-4f)
    }
}
