package app.foyer

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.UserHandle
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import app.foyer.data.AppInfo
import app.foyer.data.Edits
import app.foyer.data.WidgetContent
import app.foyer.system.DefaultHome
import app.foyer.system.GestureNavContract
import app.foyer.system.GestureReturnHost
import app.foyer.system.Launch
import app.foyer.system.StatusBar
import app.foyer.system.widgetSpan
import app.foyer.ui.FoyerRoot
import app.foyer.ui.LauncherActions
import app.foyer.ui.LauncherState

internal fun isSettingsLaunchIntent(action: String?, hasLauncherCategory: Boolean): Boolean = when (action) {
    Intent.ACTION_APPLICATION_PREFERENCES -> true
    Intent.ACTION_MAIN -> hasLauncherCategory
    else -> false
}

internal fun isSettingsLaunchIntent(intent: Intent?): Boolean =
    intent != null && isSettingsLaunchIntent(intent.action, intent.hasCategory(Intent.CATEGORY_LAUNCHER))

/**
 * Tracks whether [MainActivity] stayed visible since its last resume.
 * Android pauses an already-visible `singleTask` activity before delivering `onNewIntent`, so
 * checking `Lifecycle.State.RESUMED` inside `onNewIntent` misses Home presses while already home;
 * conversely, `onStart` may run before `onNewIntent` when returning from another app.
 */
internal class HomeVisibilityTracker {
    var wasResumedSinceStop: Boolean = false
        private set

    fun onResume() {
        wasResumedSinceStop = true
    }

    fun onStop() {
        wasResumedSinceStop = false
    }

    fun isAlreadyHome(hasWindowFocus: Boolean): Boolean = wasResumedSinceStop && hasWindowFocus
}

class MainActivity : ComponentActivity(), LauncherActions {
    private val graph: Graph get() = (application as FoyerApp).graph
    private var state: LauncherState? = null
    private lateinit var gestureReturn: GestureReturnHost
    private val visibilityTracker = HomeVisibilityTracker()

    /** Widget being added while the system asks for bind permission or the widget configures itself. */
    private var pending: PendingWidget? = null

    private class PendingWidget(val id: Int, val info: AppWidgetProviderInfo, val x: Int, val y: Int)

