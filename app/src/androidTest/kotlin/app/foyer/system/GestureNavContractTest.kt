package app.foyer.system

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Parcelable
import android.os.Process
import android.view.SurfaceControl
import android.view.SurfaceView
import android.view.ViewGroup
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import app.foyer.MainActivity
import app.foyer.data.AppContent
import app.foyer.data.Edits
import app.foyer.data.HomeLayout
import app.foyer.data.Icon
import app.foyer.graph
import app.foyer.ui.GestureReturnTarget
import app.foyer.ui.GestureTargetId
import app.foyer.ui.ThemedIconPalette
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GestureNavContractTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun fromIntentExtractsConsumesAndCompletesFinishHandshake() {
        val component = ComponentName("com.example.music", "com.example.music.MainActivity")
        val user = Process.myUserHandle()
        val received = AtomicReference<Bundle?>()
        val receivedLatch = CountDownLatch(1)
        val finishLatch = CountDownLatch(1)

        val remoteMessenger = Messenger(
            Handler(Looper.getMainLooper()) { msg ->
                received.set(Bundle(msg.data))
                receivedLatch.countDown()
                true
            },
        )
        val intent = contractIntent(component, user, remoteMessenger)

        val contract = GestureNavContract.fromIntent(intent)
        assertNotNull(contract)
        assertFalse(intent.hasExtra(GestureNavContract.EXTRA_GESTURE_CONTRACT))
        assertEquals(component, contract!!.componentName)
        assertEquals(user, contract.user)

        val expectedRect = RectF(100f, 500f, 260f, 660f)
        contract.sendEndPosition(expectedRect, surfaceControl = null) { finishLatch.countDown() }

        assertTrue("Expected remote callback reply", receivedLatch.await(3, TimeUnit.SECONDS))
        val replyData = requireNotNull(received.get())
        assertEquals(expectedRect, replyData.parcelable<RectF>(GestureNavContract.EXTRA_ICON_POSITION))
        val finishMsg = replyData.parcelable<Message>(GestureNavContract.EXTRA_ON_FINISH_CALLBACK)
        assertNotNull("Expected finish callback message", finishMsg)
        finishMsg!!.replyTo.send(Message.obtain().apply { copyFrom(finishMsg) })

        assertTrue("Expected onFinish callback to fire", finishLatch.await(3, TimeUnit.SECONDS))
    }

    @Test
    fun hostSendsLiveSurfaceControlHidesIconAndRestoresOnFinish() {
        val component = ComponentName("com.example.app", "com.example.app.Main")
        val user = Process.myUserHandle()
        val replies = CopyOnWriteArrayList<Bundle>()
        val surfaceLatch = CountDownLatch(1)
        val hiddenTarget = AtomicReference<GestureTargetId?>(null)

        val remoteMessenger = Messenger(
            Handler(Looper.getMainLooper()) { msg ->
                val data = Bundle(msg.data)
                replies += data
                if (data.parcelable<SurfaceControl>(GestureNavContract.EXTRA_ICON_SURFACE) != null) {
                    surfaceLatch.countDown()
                }
                true
            },
        )
        val contract = requireNotNull(GestureNavContract.fromIntent(contractIntent(component, user, remoteMessenger)))
        val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.CYAN) }
        val targetId = GestureTargetId.Item(7L)
        val target = GestureReturnTarget(targetId, Rect(120f, 400f, 280f, 560f), Icon(bitmap.asImageBitmap(), null))

        lateinit var host: GestureReturnHost
        rule.runOnUiThread {
            host = GestureReturnHost(rule.activity) { hiddenTarget.set(it) }
            host.start(contract, target, ThemedIconPalette())
        }

        assertTrue("Expected SurfaceControl reply once SurfaceView creates", surfaceLatch.await(5, TimeUnit.SECONDS))
        val surfaceReply = replies.last { it.parcelable<SurfaceControl>(GestureNavContract.EXTRA_ICON_SURFACE) != null }
        val surfaceControl = surfaceReply.parcelable<SurfaceControl>(GestureNavContract.EXTRA_ICON_SURFACE)
        assertNotNull(surfaceControl)
        assertTrue(surfaceControl!!.isValid)
        assertEquals(targetId, hiddenTarget.get())

        val finishMsg = requireNotNull(surfaceReply.parcelable<Message>(GestureNavContract.EXTRA_ON_FINISH_CALLBACK))
        finishMsg.replyTo.send(Message.obtain().apply { copyFrom(finishMsg) })

        rule.waitUntil(3_000) {
            hiddenTarget.get() == null && !hasFloatingSurfaceView(rule.activity)
        }
        assertNull(hiddenTarget.get())
        assertFalse(hasFloatingSurfaceView(rule.activity))
    }

    @Test
    fun mainActivityOnNewIntentHandlesGestureContractEndToEnd() {
        val graph = rule.activity.graph
        rule.waitUntil(5_000) { graph.apps.loaded.value && graph.apps.apps.value.isNotEmpty() }
        val app = graph.apps.apps.value.first()
        val previousLayout = graph.layout.layout.value
        val previousIntent = rule.activity.intent

        try {
            rule.runOnUiThread {
                graph.layout.edit {
                    Edits.add(HomeLayout(seeded = true), AppContent(app.key), x = 0, y = 0, dock = true)
                }
            }
            rule.waitForIdle()

            val replies = CopyOnWriteArrayList<Bundle>()
            val surfaceLatch = CountDownLatch(1)
            val remoteMessenger = Messenger(
                Handler(Looper.getMainLooper()) { msg ->
                    val data = Bundle(msg.data)
                    replies += data
                    if (data.parcelable<SurfaceControl>(GestureNavContract.EXTRA_ICON_SURFACE) != null) {
                        surfaceLatch.countDown()
                    }
                    true
                },
            )
            val intent = contractIntent(app.component, app.user, remoteMessenger)

            rule.runOnUiThread {
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(rule.activity, intent)
            }

            assertTrue("Expected MainActivity to reply with icon surface", surfaceLatch.await(5, TimeUnit.SECONDS))
            val reply = replies.last { it.parcelable<SurfaceControl>(GestureNavContract.EXTRA_ICON_SURFACE) != null }
            val position = requireNotNull(reply.parcelable<RectF>(GestureNavContract.EXTRA_ICON_POSITION))
            assertFalse("Target position must be non-empty", position.isEmpty)
            assertTrue("Target should be roughly square icon: $position", kotlin.math.abs(position.width() - position.height()) < 4f)

            val finishMsg = requireNotNull(reply.parcelable<Message>(GestureNavContract.EXTRA_ON_FINISH_CALLBACK))
            finishMsg.replyTo.send(Message.obtain().apply { copyFrom(finishMsg) })

            rule.waitUntil(3_000) { !hasFloatingSurfaceView(rule.activity) }
            assertFalse(hasFloatingSurfaceView(rule.activity))
        } finally {
            rule.runOnUiThread {
                rule.activity.intent = previousIntent
                graph.layout.edit { previousLayout }
            }
        }
    }

    private fun contractIntent(component: ComponentName, user: android.os.UserHandle, messenger: Messenger): Intent {
        val remoteCallback = Message.obtain().apply { replyTo = messenger }
        val bundle = Bundle().apply {
            putParcelable(Intent.EXTRA_COMPONENT_NAME, component)
            putParcelable(Intent.EXTRA_USER, user)
            putParcelable(GestureNavContract.EXTRA_REMOTE_CALLBACK, remoteCallback)
        }
        return Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .putExtra(GestureNavContract.EXTRA_GESTURE_CONTRACT, bundle)
    }

    private fun hasFloatingSurfaceView(activity: MainActivity): Boolean {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return false
        for (i in 0 until content.childCount) {
            if (content.getChildAt(i) is SurfaceView) return true
        }
        return false
    }

    private inline fun <reified T : Parcelable> Bundle.parcelable(key: String): T? =
        if (Build.VERSION.SDK_INT >= 33) getParcelable(key, T::class.java)
        else @Suppress("DEPRECATION") getParcelable(key)
}
