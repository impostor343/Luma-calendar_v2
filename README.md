# Luma — Offline Android Companion App

Luma (`io.github.impostor343.luma`) is a 100% offline, native Android productivity and college companion built with **Kotlin**, **Jetpack Compose (Material 3)**, **Room**, **DataStore**, and real **Android Home-Screen Widgets**.

## Core Modules

- **Home**: Focused daily cockpit with the mood-reactive Luma mascot (using strictly the 6 expression assets: happy, celebrate, neutral, sleepy, sad, crying), today's timetable lectures with quick attendance marking, today's agenda & deadlines, quick-add shortcuts, Freestyle goals, and a read-only Bytewise sync summary.
- **Calendar**: Clean monthly calendar grid with readable colour-coded event label pills inside date cells, month navigation, quick-add modal, and a unified agenda list supporting 13 categories plus full-day / timed / multi-day events and deadline tracking.
- **College**: Multi-semester manager, weekly timetable grid, subject & lecture detail editor, integer-safe attendance calculator (`100 * A >= P * (T + X)` with per-subject skippable/recovery counts and future/cancelled/holiday exclusion), and an offline **AI Import Assistant** (schema v1 ChatGPT prompt generator + JSON/CSV/table paste & SAF file import with validation preview and duplicate detection).
- **Bytewise Companion (Offline Read-Only)**: Connects directly to the separate **Bytewise** Android app (`io.github.impostor343.cseroadmap`) over signature-verified `ContentProvider` IPC (`BytewiseIngestProvider` push + pull reconciliation against `io.github.impostor343.cseroadmap.lumasync`), backed by the bundled read-only Bytewise curriculum index (1,179 sessions, 42 modules, 344 topics). No Bytewise files need to be modified.
- **Reviews**: Standalone persistent review journal (films, series, anime, books, games, custom) with 0.5-step ratings, tags, spoiler-safe notes, and search/filtering. Deleting a linked calendar event never deletes a review.
- **Reminders & Flash Interruptions**: Offline `AlarmManager` notifications for events, deadlines, lectures, daily attendance check-in, daily summary, weekly review, and Bytewise reflection, plus optional in-app full-screen flash alert dialogs.
- **Home-Screen Widgets**:
  1. **Luma Mascot Widget** (`2x2`): 100% transparent background showing only the mood-reactive mascot and a clean numeric deadline badge when upcoming deadlines exist.
  2. **Luma Monthly Calendar Widget** (`4x4`): Moto-inspired full month grid with colour-coded event pills inside cells, month arrows, and quick-add `+` pill.
  3. **Luma Agenda Widget** (`4x3`): Scrollable upcoming agenda with College / Personal filter tabs and quick-add button.
- **Settings & Backup**: Theme mode, accent palettes, font scale, mascot & widget controls, per-group reminder toggles, Bytewise sync diagnostics, and full offline JSON backup export / merge-safe restore / integrity check via SAF.

## Installing & Syncing with Bytewise

1. Build the debug APK (`app/build/outputs/apk/debug/app-debug.apk`) or release APK.
2. For offline signature-verified sync between **Luma** (`io.github.impostor343.luma`) and **Bytewise** (`io.github.impostor343.cseroadmap`), **both apps must be signed with the same Android signing keystore** (the project's `debug.keystore` for debug builds, or the shared release keystore configured via `SHARED_RELEASE_KEYSTORE_*` environment variables).
3. Install both APKs on the device, open **Settings → Bytewise Sync** or the **Bytewise** tab in Luma, and tap **Sync Now** to run an initial pull reconciliation. Subsequent changes in Bytewise push directly to Luma offline.

## Building APKs with GitHub Actions

The workflow in `.github/workflows/android.yml` automatically runs JVM unit tests (`:app:testDebugUnitTest`) and builds both debug and release APKs on push, pull requests, or manual **Actions → Build Luma Android APK → Run workflow**.

- **Artifacts**: `luma-debug-apk` (`app-debug.apk`) and `luma-release-apk` (`app-release.apk`).
- **Matching Bytewise Signing Certificate (Optional Secrets)**:
  - For release signing shared with Bytewise, set repository secrets: `SHARED_RELEASE_KEYSTORE_B64` (matching Bytewise; `SHARED_RELEASE_KEYSTORE_BASE64` also works), `SHARED_RELEASE_KEYSTORE_PASSWORD`, `SHARED_RELEASE_KEY_ALIAS`, and `SHARED_RELEASE_KEY_PASSWORD`.
  - To override the debug keystore to match Bytewise's debug keystore, set `DEBUG_KEYSTORE_BASE64`.
  - If no secrets are set, the workflow decodes `debug.keystore.base64` (or generates a fallback debug keystore) so builds succeed immediately.

