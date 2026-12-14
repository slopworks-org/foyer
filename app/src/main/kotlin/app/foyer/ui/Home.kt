package app.foyer.ui

import android.os.Bundle
import android.util.SizeF
import android.view.RoundedCorner
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.res.stringResource
import app.foyer.R
import app.foyer.data.FolderContent
import app.foyer.data.AppContent
import app.foyer.data.Content
import app.foyer.data.HomeItem
import app.foyer.data.HomeLayout
import app.foyer.data.ShortcutContent
import app.foyer.data.WidgetContent
import app.foyer.system.FoyerWidgetHostView
import app.foyer.system.WIDGET_INSET_DP
import app.foyer.system.widgetSpan
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.exp
import kotlin.math.roundToInt

// Grid proportions measured off Pixel Launcher: side margin ≈ 2.8% of the width, icon ≈ 62% of a
// cell's width (capped at 60dp in 4-column mode so wider displays keep Pixel's breathing room), and
// row height ≈ 1.43 cells (5 columns) or 1.11 cells (4 columns) so 6 rows fit above the dock.
// Widgets inset by 8dp.
private const val SIDE_MARGIN = 0.028f
private const val ICON_OF_CELL = 0.62f
private val MAX_ICON_SIZE_4 = 60.dp
private const val ROW_OF_CELL_5 = 1.43f
private const val ROW_OF_CELL_4 = 1.11f
private val WIDGET_INSET = WIDGET_INSET_DP.dp

internal data class GridMetrics(val hPad: Dp, val cellW: Dp, val cellH: Dp, val iconSize: Dp)

internal fun gridLabelSize(columns: Int): TextUnit = if (columns == 4) 14.sp else 12.sp

internal fun gridLabelLineHeight(columns: Int): TextUnit = if (columns == 4) 17.sp else 16.sp

internal fun gridLabelTopPadding(columns: Int): Dp = if (columns == 4) 9.dp else 4.dp

internal fun homeGridMetrics(width: Dp, columns: Int): GridMetrics {
    val hPad = width * SIDE_MARGIN
    val cellW = (width - hPad * 2) / columns
    val four = columns == 4
    val iconSize = if (four) minOf(cellW * ICON_OF_CELL, MAX_ICON_SIZE_4) else cellW * ICON_OF_CELL
    val rowOfCell = if (four) ROW_OF_CELL_4 else ROW_OF_CELL_5
    val minLabelRow = iconSize + gridLabelTopPadding(columns) + (gridLabelLineHeight(columns).value * 2).dp
    return GridMetrics(hPad, cellW, maxOf(cellW * rowOfCell, minLabelRow), iconSize)
}

/** Room around a selected widget's frame so 48dp handle touch targets stay centered on the border. */
private val FRAME_MARGIN = 24.dp

/** The selection frame hugs the widget: this far inside its cells, just outside the widget. */
private val FRAME_INSET = WIDGET_INSET - 4.dp

/** Root position of what a drop springs from: the icon centre, or a widget's top-left. */
private fun anchorOf(coords: LayoutCoordinates, item: HomeItem, iconCoords: LayoutCoordinates?): Offset {
    val p = coords.positionInRoot()
    if (item.content is WidgetContent) return p
    if (iconCoords?.isAttached == true) return p + coords.localPositionOf(iconCoords,
        Offset(iconCoords.size.width / 2f, iconCoords.size.height / 2f))
    return Offset(p.x + coords.size.width / 2f, p.y + coords.size.height / 2f)
}

private fun widgetTopLeft(state: LauncherState, item: HomeItem): Offset {
    val g = state.gridCoords?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero
    return Offset(g.x + item.x * state.cellW, g.y + item.y * state.cellH)
}

private fun widgetGridBounds(state: LauncherState, item: HomeItem): Rect {
    val tl = widgetTopLeft(state, item)
    return Rect(tl.x, tl.y, tl.x + item.w * state.cellW, tl.y + item.h * state.cellH)
}
/** Dock card: a grab handle on top, then the icon row. */
private val DOCK_HANDLE = 16.dp
private val DOCK_ICON_PAD = 12.dp
internal val DOCK_CORNER = 32.dp

internal fun dockHeight(iconSize: Dp): Dp = DOCK_HANDLE + iconSize + DOCK_ICON_PAD * 2 + SEARCH_BAR_HEIGHT + SEARCH_BAR_BOTTOM

