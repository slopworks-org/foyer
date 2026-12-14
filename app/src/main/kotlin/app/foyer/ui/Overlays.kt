package app.foyer.ui

import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import app.foyer.data.ShortcutEntry
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.res.stringResource
import app.foyer.R
import app.foyer.data.Edits
import app.foyer.data.PERMISSION_GET_INSTALLED_APPS
import app.foyer.data.Settings
import app.foyer.data.needsGetInstalledAppsPermission
import app.foyer.system.widgetSpan
import app.foyer.WidgetEntry
import app.foyer.search.ItemKind
import app.foyer.search.SearchIndex
import app.foyer.search.SearchItem
import app.foyer.updates.installedVersion
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

private fun Modifier.onTap(action: () -> Unit) = pointerInput(action) { detectTapGestures { action() } }

internal val MENU_WIDTH = 216.dp
internal val MENU_CARD_CORNER = 28.dp
private val MENU_ROW = 52.dp
private val MENU_CARD_VERTICAL_PAD = 4.dp
private val MENU_CARD_SPACING = 4.dp
internal val TAIL_W = 12.dp
internal val TAIL_H = 8.dp
private val TAIL_TIP_RADIUS = 2.dp
private val TAIL_OVERLAP = 1.dp
internal val TAIL_MIN_INSET = MENU_CARD_CORNER + TAIL_W / 2
private val MENU_TRAVEL = 10.dp

internal const val MENU_MIN_SCALE = 0.76f
internal const val MENU_OPEN_ALPHA_MS = 130
internal const val MENU_CLOSE_SCALE_MS = 180
internal const val MENU_CLOSE_ALPHA_MS = 160
internal const val MENU_CARD_FOLDED_OUT_MS = 65
internal const val MENU_CARD_EXPANDED_IN_DELAY_MS = 75
internal const val MENU_CARD_EXPANDED_IN_MS = 190
internal const val MENU_CARD_EXPANDED_OUT_MS = 150
internal const val MENU_CARD_FOLDED_IN_DELAY_MS = 185
internal const val MENU_CARD_FOLDED_IN_MS = 130
internal const val MENU_CARD_MIN_HEIGHT_FRACTION = 0.88f

private const val CARD_FOLDED = "folded"
private const val CARD_EXPANDED = "expanded"

internal data class MenuPopupTransform(val scale: Float, val translationY: Float, val alpha: Float)

internal fun menuInitialHeight(shortcutsCount: Int, actionsCount: Int): Dp {
    val hasShortcuts = shortcutsCount > 0
    val hasActions = actionsCount > 0
    if (!hasShortcuts && !hasActions) return 0.dp
    val cardPad = MENU_CARD_VERTICAL_PAD * 2
    val openRows = if (hasShortcuts) shortcutsCount else actionsCount
    val openCard = MENU_ROW * openRows + cardPad
    val foldedCard = if (hasShortcuts && hasActions) MENU_ROW + cardPad + MENU_CARD_SPACING else 0.dp
    return openCard + foldedCard + TAIL_H + MENU_CARD_SPACING
}

internal fun menuCardHeightPx(foldedHeightPx: Int, expandedHeightPx: Int, expand: Float): Int {
    val raw = foldedHeightPx + (expandedHeightPx - foldedHeightPx) * expand
    val floor = minOf(foldedHeightPx, expandedHeightPx) * MENU_CARD_MIN_HEIGHT_FRACTION
    return raw.coerceAtLeast(floor).roundToInt()
}

internal fun menuPopupX(
    anchorLeft: Float,
    anchorRight: Float,
    menuWidth: Float,
    screenWidth: Float,
    margin: Float,
    tailMinInset: Float,
): Float {
    val maxX = (screenWidth - menuWidth - margin).coerceAtLeast(margin)
    val anchorCenterX = (anchorLeft + anchorRight) / 2f
    // Align to the anchor edge for wide anchors (widgets, large folders), and shift slightly
    // outward for icons (Launcher3 ArrowPopup style) so the tail meets the card's flat edge.
    val leftCandidate = minOf(anchorLeft, anchorCenterX - tailMinInset).coerceAtLeast(margin)
    val rightCandidate = maxOf(anchorRight - menuWidth, anchorCenterX + tailMinInset - menuWidth).coerceAtMost(maxX)
    return when {
        leftCandidate + menuWidth <= screenWidth - margin -> leftCandidate
        rightCandidate >= margin -> rightCandidate
        else -> anchorCenterX - menuWidth / 2f
    }.coerceIn(margin, maxX)
}

