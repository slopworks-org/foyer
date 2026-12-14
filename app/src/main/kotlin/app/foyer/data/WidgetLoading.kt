package app.foyer.data

import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo

const val PERMISSION_GET_INSTALLED_APPS = "com.android.permission.GET_INSTALLED_APPS"

/** Returns distinct profiles, ensuring [myUser] is always present even if system APIs return empty. */
fun <U> resolveWidgetProfiles(
    userManagerProfiles: List<U>,
    launcherAppsProfiles: List<U>,
    myUser: U,
): List<U> = (userManagerProfiles + launcherAppsProfiles + myUser).distinct()

/**
 * Multi-stage provider query for [user]: profile query first, then primary-user default list,
 * then per-package queries so a restricted or failing bulk query never leaves the picker empty.
 */
fun <P, U> collectProfileProviders(
    user: U,
    myUser: U,
    queryForProfile: (U) -> List<P>?,
    queryDefaultProviders: () -> List<P>?,
    profileOf: (P) -> U?,
    knownPackagesForUser: (U) -> List<String>,
    discoverWidgetPackages: () -> List<String>,
    queryForPackage: (String, U) -> List<P>?,
    componentKey: (P) -> String,
    isEligible: (P) -> Boolean = { true },
): List<P> {
    var providers = queryForProfile(user)
        ?.filter(isEligible)
        ?.takeIf { it.isNotEmpty() }

    if (providers == null && user == myUser) {
        providers = queryDefaultProviders()
            ?.filter { provider ->
                val profile = profileOf(provider)
                (profile == null || profile == user) && isEligible(provider)
            }
            ?.takeIf { it.isNotEmpty() }
    }

    if (providers == null) {
        val packages = buildList {
            addAll(knownPackagesForUser(user))
            if (user == myUser) addAll(discoverWidgetPackages())
        }.distinct()
        providers = buildList {
            for (pkg in packages) {
                queryForPackage(pkg, user)?.filterTo(this, isEligible)
            }
        }
    }

    if (providers.isEmpty()) return emptyList()
    val seen = HashSet<String>(providers.size)
    return providers.filter { seen.add(componentKey(it)) }
}

/** Accepts home-screen widgets and OEM providers with category 0 unless hidden from the picker. */
fun isEligibleHomeWidget(widgetCategory: Int, widgetFeatures: Int): Boolean {
    if ((widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER) != 0) return false
    return widgetCategory == 0 || (widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) != 0
}

data class WidgetLabels(val label: String, val appLabel: String)

private fun String?.trimmedOrNull(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

/** Resolves widget and app labels lazily without dropping widgets when package lookup fails. */
fun resolveWidgetLabels(
    packageName: String,
    knownAppLabel: String?,
    profileAppLabel: () -> String?,
    fallbackAppLabel: () -> String?,
    widgetLabel: () -> String?,
): WidgetLabels {
    val resolvedWidgetLabel = widgetLabel().trimmedOrNull()
    val appLabel = knownAppLabel.trimmedOrNull()
        ?: profileAppLabel().trimmedOrNull()
        ?: fallbackAppLabel().trimmedOrNull()
        ?: resolvedWidgetLabel
        ?: packageName
    return WidgetLabels(
        label = resolvedWidgetLabel ?: appLabel,
        appLabel = appLabel,
    )
}

fun shouldOfferGetInstalledAppsPermission(
    isDefined: Boolean,
    isDangerous: Boolean,
    isGranted: Boolean,
): Boolean = isDefined && isDangerous && !isGranted

/** True on ROMs (such as HyperOS / MIUI) that gate installed-app visibility behind a runtime permission. */
fun needsGetInstalledAppsPermission(context: Context): Boolean {
    val info = runCatching {
        context.packageManager.getPermissionInfo(PERMISSION_GET_INSTALLED_APPS, 0)
    }.getOrNull() ?: return false
    if (info.protection != PermissionInfo.PROTECTION_DANGEROUS) return false
    val isGranted = context.checkSelfPermission(PERMISSION_GET_INSTALLED_APPS) == PackageManager.PERMISSION_GRANTED
    return shouldOfferGetInstalledAppsPermission(isDefined = true, isDangerous = true, isGranted = isGranted)
}
