# Development guide

[Back to the README](../README.md)

## Build and run

Open the repository in Android Studio, select JDK 21 for Gradle, and install Android SDK Platform 37.0. The project uses the checked-in Gradle wrapper and compiles to Java 17 bytecode. Select an Android device or emulator running API 26 or later, let Gradle sync, and press Run.

For terminal builds, set `JAVA_HOME` to JDK 21 and `ANDROID_HOME` to your SDK:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For an isolated preview that can coexist with the installed app:

```sh
./gradlew -PpreviewBuild=true :app:assembleDebug
```

Preview builds use `com.aft.tracker.preview`; production builds use `com.aft.tracker`. Preview data is separate. Use the [release guide](releasing.md) to build distributable APKs.

## Scoring data

AFT tables are extracted from the included [AFT scoring PDF](../AFT_Scoring_Scales_250601.pdf), effective June 1, 2025. A result earns the highest threshold it meets, without interpolating points; sparse cells stay blank. Combat scoring uses the PDF's M | C columns. The implemented passing thresholds are 300 total for General and 350 for Combat, with at least 60 in every event. A saved test retains its age, standard and scoring-table version.

The scoring CSV contains 397 rows across five events and 20 age/sex columns. Regenerate it with Python 3 and `pypdf`:

```sh
python -m pip install pypdf
python scripts/extract_scores.py
```

Source PDF SHA-256:

```text
572ee5afe149add73e951c404ee2f120cd98a2746b2888746a6012009a7c366d
```

These describe the app's bundled scoring rules, not a guarantee of current course policy. Standard five-event AFTs are supported; alternate aerobic events, medical profiles, exemptions, historical ACFT scoring and Combat Field Test scoring are outside the app's scope.

Waist-to-height ratio is waist divided by height. Feedback uses the unrounded ratio and a threshold strictly below 0.55, while the display rounds to three decimal places. Body fat percentage is entered from a separate measurement, not estimated from this ratio. Follow official measurement and recording procedures for formal assessments.

