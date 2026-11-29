package app.foyer.ui

import androidx.compose.ui.geometry.Rect
import app.foyer.data.AppContent
import app.foyer.data.AppKey
import app.foyer.data.FolderContent
import app.foyer.data.HomeItem
import app.foyer.data.HomeLayout
import app.foyer.data.Icon
import app.foyer.data.ShortcutContent
import app.foyer.data.WidgetContent

/** Identifies a home item or folder member that owns a swipe-home return animation. */
sealed interface GestureTargetId {
    data class Item(val itemId: Long) : GestureTargetId
    data class FolderMember(val folderId: Long, val entryId: String) : GestureTargetId
}

/** Colors captured from the active theme so the floating icon surface matches Compose's [AppIcon]. */
data class ThemedIconPalette(
    val enabled: Boolean = false,
    val background: Int = 0,
    val foreground: Int = 0,
)

/** Resolved swipe-home destination in Compose root coordinates. */
data class GestureReturnTarget(
    val id: GestureTargetId,
    val bounds: Rect,
    /** Non-null for standalone app icons and large-folder members that cross-fade via a floating surface. */
    val icon: Icon?,
)

/** Snapshot of current Compose root bounds used to pick a visible swipe-home target. */
internal data class ReturnBounds(
    val appIcons: Map<Long, Rect>,
    val shortcutIcons: Map<Long, Rect>,
    val folderSurfaces: Map<Long, Rect>,
    val memberIcons: Map<Pair<Long, String>, Rect>,
    val widgets: Map<Long, Rect>,
    val feedViewportTop: Float,
    val feedViewportBottom: Float,
    val screenRect: Rect,
)

private const val ICON_VISIBLE_FRACTION = 0.75f
private const val WIDGET_VISIBLE_FRACTION = 0.5f

/**
 * Picks the visible home destination for a closing task identified by ([pkg], [cls], [userSerial]).
 *
 * Resolution order:
 * 1. [lastLaunched], if it still matches ([pkg], [userSerial]) and is currently visible.
 * 2. Visible standalone app icon matching exact ([pkg], [cls], [userSerial]) — dock before feed.
 * 3. Visible large-folder member matching exact ([pkg], [cls], [userSerial]).
 * 4. Visible standalone app icon matching ([pkg], [userSerial]) — dock before feed.
 * 5. Visible large-folder member matching ([pkg], [userSerial]).
 * 6. Visible compact folder containing the app (exact match first, then package + user).
 * 7. Visible pinned shortcut for ([pkg], [userSerial]).
 * 8. Visible widget whose provider package matches [pkg] and profile matches [userSerial].
 */
