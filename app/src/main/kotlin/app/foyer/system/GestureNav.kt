package app.foyer.system

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Parcelable
import android.os.RemoteException
import android.os.UserHandle
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.SurfaceControl
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.ui.graphics.asAndroidBitmap
import app.foyer.data.Icon
import app.foyer.ui.GestureReturnTarget
import app.foyer.ui.GestureTargetId
import app.foyer.ui.ThemedIconPalette
import java.lang.ref.WeakReference
import java.util.Calendar
import kotlin.math.roundToInt

/**
 * Handshake protocol between AOSP/Quickstep's [FallbackSwipeHandler] and third-party launchers
 * (introduced in Android 11 as `com.android.launcher3.GestureNavContract`).
 *
 * All payload types are public SDK classes; only the extra keys follow AOSP Launcher3's wire
 * format. On ROMs that do not send [EXTRA_GESTURE_CONTRACT], [fromIntent] returns null.
 */
class GestureNavContract(
    val componentName: ComponentName,
    val user: UserHandle,
    private val remoteCallback: Message,
) {
    /**
     * Reports the target icon bounds (in screen px) and optional cross-fade surface back to
     * Quickstep. May be called more than once (e.g. bounds immediately, then with a live
     * [SurfaceControl] once the surface is ready).
     */
    fun sendEndPosition(
        position: RectF,
        surfaceControl: SurfaceControl? = null,
        onFinish: (() -> Unit)? = null,
    ) {
        val result = Bundle().apply {
            putParcelable(EXTRA_ICON_POSITION, position)
            if (surfaceControl != null) putParcelable(EXTRA_ICON_SURFACE, surfaceControl)
            if (onFinish != null) {
                putParcelable(EXTRA_ON_FINISH_CALLBACK, FinishReceiver.prepare(onFinish))
            }
        }
        val reply = Message.obtain().apply {
            copyFrom(remoteCallback)
            data = result
        }
        try {
            reply.replyTo?.send(reply)
        } catch (e: RemoteException) {
            Log.w(TAG, "Failed to send gesture nav end position", e)
        }
    }

    companion object {
        private const val TAG = "GestureNavContract"

        const val EXTRA_GESTURE_CONTRACT = "gesture_nav_contract_v1"
        const val EXTRA_ICON_POSITION = "gesture_nav_contract_icon_position"
        const val EXTRA_ICON_SURFACE = "gesture_nav_contract_surface_control"
        const val EXTRA_REMOTE_CALLBACK = "android.intent.extra.REMOTE_CALLBACK"
        const val EXTRA_ON_FINISH_CALLBACK = "gesture_nav_contract_finish_callback"

        /** Extracts and consumes the contract from a home [intent], or returns null if absent. */
        fun fromIntent(intent: Intent): GestureNavContract? {
            val extras = intent.getBundleExtra(EXTRA_GESTURE_CONTRACT) ?: return null
            intent.removeExtra(EXTRA_GESTURE_CONTRACT)
            val component = extras.parcelable<ComponentName>(Intent.EXTRA_COMPONENT_NAME) ?: return null
            val user = extras.parcelable<UserHandle>(Intent.EXTRA_USER) ?: return null
            val callback = extras.parcelable<Message>(EXTRA_REMOTE_CALLBACK) ?: return null
            if (callback.replyTo == null) return null
            return GestureNavContract(component, user, callback)
        }

        private inline fun <reified T : Parcelable> Bundle.parcelable(key: String): T? =
            if (Build.VERSION.SDK_INT >= 33) getParcelable(key, T::class.java)
            else @Suppress("DEPRECATION") getParcelable(key)
    }

    /**
     * Single static main-thread [Messenger] matching AOSP's `StaticMessageReceiver`, avoiding
     * binder leaks across repeated gestures.
     */
    private object FinishReceiver : Handler.Callback {
        private const val MSG_FINISH = 0
        private val messenger = Messenger(Handler(Looper.getMainLooper(), this))
        private var callbackRef = WeakReference<() -> Unit>(null)

        fun prepare(onFinish: () -> Unit): Message {
            callbackRef = WeakReference(onFinish)
            return Message.obtain().apply {
                replyTo = messenger
                what = MSG_FINISH
            }
        }

        override fun handleMessage(msg: Message): Boolean {
            if (msg.what != MSG_FINISH) return false
            callbackRef.get()?.invoke()
            return true
        }
    }
}

/**
 * Coordinates a swipe-to-home return animation for [MainActivity]: sends the target screen
 * bounds immediately so Quickstep's spring steers toward the icon on frame 1, and for app icons
 * attaches a translucent on-top [SurfaceView] whose [SurfaceControl] Quickstep scales alongside
 * the closing app window for a seamless cross-fade.
 */
