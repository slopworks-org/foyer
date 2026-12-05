# Foyer

Minimalist, open-source Android launcher with a vertical scrolling home screen and predictable fuzzy search.

[![Latest release](https://img.shields.io/github/v/release/slopworks-org/foyer?style=flat&label=Release)](https://github.com/slopworks-org/foyer/releases/latest)
[![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?style=flat&logo=android&logoColor=white)](#install)
[![Kotlin & Jetpack Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat&logo=kotlin&logoColor=white)](#build)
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

Foyer replaces paged Android home screens with one continuous vertical grid of apps, folders, shortcuts, and widgets — with a fixed dock, Material You dynamic colors (dark and light themes), and no ads, suggestions, or feeds.

App and shortcut search is deterministic: no history, no usage ranking, so the same query always puts the same app in the same spot. It tolerates typos, swapped keyboard layouts (`ntktuhfv` → Telegram), Cyrillic/Latin transliteration (`ютуб` → YouTube), and custom aliases.

No account, no analytics, and no tracking. The Google Play build has no network permission; the GitHub APK build only uses network access for optional, opt-in update checks against GitHub Releases. See the [privacy policy](PRIVACY.md).

## Install

Requires **Android 12 (API 31) or later**.

1. Download and install the APK from the [latest release](https://github.com/slopworks-org/foyer/releases/latest) (or see the [Google Play guide](docs/google-play.md) for Play App Bundle builds).
2. Open **Foyer** and tap **Set as default**.

## Build

```sh
./gradlew :app:installGithubRelease  # build & install GitHub APK locally (signed with your debug key)
./gradlew :app:installGithubDebug    # side-by-side dev build (org.slopworks.dev)
./gradlew :app:bundlePlayRelease     # build Google Play App Bundle (app-play-release.aab)
./gradlew check                      # lint and unit tests
```

## License

[AGPL-3.0-or-later](LICENSE)
