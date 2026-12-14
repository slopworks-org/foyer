# Privacy Policy

**Foyer** is an open-source Android home launcher. It is built to stay strictly on your device.

## Data collection and sharing

- **No accounts, analytics, tracking, or ads.** Foyer does not create user accounts, collect usage statistics, embed analytics SDKs, or display advertising.
- **No personal or device data is collected or shared** with the developer or any third party, except when you opt in to the GitHub APK build's update check, which sends the installed Foyer version in the `User-Agent` header (`Foyer/<version>`) and exposes your IP address to GitHub (`api.github.com`). The Google Play build never makes network requests.
- **Local storage only.** Your home screen layout, folders, dock items, custom search aliases, and launcher preferences are stored locally on your device in `home.json` (`android:allowBackup="false"`). Search runs entirely on-device with no search history stored or transmitted.

## Permissions

- **`QUERY_ALL_PACKAGES`** — Used strictly on-device to list installed launchable apps, app shortcuts, and home-screen widget providers, and to power local app and widget search.
- **`REQUEST_DELETE_PACKAGES`** — Used only when you choose **Uninstall** from an item's long-press menu to launch Android's system uninstall dialog.
- **`EXPAND_STATUS_BAR`** — Used only when you pull down on the home feed to expand the system notification shade or Quick Settings / Control Center.

## Distribution differences (Google Play vs. GitHub)

- **Google Play build (`play` flavor):** Has **no network permission** (`INTERNET` is not requested), no background workers, and no update-check code. It never makes network connections.
- **GitHub APK build (`github` flavor):** Includes an optional, opt-in update check against the public GitHub Releases API (`api.github.com`) for `slopworks-org/foyer`. Update checks remain disabled unless you explicitly opt in, send `User-Agent: Foyer/<version>` (along with standard HTTPS connection metadata such as your IP address) to GitHub, and only fetch the latest release tag and APK download URL to notify you when a new version is available.

## Contact

For privacy questions or issues, open an issue in the repository: <https://github.com/slopworks-org/foyer/issues>.
