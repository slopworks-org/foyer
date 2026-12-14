package app.foyer.ui

import androidx.compose.ui.unit.Density
import androidx.compose.material3.Icon
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import app.foyer.R
import app.foyer.Searchable
import app.foyer.data.AppContent
import app.foyer.data.AppInfo
import app.foyer.data.Content
import app.foyer.data.Settings
import app.foyer.data.ShortcutContent
import app.foyer.search.SearchHit
import kotlinx.coroutines.delay

/** How far the keyboard currently reaches above the navigation bar, in px (animates with it). */
@Composable
fun keyboardLift(): Density.() -> Float {
    val ime = WindowInsets.ime
    val nav = WindowInsets.navigationBars
    return { (ime.getBottom(this) - nav.getBottom(this)).coerceAtLeast(0).toFloat() }
}

/** The search bar, shared by the dock and the search panel so they line up exactly. */
val SEARCH_BAR_HEIGHT = 52.dp
val SEARCH_BAR_BOTTOM = 12.dp

private sealed interface Target {
    data class App(val app: AppInfo) : Target
    data class Shortcut(val s: app.foyer.data.ShortcutEntry) : Target
}

private fun Searchable.resolve(hit: SearchHit): Target? =
    apps[hit.item.key]?.let { Target.App(it) }
        ?: shortcuts[hit.item.key]?.let { Target.Shortcut(it) }

/** What a hit puts on the home screen. */
private fun Target.content(): Content = when (this) {
    is Target.App -> AppContent(app.key)
    is Target.Shortcut -> ShortcutContent(s.pkg, s.id, s.userSerial, s.label)
}

internal const val ENTER_WEB_PROMPT_DEBOUNCE_MS = 350L

internal enum class SearchEnterAction { LaunchBest, WebSearch, NudgePrompt, None }

internal fun resolveSearchEnterAction(
    query: String,
    hasHits: Boolean,
    enterWebSearch: Boolean?,
): SearchEnterAction = when {
    hasHits -> SearchEnterAction.LaunchBest
    query.isBlank() -> SearchEnterAction.None
    enterWebSearch == true -> SearchEnterAction.WebSearch
    enterWebSearch == null -> SearchEnterAction.NudgePrompt
    else -> SearchEnterAction.None
}

internal fun shouldAwaitEnterWebSearchPrompt(
    searchOpen: Boolean,
    query: String,
    hasHits: Boolean,
    enterWebSearch: Boolean?,
): Boolean = searchOpen && query.isNotBlank() && !hasHits && enterWebSearch == null