@Composable
fun Home(state: LauncherState, layout: HomeLayout, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val hapticView = androidx.compose.ui.platform.LocalView.current
    val threshold = with(density) { 48.dp.toPx() }
    val tolerance = androidx.compose.ui.platform.LocalViewConfiguration.current.touchSlop / threshold
    val gesture = remember(hapticView, threshold, tolerance) {
        FeedPullGesture(threshold, tolerance) { hapticView.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM) }
    }
    val pullVisual = remember { Animatable(0f) }
    val dockLiftPx: () -> Float = {
        val p = pullVisual.value
        if (p < 0f) threshold * 0.25f * (1f - exp(p / threshold)) * (1f - state.searchProgress.value) else 0f
    }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // Catch outside touches before a widget host or the dock can act on them.
    val selectionDismiss = Modifier.pointerInput(state) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            val selected = state.selectedFolder ?: return@awaitEachGesture
            val cell = state.folderBounds[selected]
            val dock = state.dockSurfaceCoords?.takeIf { it.isAttached }?.boundsInRoot()
            if (cell?.contains(down.position) != true || dock?.contains(down.position) == true) {
                down.consume()
                state.dismissOverlays()
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxSize().then(selectionDismiss)) {
        val (hPad, cellW, cellH, iconSize) = homeGridMetrics(maxWidth, layout.columns)
        with(density) {
            state.cellW = cellW.toPx()
            state.cellH = cellH.toPx()
            state.graph.cellSizePx = state.cellW to state.cellH
        }
        state.iconSize = iconSize
        val dockHeight = dockHeight(iconSize)
        val dockTotal = dockHeight + navBottom
        with(density) {
            state.dockRowBottomPx = (maxHeight - navBottom - SEARCH_BAR_HEIGHT - SEARCH_BAR_BOTTOM).toPx()
            state.dockContentPx = (DOCK_HANDLE + iconSize + DOCK_ICON_PAD * 2).toPx()
        }
        val heightPx = with(density) { maxHeight.toPx() }
        val fadeTop = with(density) { (statusTop * 0.5f).toPx() } / heightPx
        val fadeTopEnd = with(density) { statusTop.toPx() } / heightPx

        Feed(
            state = state,
            gesture = gesture,
            pullVisual = pullVisual,
            layout = layout,
            cellW = cellW,
            cellH = cellH,
            iconSize = iconSize,
            hPad = hPad,
            topPad = statusTop + 4.dp,
            bottomPad = dockTotal + 12.dp,
            viewportHeight = maxHeight,
            modifier = Modifier
                .fillMaxSize()
                // Soft fade under the status bar; the dock is opaque and covers the rest.
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    // Recedes a little while search grows over it.
                    val p = state.searchProgress.value
                    val sc = 1f - 0.06f * p
                    scaleX = sc
                    scaleY = sc
                }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            fadeTop to Color.Transparent,
                            fadeTopEnd to Color.Black,
                            1f to Color.Black,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        )

        FeedPullIndicator(
            gesture.shade,
            PullEdge.Top,
            action = gesture.shadeAction,
            horizontalFraction = gesture.shadeFraction,
        )
        val dockAtRest by remember(state) { derivedStateOf { state.searchProgress.value == 0f } }
        if (dockAtRest) FeedPullIndicator(gesture.search, PullEdge.Bottom, dockTotal, dockLiftPx)
        RemovalUndoBar(
            visible = dockAtRest && state.pendingUndo != null && state.drag == null,
            onUndo = state::undoRemoval,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = dockTotal + 12.dp),
        )

        Dock(
            state = state,
            items = layout.dock,
            slots = layout.dockSlots,
            iconSize = iconSize,
            bottomCorners = displayBottomCorners(),
            // The search bar spans from the first icon's left edge to the last one's right edge.
            searchInset = ((cellW - iconSize) / 2).also { state.searchBarInset = hPad + it },
            // Edge to edge and down under the navigation bar; icons stay on the feed's columns.
            contentPadding = PaddingValues(start = hPad, end = hPad, bottom = navBottom),
            pullLiftPx = dockLiftPx,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(dockTotal),
        )
        val activeDrag = state.drag?.takeUnless { it.released }
        val fullDockDrop = state.dockDropConfig(activeDrag).fullDock
        val fullDockProgress by animateFloatAsState(if (fullDockDrop) 1f else 0f, tween(180), label = "dockFullRemove")
        if (fullDockProgress > 0.01f) {
            DockFullRemoveZone(
                hovered = (activeDrag?.let { state.targetFor(it) } as? DropTarget.Action)?.action == DockAction.Remove,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(dockTotal)
                    .padding(start = state.searchBarInset, end = state.searchBarInset, top = DOCK_HANDLE, bottom = navBottom)
                    .graphicsLayer {
                        alpha = fullDockProgress
                        val sc = 0.95f + 0.05f * fullDockProgress
                        scaleX = sc
                        scaleY = sc
                    },
            )
        }
    }
}

