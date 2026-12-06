### Check

`./gradlew check` runs Android Lint (`github` and `play` flavors) and unit tests across `:app` and `:search`.

### Build variants for agents

- Use `debug` (`org.slopworks.dev`) for all manual device interaction (installing, trying, or testing Foyer). Select one device with `ANDROID_SERIAL` for Gradle installs and `adb -s <serial>` for ADB commands.
- Release (`org.slopworks.foyer`) is off-limits to agents: never install, launch, stop, uninstall, clear data, or interact with it. Permission to install or test Foyer does not authorize using `release`.
- Use `uiTest` (`org.slopworks.test`, instrumentation `org.slopworks.uitests`) exclusively for automated instrumentation tests — never for manual testing or user installs.

### Device tests run by agents

- Run instrumented tests on one explicitly selected emulator (`emulator-...`) using `ANDROID_SERIAL=<serial>` and `adb -s <serial>`; unfiltered connected tasks target every attached device.
- If no emulator is available, report device verification as blocked and continue checks that do not require a device.
- Installing or running tests on a physical device requires explicit user permission; device connectivity and build/cache permissions do not authorize it.

### Invariants

- **Search stays pure:** no history or usage ranking; keep tie-breaks deterministic.

### Definition of done

- **English only** across code, comments, docs, commits, issues, and PRs (except localization).
- **Branching & PRs:** never commit to `main` or merge locally; branch off `origin/main` as `<type>/<short-task>` (`fix/`, `feat/`, `refactor/`, `chore/`), one cohesive change per PR, squash-merge on GitHub.
- **PR title & commits:** conventional commit with a required scope (enforced by `.github/workflows/pr-title.yml`; add new scopes there) and zero AI attribution in commits, PR title, or PR body.
- **Before opening:** `./gradlew check` green, then open the PR and report its URL.
