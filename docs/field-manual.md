# Monke Field Manual

The Manual is a primary navigation destination. It groups original offline summaries and practical tools; publisher programs and full official instructions open in the browser. No page visits include fitness records or note contents.

## Content and sources

Guide references were checked December 10, 2026. The in-app date belongs to the bundled guide content, not a live policy check. Official references and general training summaries have distinct labels; personal course requirements and notes are separate.

- **Preparation Drill:** ten movements, in the order in ATP 7-22.02 chapter 3. **Recovery Drill:** all eight movements from chapter 16. The official publication is linked through the [Army's current H2F doctrine index](https://www.army.mil/article/295085). The order was cross-checked against Army-hosted [Preparation Drill](https://h2f.army.mil/Portals/141/pdfs/physical/ATP%207-22.02.pdf#page=39) and [Recovery Drill listings](https://home.army.mil/hood/2417/7136/9782/BLC_RUBRIC_ASSESSMENTS.pdf#page=5). The app does not prescribe a universal repetition count or stretch hold; execution, modifications, counts and session-specific repetitions remain in the official instructions.
- **AFT playbooks:** concise event reminders and direct practice-entry actions, linked to [Army AFT demonstrations and guidance](https://www.army.mil/aft/). These do not change scoring, eligibility or alternate-event support.
- **Ruck fundamentals:** original summary of [HPRC load-carriage guidance](https://www.hprc-online.org/physical-fitness/training-performance/load-carriage-strategies-improve-military-fitness), with a link to tracking setup.
- **Recovery and training basics:** brief explanations with further reading in [Army H2F doctrine](https://www.army.mil/article/295085). These are training references, not individualized programs.
- **Programs:** the existing seven curated sources retain focus/free-access filters and source notes. Search and bookmarks apply to both guides and programs; summaries are bundled, full programs are not.

## Tools and personal data

The pace planner solves finish time or pace in miles/km, shows cumulative whole-unit splits and a fractional finish, and reads personal/course presets from current settings. Results are even-pace estimates, rounded for display. Course requirements are not changed by calculations. Strict under-time requirements need a margin. Applying a plan only prefills a ruck or fixed four-mile setup; the user still starts GPS explicitly. New plans cannot be applied while a workout is active.

Ruck, run, AFT and course checklists start with editable personal-preparation templates. Entries have stable IDs; users can add/edit/remove items, check them off and uncheck all without losing custom text. Edit controls are hidden during ordinary use. A checked box does not establish course eligibility.

Notes have an explicit Save action and an unsaved indicator. Section state retains drafts when switching sections or recreating the activity; only saved text is durable across a fresh launch and included in backups. Each note is limited to 20,000 characters; each checklist has up to 60 items of 200 characters. Bookmarks use stable guide/program IDs and are limited to 200 entries.

## Persistence and imports

Schema 7 adds `manual` to the existing atomic tracker file. It contains saved notes, bookmarks, checklist text and checked state. Schemas 1–6 load with default Manual data and preserve existing records/settings. Invalid or incomplete schema 7 Manual data is rejected before replacement. Older app versions cannot read schema 7.

JSON export, full replacement and pre-import recovery include Manual data. Merge remains history-only and preserves the current Manual; deleting or undoing a fitness record does not change it. CSV remains a fitness-history export and excludes notes/checklists/bookmarks.

Host tests cover migrations, malformed imports, merge/replacement behavior, unit conversions, finish boundaries, fractional splits and search/bookmarks. The `manual` device flow checks drill references, bookmarks/search, checklist writes, note persistence/drafts, pace handoff, correct AFT practice events and light/enlarged-text rendering. Use the isolated preview runner described in [development.md](development.md).

Validation on December 10, 2026: preview build and lint passed with 83 JVM tests and 17 host safety tests. Manual, program-library, import/recovery and platform-tracking flows passed independently on an isolated Android 17 emulator. Phone light/dark, 200% text and the program library's tablet rail were inspected. Sample screenshots use the `design/preview/field-manual-` prefix. These checks exercise emulator flows, not outdoor GPS performance.
