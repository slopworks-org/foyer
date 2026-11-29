package app.foyer.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.foyer.R
import app.foyer.data.AppContent
import app.foyer.data.FolderContent
import app.foyer.data.ShortcutContent
import app.foyer.data.WidgetContent

enum class DockAction { Remove, Uninstall }

internal data class DockDropConfig(val actions: List<DockAction>, val fullDock: Boolean) {
    val active: Boolean get() = actions.isNotEmpty()
}

internal fun dockDropConfig(source: DragSource?, canUninstall: Boolean): DockDropConfig = when (source) {
    null -> DockDropConfig(emptyList(), fullDock = false)
    is DragSource.Placed -> when (source.item.content) {
        is FolderContent, is WidgetContent -> DockDropConfig(listOf(DockAction.Remove), fullDock = true)
        is AppContent -> DockDropConfig(if (canUninstall) listOf(DockAction.Remove, DockAction.Uninstall) else listOf(DockAction.Remove), fullDock = false)
        is ShortcutContent -> DockDropConfig(listOf(DockAction.Remove), fullDock = false)
    }
    is DragSource.Member -> DockDropConfig(if (canUninstall) listOf(DockAction.Remove, DockAction.Uninstall) else listOf(DockAction.Remove), fullDock = false)
    is DragSource.New -> DockDropConfig(if (source.content is AppContent && canUninstall) listOf(DockAction.Uninstall) else emptyList(), fullDock = false)
}

/** Resolve dock drop action from finger [pointer] in root px. */
internal fun dockActionAt(
    pointer: Offset,
    config: DockDropConfig,
    dockBounds: Rect?,
    removeBounds: Rect?,
    uninstallBounds: Rect?,
): DockAction? {
    if (!config.active) return null
    if (config.fullDock) return if (dockBounds?.contains(pointer) == true) DockAction.Remove else null
    fun hit(b: Rect?) = b != null && pointer.x in b.left..b.right && pointer.y in b.top..maxOf(b.bottom, dockBounds?.bottom ?: b.bottom)
    return when {
        DockAction.Remove in config.actions && hit(removeBounds) -> DockAction.Remove
        DockAction.Uninstall in config.actions && hit(uninstallBounds) -> DockAction.Uninstall
        else -> null
    }
}

@Composable
internal fun DockActionPills(
    actions: List<DockAction>,
    hovered: DockAction?,
    onBounds: (DockAction, Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(actions) {
        onDispose { onBounds(DockAction.Remove, null); onBounds(DockAction.Uninstall, null) }
    }
    Row(
        modifier.fillMaxWidth().height(SEARCH_BAR_HEIGHT),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val single = actions.size == 1
        for (action in actions) {
            DockActionPill(
                action = action,
                hovered = hovered == action,
                modifier = (if (single) Modifier.widthIn(min = 172.dp) else Modifier.weight(1f))
                    .height(SEARCH_BAR_HEIGHT)
                    .onGloballyPositioned { onBounds(action, it.boundsInRoot()) },
            )
        }
    }
}

@Composable
private fun DockActionPill(action: DockAction, hovered: Boolean, modifier: Modifier) {
    val c = MaterialTheme.colorScheme
    val destructive = action == DockAction.Uninstall
    val bg by animateColorAsState(
        when {
            hovered && destructive -> c.error
            hovered -> c.inverseSurface
            destructive -> c.errorContainer.copy(alpha = 0.55f)
            else -> c.surfaceContainerHigh
        },
        tween(140), label = "pillBg",
    )
    val fg by animateColorAsState(
        when {
            hovered && destructive -> c.onError
            hovered -> c.inverseOnSurface
            destructive -> c.onErrorContainer
            else -> c.onSurface
        },
        tween(140), label = "pillFg",
    )
    val border by animateColorAsState(
        if (hovered) bg else if (destructive) c.error.copy(alpha = 0.35f) else c.outlineVariant.copy(alpha = 0.7f),
        tween(140), label = "pillBorder",
    )
    val scale by animateFloatAsState(if (hovered) 1.04f else 1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium), label = "pillScale")
    Row(
        modifier
            .testTag(if (destructive) "dock-action-uninstall" else "dock-action-remove")
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape).background(bg).border(1.dp, border, CircleShape).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (destructive) MenuIcons.Delete else MenuIcons.Close, null, Modifier.size(18.dp), tint = fg)
        Text(stringResource(if (destructive) R.string.action_uninstall else R.string.action_remove), color = fg, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
internal fun DockFullRemoveZone(hovered: Boolean, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (hovered) c.inverseSurface else c.surfaceContainerHigh, tween(140), label = "fullDockBg")
    val fg by animateColorAsState(if (hovered) c.inverseOnSurface else c.onSurface, tween(140), label = "fullDockFg")
    val border by animateColorAsState(if (hovered) bg else c.outlineVariant.copy(alpha = 0.7f), tween(140), label = "fullDockBorder")
    val scale by animateFloatAsState(if (hovered) 1.02f else 1f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium), label = "fullDockScale")
    Box(
        modifier
            .fillMaxSize().padding(top = 6.dp, bottom = SEARCH_BAR_BOTTOM)
            .testTag("dock-action-full-remove")
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(24.dp)).background(bg).border(1.5.dp, border, RoundedCornerShape(24.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(MenuIcons.Close, null, Modifier.size(22.dp), tint = fg)
            Text(stringResource(R.string.action_remove), color = fg, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
internal fun RemovalUndoBar(visible: Boolean, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 2 },
        exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 2 },
        modifier = modifier,
    ) {
        val c = MaterialTheme.colorScheme
        Surface(shape = RoundedCornerShape(16.dp), color = c.inverseSurface, shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("removal-undo-bar")) {
            Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.item_removed), color = c.inverseOnSurface, fontSize = 14.sp)
                Text(
                    stringResource(R.string.action_undo),
                    color = c.inversePrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onUndo).padding(horizontal = 12.dp, vertical = 8.dp).testTag("removal-undo-button"),
                )
            }
        }
    }
}
