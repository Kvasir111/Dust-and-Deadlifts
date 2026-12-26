# Dust & Deadlifts: agent guide

## Working agreements

- This is a native Android app written in Kotlin and Jetpack Compose. Prefer current stable, maintained solutions compatible with the project; use preview/alpha dependencies only when requested. Check official documentation before dependency or Android behavior changes.
- Preserve the phosphor palette, NVG monkey identity, Gimme Danger headings, accessible labels and light/dark/automatic appearance. Use the `m3-expressive` skill for Material UI work and `refactoring-ui` for visual hierarchy and clutter reduction.
- Clarify significant product ambiguities early. Make routine implementation decisions autonomously within the requested scope.
- Inspect the working tree first and preserve unrelated work. Keep changes focused. Do not commit, push or publish unless the task authorizes it.
- Keep this guide short and accurate. Put detailed behavior and verification notes in [docs/development.md](docs/development.md); release procedures belong in [docs/releasing.md](docs/releasing.md).

## Project map

- `app/src/main/java/com/aft/tracker/`: app code; `MainActivity.kt` owns the app shell; `Navigation.kt` destinations; `Components.kt` shared layout and form components; `OverviewUi.kt`, `FitnessUi.kt` and `BodyUi.kt` the main tabs.
- `PersonalTools.kt`, `ProgressInsights*.kt`, `StudyCardsUi.kt` and `BackupHealth*.kt`: optional targets, planning insights, custom study and export freshness.
- `Storage.kt`: `DataCodec`, shared `TrackerRepository` and `TrackerViewModel`; `RecordManagement.kt`: import merging and deletion Undo.
- `Scoring.kt` and `app/src/main/assets/aft_scores.csv`: AFT scoring and record types; `Ruck.kt`, `RuckCodec.kt`, `RuckService.kt` and tracking UI: workout models, GPS and foreground service.
- `Readiness.kt`, `Achievements.kt`, `Trends.kt` and their UI files: derived results. Individual event practice is separate from complete AFTs and readiness evidence.
- `TestDay*.kt`, `EventTimer.kt`: guided AFT and timers; `ScorePlanner.kt`: What-if; `Dates.kt`: date display; `AutoBackup*.kt`: scheduled and shared backups through Android's document picker.
- `Theme.kt`, `MonkeUi.kt`, `Holiday*.kt`, `SeasonalPalettes.kt`, `AppIcons.kt` and `app/src/main/res/`: visual system, calendar themes and assets.
- `TrainingResources*.kt`: curated program links; `FieldManual*.kt`: offline guides, pace tools, checklists, bookmarks and notes; `Wocs*.kt`: class study text, recall practice and personal offline SOP imports/reading. `Updates.kt`, `UpdatesUi.kt`, `ReleaseInfo.kt`: optional GitHub release checks.
- `app/src/test/`: JVM tests; `app/src/androidTest/`: device flows; `scripts/`: scoring extraction, icon import and release packaging; `design/`: artwork and previews.

## Local environment and builds

Use the checked-in Gradle wrapper with **`--no-daemon`**. A daemon started inside Flatpak can have a different `/tmp` namespace from host Android Studio and break IDE builds.

This workstation's Codex shell configuration supplies Node, Java and Android tool paths. Reuse the supplied environment when valid. Android Studio's JDK is at `/home/kvasir/Applications/android-studio/jbr`, and the SDK is at `/var/home/kvasir/Android/Sdk` (`/home/kvasir` resolves to `/var/home/kvasir`). JDK 21 also works. Verify paths on other machines. If the environment is missing, use this fallback in the same shell invocation as Gradle:

