package app.foyer.system

import android.util.SizeF
import android.os.Bundle
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.app.role.RoleManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.net.Uri
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.Toast
import app.foyer.R
import app.foyer.data.AppInfo
import app.foyer.data.ShortcutEntry
import kotlin.math.ceil
import kotlin.math.hypot

object Launch {
    private fun options(activity: Activity, bounds: Rect?): android.os.Bundle? {
        if (bounds == null || bounds.isEmpty) return null
        return ActivityOptions.makeScaleUpAnimation(
            activity.window.decorView, bounds.left, bounds.top, bounds.width(), bounds.height(),
        ).toBundle()
    }

    fun app(activity: Activity, app: AppInfo, bounds: Rect?) {
        try {
            activity.getSystemService(LauncherApps::class.java)
                .startMainActivity(app.component, app.user, bounds, options(activity, bounds))
        } catch (e: Exception) {
            Log.w("Foyer", "Cannot start ${app.component}", e)
            Toast.makeText(activity, activity.getString(R.string.cannot_open_app, app.label), Toast.LENGTH_SHORT).show()
        }
    }

    fun shortcut(activity: Activity, pkg: String, id: String, user: android.os.UserHandle, bounds: Rect?) {
        try {
            activity.getSystemService(LauncherApps::class.java)
                .startShortcut(pkg, id, bounds, options(activity, bounds), user)
        } catch (e: Exception) {
            Log.w("Foyer", "Cannot start shortcut $pkg/$id", e)
            Toast.makeText(activity, R.string.shortcut_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    fun shortcut(activity: Activity, s: ShortcutEntry, bounds: Rect?) = shortcut(activity, s.pkg, s.id, s.user, bounds)

    fun appDetails(activity: Activity, app: AppInfo) {
        activity.getSystemService(LauncherApps::class.java)
            .startAppDetailsActivity(app.component, app.user, null, null)
    }

    fun uninstall(activity: Activity, app: AppInfo) {
        val intent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.key.pkg, null))
            .putExtra(Intent.EXTRA_USER, app.user)
        safeStart(activity, intent)
    }

    fun wallpaper(activity: Activity) =
        safeStart(activity, Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), activity.getString(R.string.wallpaper_chooser)))

    /** A results page in the default browser, not the search app: ACTION_WEB_SEARCH would open Google's. */
    fun webSearch(activity: Activity, query: String) = safeStart(
        activity,
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query.trim())))
            .addCategory(Intent.CATEGORY_BROWSABLE),
    )

    fun safeStart(activity: Activity, intent: Intent) {
        try {
            activity.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(activity, R.string.no_app_to_open, Toast.LENGTH_SHORT).show()
        }
    }
}

object StatusBar {
    private const val STATUS_BAR_MANAGER = "android.app.StatusBarManager"
    private const val METHOD_EXPAND_NOTIFICATIONS = "expandNotificationsPanel"
    private const val METHOD_EXPAND_SETTINGS = "expandSettingsPanel"

    @SuppressLint("WrongConstant")
    private fun resolveStatusBar(context: Context, action: String): Pair<Any, Class<*>>? =
        resolveStatusBar(
            getService = { context.getSystemService("statusbar") },
            loadClass = { Class.forName(STATUS_BAR_MANAGER) },
            onError = { e ->
                if (e == null) Log.w("Foyer", "Cannot $action: statusbar service unavailable")
                else Log.w("Foyer", "Cannot $action", e)
            },
        )

    internal fun resolveStatusBar(
        getService: () -> Any?,
        loadClass: () -> Class<*>,
        onError: (Throwable?) -> Unit = {},
    ): Pair<Any, Class<*>>? = try {
        val service = getService()
        if (service == null) {
            onError(null)
            null
        } else {
            service to loadClass()
        }
    } catch (e: Throwable) {
        onError(e)
        null
    }

    /** There is no public API for this; every third-party launcher uses the same hidden method. */
    fun expandNotifications(context: Context) {
        val (sbm, clazz) = resolveStatusBar(context, "expand notifications") ?: return
        invokeMethod(sbm, clazz, METHOD_EXPAND_NOTIFICATIONS) { e ->
            Log.w("Foyer", "Cannot expand notifications", e)
        }
    }

    /**
     * Expands Quick Settings directly via the hidden 0-arg `expandSettingsPanel()` method
     * (never the 1-arg overload, which is restricted above Android 11). Falls back to the
     * notification shade on restrictive builds so the pull-down gesture never silently fails.
     */
    fun expandQuickSettings(context: Context) {
        val (sbm, clazz) = resolveStatusBar(context, "expand quick settings") ?: return
        expandQuickSettings(
            invoke = { methodName ->
                invokeMethod(sbm, clazz, methodName) { e ->
                    Log.w("Foyer", "Cannot invoke $methodName", e)
                }
            },
            onFallback = {
                Log.w("Foyer", "Falling back to $METHOD_EXPAND_NOTIFICATIONS after $METHOD_EXPAND_SETTINGS failure")
            },
        )
    }

