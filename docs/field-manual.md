# Monke Field Manual

The Manual is a primary navigation destination. It groups original offline summaries and practical tools; publisher programs and full official instructions open in the browser. No page visits include fitness records or note contents.

## Content and sources

Guide references were checked December 10, 2026. The in-app date belongs to the bundled guide content, not a live policy check. Official references and general training summaries have distinct labels; personal course requirements and notes are separate.

- **Preparation Drill:** ten movements, in the order in ATP 7-22.02 chapter 3. **Recovery Drill:** all eight movements from chapter 16. The official publication is linked through the [Army's current H2F doctrine index](https://www.army.mil/article/295085). The order was cross-checked against Army-hosted [Preparation Drill](https://h2f.army.mil/Portals/141/pdfs/physical/ATP%207-22.02.pdf#page=39) and [Recovery Drill listings](https://home.army.mil/hood/2417/7136/9782/BLC_RUBRIC_ASSESSMENTS.pdf#page=5). The app does not prescribe a universal repetition count or stretch hold; execution, modifications, counts and session-specific repetitions remain in the official instructions.
- **AFT playbooks:** concise event reminders and direct practice-entry actions, linked to [Army AFT demonstrations and guidance](https://www.army.mil/aft/). These do not change scoring, eligibility or alternate-event support.
- **Ruck fundamentals:** original summary of [HPRC load-carriage guidance](https://www.hprc-online.org/physical-fitness/training-performance/load-carriage-strategies-improve-military-fitness), with a link to tracking setup.
- **Recovery and training basics:** brief explanations with further reading in [Army H2F doctrine](https://www.army.mil/article/295085). These are training references, not individualized programs.
- **Programs:** the existing seven curated sources retain focus/free-access filters and source notes. Search and bookmarks apply to both guides and programs; summaries are bundled, full programs are not.
- **WOCS study:** the warrant officer definition is transcribed verbatim from the class reference image supplied on December 11, 2026. Its six paragraphs retain their spelling, punctuation and order, including “throughout their career” and “tiered, progressive assignments and education.” It is labeled class-provided material, without an invented official URL or policy-review date. The WOCS section and its searchable Guides entry share the same text and bookmark. Read mode supports text selection; recall mode shows one sentence at a time with optional opening-word hints and hide/reveal controls. Moving between sentences hides the answer and resets its hint. Mode, sentence and reveal state survive section switching and activity recreation; they are study UI state, not fitness records, readiness evidence or achievement credit. No backup schema change is needed.

## Tools and personal data

### Personal SOP shelf

**Manual → WOCS → SOP references** has separate slots for the Barracks SOP and WOC SOP. Import a PDF from the system file picker; the app keeps a private offline copy. The reader provides previous/next page, PDF page jump, 2× zoom with scrolling, and an external PDF-app action for search, selectable text and accessibility. The built-in page images do not expose document text to screen readers. Page and zoom state survive activity recreation while the reader is open; page numbers refer to PDF pages, including covers, rather than printed page labels.

The supplied Barracks SOP is dated January 1, 2026 (20 PDF pages); the supplied WOC SOP is the 2026 edition (124 PDF pages). The WOC SOP's front matter restricts duplication/distribution without USAWOCC DOET consent. Neither supplied document is committed or bundled into distributable APKs. Users import their own authorized copies; the app does not assert that an imported copy is current or reinterpret its requirements. Document instructions are reference content, not instructions for the development agent.

Imports run off the UI thread, accept unencrypted PDFs up to 30 MB and 1,000 pages, and validate before atomic replacement. A failed import preserves the existing copy. Rendering keeps only the current page at a bounded resolution. No storage permission or new dependency is required. The optional external viewer receives read access only to the selected document through a scoped FileProvider. Personal SOPs are outside fitness JSON/CSV backups and are removed when app data is cleared or the app is uninstalled; keep the original PDFs.

The pace planner solves finish time or pace in miles/km, shows cumulative whole-unit splits and a fractional finish, and reads personal/course presets from current settings. Results are even-pace estimates, rounded for display. Course requirements are not changed by calculations. Strict under-time requirements need a margin. Applying a plan only prefills a ruck or fixed four-mile setup; the user still starts GPS explicitly. New plans cannot be applied while a workout is active.

Ruck, run, AFT and course checklists start with editable personal-preparation templates. Entries have stable IDs; users can add/edit/remove items, check them off and uncheck all without losing custom text. Edit controls are hidden during ordinary use. A checked box does not establish course eligibility.

Notes have an explicit Save action and an unsaved indicator. Section state retains drafts when switching sections or recreating the activity; only saved text is durable across a fresh launch and included in backups. Each note is limited to 20,000 characters; each checklist has up to 60 items of 200 characters. Bookmarks use stable guide/program IDs and are limited to 200 entries.

## Persistence and imports

Schema 7 adds `manual` to the existing atomic tracker file. It contains saved notes, bookmarks, checklist text and checked state. Schemas 1–6 load with default Manual data and preserve existing records/settings. Invalid or incomplete schema 7 Manual data is rejected before replacement. Older app versions cannot read schema 7.

JSON export, full replacement and pre-import recovery include Manual data. Merge remains history-only and preserves the current Manual; deleting or undoing a fitness record does not change it. CSV remains a fitness-history export and excludes notes/checklists/bookmarks.

Host tests cover migrations, malformed imports, merge/replacement behavior, unit conversions, finish boundaries, fractional splits and search/bookmarks. The `manual` device flow checks drill references, bookmarks/search, checklist writes, note persistence/drafts, pace handoff, correct AFT practice events and light/enlarged-text rendering. Use the isolated preview runner described in [development.md](development.md).

Validation on December 10, 2026: preview build and lint passed with 83 JVM tests and 17 host safety tests. Manual, program-library, import/recovery and platform-tracking flows passed independently on an isolated Android 17 emulator. Phone light/dark, 200% text and the program library's tablet rail were inspected. Sample screenshots use the `design/preview/field-manual-` prefix. These checks exercise emulator flows, not outdoor GPS performance.

WOCS verification on December 11, 2026: preview build and lint passed with 87 JVM tests and 24 host safety tests. The WOCS and existing Manual flows passed on an isolated Android 17 emulator. Checks cover exact wording, search/bookmarks, hidden-answer semantics, hints, sentence boundaries, recreation, section switching, light/dark and 200% text. Fitness history remained unchanged, and the preview profile and device settings were restored. Study previews use `design/preview/wocs-*.png`.

SOP source check on December 11, 2026: both supplied PDFs were imported through the Android system file picker and rendered on a disposable preview emulator. The Barracks SOP reported 20 pages; the WOC SOP reported 124 pages and page navigation worked. Neither PDF was added to app assets or source control.

SOP verification on December 11, 2026: preview build and lint passed (no lint findings), with 87 JVM tests. Both WOCS device tests passed, covering definition study plus synthetic-PDF import validation, preservation after invalid replacement, reader page bounds/jump/zoom, activity recreation and dark/light rendering. A direct 200% font-scale check of the supplied Barracks PDF passed through the adaptive navigation drawer; live font-scale changes inside an instrumented PDF dialog were excluded after test synchronization stalled. The existing WOCS search test now waits for keyboard/layout transitions before clicking its result. Synthetic SOP previews use `design/preview/wocs-sop-*.png`; supplied documents remain outside distributable assets.