@Composable
fun SearchPanel(state: LauncherState, searchable: Searchable, settings: Settings, modifier: Modifier = Modifier) {
    val query = state.query
    // The whole result — order, best hit, highlights — is a pure function of (index, query).
    val hits = remember(searchable, query) { searchable.index.search(query) }
    val colors = MaterialTheme.colorScheme
    val accessibilityManager = LocalAccessibilityManager.current
    val lift = keyboardLift()
    val statusBars = WindowInsets.statusBars
    var choiceFeedback by remember { mutableStateOf<Boolean?>(null) }
    var promptNudgeTick by remember { mutableIntStateOf(0) }
    var promptReady by remember { mutableStateOf(false) }

    val awaitPrompt = shouldAwaitEnterWebSearchPrompt(
        searchOpen = state.searchOpen,
        query = query,
        hasHits = hits.isNotEmpty(),
        enterWebSearch = settings.enterWebSearch,
    )

    LaunchedEffect(state.searchOpen, query.isBlank(), hits.isNotEmpty()) {
        if (!state.searchOpen || query.isBlank() || hits.isNotEmpty()) {
            choiceFeedback = null
            promptNudgeTick = 0
        }
    }
    LaunchedEffect(awaitPrompt, query, promptReady) {
        if (!awaitPrompt) {
            promptReady = false
        } else if (!promptReady) {
            delay(ENTER_WEB_PROMPT_DEBOUNCE_MS)
            promptReady = true
        }
    }
    LaunchedEffect(choiceFeedback, accessibilityManager) {
        if (choiceFeedback != null) {
            val timeoutMs = accessibilityManager?.calculateRecommendedTimeoutMillis(
                originalTimeoutMillis = 4500L,
                containsIcons = true,
                containsText = true,
            ) ?: 4500L
            delay(timeoutMs)
            choiceFeedback = null
        }
    }

    fun launch(t: Target, bounds: android.graphics.Rect?) {
        state.lastLaunchedTarget = null
        when (t) {
            is Target.App -> state.actions.launchApp(t.app, bounds)
            is Target.Shortcut -> state.actions.launchShortcut(t.s.pkg, t.s.id, t.s.user, bounds)
        }
    }

    fun launchBest() {
        when (resolveSearchEnterAction(query, hits.isNotEmpty(), settings.enterWebSearch)) {
            SearchEnterAction.LaunchBest -> {
                val best = hits.firstOrNull()?.let(searchable::resolve) ?: return
                launch(best, null)
            }
            SearchEnterAction.WebSearch -> state.actions.webSearch(query)
            SearchEnterAction.NudgePrompt -> {
                promptReady = true
                promptNudgeTick++
            }
            SearchEnterAction.None -> Unit
        }
    }

    val bannerState = resolveEnterWebSearchBannerState(
        query = query,
        hasHits = hits.isNotEmpty(),
        enterWebSearch = settings.enterWebSearch,
        choiceFeedback = choiceFeedback,
        promptReady = promptReady,
    )

    // No background of its own: the dock's card grows behind it (see Dock).
    Box(modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)),
        ) {
            // Results hang right under the dock's icons and come up with them.
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) { Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // This box starts right under the status bar.
                        val edge = state.searchEdge(state.searchProgress.value, lift())
                        translationY = (edge - statusBars.getTop(this)).coerceAtLeast(0f)
                    },
            ) {
                if (query.isBlank()) {
                    AllApps(state, searchable)
                } else {
                    val listState = rememberLazyListState()
                    LaunchedEffect(query) { listState.scrollToItem(0) }
                    // Best result at the bottom: right above the field, closest to the thumb.
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(hits, key = { _, h -> h.item.key }) { i, hit ->
                            val target = searchable.resolve(hit) ?: return@itemsIndexed
                            ResultRow(
                                state = state,
                                hit = hit,
                                target = target,
                                best = i == 0,
                                onLaunch = { b -> launch(target, b) },
                            )
                        }
                        item(key = "web") {
                            WebSearchRow(
                                highlighted = hits.isEmpty() && settings.enterWebSearch == true,
                                animateHighlight = choiceFeedback == true && hits.isEmpty(),
                            ) { state.actions.webSearch(query) }
                        }
                        if (hits.isEmpty()) {
                            item(key = "enter_web_banner") {
                                EnterWebSearchBanner(
                                    state = bannerState,
                                    nudgeTick = promptNudgeTick,
                                    onEnable = {
                                        state.graph.layout.edit {
                                            it.copy(settings = it.settings.copy(enterWebSearch = true))
                                        }
                                        choiceFeedback = true
                                    },
                                    onDismiss = {
                                        state.graph.layout.edit {
                                            it.copy(settings = it.settings.copy(enterWebSearch = false))
                                        }
                                        choiceFeedback = false
                                    },
                                )
                            }
                            item(key = "none") {
                                Text(
                                    stringResource(R.string.search_no_results),
                                    color = colors.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                )
                            }
                        }
                    }
                }
            } }
            SearchField(state, onGo = ::launchBest)
        }
    }
}

internal fun searchEmptyHintAlpha(progress: Float): Float = ((progress - 0.3f) / 0.4f).coerceIn(0f, 1f)