internal fun menuTailCenterX(
    anchorCenterX: Float,
    popupX: Float,
    menuWidth: Float,
    tailMinInset: Float,
): Float? {
    val raw = anchorCenterX - popupX
    if (raw !in 0f..menuWidth) return null
    val maxInset = (menuWidth - tailMinInset).coerceAtLeast(tailMinInset)
    return if (tailMinInset <= menuWidth / 2f) raw.coerceIn(tailMinInset, maxInset) else menuWidth / 2f
}

internal fun menuPopupY(
    anchorTop: Float,
    anchorBottom: Float,
    popupHeight: Float,
    screenHeight: Float,
    gap: Float,
    margin: Float,
    above: Boolean,
): Float = (if (above) anchorTop - gap - popupHeight else anchorBottom + gap)
    .coerceIn(margin, (screenHeight - popupHeight - margin).coerceAtLeast(margin))

internal fun menuPopupTransform(
    scaleProgress: Float,
    alphaProgress: Float,
    travelPx: Float,
    above: Boolean,
): MenuPopupTransform {
    val scale = MENU_MIN_SCALE + (1f - MENU_MIN_SCALE) * scaleProgress
    val dir = if (above) 1f else -1f
    return MenuPopupTransform(
        scale = scale,
        translationY = (1f - scaleProgress) * travelPx * dir,
        alpha = alphaProgress.coerceIn(0f, 1f),
    )
}

/**
 * Long-press popup, Pixel Launcher style: shortcuts and actions are two stacked cards, one open
 * and the other folded into a header that swaps them. Shortcuts sit next to the icon and are
 * open first. Lined up with the icon's left edge, with a small tail pointing at it.
 */
@Composable
fun MenuOverlay(state: LauncherState) {
    val active = state.menu
    var rendered by remember { mutableStateOf<MenuSpec?>(null) }
    if (active != null && active !== rendered) rendered = active
    val spec = rendered ?: return
    val visible = active === spec
    BackHandler(enabled = visible) { state.menu = null }

    key(spec) {
        MenuPopupContent(
            state = state,
            spec = spec,
            visible = visible,
            onDismissed = {
                if (state.menu == null && rendered === spec) rendered = null
            },
        )
    }
}