internal fun resolveGestureReturnTarget(
    pkg: String,
    cls: String?,
    userSerial: Long,
    layout: HomeLayout,
    bounds: ReturnBounds,
    lastLaunched: GestureTargetId? = null,
    widgetUserSerial: (Int) -> Long? = { null },
    iconForApp: (AppKey) -> Icon? = { null },
): GestureReturnTarget? {
    if (bounds.screenRect.isEmpty) return null

    fun visibleIcon(rect: Rect?, dock: Boolean): Rect? {
        val r = rect ?: return null
        if (r.width <= 0f || r.height <= 0f) return null
        if (dock) {
            return r.takeIf { bounds.screenRect.contains(it.center) }
        }
        // Reject icons heavily clipped at the top edge or tucked behind the dock.
        if (r.height < r.width * ICON_VISIBLE_FRACTION) return null
        val visTop = maxOf(r.top, bounds.feedViewportTop)
        val visBottom = minOf(r.bottom, bounds.feedViewportBottom)
        val visibleH = (visBottom - visTop).coerceAtLeast(0f)
        return r.takeIf { visibleH >= r.height * ICON_VISIBLE_FRACTION }
    }

    fun visibleWidget(rect: Rect?): Rect? {
        val r = rect ?: return null
        if (r.width <= 0f || r.height <= 0f) return null
        val visTop = maxOf(r.top, bounds.feedViewportTop)
        val visBottom = minOf(r.bottom, bounds.feedViewportBottom)
        val visibleH = (visBottom - visTop).coerceAtLeast(0f)
        if (visibleH < r.height * WIDGET_VISIBLE_FRACTION) return null
        return Rect(r.left, visTop, r.right, visBottom)
    }

    fun matchesExact(key: AppKey): Boolean =
        key.user == userSerial && key.pkg == pkg && cls != null && key.cls == cls

    fun matchesPkg(key: AppKey): Boolean =
        key.user == userSerial && key.pkg == pkg

    fun targetForLastLaunched(id: GestureTargetId): GestureReturnTarget? = when (id) {
        is GestureTargetId.Item -> {
            val item = layout.items.find { it.id == id.itemId } ?: return null
            when (val c = item.content) {
                is AppContent -> if (matchesPkg(c.app)) {
                    visibleIcon(bounds.appIcons[item.id], item.dock)?.let {
                        GestureReturnTarget(id, it, iconForApp(c.app))
                    }
                } else null
                is ShortcutContent -> if (c.pkg == pkg && c.user == userSerial) {
                    visibleIcon(bounds.shortcutIcons[item.id], item.dock)?.let {
                        GestureReturnTarget(id, it, icon = null)
                    }
                } else null
                else -> null
            }
        }
        is GestureTargetId.FolderMember -> {
            val item = layout.items.find { it.id == id.folderId } ?: return null
            val folder = item.content as? FolderContent ?: return null
            val entry = folder.entries.find { it.id == id.entryId } ?: return null
            if (!matchesPkg(entry.app)) return null
            if (folder.large) {
                visibleIcon(bounds.memberIcons[item.id to entry.id], item.dock)?.let {
                    GestureReturnTarget(id, it, iconForApp(entry.app))
                }
            } else {
                visibleIcon(bounds.folderSurfaces[item.id], item.dock)?.let {
                    GestureReturnTarget(GestureTargetId.Item(item.id), it, icon = null)
                }
            }
        }
    }

    if (lastLaunched != null) {
        targetForLastLaunched(lastLaunched)?.let { return it }
    }

    // Prefer dock items over feed items when both show the same app.
    val ordered = layout.dock + layout.feed

    fun findStandaloneApp(predicate: (AppKey) -> Boolean): GestureReturnTarget? {
        for (item in ordered) {
            val c = item.content as? AppContent ?: continue
            if (!predicate(c.app)) continue
            val rect = visibleIcon(bounds.appIcons[item.id], item.dock) ?: continue
            return GestureReturnTarget(GestureTargetId.Item(item.id), rect, iconForApp(c.app))
        }
        return null
    }

    fun findLargeFolderMember(predicate: (AppKey) -> Boolean): GestureReturnTarget? {
        for (item in ordered) {
            val folder = item.content as? FolderContent ?: continue
            if (!folder.large) continue
            for (entry in folder.entries) {
                if (!predicate(entry.app)) continue
                val rect = visibleIcon(bounds.memberIcons[item.id to entry.id], item.dock) ?: continue
                return GestureReturnTarget(GestureTargetId.FolderMember(item.id, entry.id), rect, iconForApp(entry.app))
            }
        }
        return null
    }

    fun findCompactFolder(predicate: (AppKey) -> Boolean): GestureReturnTarget? {
        for (item in ordered) {
            val folder = item.content as? FolderContent ?: continue
            if (folder.large) continue
            if (folder.entries.none { predicate(it.app) }) continue
            val rect = visibleIcon(bounds.folderSurfaces[item.id], item.dock) ?: continue
            return GestureReturnTarget(GestureTargetId.Item(item.id), rect, icon = null)
        }
        return null
    }

    fun findShortcut(): GestureReturnTarget? {
        for (item in ordered) {
            val c = item.content as? ShortcutContent ?: continue
            if (c.pkg != pkg || c.user != userSerial) continue
            val rect = visibleIcon(bounds.shortcutIcons[item.id], item.dock) ?: continue
            return GestureReturnTarget(GestureTargetId.Item(item.id), rect, icon = null)
        }
        return null
    }

    fun findWidget(): GestureReturnTarget? {
        for (item in layout.feed) {
            val c = item.content as? WidgetContent ?: continue
            val providerPkg = c.provider.substringBefore('/')
            if (providerPkg != pkg) continue
            val profileSerial = widgetUserSerial(c.widgetId)
            if (profileSerial != null && profileSerial != userSerial) continue
            val rect = visibleWidget(bounds.widgets[item.id]) ?: continue
            return GestureReturnTarget(GestureTargetId.Item(item.id), rect, icon = null)
        }
        return null
    }

    return findStandaloneApp(::matchesExact)
        ?: findLargeFolderMember(::matchesExact)
        ?: findStandaloneApp(::matchesPkg)
        ?: findLargeFolderMember(::matchesPkg)
        ?: findCompactFolder(::matchesExact)
        ?: findCompactFolder(::matchesPkg)
        ?: findShortcut()
        ?: findWidget()
}
