package app.foyer.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import app.foyer.MainActivity
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PredictiveBackUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun midDragCentersClosingCardAndRevealsEnteringUnderlay() {
        val events = MutableSharedFlow<BackEventCompat>(extraBufferCapacity = 4)
        lateinit var back: PredictiveBackState
        var closed by mutableStateOf(false)

        rule.activity.setContent {
            MaterialTheme {
                back = rememberPredictiveBackState()
                val scope = rememberCoroutineScope()
                Box(Modifier.fillMaxSize().testTag("root")) {
                    if (back.isActive) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .predictiveBackEntering(back)
                                .background(Color.DarkGray)
                                .testTag("entering"),
                        ) { Text("Previous") }
                    }
                    if (!closed) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .predictiveBackClosing(back)
                                .background(Color.Black)
                                .testTag("closing"),
                        ) { Text("Current") }
                    }
                }
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    scope.launch { back.collect(events) { closed = true } }
                }
            }
        }

        val root = rule.onNodeWithTag("root").fetchSemanticsNode().boundsInRoot
        rule.onNodeWithTag("entering").assertDoesNotExist()

        rule.runOnIdle {
            events.tryEmit(BackEventCompat(0f, root.height / 2f, 0f, BackEventCompat.EDGE_RIGHT))
            events.tryEmit(BackEventCompat(root.width * 0.7f, root.height / 2f, 1f, BackEventCompat.EDGE_RIGHT))
        }
        rule.waitForIdle()

        val closing = rule.onNodeWithTag("closing").fetchSemanticsNode().boundsInRoot
        val entering = rule.onNodeWithTag("entering").fetchSemanticsNode().boundsInRoot
        val leftMargin = closing.left - root.left
        val rightMargin = root.right - closing.right
        // Centered 0.85x card: symmetric margins on both edges, never pushed off-screen.
        assertEquals(PREDICTIVE_BACK_MIN_SCALE, closing.width / root.width, 0.02f)
        assertTrue("Left margin should be visible: $leftMargin", leftMargin > 10f)
        assertTrue("Right margin should be visible: $rightMargin", rightMargin > 10f)
        assertTrue("Margins should be symmetric: L=$leftMargin R=$rightMargin", abs(leftMargin - rightMargin) < 4f)
        // Entering screen sits behind the closing card, shifted toward the start edge.
        assertTrue("Entering screen should shift left: ${entering.left} vs ${root.left}", entering.left < root.left)
        assertFalse(closed)
    }

    @Test fun cancelledDragSpringsBackWithoutClosingAndUnmountsEnteringLayer() {
        val events = MutableSharedFlow<BackEventCompat>(extraBufferCapacity = 4)
        lateinit var back: PredictiveBackState
        lateinit var dragJob: kotlinx.coroutines.Job
        var closed by mutableStateOf(false)

        rule.activity.setContent {
            MaterialTheme {
                back = rememberPredictiveBackState()
                val scope = rememberCoroutineScope()
                Box(Modifier.fillMaxSize().testTag("root")) {
                    if (back.isActive) {
                        Box(Modifier.fillMaxSize().predictiveBackEntering(back).testTag("entering")) {
                            Text("Previous")
                        }
                    }
                    if (!closed) {
                        Box(Modifier.fillMaxSize().predictiveBackClosing(back).testTag("closing")) {
                            Text("Current")
                        }
                    }
                }
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    dragJob = scope.launch { back.collect(events) { closed = true } }
                }
            }
        }

        val root = rule.onNodeWithTag("root").fetchSemanticsNode().boundsInRoot
        rule.runOnIdle {
            events.tryEmit(BackEventCompat(0f, root.height / 2f, 0f, BackEventCompat.EDGE_LEFT))
            events.tryEmit(BackEventCompat(root.width * 0.5f, root.height / 2f, 0.8f, BackEventCompat.EDGE_LEFT))
        }
        rule.waitForIdle()
        rule.onNodeWithTag("entering").assertIsDisplayed()

        // Cancel gesture: card springs back to full width and underlay unmounts.
        rule.runOnIdle { dragJob.cancel() }
        rule.waitUntil(5000) { !back.isActive }
        rule.onNodeWithTag("entering").assertDoesNotExist()
        val restored = rule.onNodeWithTag("closing").fetchSemanticsNode().boundsInRoot
        assertEquals(root.width, restored.width, 2f)
        assertFalse(closed)
    }
}