```sh
export JAVA_HOME=/home/kvasir/Applications/android-studio/jbr
export ANDROID_HOME=/var/home/kvasir/Android/Sdk
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
./gradlew --no-daemon -PpreviewBuild=true :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

Read the build files for current versions rather than assuming versions from chat history. The app currently compiles against SDK 37.2, targets API 37 and supports API 26+; Java bytecode targets 17. AGP provides built-in Kotlin; keep the Kotlin/Compose compiler versions aligned. Do not reintroduce `material-icons-extended`: bundled Material Symbols are regenerated with `scripts/import_material_symbols.py` from its pinned manifest, including licensing.

## Verification

- Use `scripts/check.sh` for preview build/JVM tests/lint and host safety checks; `--release` selects release validation. For device checks, use `python3 scripts/test_device.py` (optional `--serial` and repeated `--flow`); it snapshots/restores the preview profile and runs each flow separately. Recovery and private-report handling are documented in [docs/development.md](docs/development.md).
- Run checks appropriate to the change. Use JVM tests for scoring, dates, eligibility, persistence and migrations; inspect UI changes on the emulator in light/dark and enlarged text. Do not rebuild or repeat broad checks after successful validation unless a change or unresolved concern warrants it. Documentation-only changes need document/link and diff checks, not Android builds.
- For release or toolchain changes, also run `./gradlew --no-daemon :app:testReleaseUnitTest :app:assembleRelease :app:lintRelease` with the environment above.
- Build device tests with `./gradlew --no-daemon -PpreviewBuild=true :app:assembleDebug :app:assembleDebugAndroidTest`. Install both APKs only into an isolated preview profile. Device package: `com.aft.tracker.preview`; test runner: `com.aft.tracker.preview.test/androidx.test.runner.AndroidJUnitRunner`.
- Use direct `adb shell am instrument -w -e class <fully-qualified-test-class> com.aft.tracker.preview.test/androidx.test.runner.AndroidJUnitRunner`. Run destructive flows independently with a fresh temporary profile. Avoid `connectedDebugAndroidTest`: its install lifecycle previously removed the target app.
- Use current Compose v2 test rules. Advance the test clock when waiting for timed UI effects; wait for snackbars/window transitions before interacting or capturing previews.
- Report what actually passed and any limits. Emulator tracking checks do not establish outdoor GPS accuracy, battery behavior or real release-alert delivery.

## Protect records and settings

- Agent testing uses `-PpreviewBuild=true` (`com.aft.tracker.preview`), not the production package (`com.aft.tracker`). Verify the APK's application ID before installing.
- Preview data may still belong to the user. Do not uninstall, reset or overwrite an existing profile to run tests. Use a disposable profile, or back up and restore its records, recovery files, preferences and relevant databases. Do not interrupt an active workout. Restore any changed device permissions, location, clock, font scale or display settings.
- Record-management tests deliberately import, replace and delete records. Never run them against real records without isolation and restoration. Temporary helpers under `/tmp` are not durable project infrastructure.
- Preserve stable record IDs, historical scoring context, validated imports and atomic writes. Current backup schema is 10 with support for schemas 1–9; changes must retain existing data and migration coverage. Corrected/deleted records can legitimately change derived achievements.
- Keep practice-event scores separate from full AFT totals and readiness results. Verify current official Army/course requirements before changing scoring or eligibility; preserve users' configurable goals.

## Releases and credentials

Follow [docs/releasing.md](docs/releasing.md). Reuse the established signing key; never print credentials or commit/upload signing material as source or release assets. Local signing uses private `keystore.properties`; Android Studio's APK wizard remains supported. Preserve existing signed artifacts before removing build output. Version bumps, release assets and publication must match the authorized release task; unsigned/debug/preview APKs are not distribution releases.

GitHub Actions releases use the encrypted signing secrets documented in [docs/automated-releases.md](docs/automated-releases.md). `checks.yml` runs `scripts/check.sh` on pull requests and pushes to `main`. Only `v*` tag pushes publish; manual workflow dispatch is checks-only. Keep the pinned certificate and action revisions verified. Private one-time secret exports under `.local-tools/` stay local and ignored; never print their contents.