    internal fun invokeMethod(
        service: Any?,
        clazz: Class<*>,
        methodName: String,
        onError: (Exception) -> Unit = {},
    ): Boolean = try {
        if (service == null) {
            false
        } else {
            clazz.getMethod(methodName).invoke(service)
            true
        }
    } catch (e: Exception) {
        onError(e)
        false
    }

    internal fun expandQuickSettings(
        invoke: (String) -> Boolean,
        onFallback: () -> Unit = {},
    ): Boolean {
        if (invoke(METHOD_EXPAND_SETTINGS)) return true
        onFallback()
        return invoke(METHOD_EXPAND_NOTIFICATIONS)
    }
}

object DefaultHome {
    fun isDefault(context: Context): Boolean =
        context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)

    fun requestIntent(context: Context): Intent =
        context.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_HOME)
}

class FoyerWidgetHost(context: Context) : AppWidgetHost(context, HOST_ID) {
    override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
        FoyerWidgetHostView(context)

    companion object {
        const val HOST_ID = 0xF0E
    }
}

/**
 * State machine for widget long-press and post-long-press drag detection.
 *
 * Kept pure so every gesture transition (including lift without drag, child disallow-intercept,
 * rejected down, multi-touch, and focus loss) is directly unit-testable.
 */
internal class WidgetTouchController(
    private val slop: Float,
    private val scheduleLongPress: () -> Unit,
    private val cancelScheduledLongPress: () -> Unit,
    private val onLongPress: () -> Unit,
    private val onDragStart: (x: Float, y: Float) -> Unit,
    private val onDragMove: (x: Float, y: Float) -> Unit,
    private val onDragEnd: (completed: Boolean) -> Unit,
) {
    var activePointerId = INVALID_POINTER
        private set
    private var downRawX = 0f
    private var downRawY = 0f
    var longPressed = false
        private set
    private var dragging = false
    private var childCancelled = false

    fun onDown(pointerId: Int, rawX: Float, rawY: Float) {
        // Every new touch starts fresh and must never inherit state from an earlier gesture.
        reset(completed = false)
        activePointerId = pointerId
        downRawX = rawX
        downRawY = rawY
        scheduleLongPress()
    }

    fun onDownRejected() {
        reset(completed = false)
    }

    fun onLongPressTimeout(): Boolean {
        if (activePointerId == INVALID_POINTER || longPressed) return false
        longPressed = true
        onLongPress()
        return true
    }

    /** Returns true once on the first event after long-press fires so the host can cancel children. */
    fun consumeChildCancel(): Boolean {
        if (!longPressed || childCancelled) return false
        childCancelled = true
        return true
    }

    fun onMove(rawX: Float?, rawY: Float?): Boolean {
        if (longPressed) {
            if (rawX != null && rawY != null) {
                if (!dragging && hypot(rawX - downRawX, rawY - downRawY) > slop) {
                    dragging = true
                    onDragStart(downRawX, downRawY)
                }
                if (dragging) onDragMove(rawX, rawY)
            }
            return true
        }
        if (rawX == null || rawY == null || hypot(rawX - downRawX, rawY - downRawY) > slop) {
            cancelScheduledLongPress()
        }
        return false
    }

    fun onPointerDown(): Boolean {
        if (longPressed) return true
        cancelScheduledLongPress()
        return false
    }

    fun onPointerUp(pointerId: Int): Boolean {
        if (longPressed) {
            if (pointerId == activePointerId) reset(completed = true)
            return true
        }
        if (pointerId == activePointerId) {
            cancelScheduledLongPress()
            activePointerId = INVALID_POINTER
        }
        return false
    }

    fun onUp(): Boolean {
        val owned = longPressed
        reset(completed = true)
        return owned
    }

    fun onCancel(): Boolean {
        val owned = longPressed
        reset(completed = false)
        return owned
    }

    fun cancelPendingLongPress() {
        cancelScheduledLongPress()
    }

    fun reset(completed: Boolean = false) {
        cancelScheduledLongPress()
        val wasDragging = dragging
        activePointerId = INVALID_POINTER
        longPressed = false
        dragging = false
        childCancelled = false
        if (wasDragging) onDragEnd(completed)
    }

    companion object {
        const val INVALID_POINTER = -1
    }
}

/**
 * Widgets swallow touches and scrollable children may disallow interception, so long-press is
 * tracked in [dispatchTouchEvent] in screen coordinates. Once it fires, children are cancelled
 * and moving the finger drags the widget.
 */
class FoyerWidgetHostView(context: Context) : AppWidgetHostView(context) {
    var onLongPress: (() -> Unit)? = null
    var allowLongPress: () -> Boolean = { true }

    /** No framework padding (8dp a side): like Pixel Launcher, the widget gets its whole cell area. */
    override fun setAppWidget(appWidgetId: Int, info: AppWidgetProviderInfo?) {
        super.setAppWidget(appWidgetId, info)
        setPadding(0, 0, 0, 0)
    }