@Composable
private fun MenuPopupContent(
    state: LauncherState,
    spec: MenuSpec,
    visible: Boolean,
    onDismissed: () -> Unit,
) {
    val density = LocalDensity.current
    val scaleAnim = remember { Animatable(0f) }
    val alphaAnim = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            coroutineScope {
                launch { scaleAnim.animateTo(1f, spring(dampingRatio = 0.76f, stiffness = 480f)) }
                launch { alphaAnim.animateTo(1f, tween(MENU_OPEN_ALPHA_MS, easing = LinearOutSlowInEasing)) }
            }
        } else {
            coroutineScope {
                launch { scaleAnim.animateTo(0f, tween(MENU_CLOSE_SCALE_MS, easing = FastOutLinearInEasing)) }
                launch { alphaAnim.animateTo(0f, tween(MENU_CLOSE_ALPHA_MS, easing = FastOutLinearInEasing)) }
            }
            onDismissed()
        }
    }
    var shortcutsOpen by remember { mutableStateOf(true) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // For a selected widget, let touches outside the menu pass through to the resize
            // handles and frame underneath instead of requiring an extra dismiss tap first.
            // Stop intercepting immediately once closing so outside taps go straight through.
            .then(
                if (visible && !state.hasItemSelection) {
                    Modifier.pointerInput(spec) { detectTapGestures { state.menu = null } }
                } else Modifier,
            ),
    ) {
        val screenW = with(density) { maxWidth.toPx() }
        val screenH = with(density) { maxHeight.toPx() }
        val margin = with(density) { 12.dp.toPx() }
        val gap = with(density) { 6.dp.toPx() }
        val menuW = with(density) { MENU_WIDTH.toPx() }
        val travelPx = with(density) { MENU_TRAVEL.toPx() }
        val a = if (spec.onIcon) {
            val half = with(density) { state.iconSize.toPx() } / 2f
            Rect(spec.anchor.center.x - half, spec.anchor.center.y - half, spec.anchor.center.x + half, spec.anchor.center.y + half)
        } else spec.anchor

        val shortcuts = spec.shortcuts.takeIf { it.isNotEmpty() }
        val actions = spec.actions.takeIf { it.isNotEmpty() }
        val initialHeightPx = remember(spec, density) {
            with(density) { menuInitialHeight(shortcuts?.size ?: 0, actions?.size ?: 0).toPx() }
        }
        // Chosen once, so swapping the cards never flips the popup to the other side of the icon.
        val up = remember(spec) { a.top - gap - initialHeightPx > margin * 4 }
        val tailMinInsetPx = with(density) { TAIL_MIN_INSET.toPx() }
        val x = menuPopupX(a.left, a.right, menuW, screenW, margin, tailMinInsetPx)
        val tailCenterPx = menuTailCenterX(a.center.x, x, menuW, tailMinInsetPx)
        val tailX = tailCenterPx?.let { with(density) { it.toDp() } }
        val originFraction = ((tailCenterPx ?: (a.center.x - x)) / menuW).coerceIn(0f, 1f)

        // Top to bottom; the shortcuts card is the one next to the icon.
        val cards = buildList {
            if (up) { if (actions != null) add(false); if (shortcuts != null) add(true) }
            else { if (shortcuts != null) add(true); if (actions != null) add(false) }
        }

        Column(
            Modifier
                .testTag("menu-overlay")
                // Place synchronously from this frame's measured height so card expansion never
                // shifts the anchor edge a frame late.
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val y = menuPopupY(a.top, a.bottom, placeable.height.toFloat(), screenH, gap, margin, up)
                    layout(placeable.width, placeable.height) {
                        placeable.place(x.roundToInt(), y.roundToInt())
                    }
                }
                .width(MENU_WIDTH)
                .graphicsLayer {
                    val t = menuPopupTransform(scaleAnim.value, alphaAnim.value, travelPx, up)
                    alpha = t.alpha
                    scaleX = t.scale
                    scaleY = t.scale
                    translationY = t.translationY
                    transformOrigin = TransformOrigin(
                        originFraction,
                        if (up) 1f else 0f,
                    )
                }
                .then(
                    if (visible) Modifier.pointerInput(spec) { detectTapGestures { } } else Modifier,
                ),
            verticalArrangement = Arrangement.spacedBy(MENU_CARD_SPACING),
        ) {
            if (!up) MenuTail(tailX, pointsUp = true)
            cards.forEach { isShortcuts ->
                val expandedContent: @Composable (Boolean) -> Unit = { interactive ->
                    Column(Modifier.fillMaxWidth()) {
                        if (isShortcuts) {
                            for (sc in shortcuts!!) MenuShortcutRow(state, sc, interactive)
                        } else {
                            for (action in actions!!) MenuActionRow(action, interactive) {
                                state.menu = null
                                action.onClick()
                            }
                        }
                    }
                }
                if (cards.size == 1) {
                    MenuCard { expandedContent(visible) }
                } else {
                    val open = isShortcuts == shortcutsOpen
                    AnimatedMenuCard(
                        open = open,
                        folded = {
                            MenuFoldedHeader(
                                title = stringResource(if (isShortcuts) R.string.menu_shortcuts else R.string.menu_actions),
                                enabled = visible && !open,
                            ) { shortcutsOpen = isShortcuts }
                        },
                        expanded = { expandedContent(visible && open) },
                    )
                }
            }
            if (up) MenuTail(tailX, pointsUp = false)
        }
    }
}

@Composable
private fun MenuCard(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MENU_CARD_CORNER))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(vertical = MENU_CARD_VERTICAL_PAD),
    ) { content() }
}

/**
 * Stacked card that morphs between its folded header and expanded row list: height springs between
 * the two measured sizes while the leaving content clears before the incoming content fades in.
 */
