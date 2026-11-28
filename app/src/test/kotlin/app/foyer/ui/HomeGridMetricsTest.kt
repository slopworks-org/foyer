package app.foyer.ui

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeGridMetricsTest {
    @Test fun fourColumnGridUsesFullIconScaleAndFitsSixRows() {
        val five = homeGridMetrics(412.dp, 5)
        val four = homeGridMetrics(412.dp, 4)

        assertEquals(five.hPad.value, four.hPad.value, 0.01f)
        assertEquals(60f, four.iconSize.value, 0.01f)
        assertEquals(60f, homeGridMetrics(448.dp, 4).iconSize.value, 0.01f)
        assertEquals(0.62f, five.iconSize.value / five.cellW.value, 0.001f)
        assertTrue(four.iconSize > five.iconSize)
        assertEquals(14.sp, gridLabelSize(4))
        assertEquals(17.sp, gridLabelLineHeight(4))
        assertEquals(9.dp, gridLabelTopPadding(4))

        // Six full rows fit between the status bar and dock on standard Pixel proportions.
        val viewports = listOf(
            Triple(448.dp, 997.dp, 54.dp), // Pixel 8 Pro (smaller display size)
            Triple(412.dp, 925.dp, 66.dp), // Pixel 9 with tall cutout status bar
            Triple(412.dp, 915.dp, 48.dp), // 20:9 Pixel
            Triple(360.dp, 800.dp, 36.dp), // compact 20:9 phone
        )
        val twoLineLabelHeight = gridLabelTopPadding(4) + (gridLabelLineHeight(4).value * 2).dp
        for ((width, height, statusBar) in viewports) {
            val metrics = homeGridMetrics(width, 4)
            val topPad = statusBar + 4.dp
            val dockTop = height - dockHeight(metrics.iconSize) - 24.dp
            assertTrue("6 rows should fit above dock on ${width}x$height", topPad + metrics.cellH * 6 <= dockTop)
            // Two-line home labels (top padding + 2 lines) also stay inside one row.
            assertTrue("2-line labels should fit on $width", metrics.iconSize + twoLineLabelHeight <= metrics.cellH)
        }
    }

    @Test fun fiveColumnProportionsRemainUnchanged() {
        val five = homeGridMetrics(412.dp, 5)
        assertEquals(412f * 0.028f, five.hPad.value, 0.01f)
        assertEquals(1.43f, five.cellH.value / five.cellW.value, 0.001f)
        assertEquals(0.62f, five.iconSize.value / five.cellW.value, 0.001f)
        assertEquals(12.sp, gridLabelSize(5))
        assertEquals(16.sp, gridLabelLineHeight(5))
        assertEquals(4.dp, gridLabelTopPadding(5))
    }

    @Test fun allAppsUsesFourColumnHomeIconSizeWithoutChangingFiveColumn() {
        val four = homeGridMetrics(412.dp, 4)
        val five = homeGridMetrics(412.dp, 5)

        assertEquals(four.iconSize, allAppsIconSize(4, four.iconSize))
        assertEquals(52.dp, allAppsIconSize(5, five.iconSize))
        assertTrue(allAppsIconSize(4, four.iconSize) > allAppsIconSize(5, five.iconSize))
        assertEquals(9.dp, allAppsLabelTopPadding(4))
        assertEquals(6.dp, allAppsLabelTopPadding(5))

        val fourRow = allAppsIconSize(4, four.iconSize) + allAppsRowPadding(4) * 2 + allAppsLabelTopPadding(4) + (gridLabelLineHeight(4).value * 2).dp
        val fiveRow = allAppsIconSize(5, five.iconSize) + allAppsRowPadding(5) * 2 + allAppsLabelTopPadding(5) + (gridLabelLineHeight(5).value * 2).dp
        assertEquals(fiveRow.value, fourRow.value, 6f)
    }
}
