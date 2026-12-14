package app.foyer.data

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class HomeLayoutTest {
    private val json = Json { classDiscriminator = "type"; ignoreUnknownKeys = true }
    private fun app(n: Int, user: Long = 0) = AppKey("pkg$n", "Activity", user)
    private fun layout(folder: FolderContent = FolderContent(listOf(app(9), app(8)))) = Edits.add(HomeLayout(), folder, 0, 0)

    @Test fun restartReconciliationPreservesUnknownAndUsesProfileIdentity() {
        val absent = app(1)
        val otherProfile = app(1, 10)
        val unavailable = app(2)
        val failed = app(3)
        val installedWithoutActivity = app(4)
        val keys = listOf(absent, otherProfile, unavailable, failed, installedWithoutActivity)
        val missing = missingFolderApps(keys) {
            when (it) {
                absent -> PackagePresence.Missing
                unavailable -> PackagePresence.Unknown // locked, quiet, updating or unavailable
                failed -> error("Package API failed")
                else -> PackagePresence.Present // disabled apps still have package identity
            }
        }
        val result = Edits.reconcileFolderApps(layout(FolderContent(keys)), missing)
        assertEquals(keys - absent, (result.items.single().content as FolderContent).apps)
    }

    @Test fun oldLayoutDecodesWithoutFolders() {
        val old = """{"items":[{"id":7,"content":{"type":"app","app":{"pkg":"pkg1","cls":"Activity","user":0}},"x":2,"y":3}],"nextId":8}"""
        val decoded = json.decodeFromString<HomeLayout>(old)
        assertEquals(AppContent(app(1)), decoded.items.single().content)
        assertEquals(7L, decoded.items.single().id)
        assertEquals(8L, decoded.nextId)
    }

    @Test fun roundTripRetainsOrderNameModeAndCells() {
        val original = Edits.add(HomeLayout(), FolderContent(listOf(app(3), app(1, 10)), true, "Tools"), 2, 4)
        assertEquals(original, json.decodeFromString<HomeLayout>(json.encodeToString(HomeLayout.serializer(), original)))
        assertEquals(2, original.items.single().w)
        assertEquals(2, original.items.single().h)
    }

    @Test fun capacityAndIdentityFailuresAreAtomic() {
        val small = layout(FolderContent((1..10).map { app(it) }))
        assertSame(small, Edits.folder(small, 1, (small.items.single().content as FolderContent).copy(large = true)))
        val entry = FolderEntry(app(1))
        assertSame(small, Edits.folder(small, 1, FolderContent(entries = listOf(entry, entry))))
        assertTrue(Edits.add(HomeLayout(), FolderContent((1..10).map { app(it) }, true), 0, 0).items.isEmpty())
    }

    @Test fun expansionDoesNotMoveOrOverwriteNeighbors() {
        val occupied = Edits.add(layout(), AppContent(app(1)), 1, 1)
        assertSame(occupied, Edits.folder(occupied, 1, FolderContent(listOf(app(9), app(8)), large = true)))
        val free = Edits.remove(occupied, 2)
        val expanded = Edits.folder(free, 1, FolderContent(listOf(app(9), app(8)), large = true))
        assertEquals(free.items.single().id, expanded.items.single().id)
        assertEquals(2, expanded.items.single().w)
        assertSame(expanded, Edits.move(expanded, 1, 4, 0, false))
        val edge = Edits.add(HomeLayout(), FolderContent(listOf(app(9), app(8))), 4, 0)
        assertSame(edge, Edits.folder(edge, 1, FolderContent(listOf(app(9), app(8)), large = true)))
    }

    @Test fun membershipOrderingAndEmptyTitleAreExplicit() {
        val start = layout(FolderContent(listOf(app(1), app(2)), name = "Tools"))
        val edited = Edits.folder(start, 1, FolderContent(listOf(app(2), app(3), app(1)), name = ""))
        assertEquals(listOf(app(2), app(3), app(1)), (edited.items.single().content as FolderContent).apps)
        val empty = Edits.folder(edited, 1, FolderContent())
        assertEquals(FolderContent(), empty.items.single().content)
        assertEquals(edited.nextId, empty.nextId)
    }

    @Test fun foldersCannotEnterDockThroughAnyEdit() {
        val start = layout()
        assertSame(start, Edits.move(start, 1, 0, 0, true))
        assertSame(start, Edits.add(start, FolderContent(), 1, 0, dock = true))
        val dock = Edits.add(start, AppContent(app(1)), 2, 0, dock = true)
        assertSame(dock, Edits.swap(dock, dock.items[0], dock.items[1]))
        assertSame(start, Edits.resize(start, 1, 0, 0, 2, 2))
        val large = layout(FolderContent(listOf(app(9), app(8)), large = true))
        assertSame(large, Edits.move(large, 1, 0, 0, true))
        assertSame(large, Edits.add(large, FolderContent(listOf(app(9), app(8)), large = true), 2, 0, dock = true))
        val withDock = Edits.add(large, AppContent(app(1)), 2, 0, dock = true)
        assertSame(withDock, Edits.swap(withDock, withDock.items[0], withDock.items[1]))
    }

    @Test fun uninstallAndProfileCleanupPreserveFolderAndOtherProfiles() {
        val start = layout(FolderContent(listOf(app(1), app(1, 10), app(2)), name = "Tools"))
        val cleaned = Edits.forgetPackage(start, "pkg1", 0)
        assertEquals(listOf(app(1, 10), app(2)), (cleaned.items.single().content as FolderContent).apps)
        val profile = Edits.forgetProfiles(cleaned, setOf(10))
        assertEquals(AppContent(app(2)), profile.items.single().content)
        assertEquals(start.items.single().id, profile.items.single().id)
        val empty = Edits.forgetPackage(profile, "pkg2", 0)
        assertTrue(empty.items.isEmpty())

    }

    @Test fun settingsPreserveUpdateChecksAcrossFlavors() {
        assertNull(json.decodeFromString<HomeLayout>("{}").settings.updateChecks)
        for (answer in listOf(false, true)) {
            val raw = """{"settings":{"updateChecks":$answer}}"""
            val decoded = json.decodeFromString<HomeLayout>(raw)
            assertEquals(answer, decoded.settings.updateChecks)
            val reencoded = json.encodeToString(HomeLayout.serializer(), decoded)
            assertEquals(answer, json.decodeFromString<HomeLayout>(reencoded).settings.updateChecks)
        }
    }

    @Test fun settingsPreserveEnterWebSearchAndDefaultToNullWhenMissing() {
        assertNull(HomeLayout().settings.enterWebSearch)
        assertNull(json.decodeFromString<HomeLayout>("{}").settings.enterWebSearch)
        assertNull(json.decodeFromString<HomeLayout>("""{"settings":{"columns":4}}""").settings.enterWebSearch)
        for (answer in listOf(false, true)) {
            val raw = """{"settings":{"enterWebSearch":$answer}}"""
            val decoded = json.decodeFromString<HomeLayout>(raw)
            assertEquals(answer, decoded.settings.enterWebSearch)
            val reencoded = json.encodeToString(HomeLayout.serializer(), decoded)
            assertEquals(answer, json.decodeFromString<HomeLayout>(reencoded).settings.enterWebSearch)
        }
    }

    @Test fun settingsSplitShadeDefaultsOmitDefaultsAndRoundTrip() {
        val encodeNoDefaults = Json { classDiscriminator = "type"; ignoreUnknownKeys = true; encodeDefaults = false }
        val defaults = HomeLayout().settings
        assertFalse(defaults.splitShade)
        assertFalse(defaults.swapSplitShade)

        val decodedEmpty = json.decodeFromString<HomeLayout>("{}").settings
        assertFalse(decodedEmpty.splitShade)
        assertFalse(decodedEmpty.swapSplitShade)

        val defaultEncoded = encodeNoDefaults.encodeToString(HomeLayout.serializer(), HomeLayout())
        assertFalse(defaultEncoded.contains("splitShade"))
        assertFalse(defaultEncoded.contains("swapSplitShade"))

        for (split in listOf(false, true)) {
            for (swap in listOf(false, true)) {
                val original = HomeLayout(settings = Settings(splitShade = split, swapSplitShade = swap))
                val encoded = encodeNoDefaults.encodeToString(HomeLayout.serializer(), original)
                val decoded = json.decodeFromString<HomeLayout>(encoded)
                assertEquals(split, decoded.settings.splitShade)
                assertEquals(swap, decoded.settings.swapSplitShade)
            }
        }
    }
}