@Composable
private fun AnimatedMenuCard(
    open: Boolean,
    folded: @Composable () -> Unit,
    expanded: @Composable () -> Unit,
) {
    val transition = updateTransition(targetState = open, label = "menuCard")
    val expand by transition.animateFloat(
        transitionSpec = { spring(dampingRatio = 0.80f, stiffness = 380f) },
        label = "expand",
    ) { if (it) 1f else 0f }
    val foldedAlpha by transition.animateFloat(
        transitionSpec = {
            if (targetState) tween(MENU_CARD_FOLDED_OUT_MS, easing = FastOutLinearInEasing)
            else tween(MENU_CARD_FOLDED_IN_MS, delayMillis = MENU_CARD_FOLDED_IN_DELAY_MS, easing = LinearOutSlowInEasing)
        },
        label = "foldedAlpha",
    ) { if (it) 0f else 1f }
    val expandedAlpha by transition.animateFloat(
        transitionSpec = {
            if (targetState) tween(MENU_CARD_EXPANDED_IN_MS, delayMillis = MENU_CARD_EXPANDED_IN_DELAY_MS, easing = LinearOutSlowInEasing)
            else tween(MENU_CARD_EXPANDED_OUT_MS, easing = FastOutLinearInEasing)
        },
        label = "expandedAlpha",
    ) { if (it) 1f else 0f }

    val transitioning = transition.currentState != transition.targetState
    val showFolded = !open || transitioning || foldedAlpha > 0f
    val showExpanded = open || transitioning || expandedAlpha > 0f

    Layout(
        content = {
            if (showFolded) {
                Box(
                    Modifier
                        .layoutId(CARD_FOLDED)
                        .fillMaxWidth()
                        .padding(vertical = MENU_CARD_VERTICAL_PAD)
                        .graphicsLayer { alpha = foldedAlpha.coerceIn(0f, 1f) },
                ) { folded() }
            }
            if (showExpanded) {
                Box(
                    Modifier
                        .layoutId(CARD_EXPANDED)
                        .fillMaxWidth()
                        .padding(vertical = MENU_CARD_VERTICAL_PAD)
                        .graphicsLayer { alpha = expandedAlpha.coerceIn(0f, 1f) },
                ) { expanded() }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MENU_CARD_CORNER))
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) { measurables, constraints ->
        val childConstraints = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val foldedPlaceable = measurables.firstOrNull { it.layoutId == CARD_FOLDED }?.measure(childConstraints)
        val expandedPlaceable = measurables.firstOrNull { it.layoutId == CARD_EXPANDED }?.measure(childConstraints)
        val height = when {
            foldedPlaceable != null && expandedPlaceable != null ->
                menuCardHeightPx(foldedPlaceable.height, expandedPlaceable.height, expand)
            expandedPlaceable != null -> expandedPlaceable.height
            foldedPlaceable != null -> foldedPlaceable.height
            else -> 0
        }
        layout(constraints.maxWidth, height) {
            if (expandedPlaceable != null && expandedAlpha > 0f) {
                expandedPlaceable.placeRelative(0, 0)
            }
            if (foldedPlaceable != null && foldedAlpha > 0f) {
                val foldedY = ((height - foldedPlaceable.height) / 2).coerceAtMost(0)
                foldedPlaceable.placeRelative(0, foldedY)
            }
        }
    }
}

