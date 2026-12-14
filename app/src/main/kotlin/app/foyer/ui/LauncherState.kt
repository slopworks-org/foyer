package app.foyer.ui

import androidx.compose.ui.graphics.vector.ImageVector
import android.appwidget.AppWidgetProviderInfo
import android.graphics.Rect
import android.os.UserHandle
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.annotation.StringRes
import app.foyer.R
import app.foyer.Graph
import app.foyer.data.FolderContent
import app.foyer.data.AppContent
import app.foyer.data.AppInfo
import app.foyer.data.Content
import app.foyer.data.Edits
import app.foyer.data.HomeItem
import app.foyer.data.LayoutChange
import app.foyer.data.TransferResult
import app.foyer.data.HomeLayout
import app.foyer.data.Icon
import app.foyer.data.ShortcutContent
import app.foyer.data.ShortcutEntry
import app.foyer.data.WidgetContent
import kotlinx.coroutines.CoroutineScope
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.roundToInt

interface LauncherActions {
    fun launchApp(app: AppInfo, bounds: Rect?)
    fun launchShortcut(pkg: String, id: String, user: UserHandle, bounds: Rect?)
    fun appDetails(app: AppInfo)
    fun uninstall(app: AppInfo)
    fun wallpaper()
    fun requestDefaultHome()
    fun expandNotifications()
    fun expandQuickSettings()
    fun webSearch(query: String)
    fun addWidget(info: AppWidgetProviderInfo, x: Int, y: Int)
    fun reconfigureWidget(widgetId: Int)
}

class MenuAction(@StringRes val label: Int, val icon: ImageVector, val onClick: () -> Unit)

/**
 * Long-press popup: app shortcuts and actions. [anchor] is in root px; with [onIcon] it is an
 * icon tile, and the popup lines up with the icon itself rather than the whole cell.
 */
class MenuSpec(
    val anchor: androidx.compose.ui.geometry.Rect,
    val shortcuts: List<ShortcutEntry> = emptyList(),
    val actions: List<MenuAction>,
    val onIcon: Boolean = false,
)

/** Resolve the physical anchor once for both touch and accessibility menus. */
internal fun itemMenuSpec(
    content: Content,
    anchor: androidx.compose.ui.geometry.Rect,
    folderSurface: androidx.compose.ui.geometry.Rect?,
    shortcuts: List<ShortcutEntry>,
    actions: List<MenuAction>,
): MenuSpec {
    val largeFolder = content is FolderContent && content.large
    return MenuSpec(if (largeFolder) folderSurface ?: anchor else anchor, shortcuts, actions,
        onIcon = content !is WidgetContent && !largeFolder)
}

sealed interface DragSource {
    data class Placed(val item: HomeItem) : DragSource
    data class Member(val folderId: Long, val key: app.foyer.data.AppKey, val entryId: String) : DragSource
    data class New(val content: Content) : DragSource
}

internal enum class MergePhase { Preview, Released, Reversing, Committed }

internal class MergePreview(val target: HomeItem, val bounds: androidx.compose.ui.geometry.Rect, val incoming: Icon?) {
    val progress = Animatable(0f)
    var phase by mutableStateOf(MergePhase.Preview)
    val released get() = phase != MergePhase.Preview
    val committed get() = phase == MergePhase.Committed
    var job: kotlinx.coroutines.Job? = null
}

internal sealed interface LandingResult {
    data object Pending : LandingResult
    data class Committed(val entryId: String) : LandingResult
    data object Returning : LandingResult
}

internal data class FolderLanding(val source: DragSession, val folderId: Long, val key: app.foyer.data.AppKey,
    val icon: Icon?, val origin: Offset, val scale: Float, val velocity: Offset = Offset.Zero,
    val releasedNanos: Long = System.nanoTime()) {
    var result by mutableStateOf<LandingResult>(LandingResult.Pending)
    val entryId get() = (result as? LandingResult.Committed)?.entryId
    val validated get() = result != LandingResult.Pending
    val returning get() = result == LandingResult.Returning
    var renderedBounds: androidx.compose.ui.geometry.Rect? = null
}

/** Presentation only: authoritative singleton replacement has already committed. */
internal class FolderCollapse(val item: HomeItem, val key: app.foyer.data.AppKey,
    val start: androidx.compose.ui.geometry.Rect, val surface: androidx.compose.ui.geometry.Rect,
    val panel: Boolean, val icon: Icon?) {
    val progress = Animatable(0f)
    var frame by mutableStateOf(start)
    var surfaceFrame by mutableStateOf(surface)
}

@Stable
class DragSession(
    val source: DragSource,
    val icon: Icon?,
    /** Anchor minus pointer, px. The anchor is the icon centre, or a widget's top-left corner. */
    val anchorOffset: Offset,
    pointer: Offset,
    /** Initial visual offset from [anchor], animated to zero when a search drag slides under the finger. */
    val pickupOffset: Offset = Offset.Zero,
    val initialScale: Float = 1f,
) {
    internal val incomingId = (source as? DragSource.Member)?.entryId ?: java.util.UUID.randomUUID().toString()
    internal var previewCache: Pair<Pair<HomeLayout, DropTarget.Folder>, FolderDropPreview?>? = null
    internal var mergeBounds = emptyMap<Long, androidx.compose.ui.geometry.Rect>()
    internal var folderTargets: Map<Long, androidx.compose.ui.geometry.Rect>? = null
    internal var folderSurfaces: Map<Long, androidx.compose.ui.geometry.Rect>? = null
    internal var displacementTarget: DropTarget? = null
    internal var displacementReady by mutableStateOf<DropTarget?>(null)
    internal var displacementJob: kotlinx.coroutines.Job? = null
    internal var mergeScroll = 0
    var visualScale = initialScale
    var visualOffset = pickupOffset
    internal var pendingFolderDrop: FolderDropPreview? = null
    val origin = pointer + anchorOffset + pickupOffset
    var released by mutableStateOf(false)
    var pointer by mutableStateOf(pointer)
    val anchor get() = pointer + anchorOffset
    val visualAnchor get() = anchor + visualOffset
    val content: Content get() = when (source) {
        is DragSource.Placed -> source.item.content
        is DragSource.Member -> AppContent(source.key)
        is DragSource.New -> source.content
    }
    val w get() = (source as? DragSource.Placed)?.item?.w ?: 1
    val h get() = (source as? DragSource.Placed)?.item?.h ?: 1
    val placedId get() = (source as? DragSource.Placed)?.item?.id
    val isWidget get() = content is WidgetContent
}

sealed interface DropTarget {
    data class Merge(val target: HomeItem) : DropTarget
    data class Feed(val x: Int, val y: Int) : DropTarget
    data class Folder(val id: Long, val index: Int = Int.MAX_VALUE) : DropTarget
    data class Dock(val slot: Int) : DropTarget
    data class Action(val action: DockAction) : DropTarget
}

internal sealed interface UndoRemoval {
    data class Placed(val item: HomeItem) : UndoRemoval
    data class FolderMember(val folder: HomeItem) : UndoRemoval
}

