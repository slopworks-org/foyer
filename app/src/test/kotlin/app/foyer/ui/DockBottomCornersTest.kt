package app.foyer.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class DockBottomCornersTest {
    @Test fun displayCornersLargerThanTopCornerAreCappedForSymmetry() {
        assertEquals(DOCK_CORNER to DOCK_CORNER, dockBottomCorners(56.dp, 56.dp))
        assertEquals(DOCK_CORNER to 20.dp, dockBottomCorners(48.dp, 20.dp))
    }

    @Test fun displayCornersUpToTopCornerArePreserved() {
        assertEquals(0.dp to 0.dp, dockBottomCorners(0.dp, 0.dp))
        assertEquals(16.dp to 24.dp, dockBottomCorners(16.dp, 24.dp))
        assertEquals(DOCK_CORNER to DOCK_CORNER, dockBottomCorners(DOCK_CORNER, DOCK_CORNER))
    }

    @Test fun negativeRadiiClampToZero() {
        assertEquals(0.dp to 0.dp, dockBottomCorners((-4).dp, (-1).dp))
    }
}