@Composable
private fun Feed(
    state: LauncherState,
    gesture: FeedPullGesture,
    pullVisual: Animatable<Float, *>,
    layout: HomeLayout,
    cellW: Dp,
    cellH: Dp,
    iconSize: Dp,
    hPad: Dp,
    topPad: Dp,
    bottomPad: Dp,
    viewportHeight: Dp,
    modifier: Modifier,
) {
    val density = LocalDensity.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val splitShadeState by rememberUpdatedState(layout.settings.splitShade)
    val swapSplitShadeState by rememberUpdatedState(layout.settings.swapSplitShade)
    val isRtlState by rememberUpdatedState(isRtl)
    val pullScope = rememberCoroutineScope()
    val pull = remember(state, gesture) {
        object : NestedScrollConnection {
            val searchEnabled get() = state.drag == null && state.isHomeIdle
            var release: PullRelease? = null

            fun begin(downConsumed: Boolean, xFraction: Float) {
                release = null
                val split = splitShadeState
                val swap = swapSplitShadeState
                val rtl = isRtlState
                val action = resolveTopPullAction(xFraction, split, swap, rtl)
                val indicatorFraction = topPullIndicatorFraction(split, action, swap, rtl)
                gesture.begin(!downConsumed && searchEnabled, action, indicatorFraction)
            }

            fun end(cancelled: Boolean) {
                // Settle on pointer up even when the scrollable never dispatches a fling.
                release = gesture.end(cancelled)
                if (release != null) pullScope.launch {
                    pullVisual.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium))
                }
            }

            fun consume(delta: Float): Offset {
                if (delta == 0f) return Offset.Zero
                val distance = gesture.distance
                pullScope.launch { pullVisual.snapTo(distance) }
                return Offset(0f, delta)
            }

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                if (source == NestedScrollSource.UserInput) consume(gesture.unwind(available.y)) else Offset.Zero

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (source == NestedScrollSource.UserInput) consume(gesture.overscroll(available.y, searchEnabled)) else Offset.Zero

            override suspend fun onPreFling(available: Velocity): Velocity {
                val result = release ?: return Velocity.Zero
                release = null
                if (result.accepts(available.y)) when (result.edge) {
                    PullEdge.Top -> when (result.topAction) {
                        TopPullAction.Notifications -> state.actions.expandNotifications()
                        TopPullAction.QuickSettings -> state.actions.expandQuickSettings()
                    }
                    PullEdge.Bottom -> if (searchEnabled) state.openSearch()
                }
                return available
            }
        }
    }

    val drag = state.drag
    // Scrolling away dismisses the selection and its menu.
    LaunchedEffect(state.feedScroll.isScrollInProgress) {
        if (state.feedScroll.isScrollInProgress && state.drag == null) {
            state.selectedWidget = null
            state.selectedFolder = null
            state.menu = null
        }
    }
    val rows = layout.rows + if (drag != null) 2 else 0
    // Fill the viewport exactly; rounding up to a whole empty row creates phantom scrolling.
    val minimumGridHeight = with(density) {
        (viewportHeight.roundToPx() - topPad.roundToPx() - bottomPad.roundToPx()).coerceAtLeast(0).toDp()
    }
    val gridHeight = maxOf(cellH * rows, minimumGridHeight)

    // Auto-scroll while dragging near the top or bottom of the feed.
    LaunchedEffect(drag) {
        if (drag == null) return@LaunchedEffect
        val zone = with(density) { 72.dp.toPx() }
        val maxSpeed = with(density) { 14.dp.toPx() }
        try {
            while (true) {
                withFrameNanos { }
                val s = state.drag?.takeUnless { it.released } ?: break
                val vp = state.viewportCoords?.takeIf { it.isAttached }
                val root = state.rootCoords
                val delta = if (state.folderOwnsDrag(s) || state.targetFor(s) is DropTarget.Action || vp == null || root == null) 0f else {
                    val y = vp.localPositionOf(root, s.pointer).y
                    val top = with(density) { topPad.toPx() }
                    val bottom = vp.size.height - with(density) { bottomPad.toPx() } + zone * 0.5f
                    when {
                        y < top + zone -> -maxSpeed * ((top + zone - y) / zone).coerceIn(0f, 1f)
                        y > bottom - zone && y < bottom + zone * 0.5f -> maxSpeed * ((y - (bottom - zone)) / zone).coerceIn(0f, 1f)
                        else -> 0f
                    }
                }
                // Keep eligibility suppressed between frame and pointer refreshes, not just
                // the single refresh which observes a changed scroll offset.
                state.feedAutoScrolling = when {
                    delta < 0f -> state.feedScroll.canScrollBackward
                    delta > 0f -> state.feedScroll.canScrollForward
                    else -> false
                }
                state.refreshDragTargets()
                if (state.feedAutoScrolling) {
                    state.feedScroll.scrollBy(delta)
                    state.refreshDragTargets()
                }
            }
        } finally {
            state.feedAutoScrolling = false
        }
    }

    Column(
        modifier
            .onGloballyPositioned { state.viewportCoords = it }
            .pointerInput(pull) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val xFraction = if (size.width > 0) (down.position.x / size.width).coerceIn(0f, 1f) else 0.5f
                    pull.begin(down.isConsumed, xFraction)
                    try {
                        var event = awaitPointerEvent(PointerEventPass.Initial)
                        while (event.changes.any { it.pressed }) event = awaitPointerEvent(PointerEventPass.Initial)
                        // Compose delivers pointer cancellation as an already-consumed up.
                        pull.end(cancelled = event.changes.any { it.isConsumed })
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        pull.end(cancelled = true)
                        throw cancelled
                    }
                }
            }
            .nestedScroll(pull)
            // While something is dragged, the finger belongs to that.
            .verticalScroll(state.feedScroll, enabled = drag == null)
            .graphicsLayer {
                // Rubber band: follows the finger, ever slower, ~18dp at the threshold.
                val p = pullVisual.value
                translationY = sign(p) * gesture.threshold * 0.6f * (1f - exp(-abs(p) / gesture.threshold))
            },
    ) {
        Spacer(Modifier.height(topPad))
        Box(
            Modifier
                .padding(horizontal = hPad)
                .fillMaxWidth()
                .height(gridHeight)
                .onGloballyPositioned { state.gridCoords = it }
                .emptyAreaGestures(state),
        ) {
            val preview = state.displacementPreview()
            for (item in layout.feed) {
                androidx.compose.runtime.key(item.id) {
                    val immediate = state.drag?.placedId == item.id || state.dropOrigins.containsKey(item.id)
                    val motion = if (immediate) snap<Dp>() else spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                    val destination = preview[item.id] ?: item
                    val x by animateDpAsState(cellW * destination.x, motion, label = "gridX")
                    val y by animateDpAsState(cellH * destination.y, motion, label = "gridY")
                    PlacedItem(
                        state = state,
                        item = item,
                        iconSize = iconSize,
                        showAppLabels = layout.settings.showAppLabels,
                        columns = layout.columns,
                        displaced = item.id in preview,
                        modifier = Modifier
                            .offset { IntOffset(x.roundToPx(), y.roundToPx()) }
                            .size(cellW * item.w, cellH * item.h),
                    )
                }
            }
            DropIndicator(state, cellW, cellH, iconSize)
            val selected = state.selectedWidget?.let { id -> layout.feed.firstOrNull { it.id == id } }
            // Keep WidgetFrame composed while dragging the selected widget so its pointer session survives.
            if (selected != null) WidgetFrame(state, selected, cellW, cellH, hidden = drag != null)
        }
        Spacer(Modifier.height(bottomPad))
    }
}

/** Long-press on an empty cell opens the home menu; a tap anywhere empty dismisses item selection. */
private fun Modifier.emptyAreaGestures(state: LauncherState): Modifier {
    var coords: LayoutCoordinates? = null
    return this
        .onGloballyPositioned { coords = it }
        .pointerInput(Unit) {
            detectTapGestures(
                onTap = { state.dismissOverlays() },
                onLongPress = { pos ->
                    val lc = coords ?: return@detectTapGestures
                    val x = (pos.x / state.cellW).toInt().coerceIn(0, state.layout.columns - 1)
                    val y = (pos.y / state.cellH).toInt()
                    // Items run their own long-press; the background only owns free cells.
                    if (state.graph.layout.layout.value.feed.any { it.covers(x, y) }) return@detectTapGestures
                    val root = lc.positionInRoot() + pos
                    state.showHomeMenu(x, y, Rect(root.x - 1, root.y - 1, root.x + 1, root.y + 1))
                },
            )
        }
}

@Composable
private fun DropIndicator(state: LauncherState, cellW: Dp, cellH: Dp, iconSize: Dp) {
    val s = state.drag ?: return
    val t = state.targetFor(s) as? DropTarget.Feed ?: return
    if (state.plan(s, t) == null) return
    Box(
        Modifier
            .offset(cellW * t.x, cellH * t.y)
            .size(cellW * s.w, cellH * s.h)
            .landingFrame(if (s.isWidget) 24.dp else iconSize / 2, capRadius = false),
    )
}

