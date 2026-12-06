## Project

Foyer is a personal Android home launcher: one vertical feed of apps,
shortcuts and widgets that stays where you put it, a fixed dock, and a fuzzy
app search. Kotlin, Jetpack Compose, Android 12+ (API 31). See `README.md`
for what it does; this file covers how to work on it.

### Commands

```bash
./gradlew check                      # lint + unit tests for every module; the gate
./gradlew :search:test               # search engine tests only
./gradlew :app:assembleGithubDebug   # app/build/outputs/apk/github/debug/app-github-debug.apk
./gradlew :app:installGithubDebug    # install dev; select the device with ANDROID_SERIAL
./gradlew :app:bundlePlayRelease     # app/build/outputs/bundle/playRelease/app-play-release.aab
```

`lefthook install` sets up a pre-commit hook that runs `./gradlew check`
(`lefthook.yml`). `LEFTHOOK=0 git commit` skips it once.

### Build variants for agents

- Use the `debug` build (`org.slopworks.dev`) for all manual device interaction.
  Requests to install, try, or test Foyer mean this dev build. Select one device
  with `ANDROID_SERIAL` for Gradle installs and `adb -s <serial>` for ADB commands.
- Release (`org.slopworks.foyer`) is off-limits to agents. Never install, launch,
  stop, uninstall, clear its data, or otherwise interact with it. Permission to
  install or test Foyer does not authorize using release.
- Use `uiTest` (`org.slopworks.test`, instrumentation `org.slopworks.uitests`)
  exclusively for automated instrumentation tests. This is the only exception to
  the dev-only device rule; never use it for manual testing or user installs.

### Device tests run by agents

- Run instrumented tests on one explicitly selected emulator (`emulator-...`).
  Set `ANDROID_SERIAL=<serial>` for connected Gradle tasks and use
  `adb -s <serial>` for device-targeted ADB commands. Unfiltered connected tasks
  can install and run tests on every attached device.
- If no emulator is available, report device verification as blocked and continue
  checks that do not require a device.
- Installing or running tests on a physical device requires the user's explicit
  permission. Device connectivity and build/cache permissions do not authorize it.

### Releases

1. After the merge, tag `main` with `v<versionName>` and push the tag.
2. `.github/workflows/release.yml` builds the `github` release APK, signs it with the release
   key from the repository secrets and publishes a GitHub release. It also builds the `play`
   release AAB and uploads it as a workflow artifact (`foyer-<version>-play`).

The secrets are `FOYER_KEYSTORE_BASE64`, `FOYER_KEYSTORE_PASSWORD` and
`FOYER_KEY_ALIAS` (plus optional `FOYER_PLAY_KEYSTORE_BASE64`,
`FOYER_PLAY_KEYSTORE_PASSWORD` and `FOYER_PLAY_KEY_ALIAS` for a separate Play upload key).
The keystore is PKCS12, so the key password is the store password. Never replace the key:
Android does not install an update signed with a different key. See `docs/google-play.md`
for the Google Play Console checklist.

### Layout

- `search/`: plain JVM module, no Android dependencies. `SearchIndex` is a pure
  function of its items and the query: ranking, keyboard layout swap,
  transliteration, fuzzy matching. Tests live in `search/src/test`.
- `app/src/main/kotlin/app/foyer/`
  - `FoyerApp.kt`: the `Graph` (app-wide singletons) and the `Searchable`
    snapshot fed to search.
  - `data/`: `Apps.kt` (installed apps and shortcuts), `HomeLayout.kt` (the
    feed, dock, aliases and settings, persisted as `home.json`; every change
    goes through `Edits`).
  - `system/`: launching apps and shortcuts, widget host, status bar.
  - `ui/`: `LauncherState` holds UI state and menu actions; `Root`, `Home`,
    `Search` and `Overlays` are the screens.

### Conventions

- **Strings:** English in `res/values/strings.xml`, Russian in
  `res/values-ru/strings.xml`. Add every new string to both.
- **Search stays pure:** no history, no usage statistics, deterministic
  tie-breaks. Behaviour changes in `search/` come with a test.
- **Layout changes go through `Edits`** and `graph.layout.edit { … }`, never
  by writing `home.json` directly.

### Definition of done

- **Everything in the repo is written in English** — code, comments, docs, commit messages, issues and PRs (title and body), whatever language the task was discussed in. The only exception is localization: translations into other languages.
- **Branching:** once the repo is on GitHub (`origin` remote exists), never commit to `main` or merge locally — start each task on a fresh branch off `origin/main` named `<type>/<short-task>` (`fix/`, `feat/`, `refactor/`, `chore/`) and squash-merge on GitHub. Before the repo is on GitHub, commit straight to `main`, one logical conventional commit at a time.
- **One cohesive change = one branch = one PR.** Ship a complete feature in one PR rather than splitting by line count, but keep unrelated refactors or separate tasks in separate PRs.
- **PR title is the squash commit subject:** conventional commit with a required scope, enforced by `.github/workflows/pr-title.yml` (`feat`, `fix`, `refactor`, `chore`, `docs`, `test`, `ci`, `perf`, `revert`; lowercase imperative subject, no trailing period). Add new module scopes to that workflow. The body follows the PR template and describes this PR alone.
- **No AI attribution.** No `Assisted-by:` / `Co-Authored-By: <LLM>` trailers, no agent author/committer identities, and no "Generated with …" lines in PRs or commits.
- **Before opening:** `./gradlew check` green, then open the PR and report its URL.