/** The folded card: its title and a chip that opens it (and folds the other one). */
@Composable
private fun MenuFoldedHeader(title: String, enabled: Boolean, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onOpen)
            .height(MENU_ROW)
            .padding(start = 18.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Box(
            Modifier
                .size(width = 48.dp, height = 32.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(MenuIcons.UnfoldMore, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun MenuShortcutRow(state: LauncherState, sc: ShortcutEntry, enabled: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) {
                state.menu = null
                state.actions.launchShortcut(sc.pkg, sc.id, sc.user, null)
            }
            .height(MENU_ROW)
            .padding(start = 12.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShortcutIcon(state, sc, null, 32.dp)
        Spacer(Modifier.width(14.dp))
        Text(
            sc.label,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // Pin this shortcut to the home screen.
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(enabled = enabled) {
                    state.menu = null
                    state.pinShortcut(sc)
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MenuIcons.Add, stringResource(R.string.action_add_to_home), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}

@Composable
private fun MenuActionRow(action: MenuAction, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .height(MENU_ROW)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(action.icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(16.dp))
        Text(stringResource(action.label), color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Rounded pointer from the card's flat edge towards the anchor; omitted when the anchor is outside the card. */
@Composable
private fun MenuTail(centerX: Dp?, pointsUp: Boolean) {
    val color = MaterialTheme.colorScheme.surfaceContainer
    // Overlap the card by the column spacing so the tail joins it.
    Canvas(Modifier.fillMaxWidth().height(TAIL_H).offset(y = if (pointsUp) MENU_CARD_SPACING else -MENU_CARD_SPACING)) {
        val cx = centerX?.toPx() ?: return@Canvas
        val hw = TAIL_W.toPx() / 2f
        val h = size.height
        val overlap = TAIL_OVERLAP.toPx()
        val r = TAIL_TIP_RADIUS.toPx().coerceAtMost(minOf(hw, h) * 0.45f)
        val cy = h - r
        val dist = hypot(hw, cy)
        val alphaDeg = Math.toDegrees(atan2(-cy.toDouble(), -hw.toDouble())).toFloat() + 360f
        val betaDeg = Math.toDegrees(acos((r / dist).toDouble())).toFloat()
        val leftDegDown = alphaDeg - betaDeg
        val sweepDeg = leftDegDown - (180f - leftDegDown)
        val path = Path().apply {
            if (pointsUp) {
                moveTo(cx - hw, h + overlap)
                lineTo(cx - hw, h)
                arcTo(
                    rect = Rect(cx - r, 0f, cx + r, r * 2f),
                    startAngleDegrees = 360f - leftDegDown,
                    sweepAngleDegrees = sweepDeg,
                    forceMoveTo = false,
                )
                lineTo(cx + hw, h)
                lineTo(cx + hw, h + overlap)
            } else {
                moveTo(cx - hw, -overlap)
                lineTo(cx - hw, 0f)
                arcTo(
                    rect = Rect(cx - r, h - r * 2f, cx + r, h),
                    startAngleDegrees = leftDegDown,
                    sweepAngleDegrees = -sweepDeg,
                    forceMoveTo = false,
                )
                lineTo(cx + hw, 0f)
                lineTo(cx + hw, -overlap)
            }
            close()
        }
        drawPath(path, color)
    }
}

private class ProviderGroup(val key: String, val label: String, val icon: ImageBitmap?, val widgets: List<WidgetEntry>)

/** The picker's catalogue: widgets grouped by app, plus the same fuzzy index the app search uses. */
private class WidgetCatalog(
    val groups: List<ProviderGroup>,
    val index: SearchIndex,
    val byKey: Map<String, WidgetEntry>,
    val missingInstalledAppsPermission: Boolean,
)

@Composable
fun WidgetPicker(state: LauncherState) {
    val at = state.widgetPickerAt ?: return
    val back = rememberPredictiveBackState()
    PredictiveBackHandler(enabled = !back.committing) { events ->
        back.collect(events) { state.widgetPickerAt = null }
    }
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val iconPx = with(LocalDensity.current) { 28.dp.roundToPx() }
    val appList by state.graph.apps.apps.collectAsState()
    val appsLoaded by state.graph.apps.loaded.collectAsState()
    var reloadToken by remember { mutableIntStateOf(0) }
    val requestInstalledAppsPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) state.graph.apps.reload()
        reloadToken++
    }
    val openAppInfo = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        state.graph.apps.reload()
        reloadToken++
    }
    val catalog by produceState<WidgetCatalog?>(null, appsLoaded, appList, reloadToken) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcherApps = context.getSystemService(LauncherApps::class.java)
            val collator = Collator.getInstance()
            val appIcons = HashMap<Pair<String, Long>, ImageBitmap>(appList.size)
            for (app in appList) {
                appIcons.putIfAbsent(app.key.pkg to app.key.user, app.icon.full)
            }
            val all = state.graph.loadWidgets(appList)
            val groups = all
                .groupBy { "${it.userSerial}/${it.info.provider.packageName}" }
                .map { (key, list) ->
                    val first = list.first()
                    val pkg = first.info.provider.packageName
                    val icon = appIcons[pkg to first.userSerial]
                        ?: (runCatching {
                            val u = first.info.profile ?: state.graph.apps.userOf(first.userSerial)
                            if (u != null && launcherApps != null) {
                                pm.getApplicationIcon(launcherApps.getApplicationInfo(pkg, 0, u))
                            } else null
                        }.getOrNull() ?: runCatching { pm.getApplicationIcon(pkg) }.getOrNull())
                            ?.let { d -> runCatching { d.toBitmap(iconPx, iconPx).asImageBitmap() }.getOrNull() }
                    ProviderGroup(key, first.appLabel, icon, list.sortedWith(compareBy(collator) { it.label }))
                }
                .sortedWith(compareBy(collator) { it.label })
            val missingInstalledAppsPermission = groups.isEmpty() && needsGetInstalledAppsPermission(context)
            WidgetCatalog(
                groups,
                SearchIndex(all.map { SearchItem(it.key, it.label, ItemKind.Widget, parentLabel = it.appLabel) }),
                all.associateBy { it.key },
                missingInstalledAppsPermission,
            )
        }
    }
    var query by remember { mutableStateOf("") }
    val shown = remember(catalog, query) {
        val c = catalog ?: return@remember null
        if (query.isBlank()) return@remember c.groups
        // Best match first; each app keeps only its matching widgets and sits where its best one ranks.
        val byGroup = LinkedHashMap<String, MutableList<WidgetEntry>>()
        for (hit in c.index.search(query, limit = 200)) {
            val w = c.byKey[hit.item.key] ?: continue
            byGroup.getOrPut("${w.userSerial}/${w.info.provider.packageName}") { ArrayList() } += w
        }
        val groups = c.groups.associateBy { it.key }
        byGroup.mapNotNull { (key, list) -> groups[key]?.let { ProviderGroup(key, it.label, it.icon, list) } }
    }
    PredictiveBackScrim(back, overHome = true)
    Box(
        Modifier
            .fillMaxSize()
            .predictiveBackClosing(back)
            .background(colors.surfaceContainerLow)
            .then(if (!back.committing) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier),
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Text(
                stringResource(R.string.action_widgets),
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onSurface,
                modifier = Modifier.padding(start = 24.dp, top = 20.dp, bottom = 12.dp),
            )
            WidgetSearchField(query) { query = it }
            val list = shown ?: return@Column
            val listState = rememberLazyListState()
            LaunchedEffect(query) { listState.scrollToItem(0) }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
                modifier = Modifier
                    .testTag("widget-picker-list")
                    .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)),
            ) {
                if (list.isEmpty()) {
                    item(key = "none") {
                        if (query.isBlank() && catalog?.missingInstalledAppsPermission == true) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    stringResource(R.string.widgets_permission_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.onSurface,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    stringResource(R.string.widgets_permission_body),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(20.dp))
                                FilledTonalButton(
                                    onClick = { requestInstalledAppsPermission.launch(PERMISSION_GET_INSTALLED_APPS) },
                                ) {
                                    Text(stringResource(R.string.widgets_permission_action))
                                }
                                Spacer(Modifier.height(8.dp))
                                TextButton(
                                    onClick = {
                                        runCatching {
                                            openAppInfo.launch(
                                                Intent(
                                                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    Uri.fromParts("package", context.packageName, null),
                                                ),
                                            )
                                        }
                                    },
                                ) {
                                    Text(stringResource(R.string.action_app_info))
                                }
                            }
                        } else {
                            Text(
                                stringResource(R.string.search_no_results),
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                items(list, key = { it.key }) { g ->
                    Column(Modifier.padding(vertical = 10.dp)) {
                        Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                            g.icon?.let { Image(it, null, modifier = Modifier.size(28.dp)) }
                            Spacer(Modifier.width(12.dp))
                            Text(g.label, color = colors.onSurface, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                        }
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 10.dp)) {
                            items(g.widgets, key = { it.key }) { w ->
                                WidgetPreview(state, w.info, w.label) {
                                    state.widgetPickerAt = null
                                    state.actions.addWidget(w.info, at.first, at.second)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetSearchField(query: String, onChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .height(SEARCH_BAR_HEIGHT)
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh)
            .padding(start = 18.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MenuIcons.Search, null, Modifier.size(24.dp), tint = colors.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(stringResource(R.string.search_widgets), color = colors.onSurfaceVariant, fontSize = 17.sp)
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = colors.onSurface, fontSize = 17.sp),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth().testTag("widget-search-field"),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).pointerInput(Unit) { detectTapGestures { onChange("") } },
                contentAlignment = Alignment.Center,
            ) {
                Icon(MenuIcons.Close, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun WidgetPreview(state: LauncherState, info: AppWidgetProviderInfo, label: String, onPick: () -> Unit) {
    val context = LocalContext.current
    val density = context.resources.displayMetrics.densityDpi
    val preview by produceState<ImageBitmap?>(null, info) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                (info.loadPreviewImage(context, density) ?: info.loadIcon(context, density))?.let { d ->
                    val w = d.intrinsicWidth.coerceIn(1, 800)
                    val h = d.intrinsicHeight.coerceIn(1, 800)
                    d.toBitmap(w, h).asImageBitmap()
                }
            }.getOrNull()
        }
    }
    val span = remember(state.layout.columns, info, state.cellW, state.cellH, density) {
        widgetSpan(info, state.cellW, state.cellH, context.resources.displayMetrics.density, state.layout.columns)
    }
    Column(
        Modifier
            .width(168.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .onTap(onPick)
            .padding(12.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
            preview?.let { Image(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
        }
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text("${span.w} × ${span.h}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
    }
}

/** The user's own names for an app, typed comma-separated in one field. */
@Composable
fun AliasDialog(state: LauncherState) {
    val app = state.aliasEditor ?: return
    val close = { state.aliasEditor = null }
    val hostKeyboard = LocalSoftwareKeyboardController.current
    val hostFocus = LocalFocusManager.current
    DisposableEffect(app) {
        onDispose {
            if (!state.searchActive) {
                hostFocus.clearFocus(force = true)
                hostKeyboard?.hide()
            }
        }
    }
    var text by remember(app) {
        val initial = state.aliasesOf(app).joinToString(", ")
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }
    val focus = remember { FocusRequester() }
    val save = {
        state.saveAliases(app, text.text)
        close()
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(app.label) },
        text = {
            Column {
                Text(
                    stringResource(R.string.aliases_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(stringResource(R.string.aliases_placeholder)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
        },
        confirmButton = { TextButton(onClick = save) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } },
    )
    LaunchedEffect(app) { focus.requestFocus() }
}

@Composable
fun SettingsScreen(state: LauncherState, settings: Settings) {
    if (!state.settingsOpen) return
    androidx.compose.runtime.key(state.settingsSessionId) { SettingsSession(state, settings) }
}

@Composable
private fun SettingsSession(state: LauncherState, settings: Settings) {
    var updatesOpen by remember { mutableStateOf(false) }
    val mainScroll = rememberScrollState()
    val updatesScroll = rememberScrollState()
    val settingsBack = rememberPredictiveBackState()
    val updatesBack = rememberPredictiveBackState()
    val sessionId = state.settingsSessionId
    DisposableEffect(sessionId, settingsBack) {
        state.settingsClosingCheck = { settingsBack.committing }
        onDispose { if (state.settingsSessionId == sessionId) state.settingsClosingCheck = { false } }
    }
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val installed = remember(context) { context.installedVersion() }
    fun edit(f: (Settings) -> Settings) = state.graph.layout.edit { it.copy(settings = f(it.settings)) }

    WithUpdateBridge(onChoice = { enabled -> edit { it.copy(updateChecks = enabled) } }) { updates ->
        val hasUpdates = updates != null
        PredictiveBackHandler(enabled = (!hasUpdates || !updatesOpen || updatesBack.committing) && !settingsBack.committing) { events ->
            if (hasUpdates && updatesOpen) updatesBack.finishImmediately { updatesOpen = false }
            settingsBack.collect(events) {
                state.settingsOpen = false
            }
        }
        if (hasUpdates) {
            PredictiveBackHandler(enabled = updatesOpen && !updatesBack.committing) { events ->
                updatesBack.collect(events) { updatesOpen = false }
            }
        }

        Box(Modifier.fillMaxSize()) {
            PredictiveBackScrim(settingsBack, overHome = true)
            Box(Modifier.fillMaxSize().predictiveBackClosing(settingsBack)) {
                if (updates == null || !updatesOpen || updatesBack.isActive) {
                    Box(Modifier.fillMaxSize().background(colors.surfaceContainerLow)) {
                        SettingsPage(
                            title = stringResource(R.string.action_settings),
                            onBack = null,
                            swallowTaps = !settingsBack.committing,
                            modifier = if (updates != null) Modifier.predictiveBackEntering(updatesBack) else Modifier,
                        ) {
                            Column(Modifier.weight(1f).verticalScroll(mainScroll)) {
                                if (!state.isDefaultHome) {
                                    DefaultHomeBanner(state.actions::requestDefaultHome,
                                        Modifier.padding(horizontal = 8.dp).padding(bottom = 16.dp))
                                }
                                if (updates != null && settings.updateChecks == null) {
                                    updates.ConsentBanner(Modifier.padding(horizontal = 8.dp).padding(bottom = 16.dp))
                                }
                                SettingSwitch(stringResource(R.string.settings_themed_icons), null, settings.themedIcons) {
                                    edit { s -> s.copy(themedIcons = it) }
                                }
                                SettingSwitch(stringResource(R.string.settings_app_labels), null, settings.showAppLabels) {
                                    edit { s -> s.copy(showAppLabels = it) }
                                }
                                SettingSwitch(stringResource(R.string.settings_four_column_grid), null, settings.columns == 4) { fourColumns ->
                                    state.graph.layout.edit { Edits.setColumns(it, if (fourColumns) 4 else 5) }
                                }
                                SettingSwitch(
                                    stringResource(R.string.settings_enter_web_search),
                                    stringResource(R.string.settings_enter_web_search_subtitle),
                                    settings.enterWebSearch == true,
                                ) {
                                    edit { s -> s.copy(enterWebSearch = it) }
                                }
                                val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                                val quickSettingsOnLeft = isQuickSettingsOnLeft(
                                    swapSides = settings.splitShade && settings.swapSplitShade,
                                    isRtl = isRtl,
                                )
                                SettingSwitch(
                                    stringResource(R.string.settings_split_shade),
                                    stringResource(
                                        if (quickSettingsOnLeft) R.string.settings_split_shade_quick_settings_left
                                        else R.string.settings_split_shade_notifications_left,
                                    ),
                                    settings.splitShade,
                                ) {
                                    edit { s -> s.copy(splitShade = it) }
                                }
                                if (settings.splitShade) {
                                    SettingSwitch(
                                        stringResource(R.string.settings_split_shade_swap),
                                        null,
                                        settings.swapSplitShade,
                                    ) {
                                        edit { s -> s.copy(swapSplitShade = it) }
                                    }
                                }
                                if (updates != null) {
                                    updates.PreferenceRow(settings.updateChecks == true) {
                                        updatesBack.finishImmediately { updatesOpen = false }
                                        updatesOpen = true
                                    }
                                }
                                SettingRow(stringResource(R.string.action_wallpaper_style), null) { state.actions.wallpaper() }
                            }
                            Text(
                                stringResource(R.string.settings_version, stringResource(R.string.app_name), installed),
                                color = colors.onSurfaceVariant,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                        if (updates != null) {
                            PredictiveBackScrim(updatesBack, overHome = false)
                        }
                    }
                }
                if (updates != null && updatesOpen) {
                    SettingsPage(
                        title = updates.pageTitle,
                        onBack = { updatesBack.commit { updatesOpen = false } },
                        swallowTaps = !updatesBack.committing,
                        modifier = Modifier.predictiveBackClosing(updatesBack),
                    ) {
                        updates.SubpageContent(
                            settings.updateChecks == true,
                            Modifier.weight(1f).verticalScroll(updatesScroll).padding(bottom = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(
    title: String,
    onBack: (() -> Unit)?,
    swallowTaps: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxSize()
            .background(colors.surfaceContainerLow)
            .then(if (swallowTaps) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier),
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 8.dp)) {
            Row(Modifier.padding(top = 12.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    androidx.compose.material3.IconButton(onClick = onBack) {
                        Icon(MenuIcons.ArrowBack, contentDescription = stringResource(R.string.action_back), tint = colors.onSurface)
                    }
                }
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium, color = colors.onSurface,
                    modifier = Modifier.padding(start = if (onBack != null) 8.dp else 16.dp, top = 8.dp),
                )
            }
            content()
        }
    }
}

@Composable
private fun DefaultHomeBanner(onSetDefault: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(MenuIcons.Info, contentDescription = null, modifier = Modifier.size(32.dp))
            Text(
                stringResource(R.string.settings_default_home_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Button(
                onClick = onSetDefault,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            ) {
                Text(stringResource(R.string.settings_default_home_action), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
internal fun SettingSwitch(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(20.dp))
            .onTap { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
            subtitle?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SettingRow(title: String, subtitle: String?, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(20.dp))
            .onTap(onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp)
        subtitle?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) }
    }
}