/** An item in the feed or dock: handles gestures, hiding while dragged, and the spring after a drop. */
@Composable
fun PlacedItem(
    state: LauncherState,
    item: HomeItem,
    iconSize: Dp,
    modifier: Modifier,
    showAppLabels: Boolean = false,
    columns: Int = 5,
    displaced: Boolean = false,
) {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var iconCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val springBack = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val animScope = rememberCoroutineScope()
    val origin = state.dropOrigins[item.id]
    LaunchedEffect(origin, item.x, item.y, item.dock) {
        if (origin == null) return@LaunchedEffect
        withFrameNanos { } // let the new position be laid out first
        val now = coords?.takeIf { it.isAttached }?.let { anchorOf(it, item, iconCoords) }
        if (now != null) {
            // Own scope: consuming the origin below restarts this effect, which must not cut the spring short.
            animScope.launch {
                springBack.snapTo(origin - now)
                springBack.animateTo(Offset.Zero, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow))
            }
        }
        state.dropOrigins.remove(item.id)
    }
    val drag = state.drag
    val dragged = drag != null && drag.placedId == item.id

    val content = item.content
    val wobble = if (displaced && content !is WidgetContent) {
        rememberInfiniteTransition(label = "displacementWobble").animateFloat(
            initialValue = -1.4f, targetValue = 1.4f,
            animationSpec = infiniteRepeatable(tween(140), RepeatMode.Reverse), label = "wobbleAngle",
        )
    } else null
    val baseModifier = modifier
        .onGloballyPositioned { coords = it }
        .graphicsLayer {
            rotationZ = wobble?.value ?: 0f
            if (dragged && content is WidgetContent) {
                // Widgets cannot be drawn twice, so they move in place instead of leaving a ghost.
                state.feedScroll.value // re-run on scroll
                val here = coords?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero
                val target = drag.anchor
                val overAction = state.targetFor(drag) is DropTarget.Action
                translationX = target.x - here.x
                translationY = target.y - here.y
                scaleX = if (overAction) 0.88f else 1.03f
                scaleY = scaleX
                alpha = if (overAction) 0.8f else 1f
            } else {
                translationX = springBack.value.x
                translationY = springBack.value.y
                alpha = if (dragged || state.folderCollapses.containsKey(item.id) || state.folderLanding?.let { it.folderId == item.id && it.validated && !it.returning && content is AppContent && content.app == it.key } == true) 0f else 1f
            }
        }

    when (content) {
        is AppContent, is ShortcutContent -> IconTile(state, item, iconSize, baseModifier, showAppLabels, columns) { iconCoords = it }
        is FolderContent -> FolderTile(state, item, content, iconSize, baseModifier, columns = columns)
        is WidgetContent -> WidgetTile(state, item, content, baseModifier)
    }
}

@Composable
private fun IconTile(state: LauncherState, item: HomeItem, iconSize: Dp, modifier: Modifier,
    showAppLabels: Boolean, columns: Int, onIconPositioned: (LayoutCoordinates) -> Unit) {
    val content = item.content
    val app = state.appFor(content)
    val shortcut = (content as? ShortcutContent)?.let { state.shortcutFor(it) }
    var iconCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        if (pressed) 0.9f else 1f,
        spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "press",
    )
    val callbacks = remember(item) {
        ItemGestureCallbacks(
            onTap = { bounds ->
                if (state.hasItemSelection || state.menu != null) state.dismissOverlays()
                else {
                    state.lastLaunchedTarget = GestureTargetId.Item(item.id)
                    state.launch(item.content, bounds)
                }
            },
            onLongPress = { bounds -> state.showItemMenu(item, iconCoords?.takeIf { it.isAttached }?.boundsInRoot() ?: bounds) },
            onDragStart = { pointer, bounds ->
                val center = iconCoords?.takeIf { it.isAttached }?.boundsInRoot()?.center ?: bounds.center
                state.startDrag(DragSession(DragSource.Placed(item), iconOf(state, item.content), center - pointer, pointer))
            },
            onDrag = state::moveDrag,
            onDragEnd = state::endDrag,
            onDragCancel = state::cancelDrag,
        )
    }
    DisposableEffect(item.id) {
        onDispose {
            state.appIconBounds.remove(item.id)
            state.shortcutIconBounds.remove(item.id)
            state.appIconMeasurements.remove(item.id)
        }
    }
    val ready = state.mergeReady == item.id
    val previewing = state.mergePreviews.any { it.target.id == item.id }
    val label = if (content is ShortcutContent) shortcut?.label ?: content.label else app?.label.orEmpty()
    val readiness = if (ready) stringResource(R.string.folder_merge_ready) else ""
    val transfers = (content as? AppContent)?.let { folderTransferActions(state, it.app, sourceItem = item.id) }.orEmpty()
    Box(modifier.itemGestures(callbacks) { pressed = it }.semantics { customActions = transfers; contentDescription = label; stateDescription = readiness }, contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.onGloballyPositioned {
                iconCoords = it
                onIconPositioned(it)
                if (content is AppContent) {
                    state.appIconBounds[item.id] = it.boundsInRoot()
                    state.appIconMeasurements[item.id] = item to state.feedScroll.value
                } else if (content is ShortcutContent) {
                    state.shortcutIconBounds[item.id] = it.boundsInRoot()
                }
            }) {
                if (content is ShortcutContent) Box(Modifier.scale(scale)) { ShortcutIcon(state, shortcut, app, iconSize) }
                else AppIcon(app?.icon, iconSize, Modifier.graphicsLayer {
                    val gestureHidden = state.gestureHiddenTarget == GestureTargetId.Item(item.id)
                    alpha = if (previewing || gestureHidden) 0f else if (app == null) 0.35f else 1f
                    scaleX = scale
                    scaleY = scaleX
                })
            }
            if (showAppLabels && !item.dock) Text(
                label,
                color = LocalOnWallpaper.current.text,
                fontSize = gridLabelSize(columns),
                lineHeight = gridLabelLineHeight(columns),
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.testTag("app-label-${item.id}").fillMaxWidth().padding(start = 2.dp, end = 2.dp, top = gridLabelTopPadding(columns)),
            )
        }
    }
}