@Composable
private fun SearchField(state: LauncherState, onGo: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Same place, size and colour as the dock's search bar: opening search turns one into the other.
    Row(
        Modifier
            .padding(start = state.searchBarInset, end = state.searchBarInset, top = 10.dp, bottom = SEARCH_BAR_BOTTOM)
            .fillMaxWidth()
            .height(SEARCH_BAR_HEIGHT)
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh)
            .padding(start = 18.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MenuIcons.Search, null, Modifier.size(24.dp), tint = colors.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (state.query.isEmpty()) {
                Text(
                    stringResource(R.string.search_apps),
                    color = colors.onSurfaceVariant,
                    fontSize = 17.sp,
                    modifier = Modifier.graphicsLayer { alpha = searchEmptyHintAlpha(state.searchProgress.value) },
                )
            }
            BasicTextField(
                value = state.query,
                onValueChange = { state.query = it },
                singleLine = true,
                textStyle = TextStyle(color = colors.onSurface, fontSize = 17.sp),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { onGo() }, onDone = { onGo() }, onSearch = { onGo() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(state.searchFocus)
                    .focusProperties { canFocus = state.searchActive }
                    .onPreviewKeyEvent { e ->
                        // Hardware keyboards.
                        if (e.key == Key.Enter || e.key == Key.NumPadEnter) {
                            if (e.type == KeyEventType.KeyUp) onGo()
                            true
                        } else {
                            false
                        }
                    },
            )
        }
        Spacer(Modifier.width(4.dp))
        if (state.query.isNotEmpty()) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .pointerInput(Unit) { detectTapGestures { state.query = "" } },
                contentAlignment = Alignment.Center,
            ) {
                Text("✕", color = colors.onSurfaceVariant, fontSize = 16.sp)
            }
        } else {
            Box(
                Modifier
                    .size(48.dp)
                    .testTag("search-settings-button")
                    .graphicsLayer { alpha = searchEmptyHintAlpha(state.searchProgress.value) }
                    .clip(CircleShape)
                    .clickable(enabled = state.searchOpen, role = Role.Button) { state.openSettings() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    MenuIcons.Settings,
                    contentDescription = stringResource(R.string.action_settings),
                    modifier = Modifier.size(22.dp),
                    tint = colors.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun searchDragSession(
    content: Content,
    icon: app.foyer.data.Icon?,
    iconCenter: Offset,
    pointer: Offset,
    sourceIconSize: Dp,
    homeIconSize: Dp,
): DragSession = DragSession(
    source = DragSource.New(content),
    icon = icon,
    anchorOffset = Offset.Zero,
    pointer = pointer,
    pickupOffset = iconCenter - pointer,
    initialScale = if (homeIconSize > 0.dp) (sourceIconSize / homeIconSize).coerceIn(0.5f, 1f) else 1f,
)

@Composable
private fun ResultRow(
    state: LauncherState,
    hit: SearchHit,
    target: Target,
    best: Boolean,
    onLaunch: (android.graphics.Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(0.6f, Spring.StiffnessMedium), label = "press")
    var iconCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val iconCenterX = with(density) { (16 + 20).dp.toPx() }
    val callbacks = remember(target, iconCenterX) {
        ItemGestureCallbacks(
            onTap = onLaunch,
            onLongPress = { b -> state.showSearchMenu(target.content(), b) },
            onDragStart = { pointer, b ->
                val content = target.content()
                val icon = when (target) {
                    is Target.App -> target.app.icon
                    else -> state.appFor(content)?.icon
                }
                val iconCenter = iconCoords?.takeIf { it.isAttached }?.boundsInRoot()?.center
                    ?: Offset(b.left + iconCenterX, b.center.y)
                state.startDrag(searchDragSession(content, icon, iconCenter, pointer, 40.dp, state.iconSize))
            },
            onDrag = state::moveDrag,
            onDragEnd = state::endDrag,
            onDragCancel = state::cancelDrag,
        )
    }
    val transfers = (target.content() as? AppContent)?.let { folderTransferActions(state, it.app) }.orEmpty()
    val label = buildAnnotatedString {
        append(hit.item.label)
        for (r in hit.highlights) {
            addStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold), r.first, r.last + 1)
        }
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .scale(scale)
            .clip(RoundedCornerShape(20.dp))
            .then(if (best) Modifier.background(colors.secondaryContainer) else Modifier)
            .itemGestures(callbacks) { pressed = it }
            .semantics { customActions = transfers }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.onGloballyPositioned { iconCoords = it }) {
            when (target) {
                is Target.App -> AppIcon(target.app.icon, 40.dp)
                is Target.Shortcut -> ShortcutIcon(state, target.s, state.appFor(target.content()), 40.dp)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                label,
                color = if (best) colors.onSecondaryContainer else colors.onSurface,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = when (target) {
                is Target.Shortcut -> target.s.appLabel
                is Target.App -> if (target.app.isWork) stringResource(R.string.work_profile) else null
            }
            if (sub != null) {
                Text(sub, color = colors.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (best) {
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(colors.onSecondaryContainer.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(MenuIcons.ArrowForward, contentDescription = null, modifier = Modifier.size(20.dp), tint = colors.onSecondaryContainer)
            }
        }
    }
}

/** Hands the query to the browser. Highlighted as the primary Enter action when enabled on empty results. */
@Composable
private fun WebSearchRow(
    highlighted: Boolean,
    animateHighlight: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val motion = LocalFoyerMotion.current
    val currentOnClick by rememberUpdatedState(onClick)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = motion.fastSpatialSpec(),
        label = "web_search_press",
    )
    val targetContainerColor = if (highlighted) colors.secondaryContainer else Color.Transparent
    val targetIconContainerColor = if (highlighted) colors.onSecondaryContainer.copy(alpha = 0.14f) else colors.surfaceContainerHighest
    val targetIconTint = if (highlighted) colors.onSecondaryContainer else colors.onSurfaceVariant
    val targetLabelColor = if (highlighted) colors.onSecondaryContainer else colors.onSurface
    val highlightColorSpec: AnimationSpec<Color> = if (animateHighlight) motion.defaultEffectsSpec() else snap()
    val animatedContainerColor by animateColorAsState(
        targetValue = targetContainerColor,
        animationSpec = highlightColorSpec,
        label = "web_search_container",
    )
    val animatedIconContainerColor by animateColorAsState(
        targetValue = targetIconContainerColor,
        animationSpec = highlightColorSpec,
        label = "web_search_icon_bg",
    )
    val animatedIconTint by animateColorAsState(
        targetValue = targetIconTint,
        animationSpec = highlightColorSpec,
        label = "web_search_icon_tint",
    )
    val animatedLabelColor by animateColorAsState(
        targetValue = targetLabelColor,
        animationSpec = highlightColorSpec,
        label = "web_search_label",
    )
    // Read target colors directly when snapping so Frame 1 matches ResultRow without 1-frame Animatable lag.
    val containerColor = if (animateHighlight) animatedContainerColor else targetContainerColor
    val iconContainerColor = if (animateHighlight) animatedIconContainerColor else targetIconContainerColor
    val iconTint = if (animateHighlight) animatedIconTint else targetIconTint
    val labelColor = if (animateHighlight) animatedLabelColor else targetLabelColor
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .scale(scale)
            .clip(RoundedCornerShape(20.dp))
            .background(containerColor)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                        }
                    },
                    onTap = { currentOnClick() },
                )
            }
            .testTag("web_search_row")
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(iconContainerColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                MenuIcons.Public,
                null,
                Modifier.size(22.dp),
                tint = iconTint,
            )
        }
        Spacer(Modifier.width(16.dp))
        Text(
            stringResource(R.string.search_web),
            color = labelColor,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (animateHighlight) {
            val badgeVisible = remember { MutableTransitionState(false) }
            badgeVisible.targetState = highlighted
            AnimatedVisibility(
                visibleState = badgeVisible,
                enter = fadeIn(motion.fastEffectsSpec()) +
                    scaleIn(animationSpec = motion.fastSpatialSpec(), initialScale = 0.5f) +
                    expandHorizontally(animationSpec = motion.fastSpatialSpec(), expandFrom = Alignment.End),
                exit = fadeOut(motion.fastEffectsSpec()) +
                    scaleOut(animationSpec = motion.fastSpatialSpec(), targetScale = 0.5f) +
                    shrinkHorizontally(animationSpec = motion.fastSpatialSpec(), shrinkTowards = Alignment.End),
                label = "web_search_enter_badge_vis",
            ) {
                WebSearchEnterBadge(colors)
            }
        } else if (highlighted) {
            WebSearchEnterBadge(colors)
        }
    }
}

