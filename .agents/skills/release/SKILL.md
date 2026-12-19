---
name: release
description: Cut and publish a Foyer GitHub release end-to-end (bump version, open and squash-merge the release PR, tag main, wait for the Release workflow to publish the signed APK). Use when the user asks to release or publish a new version.
---

# Release

Publish a new Foyer release unattended. Do not pause for confirmation unless blocked by a failure or uncommitted changes.

- **Version (`X.Y.Z`)**: Fetch `origin` (including tags) first. Use an explicit version or bump level (`major`/`minor`/`patch`) if provided; otherwise infer from commits in `<last-tag>..origin/main` (breaking change → major, any `feat` → minor, else → patch). Abort if there are no commits since the latest `v*` tag. Always increment `versionCode` by 1.
- **Release PR**: On a fresh branch `chore/release-<version>` off `origin/main`, update `versionCode` and `versionName` in `app/build.gradle.kts`, run `./gradlew check`, commit, push, and open a PR titled `chore(app): prepare release <version>` (English, no AI attribution).
- **Merge & tag**: Wait for all PR checks to pass, then squash-merge on GitHub (never merge locally). Fetch `origin/main`, verify its `versionName` matches `<version>`, tag that commit `v<version>`, and push the tag.
- **Publish & verify**: Pushing `v<version>` triggers `.github/workflows/release.yml` to build, sign, and create the GitHub release (`github` flavor APK) and upload the `play` flavor AAB (`foyer-<version>-play.aab`) as a workflow artifact (do not create the release manually). Wait for the workflow run to finish, confirm the release exists with `foyer-<version>.apk` attached, and report:
  - version, PR URL, release URL, and the exact download command for the Play AAB workflow artifact (`gh run download <run_id> -n foyer-<version>-play`, noting it is in GitHub Actions Artifacts rather than on the GitHub Release page);
  - ready-to-paste Google Play Console release notes in `<en-US>` and `<ru-RU>` (≤500 chars each), summarizing only the diff since the previous `v*` tag (`<prev-tag>..v<version>`).