fun iconOf(state: LauncherState, content: Content) = when (content) {
    is AppContent -> state.appFor(content)?.icon
    is ShortcutContent -> state.appFor(content)?.icon
    is FolderContent -> null
    is WidgetContent -> null
}

@Composable
fun ShortcutIcon(state: LauncherState, shortcut: app.foyer.data.ShortcutEntry?, app: app.foyer.data.AppInfo?, size: Dp) {
    val icon by produceState<app.foyer.data.Icon?>(null, shortcut?.key) {
        value = shortcut?.let { state.graph.apps.shortcutIcon(it) }
    }
    Box(Modifier.size(size)) {
        AppIcon(icon ?: app?.icon, size, themed = false)
        if (app != null) {
            AppIcon(
                app.icon,
                size * 0.36f,
                Modifier
                    .align(Alignment.BottomEnd)
                    .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
            )
        }
    }
}

internal fun shouldInterceptWidgetTap(
    hasItemSelection: Boolean,
    hasMenu: Boolean,
    selectedWidgetId: Long?,
    itemId: Long,
): Boolean = (hasItemSelection || hasMenu) && selectedWidgetId != itemId

@Composable
internal fun WidgetDismissOverlay(onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    Box(
        modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { currentOnDismiss() })
            },
    )
}