@Stable
class LauncherState(val graph: Graph, private val scope: CoroutineScope, val actions: LauncherActions,
    private val validateDropApps: suspend (List<app.foyer.data.AppKey>) -> Set<app.foyer.data.AppKey> = graph.apps::missingFolderApps,
) {
    // --- search ---
    val searchProgress = Animatable(0f)
    var query by mutableStateOf("")
    val searchFocus = FocusRequester()
    var keyboard: SoftwareKeyboardController? = null
    var focusManager: FocusManager? = null
    val searchOpen get() = searchProgress.targetValue > 0.5f

    /** Snapshot copy of [Graph.searchable] so tiles recompose when apps finish loading. */
    var searchable by mutableStateOf(graph.searchable.value)

    /**
     * Where the dock's icon row ends (and its search bar begins), in root px, with the dock at
     * rest; and the height of the handle plus icon row above it.
     */
    var dockRowBottomPx = 0f
    var dockContentPx = 0f

    /**
     * The line between the dock's icons and search content at progress [p], in root px. The dock
     * rests on the keyboard while it is up ([lift] px above the navigation bar), and the line
     * travels from there to the top of the screen; the icons ride above it, results below it.
     */
    fun searchEdge(p: Float, lift: Float) = (dockRowBottomPx - lift) * (1f - p)

    /** Left/right inset of the dock's search bar, which the search field matches exactly. */
    var searchBarInset by mutableStateOf(16.dp)

    /** The search field may only hold focus while search is in use; otherwise focus restore would pop the IME on home. */
    var searchActive by mutableStateOf(false)

    // --- overlays ---
    var folderFeedback by mutableStateOf<Int?>(null)
    private var requestedFolder by mutableStateOf<Long?>(null)
    var openFolder: Long?
        get() = requestedFolder?.takeIf { id -> (graph.layout.layout.value.items.find { it.id == id }?.content as? FolderContent)?.large == false }
        set(value) { requestedFolder = value?.takeIf { id -> (graph.layout.layout.value.items.find { it.id == id }?.content as? FolderContent)?.large == false } }
    val folderBounds = mutableStateMapOf<Long, androidx.compose.ui.geometry.Rect>()
    var folderInsetPx = 0f
    val folderSurfaceBounds = mutableStateMapOf<Long, androidx.compose.ui.geometry.Rect>()
    internal var folderPanel by mutableStateOf<FolderPanelGeometry?>(null)
        private set
    val folderTransitionId get() = folderPanel?.id
    val folderGridBounds get() = folderPanel?.grid
    val folderHitGridBounds get() = folderPanel?.hitGrid
    val folderGridColumns get() = folderPanel?.columns ?: 2
    val folderRowHeight get() = folderPanel?.rowHeight ?: 1f
    val folderGridScroll get() = folderPanel?.scroll ?: 0f
    internal val folderContentViewport get() = folderPanel?.viewport
    internal fun registerPanel(panel: FolderPanelGeometry) { folderPanel = panel }
    internal fun clearPanel(panel: FolderPanelGeometry) { if (folderPanel === panel) folderPanel = null }
    internal var folderLanding by mutableStateOf<FolderLanding?>(null)
    internal val folderCollapses = mutableStateMapOf<Long, FolderCollapse>()
    private var presentedLayout = graph.layout.layout.value

    /** Capture before old compositions and their live geometry are disposed. Never replay on load. */
    internal fun observeFolderChanges(icon: Float, inset: Float) {
        val change = graph.layout.takePresentation()
        val current = change.layout
        if (current === presentedLayout) return
        val replacements = change.replacements.associateBy { it.placedId }
        val previous = presentedLayout
        if (menuOwner != null && previous.items.find { it.id == menuOwner } != current.items.find { it.id == menuOwner }) {
            menu = null; menuOwner = null
        }
        presentedLayout = current
        folderCollapses.keys.toList().forEach { id ->
            val collapse = folderCollapses[id]!!
            if (current.items.find { it.id == id }?.content != AppContent(collapse.key)) folderCollapses.remove(id)
        }
        previous.items.forEach { old ->
            val folder = old.content as? FolderContent ?: return@forEach
            if (folder.large) return@forEach
            val next = current.items.find { it.id == old.id } ?: return@forEach
            val app = next.content as? AppContent ?: return@forEach
            val survivor = replacements[old.id]?.let { remaining -> folder.entries.find { it.id == remaining.survivor.id } } ?: return@forEach
            val surface = folderSurfaceBounds[old.id] ?: return@forEach
            val panel = folderTransitionId == old.id
            val start = if (panel) panelMemberVisual(old.id, survivor.id) { panelMemberBounds[old.id to survivor.id] }?.bounds
                else memberBounds[old.id to survivor.id]
            // Cleanup may preserve the occurrence currently owned by a drag or return flight.
            // Transfer that visual before disposing the old member gesture can cancel it again.
            val held = drag?.takeIf { session ->
                (session.source as? DragSource.Member)?.let { it.folderId == old.id && it.entryId == survivor.id } == true
            }
            val flight = folderLanding?.takeIf { landing ->
                (landing.source.source as? DragSource.Member)?.let { it.folderId == old.id && it.entryId == survivor.id } == true
            }
            val movingFrame = flight?.renderedBounds ?: (held ?: flight?.source)?.let { session ->
                val diameter = icon * session.visualScale
                androidx.compose.ui.geometry.Rect(session.visualAnchor - Offset(diameter / 2, diameter / 2),
                    androidx.compose.ui.geometry.Size(diameter, diameter))
            }
            if (held != null || flight != null) {
                stopGestureWork(held ?: flight?.source)
                if (flight != null) folderLanding = null
                if (held != null) drag = null
            }
            val frame = movingFrame ?: start ?: closedFolderSlot(folder, survivor.id, surface, icon, inset)
            folderCollapses[old.id] = FolderCollapse(old, app.app, frame,
                if (panel) folderPanelBounds ?: surface else surface, panel, appFor(app)?.icon)
            if (menuOwner == old.id) { menu = null; menuOwner = null }
        }
    }

    /** Prefer live lazy placement, retaining the caller's measured/resting fallback policy. */
    internal fun panelMemberVisual(id: Long, entryId: String?, fallback: () -> androidx.compose.ui.geometry.Rect?): FolderMemberVisual? =
        folderMemberFrames[id to entryId]?.invoke() ?: fallback()?.let { FolderMemberVisual(it, 1f) }

    internal val folderMemberFrames = mutableMapOf<Pair<Long, String>, () -> FolderMemberVisual?>()
    val memberBounds = mutableStateMapOf<Pair<Long, String>, androidx.compose.ui.geometry.Rect>()
    val panelMemberBounds = mutableStateMapOf<Pair<Long, String>, androidx.compose.ui.geometry.Rect>()
    val folderPanelBounds get() = folderPanel?.bounds
    private var hoverJob: kotlinx.coroutines.Job? = null
    private var hoverFolder: Long? = null
    val appIconBounds = mutableStateMapOf<Long, androidx.compose.ui.geometry.Rect>()
    val shortcutIconBounds = mutableStateMapOf<Long, androidx.compose.ui.geometry.Rect>()
    val widgetBounds = mutableStateMapOf<Long, androidx.compose.ui.geometry.Rect>()
    // Bounds must belong to the currently measured layout, not a previous scroll/reflow.
    internal val appIconMeasurements = mutableMapOf<Long, Pair<HomeItem, Int>>()
    var gestureHiddenTarget by mutableStateOf<GestureTargetId?>(null)
    var lastLaunchedTarget: GestureTargetId? = null
    var themedIconPalette = ThemedIconPalette()
    val mergeReady get() = mergeIntent.candidate
    internal var mergeFeedback: ((Boolean) -> Unit)? = null
    internal var platformMergeFeedback: (Boolean) -> Unit = {}
    private val mergeReadiness = MergeReadiness { (mergeFeedback ?: platformMergeFeedback)(it) }
    private var mergeIntent by mutableStateOf(MergeIntent())
    internal val mergePreviews = androidx.compose.runtime.mutableStateListOf<MergePreview>()
    internal var feedAutoScrolling = false
    private var lastFeedScroll = 0
    private var validationJob: kotlinx.coroutines.Job? = null
    private var pendingValidation: kotlinx.coroutines.CompletableDeferred<Set<app.foyer.data.AppKey>?>? = null

    /** One worker may outlive the UI deadline if Binder blocks; never queue more behind it. */
    private suspend fun validateWithinDeadline(keys: List<app.foyer.data.AppKey>): Set<app.foyer.data.AppKey>? {
        if (pendingValidation?.isCompleted == false) return null
        val result = kotlinx.coroutines.CompletableDeferred<Set<app.foyer.data.AppKey>?>()
        pendingValidation = result
        // A sibling of the UI waiter: cancellation of await must not wait for blocking I/O.
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try { result.complete(validateDropApps(keys)) }
            catch (_: Exception) { result.complete(null) }
        }
        return kotlinx.coroutines.withTimeoutOrNull(1500) { result.await() }
    }
    private var menuOwner: Long? = null
    var menu by mutableStateOf<MenuSpec?>(null)
    internal fun isMenuFor(itemId: Long): Boolean = menu != null && menuOwner == itemId
    var selectedWidget by mutableStateOf<Long?>(null)
    var selectedFolder by mutableStateOf<Long?>(null)
    val hasItemSelection get() = selectedWidget != null || selectedFolder != null
    internal var draggingWidgetEdge by mutableStateOf<ResizeEdge?>(null)
    var widgetPickerAt by mutableStateOf<Pair<Int, Int>?>(null)
    var settingsOpen by mutableStateOf(false)
    internal var settingsClosingCheck: () -> Boolean = { false }
    internal val settingsClosing: Boolean get() = settingsClosingCheck()
    var settingsSessionId by mutableStateOf(0)
        private set
    var aliasEditor by mutableStateOf<AppInfo?>(null)
    var isDefaultHome by mutableStateOf(true)

    /** Only the bare feed reserves the full screen for home gestures. */
    val isHomeIdle get() = searchProgress.value == 0f && !searchActive && menu == null && !hasItemSelection && widgetPickerAt == null && !settingsOpen && aliasEditor == null && openFolder == null

    // --- geometry, filled in by the UI ---
    val feedScroll = ScrollState(0)
    var rootCoords: LayoutCoordinates? = null
    var gridCoords: LayoutCoordinates? = null
    var viewportCoords: LayoutCoordinates? = null
    var dockCoords: LayoutCoordinates? = null
    var dockSurfaceCoords: LayoutCoordinates? = null
    internal var removeZoneBounds: androidx.compose.ui.geometry.Rect? = null
    internal var uninstallZoneBounds: androidx.compose.ui.geometry.Rect? = null
    internal var pendingUndo by mutableStateOf<UndoRemoval?>(null)
        private set
    private var undoJob: kotlinx.coroutines.Job? = null
    var cellW by mutableStateOf(1f)
    var cellH by mutableStateOf(1f)
    var iconSize by mutableStateOf(56.dp)

    // --- drag & drop ---
    var drag by mutableStateOf<DragSession?>(null)
        private set

    /** Where (root px) a just-dropped item should spring from. Consumed by the item. */
    val dropOrigins = mutableStateMapOf<Long, Offset>()

    internal val layout get() = graph.layout.layout.value

    /**
     * Search position while a finger drags it. Kept here synchronously: launching one snapTo
     * per touch event would let them read stale values and drop part of the movement.
     */
    var searchDragProgress = 0f
        private set

    private var searchDragging = false
    private var searchDragOpening = false
    private var searchDragHadKeyboard = false

    fun beginSearchDrag(opening: Boolean) {
        if (settingsOpen) return
        searchDragging = true
        searchDragProgress = searchProgress.value
        searchDragOpening = opening
        searchDragHadKeyboard = searchActive
    }

    fun dragSearch(delta: Float) {
        if (!searchDragging) return
        searchDragProgress = (searchDragProgress + delta).coerceIn(0f, 1f)
        val target = searchDragProgress
        scope.launch { searchProgress.snapTo(target) }
        // The keyboard waits until the gesture clearly means it: 30% of the way, both ways, so
        // even a slow pull looks calm. Going back past the point undoes it right away, with a
        // little slack so it does not flicker at the threshold.
        val (showAt, hideAt) = if (searchDragOpening) KEYBOARD_AT to KEYBOARD_AT - 0.1f else 1f - KEYBOARD_AT + 0.1f to 1f - KEYBOARD_AT
        if (target >= showAt && !searchActive) showKeyboard()
        if (target < hideAt && searchActive) hideKeyboard()
    }

    /** Search slides over the whole screen, so drags are measured against its height. */
    val screenHeight get() = (rootCoords?.size?.height ?: 1).coerceAtLeast(1).toFloat()

    /**
     * Finger lifted after dragging search open ([opening]) or shut. [velocityY] is in px/s,
     * positive downwards. A short flick or a quarter of the way is enough either way.
     */
    fun releaseSearchDrag(velocityY: Float, opening: Boolean) {
        if (!searchDragging) return
        searchDragging = false
        val v = -velocityY / screenHeight
        val open = if (opening) {
            velocityY < -FLICK || (velocityY < FLICK && searchDragProgress > 0.25f)
        } else {
            !(velocityY > FLICK || (velocityY > -FLICK && searchDragProgress < 0.75f))
        }
        if (open) openSearch(v) else closeSearch(velocity = v)
    }

    /** Revert an interrupted search drag to the state it started from (e.g. system gesture takeover). */
    fun cancelSearchDrag(opening: Boolean) {
        if (!searchDragging) return
        searchDragging = false
        if (opening) {
            closeSearch()
        } else {
            if (searchDragHadKeyboard && !searchActive) showKeyboard()
            scope.launch {
                searchProgress.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow))
            }
        }
    }

    fun openSearch(velocity: Float = 0f) {
        commitPendingUndo()
        dismissOverlays()
        // Ask for the keyboard right away so it slides in together with the panel.
        showKeyboard()
        scope.launch {
            searchProgress.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow), velocity)
        }
    }

    private var keyboardJob: kotlinx.coroutines.Job? = null

    fun showKeyboard() {
        searchActive = true
        keyboardJob?.cancel()
        keyboardJob = scope.launch {
            withFrameNanos { } // let the field become focusable first
            if (!searchActive) return@launch
            try {
                searchFocus.requestFocus()
            } catch (_: IllegalStateException) {
            }
            keyboard?.show()
        }
    }

    private fun hideKeyboard() {
        keyboardJob?.cancel()
        keyboardJob = null
        keyboard?.hide()
        focusManager?.clearFocus(force = true)
        searchActive = false
    }

    fun closeSearch(animated: Boolean = true, velocity: Float = 0f) {
        searchDragging = false
        searchDragProgress = 0f
        hideKeyboard()
        scope.launch {
            if (animated) {
                searchProgress.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow), velocity)
            } else {
                searchProgress.snapTo(0f)
            }
            // A drag that started in search still needs its source row composed.
            if (drag == null && !searchOpen) query = ""
        }
    }

    internal val hasSearchUi: Boolean
        get() = searchOpen || searchActive || searchDragging || searchProgress.value > 0.001f

    fun dismissOverlays() {
        if (openFolder != null) { keyboard?.hide(); focusManager?.clearFocus() }
        menu = null
        menuOwner = null
        selectedWidget = null
        selectedFolder = null
        draggingWidgetEdge = null
        openFolder = null
    }

    /** Home button pressed: cancel drag and dismiss all overlays/search; if already visible and idle, scroll feed to the top. */
    fun onHomePressed(wasVisible: Boolean) {
        val searchVisible = hasSearchUi
        val hadOverlay = drag != null || draggingWidgetEdge != null || openFolder != null || menu != null ||
            hasItemSelection || widgetPickerAt != null || settingsOpen || searchVisible || aliasEditor != null
        val hadTextOverlay = openFolder != null || widgetPickerAt != null || aliasEditor != null
        cancelDrag()
        dismissOverlays()
        aliasEditor = null
        widgetPickerAt = null
        settingsOpen = false
        settingsClosingCheck = { false }
        settingsSessionId++
        if (searchVisible) {
            closeSearch(animated = wasVisible)
        } else if (hadTextOverlay) {
            keyboard?.hide()
            focusManager?.clearFocus(force = true)
        }
        if (wasVisible && !hadOverlay && feedScroll.value > 0) scope.launch { feedScroll.animateScrollTo(0) }
    }

    fun openSettings() {
        cancelDrag()
        dismissOverlays()
        aliasEditor = null
        widgetPickerAt = null
        if (searchOpen || searchActive || searchDragging || searchProgress.value > 0f) closeSearch(animated = false)
        if (!settingsOpen || settingsClosing) {
            settingsClosingCheck = { false }
            settingsSessionId++
            settingsOpen = true
        }
    }

    // --- launching ---

    fun launch(content: Content, bounds: Rect?) {
        when (content) {
            is AppContent -> searchable.apps["a/${content.app}"]?.let { actions.launchApp(it, bounds) }
            is ShortcutContent -> graph.apps.userOf(content.user)?.let { actions.launchShortcut(content.pkg, content.shortcutId, it, bounds) }
            is FolderContent -> Unit
            is WidgetContent -> Unit
        }
    }

    /** Finds the visible home icon, folder or widget to animate a closing app back into. */
    fun resolveGestureReturn(component: android.content.ComponentName, user: UserHandle): GestureReturnTarget? {
        val root = rootCoords?.takeIf { it.isAttached } ?: return null
        val screen = androidx.compose.ui.geometry.Rect(0f, 0f, root.size.width.toFloat(), root.size.height.toFloat())
        val feedTop = viewportCoords?.takeIf { it.isAttached }?.boundsInRoot()?.top?.coerceAtLeast(0f) ?: 0f
        val dockTop = dockSurfaceCoords?.takeIf { it.isAttached && searchProgress.value <= 0.001f }
            ?.boundsInRoot()?.top
            ?: (dockRowBottomPx - dockContentPx).takeIf { it > 0f }
            ?: screen.bottom
        val bounds = ReturnBounds(
            appIcons = appIconBounds,
            shortcutIcons = shortcutIconBounds,
            folderSurfaces = folderSurfaceBounds,
            memberIcons = memberBounds,
            widgets = widgetBounds,
            feedViewportTop = feedTop,
            feedViewportBottom = dockTop.coerceAtMost(screen.bottom),
            screenRect = screen,
        )
        return resolveGestureReturnTarget(
            pkg = component.packageName,
            cls = component.className,
            userSerial = graph.apps.serialOf(user),
            layout = layout,
            bounds = bounds,
            lastLaunched = lastLaunchedTarget,
            widgetUserSerial = { id ->
                graph.widgetManager.getAppWidgetInfo(id)?.profile?.let(graph.apps::serialOf)
            },
            iconForApp = { key -> searchable.apps["a/$key"]?.icon },
        )
    }

    fun appFor(content: Content): AppInfo? {
        val key = when (content) {
            is AppContent -> content.app
            is ShortcutContent -> return searchable.apps.values.firstOrNull { it.key.pkg == content.pkg && it.key.user == content.user }
            is FolderContent -> return null
            is WidgetContent -> return null
        }
        return searchable.apps["a/$key"]
    }

    fun shortcutFor(content: ShortcutContent): ShortcutEntry? =
        searchable.shortcuts["s/${content.user}/${content.pkg}/${content.shortcutId}"]

    // --- menus ---

    fun showItemMenu(item: HomeItem, anchor: androidx.compose.ui.geometry.Rect) {
        menuOwner = item.id
        val app = appFor(item.content)
        val actionsList = buildList {
            if (item.content is FolderContent && (!item.content.large || item.content.entries.size >= 2)) {
                val folder = item.content
                add(MenuAction(if (folder.large) R.string.folder_shrink else R.string.folder_enlarge, MenuIcons.Edit) {
                    openFolder = null
                    graph.layout.editChange { current ->
                        val live = current.items.find { it.id == item.id }?.content as? FolderContent
                        if (live == null || live.large && live.entries.size < 2) LayoutChange(current) else {
                            val result = Edits.planFolderChange(current, item.id, live.copy(large = !live.large))
                            if (result == null) folderFeedback = if (live.apps.size > 9) R.string.folder_capacity else R.string.folder_collision
                            result ?: LayoutChange(current)
                        }
                    }
                })
            }
            // Same order as Pixel Launcher: app info, remove, uninstall; for widgets remove, settings.
            if (app != null && item.content is AppContent) {
                add(infoAction(app))
                add(aliasAction(app))
            }
            add(MenuAction(R.string.action_remove, MenuIcons.Close) { graph.removeItem(item) })
            if (item.content is WidgetContent) {
                val info = graph.widgetManager.getAppWidgetInfo(item.content.widgetId)
                if (info != null && info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0) {
                    add(MenuAction(R.string.action_settings, MenuIcons.Settings) { actions.reconfigureWidget(item.content.widgetId) })
                }
            }
            if (app != null && item.content is AppContent) uninstallAction(app)?.let(::add)
        }
        val shortcuts = if (app != null && item.content is AppContent) graph.apps.shortcutsOf(app) else emptyList()
        menu = itemMenuSpec(item.content, anchor, folderSurfaceBounds[item.id], shortcuts, actionsList)
    }

    fun showMemberMenu(folderId: Long, entry: app.foyer.data.FolderEntry, anchor: androidx.compose.ui.geometry.Rect) {
        menuOwner = folderId
        val app = appFor(AppContent(entry.app))
        menu = MenuSpec(anchor, shortcuts = app?.let(graph.apps::shortcutsOf).orEmpty(), actions = buildList {
            if (app != null) {
                add(infoAction(app))
                add(aliasAction(app))
            }
            add(MenuAction(R.string.action_remove, MenuIcons.Close) {
                graph.layout.editChange { current ->
                    val folder = current.items.find { it.id == folderId }?.content as? FolderContent
                    if (folder == null) LayoutChange(current) else Edits.folderChange(current, folderId, folder.withoutEntry(entry.id))
                }
            })
            if (app != null) uninstallAction(app)?.let(::add)
            val folder = layout.items.find { it.id == folderId }?.content as? FolderContent
            if (folder?.large == true) {
                add(MenuAction(R.string.folder_move, MenuIcons.OpenWith) {
                    dismissOverlays()
                    selectedFolder = folderId
                })
            }
            if (folder?.large == true && folder.entries.size >= 2) {
                add(MenuAction(R.string.folder_shrink, MenuIcons.Edit) {
                    graph.layout.editChange { current ->
                        val folder = current.items.find { it.id == folderId }?.content as? FolderContent
                        if (folder == null || folder.entries.size < 2) LayoutChange(current) else Edits.folderChange(current, folderId, folder.copy(large = false))
                    }
                })
            }
        }, onIcon = true)
    }

    fun showSearchMenu(content: Content, anchor: androidx.compose.ui.geometry.Rect) {
        menuOwner = null
        val app = appFor(content)
        val actionsList = buildList {
            if (app != null && content is AppContent) {
                add(infoAction(app))
                add(aliasAction(app))
            }
            add(MenuAction(R.string.action_add_to_home, MenuIcons.Add) { addToFeed(content) })
            if (content is AppContent) {
                val freeSlot = (0 until layout.dockSlots).firstOrNull { layout.dockSlotFree(it) }
                if (freeSlot != null) add(MenuAction(R.string.action_add_to_dock, MenuIcons.Dock) { graph.layout.edit { Edits.add(it, content, freeSlot, 0, dock = true) } })
                if (app != null) uninstallAction(app)?.let(::add)
            }
        }
        val shortcuts = if (app != null && content is AppContent) graph.apps.shortcutsOf(app) else emptyList()
        menu = MenuSpec(anchor, shortcuts, actionsList)
    }

    private fun infoAction(app: AppInfo) = MenuAction(R.string.action_app_info, MenuIcons.Info) { actions.appDetails(app) }

    private fun aliasAction(app: AppInfo) = MenuAction(R.string.action_aliases, MenuIcons.Edit) { aliasEditor = app }

    fun aliasesOf(app: AppInfo): List<String> = layout.aliases[app.key.toString()].orEmpty()

    /** [text] is comma-separated; blanks and repeats are dropped, and an empty list forgets the app. */
    fun saveAliases(app: AppInfo, text: String) {
        val list = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        graph.layout.edit { Edits.setAliases(it, app.key, list) }
    }

    private fun uninstallAction(app: AppInfo) =
        if (app.isSystem) null else MenuAction(R.string.action_uninstall, MenuIcons.Delete) { actions.uninstall(app) }

    fun showHomeMenu(cellX: Int, cellY: Int, anchor: androidx.compose.ui.geometry.Rect) {
        menuOwner = null
        menu = MenuSpec(
            anchor,
            actions = listOf(
                MenuAction(R.string.action_widgets, MenuIcons.Widgets) { widgetPickerAt = cellX to cellY },
                MenuAction(R.string.action_wallpaper_style, MenuIcons.Wallpaper) { actions.wallpaper() },
                MenuAction(R.string.action_settings, MenuIcons.Settings) { openSettings() },
            ),
        )
    }

    fun addToFeed(content: Content) = graph.layout.edit { Edits.addFirstFree(it, content) }

    fun pinShortcut(s: ShortcutEntry) = addToFeed(ShortcutContent(s.pkg, s.id, s.userSerial, s.label))

    // --- drag & drop ---

    private fun stopGestureWork(session: DragSession?) {
        if (drag !== session && folderLanding?.source !== session) return
        validationJob?.cancel()
        session?.displacementJob?.cancel()
        session?.displacementReady = null
        hoverJob?.cancel()
        hoverFolder = null
        resetMerge()
    }

    internal fun dockDropConfig(session: DragSession?): DockDropConfig {
        val canUninstall = session?.let { appFor(it.content)?.isSystem == false } == true
        return dockDropConfig(session?.source, canUninstall)
    }

    internal fun setDockActionBounds(action: DockAction, bounds: androidx.compose.ui.geometry.Rect?) {
        when (action) {
            DockAction.Remove -> removeZoneBounds = bounds
            DockAction.Uninstall -> uninstallZoneBounds = bounds
        }
    }

    private fun scheduleUndo(entry: UndoRemoval) {
        undoJob?.cancel()
        pendingUndo = entry
        undoJob = scope.launch {
            kotlinx.coroutines.delay(UNDO_TIMEOUT_MS)
            commitPendingUndo()
        }
    }

    fun undoRemoval() {
        val entry = pendingUndo ?: return
        undoJob?.cancel()
        undoJob = null
        pendingUndo = null
        when (entry) {
            is UndoRemoval.Placed -> graph.layout.edit { Edits.restoreItem(it, entry.item) }
            is UndoRemoval.FolderMember -> graph.layout.edit { Edits.restoreFolder(it, entry.folder) }
        }
    }

    fun commitPendingUndo() {
        undoJob?.cancel()
        undoJob = null
        val entry = pendingUndo ?: return
        pendingUndo = null
        if (entry is UndoRemoval.Placed && entry.item.content is WidgetContent) {
            graph.widgetHost.deleteAppWidgetId(entry.item.content.widgetId)
        }
    }

    private fun removeDragged(s: DragSession) {
        commitPendingUndo()
        when (val src = s.source) {
            is DragSource.Placed -> {
                val live = layout.items.find { it.id == src.item.id }
                if (live != null) {
                    graph.layout.edit { Edits.remove(it, live.id) }
                    scheduleUndo(UndoRemoval.Placed(live))
                }
            }
            is DragSource.Member -> {
                val live = layout.items.find { it.id == src.folderId }
                val folder = live?.content as? FolderContent
                if (live != null && folder != null && folder.entries.any { it.id == src.entryId }) {
                    graph.layout.editChange { current ->
                        val cur = current.items.find { it.id == src.folderId }?.content as? FolderContent
                        if (cur == null) LayoutChange(current) else Edits.folderChange(current, src.folderId, cur.withoutEntry(src.entryId))
                    }
                    scheduleUndo(UndoRemoval.FolderMember(live))
                }
                openFolder = null
            }
            is DragSource.New -> Unit
        }
        drag = null
        if (!searchOpen) query = ""
    }

    fun startDrag(session: DragSession) {
        commitPendingUndo()
        selectedFolder = null
        if (session.placedId != selectedWidget) selectedWidget = null
        session.mergeBounds = appIconBounds.filter { (id, _) ->
            layout.feed.any { it.id == id && appIconMeasurements[id] == (it to feedScroll.value) }
        }
        session.folderTargets = folderBounds.toMap()
        session.folderSurfaces = folderSurfaceBounds.toMap()
        session.mergeScroll = feedScroll.value
        (session.source as? DragSource.Placed)?.let { folderCollapses.remove(it.item.id) }
        menu = null
        stopGestureWork(drag)
        folderLanding = null
        mergePreviews.forEach { it.job?.cancel() }
        mergePreviews.clear()
        lastFeedScroll = feedScroll.value
        feedAutoScrolling = false
        drag = session
        if (searchOpen) closeSearch()
    }

    fun moveDrag(pointer: Offset) {
        drag?.takeUnless { it.released }?.pointer = pointer
        refreshDragTargets()
    }

    fun refreshDragTargets() {
        val session = drag?.takeUnless { it.released } ?: return
        val scrolling = feedAutoScrolling || feedScroll.value != lastFeedScroll
        lastFeedScroll = feedScroll.value
        val icons = mergeIcons(session)
        val next = mergeIntent.update(session.anchor, icons, scrolling)
        if (next.candidate != mergeIntent.candidate) {
            reverseMergePreviews()
        }
        // Readiness is spatial. Emit its edge before scheduling any visual response.
        updateMergeIntent(next)
        val candidate = next.candidate
        if (candidate != null && mergePreviews.none { it.target.id == candidate && !it.released }) {
            val item = layout.items.find { it.id == candidate } ?: return
            val preview = mergePreviews.firstOrNull { it.target == item } ?: MergePreview(item, icons[candidate] ?: return, session.icon).also { mergePreviews += it }
            preview.job?.cancel()
            preview.phase = MergePhase.Preview
            preview.job = scope.launch {
                preview.progress.animateTo(1f, androidx.compose.animation.core.tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            }
        }
        val target = targetFor(session)?.takeIf { !scrolling && (it is DropTarget.Feed || it is DropTarget.Dock) }
        if (session.displacementTarget != target) {
            session.displacementJob?.cancel()
            session.displacementTarget = target
            session.displacementReady = null
            if (target != null) session.displacementJob = scope.launch {
                kotlinx.coroutines.delay(350)
                if (drag === session && !session.released) session.displacementReady = target
            }
        }
        val id = (targetFor(session) as? DropTarget.Folder)?.id
        if (hoverFolder != id) {
            hoverJob?.cancel()
            hoverFolder = id
            if (id != null && (layout.items.find { it.id == id }?.content as? FolderContent)?.large == false && openFolder != id && session.source !is DragSource.Member) hoverJob = scope.launch {
                kotlinx.coroutines.delay(550)
                if (drag === session && !session.released) openFolder = id
            }
        }
    }

    private fun reverseMergePreviews() {
        mergePreviews.filter { !it.committed }.forEach { preview ->
            if (preview.phase != MergePhase.Reversing) {
                preview.phase = MergePhase.Reversing
                preview.job?.cancel()
                preview.job = scope.launch {
                    preview.progress.animateTo(0f, androidx.compose.animation.core.tween(160, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
                    mergePreviews.remove(preview)
                }
            }
        }
    }

    private fun updateMergeIntent(next: MergeIntent, committed: Boolean = false) {
        if (!committed) mergeReadiness.update(mergeIntent.candidate, next.candidate)
        mergeIntent = next
    }

    private fun resetMerge() {
        updateMergeIntent(MergeIntent())
        reverseMergePreviews()
    }

    private fun mergeIcons(s: DragSession): Map<Long, androidx.compose.ui.geometry.Rect> {
        if (s.content !is AppContent) return emptyMap()
        val root = rootCoords ?: return emptyMap()
        val viewport = androidx.compose.ui.geometry.Rect(0f, 0f, root.size.width.toFloat(), root.size.height.toFloat())
        val dock = dockSurfaceCoords?.takeIf { it.isAttached }?.boundsInRoot()?.let { androidx.compose.ui.geometry.Rect(0f, it.top, viewport.right, viewport.bottom) }
        if (dropLayerAt(s.anchor, viewport, folderPanelBounds.takeIf { openFolder != null }, dock) != DropLayer.Feed) return emptyMap()
        return layout.feed.filter { it.id != s.placedId && it.content is AppContent }.mapNotNull { item ->
            // Merge intent follows the saved cells, not icons moving out of the way.
            val bounds = s.mergeBounds[item.id]?.translate(Offset(0f, (s.mergeScroll - feedScroll.value).toFloat()))
                ?: appIconBounds[item.id]?.takeIf { appIconMeasurements[item.id] == (item to feedScroll.value) }
            bounds?.let { item.id to it }
        }.toMap()
    }

    fun cancelDrag() {
        if (drag == null) folderLanding?.let { finishLanding(it) }
        stopGestureWork(drag)
        val session = drag
        if (session != null && !session.isWidget && session.content is AppContent) {
            val flight = folderLanding ?: FolderLanding(session, -1, (session.content as AppContent).app, session.icon, session.visualAnchor, session.visualScale)
            flight.result = LandingResult.Returning
            session.released = true
            folderLanding = flight
        } else { folderLanding = null; drag = null }
        if (drag == null && !searchOpen) query = ""
    }

    fun endDrag(velocity: Offset = Offset.Zero) {
        val s = drag?.takeUnless { it.released } ?: return
        refreshDragTargets() // Release always uses current geometry and eligibility.
        val target = targetFor(s)
        if (target is DropTarget.Action) {
            resetMerge()
            hoverJob?.cancel()
            hoverFolder = null
            s.displacementJob?.cancel()
            s.displacementReady = null
            s.released = true
            when (target.action) {
                DockAction.Remove -> removeDragged(s)
                DockAction.Uninstall -> {
                    val app = appFor(s.content)
                    if (s.source is DragSource.Member) openFolder = null
                    drag = null
                    if (!searchOpen) query = ""
                    app?.let(actions::uninstall)
                }
            }
            return
        }
        val preview = mergePreviews.lastOrNull { it.target.id == (target as? DropTarget.Merge)?.target?.id && !it.released }
        if (preview == null) resetMerge() else preview.phase = MergePhase.Released
        hoverJob?.cancel()
        hoverFolder = null
        s.pendingFolderDrop = folderDropPreview(s)
        s.released = true
        val key = (s.content as? AppContent)?.app
        val folderId = (target as? DropTarget.Folder)?.id ?: (target as? DropTarget.Merge)?.target?.id ?: -1
        val destinationSnapshot = layout.items.find { it.id == folderId }
        val flight = key?.takeIf { folderId >= 0 }?.let { FolderLanding(s, folderId, it, s.icon, s.visualAnchor, s.visualScale, velocity).also {
            folderLanding = it
        } }
        validationJob?.cancel()
        validationJob = scope.launch {
            val keys = listOfNotNull(key, ((target as? DropTarget.Merge)?.target?.content as? AppContent)?.app)
            val missing = try {
                validateWithinDeadline(keys)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (drag !== s || !s.released) return@launch
            var applied: TransferResult? = null
            graph.layout.editChange { current ->
                val available = missing != null && keys.all { it !in missing && (it.pkg to it.user) !in graph.apps.removedPackages }
                val destinationUnchanged = target !is DropTarget.Folder || current.items.find { it.id == folderId } == destinationSnapshot
                val result = if (available && destinationUnchanged && target != null) plan(s, target, current) else null
                applied = result
                result?.change ?: LayoutChange(current)
            }
            // Visual side effects run once, after the layout change has committed.
            if (drag !== s) return@launch
            if (applied != null && folderId >= 0 && flight != null) {
                flight.result = LandingResult.Committed(s.incomingId)
                preview?.phase = MergePhase.Committed
                if (s.source is DragSource.Member && folderId != s.source.folderId) openFolder = null
                drag = null
            } else if (applied != null) {
                if (s.source is DragSource.Member) openFolder = null
                dropOrigins[applied!!.landedId] = s.visualAnchor
                folderLanding = null
                drag = null
            } else {
                resetMerge()
                if (flight != null) { flight.result = LandingResult.Returning }
                else if (key != null) cancelDrag()
                else { s.placedId?.let { dropOrigins[it] = s.visualAnchor }; drag = null }
            }
            updateMergeIntent(MergeIntent(), committed = applied != null)
            if (drag == null && !searchOpen) query = ""
        }
    }

    internal fun finishLanding(flight: FolderLanding) {
        if (folderLanding !== flight) return
        folderLanding = null
        if (drag === flight.source) drag = null
        mergePreviews.filter { it.target.id == flight.folderId && it.committed }.toList().forEach { mergePreviews.remove(it) }
        if (!searchOpen) query = ""
    }

    /** Remove UI ownership as soon as authoritative edits remove the folder. */
    fun reconcileFolderUi(current: HomeLayout) {
        val ids = current.items.filter { it.content is FolderContent }.map { it.id }.toSet()
        if (requestedFolder != null && requestedFolder !in ids) {
            requestedFolder = null
            focusManager?.clearFocus()
            keyboard?.hide()
        }
        folderPanel?.takeIf { it.id !in ids }?.let(::clearPanel)
        if (hoverFolder != null && hoverFolder !in ids) { hoverJob?.cancel(); hoverFolder = null }
        mergePreviews.filter { it.committed && it.target.id !in ids }.toList().forEach { mergePreviews.remove(it) }
        folderBounds.keys.retainAll(ids)
        folderSurfaceBounds.keys.retainAll(ids)
        memberBounds.keys.removeAll { it.first !in ids }
        panelMemberBounds.keys.removeAll { it.first !in ids }
        folderMemberFrames.keys.removeAll { it.first !in ids }
        if (selectedWidget != null && current.feed.none { it.id == selectedWidget }) selectedWidget = null
        if (selectedFolder != null && current.feed.none { it.id == selectedFolder && it.content is FolderContent && it.content.large }) selectedFolder = null
        if (menuOwner != null && current.items.none { it.id == menuOwner }) { menu = null; menuOwner = null }
    }

    fun folderOwnsDrag(s: DragSession): Boolean = openFolder != null &&
        folderPanelBounds?.contains(s.anchor) == true

    fun targetFor(s: DragSession): DropTarget? {
        val root = rootCoords ?: return null
        val p = s.anchor
        val viewport = androidx.compose.ui.geometry.Rect(0f, 0f, root.size.width.toFloat(), root.size.height.toFloat())
        // The dock background extends to the screen bottom while search/IME translates its row.
        val dock = dockSurfaceCoords?.takeIf { it.isAttached }?.boundsInRoot()?.let {
            androidx.compose.ui.geometry.Rect(viewport.left, it.top, viewport.right, viewport.bottom)
        }
        val panel = folderPanelBounds.takeIf { openFolder != null }
        val inPanel = panel?.contains(p) == true || panel?.contains(s.pointer) == true
        if (!inPanel) {
            dockActionAt(s.pointer, dockDropConfig(s), dock, removeZoneBounds, uninstallZoneBounds)?.let {
                return DropTarget.Action(it)
            }
        }
        when (dropLayerAt(p, viewport, panel, dock)) {
            DropLayer.Panel -> {
                if (s.content !is AppContent) return null
                val id = openFolder ?: return null
                val folder = layout.items.find { it.id == id }?.content as? FolderContent ?: return null
                val index = folderHitGridBounds?.let { folderInsertionIndex(p, it, folderRowHeight, folder.apps.size, folderGridScroll, folder.large) } ?: folder.apps.size
                val source = (s.source as? DragSource.Member)?.takeIf { it.folderId == id }
                return DropTarget.Folder(id, folderInsertionForMember(index, folder.entries.indexOfFirst { it.id == source?.entryId }))
            }
            DropLayer.Dock -> {
                if (s.isWidget || s.content is FolderContent) return null
                val dc = dockCoords?.takeIf { it.isAttached } ?: return null
                val local = dc.localPositionOf(root, p)
                val slot = floor(local.x / (dc.size.width / layout.dockSlots.toFloat())).toInt()
                return DropTarget.Dock(slot.coerceIn(0, layout.dockSlots - 1))
            }
            null -> return null
            DropLayer.Feed -> Unit
        }
        if (s.content is AppContent) {
            mergeIntent.candidate?.let { id ->
                return layout.items.find { it.id == id }?.let { DropTarget.Merge(it) }
            }
            val scrollOffset = Offset(0f, if (s.folderSurfaces == null) 0f else (s.mergeScroll - feedScroll.value).toFloat())
            (s.folderSurfaces ?: folderSurfaceBounds).mapValues { (_, bounds) -> bounds.translate(scrollOffset) }.entries.firstOrNull { (id, bounds) ->
                (layout.items.find { it.id == id }?.content as? FolderContent)?.large == true && bounds.contains(p)
            }?.let { (id, bounds) ->
                // The outer gutter is a default add target; the inner grid addresses exact slots.
                return if (bounds.deflate(folderInsetPx).contains(p))
                    DropTarget.Folder(id, largeFolderSlot(p, bounds, folderInsetPx)) else DropTarget.Folder(id)
            }
            (s.folderTargets ?: folderBounds).mapValues { (_, bounds) -> bounds.translate(scrollOffset) }.entries.firstOrNull { (id, bounds) -> id != s.placedId && bounds.contains(p) }?.let {
                return DropTarget.Folder(it.key)
            }
        }
        val grid = gridCoords?.takeIf { it.isAttached } ?: return null
        val local = grid.localPositionOf(root, p)
        val x: Int
        val y: Int
        if (s.isWidget) {
            x = (local.x / cellW).roundToInt().coerceIn(0, layout.columns - s.w)
            y = (local.y / cellH).roundToInt()
        } else {
            x = floor(local.x / cellW - (s.w - 1) / 2f).toInt().coerceIn(0, layout.columns - s.w)
            y = floor(local.y / cellH - (s.h - 1) / 2f).toInt()
        }
        if (y < 0) return null
        return DropTarget.Feed(x, y)
    }

    /** Resolve feedback from the same transfer result used by release, by occurrence identity. */
    internal fun folderDropPreview(s: DragSession, includeReleased: Boolean = false): FolderDropPreview? {
        if (s.released) return s.pendingFolderDrop.takeIf { includeReleased && folderLanding?.returning != true }
        val target = targetFor(s) as? DropTarget.Folder ?: return null
        val cacheKey = layout to target
        s.previewCache?.takeIf { it.first == cacheKey }?.let { return it.second }
        val result = plan(s, target)
        val preview = result?.let {
            val before = layout.items.find { it.id == target.id }?.content as? FolderContent ?: return@let null
            val destination = it.layout.items.find { item -> item.id == target.id } ?: return@let null
            val incoming = it.incomingId ?: return@let null
            if (destination.content is AppContent) FolderDropPreview(target.id, before, incoming, 0, standalone = destination)
            else (destination.content as? FolderContent)?.let { folder -> folderDropPreview(target.id, folder, incoming) }
        }
        s.previewCache = cacheKey to preview
        return preview
    }

    /** Presentation only: changing targets or cancelling never writes the proposed positions. */
    fun displacementPreview(): Map<Long, HomeItem> {
        val session = drag ?: return emptyMap()
        if (folderLanding?.returning == true) return emptyMap()
        val target = targetFor(session)
        if (target != session.displacementReady || target == null) return emptyMap()
        val proposed = plan(session, target)?.layout ?: return emptyMap()
        return proposed.items.filter { item -> item.id != session.placedId &&
            layout.items.any { it.id == item.id && it != item } }.associateBy { it.id }
    }

    /** The layout after dropping, plus the id of the item that landed; null if it cannot go there. */
    fun plan(s: DragSession, t: DropTarget, l: HomeLayout = layout): TransferResult? {
        val placed = (s.source as? DragSource.Placed)?.item?.let { p -> l.items.firstOrNull { it.id == p.id } }
        if (s.source is DragSource.Placed && placed != s.source.item) return null
        val member = s.source as? DragSource.Member
        val key = (s.content as? AppContent)?.app
        if (t is DropTarget.Merge) {
            if (key == null) return null
            val result = Edits.mergeChange(l, t.target, key, placed, member?.folderId, member?.entryId, incomingId = s.incomingId)
            return result?.let { TransferResult(it.layout, t.target.id, s.incomingId, t.target.id, it.replacements) }
        }
        if (t is DropTarget.Folder || member != null) {
            if (key == null) return null
            return Edits.planTransferApp(l, key, placed?.id, member?.folderId,
                (t as? DropTarget.Folder)?.id, (t as? DropTarget.Folder)?.index ?: Int.MAX_VALUE,
                (t as? DropTarget.Feed)?.x ?: (t as? DropTarget.Dock)?.slot ?: 0,
                (t as? DropTarget.Feed)?.y ?: 0, t is DropTarget.Dock, sourceEntry = member?.entryId, incomingId = s.incomingId)
        }
        val x = (t as? DropTarget.Feed)?.x ?: (t as? DropTarget.Dock)?.slot ?: return null
        val y = (t as? DropTarget.Feed)?.y ?: 0
        val incoming = placed?.copy(x = x, y = y, dock = t is DropTarget.Dock)
            ?: HomeItem(l.nextId, s.content, x, y, s.w, s.h, t is DropTarget.Dock)
        return Edits.displace(l, incoming)?.let { TransferResult(it, incoming.id) }
    }

    fun accessibleTransfer(key: app.foyer.data.AppKey, sourceItem: Long? = null, sourceFolder: Long? = null,
                           targetFolder: Long? = null, index: Int = Int.MAX_VALUE, toDock: Boolean = false, sourceEntry: String? = null) {
        val incomingId = java.util.UUID.randomUUID().toString()
        scope.launch {
            val missing = graph.apps.missingFolderApps(listOf(key))
            graph.layout.editChange { current ->
                val (x, y) = if (toDock) ((0 until current.dockSlots).firstOrNull { current.dockSlotFree(it) } ?: -1) to 0
                    else current.firstFree(1, 1)
                val result = Edits.planTransferApp(current, key, sourceItem, sourceFolder, targetFolder, index, x, y, toDock,
                    key !in missing && (key.pkg to key.user) !in graph.apps.removedPackages, sourceEntry, incomingId)
                if (result == null) folderFeedback = R.string.folder_drop_failed
                result?.change ?: LayoutChange(current)
            }
        }
    }

    fun accessibleMerge(target: HomeItem, key: app.foyer.data.AppKey, sourceItem: Long?, sourceFolder: Long?, sourceEntry: String?) {
        val source = sourceItem?.let { id -> layout.items.find { it.id == id } } ?: if (sourceItem != null) return else null
        val incomingId = sourceEntry ?: java.util.UUID.randomUUID().toString()
        scope.launch {
            val keys = listOf(key, (target.content as AppContent).app)
            val missing = graph.apps.missingFolderApps(keys)
            graph.layout.editChange { current ->
                val result = Edits.mergeChange(current, target, key, source, sourceFolder, sourceEntry,
                    keys.all { it !in missing && (it.pkg to it.user) !in graph.apps.removedPackages }, incomingId)
                if (result == null) folderFeedback = R.string.folder_drop_failed
                result ?: LayoutChange(current)
            }
        }
    }

    fun renameFolder(id: Long, name: String) = graph.layout.editChange { current ->
        val folder = current.items.find { it.id == id }?.content as? FolderContent
        if (folder == null || folder.large) LayoutChange(current) else Edits.folderChange(current, id, folder.copy(name = name))
    }

    // --- widgets ---

    fun resizeWidget(item: HomeItem, x: Int, y: Int, w: Int, h: Int): Boolean {
        val l = layout
        if (!l.isFree(x, y, w, h, ignore = item.id)) return false
        graph.layout.edit { Edits.resize(it, item.id, x, y, w, h) }
        return true
    }
}

private const val FLICK = 400f
private const val KEYBOARD_AT = 0.3f
private const val UNDO_TIMEOUT_MS = 5000L
