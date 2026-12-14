package app.foyer.data

import android.appwidget.AppWidgetProviderInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLoadingTest {
    private data class FakeProvider(
        val component: String,
        val profile: Int?,
        val category: Int = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN,
        val features: Int = 0,
    )

    @Test fun resolveWidgetProfilesPreservesOrderDeduplicatesAndGuaranteesMyUser() {
        assertEquals(listOf(0), resolveWidgetProfiles(emptyList(), emptyList(), 0))
        assertEquals(listOf(0, 10, 11), resolveWidgetProfiles(listOf(0, 10), listOf(10, 11, 0), 0))
        assertEquals(listOf(10, 0), resolveWidgetProfiles(listOf(10), emptyList(), 0))
    }

    @Test fun collectProfileProvidersUsesFastPathWhenNonEmptyAndDeduplicates() {
        var defaultCalls = 0
        var discoverCalls = 0
        var pkgCalls = 0
        val result = collectProfileProviders(
            user = 0,
            myUser = 0,
            queryForProfile = {
                listOf(
                    FakeProvider("pkg.a/.One", 0),
                    FakeProvider("pkg.a/.One", 0),
                    FakeProvider("pkg.b/.Two", 0),
                )
            },
            queryDefaultProviders = {
                defaultCalls++
                emptyList()
            },
            profileOf = { it.profile },
            knownPackagesForUser = { listOf("pkg.a") },
            discoverWidgetPackages = {
                discoverCalls++
                listOf("pkg.c")
            },
            queryForPackage = { _, _ ->
                pkgCalls++
                emptyList()
            },
            componentKey = { it.component },
        )

        assertEquals(listOf("pkg.a/.One", "pkg.b/.Two"), result.map { it.component })
        assertEquals(0, defaultCalls)
        assertEquals(0, discoverCalls)
        assertEquals(0, pkgCalls)
    }

    @Test fun collectProfileProvidersFallsBackToDefaultProvidersForMyUserAndFiltersProfiles() {
        var discoverCalls = 0
        val result = collectProfileProviders(
            user = 0,
            myUser = 0,
            queryForProfile = { emptyList() },
            queryDefaultProviders = {
                listOf(
                    FakeProvider("pkg.a/.Primary", 0),
                    FakeProvider("pkg.b/.Work", 10),
                    FakeProvider("pkg.c/.NullProfile", null),
                    FakeProvider("pkg.a/.Primary", 0),
                )
            },
            profileOf = { it.profile },
            knownPackagesForUser = { emptyList() },
            discoverWidgetPackages = {
                discoverCalls++
                emptyList()
            },
            queryForPackage = { _, _ -> emptyList() },
            componentKey = { it.component },
        )

        assertEquals(listOf("pkg.a/.Primary", "pkg.c/.NullProfile"), result.map { it.component })
        assertEquals(0, discoverCalls)
    }

    @Test fun collectProfileProvidersFallsBackPerPackageWithWidgetOnlyPackagesAndNullPackageResults() {
        val queriedPackages = mutableListOf<String>()
        val result = collectProfileProviders(
            user = 0,
            myUser = 0,
            queryForProfile = { null },
            queryDefaultProviders = { listOf(FakeProvider("pkg.work/.Only", 10)) },
            profileOf = { it.profile },
            knownPackagesForUser = { listOf("pkg.app", "pkg.broken") },
            discoverWidgetPackages = { listOf("pkg.widgetonly", "pkg.app") },
            queryForPackage = { pkg, _ ->
                queriedPackages += pkg
                when (pkg) {
                    "pkg.app" -> listOf(FakeProvider("pkg.app/.W1", 0))
                    "pkg.broken" -> null
                    "pkg.widgetonly" -> listOf(
                        FakeProvider("pkg.widgetonly/.W2", 0),
                        FakeProvider("pkg.app/.W1", 0),
                    )
                    else -> emptyList()
                }
            },
            componentKey = { it.component },
        )

        assertEquals(listOf("pkg.app", "pkg.broken", "pkg.widgetonly"), queriedPackages)
        assertEquals(listOf("pkg.app/.W1", "pkg.widgetonly/.W2"), result.map { it.component })
    }

    @Test fun collectProfileProvidersSecondaryProfileSkipsDefaultAndDiscoveryQueries() {
        var defaultCalls = 0
        var discoverCalls = 0
        val queried = mutableListOf<Pair<String, Int>>()
        val result = collectProfileProviders(
            user = 10,
            myUser = 0,
            queryForProfile = { emptyList() },
            queryDefaultProviders = {
                defaultCalls++
                listOf(FakeProvider("pkg.a/.Work", 10))
            },
            profileOf = { it.profile },
            knownPackagesForUser = { user -> if (user == 10) listOf("pkg.work") else emptyList() },
            discoverWidgetPackages = {
                discoverCalls++
                listOf("pkg.personalonly")
            },
            queryForPackage = { pkg, user ->
                queried += pkg to user
                listOf(FakeProvider("$pkg/.WorkWidget", user))
            },
            componentKey = { it.component },
        )

        assertEquals(0, defaultCalls)
        assertEquals(0, discoverCalls)
        assertEquals(listOf("pkg.work" to 10), queried)
        assertEquals(listOf("pkg.work/.WorkWidget"), result.map { it.component })
    }

    @Test fun collectProfileProvidersFallsThroughWhenEarlierStagesContainOnlyIneligibleWidgets() {
        val home = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN
        val keyguard = AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD
        val hide = AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER

        val fromDefault = collectProfileProviders(
            user = 0,
            myUser = 0,
            queryForProfile = {
                listOf(
                    FakeProvider("pkg.hidden/.W", 0, category = home, features = hide),
                    FakeProvider("pkg.keyguard/.W", 0, category = keyguard, features = 0),
                )
            },
            queryDefaultProviders = {
                listOf(
                    FakeProvider("pkg.default/.Hidden", 0, category = home, features = hide),
                    FakeProvider("pkg.default/.Eligible", 0, category = home, features = 0),
                )
            },
            profileOf = { it.profile },
            knownPackagesForUser = { emptyList() },
            discoverWidgetPackages = { emptyList() },
            queryForPackage = { _, _ -> emptyList() },
            componentKey = { it.component },
            isEligible = { isEligibleHomeWidget(it.category, it.features) },
        )
        assertEquals(listOf("pkg.default/.Eligible"), fromDefault.map { it.component })

        val fromPackage = collectProfileProviders(
            user = 0,
            myUser = 0,
            queryForProfile = {
                listOf(FakeProvider("pkg.hidden/.W", 0, category = home, features = hide))
            },
            queryDefaultProviders = {
                listOf(FakeProvider("pkg.keyguard/.W", 0, category = keyguard, features = 0))
            },
            profileOf = { it.profile },
            knownPackagesForUser = { listOf("pkg.app") },
            discoverWidgetPackages = { emptyList() },
            queryForPackage = { _, _ ->
                listOf(
                    FakeProvider("pkg.app/.Ineligible", 0, category = keyguard, features = 0),
                    FakeProvider("pkg.app/.Eligible", 0, category = 0, features = 0),
                )
            },
            componentKey = { it.component },
            isEligible = { isEligibleHomeWidget(it.category, it.features) },
        )
        assertEquals(listOf("pkg.app/.Eligible"), fromPackage.map { it.component })
    }

    @Test fun isEligibleHomeWidgetFiltersCategoriesAndHideFeature() {
        val home = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN
        val keyguard = AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD
        val searchbox = AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX
        val hide = AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER

        assertTrue(isEligibleHomeWidget(home, 0))
        assertTrue(isEligibleHomeWidget(0, 0))
        assertTrue(isEligibleHomeWidget(home or keyguard, 0))
        assertFalse(isEligibleHomeWidget(keyguard, 0))
        assertFalse(isEligibleHomeWidget(searchbox, 0))
        assertFalse(isEligibleHomeWidget(keyguard or searchbox, 0))
        assertFalse(isEligibleHomeWidget(home, hide))
        assertFalse(isEligibleHomeWidget(0, hide))
    }

    @Test fun resolveWidgetLabelsFollowsFallbackOrderLazilyAndNeverDropsWidgets() {
        var profileCalls = 0
        var fallbackCalls = 0
        var widgetCalls = 0
        val fromKnown = resolveWidgetLabels(
            packageName = "pkg.known",
            knownAppLabel = "  Clock  ",
            profileAppLabel = { profileCalls++; "Profile Clock" },
            fallbackAppLabel = { fallbackCalls++; "Fallback Clock" },
            widgetLabel = { widgetCalls++; "  Analog  " },
        )
        assertEquals(WidgetLabels(label = "Analog", appLabel = "Clock"), fromKnown)
        assertEquals(0, profileCalls)
        assertEquals(0, fallbackCalls)
        assertEquals(1, widgetCalls)

        fallbackCalls = 0
        val fromProfile = resolveWidgetLabels(
            packageName = "pkg.profile",
            knownAppLabel = "  ",
            profileAppLabel = { "  Work Notes  " },
            fallbackAppLabel = { fallbackCalls++; "Fallback Notes" },
            widgetLabel = { null },
        )
        assertEquals(WidgetLabels(label = "Work Notes", appLabel = "Work Notes"), fromProfile)
        assertEquals(0, fallbackCalls)

        val fromFallback = resolveWidgetLabels(
            packageName = "pkg.fallback",
            knownAppLabel = null,
            profileAppLabel = { "" },
            fallbackAppLabel = { "Weather" },
            widgetLabel = { "Forecast" },
        )
        assertEquals(WidgetLabels(label = "Forecast", appLabel = "Weather"), fromFallback)

        var widgetOnlyCalls = 0
        val fromWidgetLabel = resolveWidgetLabels(
            packageName = "pkg.widgetonly",
            knownAppLabel = null,
            profileAppLabel = { null },
            fallbackAppLabel = { null },
            widgetLabel = { widgetOnlyCalls++; "Mi Weather" },
        )
        assertEquals(WidgetLabels(label = "Mi Weather", appLabel = "Mi Weather"), fromWidgetLabel)
        assertEquals(1, widgetOnlyCalls)

        val fromPackage = resolveWidgetLabels(
            packageName = "pkg.bare",
            knownAppLabel = null,
            profileAppLabel = { null },
            fallbackAppLabel = { "  " },
            widgetLabel = { "" },
        )
        assertEquals(WidgetLabels(label = "pkg.bare", appLabel = "pkg.bare"), fromPackage)
    }

    @Test fun shouldOfferGetInstalledAppsPermissionRequiresDefinedDangerousAndNotGranted() {
        assertTrue(shouldOfferGetInstalledAppsPermission(isDefined = true, isDangerous = true, isGranted = false))
        assertFalse(shouldOfferGetInstalledAppsPermission(isDefined = true, isDangerous = true, isGranted = true))
        assertFalse(shouldOfferGetInstalledAppsPermission(isDefined = true, isDangerous = false, isGranted = false))
        assertFalse(shouldOfferGetInstalledAppsPermission(isDefined = false, isDangerous = true, isGranted = false))
        assertFalse(shouldOfferGetInstalledAppsPermission(isDefined = false, isDangerous = false, isGranted = false))
    }
}
