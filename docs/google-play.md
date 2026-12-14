# Google Play Release Guide

Foyer splits distribution into two product flavors (`distribution` dimension):

- **`play`** — Google Play bundle (`:app:bundlePlayRelease`). Excludes all self-update code, `INTERNET`, `POST_NOTIFICATIONS`, `WorkManager` (and its transitive `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE` permissions, `WorkManagerInitializer`, and WorkManager services/receivers), and GitHub APK strings.
- **`github`** — Direct GitHub APK (`:app:assembleGithubRelease`). Includes opt-in GitHub Releases update checking.

## 1. Play App Signing Key Choice

Google Play requires **Play App Signing** for new apps. Choose one of two setups before your first Play upload:

- **Option A — Export your existing release key via PEPK (same signing identity as GitHub):**
  Use Google Play Console's PEPK tool to export and upload the existing `FOYER_KEYSTORE` private key as the Play App Signing key. The same keystore can also serve as the upload key, but only after you upload it as the Play App Signing key. CI already falls back to `FOYER_KEYSTORE` when no separate Play secrets are set.
- **Option B — Let Google generate the Play App Signing key (separate upload key):**
  Let Play Console generate and manage the app signing key, and register a dedicated upload keystore (or reuse `FOYER_KEYSTORE` as the upload key). To use a separate upload keystore in CI, add these repository secrets:
  - `FOYER_PLAY_KEYSTORE_BASE64`
  - `FOYER_PLAY_KEYSTORE_PASSWORD`
  - `FOYER_PLAY_KEY_ALIAS`

  > Note: If Play signs with a Google-generated key that differs from the GitHub APK key, users cannot update between GitHub and Google Play builds in place without uninstalling first.

## 2. Building the Play App Bundle (`.aab`)

### Locally

```bash
./gradlew :app:bundlePlayRelease
```

Output: `app/build/outputs/bundle/playRelease/app-play-release.aab`.

Set `FOYER_KEYSTORE`, `FOYER_KEYSTORE_PASSWORD`, `FOYER_KEY_ALIAS`, and optionally `FOYER_KEY_PASSWORD` (defaults to `FOYER_KEYSTORE_PASSWORD`) so the bundle is release-signed rather than debug-signed.

### From GitHub Actions

Pushing a version tag (`v<versionName>`) runs [`.github/workflows/release.yml`](../.github/workflows/release.yml), which builds `foyer-<version>-play.aab` and uploads it as the `foyer-<version>-play` workflow artifact. Download it from the workflow run summary in the **Actions** tab.

## 3. Play Console Declarations

### `QUERY_ALL_PACKAGES`

In **App content → Sensitive permissions and APIs → Query all packages**:

- **Core functionality:** Android home screen launcher.
- **Justification:** Foyer is a home screen replacement (`HOME` / `DEFAULT` launcher intent filter). It uses `QUERY_ALL_PACKAGES` strictly on-device to enumerate every launchable app, app shortcut, and home-screen widget provider for the home grid, dock, folders, widget picker, and local fuzzy search. No package inventory leaves the device.
- **Demo video checklist:** Record a short screen capture on a device or emulator showing:
  1. Opening Foyer and tapping **Set as default** (selecting Foyer as the default home app).
  2. Launching apps from the home screen / dock.
  3. Opening search and finding an installed app.
  4. Opening the widget picker (`Widgets`), searching or picking a widget, and placing it on the home grid.

### `REQUEST_DELETE_PACKAGES`

- Used solely when the user long-presses an app and taps **Uninstall**, which opens Android's system uninstall confirmation dialog.

### Data Safety (`play` flavor)

- **Does your app collect or share any of the required user data types?** **No.**
- **Account creation:** None.
- **Network access:** None (`INTERNET` is not declared in `play`).
- **Privacy Policy URL:** Link to [`PRIVACY.md`](../PRIVACY.md) (e.g. `https://github.com/slopworks-org/foyer/blob/main/PRIVACY.md`).

## 4. Pre-Launch Report Notes

- **`StatusBarManager.expandNotificationsPanel` and `StatusBarManager.expandSettingsPanel`:** `StatusBar.expandNotifications` and `StatusBar.expandQuickSettings` (`app/src/main/kotlin/app/foyer/system/System.kt`) invoke `android.app.StatusBarManager.expandNotificationsPanel` and the 0-arg `android.app.StatusBarManager.expandSettingsPanel` via reflection using `EXPAND_STATUS_BAR` when the user pulls down on the home feed. Play Console's Pre-Launch Report may flag these as non-SDK interface warnings; Android does not provide a public API for launchers to open the notification shade or Quick Settings, and both calls are wrapped in `try`/`catch` (with `expandQuickSettings` falling back to `expandNotificationsPanel`) so they fail safely if restricted.
