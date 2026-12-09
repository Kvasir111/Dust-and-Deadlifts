# Dust & Deadlifts for Android

A native Kotlin / Jetpack Compose app for tracking your own Army Fitness Tests, body measurements, rucks and four-mile runs. Android 8.0 (API 26) or later.

[Download the latest APK](https://github.com/Kvasir111/Dust-and-Deadlifts/releases/latest) — available after the first release is published. Expand **Assets** and select the `.apk`; no Android Studio or compilation is needed.

## Features

- Log, edit and delete five-event AFTs: deadlift, hand-release push-ups, sprint-drag-carry, plank and two-mile run.
- Calculate event points and total scores from the supplied Army scoring PDF, including all ten age bands and General male, General female and Combat standards.
- Store the test date, age, standard, raw results, scoring-table version and notes for every test.
- Track height, waist, WHtR, optional weight and independently measured body fat percentage.
- Choose inches/pounds or centimeters/kilograms for body measurements. Deadlift always uses pounds.
- View your latest results and change from the previous entry, plus full editable history.
- Choose Automatic, Light or Dark appearance in Settings. Changes apply immediately and persist across restarts; Automatic follows the device theme. Older saves default to Automatic.
- Use scalable text and native Material controls.
- Export and restore JSON backups through Android's document picker.
- Track GPS rucks and four-mile runs, or log completed workouts without location access.
- Edit saved rucks, record load/terrain/notes, and view mile/km splits with optional offline audio cues.
- Label practice versus record events and filter Overview charts by session type.
- Configure course requirements and separate personal goals; optionally require the combat AFT standard.
- Enable weekly in-app backup reminders and voluntarily export spreadsheet-friendly CSV history.

Records stay in private app storage. Internet access is used only for optional GitHub release checks; no fitness records, measurements, identifiers or analytics are uploaded by the app. GitHub receives normal connection information such as the device's IP address. Android automatic backup is disabled. Uninstalling the app deletes local records. Export a backup to preserve them. Exported JSON contains your measurements in plain text, so choose its location accordingly.

## Open and build

Open this directory in Android Studio. Use JDK 21 (the pinned Gradle daemon uses JetBrains JBR 21) and install Android SDK Platform 35. The app compiles to Java 17 bytecode. Let Gradle sync, select an Android device or emulator (API 26+), and press Run.

From a terminal with `JAVA_HOME` pointing at JDK 21 and `ANDROID_HOME` pointing at your SDK:

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`. Install it on a connected device using `adb install -r app/build/outputs/apk/debug/app-debug.apk`. This is a debug build. For class distribution through GitHub, use a permanently signed release APK as described below.

The project pins AGP 8.13.2, Gradle 8.13, Kotlin 2.1.20 and Compose BOM 2025.04.01 for a reproducible starting point.

For an isolated visual preview alongside an already installed app (including one signed with a different debug key):

```sh
./gradlew -PpreviewBuild=true :app:assembleDebug
```

This uses the separate package `com.aft.tracker.preview`. A normal build retains `com.aft.tracker` and reads older saved data.

## Visual design

The white and phosphor-green theme uses bright green for primary actions and selection, dark green for text on white, and charcoal surfaces in system dark mode. Color, type and shape roles live in `Theme.kt`. Score readouts use monospace; section labels are quieter than the values they describe. Large text on narrow phones uses two rows of labeled navigation controls.

The Refactoring UI review checked hierarchy, action emphasis, grouping, component consistency and readable foreground/background pairs. The review corrected mismatched button shapes and wrapped navigation labels at 200% font size. Primary text and status pairs exceed 4.5:1 contrast in both themes; phosphor buttons use dark text at 12.5:1. Native buttons keep ripple feedback, enabled states and accessibility semantics.

Screenshots with sample data: [light](design/preview/overview-light.png), [dark](design/preview/overview-dark.png), [large text](design/preview/overview-large-text.png), [landscape](design/preview/overview-landscape.png).

## Scoring and policy scope

AFT tables come from the included `AFT_Scoring_Scales_250601.pdf`, approved May 15, 2025, effective June 1, 2025. No interpolated points: a result earns the highest threshold it meets. Sparse table cells stay blank. Combat uses the PDF's M | C columns. General requires 300 total; Combat requires 350; both require 60 points in each event. Age and standard are captured on the test itself rather than recalculated from your current profile.

This first version supports standard five-event AFTs. Alternate aerobic events, medical profiles, exemptions, historical ACFT scoring and Combat Field Test scoring are outside its scope. It does not submit records to Army systems.

## Ruck tracker

Open **Track → Ruck**, choose miles or kilometers, and enter an optional distance goal. Choose **Target pace** (minutes:seconds per selected unit), **Target finish time** (hours:minutes:seconds, requiring a distance), or **Distance only**. For example, 12 miles in 3:00:00 corresponds to 15:00 per mile.

**Start ruck** requests precise location and notification access in context. Android device location must be on. GPS distance, elapsed time and average pace update while tracking; the notification offers Pause for practice rucks or opens the active continuous event. Tracking uses an Android location foreground service and continues with the app backgrounded or the screen off. No Internet permission is required. If notifications are disabled, the tracker can still run and its controls remain in the app.

For practice rucks, Pause excludes paused time and resets the GPS anchor, so moving while paused does not add distance on resume. Average pace appears after 20 meters of accepted movement. Goal feedback compares elapsed time with the target pace at the distance covered and projects finish time for distance goals. Practice rucks continue after the goal distance. Record rucks use a continuous clock and automatically save at their planned distance. Finish & save adds the session and its original unit/goal to history; discard and delete require confirmation.

The GPS filter rejects stale fixes, accuracy worse than 25 m, small drift and implausible jumps. It resets after long signal gaps rather than joining the missing segment. Time continues through signal loss, so distance and pace should be treated as estimates. Distance, time, goals, metadata and estimated splits are saved, without coordinates or a route. Real outdoor phone testing is still needed to assess GPS accuracy and device-specific power management.

An active ruck checkpoints approximately every ten seconds. If Android stops the process or the device restarts, the last checkpoint reopens paused for practice rucks; continuous record events are interrupted and cannot resume. The time since that checkpoint is not guessed. Resume explicitly to restart a practice ruck. There may be up to about ten seconds of uncheckpointed progress after abrupt termination. Backup schema 4 includes history, metadata, course requirements, goals, splits and an active checkpoint; schema 1–3 backups still import. Restored active checkpoints are paused, and restoring a backup is blocked until the current ruck is finished or discarded.

The Activity and foreground service share a repository with one serialized writer, so live ruck updates cannot overwrite profile, AFT or body measurement changes.

Initial ruck verification: 16 JVM tests passed, covering existing fitness/body features plus unit conversion, goal calculations, validation, GPS filtering/reset behavior and backup migration. Direct emulator checks exercised denied location, simulated movement, background and screen-off tracking, fixed pause time, resume without bridging paused movement, process termination/recovery, and history saved with both mile/pace and kilometer/finish-time goals. These use simulated coordinates, not an outdoor route.

Preview screenshots: [plan](design/preview/ruck-plan-light.png), [active ruck](design/preview/ruck-active.png), [large text](design/preview/ruck-large-text.png), [history](design/preview/ruck-history.png).

Android implementation references: [location foreground services](https://developer.android.com/develop/background-work/services/fgs/service-types#location), [runtime location permissions](https://developer.android.com/develop/sensors-and-location/location/permissions/runtime).

WHtR is waist divided by height. Army Directive 2026-13 establishes a threshold strictly below 0.55. Exactly 0.55 is not below the threshold. The app shows three decimal places and bases its feedback on the unrounded ratio. Near the boundary, a displayed 0.550 may therefore carry different feedback depending on the entered measurements. Follow official measurement, rounding and recording procedures for an official assessment; these are personal tracking results. WHtR is not an estimate of body fat percentage. Optional body fat is entered from a separate assessment.

Sources reviewed December 7, 2026:

- [Army AFT guidance](https://www.army.mil/aft/)
- [Army body composition policy and resources](https://www.army.mil/tellyourformation/index.html)
- [Army announcement of WHtR standards](https://www.army.mil/article/293753/army_modifies_body_composition_program_adopts_waist_to_height_ratio)

## Data and verification

Data is stored as schema-versioned JSON using `AtomicFile`. Reads and writes occur on an IO dispatcher. Invalid backups are rejected before replacing current records. A read failure preserves the existing file and opens a recovery screen instead of silently resetting data. Restoring a valid backup replaces the current records and profile after confirmation.

The scoring CSV has 397 rows across five events and 20 age/sex columns. Rebuild it with Python 3 and `pypdf`:

```sh
python -m pip install pypdf
python scripts/extract_scores.py
```

The extraction script validates row coverage, duplicate rows, time formatting and threshold ordering in every column. Unit tests cover representative PDF values, sparse scores, age-band boundaries, pass/fail rules, time validation, WHtR boundaries, backup round trips and invalid-backup rejection.

The initial debug APK build and all nine JVM unit tests passed. During the styling update, rendered empty and populated states were inspected on a running emulator in light and dark mode, narrow portrait with 200% text, and landscape. TalkBack remains unverified. The existing automated Android workflow is currently blocked by the old test library's `InputManager.getInstance` reflection call, which is unavailable on the running Android 17 emulator; this fails before the test flow begins. Lint reports zero errors, with advisory warnings about newer SDK and dependency versions.

To run the included UI workflow on a fresh connected emulator:

```sh
./gradlew :app:connectedDebugAndroidTest
```

It exercises AFT entry, scoring, activity recreation, editing and deletion, then body measurement entry at the 0.55 boundary, editing and deletion.

PDF SHA-256: `572ee5afe149add73e951c404ee2f120cd98a2746b2888746a6012009a7c366d`.


### Four-mile run tracker

Open **Track → 4-mile run** to log a dated completed time or start a GPS run. The distance is fixed at four miles (6.437376 km). Targets default to 40:00, with a 36:00 preset and an editable minutes:seconds field. The training target is saved with each entry. Completed runs show target met or over target; short or interrupted runs show incomplete. Manual and GPS records are labeled separately and included in JSON backups.

Course guidance varies: [Texas accelerated OCS](https://tmd.texas.gov/accelerated-ocs) lists 40 minutes, while the [June 2025 federal OCS assessment plan](https://www.benning.army.mil/INFANTRY/199th/OCS/Content/PDF/20250528%20OCS%20ISAP%2001%20JUN%2025%20%28RC6%20Signed%29.pdf) lists 36 minutes. The app does not label either target as a universal OCS/WOCS qualification standard; follow your current course guidance.

GPS runs use the ruck tracker's foreground location service and filtering, with a continuous clock and no pause/resume. At the first accepted GPS fix reaching four miles, tracking stops and the run is saved automatically. Completion time and distance are GPS estimates; distance may slightly exceed four miles at that fix. Stops and GPS signal loss keep the clock running. An interrupted process recovers an incomplete run at its last checkpoint; save or discard it before starting again. Practice rucks offer pause/resume; record rucks are continuous. Backup schema 4 reads prior schema 1–3 backups, defaulting missing event labels to Unspecified and missing workout kinds to Ruck.

Run validation: all 21 JVM tests and debug build passed; Android lint reports zero errors. Direct emulator checks covered manual entry and target status, accepted GPS movement, early finish as incomplete, automatic finish using a near-four-mile seeded test session plus simulated movement, and killed-process recovery without resume. The run interface was reviewed in light/dark themes and at 200% text, including starting and stopping with enlarged text. The synthetic near-finish record was removed afterward. These checks do not replace outdoor GPS testing on a physical phone.

Run previews: [light](design/preview/four-mile-plan-light.png), [dark](design/preview/four-mile-plan-dark.png), [large text](design/preview/four-mile-large-text.png), [history](design/preview/four-mile-history.png).

### Overview progress charts

Overview includes **Progress over time**, with category and metric selectors for AFT totals, each AFT event's points and raw result, waist-to-height ratio, waist, height, weight, measured body fat, ruck distance/elapsed time/average pace/load, and completed four-mile run time/pace. Charts use all saved dates on a linear time axis and the profile's current measurement units. Tap a point or use Previous/Next record to inspect its exact value and date; Show all recorded values provides a text alternative. First-to-latest change is shown without assuming every increase is an improvement. Empty and single-record histories have explicit guidance.

Every newly saved test, measurement, or workout remains a separate historical record. Editing an existing AFT or measurement updates that selected record; deleting removes it after confirmation. Optional missing body values are omitted from their chart rather than treated as zero. Ruck pace needs at least 20 m, and different routes can affect comparisons. Four-mile trend charts include completed, uninterrupted runs only; early and interrupted runs remain visible in Track history. AFT scores use each record's own age and standard, and raw event results can be selected for comparison across standards. Existing JSON records and backups require no migration for charts.

History-chart validation: 26 JVM tests pass and Android lint reports zero errors. Direct preview-emulator checks used multi-month fixtures across all four categories, verified metric selection, native Previous/Next browsing, plotted-point selection, the values list, light/dark rendering, enlarged text and an empty history. Original preview records and preferences were restored after testing. The chart data tests cover same-date observations, chronological sorting, backup retention, historical AFT standards, missing optional measurements, unit conversion, completed-run filtering and flat/empty chart bounds.

Overview previews: [dark](design/preview/trends-aft-dark.png), [light](design/preview/trends-aft-light.png), [chart detail](design/preview/trends-chart-detail.png), [large text](design/preview/trends-large-text.png).


### Personal class training — version 0.2.0

Each user tracks only themselves. Class defaults, supplied by the user, are a four-mile run in **40:00 or less**, a ruck of **6.2 miles with at least 48 lb in strictly under 1:45:00**, and a passing AFT (combat standard when Combat job is enabled). These are editable course settings, not a claim that all WOCS/OCS programs use identical requirements. Personal run/ruck finish and AFT point goals are separate. New GPS and manual workouts save a requirements snapshot so future Settings edits do not alter historical feedback.

Use **Track → Ruck → Log an untracked ruck** for a dated completed result, distance, full elapsed time, actual load, terrain and notes. Both GPS and manual rucks have an Edit ruck action. Metadata-only edits preserve GPS distance/time/splits; changes to distance, elapsed time or date label the result Edited GPS and remove invalidated splits. Editing preserves that record's ID and every other record. Original interruption and pause information remains; logging a separate manual completed result is available when appropriate.

New AFTs, body measurements and workouts are explicitly Practice or Record event. Older entries remain Unspecified until the user edits them. Overview charts can filter All/Practice/Record/Unspecified, and ruck load has its own metric. Practice GPS rucks may pause, with paused time excluded. Record GPS rucks and all four-mile GPS runs have continuous clocks with no pause/resume; they automatically save on reaching the planned distance. Early stops and interrupted events remain in history as incomplete. A paused GPS practice ruck cannot be treated as meeting continuous course requirements. Manual record times are entered as the full clock time.

Completed mile/km boundaries generate cumulative split timestamps, with crossing times estimated between accepted GPS movement fixes. The history shows interval and total times plus the final partial segment. Splits checkpoint immediately. Older recovered workouts can start with partial split history; the app labels missing earlier splits rather than inventing them. Optional audio cues announce the split, total time, average pace and ahead/behind target feedback. Audio uses an installed offline English Android TTS voice and media volume; Test audio cues in Settings confirms initialization/playback or explains an unavailable voice. Speech failures do not stop GPS or saving. No routes are stored.

**Settings → Tracking & backups** controls audio defaults and a weekly in-app backup reminder. Overview shows the reminder when saved history has no exported JSON backup or the last successful JSON export is at least seven days old. A successful JSON export updates the backup timestamp; CSV does not. **Export CSV history** uses Android's document picker and exports one metric per row, with invariant units, event labels, workout sources and notes. There is no automatic sharing, class roster, account, cloud sync or analytics. JSON remains the restorable full backup.

Version 0.2.0 validation: all 33 JVM tests pass and Android lint reports zero errors. Emulator checks covered untracked ruck entry, same-ID corrections, record-event chart filtering, separate course/personal-goal persistence, successful offline TTS test playback, CSV and JSON document-picker exports with file-content verification, and backup timestamp/reminder behavior. Simulated GPS checks covered crossing a mile boundary, immediate split persistence, practice pause/resume, continuous record-ruck controls, automatic completion at the planned ruck distance, and process interruption recovering an incomplete non-resumable record ruck. UI review covered light/dark themes and 200% text. Existing preview records/preferences were restored exactly, test exports removed, and no workout left active. Real outdoor phone testing remains necessary for GPS accuracy, audio volume and device power management.

Class-training previews: [course settings](design/preview/class-course-settings-dark.png), [manual ruck](design/preview/class-manual-ruck-dark.png), [light](design/preview/class-manual-ruck-light.png), [large text](design/preview/class-manual-large-text.png), [record history filter](design/preview/class-record-ruck-history.png), [interrupted event](design/preview/class-record-interruption.png).

### Achievements — version 0.3.0

Open **Overview → Achievements** for a private collection of 30 badges, category filters, an Unlocked only switch, exact criteria, progress, earliest qualifying dates and the supporting result. The Within reach card highlights a locked milestone with the most progress. **Settings → Achievements** controls celebrations; disabling them keeps tracking progress. Newly earned badges celebrate together, once per badge, after the active workout ends. Existing history and imported backups populate the collection quietly.

| Area | Badges and criteria |
| --- | --- |
| Getting started | **First Formation:** first complete AFT. **Boots on the Ground:** first ruck of at least one mile. **Four on the Floor:** first completed four-mile run. **Data, Not Guesswork:** first body measurement. **Well Rounded:** all four activity types above. **Future You Says Thanks:** successful JSON backup. |
| AFT | **Green Across the Board:** passing total and every event minimum. **Combat Ready:** pass a test explicitly scored with the combat standard. **Four Hundred Club**, **High Voltage**, **Maxed Out:** passing totals of at least 400, 450 and 500. **Built, Not Born:** improve 20 points over an earlier date under the same scoring age band, standard and table version. **Ready on Repeat:** passing tests on three different dates. |
| Four-mile run | **Breaking Forty**, **Nine-Minute Club**, **Eight-Minute Club:** strictly under 40:00, 36:00 and 32:00. **Minute Hand:** improve by at least 60 seconds over a run on an earlier date. **Four-Mile Regular:** finish on five different dates. **Beat the Brief:** meet the personal finish target saved with that run. |
| Ruck | **Pack the Standard**, **Steady Under Load**, **Dust in the Rearview:** at least 6.2 miles with at least 48 lb, strictly under 1:45:00, 1:40:00 and 1:30:00. **Long Haul:** one 10-mile ruck. **Boot Leather**, **Mile Collector:** 25 and 100 cumulative ruck miles. |
| Consistency | **Three Good Days:** three training dates in any inclusive 14-day window. **Showing Up:** 10 distinct training dates. **Dust & Discipline:** training in four consecutive Monday–Sunday weeks. **The Long Game:** 12 distinct training weeks, not necessarily consecutive. **Trend Setter:** four body measurement dates spaced at least seven days apart. |

Training dates count AFTs, rucks of at least one mile, or completed four-mile runs. Multiple entries on one day do not multiply consistency credit. Past qualifying periods remain earned even after a break. Body badges reward recording measurements rather than a weight or body-fat target.

Practice, record events and manual entries count. Active, running, interrupted and incomplete four-mile sessions cannot earn workout badges. Timed rucks require an actual recorded load and unpaused continuous timing; older GPS entries with unspecified timing are excluded. Paused practice rucks can contribute distance milestones. A run of exactly 40:00 can meet the default course requirement but does not earn the strictly-under-40 achievement. Fixed time/load milestones stay unchanged when course settings change; Beat the Brief uses the run's saved goal.

Eligibility is derived from saved history, so editing or deleting a record can revoke a badge or change its qualifying date. Seen badge IDs persist to prevent repeated celebrations after re-earning. Backup schema **5** includes celebration preferences, seen IDs and the first known successful backup timestamp; schema 1–4 files remain readable. Achievements are calculated locally without accounts or sharing. GitHub app-update checks are separate and described below. Achievements are personal milestones rather than official qualifications.

Version 0.3.0 validation: **42 JVM tests pass**, including nine new achievement tests for scoring minima, combat eligibility, strict run/ruck thresholds, incomplete/interrupted/paused sessions, saved goals, comparable improvements, calendar windows across years, distinct-day credit, cumulative distances, measurement spacing, revocation, once-only acknowledgments and schema 1–5 compatibility. Android lint reports zero errors (11 existing advisory warnings). Direct preview-emulator checks verified quiet migration while preserving original record values, category and earned-only filters, native manual-run saving with grouped unlocks, acknowledgment persistence after restart, the celebration preference suppressing popups while retaining earned badges, and rendering in light/dark themes and at 200% text. Original preview data was restored byte for byte with the app stopped; synthetic records were removed. Existing Android instrumentation-library incompatibility with the emulator remains as documented above.

Achievement previews: [dark](design/preview/achievements-dark.png), [light](design/preview/achievements-light.png), [large text](design/preview/achievements-large-text.png), [unlock celebration](design/preview/achievements-celebration-light.png), [settings](design/preview/achievements-settings.png), [earned run badge](design/preview/achievements-earned-run.png).

### Trail Veteran launcher icon

The selected four-tube night-vision monkey is now the app's launcher icon. Its transparent foreground is `app/src/main/res/drawable-nodpi/ic_launcher_mascot.png`, layered over an evergreen background through `mipmap-anydpi-v26/ic_launcher.xml`. The regular and round manifest icons share this adaptive asset. An 18% foreground inset keeps the visible artwork inside the central 66 dp safe circle on the 108 dp canvas, following [Android adaptive icon guidance](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive). Inspection of alpha values measured a maximum visible radius of 31.11 dp against the 33 dp safe radius. The existing minimum SDK is 26, so no pre-adaptive fallback is needed.

The source concept remains in `design/icon-concepts/monkey-rugged.png`; the built-in imagegen background-extraction prompt is saved in `design/branding/trail-veteran-prompt.txt`. The previous star vector is retained in `design/branding/previous-launcher.xml`. Preview build and lint passed with zero lint errors. The preview APK was installed independently of the original app, its circular launcher rendering was inspected, and saved preview records were verified unchanged. [Emulator launcher preview](design/preview/trail-veteran-launcher.png).

### Monke theme — version 0.3.1

Trail Veteran now appears inside the app as a training companion. Section banners pair themed names with explicit functional labels, and the bottom navigation and record-entry actions retain their existing names.

| Section | Banner title | Artwork |
| --- | --- | --- |
| Overview | Monke Evolution | Original four-tube mascot head |
| Army Fitness Test | Primate Performance | Mascot holding a barbell |
| Body composition | Know Your Monke | Original mascot head |
| Ruck tracker | Ruck & Roll | Mascot walking with a rucksack |
| Four-mile run | Monke in Motion | Mascot jogging |
| Settings | Base Camp | Original mascot head |
| Achievements | Primate Honors | Barbell mascot |

The reusable `MonkeBanner` uses existing Material theme colors; it stacks artwork and headings on narrow layouts or with enlarged text. Active workouts and short landscape windows use a compact header so their controls remain prominent. New illustrations are decorative and excluded from the accessibility tree. Titles retain native heading semantics, images use Fit scaling, and text sits beside artwork rather than over it. No additional animation, network access, tracking, sound or data migrations were added. Banner foreground/background text contrast measures 10.63:1 in light mode and 10.66:1 in dark mode.

Empty histories have themed encouragement with clear next steps. Achievement celebrations show the mascot and **Monke leveled up!**, followed by the actual unlock count and criteria; all existing acknowledgment and celebration settings remain intact. Scoring, measurements, workout timers, requirements and historical records retain their existing behavior.

The three transparent pose assets are `app/src/main/res/drawable-nodpi/mascot_strength.png`, `mascot_ruck.png` and `mascot_run.png`. They were generated with the built-in imagegen tool using the selected Trail Veteran artwork as reference; prompts are saved in `design/branding/monke-theme-prompts.txt`.

Version 0.3.1 validation: standard and isolated preview debug builds passed, **42 JVM tests passed**, and lint reported zero errors. Native emulator review covered all seven banner contexts in light/dark mode, 200% text with motion disabled, a 320 dp phone window, landscape and a tablet-sized window. Follow-up refinements verified that the run start button is visible in the normal phone layout and that landscape uses compact banners. A real manual run save displayed the themed achievement celebration and persisted its acknowledgment. Empty AFT/body histories and a recovered paused-practice ruck were inspected; the compact ruck header retained the Resume action in view. Original preview data was restored byte for byte with the app stopped; device size, density, rotation, font and animation settings were restored, and no synthetic records or active workout remain. TalkBack was not exercised; the existing instrumentation-library compatibility limitation remains documented above.

Monke previews: [overview dark](design/preview/monke-overview-dark.png), [overview light](design/preview/monke-overview-light.png), [AFT](design/preview/monke-aft-dark.png), [body](design/preview/monke-body-dark.png), [ruck](design/preview/monke-track-dark.png), [run](design/preview/monke-run-light.png), [settings](design/preview/monke-settings-dark.png), [achievements](design/preview/monke-achievements-dark.png), [celebration](design/preview/monke-achievement-celebration.png), [large text](design/preview/monke-overview-large-text.png), [small phone](design/preview/monke-small-phone.png), [landscape](design/preview/monke-landscape.png), [tablet](design/preview/monke-tablet.png), [active workout](design/preview/monke-active-compact.png), [empty measurements](design/preview/monke-body-empty.png).

## First GitHub release

A GitHub **Release** is a versioned download page. Its **Assets** list can contain an APK that users install directly. GitHub's automatically generated Source code ZIP/tar.gz files are for developers; class members should download the APK. Your repository is `Kvasir111/Dust-and-Deadlifts` and must remain public for unauthenticated in-app checks. No release has been published as part of this setup.

### 1. Create your permanent signing key once

In Android Studio, open **Build → Generate Signed App Bundle / APK → APK → Next → Create new…**. Save the keystore outside this Git repository, for example in a private `android-keys` directory. Choose an alias such as `dust-and-deadlifts` (`key0` is also fine), strong passwords stored in your password manager, and a long validity period (at least 25 years). Save the key; you can cancel the build wizard after creating it because the script below builds the APK.

Keep a secure backup of the keystore, alias and passwords. Future APKs must use this same key so Android can update the installed app while retaining its records. Losing this key can mean users must reinstall and restore backups. Never attach the key or passwords to a release, commit them, or paste them into chat. The first public release should use this key rather than the emulator's debug key. There are currently no phone installs to migrate.

### 2. Configure signing locally

Copy `keystore.properties.example` to **`keystore.properties`** in the repository root and replace all four placeholder values with your keystore's absolute path, passwords and alias. This private file and common key-file extensions are ignored by Git. Protect the properties file locally (`chmod 600 keystore.properties` on Linux). Java properties treat backslashes as escapes, so escape backslashes if they occur in a password or path.

### 3. Build the downloadable files

Use Android Studio's Terminal in this project. Set `JAVA_HOME` to your JDK 21 if needed; the existing local installation is `/var/home/kvasir/.jdks/jbr-21.0.11`. Then run:

```sh
./scripts/prepare-release.sh
```

This builds the production release variant, runs release unit tests and lint, verifies the APK signature, rejects unsigned/debug/preview packages, and creates:

```text
app/build/outputs/github/Dust-and-Deadlifts-0.4.0.apk
app/build/outputs/github/Dust-and-Deadlifts-0.4.0.apk.sha256
```

If you already clicked Finish in Android Studio's signing wizard, you can package that signed APK without creating `keystore.properties` or entering passwords again:

```sh
python3 scripts/package_release.py --metadata app/release/output-metadata.json
```

Use the actual alias saved in the keystore if you later configure `keystore.properties`; do not change aliases just to match an example.

It also prints the public signing-certificate fingerprint. Keep a copy of that fingerprint for comparison on future builds. The `.sha256` file is an optional download-integrity checksum. Only distribute an APK produced using your permanent key. Do not upload `app-debug.apk` or `app-release-unsigned.apk`.

Install the signed APK on your own phone first and try logging/exporting/restoring a record. Android may ask you to allow installs from the browser or file app you use to open it. Keep that permission limited to the source you use. Downloading an APK does not install it automatically.

### 4. Commit and push the release-ready source

Review the changes in Android Studio's Git window, **Commit**, then **Push** to `main`. Check that no signing files or passwords appear in the changes. The release tag should point to the source used to build the APK.

### 5. Create the release on GitHub

1. Open [the new-release form](https://github.com/Kvasir111/Dust-and-Deadlifts/releases/new).
2. Under **Choose a tag**, enter **`v0.4.0`**, choose to create the new tag, and select `main` as the target.
3. Set the title to **Dust & Deadlifts v0.4.0**.
4. Add release notes, for example:

   ```text
   First public release of Dust & Deadlifts.
   - AFT scores, body composition, GPS/manual rucks and four-mile runs.
   - Progress charts, achievements, and the Trail Veteran monke theme.
   - Optional GitHub update checks and background alerts.
   Requires Android 8.0 or newer.
   Download Dust-and-Deadlifts-0.4.0.apk under Assets to install.
   Fitness records stay on your device. Export a JSON backup before uninstalling.
   ```

5. Drag in **`Dust-and-Deadlifts-0.4.0.apk`** and its `.sha256` file. Wait for both uploads to finish.
6. Keep **pre-release** unchecked and select **Set as the latest release** if offered. Stable in-app checks intentionally ignore drafts and prereleases.
7. **Save draft** first if you want to review everything, then **Publish release**. Nothing is downloadable publicly until you publish.

Share this permanent link with the class:

**https://github.com/Kvasir111/Dust-and-Deadlifts/releases/latest**

Users expand **Assets**, download the APK, open it and approve Android's installation prompt. They do not need a GitHub account, Android Studio or the source-code archives. Future properly signed installs update the app in place; do not tell users to uninstall to update.

### 6. Publish subsequent versions

In `app/build.gradle.kts`, increase **both** fields for every release. For example:

```kotlin
versionCode = 6
versionName = "0.4.1"
```

Build again with the same keystore, test, commit and push, then create tag **`v0.4.1`**, attach the newly produced **`Dust-and-Deadlifts-0.4.1.apk`**, and publish it as the latest stable release. Do not reuse an old APK under a new tag or edit a published version's contents. The tag, APK filename and APK's own version must agree. The helper packages the version currently built; no hardcoded renaming is needed.

When all phones are on the first signed release, a useful verification is installing your next signed version over it and confirming an existing test record remains. The initial v0.4.0 app will correctly report up to date when v0.4.0 is latest; a later stable version triggers the update flow.

References: [GitHub release instructions](https://docs.github.com/en/repositories/releasing-projects-on-github/managing-releases-in-a-repository), [Android app signing](https://developer.android.com/studio/publish/app-signing).

## In-app updates — version 0.4.0

**Settings → App updates** includes manual checks, automatic checks on app open (enabled by default, throttled to once per 24 hours), and optional background update alerts (off by default). Background alerts request Android notification permission when enabled on Android 13+, then use network-constrained WorkManager work approximately daily. Android battery settings, network availability, force-stopping the app and shared GitHub API rate limits can delay checks. This is polling, not an instant push service. After a successful notification the same release is not notified again. Failed checks do not affect workouts or saved records.

The overview displays **A fresh evolution** for a newer release. **Later** hides that version's banner; the release remains accessible in Settings and a later version can show a new banner. Notifications and update buttons open the official GitHub release page in a browser; the user chooses the APK and approves installation. The app does not install or silently download APKs, request installer privileges, or send fitness information to GitHub. Users may also select **Watch → Custom → Releases** on GitHub to receive GitHub's own release notifications with a GitHub account.

Only complete stable releases from `Kvasir111/Dust-and-Deadlifts` qualify. Release tags use `vMAJOR.MINOR.PATCH`; an uploaded, nonempty APK named `Dust-and-Deadlifts-MAJOR.MINOR.PATCH.apk` must have the exact expected HTTPS GitHub download URL. Numeric version comparison handles 0.10.0 correctly. The app uses the public latest-release endpoint without embedding tokens. No published release yet, a release without its APK, rate limiting, offline operation and malformed responses have explicit status messages. A cached update can still be viewed after network failure.

Update preferences/cache are device-local SharedPreferences and are excluded from fitness JSON backups. Fitness backup schema remains 5. WorkManager uses its own local scheduling database and separate notification channel from active workouts. All existing GPS permissions and workout controls remain unchanged. For public-release setup no GitHub account settings, credentials, tags or releases have been changed automatically.

Version 0.4.0 validation: preview debug and production release variants build; **49 unit tests pass in each variant**, and debug/release lint report zero errors. Seven new tests cover numeric version comparison, stable-release eligibility, asset completion/naming, official URL restrictions, mixed assets and daily-check timing. Live emulator checks verified the real GitHub 404/no-release response, manual checks, opt-in WorkManager scheduling, automatic-check disable/cancel behavior, a locally cached future-version banner, persistent Later dismissal and the official release-page action. Original fitness records and update preferences were restored, and no fake release was published. Actual notification delivery for a newly published release remains to be checked after the first release exists. Release helpers were syntax-checked; missing-key and unsigned-APK guards were exercised successfully. At initial setup, the release build was unsigned pending the owner's permanent key. The owner subsequently built a signed production APK in Android Studio; its real package/version, non-debuggable status and signature were verified, and v0.4.0 APK/checksum downloads were packaged in `app/build/outputs/github/`. No tag, commit, push or public release was created by this setup.

Update previews: [Settings](design/preview/updates-settings-no-release.png), [cached test update banner](design/preview/updates-banner-dark.png). The banner screenshot uses a local v9.0.0 fixture solely for testing; that version does not exist publicly.