    private val bindWidget = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val p = pending ?: return@registerForActivityResult
        if (result.resultCode == RESULT_OK) configureOrPlace(p) else abandon(p)
    }

    private val requestHome = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        state?.isDefaultHome = DefaultHome.isDefault(this)
        graph.cleanupFolderProfiles()
        graph.apps.reload() // shortcuts become available once we are the home app
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { false },
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { false },
        )
        super.onCreate(savedInstanceState)
        gestureReturn = GestureReturnHost(this) { hidden -> state?.gestureHiddenTarget = hidden }
        setContent {
            val scope = rememberCoroutineScope()
            val s = remember {
                LauncherState(graph, scope, this).apply {
                    isDefaultHome = DefaultHome.isDefault(this@MainActivity)
                    settingsOpen = isSettingsLaunchIntent(intent) || !isDefaultHome
                }
            }
            state = s
            FoyerRoot(s)
        }
        GestureNavContract.fromIntent(intent)?.let { contract ->
            window.decorView.post { handleGestureContract(contract) }
        }
    }

    override fun onStart() {
        super.onStart()
        graph.widgetHost.startListening()
    }

    override fun onResume() {
        super.onResume()
        visibilityTracker.onResume()
        state?.isDefaultHome = DefaultHome.isDefault(this)
        graph.cleanupFolderProfiles()
    }

    override fun onStop() {
        super.onStop()
        visibilityTracker.onStop()
        gestureReturn.cancel()
        graph.widgetHost.stopListening()
        // Coming back home should show home, not a stale search.
        state?.let {
            it.dismissOverlays()
            if (it.hasSearchUi) it.closeSearch(animated = false)
        }
    }

    override fun onDestroy() {
        if (::gestureReturn.isInitialized) gestureReturn.cancel()
        super.onDestroy()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && ::gestureReturn.isInitialized) {
            gestureReturn.cancel()
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onNewIntent(intent: Intent) {
        val wasVisible = visibilityTracker.isAlreadyHome(hasWindowFocus())
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            state?.onHomePressed(wasVisible)
            GestureNavContract.fromIntent(intent)?.let(::handleGestureContract)
        } else if (isSettingsLaunchIntent(intent)) {
            state?.openSettings()
        }
    }

    private fun handleGestureContract(contract: GestureNavContract) {
        gestureReturn.cancel()
        val current = state ?: return
        val target = current.resolveGestureReturn(contract.componentName, contract.user) ?: return
        gestureReturn.start(contract, target, current.themedIconPalette)
    }

    @Deprecated("Widget configuration still uses the classic result API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CONFIGURE) return
        val p = pending ?: return
        if (resultCode == RESULT_OK) place(p) else abandon(p)
    }

    // --- LauncherActions ---

    override fun launchApp(app: AppInfo, bounds: Rect?) = Launch.app(this, app, bounds)

    override fun launchShortcut(pkg: String, id: String, user: UserHandle, bounds: Rect?) =
        Launch.shortcut(this, pkg, id, user, bounds)

    override fun appDetails(app: AppInfo) = Launch.appDetails(this, app)

    override fun uninstall(app: AppInfo) = Launch.uninstall(this, app)

    override fun wallpaper() = Launch.wallpaper(this)

    override fun requestDefaultHome() {
        requestHome.launch(DefaultHome.requestIntent(this))
    }

    override fun expandNotifications() = StatusBar.expandNotifications(this)

    override fun expandQuickSettings() = StatusBar.expandQuickSettings(this)

    override fun webSearch(query: String) = Launch.webSearch(this, query)

    override fun addWidget(info: AppWidgetProviderInfo, x: Int, y: Int) {
        val id = graph.widgetHost.allocateAppWidgetId()
        val p = PendingWidget(id, info, x, y)
        pending = p
        if (graph.widgetManager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) {
            configureOrPlace(p)
        } else {
            bindWidget.launch(
                Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile),
            )
        }
    }

    override fun reconfigureWidget(widgetId: Int) {
        try {
            graph.widgetHost.startAppWidgetConfigureActivityForResult(this, widgetId, 0, REQUEST_RECONFIGURE, null)
        } catch (e: Exception) {
            android.util.Log.w("Foyer", "Cannot reconfigure widget $widgetId", e)
        }
    }

    private fun configureOrPlace(p: PendingWidget) {
        val optional = p.info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (p.info.configure != null && !optional) {
            try {
                graph.widgetHost.startAppWidgetConfigureActivityForResult(this, p.id, 0, REQUEST_CONFIGURE, null)
                return
            } catch (e: Exception) {
                android.util.Log.w("Foyer", "Cannot configure widget", e)
                abandon(p)
                return
            }
        }
        place(p)
    }

    private fun place(p: PendingWidget) {
        pending = null
        val (cw, ch) = graph.cellSizePx
        graph.layout.edit { l ->
            val span = widgetSpan(p.info, cw, ch, resources.displayMetrics.density, l.columns)
            // Where the user long-pressed, if it fits; otherwise the first spot that does.
            val x = p.x.coerceAtMost(l.columns - span.w)
            val (fx, fy) = if (l.isFree(x, p.y, span.w, span.h)) x to p.y else l.firstFree(span.w, span.h, fromY = p.y)
            Edits.add(l, WidgetContent(p.id, p.info.provider.flattenToString()), fx, fy, span.w, span.h)
        }
    }

    private fun abandon(p: PendingWidget) {
        pending = null
        graph.widgetHost.deleteAppWidgetId(p.id)
    }

    private companion object {
        const val REQUEST_CONFIGURE = 11
        const val REQUEST_RECONFIGURE = 12
    }
}
