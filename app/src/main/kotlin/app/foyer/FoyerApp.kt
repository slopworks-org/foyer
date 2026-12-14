package app.foyer

import android.appwidget.AppWidgetProviderInfo
import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.UserManager
import android.provider.MediaStore
import android.util.Log
import app.foyer.data.FolderContent
import app.foyer.data.AppContent
import app.foyer.data.AppInfo
import app.foyer.data.AppRepository
import app.foyer.data.Edits
import app.foyer.data.HomeItem
import app.foyer.data.LayoutStore
import app.foyer.data.ShortcutContent
import app.foyer.data.WidgetContent
import app.foyer.data.collectProfileProviders
import app.foyer.data.isEligibleHomeWidget
import app.foyer.data.resolveWidgetLabels
import app.foyer.data.resolveWidgetProfiles
import app.foyer.search.ItemKind
import app.foyer.search.SearchIndex
import app.foyer.search.SearchItem
import app.foyer.system.FoyerWidgetHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FoyerApp : Application() {
    lateinit var graph: Graph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = Graph(this)
        app.foyer.updates.startUpdateChecks(this, graph)
    }
}

val Context.graph: Graph get() = (applicationContext as FoyerApp).graph

/** A home-screen widget as the picker sees it: found by its own name or its app's. */
class WidgetEntry(val key: String, val info: AppWidgetProviderInfo, val label: String, val appLabel: String, val userSerial: Long)

/** Search index plus a way back from a hit's key to the thing it stands for. */
class Searchable(
    val index: SearchIndex,
    val apps: Map<String, AppInfo>,
    val shortcuts: Map<String, app.foyer.data.ShortcutEntry>,
)

fun searchKey(app: AppInfo) = "a/${app.key}"

