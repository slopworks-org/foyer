# Releasing Foyer

1. After the release PR merges, tag `main` with `v<versionName>` (matching `versionName` in `app/build.gradle.kts`) and push the tag.
2. [`.github/workflows/release.yml`](../.github/workflows/release.yml) builds the `github` release APK, signs it with the release key from repository secrets, and publishes a GitHub release. It also builds the `play` release AAB and uploads it as a workflow artifact (`foyer-<version>-play`).

## Signing secrets

- `FOYER_KEYSTORE_BASE64`, `FOYER_KEYSTORE_PASSWORD`, `FOYER_KEY_ALIAS` — release signing key for the GitHub APK (and fallback for Play).
- `FOYER_PLAY_KEYSTORE_BASE64`, `FOYER_PLAY_KEYSTORE_PASSWORD`, `FOYER_PLAY_KEY_ALIAS` — optional separate Play upload key.

The keystore is PKCS12, so the key password is the store password. Never replace the release key: Android will not install an update signed with a different key.

See [the Google Play release guide](google-play.md) for the Play App Signing and Google Play Console checklist.
