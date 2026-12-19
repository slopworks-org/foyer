---
name: pr-gif
description: >-
  Captures before/after demo GIFs for Foyer UI/UX PRs on an explicitly selected
  Android emulator using T3 device tools, uploads them to a secret GitHub Gist
  (never committing media to the repo), and embeds them in the PR description.
  Use when a Foyer PR changes visible UI, gestures, or animations.
---

# PR Before/After GIF

Provide visual proof for Foyer UI, animation, or interaction changes.

1. **Pick a free emulator safely.**
   - Call `device_list` and pick an available `emulator-*` (avoid colliding with another running thread if multiple emulators exist; if none is available, report blocked).
   - Never touch release (`org.slopworks.foyer`) and never install on a physical phone without explicit user permission. Always use `githubDebug` (`org.slopworks.dev`) with `ANDROID_SERIAL=<serial>`.

2. **Record before and after via T3 device tools.**
   - Use `device_open` and its bound `agent-device` command for launching the app, inputs, and screen recording (do not use raw `adb` for UI interaction or recording).
   - Record the **before** behavior from `origin/main` (if demonstrating a bugfix or UX change) and the **after** behavior from the PR branch, keeping clips short and focused.
   - Convert recordings to clean, reasonably sized GIFs (e.g., via `ffmpeg` palettegen/paletteuse) and visually inspect key frames so the change is clearly readable.

3. **Host externally and attach to PR.**
   - **Never commit GIFs or screenshots to the repository.** Verify `git status` has no media files.
   - Upload the GIFs to a **secret GitHub Gist** and embed a compact Before / After comparison in the PR description.
