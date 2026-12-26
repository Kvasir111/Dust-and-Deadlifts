# Development guide

[Back to the README](../README.md)

## Build and run

Open the repository in Android Studio Rabbit 3 (2026.2.3) or a compatible newer version, use its bundled JDK 25 (or JDK 21) for Gradle, and install Android SDK Platform 37.2. The project uses the checked-in Gradle wrapper and compiles to Java 17 bytecode. Select an Android device or emulator running API 26 or later, let Gradle sync, and press Run.

For terminal builds, set `JAVA_HOME` to JDK 21 or the bundled JDK 25 and `ANDROID_HOME` to your SDK:

```sh
scripts/check.sh
```

This runs the validation scripts' host safety tests, preview JVM tests, APK build and lint. It requires Bash, Python 3, the configured JDK and Android SDK; Python packages are not needed. It works from any directory and always uses the wrapper with `--no-daemon`. `scripts/check.sh --release` checks release unit tests, APK and lint instead; signing still follows the release guide. Neither command cleans build output or packages/publishes a release.

For just an isolated preview that can coexist with the installed app:

```sh
./gradlew --no-daemon -PpreviewBuild=true :app:assembleDebug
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

Backup schema 10 imports schemas 1–9. Study ratings, SOP page bookmarks and last-page positions are backed up; personal PDFs are not. Restoring replaces the profile and records after confirmation and is blocked during an active workout. Update preferences and cached releases are device-local and excluded from fitness backups. JSON export, import and pre-import recovery reads share `BackupIo.MAX_BYTES` (32 MiB). Export encodes and checks the UTF-8 byte count before opening its destination, so an over-limit backup cannot truncate an existing file. Import reads a bounded stream and rejects malformed UTF-8 before schema validation. CSV remains a spreadsheet export, not a restore format.

Overview charts use real dates, support practice/record filters, and offer selectable points with text alternatives. Editing an entry keeps its ID instead of adding a second result. Incomplete or interrupted runs are excluded from completed-run trends.

Achievements are derived from saved records. Editing or deleting records can revoke eligibility; previously seen milestones do not replay celebrations. Existing history unlocks quietly. Comparable AFT improvement requires matching age band, standard and scoring-table version. Fixed time and distance milestones remain fixed when users change personal goals.

## Interface and verification

The expanded Manual's guide sources, tools and schema 8 persistence are documented in [field-manual.md](field-manual.md).

The app uses a white and phosphor-green palette, system/light/dark modes, scalable text and native Material controls. Trail Veteran artwork and section mascots are decorative; navigation and actions retain descriptive text. Preview screenshots and artwork live in [`design/`](../design/).

Settings groups profile, appearance, goals, workout audio, backups, updates and app information into separate screens. Submenus use a persistent toolbar Back button and hide the main navigation to preserve room for forms and enlarged text. Overview, Body and Settings each have a dedicated transparent Trail Veteran pose; the built-in image-generation prompts are saved in [`monke-settings-refresh-prompts.txt`](../design/branding/monke-settings-refresh-prompts.txt).

The five primary destinations are Overview, AFT, Body, Track and Manual. The Monke Field Manual is a primary page with persistent navigation, a book icon and its existing Overview shortcut. Its filters, expanded source notes and scroll state survive switching destinations and activity recreation. Settings opens through the top-bar gear; closing it returns to the previous primary destination, and Back from a settings detail first returns to the settings index. System Back from a primary destination returns to Overview. The same destinations appear in the tablet rail and the modal rail used for narrow, short or enlarged-text windows. Forms and achievements retain their existing Back controls.

Navigation verification: preview build, lint and 75 JVM tests passed. The library, AFT/body record and platform tracking flows passed independently on an isolated Android 17 emulator. Library coverage includes switching sections, saved filters, activity recreation, system Back, Settings return navigation, browser handoff, light/dark, 200% text and the tablet rail. The enlarged-text toolbar uses “Manual” to keep both navigation and Settings accessible. Sample screenshots are under `design/preview/navigation-manual-*.png`.

Run unit tests and lint with `scripts/check.sh`. For instrumented UI checks, start and unlock an emulator, then run:

```sh
python3 scripts/test_device.py
# Select a device and only the relevant flows:
python3 scripts/test_device.py --serial emulator-5554 --flow records --flow imports
```

The runner builds both preview APKs, verifies their application IDs and test target, and runs `platform`, `records`, `imports`, `library`, `holidays`, `manual`, `wocs`, `reliability` and `personal` separately with fresh sample profiles. `--skip-build` uses existing APKs and still verifies their IDs. Multiple connected devices require `--serial`. Only a booted emulator's primary Android user is supported; physical devices are refused. It never invokes `connectedDebugAndroidTest` or uninstalls either app. Preview/test APKs remain installed and the preview app is left stopped; previous APK binaries are not restored.

The scripts support Linux/macOS shells; device locking uses Python's Unix `fcntl` module to prevent overlapping runs on the same emulator. If installation fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, the existing preview was signed with another debug key. Use a dedicated emulator or the original debug signing key; the runner preserves the existing profile rather than uninstalling it.

Before installing or replacing data, the runner refuses active or paused workouts and unreadable checkpoints. It snapshots the preview's files (including recovery files), preferences, databases, no-backup storage and cache. Each run temporarily grants tracking permissions and enables device location. A `finally` block restores and verifies saved file contents, permission grants/user flags, location and font scale after success, failure, Ctrl-C or SIGTERM. It does not change the clock or display density. Keep the emulator idle during testing; do not use the app or change system settings while flows run.

Private snapshots, per-flow logs and generated PNGs are saved under `app/build/reports/device-validation/<timestamp>/`, ignored by Git and created with owner-only access. These snapshots contain personal records; keep them local and delete the run directory when recovery is no longer needed. Screenshots are not automatically copied into tracked design assets. If the emulator disconnects, the process is killed, or restoration fails, reconnect the same emulator and run the recovery command printed by the runner, for example:

```sh
python3 scripts/test_device.py --serial emulator-5554 --restore app/build/reports/device-validation/YYYYMMDD-HHMMSS
```

Recovery verifies the emulator serial, system-image fingerprint, archive paths and checksum before replacing preview data with the snapshot. It discards any preview changes made since that snapshot; use it before resuming personal use. Recovery requires the debuggable preview package to remain installed. Snapshots do not include APK binaries, Android notification channels, app-op overrides or other package-manager state beyond the tracked runtime grants/user flags. Use a dedicated emulator when those system-level settings need complete isolation. A newly installed preview remains installed with empty restored private storage. Do not clean build output until an interrupted run has been recovered.

The host safety tests can also run alone with `python3 -B -m unittest discover -s scripts/tests -v`. Terminal commands use `--no-daemon` to avoid sharing a Flatpak-started daemon with host Android Studio across different `/tmp` namespaces.

The current AFT/body instrumented flow covers logging, editing, activity recreation and deletion. Manual emulator checks additionally cover light/dark appearance, large text, narrow and landscape layouts, and tablet navigation. TalkBack and outdoor GPS behavior remain physical-device checks. Historical verification logs are available in Git history rather than maintained as current release guarantees.

## Seasonal themes and badges

Eight palettes cover New Year, St. Patrick’s Day, Western/Gregorian Easter, Independence Day, Halloween, Veterans Day, US Thanksgiving and Christmas. See the README for colors, dates and badge titles. Dates are local calendar dates, not substituted federal observance weekdays. Easter uses the [US Naval Observatory’s Gregorian algorithm](https://aa.usno.navy.mil/faq/easter); Thanksgiving is the fourth Thursday in November, consistent with [OPM’s holiday definitions](https://www.opm.gov/frequently-asked-questions/pay-and-leave-faq/pay-administration/what-are-federal-holidays). No network lookup is needed at runtime.

All palettes honor Automatic, Light and Dark appearance. The theme refreshes at local midnight, on resume, and after system date, time or time-zone changes. Other dates use the ordinary phosphor palette. The existing monkey art, typography, layouts and action hierarchy remain consistent across seasons.

The Seasonal category has eight badges, bringing the catalog to 38. An AFT, individual AFT event practice, completed ruck of at least one mile, or completed uninterrupted four-mile run on the holiday qualifies. Practice and manual entries count; body measurements alone do not. AFTs and event practice use their saved date, and workouts use their start date in the device’s current time zone, consistent with history and existing date-based badges. Paused practice rucks can count toward these participation badges. Individual event practice only contributes to seasonal participation badges; it does not become a full AFT, readiness evidence, or evidence for the existing consistency badges.

Badges are derived from all saved years, remain visible outside the holiday, and can be revoked by correcting or deleting qualifying records. Existing Christmas and New Year badge IDs are preserved. Backup schema 7 preserves all qualifying records and seen badge IDs; seasonal themes do not require a separate migration. Unit coverage includes moving dates, exact holiday boundaries, cross-year history, ineligible sessions, edit/deletion behavior, event-practice isolation and text/action contrast in both appearances. `HolidayThemeTest` previews explicit dates without modifying the emulator clock or records, checks the greeting and workout action for every light/dark theme, and checks a long greeting at 200% text size.

Seasonal-theme validation: debug and release builds and lint passed, with 75 JVM tests passing per variant. The dedicated emulator test passed all 16 holiday/appearance combinations and the 200% text check. Component preview screenshots are under `design/preview/seasonal-*.png`; these use the real theme, banners and cards with an isolated preview panel. Existing emulator records were verified unchanged, and the device clock and display settings were untouched.

## Readiness dashboard

Overview compares the latest selected AFT, four-mile run and ruck with **current course requirements**, separately from personal goals and all-time achievements. The default is Record events with results no more than 90 calendar days old. Users can choose 30, 60, 90 or 180 days and include Practice alongside Record events. Unspecified entries are excluded. Both choices persist in training preferences and JSON backups; older backups default to 90 days and record-only without changing schema 5.

The cutoff is inclusive: exactly 90 days old is recent at the default, and 91 days is stale. Future event dates are ignored. Workouts use their local start date. Selection is by event date/start timestamp, with the last saved list entry breaking ties. A newer failed, partial or interrupted attempt replaces an older pass; the dashboard does not search backward for a better result.

AFTs use saved scoring age and standard, event minimums and total requirements. A course requiring Combat needs an explicitly Combat-scored test. Four-mile time is inclusive of its limit; ruck time must be strictly below its limit, with required distance and a known sufficient load. Paused, interrupted, unfinished and zero-time sessions do not establish timed readiness. Readiness can change after editing/deleting history, changing course settings, or aging past the recency window. Body measurements remain separate because the configured course readiness targets cover AFT, run and ruck.

Each row distinguishes a met target, a result needing work, an old result and missing history. Expand it for the target, entry source and all gaps. The rules explanation stays collapsed by default. The requirements shortcut opens Settings directly to the course editor. Preview screenshots use temporary sample records, which are restored after visual checks.

## M3 Expressive interface

The interface uses Material 3 **1.5.0**, Compose BOM **2026.12.00**, AGP **9.5.3**, Gradle **9.9.3**, and Kotlin **2.5.0** with the matching Compose compiler plugin. AGP built-in Kotlin remains enabled and aligns to the declared Compose plugin version. Compile SDK is **37.2**; target SDK is **37** and minimum SDK remains **26**. Java bytecode remains at 17; builds support JDK 21 and Android Studio’s bundled JDK 25. The custom `resValues` build feature is explicitly enabled for launcher labels. `android.onlyEnableUnitTestForTheTestedBuildType=false` preserves release unit tests used by the release helper.

**From M3:** native `MaterialExpressiveTheme` and `MotionScheme.expressive()` provide the shared theme and component motion. Primary actions use the native medium button size, default role colors and pressed-shape morphs. Supporting actions use tonal buttons. Compact navigation uses `ShortNavigationBar`; wide and modal navigation use `WideNavigationRail` and `ModalWideNavigationRail`, with filled selected icons. The corner scale, type roles, tone-based surfaces, and paired foreground colors follow the skill references and published library APIs. Readiness expansion uses the theme's spatial spring; color effects remain native. The indeterminate `LoadingIndicator` requires a localized Expressive API opt-in in the stable library.

**Product design decisions, not M3 requirements:** retain the phosphor palette, monospace measurements, monke illustrations and seasonal colors. Use 16dp card corners, 28dp mascot banner corners, 16dp section gaps and padding, and quieter border-free surfaces. Use a rail at widths of at least 600dp, and a scrollable modal rail when text scale exceeds 1.3, width is below 360dp, or height is below 480dp. These thresholds keep content usable on this app's narrow/short layouts; they are not claimed as universal Material thresholds. Large-text app bars use the existing short brand name, Dust & DL. Settings groups the existing destinations under Training, Your app, and Data & information. Readiness precedes the lower-priority achievements link and progress charts.

References: [requested M3 Expressive skill](https://github.com/abhixv/google-m3-expressive-design-skill), [Material 3 release notes](https://developer.android.com/jetpack/androidx/releases/compose-material3), [navigation guidance](https://developer.android.com/develop/ui/compose/components/navigation-bar), [AGP 9.5 compatibility](https://developer.android.com/build/releases/agp-9-5-0-release-notes), and [built-in Kotlin migration](https://developer.android.com/build/migrate-to-built-in-kotlin).

Expressive validation: debug and release builds and lint passed, with 62 JVM tests passing in each build variant. The AFT/body device flow passed on the Android 17 emulator using the direct instrumentation runner with a temporary test profile. The updated flow uses stable field tags and waits for transient snackbars before tapping bottom-of-screen actions. Temporary sample data and preview preferences were restored after checks. Native navigation and forms were inspected in light/dark themes, a narrow window at 200% text, short landscape and tablet layouts; screenshots are under `design/preview/expressive-*.png`.


## Screen density cleanup

The app keeps its phosphor colors, Gimme Danger headings and section mascots. History and tracking screens use compact banners. AFT scores, body ratios, workout completion and course status remain visible; event breakdowns, measurements, notes and splits expand on demand. Badge criteria, GPS behavior, chart explanations and readiness controls remain available behind labeled disclosure buttons. Optional audio, terrain and notes are grouped under Workout options. The readiness summary always shows the current time window and whether practice counts.

From M3: native text buttons and the theme's spatial motion. Platform behavior: disclosure buttons expose expanded/collapsed state and preserve it across activity recreation. Product decisions: which content starts collapsed, compact banners on record pages, shorter supporting copy, and independent monospace numeric chart values. These are app-specific hierarchy decisions, not mandated M3 layouts.

Validation: preview debug build and lint passed. The device flow passed create/edit/delete and activity recreation, plus opening and closing AFT and body details. Populated histories, workout options, light/dark themes and 200% text were inspected in the emulator. Temporary sample records and appearance settings were restored exactly. Screenshots use the `design/preview/cleanup-` prefix.


## Event practice and record management

Schema 6 adds `eventPractice` without changing full AFT records; schemas 1–5 import with an empty practice list. Single-event results preserve date, event, age, standard, result, notes and scoring table. Separate history, chart category and CSV rows prevent practice from becoming a synthetic full test or qualifying readiness evidence.

Backup selection decodes and validates before presenting a preview. Merge matches stable IDs, skips identical records and keeps local versions of conflicting edits. Different IDs are retained even with identical measurements. Merge preserves local preferences and ignores incoming active workouts. Replacement restores the backup's settings and recovers incoming active workouts as paused/interrupted. Imports are blocked during a local active workout. A private AtomicFile snapshot is written before import; Settings can preview and restore it. One pre-import snapshot is retained, and it is removed by uninstalling. Unreadable local data is copied aside before recovery replacement.

Deletes retain the removed saved record for the snackbar Undo action. Undo adds that record back without rolling back subsequent saves, preferences or live workouts, and does not overwrite a reused ID. Original neighbors anchor the restored entry so an older AFT does not become the latest readiness evidence when dates match. The undo cache is limited to the latest 20 deletions in the running app; it is not a persistent trash folder.

Record-management validation: debug and release builds and lint passed, with 71 JVM tests passing per variant. Both device flows passed on the emulator: existing full AFT/body operations and practice create/edit/delete/Undo, invalid-import rejection, preview cancellation, merge, replacement and pre-import recovery. Tests also recreate the activity at 200% text while the import preview is open. Practice history was inspected in dark/light, narrow 200% text and tablet layouts. Original records, private recovery files, preferences and display settings were restored. Screenshots are under `design/preview/records-*.png`.


## Training resources library

`TrainingResources.kt` is a bundled, curated catalog of primary-source links with original summaries, access labels, starting-level context and selection notes. Source review date: 2026-12-09. See the README for the source list. Army and HPRC entries are reference guides; Tactical Barbell is a paid book-based system; MTI entries are paid ruck/AFT programs; Higdon entries expose free web schedules with optional paid products. Review cost labels and source links before future releases. MTI product descriptions were available through indexed publisher listings; this research browser could not directly fetch the product pages.

Overview and Settings open the same `TrainingLibraryScreen`, preserving the originating page when Back is pressed. It does not add a sixth bottom-navigation destination. Focus and free-access filters survive activity recreation while the library is open. Fit and selection notes expand per resource. The existing strength mascot and branded typography keep the library consistent with the rest of the app; new book/external-link icons are small local vector assets, without another icon dependency.

No training calendars, proprietary program text, accounts, purchases or workout prescriptions are embedded. The catalog and summaries work offline. Original sources open with the platform URI handler; links carry no fitness records or affiliate parameters. A selectable address dialog handles missing browser support. This adds no stored preferences or backup-schema changes. The app continues to use current AFT scoring; the library explains why legacy ACFT guidance needs checking separately.

Training-library validation: debug and release builds and lint passed; the existing 75 JVM tests passed per variant. `TrainingLibraryFlowTest` passed on the preview emulator using the v2 Compose test rule. It covers both entry points and return navigation, focus/free filtering, filter restoration after activity recreation, interception of the expected browser URL without fitness text or query parameters, light/dark rendering and a 200% text check. Browser handoff was intercepted rather than visiting external sites during the test. Original records, recovery files, preferences and font scale were restored. Screenshots use the `design/preview/training-` prefix.


## Android toolchain and dependency maintenance

Reviewed and updated December 9, 2026. AGP 9.5.3 supports the installed Android Studio Rabbit 3 and compile SDK 37.2. Gradle 9.9.3 includes current wrapper updates and a pinned official distribution SHA-256. Kotlin and the Compose compiler both use 2.5.0; the unused Foojay toolchain resolver was removed because this project uses an installed JDK rather than requesting a downloadable JVM toolchain.

| Component | Version |
| --- | --- |
| Activity Compose | 1.13.0 |
| Lifecycle Compose / ViewModel | 2.11.1 |
| WorkManager runtime | 2.12.0 |
| Compose BOM | 2026.12.00 |
| AndroidX JUnit / test runner | 1.3.0 / 1.7.0 |
| JVM JSON test library | 20260814 |

`material-icons-extended` has been removed. `AppIcons.kt` maps 35 Google Material Symbols to small bundled vector resources. Selected navigation uses filled symbols, and directional arrows retain RTL mirroring. `scripts/material-symbols.json` pins the upstream revision; `python3 scripts/import_material_symbols.py` regenerates the assets and includes the Apache 2.0 license in the repository and APK. Existing monkey illustrations remain. A local NVG-monkey monochrome vector supports wallpaper-tinted launcher icons. About & scoring includes icon attribution and the license link.

The target upgrade was reviewed against Android 16/17 behavior changes: edge-to-edge is already handled by Compose insets; Back uses AndroidX callbacks; layouts permit resizing and rotation; tracking declares a location foreground-service type with in-context location/notification permissions; WorkManager handles deferred update checks. The app does not use body sensors, LAN discovery, widget RemoteViews, legacy back overrides or reflection into MessageQueue/static-final fields, so it does not request new permissions or add compatibility opt-outs for those features. The legacy `LocationListener.onStatusChanged` no-op remains for older Android compatibility; it is not a dependency on an abandoned location framework.

References: [AGP/Studio compatibility](https://developer.android.com/build/releases/about-agp), [AGP 9.5](https://developer.android.com/build/releases/agp-9-5-0-release-notes), [Gradle 9.9.3](https://docs.gradle.org/9.9.3/release-notes.html), [built-in Kotlin selection](https://developer.android.com/build/migrate-to-built-in-kotlin#choose-kgp-version), [Material Symbols guidance](https://developer.android.com/develop/ui/compose/graphics/images/material), [Android 16 target changes](https://developer.android.com/about/versions/16/behavior-changes-16), and [Android 17 target changes](https://developer.android.com/about/versions/17/behavior-changes-17).


Modernization validation: debug builds ran with Android Studio’s bundled JDK 25; release builds ran with JDK 21. Both builds and lint passed, with **no lint findings** and 75 JVM tests passing in each variant. The resolved runtime contains Kotlin 2.5.0, Activity 1.13.0, Lifecycle 2.11.1 and WorkManager 2.12.0, with no `material-icons-*` artifacts. APK inspection confirms min SDK 26, target SDK 37 and the bundled icon license.

Five Android 17 emulator flows passed independently with fresh temporary profiles: AFT/body CRUD; practice/import/Undo/recovery; training-library filtering, browser handoff and large text; all holiday palettes; and platform compatibility. The platform flow checks Android system Back, WorkManager initialization, foreground tracking, notification presence and its Pause PendingIntent, resume, ruck save, early four-mile save, and removal of the tracking notification. All 35 bundled symbols render nonempty, and the Back arrow mirrors in RTL. All Compose tests use the current v2 rules with explicit clock advancement for transient snackbars where needed. Light/dark and 200% text screenshots are under `design/preview/modern-*`. Records, recovery files, preferences, the WorkManager database, permissions, device location and font scale were restored. This verifies emulator control flows; outdoor accuracy and battery behavior remain physical-device checks, and API 26 was not emulated in this pass.

### WOCS study progress (0.7.0)

Schema 8 stores six independent recall schedules plus SHA-256-bound SOP page labels/last positions inside Manual data. WOCS updates are serialized transforms; ordinary Manual saves preserve concurrent study changes. Successful writes use the same validated atomic profile file, including backup replacement/recovery. The `wocs` flow checks bookmark add/edit/jump/remove, last-page restoration, rating schedules, hidden answers, activity recreation and fitness-record isolation. The `manual` and `imports` flows passed independently with schema 8. Local debug and release builds/lint passed with 93 JVM tests and 24 host safety tests.

Gradle daemon criteria require Java 21 without a vendor lock; Actions installs Temurin 21. Android Studio JBR 25 can launch the wrapper locally while Gradle selects the installed Java 21 runtime. This keeps hosted builds independent of IDE-specific JDK installations.


## Backup, update and PDF reliability

Update checks retain a 24-hour interval after success. Failures use 15, 30, 60, 120, 240 and then 360-minute intervals; persisted legacy attempt/success timestamps recover an interrupted or failed check without waiting a day. Manual checks bypass client backoff but honor GitHub's Retry-After or X-RateLimit-Reset deadline. WorkManager uses exponential backoff starting at 15 minutes; updating the periodic work specification preserves its enqueue time. Unit tests cover cadence, server deadlines and clock rollback. Instrumented retry tests inject a clock and transport and make no network requests.

SOP text tools use API-35 platform PDF text extraction and add no dependency or permission. Android 8–14 retains page-image reading and the scoped external-viewer handoff. Text indexes are bounded, ephemeral and excluded from backups. See [Field Manual](field-manual.md) for limits, scanned-page behavior and accessibility. The `reliability` device flow exercises a JSON export larger than the former 5 MB limit, import replacement and recovery preview, plus failed-update retry migration.


Reliability verification on December 12, 2026: 106 JVM tests and 24 host safety tests passed; preview app/test APK builds and lint passed with no findings. The three reliability tests and three WOCS tests passed independently on a disposable Android 17 emulator. The existing import/merge/replacement/recovery flow passed on retry; its first run timed out during an earlier practice-edit interaction before importing, so that interaction remains intermittently flaky. No app or test assertion was changed to bypass the timeout. Preview snapshots and device settings were restored after every flow. No live GitHub notification delivery, physical-device TalkBack session or older-Android device check was performed.


## Personal progress and study tools (schema 9)

`PersonalTools` stores up to 20 stable-ID named target dates, a 60–100 event-score goal (default 80), 100 decks, 1,000 cards and 500 SOP page notes. Questions are bounded at 1,000 characters; answers and notes at 5,000. Schema 9 requires complete personal-tool data, validates references and unique IDs before replacement, and retains schemas 1–8 with empty personal tools. Merge keeps local personal/study data and imports completed fitness/workout history only; Replace restores the incoming personal tools. The import preview explicitly states this distinction. No PDF contents are backed up.

Personal updates are serialized transforms against the latest repository state so queued ratings, page notes and other saves cannot overwrite each other. Custom cards and WO-definition sentences share the recall interval function. Ratings compare the expected card/review state to reject repeated or stale taps. Question/answer edits reset the schedule; moving a card or changing a source link preserves it. Browse/reveal does not schedule a review. Deck and card deletion require confirmation; deleting a deck removes its cards. Unsaved question/answer/note edits ask before discard.

Overview hides countdown content until a target is saved, shows the nearest non-past date (or most recent past date), and expands other dates. Countdown days use local calendar dates, refresh while open and survive restarts. Dates can represent any personal milestone, not just WOCS. Manage them from Overview or Requirements & goals.

AFT focus uses the latest complete AFT observation or a newer individual practice per event, rescored for current profile age/standard and the course Combat override. Same-day complete-test results take precedence; each row shows source/date and flags results outside the configured readiness window. Inverse scoring uses published sparse table thresholds, including lower-is-better run/SDC and longer-is-better plank. Passing gaps sort first, then lower point scores; no synthesized full-test total or readiness eligibility is produced. Personal event goals, record scores and course requirements remain distinct.

Milestones reuse existing trend metric/session filters. First/latest/best retain dates; 30/90-day baselines are the last observation on or before each calendar cutoff. Missing baselines are explicit. Body measurements and ruck time/distance/load are not ranked, since lower values or different distances/loads do not imply improvement; they show ranges. Ruck pace comparisons disclose differing loads, distances and terrain.

SOP links store slot, SHA-256 and zero-based PDF page. Opening checks the actual document identity and page bounds before presenting the existing bottom-navigation reader. Missing/replaced documents preserve study material and require the identical original PDF to reconnect. New cards/notes can be created from the reader; card links and page notes are available from Study cards. Original PDFs stay personal imports.

Successful JSON exports persist a canonical SHA-256 content fingerprint after encoding and size preflight. Fingerprint normalization excludes its own field, last-export timestamp and first-backup achievement timestamp; sorted JSON object keys avoid map-order differences across devices. Health compares current saved records/settings/study material off the UI thread. Failure or CSV export does not update it; older export metadata reports unknown freshness. Training preference saves preserve export-owned metadata. It compares content, not external file availability, and is not a substitute for storing a backup safely. Weekly reminders now also cover event-practice-only and study-only profiles.


Personal-tool verification on December 12, 2026: 121 JVM tests and 24 host safety tests passed. Preview app/test APK builds and lint passed with no findings. Five isolated Android 17 device flows passed (12 tests): personal tools, WOCS, imports/recovery, Field Manual and reliability. Checks cover multiple target CRUD/hiding/restoration, custom deck/card CRUD and due reviews, edit-reset schedules and persisted data, AFT goal/reference handoff, milestone values, successful-export freshness and study-only changes, SOP page notes/cards, exact-page source opening, replaced-document rejection, light/dark rendering and a usable card editor at 200% text. Existing SOP reading/search/bookmarks and WO-definition schedules also passed. Same-day AFT observations use saved order within each record type; this has separate unit coverage. Synthetic previews are `design/preview/personal-*.png` and contain no imported course documents.

Initial new UI checks required corrected menu selectors and waits for native dialog/keyboard/snackbar transitions. A disposable emulator process was terminated during the first Field Manual regression run; the saved snapshot was restored after restarting that same AVD, and the flow passed independently. Each completed flow restored preview files, permissions and device settings. These checks used a phone emulator, not a physical device or a full tablet/landscape/TalkBack audit. No release, version bump, signing, commit or publication was performed.


## UI hierarchy refinement — December 12, 2026

Overview now uses the compact NVG monkey banner and a wrapping countdown row, bringing readiness into the initial phone viewport. Recent AFT/body records and their logging actions precede chart/library content. Overview backup health exposes its status immediately and groups dates/export/help under Backup details; Settings retains the full backup card.

Study cards uses a deck-specific card/due count, a shared row for deck selection/Add card, and an accessible Deck actions menu for administrative operations. Each card's edit/delete actions live under Card actions. Existing delete confirmations remain in place. Page-note actions and target editing controls wrap with enlarged text, and Edit no longer repeats the full target name visually (its accessible description retains the name).

Full-screen tool editors use the existing 680dp content-width limit, centered within wider windows. They retain system safe areas, scrolling and keyboard insets. These layout values are application choices using existing Material theme roles, not new claimed Material specifications. The phosphor palette, Gimme Danger headings, NVG artwork, five main destinations, scoring and schema 9 are unchanged by this UI pass.

Validation: preview app/test APK builds and lint passed with no findings. Five personal-tool UI tests passed on a disposable Android 17 phone emulator, including light/dark, 200% text, wide-window editor bounds, target/card/deck management, due reviews, source links and compact backup expansion. The existing AFT/body create/edit/delete test also passed. Its first run was interrupted; the runner restored the preview profile before a successful retry. Device files, permissions, font scale and temporary display-size override were restored. Synthetic previews are `design/preview/ui-polish-overview-compact-light.png`, `ui-polish-overview-large-dark.png` and `ui-polish-targets-wide-light.png`. This was an emulator UI pass, not a physical-device or full TalkBack audit; no persistence/scoring/dependency changes or release were required.


0.8.0 release preparation: version name 0.8.0 / code 9. The signed production APK passed 121 release JVM tests, 24 host safety checks and release lint with no findings. Packaging verified `com.aft.tracker`, the release version/code, non-debuggable status and the production certificate pinned in `.github/release-signing.sha256`. No toolchain or dependency changes were introduced for this release.

## Design review refinements

The post-0.8.0 design pass preserves the phosphor palette, NVG artwork, Gimme Danger page/section identity and native navigation. Functional `titleLarge` roles use Material's readable UI typography instead of the brand face; the top app bar and monkey banners explicitly retain brand styles.

Overview puts AFT/measurement logging immediately below its banner. Readiness shows a compact three-result summary, with full evidence and configuration separately expandable. Optional dates remain hidden until configured. Monke Focus exposes the next event's concrete passing/goal gap and a practice action without requiring expansion.

The Manual groups its existing sections under References (Guides/Programs), Study (Study cards/WOCS) and Tools (Pace tools/Checklists/Training notes). Existing section keys and saved content are preserved. Continue studying opens due custom-card reviews across decks; the one-shot request is consumed so later manual navigation does not force review mode. Training notes explains where to find separate SOP-linked notes. Manage deck is a visible text action and due-card headings handle singular/plural.

Ruck setup opens as a summary of session type, distance, load, target and clock behavior with its Start action. Edit ruck setup exposes existing controls; invalid Start attempts expand the editor with validation. The same plan validation, permission flow, service and record model remain in use.

AFT, body-measurement and individual-event forms report dirty state from their editable values against a saveable opening snapshot. Both toolbar and system Back use the same discard/keep-editing dialog; untouched or reverted forms exit directly. Opening values and edits survive Activity recreation. Saving still uses the existing repository; no persistence, migration, scoring, dependencies or release versions change in this pass.

Validation for this pass: 121 JVM tests and 24 host safety tests passed; preview app/test APK builds passed. Lint completed with 0 errors and two version-availability advisories (Gradle wrapper and test-only org.json); unrelated dependencies were not upgraded. Five reviewed foreground/background role pairs met 4.5:1 in both base themes (minimum 6.08:1 light and 8.02:1 dark); this is not a full seasonal/accessibility audit.

Fourteen emulator tests passed across records (2), personal tools (6), Manual (1), training library (1), platform/workout controls (1) and WOCS (3). Coverage includes dirty/pristine/reverted entries, toolbar/system Back, Activity recreation, existing record editing, direct due-review navigation, ruck validation, notes/checklist preservation, SOP source links and light/dark/200% text/wide editor layouts. The initial combined shell was interrupted during Manual; its preview snapshot was explicitly restored before independent reruns. A goal-save tap needed a keyboard-resize wait; a WOCS test needed the new References navigation step. Assertions were retained. Completed runs restored preview files, permissions and device settings. Reports: `20261217-161711` (records), `20261217-162255` (Manual/library/platform), and `20261217-162534` (final personal/WOCS). An intermediate personal run timed out at the goal-save tap and is recorded in `20261217-162100`.

Final synthetic screenshots are `design/preview/refined-overview-light.png`, `refined-overview-large-dark.png`, `refined-ruck-light.png`, `refined-ruck-dark.png` and `refined-study-light.png`. Physical-device GPS/battery behavior and a full TalkBack audit were not performed. No commit, publication or release version change was made.

0.8.1 release validation: version name 0.8.1/build 10 metadata and release notes validated; 24 host safety tests and 121 release JVM tests passed. Production assembleRelease/lintRelease passed with 0 lint errors and the same two version-availability advisories. The packaged production APK's certificate matches `.github/release-signing.sha256`. The UI regression coverage above applies to the unchanged interface code in this release.

## Test day, planning, dates and automatic backup (0.9.0)

**Storage.** The active workout lives in its own `active-workout.json`, so a GPS checkpoint no longer rewrites the whole history; `tracker.json` always stores `activeRuck` as null. An older file with an embedded workout is migrated on load, and an unreadable checkpoint is renamed `unreadable-workout.json` without blocking saved records. App storage is compact JSON; exports stay indented. State changes use `MutableStateFlow.update`. Schema 10 adds the date style and the `TWO_MILE_RUN` workout kind; schemas 1–9 import unchanged.

**Two-mile runs.** Finishing a run saves the workout and a linked two-mile AFT practice result (ID `<workout id>.2mr`) in one write. Editing or deleting the run updates or removes that result. Two-mile runs do not count toward four-mile achievements, readiness or course checks. An early stop stays incomplete, including after editing.

**Test day.** `TestDayStore` keeps an unfinished test in device-local preferences, so it survives leaving the screen or process death. Elapsed time uses saved start times rather than counted ticks. Rest defaults (five minutes, ten before the run) are training choices, not an official rule. Finishing opens the normal AFT form for review; nothing is saved before that.

**Dates.** `DateStyle` changes display only. Storage, JSON and CSV keep ISO dates. Entry uses the date picker, so a typed date cannot be ambiguous.

**Automatic backup.** `AutoBackup` uses persisted Storage Access Framework grants and a daily WorkManager job that skips unchanged data. File mode truncates and rewrites one document; folder mode adds a dated copy and prunes only files matching its own name pattern to seven. Grants and settings are device-local. Proton Drive's document provider is read-only, so it is supported through Share backup only.

**Release build.** R8 and resource shrinking are enabled for release. Smoke-test the minified APK on a device after changing dependencies, serialization or reflection; the preview build is not minified.

Verification on December 26, 2026: 133 JVM tests passed per variant with 24 host safety tests; preview and release builds and lint passed (warnings only: newer Gradle/library versions and one KTX suggestion). All ten device flows passed on Android 17 emulators. File and folder backup through the system picker, the unattended daily job, reopening after a restart, the share sheet, a short GPS run and an in-place upgrade from 0.8.1 data were checked by hand, the backup and GPS checks on a minified preview build. Test day and What-if were inspected at 200% text in dark mode. Not checked: Google Drive or Proton Drive with a real account, outdoor GPS distance, battery use and TalkBack.

### 0.9.1 refinements

Push-up taps vibrate; a stronger buzz and a visible, announced warning mean the clock was never started. Reps still count, and opening a saved entry for editing does not warn. When the deadlift is empty, one button fills the latest saved lift (or the 60-point weight without one); nothing is prefilled, so a suggestion cannot be saved by accident. What-if keeps its total pinned above the controls, except with enlarged text or short windows. Data & backups uses one panel (`BackupPanel`) with one status and one main action; Change location replaces the destination without turning backup off, and a cancelled picker keeps the current one.