Policy references recorded during development: [Army AFT guidance](https://www.army.mil/aft/), [Army body composition resources](https://www.army.mil/tellyourformation/index.html), and [the Army WHtR announcement](https://www.army.mil/article/293753/army_modifies_body_composition_program_adopts_waist_to_height_ratio). Recheck applicable guidance before changing scoring or thresholds.

## Tracking behavior

Tracking uses an Android location foreground service. GPS itself works without an internet connection. Precise location and notification permissions are requested in context; device location must be enabled.

- **Practice rucks:** can pause, exclude paused time, reset the GPS anchor on resume and continue past the distance goal.
- **Record rucks:** use a continuous clock and automatically finish at their planned distance.
- **Four-mile runs:** use a continuous clock with no pause and automatically finish at the required distance. Four miles equals 6.437376 km.

Distance goals can overshoot slightly between accepted fixes. Signal loss does not stop the clock. The filter rejects stale fixes, accuracy worse than 25 meters, small drift and implausible jumps. It resets after long gaps rather than joining missing segments. Pace appears after 20 meters of accepted movement; splits are estimates. Saved records contain session metrics and splits, without route coordinates.

Active sessions checkpoint approximately every ten seconds. After process termination or restart, practice rucks reopen paused; continuous record events are interrupted and cannot resume. Up to about ten seconds of progress may be lost. Restoring an active checkpoint does not restart tracking automatically.

Manual rucks and runs do not need location access. Editing GPS ruck metadata preserves its tracking details; changing distance, time or date marks it as edited GPS and clears estimated splits. Timed achievements exclude paused or interrupted efforts as applicable.

Emulator verification uses simulated coordinates. Outdoor GPS accuracy, device power management and real release-notification delivery still need physical-device verification.

## Records, charts and achievements

Records are stored as schema-versioned JSON using `AtomicFile`. Reads and writes run on an IO dispatcher through a shared repository with a serialized writer. Invalid backups are rejected before replacing data; a read failure preserves the file and opens recovery rather than silently resetting records.

Backup schema 5 imports schemas 1–4. Restoring replaces the profile and records after confirmation and is blocked during an active workout. Update preferences and cached releases are device-local and excluded from fitness backups.

Overview charts use real dates, support practice/record filters, and offer selectable points with text alternatives. Editing an entry keeps its ID instead of adding a second result. Incomplete or interrupted runs are excluded from completed-run trends.

Achievements are derived from saved records. Editing or deleting records can revoke eligibility; previously seen milestones do not replay celebrations. Existing history unlocks quietly. Comparable AFT improvement requires matching age band, standard and scoring-table version. Fixed time and distance milestones remain fixed when users change personal goals.

## Interface and verification

The app uses a white and phosphor-green palette, system/light/dark modes, scalable text and native Material controls. Trail Veteran artwork and section mascots are decorative; navigation and actions retain descriptive text. Preview screenshots and artwork live in [`design/`](../design/).

Settings groups profile, appearance, goals, workout audio, backups, updates and app information into separate screens. Submenus use a persistent toolbar Back button and hide the main navigation to preserve room for forms and enlarged text. Overview, Body and Settings each have a dedicated transparent Trail Veteran pose; the built-in image-generation prompts are saved in [`monke-settings-refresh-prompts.txt`](../design/branding/monke-settings-refresh-prompts.txt).

Run unit tests and lint with the build command above. For instrumented UI checks on a connected device:

```sh
./gradlew :app:connectedDebugAndroidTest
```

The current AFT/body instrumented flow covers logging, editing, activity recreation and deletion. Manual emulator checks additionally cover light/dark appearance, large text, narrow and landscape layouts, and tablet navigation. TalkBack and outdoor GPS behavior remain physical-device checks. Historical verification logs are available in Git history rather than maintained as current release guarantees.

## Seasonal themes and badges

Christmas accents appear only on December 25; New Year accents appear only on January 1, in the device's local calendar. Both palettes honor Automatic, Light and Dark appearance. The theme refreshes at local midnight, on resume, and after system date, time or time-zone changes. Other dates use the ordinary phosphor palette. No theme preference or network lookup is needed.

The Seasonal badge category adds **Sleigh the Workout** and **First Rep of the Year**. An AFT, completed ruck of at least one mile, or completed uninterrupted four-mile run on the holiday qualifies. Practice and manual entries count; body measurements alone do not. AFTs use their saved test date, and workouts use their start date in the device's current time zone, consistent with history and existing date-based badges. Paused practice rucks can count toward these participation badges.

Badges are derived from all saved years, remain visible outside the holiday, and can be revoked by correcting or deleting qualifying records. Existing backup schema 5 already preserves records and seen badge IDs, so no migration is required. Tests cover exact holiday boundaries, cross-year history, ineligible sessions, edit/deletion behavior and text/action contrast in both appearances.

## Readiness dashboard

Overview compares the latest selected AFT, four-mile run and ruck with **current course requirements**, separately from personal goals and all-time achievements. The default is Record events with results no more than 90 calendar days old. Users can choose 30, 60, 90 or 180 days and include Practice alongside Record events. Unspecified entries are excluded. Both choices persist in training preferences and JSON backups; older backups default to 90 days and record-only without changing schema 5.

The cutoff is inclusive: exactly 90 days old is recent at the default, and 91 days is stale. Future event dates are ignored. Workouts use their local start date. Selection is by event date/start timestamp, with the last saved list entry breaking ties. A newer failed, partial or interrupted attempt replaces an older pass; the dashboard does not search backward for a better result.

AFTs use saved scoring age and standard, event minimums and total requirements. A course requiring Combat needs an explicitly Combat-scored test. Four-mile time is inclusive of its limit; ruck time must be strictly below its limit, with required distance and a known sufficient load. Paused, interrupted, unfinished and zero-time sessions do not establish timed readiness. Readiness can change after editing/deleting history, changing course settings, or aging past the recency window. Body measurements remain separate because the configured course readiness targets cover AFT, run and ruck.

Each row distinguishes a met target, a result needing work, an old result and missing history. Expand it for the target, entry source and all gaps. The rules explanation stays collapsed by default. The requirements shortcut opens Settings directly to the course editor. Preview screenshots use temporary sample records, which are restored after visual checks.

## M3 Expressive interface

The interface uses Material 3 **1.5.0**, Compose BOM **2026.12.00**, AGP **9.1.1**, Gradle **9.3.1**, and AGP's built-in Kotlin **2.2.10** with the matching Compose compiler plugin. Compile SDK is **37.0**; target SDK remains 35 and minimum SDK remains 26. JDK 21 remains the project daemon requirement. The custom `resValues` build feature is explicitly enabled for the launcher labels. `android.onlyEnableUnitTestForTheTestedBuildType=false` preserves the release unit tests used by the release helper after AGP 9 changed their default availability.

**From M3:** native `MaterialExpressiveTheme` and `MotionScheme.expressive()` provide the shared theme and component motion. Primary actions use the native medium button size, default role colors and pressed-shape morphs. Supporting actions use tonal buttons. Compact navigation uses `ShortNavigationBar`; wide and modal navigation use `WideNavigationRail` and `ModalWideNavigationRail`, with filled selected icons. The corner scale, type roles, tone-based surfaces, and paired foreground colors follow the skill references and published library APIs. Readiness expansion uses the theme's spatial spring; color effects remain native. The indeterminate `LoadingIndicator` requires a localized Expressive API opt-in in the stable library.

**Product design decisions, not M3 requirements:** retain the phosphor palette, monospace measurements, monke illustrations and seasonal colors. Use 16dp card corners, 28dp mascot banner corners, 16dp section gaps and padding, and quieter border-free surfaces. Use a rail at widths of at least 600dp, and a scrollable modal rail when text scale exceeds 1.3, width is below 360dp, or height is below 480dp. These thresholds keep content usable on this app's narrow/short layouts; they are not claimed as universal Material thresholds. Large-text app bars use the existing short brand name, Dust & DL. Settings groups the existing destinations under Training, Your app, and Data & information. Readiness precedes the lower-priority achievements link and progress charts.

References: [requested M3 Expressive skill](https://github.com/abhixv/google-m3-expressive-design-skill), [Material 3 release notes](https://developer.android.com/jetpack/androidx/releases/compose-material3), [navigation guidance](https://developer.android.com/develop/ui/compose/components/navigation-bar), [AGP 9.1 compatibility](https://developer.android.com/build/releases/agp-9-1-0-release-notes), and [built-in Kotlin migration](https://developer.android.com/build/migrate-to-built-in-kotlin).

Expressive validation: debug and release builds and lint passed, with 62 JVM tests passing in each build variant. The AFT/body device flow passed on the Android 17 emulator using the direct instrumentation runner with a temporary test profile. The updated flow uses stable field tags and waits for transient snackbars before tapping bottom-of-screen actions. Temporary sample data and preview preferences were restored after checks. Native navigation and forms were inspected in light/dark themes, a narrow window at 200% text, short landscape and tablet layouts; screenshots are under `design/preview/expressive-*.png`.


## Screen density cleanup

The app keeps its phosphor colors, Gimme Danger headings and section mascots. History and tracking screens use compact banners. AFT scores, body ratios, workout completion and course status remain visible; event breakdowns, measurements, notes and splits expand on demand. Badge criteria, GPS behavior, chart explanations and readiness controls remain available behind labeled disclosure buttons. Optional audio, terrain and notes are grouped under Workout options. The readiness summary always shows the current time window and whether practice counts.

From M3: native text buttons and the theme's spatial motion. Platform behavior: disclosure buttons expose expanded/collapsed state and preserve it across activity recreation. Product decisions: which content starts collapsed, compact banners on record pages, shorter supporting copy, and independent monospace numeric chart values. These are app-specific hierarchy decisions, not mandated M3 layouts.

Validation: preview debug build and lint passed. The device flow passed create/edit/delete and activity recreation, plus opening and closing AFT and body details. Populated histories, workout options, light/dark themes and 200% text were inspected in the emulator. Temporary sample records and appearance settings were restored exactly. Screenshots use the `design/preview/cleanup-` prefix.