@Composable
private fun WidgetTile(state: LauncherState, item: HomeItem, content: WidgetContent, modifier: Modifier) {
    val graph = state.graph
    val info = remember(content.widgetId) { graph.widgetManager.getAppWidgetInfo(content.widgetId) }
    val dismissOnTap = shouldInterceptWidgetTap(state.hasItemSelection, state.menu != null, state.selectedWidget, item.id)
    DisposableEffect(item.id) { onDispose { state.widgetBounds.remove(item.id) } }
    BoxWithConstraints(
        modifier
            .padding(WIDGET_INSET)
            .onGloballyPositioned {
                state.widgetBounds[item.id] = Rect(it.localToRoot(Offset.Zero), Size(it.size.width.toFloat(), it.size.height.toFloat()))
            }
            .clipToBounds(),
    ) {
        if (info == null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.8f))
                    .itemGestures(
                        ItemGestureCallbacks(
                            onTap = {},
                            onLongPress = { b -> state.showItemMenu(item, b) },
                            onDragStart = { _, _ -> },
                            onDrag = {},
                            onDragEnd = {},
                            onDragCancel = {},
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.widget_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
        } else {
            var view by remember { mutableStateOf<FoyerWidgetHostView?>(null) }
            val w = maxWidth.value
            val h = maxHeight.value
            LaunchedEffect(view, w, h) {
                view?.reportSize(w, h)
            }
            val itemNow = rememberUpdatedItem(item)
            // A scroll that started on the widget is a scroll, never a long press.
            LaunchedEffect(view, state.feedScroll.isScrollInProgress, dismissOnTap) {
                if (state.feedScroll.isScrollInProgress || dismissOnTap) view?.cancelLongPress()
            }
            val hostView = LocalView.current
            fun toRoot(x: Float, y: Float): Offset {
                val loc = IntArray(2).also { hostView.getLocationOnScreen(it) }
                return Offset(x - loc[0], y - loc[1])
            }
            AndroidView(
                factory = { ctx ->
                    (graph.widgetHost.createView(ctx, content.widgetId, info) as FoyerWidgetHostView).also { view = it }
                },
                update = { v ->
                    v.allowLongPress = { state.drag == null && state.draggingWidgetEdge == null && !state.hasItemSelection && state.menu == null }
                    v.onLongPress = {
                        val i = itemNow()
                        state.selectedWidget = i.id
                        state.showItemMenu(i, widgetGridBounds(state, i))
                    }
                    // Keep holding and move: the widget follows the finger, like Pixel Launcher.
                    v.onDragStart = { x, y ->
                        val i = itemNow()
                        val p = toRoot(x, y)
                        state.startDrag(DragSession(DragSource.Placed(i), null, widgetTopLeft(state, i) - p, p))
                    }
                    v.onDragMove = { x, y -> state.moveDrag(toRoot(x, y)) }
                    v.onDragEnd = { completed -> if (completed) state.endDrag() else state.cancelDrag() }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (dismissOnTap) {
            WidgetDismissOverlay(
                onDismiss = state::dismissOverlays,
                modifier = Modifier.testTag("widget-dismiss-${item.id}"),
            )
        }
    }
}

@Composable
private fun rememberUpdatedItem(item: HomeItem): () -> HomeItem {
    val ref = remember { arrayOf(item) }
    ref[0] = item
    return remember { { ref[0] } }
}

/**
 * Frame around a long-pressed widget: long-press the middle to move it, drag a side handle to
 * resize it in whole cells. Live preview while dragging, committed on release if it fits.
 */
@Composable
private fun WidgetFrame(state: LauncherState, item: HomeItem, cellW: Dp, cellH: Dp, hidden: Boolean) {
    val content = item.content as? WidgetContent ?: return
    val info = remember(content.widgetId) { state.graph.widgetManager.getAppWidgetInfo(content.widgetId) }
    val density = LocalDensity.current.density
    val layout by state.graph.layout.layout.collectAsState()
    val span = remember(layout.columns, info, state.cellW, state.cellH, density) { info?.let { widgetSpan(it, state.cellW, state.cellH, density, layout.columns) } }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val activeEdge = state.draggingWidgetEdge
    var delta by remember(item) { mutableStateOf(0f) }
    fun proposal(edge: ResizeEdge) = edge.move(item, delta.roundToInt().coerceIn(edge.offsets(item, span, layout.columns)))
    val preview = activeEdge?.let(::proposal) ?: item

    val fits = layout.isFree(preview.x, preview.y, preview.w, preview.h, ignore = item.id)
    val accent = MaterialTheme.colorScheme.primary
    val frameColor = if (fits) accent else MaterialTheme.colorScheme.error
    val itemNow = rememberUpdatedItem(item)
    val frameCallbacks = remember(state) {
        ItemGestureCallbacks(
            onTap = { state.dismissOverlays() },
            onLongPress = {
                val i = itemNow()
                state.selectedWidget = i.id
                if (!state.isMenuFor(i.id)) state.showItemMenu(i, widgetGridBounds(state, i))
            },
            onDragStart = { pointer, _ ->
                val i = itemNow()
                state.startDrag(DragSession(DragSource.Placed(i), null, widgetTopLeft(state, i) - pointer, pointer))
            },
            onDrag = state::moveDrag,
            onDragEnd = state::endDrag,
            onDragCancel = state::cancelDrag,
        )
    }

    Box(
        Modifier
            .offset(cellW * preview.x - FRAME_MARGIN + FRAME_INSET, cellH * preview.y - FRAME_MARGIN + FRAME_INSET)
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .requiredSize(cellW * preview.w + (FRAME_MARGIN - FRAME_INSET) * 2, cellH * preview.h + (FRAME_MARGIN - FRAME_INSET) * 2)
            .graphicsLayer { alpha = if (hidden) 0f else 1f },
    ) {
        Box(
            Modifier
                .padding(FRAME_MARGIN)
                .fillMaxSize()
                .border(2.dp, frameColor, RoundedCornerShape(26.dp))
                .testTag("widget-frame-${item.id}")
                .itemGestures(frameCallbacks, enabled = { state.drag == null && state.draggingWidgetEdge == null }),
        )
        if (!hidden) {
            for (edge in ResizeEdge.entries) {
                val offsets = edge.offsets(item, span, layout.columns)
                if (offsets.first == offsets.last && edge != activeEdge) continue
                androidx.compose.runtime.key(edge) {
                    val left = (edge == ResizeEdge.Left) != rtl
                    val exclusion = if (edge.side) Modifier.systemGestureExclusion { coords ->
                        val root = coords.findRootCoordinates()
                        val screenX = if (left) 0f else root.size.width.toFloat()
                        resizeExclusion(coords.size, coords.localPositionOf(root, Offset(screenX, 0f)).x, left)
                    } else Modifier
                    Box(
                        Modifier
                            .align(edge.alignment)
                            .size(if (edge.side) 48.dp else 60.dp, if (edge.side) 60.dp else 48.dp)
                            .then(exclusion)
                            .pointerInput(item, span, edge, rtl) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    down.consume()
                                    if (state.draggingWidgetEdge != null) return@awaitEachGesture
                                    state.menu = null
                                    state.draggingWidgetEdge = edge
                                    try {
                                        val released = drag(down.id) { change ->
                                            val movement = change.positionChange()
                                            delta += when {
                                                !edge.side -> movement.y / state.cellH
                                                rtl -> -movement.x / state.cellW
                                                else -> movement.x / state.cellW
                                            }
                                            change.consume()
                                        }
                                        val p = proposal(edge)
                                        if (released && p != item) state.resizeWidget(item, p.x, p.y, p.w, p.h)
                                    } finally {
                                        state.draggingWidgetEdge = null
                                        delta = 0f
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Spacer(Modifier.size(14.dp).background(frameColor, CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun Dock(
    state: LauncherState,
    slots: Int,
    items: List<HomeItem>,
    iconSize: Dp,
    bottomCorners: Pair<Dp, Dp>,
    searchInset: Dp,
    contentPadding: PaddingValues,
    pullLiftPx: () -> Float,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val hapticView = LocalView.current
    val activeDrag = state.drag?.takeUnless { it.released }
    val dockDrop = state.dockDropConfig(activeDrag)
    var shownActions by remember { mutableStateOf<List<DockAction>>(emptyList()) }
    if (dockDrop.active && !dockDrop.fullDock) shownActions = dockDrop.actions
    val hoveredAction = (activeDrag?.let { state.targetFor(it) } as? DropTarget.Action)?.action
    LaunchedEffect(hoveredAction) {
        if (hoveredAction != null) hapticView.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
    }
    val actionProgress by animateFloatAsState(
        if (dockDrop.active && !dockDrop.fullDock) 1f else 0f,
        tween(160),
        label = "dockActionPills",
    )
    val fullDockProgress by animateFloatAsState(
        if (dockDrop.fullDock) 1f else 0f,
        tween(180),
        label = "dockFullRemove",
    )
    val keyboard = keyboardLift()
    val lift: androidx.compose.ui.unit.Density.() -> Float = {
        dockKeyboardLift(keyboard(), state.searchActive, state.searchProgress.value, state.searchProgress.targetValue,
            state.openFolder != null || state.folderTransitionId != null)
    }
    val bottomGestureInsetPx by rememberUpdatedState(
        with(LocalDensity.current) {
            maxOf(
                WindowInsets.systemGestures.getBottom(this),
                WindowInsets.mandatorySystemGestures.getBottom(this),
                WindowInsets.navigationBars.getBottom(this),
            ).toFloat()
        },
    )
    Column(
        modifier
            // The whole dock rides on the line between its icons and search content (see
            // LauncherState.searchEdge): up and off the top as search opens, and resting on
            // the search keyboard while search owns focus or is transitioning. Folder rename
            // leaves the home dock at rest behind the IME.
            .graphicsLayer { translationY = state.searchEdge(state.searchProgress.value, lift()) - state.dockRowBottomPx - pullLiftPx() }
            .onGloballyPositioned { state.dockSurfaceCoords = it }
            .testTag("dock")
            // Its card becomes the background of search, reaching down to the screen bottom.
            .drawBehind {
                val shift = state.dockRowBottomPx - state.searchEdge(state.searchProgress.value, lift()) + pullLiftPx()
                val rt = CornerRadius(DOCK_CORNER.toPx())
                val bl = CornerRadius(bottomCorners.first.toPx())
                val br = CornerRadius(bottomCorners.second.toPx())
                val card = RoundRect(0f, 0f, size.width, size.height + shift, rt, rt, br, bl)
                drawPath(Path().apply { addRoundRect(card) }, colors.surfaceContainer)
            }
            .verticalSwipe(
                enabled = { state.drag == null && state.menu == null && !state.hasItemSelection && !state.searchOpen },
                direction = -1,
                onStart = {
                    state.beginSearchDrag(opening = true)
                    state.dismissOverlays()
                },
                onDelta = { dy -> state.dragSearch(-dy / state.screenHeight) },
                onEnd = { v -> state.releaseSearchDrag(v, opening = true) },
                onCancel = { state.cancelSearchDrag(opening = true) },
                excludeBottomPx = { bottomGestureInsetPx },
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (state.dockSurfaceCoords.inBottomSystemGestureZone(down.position, size.height.toFloat(), bottomGestureInsetPx)) {
                        return@awaitEachGesture
                    }
                    down.consume()
                    val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                    up.consume()
                    if (state.hasItemSelection || state.menu != null) state.dismissOverlays()
                    else state.openSearch()
                }
            }
            .padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .height(DOCK_HANDLE)
                .fillMaxWidth()
                .testTag("dock-handle")
                .dockHomeMenuLongPress(state) { bottomGestureInsetPx },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                Modifier
                    .size(width = 32.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(colors.onSurfaceVariant.copy(alpha = 0.45f)),
            )
        }
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .graphicsLayer { alpha = 1f - fullDockProgress; val sc = 1f - 0.05f * fullDockProgress; scaleX = sc; scaleY = sc }
                .onGloballyPositioned { state.dockCoords = it },
        ) {
            val slotWidth = maxWidth / slots
            val s = state.drag
            val target = s?.let { state.targetFor(it) } as? DropTarget.Dock
            if (target != null && state.plan(s, target) != null) {
                Box(Modifier.offset(slotWidth * target.slot).size(slotWidth, maxHeight), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(iconSize + 8.dp).clip(CircleShape)
                        .background(colors.onSurface.copy(alpha = 0.10f))
                        .border(1.5.dp, colors.onSurface.copy(alpha = 0.35f), CircleShape))
                }
            }
            val preview = state.displacementPreview()
            for (item in items) {
                androidx.compose.runtime.key(item.id) {
                    val immediate = s?.placedId == item.id || state.dropOrigins.containsKey(item.id)
                    val motion = if (immediate) snap<Dp>() else spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                    val x by animateDpAsState(slotWidth * (preview[item.id] ?: item).x, motion, label = "dockX")
                    PlacedItem(state, item, iconSize, modifier = Modifier
                        .offset { IntOffset(x.roundToPx(), 0) }.size(slotWidth, maxHeight), displaced = item.id in preview)
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(start = searchInset, end = searchInset, bottom = SEARCH_BAR_BOTTOM)
                .height(SEARCH_BAR_HEIGHT)
                .graphicsLayer { alpha = 1f - fullDockProgress },
            contentAlignment = Alignment.Center,
        ) {
            DockSearchBar(
                Modifier
                    .testTag("dock-search-bar")
                    .dockHomeMenuLongPress(state) { bottomGestureInsetPx }
                    .graphicsLayer {
                        // The search field takes over in exactly this spot as soon as search shows.
                        alpha = (if (state.searchProgress.value <= 0.001f) 1f else 0f) * (1f - actionProgress)
                        val sc = 1f - 0.05f * actionProgress
                        scaleX = sc
                        scaleY = sc
                    },
            )
            if (actionProgress > 0.01f && shownActions.isNotEmpty()) {
                DockActionPills(
                    actions = shownActions,
                    hovered = hoveredAction,
                    onBounds = state::setDockActionBounds,
                    modifier = Modifier.graphicsLayer {
                        alpha = actionProgress
                        val sc = 0.94f + 0.06f * actionProgress
                        scaleX = sc
                        scaleY = sc
                    },
                )
            }
        }
    }
}

/**
 * Bottom corner radii for the dock: follow the display's own bottom corners (so the dock
 * keeps rounded corners when the system shrinks home into a card), capped at [DOCK_CORNER]
 * so the bottom never rounds more than the top on screenshots of heavily rounded displays.
 */
internal fun dockBottomCorners(displayLeft: Dp, displayRight: Dp): Pair<Dp, Dp> =
    displayLeft.coerceIn(0.dp, DOCK_CORNER) to displayRight.coerceIn(0.dp, DOCK_CORNER)

@Composable
private fun displayBottomCorners(): Pair<Dp, Dp> {
    val insets = LocalView.current.rootWindowInsets ?: return 0.dp to 0.dp
    val density = LocalDensity.current
    fun radius(position: Int) = with(density) { (insets.getRoundedCorner(position)?.radius ?: 0).toDp() }
    return dockBottomCorners(
        radius(RoundedCorner.POSITION_BOTTOM_LEFT),
        radius(RoundedCorner.POSITION_BOTTOM_RIGHT),
    )
}

internal fun canOpenDockHomeMenu(
    hasDrag: Boolean,
    hasMenu: Boolean,
    hasItemSelection: Boolean,
    searchOpen: Boolean,
    searchProgress: Float,
): Boolean = !hasDrag && !hasMenu && !hasItemSelection && !searchOpen && searchProgress <= 0.001f

private fun isDockTouchInBottomSystemGestureZone(
    state: LauncherState,
    childCoords: LayoutCoordinates?,
    localPosition: Offset,
    fallbackHeight: Float,
    bottomGestureInsetPx: Float,
): Boolean {
    val dock = state.dockSurfaceCoords?.takeIf { it.isAttached }
    val child = childCoords?.takeIf { it.isAttached }
    return if (dock != null && child != null) {
        dock.inBottomSystemGestureZone(
            dock.localPositionOf(child, localPosition),
            dock.size.height.toFloat(),
            bottomGestureInsetPx,
        )
    } else {
        child.inBottomSystemGestureZone(localPosition, fallbackHeight, bottomGestureInsetPx)
    }
}

internal fun Modifier.dockHomeMenuLongPress(
    state: LauncherState,
    bottomGestureInsetPx: () -> Float,
): Modifier = composed {
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val haptics = LocalHapticFeedback.current
    val insetPx by rememberUpdatedState(bottomGestureInsetPx)
    fun canOpen() = canOpenDockHomeMenu(
        hasDrag = state.drag != null,
        hasMenu = state.menu != null,
        hasItemSelection = state.hasItemSelection,
        searchOpen = state.searchOpen,
        searchProgress = state.searchProgress.value,
    )
    this
        .onGloballyPositioned { coords = it }
        .pointerInput(state) {
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = true)
                if (isDockTouchInBottomSystemGestureZone(state, coords, down.position, size.height.toFloat(), insetPx())) {
                    return@awaitEachGesture
                }
                if (!canOpen()) return@awaitEachGesture
                // Leave down and pre-timeout moves unconsumed so Dock tap-to-search and verticalSwipe work normally.
                val cancelled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        if (c == null || c.changedToUpIgnoreConsumed() || c.isConsumed) return@withTimeoutOrNull true
                        if ((c.position - down.position).getDistance() > slop) return@withTimeoutOrNull true
                    }
                    @Suppress("UNREACHABLE_CODE")
                    false
                } ?: false
                if (cancelled || !canOpen()) return@awaitEachGesture
                val lc = coords?.takeIf { it.isAttached } ?: return@awaitEachGesture
                val root = lc.localToRoot(down.position)
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                state.showHomeMenu(0, state.layout.rows, Rect(root.x - 1, root.y - 1, root.x + 1, root.y + 1))
                // Consume post-long-press events including release so Dock does not open Search.
                while (true) {
                    val ev = awaitPointerEvent()
                    val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                    c.consume()
                    if (!c.pressed) break
                }
            }
        }
}

/** Looks like a field, but only opens search: the dock's own tap and pull handle it. */
@Composable
private fun DockSearchBar(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .height(SEARCH_BAR_HEIGHT)
            .clip(CircleShape)
            // Quiet like Pixel Launcher's: one tone above the dock, an icon and no placeholder text.
            .background(colors.surfaceContainerHigh)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MenuIcons.Search, null, Modifier.size(24.dp), tint = colors.onSurfaceVariant)
    }
}

internal const val DRAG_ICON_SCALE = 1.12f

/** Icon following the finger while dragging apps and shortcuts. */
@Composable
fun DragGhost(state: LauncherState, iconSize: Dp) {
    val s = state.drag ?: return
    if (s.isWidget || state.folderLanding != null) return
    val lift = remember(s) { Animatable(s.initialScale) }
    val pickup = remember(s) { Animatable(s.pickupOffset, Offset.VectorConverter) }
    LaunchedEffect(s) {
        if (s.pickupOffset != Offset.Zero) {
            pickup.animateTo(Offset.Zero, spring(dampingRatio = 0.88f, stiffness = 800f))
        }
    }
    val preview = state.folderDropPreview(s, includeReleased = true)
    val density = LocalDensity.current
    val overAction = state.targetFor(s) is DropTarget.Action
    val targetScale = if (overAction) 0.84f else preview?.takeIf { it.folder.large && it.standalone == null }?.let { target ->
        state.folderSurfaceBounds[target.folderId]?.let { surface ->
            val cell = largeFolderCell(surface, target.slot, state.folderInsetPx)
            with(density) { largeFolderGhostScale(cell, iconSize.toPx(), 7.5.dp.toPx()) }
        }
    } ?: DRAG_ICON_SCALE
    LaunchedEffect(s, targetScale) {
        // Animatable retains the current value and velocity when the hover target changes.
        lift.animateTo(targetScale, spring(dampingRatio = if (targetScale == DRAG_ICON_SCALE) .5f else 1f,
            stiffness = Spring.StiffnessMedium))
    }
    val folder = s.content as? FolderContent
    if (folder != null) {
        val density = LocalDensity.current
        val width = with(density) { (state.cellW * s.w).toDp() }
        val height = with(density) { (state.cellH * s.h).toDp() }
        FolderTile(state, (s.source as DragSource.Placed).item, folder, iconSize,
            Modifier.offset {
                IntOffset((s.anchor.x - state.cellW * s.w / 2).roundToInt(), (s.anchor.y - state.cellH * s.h / 2).roundToInt())
            }.size(width, height).graphicsLayer {
                scaleX = lift.value
                scaleY = lift.value
            }, interactive = false, columns = state.layout.columns)
        return
    }
    val half = with(LocalDensity.current) { iconSize.toPx() / 2 }
    AppIcon(
        s.icon,
        iconSize,
        Modifier
            .offset {
                val offset = pickup.value
                s.visualOffset = offset
                (s.anchor + offset - Offset(half, half)).let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) }
            }
            .testTag("drag-ghost")
            .graphicsLayer {
                s.visualScale = lift.value
                alpha = 1f
                scaleX = lift.value
                scaleY = lift.value
            },
    )
}

/** Desktop landing treatment drawn without changing folder cell measurement. */
@Composable
internal fun Modifier.landingFrame(
    radius: Dp, fill: Boolean = true, outline: Boolean = true, inset: Dp = 4.dp,
    capRadius: Boolean = true, color: Color = LocalOnWallpaper.current.text,
): Modifier {
    return this.drawBehind {
        val inset = inset.toPx()
        val frameSize = Size((size.width - inset * 2).coerceAtLeast(0f), (size.height - inset * 2).coerceAtLeast(0f))
        // Keep straight edges on compact cells instead of letting round-rect clamping form a capsule.
        val frameRadius = if (capRadius) minOf(radius.toPx(), minOf(frameSize.width, frameSize.height) * .4f) else radius.toPx()
        val corner = CornerRadius(frameRadius)
        if (fill) drawRoundRect(color.copy(alpha = .14f), Offset(inset, inset), frameSize, corner)
        val stroke = 1.5.dp.toPx()
        if (outline) drawRoundRect(color.copy(alpha = .45f), Offset(inset + stroke / 2, inset + stroke / 2),
            Size((frameSize.width - stroke).coerceAtLeast(0f), (frameSize.height - stroke).coerceAtLeast(0f)),
            CornerRadius((frameRadius - stroke / 2).coerceAtLeast(0f)),
            style = Stroke(stroke))
    }
}