/** Process-wide singletons. A launcher is one screen; no DI framework needed. */
class Graph(private val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val apps = AppRepository(context, scope)
    val layout = LayoutStore(context, scope)
    val widgetHost = FoyerWidgetHost(context)
    val widgetManager: AppWidgetManager = AppWidgetManager.getInstance(context)

    /** Last measured feed cell size, used to size widgets that are added from outside the UI. */
    var cellSizePx: Pair<Float, Float> = context.resources.displayMetrics.let {
        val columns = layout.layout.value.columns
        val width = it.widthPixels * (1f - 2f * 0.028f) / columns.toFloat()
        width to width * (if (columns == 4) 1.11f else 1.43f)
    }

    private val aliases = layout.layout.map { it.aliases }.distinctUntilChanged()

    val searchable: StateFlow<Searchable> = combine(apps.apps, apps.shortcuts, aliases) { appList, shortcutList, aliasMap ->
        val items = ArrayList<SearchItem>(appList.size + shortcutList.size)
        val byKey = HashMap<String, AppInfo>()
        for (a in appList) {
            val k = searchKey(a)
            byKey[k] = a
            items += SearchItem(k, a.label, ItemKind.App, aliases = aliasMap[a.key.toString()].orEmpty())
        }
        val shortcutsByKey = HashMap<String, app.foyer.data.ShortcutEntry>()
        for (s in shortcutList) {
            if (s.label.isBlank()) continue
            shortcutsByKey[s.key] = s
            items += SearchItem(s.key, s.label, ItemKind.Shortcut, parentLabel = s.appLabel)
        }
        Searchable(SearchIndex(items), byKey, shortcutsByKey)
    }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, Searchable(SearchIndex(emptyList()), emptyMap(), emptyMap()))

    /** Every home-screen widget of every profile. Slow (loads labels): call off the main thread. */
    fun loadWidgets(appList: List<AppInfo> = apps.apps.value): List<WidgetEntry> {
        val pm = context.packageManager
        val userManager = context.getSystemService(UserManager::class.java)
        val launcherApps = context.getSystemService(LauncherApps::class.java)
        val myUser = Process.myUserHandle()
        val userManagerProfiles = runCatching { userManager?.userProfiles.orEmpty() }
            .onFailure { Log.w("Foyer", "userProfiles failed", it) }
            .getOrDefault(emptyList())
        val launcherAppsProfiles = runCatching { launcherApps?.profiles.orEmpty() }
            .onFailure { Log.w("Foyer", "launcherApps.profiles failed", it) }
            .getOrDefault(emptyList())
        val profiles = resolveWidgetProfiles(userManagerProfiles, launcherAppsProfiles, myUser)

        val appLabels = HashMap<Pair<String, Long>, String>(appList.size)
        val packagesBySerial = HashMap<Long, LinkedHashSet<String>>()
        for (app in appList) {
            appLabels.putIfAbsent(app.key.pkg to app.key.user, app.label)
            packagesBySerial.getOrPut(app.key.user) { LinkedHashSet() }.add(app.key.pkg)
        }

        val discoverWidgetPackages: () -> List<String> = {
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
            val receivers = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryBroadcastReceivers(intent, PackageManager.ResolveInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryBroadcastReceivers(intent, 0)
                }
            }
                .onFailure { Log.w("Foyer", "queryBroadcastReceivers failed", it) }
                .getOrNull()
                .orEmpty()
            receivers.mapNotNull { it.activityInfo?.packageName }.distinct()
        }

        val entries = ArrayList<WidgetEntry>()
        val seenKeys = HashSet<String>()
        for (user in profiles) {
            val serial = apps.serialOf(user)
            val providers = collectProfileProviders(
                user = user,
                myUser = myUser,
                queryForProfile = { u ->
                    runCatching { widgetManager.getInstalledProvidersForProfile(u) }
                        .onFailure { Log.w("Foyer", "getInstalledProvidersForProfile failed for $u", it) }
                        .getOrNull()
                },
                queryDefaultProviders = {
                    runCatching { widgetManager.installedProviders }
                        .onFailure { Log.w("Foyer", "installedProviders failed", it) }
                        .getOrNull()
                },
                profileOf = { it.profile },
                knownPackagesForUser = { packagesBySerial[serial]?.toList().orEmpty() },
                discoverWidgetPackages = discoverWidgetPackages,
                queryForPackage = { pkg, u ->
                    runCatching { widgetManager.getInstalledProvidersForPackage(pkg, u) }
                        .onFailure { Log.w("Foyer", "getInstalledProvidersForPackage failed for $pkg/$u", it) }
                        .getOrNull()
                },
                componentKey = { it.provider.flattenToString() },
                isEligible = { isEligibleHomeWidget(it.widgetCategory, it.widgetFeatures) },
            )
            for (info in providers) {
                val pkg = info.provider.packageName
                val key = "w/$serial/${info.provider.flattenToString()}"
                if (!seenKeys.add(key)) continue
                val labels = resolveWidgetLabels(
                    packageName = pkg,
                    knownAppLabel = appLabels[pkg to serial],
                    profileAppLabel = {
                        runCatching {
                            launcherApps?.getApplicationInfo(pkg, 0, user)?.let { pm.getApplicationLabel(it).toString() }
                        }.getOrNull()
                    },
                    fallbackAppLabel = {
                        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
                    },
                    widgetLabel = {
                        runCatching { info.loadLabel(pm) }.getOrNull()
                    },
                )
                entries += WidgetEntry(key, info, labels.label, labels.appLabel, serial)
            }
        }
        Log.d("Foyer", "Loaded ${entries.size} widgets across ${profiles.size} profiles")
        return entries
    }

    init {
        apps.onPackageRemoved = { pkg, user -> forgetPackage(pkg, user) }
        scope.launch { seedOnFirstRun() }
        scope.launch { syncPinnedShortcuts() }
        scope.launch {
            apps.loaded.first { it }
            apps.apps.collect {
                cleanupFolderProfiles()
            }
        }
    }

    /** Recheck persisted members after restart/resume, independently of the visible catalog. */
    fun cleanupFolderProfiles() {
        scope.launch {
            val keys = layout.layout.value.items.flatMap { (it.content as? FolderContent)?.apps.orEmpty() }
            val missing = apps.missingFolderApps(keys)
            layout.editChange { Edits.reconcileFolderAppsChange(it, missing) }
        }
    }

    private fun forgetPackage(pkg: String, user: Long) {
        layout.editChange { l ->
            l.items.mapNotNull { it.content as? WidgetContent }
                .filter { it.provider.startsWith("$pkg/") }
                .forEach { widgetHost.deleteAppWidgetId(it.widgetId) }
            Edits.forgetPackageChange(l, pkg, user)
        }
    }

    fun removeItem(item: HomeItem) {
        (item.content as? WidgetContent)?.let { widgetHost.deleteAppWidgetId(it.widgetId) }
        layout.edit { Edits.remove(it, item.id) }
    }

    /**
     * First run only: the usual four in the dock and an empty feed; the user brings in what
     * they want from search. After that, nothing is ever placed or moved without the user.
     */
    private suspend fun seedOnFirstRun() {
        if (layout.layout.value.seeded) return
        apps.loaded.first { it }
        val list = apps.apps.value
        if (layout.layout.value.seeded) return
        val pm = context.packageManager
        fun defaultPkg(intent: Intent) =
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        val dockPkgs = listOfNotNull(
            defaultPkg(Intent(Intent.ACTION_DIAL)),
            defaultPkg(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))),
            defaultPkg(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))),
            defaultPkg(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)),
        ).distinct()
        val personal = list.filter { !it.isWork }
        val dockApps = dockPkgs.mapNotNull { p -> personal.firstOrNull { it.key.pkg == p } }
        layout.edit { l0 ->
            var l = l0
            dockApps.forEachIndexed { i, a -> l = Edits.add(l, AppContent(a.key), x = i, y = 0, dock = true) }
            l.copy(seeded = true)
        }
    }

    /** Pinned shortcuts on the home screen must stay pinned with the system, or apps may drop them. */
    private suspend fun syncPinnedShortcuts() {
        val launcherApps = context.getSystemService(LauncherApps::class.java)
        var previous: Map<Pair<String, Long>, List<String>> = emptyMap()
        layout.layout
            .map { l -> l.items.mapNotNull { it.content as? ShortcutContent }.groupBy({ it.pkg to it.user }, { it.shortcutId }) }
            .distinctUntilChanged()
            .collect { current ->
                if (!apps.hasShortcutPermission) return@collect
                for (key in previous.keys + current.keys) {
                    val ids = current[key].orEmpty().distinct()
                    if (ids == previous[key].orEmpty().distinct()) continue
                    val user = apps.userOf(key.second) ?: continue
                    try {
                        launcherApps.pinShortcuts(key.first, ids, user)
                    } catch (e: Exception) {
                        Log.w("Foyer", "pinShortcuts failed for ${key.first}", e)
                    }
                }
                previous = current
            }
    }
}