class GestureReturnHost(
    private val activity: Activity,
    private val onHiddenTargetChanged: (GestureTargetId?) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var active: Session? = null
    private val pendingRemovals = mutableListOf<SurfaceView>()

    private class Session(
        val surfaceView: SurfaceView,
        val timeout: Runnable,
    )

    fun start(contract: GestureNavContract, target: GestureReturnTarget, palette: ThemedIconPalette) {
        cancel()
        val container = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val contentLoc = IntArray(2).also { container.getLocationOnScreen(it) }
        val composeLoc = IntArray(2).also { (container.getChildAt(0) ?: container).getLocationOnScreen(it) }

        val screenRect = RectF(
            target.bounds.left + composeLoc[0],
            target.bounds.top + composeLoc[1],
            target.bounds.right + composeLoc[0],
            target.bounds.bottom + composeLoc[1],
        )
        if (screenRect.isEmpty) return

        val icon = target.icon
        if (icon == null) {
            // Compact folders, shortcuts and widgets stay visible in place; only target bounds are needed.
            contract.sendEndPosition(screenRect)
            return
        }

        val liveIcon = icon.dynamic?.let { runCatching { it.at(Calendar.getInstance()) }.getOrNull() } ?: icon
        val surfaceView = SurfaceView(activity).apply {
            setZOrderOnTop(true)
            holder.setFormat(PixelFormat.TRANSLUCENT)
            isClickable = false
            isFocusable = false
        }

        lateinit var session: Session
        val timeout = Runnable { if (active === session) cancel() }
        session = Session(surfaceView, timeout)
        active = session

        val onFinish = { if (active === session) finish(session) }
        // Steer Quickstep's spring toward the icon immediately without waiting for surface creation.
        contract.sendEndPosition(screenRect, surfaceControl = null, onFinish = onFinish)

        surfaceView.holder.addCallback(object : SurfaceHolder.Callback2 {
            override fun surfaceCreated(holder: SurfaceHolder) {
                if (active !== session) return
                drawIcon(holder, liveIcon, palette)
                onHiddenTargetChanged(target.id)
                contract.sendEndPosition(screenRect, surfaceView.surfaceControl, onFinish)
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                if (active === session) drawIcon(holder, liveIcon, palette)
            }

            override fun surfaceRedrawNeeded(holder: SurfaceHolder) {
                if (active === session) drawIcon(holder, liveIcon, palette)
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
        })

        val lp = FrameLayout.LayoutParams(
            screenRect.width().roundToInt().coerceAtLeast(1),
            screenRect.height().roundToInt().coerceAtLeast(1),
            Gravity.TOP or Gravity.LEFT,
        ).apply {
            leftMargin = (screenRect.left - contentLoc[0]).roundToInt()
            topMargin = (screenRect.top - contentLoc[1]).roundToInt()
        }
        container.addView(surfaceView, lp)
        mainHandler.postDelayed(timeout, SAFETY_TIMEOUT_MS)
    }

    /** Called when Quickstep finishes the spring: restore the real icon first, then remove the surface after a frame. */
    private fun finish(session: Session) {
        if (active !== session) return
        active = null
        mainHandler.removeCallbacks(session.timeout)
        onHiddenTargetChanged(null)

        val view = session.surfaceView
        pendingRemovals += view
        // Wait two frames so Compose renders the unhidden icon before the SurfaceView disappears.
        val choreographer = Choreographer.getInstance()
        choreographer.postFrameCallback {
            choreographer.postFrameCallback {
                if (pendingRemovals.remove(view)) {
                    (view.parent as? ViewGroup)?.removeView(view)
                }
            }
        }
    }

    /** Immediately tears down any active or pending surface (e.g. on touch, stop, or next gesture). */
    fun cancel() {
        active?.let { session ->
            active = null
            mainHandler.removeCallbacks(session.timeout)
            (session.surfaceView.parent as? ViewGroup)?.removeView(session.surfaceView)
        }
        if (pendingRemovals.isNotEmpty()) {
            val views = pendingRemovals.toList()
            pendingRemovals.clear()
            views.forEach { (it.parent as? ViewGroup)?.removeView(it) }
        }
        onHiddenTargetChanged(null)
    }

    private fun drawIcon(holder: SurfaceHolder, icon: Icon, palette: ThemedIconPalette) {
        // Software canvas avoids spinning up a transient EGL surface just to blit one icon bitmap.
        val canvas = holder.lockCanvas() ?: return
        try {
            canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            val w = canvas.width.toFloat()
            val h = canvas.height.toFloat()
            if (w <= 0f || h <= 0f) return
            val dst = RectF(0f, 0f, w, h)
            val mono = if (palette.enabled) icon.mono else null
            if (mono != null) {
                val radius = minOf(w, h) / 2f
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.background }
                canvas.drawCircle(w / 2f, h / 2f, radius, bgPaint)
                val save = canvas.save()
                val clip = Path().apply { addCircle(w / 2f, h / 2f, radius, Path.Direction.CW) }
                canvas.clipPath(clip)
                val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = PorterDuffColorFilter(palette.foreground, PorterDuff.Mode.SRC_IN)
                }
                canvas.drawBitmap(mono.asAndroidBitmap(), null, dst, fgPaint)
                canvas.restoreToCount(save)
            } else {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(icon.full.asAndroidBitmap(), null, dst, paint)
            }
        } finally {
            holder.unlockCanvasAndPost(canvas)
        }
    }

    companion object {
        private const val SAFETY_TIMEOUT_MS = 1200L
    }
}
