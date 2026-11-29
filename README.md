# Foyer

**An open-source Android launcher with a vertical scrolling home screen that stays where you put it.**

[![Latest release](https://img.shields.io/github/v/release/slopworks-org/foyer?style=flat&label=Release)](https://github.com/slopworks-org/foyer/releases/latest)
[![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?style=flat&logo=android&logoColor=white)](#install)
[![Kotlin & Jetpack Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat&logo=kotlin&logoColor=white)](#build-from-source)
[![License: AGPL-3.0](https://img.shields.io/github/license/slopworks-org/foyer?style=flat)](LICENSE)

<table>
  <tr>
    <td width="25%"><img src="docs/screenshots/feed.gif" width="100%" alt="Foyer Android launcher vertical scrolling home screen with widgets, dark theme, and folders"></td>
    <td width="25%"><img src="docs/screenshots/search.jpg" width="100%" alt="Foyer typo-tolerant fuzzy app search finding YouTube for the query youtbe"></td>
    <td width="25%"><img src="docs/screenshots/menu.jpg" width="100%" alt="Long-press context menu on Clock showing app shortcuts and expandable actions"></td>
    <td width="25%"><img src="docs/screenshots/widgets.jpg" width="100%" alt="Foyer widget picker grouped by app with built-in search in dark theme"></td>
  </tr>
  <tr>
    <td align="center">Scrolling feed</td>
    <td align="center">Search with a typo</td>
    <td align="center">Shortcuts</td>
    <td align="center">Widgets</td>
  </tr>
</table>

Foyer replaces multi-page Android home screens with one continuous vertical feed of apps, folders, shortcuts, and widgets — paired with a fixed bottom dock and an instant, deterministic fuzzy search.

## Features

- **One vertical scrolling home screen** — Scroll up and down like a web page instead of swiping across pages. Choose between a 5-column (default) or 4-column grid.
- **Spatial layout that never moves** — Every app, folder, shortcut, and widget owns explicit cells. Removing or uninstalling an item never shifts your layout, and Foyer never auto-sorts, suggests apps, or injects feeds.
- **Small and large folders** — Drag one app onto another to group them. Keep compact 1×1 folders with an inline-editable title, or expand them into 2×2 large folders that launch up to nine apps directly.
- **Instant, typo-tolerant fuzzy search** — Pull up the dock or tap the search bar to search apps and app shortcuts keyboard-first. Forgives typos, swapped keyboard layouts (`ntktuhfv` → Telegram), Cyrillic/Latin transliteration (`ютуб` → YouTube), initials (`ytm` → YouTube Music), and custom aliases.
- **Widgets and app shortcuts** — Add and resize home screen widgets from a searchable widget picker, pin app shortcuts from any app's long-press menu, and accept pinned shortcuts from other apps.
- **Material You & native Android feel** — Dynamic colors pulled from your wallpaper in dark and light themes, optional monochrome themed icons and app labels, live dynamic Clock and Calendar icons, predictive back transitions, swipe-to-home return animations, and work profile support.
- **Private by default** — No account, no ads, no analytics, and no tracking. Network access is used solely for optional, opt-in GitHub release update checks.

## Install

Foyer requires **Android 12 (API 31) or later**.

1. Download the APK from the [latest GitHub release](https://github.com/slopworks-org/foyer/releases/latest) and install it.
2. Open **Settings → Apps → Default apps → Home app** and select **Foyer** (or tap **Set as default** in Foyer's settings).

Setting Foyer as the default home app is required by Android for app shortcuts and gesture navigation return animations. Optional daily update checks against GitHub Releases can be enabled or disabled anytime in **Settings → Updates**.

## Gestures & tips

<details>
<summary>Navigation, search, moving, resizing, and folders</summary>

### Navigation & search
- **Open notifications:** Pull down at the top of the home feed.
- **Open search:** Pull up the dock, pull up at the bottom of the feed, or tap the search bar.
- **Launch first match:** Press **Enter** (or tap the go button). **Search the web** only runs when tapped explicitly.
- **Add widgets or open settings:** Long-press any empty cell on the home screen.

### Items, shortcuts & widgets
- **Shortcuts & actions:** Long-press an app to see its shortcuts (`+` pins a shortcut to home) and expand **Actions** for aliases, app info, remove, or uninstall.
- **Move items:** Long-press an app, folder, shortcut, or widget and drag it to any cell or dock slot; neighbors smoothly displace if needed.
- **Remove or uninstall quickly:** Drag an item down onto the dock's **Remove** or **Uninstall** drop zones.
- **Resize widgets:** Long-press a widget, release, and drag the handles on its frame.

### Folders
- **Create a folder:** Drag an app onto the center of another desktop app and release (dropping outside the center swaps their positions instead).
- **Add & rearrange:** Drag apps from search or the home screen onto a folder, or hold over a small folder to open it and insert at a specific spot. Long-press any member inside a folder to reorder it, move it to another folder, drag it out to home or the dock, or remove that copy.
- **Rename:** Tap a small folder to open its grid, then tap the title below the icons to rename it (leave it blank to hide the label on home).
- **Enlarge or shrink:** Long-press a folder's background and choose **Enlarge folder** (2×2 grid with up to 9 fixed direct-launch slots, requiring free adjacent cells) or **Shrink folder** (requires at least 2 apps).

</details>

## How search works

<details>
<summary>Deterministic ranking, layout swap, transliteration, and aliases</summary>

The search engine lives in the pure-JVM [`search/`](search/) module with zero Android dependencies. It keeps no search history and no usage statistics, so the same query always produces the exact same order.

1. **Ranking priority:** Label prefix → word prefix → initials (`ytm` → YouTube Music) → fuzzy prefix (weighted Damerau-Levenshtein where neighboring keyboard keys cost less) → substring.
2. **Multilingual & keyboard-aware:** Every query is also matched with the keyboard layout swapped (`ntktuhfv` → Telegram) and transliterated between Cyrillic and Latin (`ютуб` ↔ YouTube, `gosuslugi` ↔ Госуслуги).
3. **Shortcuts & widgets:** App shortcuts are indexed alongside their parent app (`tg мама`), and the widget picker runs on the same search index.
4. **Custom aliases:** Long-press any app → **Actions → Aliases** to add comma-separated nicknames that match just like the app's real name.

</details>

## Build from source

<details>
<summary>Gradle tasks and build variants</summary>

Requires JDK 21 and the Android SDK (compile/target SDK 37).

```sh
./gradlew check                 # lint and unit tests for all modules
./gradlew :search:test          # pure-JVM search engine tests
./gradlew :app:installDebug     # install dev build alongside release
./gradlew :app:installRelease   # build & install release signed with your debug key
```

A locally built release APK is signed with your local debug keystore and cannot update an official GitHub release build in place.

**Application IDs by variant:**
- `release` (`org.slopworks.foyer`) — official release installation.
- `debug` (`org.slopworks.dev`) — side-by-side development build.
- `uiTest` (`org.slopworks.test`, instrumentation `org.slopworks.uitests`) — isolated build used by `./gradlew connectedAndroidTest` so tests never touch your release or dev layout.

</details>

## License

Foyer is free software licensed under the [GNU Affero General Public License v3.0 or later](LICENSE).