@Composable
private fun WebSearchEnterBadge(colors: ColorScheme) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(colors.onSecondaryContainer.copy(alpha = 0.14f))
                .testTag("web_search_enter_badge"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                MenuIcons.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colors.onSecondaryContainer,
            )
        }
    }
}

internal fun allAppsIconSize(columns: Int, homeIconSize: Dp): Dp = if (columns == 4) homeIconSize else 52.dp

internal fun allAppsRowPadding(columns: Int): Dp = if (columns == 4) 6.dp else 10.dp

internal fun allAppsLabelTopPadding(columns: Int): Dp = if (columns == 4) 9.dp else 6.dp

/** Empty query: every app, alphabetically. Stable, no "recent", no suggestions. */
@Composable
private fun AllApps(state: LauncherState, searchable: Searchable) {
    val apps = remember(searchable) { searchable.apps.values.sortedWith(compareBy(java.text.Collator.getInstance()) { it.label }) }
    val columns = state.graph.layout.layout.collectAsState().value.columns
    val iconSize = allAppsIconSize(columns, state.iconSize)
    val itemVerticalPadding = allAppsRowPadding(columns)
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(apps, key = { it.key.toString() }) { app ->
            var pressed by remember { mutableStateOf(false) }
            val scale by animateFloatAsState(if (pressed) 0.9f else 1f, spring(0.55f, Spring.StiffnessMedium), label = "press")
            var iconCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            val callbacks = remember(app, iconSize) {
                ItemGestureCallbacks(
                    onTap = { b ->
                        state.lastLaunchedTarget = null
                        state.actions.launchApp(app, b)
                    },
                    onLongPress = { b -> state.showSearchMenu(AppContent(app.key), b) },
                    onDragStart = { pointer, b ->
                        val c = iconCoords?.takeIf { it.isAttached }?.boundsInRoot()?.center ?: b.center
                        state.startDrag(searchDragSession(AppContent(app.key), app.icon, c, pointer, iconSize, state.iconSize))
                    },
                    onDrag = state::moveDrag,
                    onDragEnd = state::endDrag,
                    onDragCancel = state::cancelDrag,
                )
            }
            val transfers = folderTransferActions(state, app.key)
            Column(
                Modifier
                    .semantics { customActions = transfers }
                    .padding(vertical = itemVerticalPadding)
                    .itemGestures(callbacks) { pressed = it },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AppIcon(app.icon, iconSize, Modifier.onGloballyPositioned {
                    iconCoords = it
                }.graphicsLayer { scaleX = scale; scaleY = scale })
                Text(
                    app.label,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = gridLabelSize(columns),
                    lineHeight = gridLabelLineHeight(columns),
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = allAppsLabelTopPadding(columns), start = 2.dp, end = 2.dp),
                )
            }
        }
    }
}