    /**
     * Tells the widget its real size. The framework subtracts its default padding from what it
     * reports even with the padding gone, so widgets laid themselves out 16dp too small.
     */
    fun reportSize(widthDp: Float, heightDp: Float) {
        val pad = getDefaultPaddingForWidget(context, null, null)
        val density = resources.displayMetrics.density
        val w = widthDp + (pad.left + pad.right) / density
        val h = heightDp + (pad.top + pad.bottom) / density
        updateAppWidgetSize(Bundle(), listOf(SizeF(w, h)))
    }

    /** Drag after the long press: start (from where the finger went down), moves, then end or cancel. */
    var onDragStart: ((x: Float, y: Float) -> Unit)? = null
    var onDragMove: ((x: Float, y: Float) -> Unit)? = null
    var onDragEnd: ((completed: Boolean) -> Unit)? = null

    private val longPress: Runnable = Runnable {
        if (!isAttachedToWindow || !allowLongPress()) return@Runnable
        touch.onLongPressTimeout()
    }

    private val touch: WidgetTouchController = WidgetTouchController(
        slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat(),
        scheduleLongPress = { postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong()) },
        cancelScheduledLongPress = { removeCallbacks(longPress) },
        onLongPress = {
            // Keep the feed (and anything else up the tree) from taking the gesture over.
            parent?.requestDisallowInterceptTouchEvent(true)
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            onLongPress?.invoke()
        },
        onDragStart = { x, y -> onDragStart?.invoke(x, y) },
        onDragMove = { x, y -> onDragMove?.invoke(x, y) },
        onDragEnd = { completed -> onDragEnd?.invoke(completed) },
    )

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            touch.onDown(ev.getPointerId(0), ev.rawX, ev.rawY)
            val handled = super.dispatchTouchEvent(ev)
            if (!handled) touch.onDownRejected()
            return handled
        }
        if (touch.consumeChildCancel()) {
            val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
            try {
                super.dispatchTouchEvent(cancel)
            } finally {
                cancel.recycle()
            }
        }
        val owned = when (ev.actionMasked) {
            // Screen coordinates: while the feed scrolls, the widget moves along with the finger.
            MotionEvent.ACTION_MOVE -> {
                val index = ev.findPointerIndex(touch.activePointerId)
                if (index >= 0) touch.onMove(ev.getRawX(index), ev.getRawY(index))
                else touch.onMove(null, null)
            }
            MotionEvent.ACTION_POINTER_DOWN -> touch.onPointerDown()
            MotionEvent.ACTION_POINTER_UP -> touch.onPointerUp(ev.getPointerId(ev.actionIndex))
            MotionEvent.ACTION_UP -> touch.onUp()
            MotionEvent.ACTION_CANCEL -> touch.onCancel()
            else -> touch.longPressed
        }
        return if (owned) true else super.dispatchTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean = when (ev.actionMasked) {
        // Claim non-clickable widget areas so Compose still delivers MOVE/UP/CANCEL to clear the
        // long-press timer; feed scrolling still works because disallowIntercept stays false.
        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
        else -> super.onTouchEvent(ev)
    }

    override fun cancelLongPress() {
        super.cancelLongPress()
        touch.cancelPendingLongPress()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) touch.reset(completed = false)
    }

    override fun onDetachedFromWindow() {
        touch.reset(completed = false)
        super.onDetachedFromWindow()
    }
}

const val WIDGET_INSET_DP = 8

/** Widget size bounds in grid cells. */
data class WidgetSpan(val w: Int, val h: Int, val minW: Int, val minH: Int, val maxW: Int, val maxH: Int, val resizeH: Boolean, val resizeV: Boolean)

internal fun initialWidgetCells(target: Int, minPx: Int, cellPx: Float, insetPx: Float, max: Int): Int =
    maxOf(target, ceil((minPx + insetPx * 2) / cellPx).toInt()).coerceIn(1, max)

fun widgetSpan(info: AppWidgetProviderInfo, cellWidthPx: Float, cellHeightPx: Float, density: Float, cols: Int): WidgetSpan {
    val insetPx = WIDGET_INSET_DP * density
    fun cells(px: Int, cell: Float, max: Int) = initialWidgetCells(0, px, cell, insetPx, max)
    val w = initialWidgetCells(info.targetCellWidth, info.minWidth, cellWidthPx, insetPx, cols)
    val h = initialWidgetCells(info.targetCellHeight, info.minHeight, cellHeightPx, insetPx, 20)
    val minW = if (info.minResizeWidth > 0) cells(info.minResizeWidth, cellWidthPx, cols) else w
    val minH = if (info.minResizeHeight > 0) cells(info.minResizeHeight, cellHeightPx, 20) else h
    val maxW = if (info.maxResizeWidth > 0) cells(info.maxResizeWidth, cellWidthPx, cols) else cols
    val maxH = if (info.maxResizeHeight > 0) cells(info.maxResizeHeight, cellHeightPx, 20) else 20
    return WidgetSpan(
        w, h, minOf(minW, w), minOf(minH, h), maxOf(maxW, w), maxOf(maxH, h),
        resizeH = info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0,
        resizeV = info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0,
    )
}
