# Completed (TVRenamer)

This document is a durable record of completed work: what shipped, why it mattered, and where it lives in the codebase.

It exists to keep `docs/TODO.md` focused on *future work* while preserving the engineering context and implementation details of finished items.

## How to use this file

When you complete an item that was tracked in `docs/TODO.md`:

1. Remove or mark it as completed in `docs/TODO.md` (keep the TODO list clean).
2. Add a new entry here under **Completed Items**, using the template below.
3. If the work changes assumptions (threading, UI thread ownership, encoding rules, persistence keys, etc.), capture that in the entry.

### Entry template

- **Title:** concise name
- **Why:** user impact / risk / motivation
- **Where:** key classes/files (paths helpful)
- **What we did:** bullet list of notable changes / behavior
- **Notes:** (optional) constraints, gotchas, follow-ups, links to specs/release notes

---

## Completed Items

### 1) Make file modification-time behavior configurable
- **Why:** Renaming/moving a file doesn’t change its contents; default behavior should preserve timestamps. Users may prefer setting mtime to “now”.
- **Where:** `org.tvrenamer.controller.FileMover` (`finishMove(...)`) + Preferences UI/prefs model
- **What we did:**
  - Added a preference to preserve original mtime by default.
  - Added an option to set mtime to “now”.

### 2) Fix Preferences dialog token drop insertion position
- **Why:** Drag/drop should insert at caret (or replace selection), not always append.
- **Where:** `org.tvrenamer.view.PreferencesDialog` — `PreferencesDropTargetListener.drop(...)`
- **What we did:**
  - Insert dropped token at current selection/caret and move caret to end of inserted token.

### 3) Thread the preload folder scan
- **Why:** Folder scanning can block UI responsiveness during startup.
- **Where:** `org.tvrenamer.model.EpisodeDb` — `preload()`
- **What we did:**
  - Run preload scanning on a background thread.
- **Notes:**
  - `publish(...)` notifies listeners from that background thread; UI code must marshal to SWT UI thread.

### 4) Harden XPath usage for potential concurrency
- **Why:** Shared `XPath` instances are not guaranteed to be thread-safe.
- **Where:** `org.tvrenamer.controller.util.XPathUtilities`
- **What we did:**
  - Replaced shared static `XPath` with `ThreadLocal<XPath>`.

### 5) Generalize “map to list” helper in MoveRunner
- **Why:** Reduce boilerplate and prefer standard library constructs.
- **Where:** `org.tvrenamer.controller.MoveRunner`
- **What we did:**
  - Replaced custom “get list or create” logic with `Map.computeIfAbsent(...)`.

### 6) Stabilize Windows permission-related tests
- **Why:** Windows “read-only” simulation is unreliable without ACL tooling; tests should not flake.
- **Where:** `org.tvrenamer.controller.TestUtils.setReadOnly(Path)` and move-related tests
- **What we did:**
  - Adopted a pragmatic “verify + skip” strategy when read-only cannot be reliably enforced.
  - Updated move tests to match default mtime preservation.

### 7) Make string handling more explicit (URL vs XML vs display vs filename)
- **Why:** Mixing responsibilities can corrupt provider XML and break URLs/filenames in subtle ways.
- **Where:** `org.tvrenamer.controller.util.StringUtils` and `org.tvrenamer.controller.TheTVDBProvider`
- **What we did:**
  - Use robust URL encode/decode for query parameters.
  - Stop mutating downloaded XML payloads.
  - Treat “special character encoding” as conservative display normalization only.

### 8) Improve move/copy throughput and progress reporting
- **Why:** Copy+delete can be slow; overall progress should be smooth and accurate for multi-file batches.
- **Where:** `org.tvrenamer.controller.util.FileUtilities.copyWithUpdates(...)`, `org.tvrenamer.view.FileMonitor`, `org.tvrenamer.view.ResultsTable`, `org.tvrenamer.view.ProgressBarUpdater`
- **What we did:**
  - Increased copy buffer to 4 MiB and throttled UI progress callbacks to ~4 MiB.
  - Implemented byte-accurate aggregate progress for copy+delete moves only, so the bottom bar advances smoothly across the entire batch and resets after completion.

### 9) Batch “Select Shows” dialog improvements (checkbox selection + streaming ambiguities)
- **Why:** Avoid repeated modal popups; allow partial resolution; make selection UX reliable; reduce blocking.
- **Where:** `org.tvrenamer.view.BatchShowDisambiguationDialog`, `org.tvrenamer.view.ResultsTable`, `org.tvrenamer.model.ShowStore`, `agents.md`
- **What we did:**
  - Reworked candidate selection to use checkboxes (single-choice or none) with row-click toggling.
  - Enabled OK when at least one show is selected (partial resolution).
  - Streamed newly discovered ambiguous shows into an already-open dialog and added a “Downloading …” title indicator.
  - Kept unresolved pending items queued so the dialog can be reopened via the button.
  - Adjusted auto-open behavior to trigger only on an empty→non-empty pending transition (otherwise rely on streaming / explicit button).

### 10) Unified Matching tab (Overrides + Disambiguations) with online validation
- **Why:** Users need one place to view/edit/delete/validate all show-matching rules; reduces confusion and makes troubleshooting easier.
- **Where:** `org.tvrenamer.view.PreferencesDialog` (Matching tab), `org.tvrenamer.model.UserPreferences`, `org.tvrenamer.model.ShowStore`, `docs/Unifying Matches Spec.md`
- **What we did:**
  - Renamed the Preferences “Overrides” tab to “Matching”.
  - Added two editors (Overrides and Disambiguations) using tables.
  - Implemented threaded online validation (TVDB) for new/changed entries with Save gating.
  - Added status icons consistent with the main results table and per-table validation message display.
  - Added Clear All confirmations and adjusted column ordering for cleaner alignment.

### 11) Unified show selection evaluator (runtime + Matching validation)
- **Why:** Avoid drift between runtime selection logic and Preferences validation; reduce duplicated logic; make selection deterministic and explainable.
- **Where:** `org.tvrenamer.model.ShowSelectionEvaluator`, `org.tvrenamer.model.ShowStore`, `org.tvrenamer.view.PreferencesDialog`, `docs/Unified Evaluator Spec.md`
- **What we did:**
  - Introduced a pure evaluator that returns `RESOLVED / AMBIGUOUS / NOT_FOUND` with an explainable reason.
  - Wired runtime selection and Matching-tab override validation to use the evaluator.
  - Implemented deterministic tie-breakers (conservative, spec-driven), including:
    - Prefer base title over parenthetical variants when the base exists.
    - Prefer strict canonical token match over candidates with extra tokens.
    - Prefer `FirstAiredYear ± 1` when extracted includes a year token.
- **Notes:**
  - Further tie-breaker expansion is intentionally deferred; track in `docs/TODO.md`.

### 12) Matching tab: fixed Save gating + persistence
- **Why:** Users must be able to save validated rows; Save should not be blocked incorrectly; edits must persist.
- **Where:** `org.tvrenamer.view.PreferencesDialog`
- **What we did:**
  - Fixed Save gating logic where blank status text (icon-only UI) incorrectly blocked Save even when rows were OK.
  - Fixed persistence logic to save the correct key/value columns (status icon column is not data).

### 13) Overrides now apply to provider lookup consistently (without losing extracted name)
- **Why:** Overrides should affect runtime provider queries the same way they validate in Preferences; preserve visibility of what was parsed from filenames.
- **Where:** `org.tvrenamer.model.FileEpisode`, `org.tvrenamer.controller.FilenameParser`, `org.tvrenamer.view.ResultsTable`
- **What we did:**
  - Split “extracted show name” from “effective lookup show name”.
  - Use overrides for the effective provider lookup name.
  - Preserve extracted show name for UI correlation and disambiguation flows.

### 14) Repo hygiene: removed legacy IDE/build artifacts from `etc/`
- **Why:** Reduce maintenance burden and confusion; avoid keeping obsolete Ant/Ivy-era scripts/configs in a Gradle-based repo.
- **Where:** `etc/`
- **What we did:**
  - Removed legacy IntelliJ template files under `etc/idea`.
  - Removed legacy Ant/Ivy-era run scripts and unused config/profile XMLs under `etc/`.
  - Removed unused constant referencing deleted default overrides file.
- **Notes:**
  - A periodic “legacy reference scan” is tracked in `docs/TODO.md` as a hygiene step.



### 15) CI artifact naming: publish stable + versioned fat JARs
- **Why:** Users and scripts benefit from a stable filename (`tvrenamer.jar`), while Releases and side-by-side installs benefit from a versioned filename. CI artifacts should include both to reduce confusion and simplify testing.
- **Where:** `build.gradle` (Shadow outputs), `.github/workflows/windows-build.yml` (artifact upload paths)
- **What we did:**
  - Produce a stable fat jar named `tvrenamer.jar`.
  - Produce an additional versioned fat jar alongside it (e.g., `tvrenamer-<commitCount>.jar`).
  - Upload both jars in CI artifacts so users can choose either.
- **Notes:**
  - Releases should prefer attaching the versioned jar to make the downloaded filename self-describing.

### 16) Hygiene: scanned for legacy Ant/Ivy/out/lib references
- **Why:** After removing legacy scripts/configs, ensure no stale references remain in docs or code.
- **Where:** Repo-wide scan (docs, scripts, configs, source).
- **What we did:**
  - Scanned for `ant`, `ivy`, `build.xml`, `out/`, `lib/` references.
  - Updated stale comment in `logging.properties` that referenced `build.xml` to reference Gradle instead.
  - Confirmed no legacy directories or build files remain.

### 17) Support multi-episode filename parsing (single file contains multiple episodes)
- **Why:** Many libraries include “double episodes” or “range episodes” in a single file. Without explicit support, parsing/renaming is confusing and users may worry the app will rename/move incorrectly.
- **Where:** `org.tvrenamer.controller.FilenameParser`, `org.tvrenamer.model.FileEpisode`, `org.tvrenamer.controller.FilenameParserTest`
- **What we did:**
  - Added parsing support for case-insensitive multi-episode patterns in a single filename:
    - `S01E04E05` / `S01E04E05E06` (explicit list)
    - `S02E04-E06` and `S02E04-06` (inclusive range)
  - When detected, TVRenamer selects the lowest episode (A) for lookup/matching and stores the `(A..B)` span on the `FileEpisode`.
  - Appends a compact suffix `"(A-B)"` (no leading zeros) to the episode title token used for rename output, e.g. `Silver Linings (1-7)`.

### 18) Add SpotBugs static analysis (local)
- **Why:** Catch likely bugs and suspicious patterns early, without turning style discussions into review churn.
- **Where:** `build.gradle`, `agents.md`
- **What we did:**
  - Added SpotBugs integration and documented how to run it locally (`spotbugsMain`) and where the HTML report is generated.
  - Made the initial configuration conservative and non-blocking while we evaluate signal vs noise.

### 19) Release asset hygiene: avoid stale jars in GitHub Releases
- **Why:** Local builds can accumulate older versioned jars under `build/libs/` (especially when `clean` fails due to Windows file locks). Uploading `build/libs/*.jar` can unintentionally attach stale jars to a release.
- **Where:** Release procedure in `agents.md`
- **What we did:**
  - Documented a safer release upload approach: prefer CI artifacts and/or ensure `build/libs/` is clean, and upload explicit jar filenames to avoid stale versioned jars.

### 20) Code consolidation and modernization (Refactor and Consolidate)
- **Why:** Improve maintainability, reduce code duplication, and modernize patterns for easier future development.
- **Where:** Multiple files across `controller`, `model`, `view`, and `controller/util` packages
- **What we did:**
  - Removed deprecated `loggingOff()`/`loggingOn()` methods from `FileUtilities` (unused legacy code)
  - Consolidated duplicate `safePath(Path)` method: made `FileUtilities.safePath()` public and removed duplicate from `FileMover`
  - Moved magic constants (`NO_FILE_SIZE`, `MAX_TITLE_LENGTH`) from `FileEpisode` to `Constants.java`
  - Removed unused `FileStatus` enum and `fileStatus` field from `FileEpisode` (was set but never read; `currentPathMatchesTemplate` retained as it is used)
  - Improved `UpdateChecker` thread safety: replaced mutable static fields with `AtomicReference<VersionCheckResult>` using a record for immutable result caching; narrowed `catch (Exception)` to `catch (RuntimeException)`
  - Removed dead code from `BatchShowDisambiguationDialog`: unused `logger` field, unused `closedViaWindowX` field (set but never read), unused `allResolved()` method
- **Notes:**
  - `UpdateChecker` now uses lock-free compare-and-set pattern for thread-safe lazy initialization
  - `MoveRunner.existingConflicts()` intentionally retained as infrastructure for future conflict detection (TODO item #2)

### 21) File move enhancements: progress feedback, overwrite option, duplicate cleanup, fuzzy matching
- **Why:** Improve user experience and file management during move/rename operations.
- **Where:** `org.tvrenamer.view.ResultsTable`, `org.tvrenamer.view.ItemState`, `org.tvrenamer.model.UserPreferences`, `org.tvrenamer.view.PreferencesDialog`, `org.tvrenamer.controller.FileMover`, `org.tvrenamer.controller.MoveRunner`, `org.tvrenamer.controller.util.FileUtilities`, `org.tvrenamer.controller.FilenameParser`
- **What we did:**
  1. **Progress tick after completion:** Added `COMPLETED` ItemState with checkmark icon; successful moves now briefly show the checkmark before row is cleared (500ms delay).
  2. **Always overwrite preference:** Added preference to overwrite existing destination files instead of creating versioned suffixes (1), (2). Implemented in FileMover (same-disk rename uses `REPLACE_EXISTING`, cross-disk copy deletes first) and MoveRunner (skips conflict resolution when enabled). **Bug fix:** The early existence check in `tryToMoveFile()` was failing immediately when the destination existed, without checking the overwrite preference. Fixed to allow the move to proceed when overwrite is enabled.
  3. **Duplicate cleanup:** Added preference to delete duplicate video files after successful move. Uses both base-name matching (same name, different extension) and fuzzy episode matching (same season/episode identity). Only video files are deleted (not subtitles like .srt, .sub, .idx). Helper `FileUtilities.deleteDuplicateVideoFiles()` with 15 video extension types.
  4. **Fuzzy episode matching:** Added `FilenameParser.extractSeasonEpisode()` for lightweight season/episode extraction; integrated into both MoveRunner conflict detection and duplicate cleanup to catch files like "S01E02" vs "1x02" that represent the same episode but have different filenames.
- **Notes:**
  - Overwrite and duplicate cleanup preferences default to false (safe behavior).
  - Fuzzy matching supplements base-name matching in both conflict detection and duplicate cleanup.
  - Duplicate cleanup deletes files (relies on OS recycle bin) rather than moving to a subfolder to avoid orphaned folders and media library confusion.

### 22) Tick display fix and duplicate cleanup dialog with user confirmation
- **Why:** Progress tick (checkmark) wasn't visible after copy+delete moves; duplicate cleanup should require user confirmation before deleting files.
- **Where:** `org.tvrenamer.view.FileMonitor`, `org.tvrenamer.view.ResultsTable`, `org.tvrenamer.view.DuplicateCleanupDialog`, `org.tvrenamer.controller.MoveRunner`
- **What we did:**
  1. **Tick display fix:** The progress label (shown during copy operations) used a TableEditor overlay. When the label was disposed, the TableEditor was not disposed, preventing the underlying checkmark icon from showing. Fixed by tracking and disposing both the Label and TableEditor via a new `ProgressLabelResult` record.
  2. **Duplicate cleanup dialog:** Instead of auto-deleting duplicates, now shows a modal dialog after all moves complete:
     - Lists duplicate files in a table with checkboxes (checked = will be deleted)
     - Shows filename and folder columns
     - "Select All" / "Select None" buttons for convenience
     - "Delete Selected" commits deletions; "Cancel" keeps all files
  3. **Aggregate duplicates in MoveRunner:** Added `movers` list to track FileMover instances, `aggregateDuplicates()` method called when all moves complete, and `getFoundDuplicates()` getter for the UI.
  4. **Tick icon consistency:** Removed explicit COMPLETED icon setting after move. The existing SUCCESS icon (ready to rename) now remains visible, ensuring consistent visual feedback.
  5. **Move order:** Fixed moves to execute in table display order (top to bottom). Added `ensureTableSorted()` which applies the current sort column before collecting moves, ensuring items are in the visual order the user sees. MoveRunner now submits moves in original list order instead of arbitrary HashMap iteration order.
- **Notes:**
  - Duplicate cleanup preference must be enabled for duplicates to be detected and shown.
  - Files are only deleted after explicit user confirmation via the dialog.

### 23) JUnit 5 (Jupiter) migration
- **Why:** Modernize test framework to current JUnit 5 (Jupiter) from legacy JUnit 4; benefit from improved annotations, extension model, and better IDE/tooling support.
- **Where:** `build.gradle`, `gradle/libs.versions.toml`, all test files under `src/test/java/org/tvrenamer/`
- **What we did:**
  - Updated `libs.versions.toml`: replaced JUnit 4.13.2 with JUnit 5.11.4 (`junit-jupiter`)
  - Updated `build.gradle`: changed `testImplementation` to use JUnit 5, added `useJUnitPlatform()` to both `test` and `integrationTest` tasks, added `testRuntimeOnly("org.junit.platform:junit-platform-launcher")`
  - Migrated 8 test files with annotation and import changes:
    - `@BeforeClass` → `@BeforeAll`, `@AfterClass` → `@AfterAll`
    - `@Before` → `@BeforeEach`, `@After` → `@AfterEach`
    - `@Ignore` → `@Disabled`
    - `org.junit.*` → `org.junit.jupiter.api.*`
  - Converted `@Rule TemporaryFolder` to `@TempDir Path` annotation (JUnit Jupiter idiom)
  - Reordered assertion parameters (message argument moved from first to last position)
  - Regenerated Gradle dependency lock files with `--write-locks`
- **Notes:**
  - The original TODO.md mentioned "JUnit 6" but that was a mislabel; the described changes (BeforeAll, jupiter imports, etc.) are JUnit 5 features.
  - All tests pass after migration.

### 24) Unit tests for ShowSelectionEvaluator
- **Why:** Prevent regressions in critical show-matching behavior; improve code confidence for future heuristic changes.
- **Where:** `src/test/java/org/tvrenamer/model/ShowSelectionEvaluatorTest.java`
- **What we did:**
  - Created comprehensive test suite with 30+ test cases covering:
    - NOT_FOUND scenarios (null/empty candidates)
    - Pinned ID resolution
    - Exact name matching (case-insensitive)
    - Punctuation-normalized matching
    - Alias matching
    - Parenthetical variant tie-breaker ("Show" vs "Show (IN)")
    - Token set and year tolerance (±1) tie-breakers
    - Single candidate auto-resolution
    - Ambiguous multi-candidate scenarios
    - Edge cases (nulls, blanks, null names in options)
    - Priority ordering (pinned ID > exact name > alias)

### 25) Narrow overly broad `catch (Exception)` blocks
- **Why:** Improve code robustness by catching specific exception types; make error handling more explicit and maintainable.
- **Where:** Multiple files across `controller`, `model`, and `view` packages
- **What we did:**
  - Narrowed `Exception` to `NumberFormatException` in:
    - `UpdateChecker.java:188` (version parsing)
    - `FileEpisode.java:356,361` (season/episode number parsing)
    - `ShowOption.java:91` (show ID parsing)
    - `ShowSelectionEvaluator.java:400` (year parsing)
  - Narrowed `Exception` to `SWTException` in:
    - `ThemeManager.java:166,171` (TabFolder color setters)
  - Used multi-catch for reflection exceptions in:
    - `CocoaUIEnhancer.java:121,287,301` (`NoSuchMethodException | IllegalAccessException | InvocationTargetException`)
  - Added justification comments to intentionally broad catches in `ShowSelectionEvaluator.java` (defensive for external data/utility calls)
- **Notes:**
  - Thread safety nets (top-level UI, background threads) intentionally kept broad
  - Platform compatibility catches (best-effort UI features) documented with comments

### 26) Improve handling of unparsed files (parse failure diagnostics)
- **Why:** Parse failures are a common frustration; users need actionable feedback about WHY parsing failed.
- **Where:** `org.tvrenamer.controller.FilenameParser`, `org.tvrenamer.model.FileEpisode`, `org.tvrenamer.view.ResultsTable`, `org.tvrenamer.model.util.Constants`
- **What we did:**
  - Added `ParseFailureReason` enum to `FilenameParser` with 4 specific failure reasons:
    - `NO_SHOW_NAME` - Could not extract show name from filename
    - `NO_SEASON_EPISODE` - No season/episode pattern found (e.g., S01E02, 1x03)
    - `FILENAME_TOO_SHORT` - Filename too short to parse (< 4 chars)
    - `NO_ALPHANUMERIC` - Filename contains no recognizable text
  - Added `parseFailureReason` field and getter to `FileEpisode`
  - Updated `setFailToParse()` to accept and store a specific reason
  - Added diagnostic logic to `FilenameParser.parseFilename()`:
    - Early validation for too-short/no-alphanumeric filenames
    - `diagnoseFailure()` helper to determine specific failure reason
    - `containsEpisodePattern()` helper to distinguish "no episode pattern" from "no show name"
  - Added summary dialog in `ResultsTable.addEpisodes()`:
    - Tracks parse failures by reason during batch processing
    - Shows non-blocking summary dialog after all files processed (if failures exist)
    - Displays success count, failure count, and breakdown by failure reason
  - Added `PARSE_SUMMARY_TITLE` constant for i18n readiness
- **Notes:**
  - Failure reason is displayed in the "Proposed File Path" column via `getReplacementText()`
  - Summary dialog is non-blocking (shown after parsing completes, not during)
  - All user-facing strings centralized in `Constants.java` for future localization

### 27) MKV metadata tagging via mkvpropedit
- **Why:** Extend metadata tagging to MKV files; MKV is a common container format and users benefit from embedded metadata for media managers.
- **Where:** `org.tvrenamer.controller.metadata.MkvMetadataTagger`, `org.tvrenamer.controller.metadata.MetadataTaggingController`, `org.tvrenamer.model.util.Constants`
- **What we did:**
  - Created `MkvMetadataTagger` implementing `VideoMetadataTagger` interface
  - Uses mkvpropedit CLI from MKVToolNix (external dependency)
  - Detection strategy: checks PATH, Windows Program Files, macOS Homebrew locations
  - Gracefully skips if mkvpropedit not installed (not an error)
  - Writes Matroska tags via XML file at three target levels:
    - Target 70 (Collection): `TITLE`, `COLLECTION`, `CONTENT_TYPE`
    - Target 60 (Season): `PART_NUMBER`, `TITLE`
    - Target 50 (Episode): `TITLE`, `PART_NUMBER`, `DATE_RELEASED`, `DATE_RECORDED`
  - Sets segment `title` (via `--edit info --set title=...`) to filename without extension for display name compatibility
  - Registered in `MetadataTaggingController` alongside `Mp4MetadataTagger`
  - Updated preferences tooltip to mention MKV support and mkvpropedit requirement
- **Notes:**
  - Supported extensions: `.mkv`, `.webm`
  - Requires MKVToolNix installed; detection is cached at startup
  - Proper XML escaping for show/episode titles containing special characters
  - 30-second process timeout with proper cleanup
  - See `docs/Tagging Spec.md` for detailed format documentation

### 28) Embedded help system with static HTML pages
- **Why:** The Help menu existed but was unwired; users need guidance without searching GitHub issues or releases.
- **Where:** `src/main/resources/help/` (HTML files), `org.tvrenamer.controller.HelpLauncher`, `org.tvrenamer.view.UIStarter`
- **What we did:**
  - Created 8 HTML help pages covering all major features:
    - `index.html` - Table of contents and overview
    - `getting-started.html` - First launch and quick start guide
    - `adding-files.html` - Drag-drop, file dialog, preload folder
    - `renaming.html` - Format tokens, customization, conflict handling
    - `preferences.html` - All preferences explained
    - `show-matching.html` - Overrides, disambiguations, troubleshooting matches
    - `metadata-tagging.html` - MP4/MKV tagging, MKVToolNix requirements
    - `troubleshooting.html` - Common issues and debug logging
  - Created `style.css` with light/dark mode support (respects system preference)
  - Created `HelpLauncher` class to extract help from JAR to temp directory and open in browser
  - Wired Help menu item with F1 keyboard shortcut
  - Added documentation maintenance reminder to `agents.md` release process
- **Notes:**
  - Help is embedded in the JAR for offline access
  - Extraction is cached per session for performance
  - Opens in system default browser via `Program.launch()`
  - Temp files marked for deletion on JVM exit

### 29) Extract EpisodeReplacementFormatter from FileEpisode
- **Why:** `FileEpisode` had grown large (~1400 lines); extracting formatting logic improves maintainability and testability.
- **Where:** `org.tvrenamer.model.EpisodeReplacementFormatter` (new), `org.tvrenamer.model.FileEpisode` (refactored)
- **What we did:**
  - Created `EpisodeReplacementFormatter` with extracted static formatting methods:
    - `format()` (was `plugInInformation`) — main token replacement
    - `substituteAirDate()` (was `plugInAirDate`) — date token handling
    - `removeTokens()` — helper for null date cases
  - Modernized the formatting logic:
    - Changed `replaceAll()` to `replace()` — tokens are literals, not regex; eliminates need for `Matcher.quoteReplacement()` and reduces overhead
    - Cached `DateTimeFormatter` instances as static finals (expensive to create)
  - Cleaned up `FileEpisode`:
    - Removed unused `FailureReason` enum (defined but never referenced)
    - Removed unused `setConflict()` method (defined but never called)
    - Simplified `checkFile()` by removing no-op method calls
    - Cleaned up spurious blank lines in multi-line comments
    - Simplified Integer auto-unboxing (`multiEpisodeEnd >= multiEpisodeStart`)
  - Reduced `FileEpisode` from ~1400 to ~1210 lines
- **Notes:**
  - External API unchanged; `setNoFile()`, `setFileVerified()`, `setMoving()` retained as no-ops for API compatibility (called from FileMover)
  - All tests pass after refactoring

### 30) String encoding cleanup and TrickyTitlesTest
- **Why:** Historical code mixed URL encoding, XML post-processing, and filename sanitization in confusing ways. Unused/deprecated methods cluttered `StringUtils`.
- **Where:** `org.tvrenamer.controller.util.StringUtils` (cleaned), `TrickyTitlesTest` (new), `docs/Strings Spec.md` (new)
- **What we did:**
  - Created `docs/Strings Spec.md` documenting encoding responsibilities:
    - URL encoding (query parameters)
    - Filename sanitization (illegal Windows chars)
    - XML handling (never mutate downloaded payloads)
  - Removed unused/deprecated methods from `StringUtils`:
    - `toUpper()` — unused
    - `encodeUrlCharacters()` / `decodeUrlCharacters()` — deprecated wrappers
    - `encodeSpecialCharacters()` / `decodeSpecialCharacters()` — confusing legacy methods
    - Logger field (only used by removed methods)
  - Created `TrickyTitlesTest.java` with 20 tests covering real-world edge cases:
    - Mission: Impossible - Fallout (2018), V/H/S, ? (2021), "What" (2013)
    - S.W.A.T. (2017), *batteries not included, Woodstock '99
    - Unicode characters (em-dash, curly quotes, ellipsis, accented letters)
  - Updated `StringUtilsTest.java` to remove tests for deleted methods
- **Notes:**
  - All encoding responsibilities are now documented in one place
  - Test coverage for tricky titles catches regressions
  - See `docs/Strings Spec.md` for the complete specification

### 31) Preferences dialog drag/drop UX enhancements
- **Why:** Original token list lacked visual affordance; caret didn't track during drag; no click-to-insert option; no preview of format result.
- **Where:** `org.tvrenamer.view.PreferencesDialog` (refactored), `org.tvrenamer.model.util.Constants` (tooltips)
- **What we did:**
  - **Visual feedback during drag:** Added `dragOver()` handler that moves caret to track mouse position, showing the insertion point before drop.
  - **Pill-styled tokens using Canvas:** Replaced plain list items with custom-painted Canvas widgets:
    - Light blue rounded background (RGB 200, 220, 255, 3px corner radius)
    - Darker blue border during drag (RGB 100, 150, 220) for visual feedback
    - Hand cursor indicates interactivity
    - Each token is individually draggable
    - Uses Canvas+PaintListener for reliable background color on Windows (Label.setBackground unreliable)
  - **Vertical layout:** One pill per line using `RowLayout(SWT.VERTICAL)` for narrower dialog.
  - **Click-to-insert:** Added mouse listener so clicking a token inserts it at caret without dragging.
  - **Live preview:** Added preview label below format text field showing real-time result with sample data:
    - Show: "Rover", Season 2, Episode 5, Title: "The Squirrels Episode"
    - Resolution: "720p", Air date: April 26, 2009
    - Updates on every keystroke/drop via ModifyListener
  - **Layout restructure:** Moved "Rename Tokens" title above the token row (was inline) for clearer visual hierarchy.
  - **Tooltip formatting:** Added line breaks to long tooltips for ~70-char max width including bullet points.
  - **Code cleanup:** Removed unused `PreferencesDragSourceListener` class and `addStringsToList()` method; removed unused imports.
- **Notes:**
  - Caret position estimation uses font metrics with GC for reasonably accurate character offset calculation.
  - Sample data uses fictional show to avoid trademark concerns.

### 32) Clarify ignore-keywords semantics and make case-insensitive
- **Why:** Historical code comments mentioned regex but actual implementation uses literal `String.contains()`. Help text incorrectly said "strip from filenames" when files are actually skipped. Case-sensitive matching was confusing (e.g., "Sample" ≠ "sample").
- **Where:** `org.tvrenamer.model.EpisodeDb` (matching), `org.tvrenamer.model.util.Constants` (tooltip), `src/main/resources/help/preferences.html`
- **What we did:**
  - **Case-insensitive matching:** Changed `ignorableReason()` to compare using `toLowerCase(Locale.ROOT)` on both filename and keyword.
  - **Fixed tooltip:** Updated `IGNORE_LABEL_TOOLTIP` to clarify: comma-separated, case-insensitive, files are skipped (not stripped).
  - **Fixed help text:** Rewrote help page section to accurately describe behavior with examples.
  - **Confirmed literals:** Keywords are literal substrings, not regex — left as-is since regex would confuse most users.
- **Notes:**
  - Default keyword remains `sample` (filters preview/sample files).
  - Files containing any keyword show "Ignoring file due to ..." in the Proposed File Path column.

### 33) Optimize writability probes (one per directory instead of per file)
- **Why:** Moving many files to the same destination directory was creating redundant temporary probe files — one per file — causing unnecessary I/O.
- **Where:** `org.tvrenamer.controller.MoveRunner`, `org.tvrenamer.controller.FileMover`
- **What we did:**
  - Added pre-verification in `MoveRunner.setupQueue()`: each unique destination directory is verified once using `FileUtilities.ensureWritableDirectory()`.
  - Added `directoryPreVerified` flag to `FileMover`: when set, `FileMover` skips its own probe check.
  - Verified directories are tracked in a `Set<Path>` and FileMover instances are marked accordingly before submission.
- **Notes:**
  - Reduces I/O overhead for batch moves to the same destination.
  - No behavior change when moving to multiple different directories.

### 34) Fix duplicate cleanup dialog listing just-moved files
- **Why:** After moving files with overwrite enabled, the duplicate cleanup dialog was incorrectly listing the just-moved files as deletion candidates.
- **Where:** `org.tvrenamer.controller.MoveRunner`, `org.tvrenamer.controller.FileMover`
- **What we did:**
  - Added `getActualDestinationIfSuccess()` method to `FileMover` to retrieve the final destination path after a successful move.
  - In `MoveRunner.aggregateDuplicates()`, collect all successfully moved destination paths and filter them out of the duplicate list.
- **Notes:**
  - Duplicates are now correctly limited to files that existed before the move operation.

### 35) Fuzzy matching heuristics for show selection
- **Why:** Reduce disambiguation prompts by auto-selecting shows when there's a clear fuzzy match; improve dialog UX by ranking options by similarity score.
- **Where:** `org.tvrenamer.model.ShowSelectionEvaluator`, `org.tvrenamer.model.ShowStore`, `org.tvrenamer.view.BatchShowDisambiguationDialog`, `org.tvrenamer.view.ResultsTable`
- **What we did:**
  - **Levenshtein distance algorithm:** Added `levenshteinDistance()` for edit distance calculation and `similarity()` for normalized 0.0–1.0 scoring.
  - **ScoredOption class:** New class pairing `ShowOption` with its similarity score, implementing `Comparable` for sorting.
  - **Fuzzy auto-selection (TB7):** After existing tie-breakers, score all candidates. Auto-select if best score ≥ 80% AND gap to second-best ≥ 10%.
  - **Improved disambiguation dialog:** Options sorted by score (best first). Top option marked "★ Recommended (X%)" if score ≥ 70%. Scores ≥ 50% shown as percentages.
  - **Alias support:** Fuzzy scoring also checks show aliases and uses the best score.
  - **Test coverage:** Added 5 new test cases for fuzzy matching behavior.
- **Notes:**
  - Thresholds: 80% + 10% gap for auto-select, 70% for "Recommended" label.
  - Tagged as "Heuristics+" (`git tag Heuristics+`) for rollback capability.

### 36) Fix action button incrementing Processed counter for already-moved files
- **Why:** After moving files, clicking the action button again would increment the "Processed" counter even though nothing was being processed.
- **Where:** `org.tvrenamer.view.ResultsTable`
- **What we did:**
  - Added check for `tvrenamer.moveCompleted` flag in `renameFiles()`: rows that have already been successfully processed are now skipped.
  - The flag was already being set to `Boolean.TRUE` after successful moves; we now read it before adding rows to `pendingMoves`.
- **Notes:**
  - Prevents spurious counter increments when re-clicking the action button.
  - Rows remain checked but are correctly skipped on subsequent clicks.

### 37) Fix SWT 3.130+ fat-JAR incompatibility and upgrade to 3.132.0
- **Why:** SWT 3.130+ added a mandatory `isLoadable()` check (commit `360a2702a7`, PR #2054) that reads `SWT-OS` and `SWT-Arch` from the JAR manifest at startup. In a Shadow/fat JAR the original SWT manifest is replaced by the application's manifest, so these attributes are missing. The check fails and SWT calls `System.exit(1)` with: *"Libraries for platform win32 cannot be loaded because of incompatible environment"*.
- **Where:** `build.gradle` (shadowJar manifest), `gradle/libs.versions.toml` (version bump), dependency lockfiles
- **What we did:**
  - **Root cause identified:** The `Library.isLoadable()` method (called from `C.java` static initializer) opens a `JarURLConnection` to read the main manifest attributes `SWT-OS` and `SWT-Arch`. When these are `null` (as in a merged fat JAR), the equality check against the runtime OS/arch fails.
  - **Workaround applied:** Added `SWT-OS: win32` and `SWT-Arch: x86_64` manifest attributes to both `shadowJar` and `shadowJarVersioned` tasks in `build.gradle`. This makes the `isLoadable()` check pass.
  - **Upgraded SWT** from 3.129.0 to 3.132.0 (latest on Maven Central).
  - **Updated dependency lockfiles** via `./gradlew dependencies --write-locks`.
  - **Verified:** `./gradlew clean build shadowJar createExe` passes; fat JAR manifest confirmed to contain the attributes.
- **Notes:**
  - Upstream issue: [eclipse-platform/eclipse.platform.swt#2928](https://github.com/eclipse-platform/eclipse.platform.swt/issues/2928) (open, no fix merged yet).
  - The manifest workaround is safe since TVRenamer builds exclusively for Windows x86_64.
  - Once the upstream fix lands (treating missing manifest as allowed), the workaround attributes can be removed.

### 38) Episode chain propagation for ambiguous episode titles
- **Why:** When consecutive episodes share overlapping title options (air vs DVD ordering), the user had to manually select the correct title for every ambiguous episode. Chain propagation cascades the selection: picking one title automatically pre-selects the alternative for adjacent episodes.
- **Where:** `FileEpisode.java` (title introspection), `ResultsTable.java` (propagation logic + Combo listener)
- **What we did:**
  - Added `getEpisodeTitle(int)` and `indexOfEpisodeTitle(String)` to `FileEpisode` for title access.
  - Added `propagateEpisodeChain()` recursive method to `ResultsTable` with `Set<FileEpisode> visited` for loop prevention and `propagatingChain` flag for Combo re-entry prevention.
  - Updated the Combo `ModifyListener` to trigger propagation when a 2-option episode is selected.
- **Notes:** See `docs/Episode Chain Spec.md` for the full algorithm and edge cases.

### 39) Fuzzy pre-selection of episode titles from filename
- **Why:** When a filename contains episode title text (e.g. `Road.Watch.S03E18.Off.Road.1080p.WEBRip.mkv`), the correct Combo option can be pre-selected automatically by fuzzy-matching "Off Road" against the two episode title choices — eliminating manual selection in most cases.
- **Where:** `FileEpisode.java` (extraction + scoring), `ResultsTable.java` (hook into Combo setup), `ShowSelectionEvaluator.java` (visibility change)
- **What we did:**
  - Added `extractTitleTextFromFilename()` to `FileEpisode`: strips show name, S##E## pattern, resolution, and codec/source tags from the filename, leaving the title portion.
  - Added `fuzzyPreSelectEpisode()` to `FileEpisode`: scores extracted text against each option using Levenshtein similarity (min score 0.6, min gap 0.15).
  - Made `ShowSelectionEvaluator.similarity()` package-private so `FileEpisode` can call it.
  - Hooked into `ResultsTable.setComboBoxProposedDest()` to run fuzzy pre-selection before the Combo is shown, then chain-propagate the pick.
- **Notes:** Phase 2 of `docs/Episode Chain Spec.md`. Thresholds (0.6 score, 0.15 gap) are conservative and may be tuned with real data.

### 40) Combo widget visual artifact fix (Clear Completed)
- **Why:** When "Clear Completed" removed rows, Combo widgets on remaining rows didn't reposition in sync — causing visible ghosting/overlap.
- **Where:** `ResultsTable.java` — Clear Completed handler
- **What we did:** Wrapped the deletion loop in `swtTable.setRedraw(false)` / `swtTable.setRedraw(true)` to batch all removals into a single repaint.

### 41) Dedupe safety gate — only scan for duplicates when moving video files
- **Why:** Moving subtitle/metadata files (e.g. `.srt`) triggered the duplicate video scan, which surfaced the actual video files as "duplicates" — risking accidental deletion.
- **Where:** `FileMover.java` (`finishMove`)
- **What we did:** Added `FileUtilities.hasVideoExtension()` guard to the existing `isCleanupDuplicateVideoFiles()` check. Non-video moves now skip the duplicate scan entirely.

### 42) Dedupe dialog safety defaults
- **Why:** Files were checked by default and Delete was the default button — an impatient Enter press could delete files without review.
- **Where:** `DuplicateCleanupDialog.java`
- **What we did:**
  - Changed files to unchecked by default (`item.setChecked(false)`).
  - Made Cancel the default button (Enter dismisses safely).
  - Disabled the Delete button until at least one file is checked, via a `syncDeleteEnabled` Runnable wired to table selection and Select All/None buttons.

### 43) Show name similarity for fuzzy duplicate matching
- **Why:** Duplicate detection Check 2 only compared season/episode numbers. In rename-only operations (no move), unrelated files from different shows in the same folder were flagged as duplicates (e.g. `ShowA.S01E01` vs `ShowB.S01E01`).
- **Where:** `FilenameParser.java`, `ShowSelectionEvaluator.java`, `FileUtilities.java`, `FileMover.java`
- **What we did:**
  - Added `ParsedFileIdentity` record and `extractShowAndSeasonEpisode()` to `FilenameParser` for lightweight show name + season/episode extraction from filenames.
  - Made `ShowSelectionEvaluator.similarity()` public so `FileUtilities` can access it.
  - Updated `findDuplicateVideoFiles()` to accept a `movedShowName` parameter and require Levenshtein similarity >= 0.5 between show names before flagging a fuzzy duplicate.
  - Updated `FileMover.finishMove()` to pass the resolved show name.

### 44) MP4 tagger rewrite — external tools replace mp4parser
- **Why:** The mp4parser library (v1.9.56, unmaintained since ~2017) corrupted MP4 files by rewriting the entire box tree with custom ByteBuffer atom construction. MKV tagging worked fine because it used external `mkvpropedit`.
- **Where:** `Mp4MetadataTagger.java`, `build.gradle`, `gradle/libs.versions.toml`, `gradle.lockfile`, help pages, `Constants.java`
- **What we did:**
  - Rewrote `Mp4MetadataTagger` to use external tools: AtomicParsley (preferred, surgical iTunes atom edits) with ffmpeg fallback (`-c copy` container rewrite).
  - Cached tool detection with `volatile` + double-checked locking, checking PATH and common OS install locations.
  - Added `isToolAvailable()` and `getDetectedToolName()` public methods for UI.
  - Removed mp4parser dependency from version catalog, build script, and lockfile.
  - Updated help pages, tooltips, and documentation to reflect external tool requirement.

### 45) Dedupe dialog: file size, date, and Open Folder
- **Why:** The dialog only showed Filename and Folder columns — no context to make informed deletion decisions. Also no way to navigate to a file's location.
- **Where:** `DuplicateCleanupDialog.java`
- **What we did:**
  - Added Size column (human-readable: B/KB/MB/GB) via `Files.size()`.
  - Added Modified column (yyyy-MM-dd HH:mm) via `Files.getLastModifiedTime()`.
  - Added right-click "Open Folder" context menu using `Program.launch()` on the parent directory.
  - Widened dialog minimum width from 600 to 750 to accommodate new columns.

### 46) Codebase quality sweep — 12 improvements across bug fixes, consolidation, modernisation, and safety
- **Why:** Address findings from a full codebase review; reduce duplication, fix bugs, modernise patterns, improve thread safety, and establish conventions.
- **Where:** Multiple files across `controller/util/`, `controller/metadata/`, `model/`, `view/`, `build.gradle`
- **What we did:**
  - **Bug fix:**
    - Fixed `StringUtils.removeLast()` case-sensitivity mismatch — was searching lowercased input but not lowercasing the match string, corrupting output when case differed
  - **New shared utilities:**
    - Created `ProcessRunner` (`controller/util/`) — shared process execution with timeout, output capture, and proper cleanup in `finally` block. Replaced ~48 duplicated lines in each of Mp4MetadataTagger, MkvMetadataTagger, and ThemeManager
    - Created `ExternalToolDetector` (`controller/util/`) — shared tool detection checking PATH then platform-specific paths. Replaced ~80 duplicated lines across both taggers
  - **Consolidation:**
    - Added `StringUtils.getBaseName()` and replaced 5 duplicate `lastIndexOf('.')` sites in Mp4MetadataTagger, MkvMetadataTagger, MoveRunner, and FileUtilities
    - Extracted `ensureOnlyOneChecked()` helper in `BatchShowDisambiguationDialog`, replacing duplicate mutex loops
    - DRY'd `build.gradle`: extracted `swtManifestAttributes` map, `addBuildMetadata` closure, `configureResourceProcessing` closure; fixed duplicate comment
  - **Modernisation:**
    - `ThreadLocal` initializers → `ThreadLocal.withInitial()` lambdas
    - `stringsAreEqual()` → `Objects.equals()`
    - `isBlank()`/`isNotBlank()` → delegate to `String.isBlank()` with null guard
    - `makeString()` → `new String(buffer, StandardCharsets.US_ASCII)` (removed deprecated charset string)
  - **Thread safety:**
    - Changed `UserPreferences` override maps from `LinkedHashMap` to `ConcurrentHashMap` (prevents `ConcurrentModificationException` during iteration)
  - **Null-vs-empty convention:**
    - `EpisodeOptions.getAll()`, `Season.getAll()`, `Show.getEpisodes()` now return `List.of()` instead of null. Updated javadocs: "never null". Simplified caller in `FileEpisode`
  - **Resource management:**
    - Added `titleFont`/`versionFont` fields to `AboutDialog`; added `SWT.Dispose` listener for proper font cleanup
  - **Dead code removal:**
    - Removed no-op methods `setNoFile()`, `setFileVerified()`, `setMoving()` from `FileEpisode` and their 3 call sites in `FileMover`
  - **Performance:**
    - Added per-thread `XPathExpression` cache in `XPathUtilities` to avoid recompiling the same XPath strings repeatedly
- **Notes:**
  - 12 of 24 identified items completed; 2 skipped (XML escaping — hand-rolled version is correct; FileUtilities null handling — current behavior is defensively adequate). 10 remain open (see `docs/code improvement opportunities.md`).
  - All builds and tests pass after changes.

### 47) Codebase quality sweep part 2 — 8 more improvements: decomposition, dialog cleanup, logging, and tests
- **Why:** Continue addressing findings from the full codebase review; improve maintainability, dialog safety, logging performance, and test coverage.
- **Where:** Multiple files across `model/`, `controller/`, `view/`, `controller/util/`, `controller/metadata/`, test classes
- **What we did:**
  - **Dialog boilerplate (#10):**
    - Created `DialogHelper.java` with `runModalLoop(Shell)` — replaced identical 5-line SWT event loops in AboutDialog, BatchShowDisambiguationDialog, DuplicateCleanupDialog, and PreferencesDialog
    - Fixed DuplicateCleanupDialog to use `DialogPositioning.positionDialog()` instead of manual centering (gains multi-monitor clamping)
  - **File I/O off UI thread (#12):**
    - Added `FileInfo` record to DuplicateCleanupDialog — pre-computes `Files.size()` and `Files.getLastModifiedTime()` in the constructor before any UI widgets are created
    - Table population now reads from pre-computed data, not live filesystem calls
  - **Decompose evaluate() (#16):**
    - Extracted 8 named methods from the 310-line `ShowSelectionEvaluator.evaluate()`: `tryPinnedId`, `tryExactNameMatch`, `tryExactAliasMatch`, `tryBaseTitleOverVariants`, `tryTokenSetMatch`, `tryYearTolerance`, `fuzzyMatchOrAmbiguous`, plus shared helpers `matchesExtracted`, `safeNormalize`, `canonicalTokens`, `bestScore`, `safeAliases`, `safeFirstAiredYear`, `isParentheticalVariant`
    - `evaluate()` is now a clean chain of calls, each step independently testable
  - **Standardise logging (#19):**
    - Converted 30+ `logger.fine("msg" + x)` calls to `logger.log(Level.FINE, () -> "msg" + x)` in hot-path model and controller files — avoids string concatenation when FINE logging is disabled
    - Fixed one exception-logging anti-pattern in TheTVDBProvider (was losing stack trace)
  - **FileUtilities null handling (#20):**
    - Added null guards with FINE-level logging to `isDirEmpty()` and `rmdir()` — previously would NPE on null input
  - **XML escaping utility (#21):**
    - Moved `escapeXml()` from MkvMetadataTagger to `StringUtils.escapeXml()` for shared reuse
    - MkvMetadataTagger now delegates to the shared method
  - **Constants organisation (#22):**
    - Added section divider comments to Constants.java: Application identity, URLs, Resource paths, Button/dialog labels, Preferences dialog labels, Update checker messages, Provider/parsing errors, Default values, File system paths, FileEpisode constants
  - **Metadata tagger tests (#23):**
    - Created `ProcessRunnerTest.java` — tests successful/failed commands, output capture, non-zero exit codes, failure sentinel
    - Created `ExternalToolDetectorTest.java` — tests PATH detection, nonexistent tools, multi-name fallback
    - Added `escapeXml` and `getBaseName` tests to `StringUtilsTest.java`
- **Notes:**
  - 20 of 24 total items now completed. 4 remain open: #7 (FileEpisode thread safety), #14 (tagger interface), #15 (TaggingResult enum), #17 (Java record candidates).
  - All builds and tests pass after changes.

### 48) Codebase quality sweep part 3 — final 4 improvements: thread safety, API design, and Java records

Completes the code improvement opportunities document (all 24 items done).

- **#7 FileEpisode thread safety:** Added `synchronized` to all methods that read or write shared
  mutable fields (`actualEpisodes`, `replacementText`, `replacementOptions`, `seriesStatus`,
  `chosenEpisode`, `actualShow`, `baseForRename`). Writers: `setEpisodeShow`, `setFailedShow`,
  `listingsComplete`, `listingsFailed`, `setApiDiscontinued`. Readers: `getEpisodeTitle`,
  `indexOfEpisodeTitle`, `getActualEpisode`, `getReplacementText`, `getActualShow`,
  `setChosenEpisode`, `getChosenEpisode`, `getDestinationBasename`, `fuzzyPreSelectEpisode`,
  `refreshReplacement`, `getMoveToPath`. Removed redundant inner `synchronized (this)` block
  in `listingsComplete()`.
- **#14 Tagger interface tool availability:** Added `isToolAvailable()` and `getToolName()` to
  `VideoMetadataTagger` interface. Implemented in `Mp4MetadataTagger` and `MkvMetadataTagger`.
  Added `getToolSummary()` and `isAnyToolAvailable()` to `MetadataTaggingController` for UI queries.
- **#15 TaggingResult enum:** Replaced `boolean` return from `MetadataTaggingController.tagIfEnabled()`
  with `TaggingResult` enum (`SUCCESS`, `DISABLED`, `UNSUPPORTED`, `FAILED`). Added `isOk()` convenience
  method. Updated `FileMover.tagFileIfEnabled()` caller.
- **#17 Java record candidates:** Converted `EpisodePlacement` from class with public final fields to
  a Java record. Updated all field access sites (`.season` → `.season()`, `.episode` → `.episode()`)
  across 10 files. Converted `ShowSelectionEvaluator.ScoredOption` to a record, updated accessor
  calls (`.getOption()` → `.option()`, `.getScore()` → `.score()`) across 3 files.
  `ShowOption` and `Decision` were left as classes (subclass hierarchy / complex factory methods).

### 49) Native Windows dark mode via OS.setTheme()
- **Why:** Dark mode previously used manual `setBackground`/`setForeground` calls, which left
  native widgets (menu bar, button borders, tab headers, scrollbars) in their default light
  appearance — bright white borders clashing with dark content areas.
- **Where:** `ThemeManager.java`, `UIStarter.java`
- **What we did:**
  - Added `applyNativeTheme(ThemeMode)` to `ThemeManager` — uses reflection to call
    `org.eclipse.swt.internal.win32.OS.setTheme(boolean)`, the same API Eclipse IDE uses.
  - Called from `UIStarter` after `Display` creation but before any widgets are created.
  - Added `nativeDarkModeActive` flag; when true, the manual button border overlay
    (`installButtonBorderPainter`) is skipped to avoid double-painting.
  - Graceful fallback: if reflection fails (older SWT, non-Windows), manual theming continues.
- **Notes:** Requires SWT 3.132.0+. Tab folder headers in Preferences still appear light
  (SWT `TabFolder` limitation on Windows), but all other native widgets are properly dark.

### 50) Promote Preferences to top-level menu bar entry
- **Why:** Preferences was the most-used menu item but buried under File → Preferences.
- **Where:** `UIStarter.java` (`setupMenuBar()`)
- **What we did:**
  - Replaced the "File" cascade menu with a "Preferences" cascade menu on the menu bar.
  - Dropdown contains: Preferences (Ctrl+P), separator, Exit (Ctrl+Q).
  - macOS behaviour unchanged (uses native application menu via `CocoaUIEnhancer`).
  - Updated all help pages (`index.html`, `preferences.html`, `getting-started.html`,
    `adding-files.html`) to reflect the new menu structure.
  - Removed references to a non-existent "File → Add Files" menu item from help.

### 51) Code review round 3 — 23 improvements across concurrency, duplication, error handling, tests, and docs
- **Why:** Third consolidation pass using expanded 18-category checklist. Focused on concurrency safety, XML utility deduplication, error handling precision, test coverage, and documentation accuracy.
- **Where:** Review document: `docs/Code-Review-260313.md` (30 findings, 23 implemented, 7 closed as N/A).
- **What we did:**
  - **Concurrency (#1–#5):** Made UpdateChecker and PreferencesDialog validation threads daemon; added display/widget disposal checks in ResultsTable and PreferencesDialog asyncExec callbacks.
  - **XML duplication (#6–#8):** Extracted `XmlUtilities` class with shared `createDocumentBuilder()` (XXE-hardened) and `parseStringMap()`; removed duplicate `escapeXml()` from both persistence classes.
  - **Error handling (#9–#11):** Narrowed `catch(Exception)` to `catch(IOException)` in FileMover mtime read; merged redundant catch blocks; added HTTP status classification and success logging in HttpConnectionHandler.
  - **File I/O (#12):** Added explicit `StandardCharsets.UTF_8` to `Files.writeString()` calls.
  - **Config hygiene (#16, #18):** Extracted TVDB API key to `Constants.TVDB_API_KEY`; added try-catch for malformed preference values.
  - **Logging (#19):** Added success logging for HTTP downloads with status code.
  - **Documentation (#22–#25):** Updated README dependency list (removed XStream/OkHttp/mp4parser, corrected SWT version); updated TODO.md dependency table; fixed JUnit version in Completed.md; replaced real show name in README example.
  - **Test names (#26):** Replaced 14 real show name references in FilenameParserTest with fictional equivalents.
  - **New tests (#28–#30):** Created `MetadataTaggingControllerTest` (5 tests), `UpdateCheckerTest` (13 tests), `ShowTest` (19 tests), `SeriesTest` (12 tests), `ShowNameTest` (18 tests) — 67 new tests total.
  - **CLAUDE.md:** Expanded code review checklist from 12 to 18 categories (added concurrency, resource lifecycle, file I/O, API contracts, config hygiene, logging).
  - Renamed previous review docs to date-based convention (`Code-Review-260210.md`, `Code-Review-260304.md`).

### 52) Standardize temp-dir cleanup in tests via @TempDir
- **Why:** Manual temp-dir creation and teardown was fragile, especially on Windows where file-locking can prevent cleanup.
- **Where:** `FileEpisodeTest.java`, `MoveTest.java`, `FileUtilsTest.java`
- **What we did:**
  - Migrated manual temp-dir management to JUnit 5 `@TempDir` annotation across test classes.
  - JUnit handles creation and best-effort cleanup automatically, removing custom teardown code.
  - Removed TODO item from `docs/TODO.md`.

### 53) Remove duplicate dependency table from TODO.md
- **Why:** Dependency versions and update links are now maintained in `CLAUDE.md` (added in v1.0.257 cycle). Keeping a second copy in TODO.md invited staleness.
- **Where:** `docs/TODO.md`
- **What we did:**
  - Removed the dependency status table from TODO.md. Single source of truth is now `CLAUDE.md` and `gradle/libs.versions.toml`.

### 54) Subtitle merge — auto-mux SRT/ASS/VTT siblings into renamed media
- **Why:** Users who maintain a personal media library frequently have external subtitle files (.srt, .ass, .vtt) sitting next to the corresponding episode files. Embedding subtitles into the container means one fewer file to manage per episode and proper subtitle support in any player.
- **Where:** new package `org.tvrenamer.controller.subtitle` (9 production files, 7 test files); 3 new persisted preferences in `UserPreferences`; new "Subtitles" group on the General tab of `PreferencesDialog`; merge hookup in `FileMover.doActualMove`.
- **What we did:**
  - **Pure logic layer:** `SubtitleLanguages` (30-language catalogue with B/T-form normalisation and BCP-47 region tags), `SubtitlePairing` (parses sibling subtitle files, classifies tokens as language tags or descriptors — SDH/Forced/Commentary/Signs/Songs/Dub).
  - **Per-format mergers:** `Mp4SubtitleMerger` (MP4Box, .srt + .vtt), `MkvSubtitleMerger` (mkvmerge, .srt + .ass + .ssa + .vtt). Each builds the right CLI args (lang code, track name, mkvmerge per-track flags), runs the tool with a size-scaled timeout, and delegates to `SubtitleSwap` for the temp-and-replace dance.
  - **Temp+swap discipline:** `SubtitleSwap` does an integrity gate (temp must exist and be ≥80% of source size — catches truncated output) then a 3× retry-with-backoff swap (handles transient AV/indexer locks on Windows). On retry exhaustion, the merged temp file is *preserved* (not deleted) so the user can recover manually.
  - **Idempotency:** before merging, the controller asks each merger whether the container already has a subtitle track in the target language (`mkvmerge --identify --identification-format json` for MKV; `MP4Box -info` line scan for MP4). Existing languages are dropped from the merge — re-running the rename pipeline never adds duplicate tracks.
  - **`SubtitleMergeController`:** orchestrates pairing → format/codec filtering → idempotency → merge. 7-state `Result` enum (`SUCCESS`, `DISABLED`, `NO_SUBTITLES_FOUND`, `NO_TOOL`, `ALREADY_HAS_LANGUAGE`, `UNSUPPORTED`, `FAILED`). Once-per-session log gate for missing-tool warnings. Best-effort stale-temp cleanup of orphaned `*.merging.*` files older than 1 hour. Does NOT delete sibling subtitles — that's `FileMover`'s job.
  - **`FileMover` integration:** captures sibling subtitle paths at source time, runs the merge BEFORE the move (source-disk I/O is faster than NAS/external destination), runs the existing metadata tagger AFTER the move (preserved behaviour), and deletes captured siblings only on confirmed move success (gated on `episode.isSuccess()`). The unified deletion site covers both rename-style moves and cross-volume copy+delete.
  - **Preferences UI:** new "Subtitles" group on the General tab with master toggle, language Combo (read-only, populated from the 30-entry catalogue), delete-after-merge checkbox, and a tool-status label ("MP4Box: detected · mkvmerge: detected"). One-shot warning MessageBox if the user enables merging while no tools are detected. Forward-compat: a saved language code not in the dropdown silently coerces to English.
  - **Implementation strategy:** parallelised across four agent waves with worktree isolation — wave 1 (3 agents: pairing, swap helper, preferences), wave 2 (2 agents: MKV and MP4 mergers), wave 3 (1 agent: controller), wave 4 (2 agents: FileMover hookup, UI). About ~6,500 LOC and ~160 unit tests added across the feature.
- **Notes:**
  - Initial scope: Windows + macOS + Linux containers `.mp4`/`.m4v` (MP4Box) and `.mkv` (mkvmerge). External tools must be on PATH; missing tools degrade gracefully (the move proceeds without merging, logged once per session).
  - Spec: `docs/Subtitle Merge Spec.md`. Plan: `docs/Subtitle Merge Plan.md`.
    (Both docs removed 2026-07-08 after the architecture was redesigned twice —
    the code is the source of truth; retrieve them from git history if needed.)
  - Codex-reviewed. Rejected suggestions documented at the end of the spec.
  - The two mergers ended up using different test-indirection patterns (MKV: subclass override of `runProcess`; MP4: `volatile RunOperation` field). Both work; unification is captured as a code-review-round-4 follow-up.
  - Out of scope for v1 (in `docs/TODO.md`): ffmpeg fallback for MKV when mkvmerge is missing, `.mov`/`.webm` containers, "Custom language…" dropdown entry for long-tail languages, SRT encoding detection.

### 55) Subtitle merge v2 — source-side everything, unified progress, per-row counter
- **Why:** v1 of subtitle merging shipped in v1.0.274 was useful but had three real-world rough edges: tool detection failed on MP4Box (wrong probe flag), idempotency parsers were written against imagined tool output rather than real captures, and the merge ran on the destination disk (slow over NAS/SMB targets, no per-row progress visible to the user). The user-driven testing in this cycle exposed each of those, and the architecture was redesigned around three principles — local-first I/O, unified accounting, and visible progress.
- **Where:** `MoveRunner.runSourceSideMerge` (new pre-batch task), `FileMover.doActualMove` (relocated tag step + `consumedByMerge` short-circuit), new `WorkPlan` and `RowPhase` model classes, new `SubtitleMergeProgressListener` interface with per-file progress, `Mp4SubtitleMerger` and `MkvSubtitleMerger` updated for streaming progress parse, `ProcessRunner.runStreaming` new variant, `ResultsTable` driving the bottom progress bar from the WorkPlan and rendering per-row percentage labels.
- **What we did:**
  - **Tool-detection bug fix:** `ExternalToolDetector.isExecutableInPath` now tries `--version` first and falls back to `-version` (single-dash, GPAC convention) so MP4Box is detected on Windows.
  - **Idempotency parser fixes:** rewrote both detectors using realistic tool output captured from a real run. MKV scans the JSON `tracks[]` by splitting on `"id":` and matching `"type":"subtitles"` together with `"language":"<code>"` per track block; MP4 splits MP4Box `-info` output on `# Track ` boundaries and accepts both modern (`Media Type: text:...` + separate `Media Language` line) and legacy (`Subtitle in language: <code>`) phrasing.
  - **Source-side merge:** a synthetic `SourceSideMergeTask` is submitted as the first callable on the single-thread executor, before any per-file `FileMover`. FIFO ordering guarantees the merge phase finishes before any move starts. Pairs are matched by `(destDir, canonicalBaseName)` using `FileMover.getDesiredDestName` so subtitles with scrambled source filenames still pair with their canonical media destination. On `SUCCESS` (or "language already present"), the destination path is added to `sourceMergedDestinations` so the post-batch step skips it without redundant network identification calls. With `deleteSubtitlesAfterMerge` on, the source `.srt` is deleted and its FileMover is marked `consumedByMerge=true` — that FileMover's `call()` short-circuits to a successful no-op.
  - **Local tagging:** metadata tag now runs in `doActualMove` BEFORE the rename/copy, on the source path. The metadata tool reads/writes locally instead of over the network. Tag tick is gated on `TaggingResult.SUCCESS` or `.FAILED` so non-taggable extensions (e.g. `.srt`) don't tick a phantom unit that wasn't predicted in the work plan.
  - **Unified progress bar via WorkPlan:** new `WorkPlan` model class holds total + completed unit counters, with a thread-safe progress listener. `ResultsTable` predicts total ops at start (1 move per file + 1 tag per taggable file + 1 merge per actually-paired media) and creates a `WorkPlan`. The bottom progress bar's max + selection is driven entirely by the plan's progress callback. `FileMover` ticks after move + tag, `MoveRunner` ticks per merge in both source-side and post-batch. `WorkPlan.completeAll` at end of run is a safety net against any over/under-prediction mismatch. Byte-based copy progress is suppressed from the main bar while a WorkPlan is active (per-row copy percentages still display).
  - **Per-row state taxonomy:** new `ItemState` entries `MOVING` (arrow-right), `TAGGING` (tag-pencil), `MERGING` (video-rect) using existing SweetieLegacy icons. New `RowPhase` enum + `MoveObserver.onPhaseChange` lets `FileMover` signal sub-phase transitions to the UI without leaking view-package types into the controller. `FileMonitor` translates phases to icons on the SWT thread.
  - **Per-row merge percentage overlay:** `SubtitleMerger.merge` gains an optional `IntConsumer onProgress`; mergers parse mkvmerge `--gui-mode` `#GUI#progress NN%` lines and MP4Box `ISO File Writing: |...| (NN/100)` lines via `ProcessRunner.runStreaming`. `ResultsTable.TableSubtitleMergeListener` creates a percentage Label overlay on the row's status cell at start, updates it on each progress tick, and disposes it at finish — same machinery as `FileMonitor`'s existing copy-progress overlay.
  - **Post-batch becomes a fallback** for the cases source-side can't satisfy (subtitle in a different source dir from media). It now pre-filters the candidate set by container extension so non-media files don't trigger spurious listener fires or work-plan ticks.
- **Notes:**
  - Net behaviour on a typical batch (3 paired media + 3 subtitles, tag + merge + delete-after-merge enabled, cross-volume move): every rewrite-heavy I/O happens locally on the source disk, the move itself is the only network operation. Bar advances 0% → 100% across 12 ticks (6 moves + 3 tags + 3 merges).
  - Real-world live testing surfaced: a path-comparison mismatch (fixed by `Path.toAbsolutePath().normalize()`), a phantom-tick bug for `.srt` files going through the tag path (fixed by gating tag-ticks on the actual taggable result), a missing skip-set entry for the "already present" case (now also tracks the destination), and one transient missing per-row counter that was non-reproducible across multiple runs.
  - One verbose diagnostic log family (`[SOURCE-SIDE]` / `[POST-BATCH]` invocation traces) demoted to FINE level after debugging completed, so production INFO logs stay clean.

### 57) Auto re-match affected/unmatched rows when Matching preferences are saved
- **Why:** Changing a show-name override or a disambiguation on the Preferences → *Matching* tab only re-drove lookups for rows that had *previously failed* to find a show. A row already matched to a series was never re-pointed even when a new override should send it elsewhere, so the user had to remove and re-add files. (The *Renaming* tab already auto-refreshes proposed names in place via `refreshDestinations()`, so no change was needed there.)
- **Where:** `FileEpisode.rematchWouldChangeResult(UserPreferences)` (new pure predicate); `ResultsTable.rematchRows(Predicate<FileEpisode>)` (new shared engine), the `SHOW_NAME_OVERRIDES` case in `ResultsTable.updateUserPreferences`, and `showBatchDisambiguationDialogIfNeeded`. Tests in `FileEpisodeRematchTest`.
- **What we did:**
  - Added a pure, unit-tested predicate on `FileEpisode` that selects a row for re-match if it is **unmatched**, if a **name override** now resolves its extracted name to a different effective name, or if a **disambiguation override** now pins a provider series id different from the one currently matched. It compares resolution *inputs* (resolved name + pinned id) against current state, so rows whose outcome cannot change are skipped with no provider query.
  - Extracted the per-row re-match logic (previously duplicated across the unfound-only retry and the post-disambiguation batch loop) into one `rematchRows(selector)` engine. Rows are re-resolved by their effective (override-applied) name so name overrides and disambiguation overrides key consistently with the parse-time lookup — fixing a latent keying mismatch where the batch loop mapped by the raw extracted name.
  - Repointed the `SHOW_NAME_OVERRIDES` event to `rematchRows(ep -> ep.rematchWouldChangeResult(prefs))`; retired `retryUnfoundShowsAfterOverrideChange()` (its unmatched case is now clause 1 of the predicate).
  - Added a `suppressOverrideRematch` guard: the batch dialog persists overrides per selection (each firing `SHOW_NAME_OVERRIDES`), so the event-driven pass is suppressed during that window and the dialog runs a single explicit affected-row re-match afterwards — avoiding N redundant passes and re-entrant dialog risk.
- **Notes:**
  - Listings are cached per `Series`, so re-matching an already-resolved show does not re-fetch listings; only a provider *search* re-fires, and only for rows the predicate selects. Persisted disambiguation choices resolve silently (no re-prompt).
  - Re-matching a row runs `FileEpisode.listingsComplete()`, which resets `chosenEpisode` to 0 — a user's manual pick in a multi-option row's Combo is discarded, but only for rows actually re-matched. Accepted tradeoff.
  - `savePreferences` calls both override setters unconditionally, so a Matching-tab save fires the event twice; each pass is bounded to affected rows and `ShowName` coalesces concurrent lookups for the same query string, so the second pass is effectively a no-op at the network layer.

### 56) Code Review Round 4 — all 51 findings resolved
- **Why:** First consolidation review since the subtitle-merge subsystem shipped (~40 commits, never previously reviewed). Conducted with the expanded 19-category checklist (desktop threat model, Java type safety, external-tool integration) and adversarially verified by a Codex second opinion (which contributed 3 findings and 2 implementation-order corrections).
- **Where:** `docs/Code-Review-260708.md` (findings, dispositions, phase log).
- **What:** Implemented in five phases: docs/dead code; user-facing correctness (sort row-identity loss, language-map symmetry, COMPLETED-icon downgrade); process lifecycle (ProcessRunner drain-thread timeout enforcement, removal of the 120 s task deadline, per-run executor); robustness/leaks (atomic prefs writes, path-component hardening, 404 latch threshold + retry, TableEditor/overlay lifecycle, batched prefs persistence, exact tick accounting with tagger NO_TOOL); test infrastructure (WorkPlan/predictor/candidate-selection extractions with pinning tests, 350 → 396 tests); and the tool-integration consolidation (`DetectedTool`, shared `ProcessOps`, `AbstractSubtitleMerger`, unified `<base>.merging.<ext>` temp naming).
- **Notes:** One CI flake shipped and was caught mid-round (the hung-process timing test; split into deterministic kill and capture tests). The source-side language-tag boundary (#50) is pinned by an explicit test rather than changed — bare subtitles merge source-side with the default language, tagged ones defer to post-batch tag parsing.

### 58) Switchable TheTVDB data provider — v1 (default) + v4 (personal API key)
- **Why:** TheTVDB v1's name-search endpoint (`GetSeries.php?seriesname=...`) started
  returning an empty result envelope for every query — a silent index outage, not a
  decommission (`HTTP 200`, no error/deprecation header; direct id-based v1 lookups kept
  working). Since TVRenamer only has the show *name* parsed from a filename, this made
  every row fail with a misleading "No info" until the outage cleared. Waiting on an
  upstream fix was open-ended, so we added TheTVDB's newer v4 REST/JSON API as a second,
  user-selectable provider, without changing v1's zero-config default behaviour.
- **Where:** `org.tvrenamer.controller.EpisodeDataProvider` (new interface),
  `TheTVDBLegacyProvider` (wraps the existing v1 code path), `TheTVDBv4Provider` (new),
  `TvdbProviders` (selector), `org.tvrenamer.controller.tvdb.TvdbV4Client` +
  `TvdbV4Transport`/`JdkHttpTransport` (new v4 HTTP layer), `V4Parser` (new, pure
  JSON→model parsing), `org.tvrenamer.model.EpisodeDataProviderType` (new enum),
  `UserPreferences`/`UserPreferencesPersistence` (`episodeDataProvider`,
  `tvdbV4ApiKey`), `PreferencesDialog` (General tab UI), `ResultsTable`
  (re-match on provider switch), `ListingsLookup` + `ShowStore` (call sites routed
  through the selector), `build.gradle` / `gradle/libs.versions.toml` (Gson dependency),
  `docs/TVDB v4 Provider Spec.md`.
- **What we did:**
  - Introduced `EpisodeDataProvider` (`getShowOptions`, `getSeriesListing`) as the seam
    between show-matching/listings code and the two concrete providers; `TvdbProviders.current()`
    reads `UserPreferences.getEpisodeDataProvider()` and returns the matching singleton.
    `ListingsLookup` and `ShowStore` now call through `TvdbProviders.current()` instead of a
    hardcoded v1 call.
  - `TheTVDBv4Provider` uses `TvdbV4Client` for auth + raw JSON, and `V4Parser` (Gson-backed,
    no I/O) to turn responses into the existing `ShowOption`/`EpisodeInfo` models. Episode
    listings are paginated (`page` query param) with a `MAX_PAGES = 20` safety cap; DVD
    ordering reuses the existing `preferDvdOrderIfPresent` preference by requesting the
    `dvd` season-type, falling back to `default` if the series has no DVD season.
  - `TvdbV4Client` handles the v4 bearer-token lifecycle: lazy login on first use, token
    reused across calls, and a single reactive re-login-and-retry on a `401` (guarded so a
    pool of racing threads only re-logs-in once if another thread already refreshed the
    stale token).
  - Added two new persisted preferences: `episodeDataProvider` (enum, defaults to
    `TVDB_V1`) and `tvdbV4ApiKey` (string, defaults to empty). Added `Gson 2.11.0` as a
    runtime dependency (flat DTOs only; no reflection-heavy features used) and regenerated
    `gradle.lockfile`.
  - Added a "TV data provider" control group to the Preferences → General tab: a read-only
    provider `Combo`, an API key `Text` field, and a **Validate** button that fires a
    background thread calling `TvdbV4Client.searchSeriesJson("test")` — a successful search
    implies login succeeded — and reports "✓ API key is valid." or "✗ Validation failed: …"
    without blocking the dialog. The key field and Validate button are enabled only while
    v4 is the selected provider.
  - Switching the provider preference now automatically retries any row that previously
    failed to match a show (`ResultsTable` re-matches `FileEpisode::isShowUnfound` rows on
    the `EPISODE_DATA_PROVIDER` preference-change event), so the user doesn't have to
    remove and re-add files after flipping providers.
  - Added a troubleshooting note (`troubleshooting.html`) and a new "Data Provider" section
    (`preferences.html`) documenting the setting, plus a "Data providers" subsection in
    `README.md`.
  - Pre-release fixes and polish, found in live testing before v1.0.351 shipped:
    - Switching providers had silently re-used each unfound row's cached failure (the
      query string does not change with the provider), so the retry never reached the new
      provider. The switch path now forgets the cached failure for each row it retries.
    - The DVD fallback now also triggers when v4 signals "no DVD ordering" with an error
      status, not only with an empty `200` response.
    - `TvdbV4Client` rethrows `TVRenamerIOException` unchanged instead of wrapping it
      again, so error messages are no longer double-wrapped.
    - The Validate status label was created empty with `SWT.BEGINNING` alignment, so
      GridLayout gave it almost no width and later results were clipped to nothing. It now
      uses `SWT.FILL` and a helper that re-lays out the row after each update.
    - The API-key field itself is tinted green or red after validation, using theme-aware
      colours owned by `ThemePalette`. The tint clears when the key is edited, a new
      validation starts, or the provider changes.
- **Notes:**
  - v1 remains the keyless default; v4 is strictly opt-in and requires a personal API key
    from TheTVDB (never shipped in the repo).
  - This is a manual, one-way toggle — there is no automatic fallback between providers.
  - Deferred to `docs/TODO.md`: an in-app nudge when a provider's search is empty for every
    query (currently surfaced only via the help-page note), a debug-log line when v4
    pagination hits its 20-page cap (currently a silent truncation), and a stale-result
    guard / in-flight disable on the Validate button (rapid double-clicks can theoretically
    show a stale result if two validations race).

### 59) Selectable Title language for v4 show names and episode titles
- **Why:** Under the v4 provider, `%S`/`%t` previously always rendered in the show's
  primary catalog language — e.g. a series catalogued in a non-English language stayed
  in that language even for users who wanted English output. TheTVDB v4 supports
  per-language translations for both the series name and episode titles, so a
  user-selectable **Title language** closes that gap without touching matching (which
  is already language-agnostic).
- **Where:** `org.tvrenamer.model.TitleLanguage` (new enum), `UserPreferences`
  (`titleLanguage` preference) + `UserPreferencesPersistence` + `UserPreference` enum,
  `org.tvrenamer.controller.tvdb.TvdbV4Client` (`episodesJson(id, seasonType, lang, page)`
  language segment + new `seriesTranslationJson(id, lang)`), `V4Parser.parseTranslationName`
  (new), `org.tvrenamer.model.ShowOption`/`Show` (`displayNameOverride` field +
  `setDisplayNameOverride`, read by the existing `getName()`), `TheTVDBv4Provider`
  (`getSeriesListing`) wiring, `PreferencesDialog` (General tab, "Title language" combo),
  `docs/TVDB v4 Title Language Spec.md`.
- **What we did:**
  - Added `TitleLanguage` enum (15 languages, English first/default) modelled on
    `ThemeMode`/`EpisodeDataProviderType`: `toString()` is the display label, `code()`
    is the ISO 639-2/T code sent to the API, `fromString(...)` is case-insensitive and
    matches on name, label, or code.
  - Added the `titleLanguage` preference (default `ENGLISH`), persisted the same way as
    `themeMode`.
  - Threaded the language code into the v4 episode-listing request
    (`/series/{id}/episodes/{seasonType}/{lang}?page=N`); a failing or empty
    language-qualified request falls back to the same season-type without the language
    segment (same pattern as the existing DVD→default season-type fallback).
  - Added `TvdbV4Client.seriesTranslationJson(id, lang)` (`GET
    /series/{id}/translations/{lang}`) and `V4Parser.parseTranslationName` to extract the
    translated series name.
  - Added a nullable `displayNameOverride` to `ShowOption`/`Show`: `getName()` returns
    the override when set, otherwise the original name — the single read point for `%S`,
    so no formatter change was needed. `TheTVDBv4Provider.getSeriesListing` resets the
    override first (so a stale value can't leak via the cached `Series` in
    `KNOWN_SERIES`), then fetches the translated name for every resolved series
    (unconditionally, English included) and applies it as the override when a
    non-blank name is returned; otherwise the override stays cleared and the
    original name is used.
  - Added a "Title language" dropdown to the Preferences → General → TV data provider
    group, populated from `TitleLanguage.values()`, enabled only while the v4 provider is
    selected (mirrors the existing API-key field enable/disable), and round-tripped on
    open/save the same way as the provider combo.
  - Deliberately did **not** wire `TITLE_LANGUAGE` into `ResultsTable`'s re-match-on-
    preference-change logic: the new language applies to files matched after the change,
    not retroactively to already-resolved rows (episode listings are cached per `Series`,
    so a live refresh would need to invalidate that cache and the display-name override
    together — deferred, see `docs/TODO.md`).
  - Documented the setting in `preferences.html`, `troubleshooting.html`, and `README.md`.
  - Pre-release fixes, found in review before v1.0.364 shipped:
    - The destination folder still used the original show name while the filename and
      metadata tags used the translated one, because `Show.getDirName()` was derived from
      the cached original name. It is now derived on demand from `getName()`, so folder,
      filename and tags all use the chosen language.
    - `V4Parser.parseTranslationName` and `parseEpisodes` let Gson's unchecked
      `JsonSyntaxException` escape on a malformed `200` body, which skipped the
      translation and no-language fallbacks. They now return no name (translation) or an
      empty page (episodes), so the fallbacks still run.
- **Notes:**
  - v1 is untouched — it stays fixed to English (`/all/en.xml`) and the dropdown is
    disabled when v1 is selected.
  - Episode-level translations are sparser than series-level on TheTVDB: some shows have
    a translated show name but only original-language episode titles. This is TheTVDB
    data completeness, not a bug.
  - Spec: `docs/TVDB v4 Title Language Spec.md`.

### 60) TVMaze as the default (keyless) provider; v1 removed
- **Why:** TheTVDB v1's name-search outage (`docs/Completed.md` #58) was the original
  motivation for a switchable provider, but v1 still required no key while v4 did — so
  the "no setup" default was tied to the very provider most likely to silently fail
  again. TVMaze (`api.tvmaze.com`) offers a keyless search + episode-listing API with
  its own id namespace, so we added it as a third provider, made it the new default,
  and retired v1 (dead weight once TVMaze covers the keyless use case, and one less
  provider surface to keep correct).
- **Where:** `org.tvrenamer.controller.tvmaze.TvMazeClient` (new, keyless HTTP client),
  `org.tvrenamer.controller.tvmaze.TvMazeParser` (new, pure JSON→model parsing),
  `org.tvrenamer.controller.TvMazeProvider` (new `EpisodeDataProvider` implementation),
  `org.tvrenamer.model.EpisodeDataProviderType` (`TVMAZE` replaces `TVDB_V1`),
  `UserPreferences` (default provider + null-fallback), `org.tvrenamer.model.Series`
  (`clearKnownSeries`), `org.tvrenamer.model.ShowName` (`clearAllQueryCache`),
  `ResultsTable` (wires the cache clears into the existing provider-switch re-match),
  `TvdbProviders` (selector now returns `TvMazeProvider` for `TVMAZE`); removed
  `TheTVDBProvider`/`TheTVDBLegacyProvider` and their now-unused v1 constants in
  `org.tvrenamer.model.util.Constants`.
- **What we did:**
  - `TvMazeClient` calls `/search/shows?q=...` and `/shows/{id}/episodes` with no
    auth header. TVMaze rate-limits unauthenticated traffic to roughly 20
    requests/10s; on an HTTP 429 response the client sleeps briefly and retries the
    same request exactly once before giving up.
  - `TvMazeParser` turns the search-shows and episodes JSON into the existing
    `ShowOption`/`EpisodeInfo` shapes (Gson-backed, no I/O), matching the pattern
    already used by `V4Parser` for TheTVDB v4.
  - `TvMazeProvider` implements `EpisodeDataProvider`: `getShowOptions` clears and
    repopulates a `ShowName`'s options from search results; `getSeriesListing` fetches
    and parses the full episode list in one call (TVMaze has no pagination or DVD
    season-type — `series.setPreferDvd(false)` is forced).
  - `EpisodeDataProviderType.TVDB_V1` was replaced with `TVMAZE`; `UserPreferences`'s
    default and null-fallback both now resolve to `TVMAZE` instead of `TVDB_V1`.
  - TVMaze and TheTVDB use different id namespaces, so a provider switch must not
    let ids or query-string matches from one provider leak into the other. Added
    `Series.clearKnownSeries()` (clears the id → `Series` cache) and
    `ShowName.clearAllQueryCache()` (clears both the query-string cache and the
    `ShowName` cache — the latter is necessary because each cached `ShowName` holds
    a direct reference to a `QueryString` carrying the old provider's matched show).
    Both are called from `ResultsTable`'s existing provider-switch handler, right
    before the automatic re-match of previously-unfound rows.
  - Deleted `TheTVDBProvider` and `TheTVDBLegacyProvider` (the v1 code path and its
    wrapper) along with their dedicated test suite, and removed the v1-only
    constants they used from `org.tvrenamer.model.util.Constants`.
  - Updated `preferences.html`, `troubleshooting.html`, and `README.md` to describe
    the new TVMaze/TheTVDB (v4) lineup and removed all v1 references from user-facing
    docs.
- **Notes:**
  - This is a one-way migration: any persisted preference with the old `TVDB_V1`
    value falls back to `TVMAZE` on load (same null-fallback path as an unrecognized
    value), not to an error or a v4 default.
  - TVMaze's ~20 requests/10s rate limit with a single 429 retry is a known
    limitation for very large batches — tracked in `docs/TODO.md`.
  - Title language remains v4-only; TVMaze has no translation endpoint, so its
    titles are always English.

---

### 61) General preferences tab redesign; Matching tab spacing cleanup
- **Why:** The General tab had accumulated many options across successive
  features and grown very tall, with every control on its own full-width row.
  Making the dialog a little wider and laying related short controls into two
  columns under section headers is faster to scan and shorter overall. The `[?]`
  help markers on labels were redundant now that hovering any control shows its
  tooltip.
- **Where:** `org.tvrenamer.view.PreferencesDialog` (`populateGeneralTab` and new
  `createSectionHeader`/`createSectionContent`/`createSubForm` layout helpers,
  `createSeasonPrefixControls`, `setTvdbV4ValidateStatus`, `setMatchingHoverTip`,
  `createOverridesTab`); `org.tvrenamer.model.util.Constants` (label constants —
  `[?]` markers stripped, obsolete `HELP_TOOLTIP` removed).
- **What we did:**
  - Grouped the General controls under bold section headers (General, File
    Handling, Metadata and Subtitles, Data Provider, Application) instead of one
    tall single-column list. Headers are bold and 1px larger with breathing room
    above (section separation) and below (before their content).
  - Laid related short controls into two-equal-column rows so the right-side
    checkboxes (Rename Enabled, Remove emptied directories, Delete subtitle files,
    Prefer DVD order, Season Prefix Leading Zero) align in a single column
    regardless of neighbouring field widths.
  - Put the data provider dropdown, v4 API key field, and Validate button on one
    line, each sized to its content. Aligned every dropdown/field label to a
    single column width measured from the actual label strings via
    `GC.textExtent` (so it never clips the longest label nor over-pads the short
    ones), which makes the combos share a left edge even though each row lives in
    a separate composite (GridLayout only aligns columns within one grid).
  - Collapsed empty status/hover labels out of the layout (`GridData.exclude`) so
    they reserve no vertical gap until they have a message; the shell grows (never
    shrinks) to fit a message when one appears.
  - Removed all `[?]` markers from preference labels and deleted the now-obsolete
    "Hover mouse over [?] to get help" hint row; tooltips still show on hover.
  - Matching tab: removed the full-row spacer between the Overrides and
    Disambiguations sections and collapsed the two empty hover-message rows,
    trimming the dialog height across all three tabs.
  - Removed the now-unused `createLabel` helper.

---

### 62) Dependency refresh — runtime, test, and build tooling
- **Why:** Several dependencies had drifted behind their latest releases. A
  periodic refresh keeps us current on fixes and avoids a large, risky jump
  later. Versions are tracked in `gradle/libs.versions.toml` (single source of
  truth) with `gradle.lockfile` pinned.
- **Where:** `gradle/libs.versions.toml`, `gradle.lockfile`,
  `gradle/wrapper/gradle-wrapper.properties`, `gradlew`, `gradlew.bat`.
- **What we did:**
  - Runtime/test: gson 2.11.0 → 2.14.0, JUnit Jupiter 6.1.1 → 6.1.3. Regenerated
    the lockfile from scratch, which also dropped stale `integrationTest*` lock
    entries left over after the integrationTest wiring was removed.
  - Build tooling: Shadow 9.4.2 → 9.6.1 and Gradle 9.6.1 → 9.7.1, each as its own
    commit and each verified with `clean build shadowJar createExe` — the
    `SWT-OS`/`SWT-Arch` manifest attributes (see #37) were confirmed still applied
    to the shaded jar, and CI passed on a clean Windows runner.
  - SpotBugs plugin 6.5.8 → 6.5.11. This release was 6 days old, inside the usual
    7-day supply-chain quarantine window; the exception was made deliberately
    after confirming the release was not compromised. SpotBugs is
    static-analysis-only and is not part of the packaged runtime artifact.
  - SWT (3.134.0) and launch4j (4.0.0) were already at their latest releases.
- **Notes:**
  - Upgrading the Gradle wrapper locally required pointing Java at the Windows
    certificate store (`-Djavax.net.ssl.trustStoreType=Windows-ROOT`) for the
    distribution download — a local network-interception quirk, not needed on CI.

---

### 63) Distinct READY and COMPLETED status icons
- **Why:** The status column used the plain tick for two different moments. It appeared as
  soon as a file parsed, so a row read as "done" before any work had run, and after a
  successful move the row was left on the moving arrow indefinitely instead of reaching a
  final state.
- **Where:** `org.tvrenamer.view.ItemState`, `org.tvrenamer.view.ResultsTable`
  (`finishMove`).
- **What we did:**
  - Split the vocabulary into a pre-pipeline READY state (solid green circle: approved and
    staged) and a post-pipeline COMPLETED state (green circle with a check: fully done).
  - `ResultsTable.finishMove` sets COMPLETED on a successful move, so the row visibly
    reaches its final state before it is auto-cleared or cleared by hand.
  - FAIL became a solid red circle, pairing with READY's green for a traffic-light reading.
  - SUCCESS (the plain tick) is kept for the Preferences Matching tab, where it marks a
    validated form row rather than a pipeline stage.
- **Notes:**
  - Supersedes the "Tick icon consistency" change recorded in #22, which had
    stopped setting COMPLETED after a move.
  - Shipped 2026-04-27 (`8992914b`); recorded retroactively.

---

### 64) Post-batch subtitle merge limited to files in the batch
- **Why:** The post-batch subtitle step built its candidate list by walking every file in
  each destination folder the batch moved into. Media that already sat in those folders,
  and that the user never added to the batch, had matching sibling subtitles silently
  merged into it: a user-trust bug.
- **Where:** `org.tvrenamer.controller.MoveRunner`.
- **What we did:**
  - Replaced the directory walk with a strict per-move candidate set. Moving a media
    container makes its destination path the candidate. Moving a subtitle file looks only
    for media at the destination whose canonical base name plus "." prefixes the
    subtitle's name, which keeps the "rename a subtitle into a folder that already holds
    its media" workflow working without touching unrelated files.
  - Removed the container-extension filter in the candidate loop (added in #55, when
    candidates could include subtitle files); the new set only ever contains containers.
- **Notes:**
  - Shipped 2026-05-25 (`a7de9d82`); recorded retroactively.

---

### 65) Sortable Matching tables; targeted re-match on Save fixed
- **Why:** The Overrides and Disambiguations tables could not be sorted, which made long
  lists hard to scan. Separately, re-matching after a Matching change appeared to work only
  when Preferences was opened from the main table's "click to set Hint" link. That link
  only appears on rows whose show was not found, and the re-match rule always re-matches
  such rows, so that path looked reliable while real gaps went unnoticed: removing a
  disambiguation pin never re-matched anything, every Save ran a re-match pass even with
  no Matching edits, and the two maps were applied separately, so the first pass ran with
  new name overrides but stale disambiguations.
- **Where:** `org.tvrenamer.view.PreferencesDialog` (sorting, `MatchingRow`, header state),
  `org.tvrenamer.view.MatchingTableSorter` (new), `org.tvrenamer.view.ThemePalette`
  (disabled header colours), `org.tvrenamer.model.UserPreferences`
  (`setMatchingOverrides`, change detection), `org.tvrenamer.model.FileEpisode`
  (`pinnedSeriesIdAtMatch`, `rematchWouldChangeResult`).
- **What we did:**
  - Clicking either value column header sorts that table, and clicking again reverses it,
    with the native sort arrow. Ordering is case-insensitive and null-safe, with an
    exact-case tie-break so repeated sorts agree. It lives in `MatchingTableSorter`, which
    has no SWT dependency and is unit-tested.
  - Rows are reordered by moving their contents between the existing `TableItem`s, carrying
    every piece of per-row state (cells, icon, dirty flag, validation message, validation
    token), rather than disposing and recreating items.
  - While any row in a table is validating, header clicks are ignored and the header is
    painted a dimmed grey. An in-flight validation resolves against a specific `TableItem`,
    so reordering underneath it would land the result on the wrong row. SWT colours the
    whole header row (there is no per-column header colour), which matches the behaviour:
    sorting is off for the whole table.
  - `FileEpisode` records the disambiguation pin in effect when a row matched, so
    `rematchWouldChangeResult` can tell a removed pin (re-match) from a row that was never
    pinned (leave alone).
  - The show-name and disambiguation setters fire a preference change only when their map
    actually changed, and a combined `setMatchingOverrides` applies both maps before firing
    a single event.
- **Notes:**
  - Sorting then saving writes the sorted order to the preferences file. Both maps are
    keyed lookups with case-insensitively unique keys, so the order has no effect on
    matching.
  - Shipped 2026-09-05 (`7f0669de`); recorded retroactively.

---

### 66) Episode ordering and Title language changes refresh already-loaded rows
- **Why:** Changing "Prefer DVD episode order" or the TheTVDB v4 Title language only
  affected files matched afterwards. Rows already in the table kept the old ordering or
  language, because episode listings are cached per `Series` (`addListingsListener`
  short-circuits once a listing has downloaded), so re-matching a row handed it the old
  listing back. The DVD checkbox was also left enabled under TVMaze, where it does nothing.
- **Where:** `org.tvrenamer.view.ResultsTable` (`scheduleListingRefresh`, the
  `PREFER_DVD_ORDER`/`TITLE_LANGUAGE` cases), `org.tvrenamer.model.FileEpisode`
  (`hasResolvedShow`), `org.tvrenamer.model.EpisodeDataProviderType`
  (`supportsOrderingAndLanguage`), `org.tvrenamer.view.PreferencesDialog`
  (`updateProviderControlsEnabled`), `renaming.html`, `preferences.html`, `docs/TODO.md`.
- **What we did:**
  - When either setting changes under TheTVDB v4, clear the known-series and query caches
    (the same pair a provider switch clears) and re-match every row already matched to a
    show, so its listing is fetched again in the new order or language.
  - The refresh is deferred with `asyncExec`, so a Save that changes both settings runs one
    refresh after both are applied; the provider is checked at that point, against the
    final settings.
  - `FileEpisode.hasResolvedShow()` selects the rows: any row matched to a show, including
    one whose listing is still downloading (it would otherwise finish in the old order) and
    one whose episode number found no match (a different order may match it). It is an
    exhaustive switch over the row status, so adding a status forces a decision there.
  - `EpisodeDataProviderType.supportsOrderingAndLanguage()` is the single source of truth
    for which provider honours these settings. It drives both the refresh and the dialog,
    which now disables the DVD checkbox under TVMaze alongside Title language.
  - Help: corrected the claim that TVMaze "offers a single episode ordering" and the stated
    cause of the ambiguous-title dropdown (duplicate numbers from the provider, no longer
    aired versus DVD), and documented the refresh. Closed the "Title language live refresh"
    TODO, and recorded the investigation of an episode-ordering dropdown as a deferred TODO.
- **Notes:**
  - Completes the Title language live refresh that #59 deliberately deferred.
  - Each refresh re-searches and re-downloads every loaded show (about two v4 requests per
    distinct show), and episode titles picked by hand on affected rows are reset.
  - A listing download already in flight when the setting changes can still deliver a late
    callback. `listingsComplete()` always reads the row's current show, so at worst the row
    briefly shows "no listings" until the new listing arrives and corrects it.
  - The two model methods are unit-tested; the refresh wiring lives in the untested `view/`
    layer and is not covered by automated tests.

---

### 67) New Matching entries insert at the top; Add/Update actually updates
- **Why:** A newly added Overrides or Disambiguations entry was appended to the bottom
  of the table, out of view in a long list, so the user could not see what they had just
  added. While implementing that, a latent bug surfaced: "Add / Update" could never
  update an existing entry. Its duplicate-key lookup read column 0, the status-icon
  column, which is always empty, instead of column 1 where the key lives. The lookup
  therefore never matched and every update appended a duplicate row. The resulting
  unreachable update branch was wrong too: it wrote only two cells, which would have put
  the key in the icon column.
- **Where:** `org.tvrenamer.view.MatchingTableKeys` (new, SWT-free key lookup),
  `org.tvrenamer.view.PreferencesDialog` (`upsertMatchingRow` and `rowCells` replace the
  two near-identical upserts; both Add/Update handlers).
- **What we did:**
  - New entries insert at row 0, and any active column sort is cleared at the same time,
    so the header arrow cannot contradict the order the row was placed in.
  - Extracted the key lookup into `MatchingTableKeys.indexOfKey`, which searches the key
    column case-insensitively, ignores surrounding whitespace, and skips null or short
    rows. It has no SWT dependency and is unit-tested, including a regression test that
    the status-icon column is never searched.
  - A row the user has explicitly selected stays the edit target whatever its key, which
    is the existing click-a-row-to-edit flow.
  - `upsertMatchingRow` returns the index of the row it added or updated, and the
    handlers validate that row. They previously validated `getItemCount() - 1`, an
    assumption that only held while entries were appended.
  - Deliberately did not auto-select the new row. It would have made the validation
    index fall out for free, but a selected row makes the next Add/Update overwrite it
    rather than add, and selecting also reloads the edit fields.
  - The two upsert methods were duplicates of each other and now share one
    implementation, so the dialog is smaller than before this change.
- **Notes:**
  - Saving writes the table's current order to the preferences file, so new entries stay
    at the top when Preferences is reopened. Harmless, since both maps are keyed lookups.
  - Investigated alongside a report of the action button being disabled while rows were
    matched and ticked. That is unrelated to this change and remains unreproduced; it is
    recorded in `docs/TODO.md`.

---

### 68) SWT manifest workaround retired on SWT 3.135.0
- **Why:** `build.gradle` injected `SWT-OS`/`SWT-Arch` manifest attributes into both fat
  jars so SWT's `isLoadable()` check would pass after the Shadow plugin rewrote the
  manifest (background in #37). The upstream issue was closed before 3.134.0, but a test
  on 2026-09-05 found the attributes were still required: without them the application
  died at startup with "Libraries for platform win32 cannot be loaded because of
  incompatible environment". SWT 3.135.0 finally makes them unnecessary.
- **Where:** `build.gradle` (the `swtManifestAttributes` definition and the two
  `manifest { ... }` blocks in `shadowJar` and `shadowJarVersioned`).
- **What we did:**
  - Removed the definition and both manifest blocks, and confirmed the shaded jar no
    longer carries either attribute.
  - Verified at runtime twice, because a green build proves nothing for this failure: the
    fat jar ran until a timed kill, and the packaged Launch4j executable spawned a JVM
    that was still alive ten seconds later with no fatal-error log written.
- **Notes:**
  - The failure mode is at startup rather than at build time, so any future SWT change
    should be re-checked by launching the artifact, not by building it. The first EXE
    check looked like a pass because the Launch4j wrapper exits as soon as it has spawned
    the JVM, which makes its exit code meaningless on its own.
  - Closes the TODO entry that had carried the negative result from SWT 3.134.0.

---

### 69) Matching tables open in alphabetical order
- **Why:** The Overrides and Disambiguations tables were filled straight from the
  preferences map, so they displayed in file (insertion) order. Sorting existed only as an
  on-demand header click, added in #65. For lists long enough to need scrolling, the
  useful default is alphabetical by the key being looked up.
- **Where:** `org.tvrenamer.view.PreferencesDialog` (`populateMatchingTable` replaces the
  two identical populate loops).
- **What we did:**
  - Both tables are now filled in key order and open alphabetically, with the key column
    marked as the sort column so the header reflects the order actually on screen.
  - Ordering reuses `MatchingTableSorter.byColumn`, the same comparator a header click
    uses, so opening the dialog and clicking the heading cannot disagree. It is already
    unit-tested, including case-insensitivity and a deterministic tie-break.
  - The two populate loops were identical and are now one helper.
- **Notes:**
  - A newly added entry still goes to the top and clears the sort indicator (#67), so it
    stays visible for the rest of the session and takes its alphabetical place the next
    time Preferences is opened.
  - Saving still writes the table's current order to the preferences file. That order is
    now cosmetic, since the display sorts on open.

---

### 70) Pinned series ids work even when the name search misses the series
- **Why:** TheTVDB v4 search can return nothing for a series' full title while shorter
  fragments of the same title find it, and `/series/{id}` returns it normally. A pinned
  Disambiguation id was only ever used to choose among search results, so for such a
  series Validate reported "No matches" and renaming failed, even with the correct id
  pinned. Nothing in the app looked a series up by id.
- **Where:** `EpisodeDataProvider` (new `addShowOptionById` and default
  `getShowOptions(showName, pinnedId)`), `TheTVDBv4Provider`, `TvMazeProvider`,
  `TvdbV4Client.seriesJson`, `V4Parser.parseSeries`, `TvMazeClient.showJson`,
  `TvMazeParser.parseShow`, and the callers in `ShowStore` and `PreferencesDialog`.
- **What we did:**
  - After the name search, if a pinned id is not among the results, the provider fetches
    that series by id (`/series/{id}` on v4, `/shows/{id}` on TVMaze) and adds it to the
    candidates. The unified evaluator then picks it as before.
  - Runtime and both Matching-tab validations (Disambiguation and Override rows) go
    through the same method, so validation and renaming still agree.
  - Only an all-digit id is spliced into the request path, since pins come from a
    user-editable preferences file. An id the provider does not know leaves the search
    results unchanged.
  - Regression tests cover the missed-search case on both providers, no extra request
    when the search already has the pin, an unknown id, and a non-numeric id.
- **Notes:**
  - This only helps series that are pinned. An unpinned series the search misses still
    needs an Override to a search text that finds it.
  - A mistyped pin can now select a series the search would never have offered.
    Validate shows "Pinned match is valid" either way, so check the id.

---

### 71) Adding a pin re-queries rows that were already unfound
- **Why:** After #70, a pin added for a row already in the table still showed "not found"
  until the app was restarted. Saving the Matching tab re-matched unfound rows, but the
  row's query string was unchanged by the pin, so `ShowStore.mapStringToShow` replayed the
  cached failed lookup without asking the provider. The override path assumed a changed
  entry always means a new query string, which holds for Overrides but not for pins.
- **Where:** `org.tvrenamer.view.ResultsTable` (`SHOW_NAME_OVERRIDES` handling and the
  `rematchRows` javadoc).
- **What we did:**
  - The re-match after a Matching-tab save now forgets cached failed lookups first, as the
    provider-switch path already did. Cached successful matches are never dropped.
  - Reproduced and verified against the live provider with a harness running the table's
    sequence (lookup, add pin, re-match): FAILED before, found after.
- **Notes:**
  - No automated regression test: the fix is in the SWT view layer, and `ShowStore` calls
    the real provider with no seam to inject a fake. Worth extracting the re-match policy
    out of `ResultsTable` in a future review round.
  - Each Matching-tab save now re-queries the provider once per distinct unfound show,
    where before the replayed failure cost nothing.

---

### 72) Episodes without a translated title no longer fail the whole listing
- **Why:** For a series with no episode titles in the chosen title language, TheTVDB v4
  answers the language-qualified listing with 200 and `"name": null` for every episode.
  The null reached `EpisodeReplacementFormatter.format`, which threw a
  NullPointerException. The exception was thrown inside a listings listener, so it
  propagated back into the download thread and every file for the series showed
  "Downloading show listings failed", although the download itself had succeeded.
- **Where:** `org.tvrenamer.controller.TheTVDBv4Provider` (`fillMissingTitles`),
  `org.tvrenamer.model.EpisodeInfo` (`withEpisodeName`),
  `org.tvrenamer.model.EpisodeReplacementFormatter`.
- **What we did:**
  - When the listing in the chosen language has episodes without a title, the provider
    fetches the original-language listing once and fills each missing title from it,
    matched by episode id. Titles that do exist in the chosen language are kept. This is
    what TheTVDB itself shows when a translation is missing.
  - If that extra fetch fails, the listing is kept as is.
  - The formatter treats a null title as empty, so a missing title can no longer crash a
    rename whichever provider supplied it.
  - Regression tests: per-episode fallback, fallback-fetch failure, and the formatter
    with a null title. Verified against the live API with a real affected series.
- **Notes:**
  - Filenames for such a series get original-language episode titles, not English ones.
  - Not fixed here: an exception in one listings listener still turns a successful
    download into a failure for every listener of that series (`Series.listingsSucceeded`
    runs listeners on the download thread). Worth isolating in a future review round.

### 73) The Hint link pre-fills the name the row shows, and overrides match it
- **Why:** An unfound row shows `No info for "..."` with the normalized query string
  (lower case, underscores and punctuation turned into spaces), but "click to set Hint"
  pre-filled the raw name parsed from the filename. Overrides were matched against that
  raw name, ignoring only case, so an override typed from the text the row shows never
  matched and the user could not tell which name to use.
- **Where:** `org.tvrenamer.view.ResultsTable` (`setUnfoundShowLink`),
  `org.tvrenamer.model.UserPreferences` (`resolveShowName`),
  `org.tvrenamer.view.MatchingTableKeys` (`indexOfKey`), `PreferencesDialog` tooltip,
  `help/show-matching.html`.
- **What we did:**
  - The Hint link pre-fills the query string, the same text the row shows and the
    provider was searched with.
  - `resolveShowName` compares normalized query strings, so a key written either as the
    raw parsed name or as the query string matches. Existing overrides keep working.
  - Duplicate detection in the Matching tables uses the same comparison, so the two
    spellings of one name update a single row instead of adding a competing one.
  - Tooltip and help updated; regression test `ShowNameOverrideMatchingTest`.
- **Notes:**
  - Matching is looser than before: names differing only in punctuation now count as the
    same name.
  - Saved overrides whose keys already normalize to the same text are not merged; which
    one wins depends on map order.

### 74) MP4 tagging via ffmpeg no longer strips merged subtitle tracks
- **Why:** With AtomicParsley absent, MP4 tagging falls back to an ffmpeg remux
  (`-c copy` to a temp file, then replace). The command had no `-map`, so ffmpeg's default
  stream selection kept one video and one audio stream and dropped every subtitle track.
  The merge logged success, then tagging silently removed the track it had just added.
- **Where:** `org.tvrenamer.controller.metadata.Mp4MetadataTagger` (`buildFfmpegCommand`),
  `Mp4MetadataTaggerTest`, `help/metadata-tagging.html`, `docs/Tagging Spec.md`.
- **What we did:**
  - The ffmpeg command passes `-map 0`, keeping every input stream.
  - Command construction moved into a package-private static so a test pins `-map 0`.
- **Notes:**
  - `-map 0` also copies data streams; a source with a stream ffmpeg cannot write back to
    MP4 now fails to tag instead of silently losing the stream. The original file is
    untouched in that case (ffmpeg writes to a temp file).
  - AtomicParsley edits in place and was never affected.

### 75) Remove emptied directories no longer climbs into parent folders
- **Why:** After a move, "Remove emptied directories" deleted the source folder and then
  kept walking up, deleting each parent that became empty. Processing the last show in a
  download folder could delete the download folder itself.
- **Where:** `org.tvrenamer.controller.util.FileUtilities` (`removeIfEmpty`, replaces
  `removeWhileEmpty`), `FileMover.tryToMoveRealPaths`, `FileUtilsTest`,
  `Constants.REMOVE_EMPTIED_TOOLTIP`, `help/preferences.html`.
- **What we did:**
  - Only the folder the file was moved out of is removed, and only if it is now empty.
    Parent folders are never touched.
  - Emptiness is checked before deleting, so a non-empty folder no longer logs a warning.
  - Tests pin that an emptied parent and grandparent survive.
- **Notes:**
  - Nested layouts (`Show/Season 1/file`) now leave an empty `Show` folder behind.
    Bounding the walk at the folder the user added would clean more, but `FileMover`
    does not know that root today.

### 76) Right-click menu: Choose Show and Edit Matching Rule
- **Why:** A row that matched the wrong show could only be fixed by typing an override
  or a series ID into Preferences by hand. The "click to set Hint" link only appeared on
  unfound rows, and "Hint" meant a matching rule while the show chooser was elsewhere.
- **Where:** `ResultsTable` (`setupRowContextMenu`, `chooseShowForItems`,
  `applyShowSelections`, `openMatchingRule`, `rematchRows`), `ShowStore`
  (`searchCandidates`, `forgetLookupIfNotPinned`), `ShowName` (`searchOnly`,
  `forgetMatchIfNotPinned`), `ShowSelectionEvaluator.rankOptions`,
  `BatchShowDisambiguationDialog`, `PreferencesDialog.open(int, String, String)`,
  `help/show-matching.html`, `help/preferences.html`, `ShowNameTest`,
  `ShowSelectionEvaluatorTest`.
- **What we did:**
  - Right-clicking the table offers **Choose Show...** (searches the provider again and
    opens the Select Shows dialog with every result, best first; several selected rows
    give one dialog, one entry per show name) and **Edit Matching Rule...** (Preferences >
    Matching with the override "Extracted show" and the disambiguation "Query string"
    pre-filled from the row, so the user sees what was extracted and searched for;
    "Replace with" starts as the current name, selected, ready to edit or type over).
  - Every route into Matching from the main window (the menu, and Choose Show finding
    nothing) goes through one helper and fills both fields. The query string is the
    override-applied name, which is what a disambiguation pin is keyed on.
  - When a search finds nothing, a message says so and offers to open Matching.
  - The unfound-row link now reads "add a rule in Preferences > Matching" and opens
    Matching directly. That row's search already came back empty, so offering to choose
    from a fresh search would only fail again.
  - Fixed: the query-string normalisation split every CamelCaps word, so a name already
    written with spaces, such as "Solar Drift StarBase", was searched as "solar drift star
    base" and the provider found nothing. The split now applies only to run-together names
    with no spaces, dots, underscores or hyphens ("LoreBusters"). `StringUtils`
    (`replacePunctuation`), `StringUtilsTest`. A remembered show choice saved under the old
    split query string no longer matches and will be asked again.
  - The Select Shows dialog says a choice applies to every file with that show name and
    is remembered under Preferences > Matching.
  - Fixed: re-choosing a show that had already matched did nothing for the rest of the
    session, because the re-match replayed the cached match. A cached match that is not
    the pinned series is now dropped before re-matching. This also fixes changing a pin
    by hand in Preferences.
- **Notes:**
  - The drop-down and link in the Proposed File Path cell take their own right-clicks,
    so the menu appears when right-clicking elsewhere on the row (the file name).
  - The search uses a detached `ShowName`, so it cannot disturb a lookup in flight for
    the same name.
  - The dialog still lists at most 5 results per show.
  - Replaced a real show name in the "Query string" tooltip example.

### 77) Movies: classify, match on TMDB, rename, move and tag
- **Why:** Movies were named and tagged in a separate tool. TVRenamer already had the
  table, rename/move runner and tagging tools, so movies now go through the same flow,
  mixed in one batch with TV episodes.
- **Where:** `MovieFilenameParser`, `FilenameParser.classifyAsMovie`, `controller/tmdb/`
  (`TmdbClient`, `TmdbParser`, `MovieMatcher`, `TmdbMovieService`, `PosterDownloader`),
  `controller/omdb/OmdbClient`, `MovieLookup`, `model/` (`MediaKind`, `Movie`,
  `MovieCandidate`, `MovieReplacementFormatter`, movie state on `FileEpisode`),
  `metadata/MovieTagBuilder` plus movie branches in `MkvMetadataTagger` and
  `Mp4MetadataTagger`, `view/MoviesPreferencesTab`, `view/MovieChooserDialog`,
  `ResultsTable` (movie lookup, Select Movie, row menu), `help/movies.html`,
  `docs/Movies Spec.md`.
- **What we did:**
  - `.mkv`/`.mp4` files with no strong episode marker become movies when they carry a
    clean release year or match no TV pattern. Loose-pattern TV names without a year
    are unchanged. Row menu: Treat as Movie / Treat as TV Episode re-parse the row.
  - TMDB search (with year, then without), ranking by title, year and popularity; a
    clear exact match is picked automatically, otherwise the row shows Select Movie...
    and a chooser with search. Choices apply to matching pending rows for the session.
  - New Movies preferences tab: detection on/off, TMDB key (v3 key or v4 token), OMDb
    key (US rating fallback), movie folder, rename mask (`%T (%Y)`), rating country,
    cover art. Keys are validated online and never written to error messages.
  - Movies rename via the movie mask and move flat into the movie folder.
  - Tagging writes the same field set as common movie taggers: MKV global tags at
    target 50 plus a replaced `cover.jpg` attachment; MP4 iTunes atoms with
    `stik=Movie`, content rating and replaced artwork (ffmpeg fallback: text only).
- **Notes:**
  - mkvpropedit exits 1 when there was no old cover to delete; that is treated as
    success.
  - Fixed in passing: `HelpLauncher` did not extract `subtitle-merge.html`, so that
    help link was broken in the packaged app.
  - The "Tag video files with episode metadata" checkbox is now "Tag video files with
    metadata", since it also covers movies.
  - Right-click **Choose Poster...** on a matched movie row opens a grid of TMDB
    posters (current first, then English, textless, other languages; up to 60) and
    the pick is used as cover art when the row is tagged. `PosterChooserDialog`,
    `TmdbImageFetcher` (path-validated, size-capped, JPEG-checked fetch shared with
    cover download), `TmdbParser.parsePosters`.
  - MP4 movies also get the IMDb id as `----:com.apple.iTunes:IMDB` (MKV already had
    an `IMDB` tag).
  - Tagging no longer fails silently. A row whose file was moved but not fully tagged
    shows a note before the new name ("Not tagged: tagging is off" for movie rows,
    "Not tagged: <tool> not found", "Tagging failed", "Tagged without cover art") and
    is not auto-cleared. TV rows get no note when tagging is simply off. Prompted by a
    movie that went through while tagging was off and looked like a success.
    `FileEpisode.tagNote`, `FileMover.tagFileIfEnabled`,
    `MetadataTaggingController.missingToolDescription`, `ResultsTable.finishMove`.
    The two taggers are now `final`.
  - MKV re-tagging removes every existing cover attachment, not just `cover.jpg`.
    Files from another tool carried a `cover.png`, so they ended up with two covers.
    The tagger now lists attachments with the `mkvmerge` beside `mkvpropedit`
    (`mkvmerge -J`) and deletes each `cover.*`, `small_cover.*`, `cover_land.*` and
    `small_cover_land.*` before adding the poster. If the listing fails it falls back
    to deleting `cover.jpg` only. MP4 already removed all artwork. The preference now
    reads "Embed poster as cover art (overwrites previous)".
    `MovieTagBuilder.coverAttachmentNames`, `MkvMetadataTagger.existingCoverNames`.

### 78) Movies: Plex edition tags
- **Why:** Plex shows several versions of one film when each file name carries an
  `{edition-X}` tag. Renaming a movie rebuilt the name from the mask and silently
  dropped any existing tag, and edition keywords in release names were lost too.
- **Where:** `MovieFilenameParser` (`removeEditionTag`, `detectEditions`,
  `MovieNameInfo.taggedEdition/detectedEdition`), `FilenameParser.classifyAsMovie`,
  `FileEpisode.setMovieEditions/getMovieEdition`, `MovieReplacementFormatter.format`
  (edition overload), `UserPreferences.moviePlexEditions` (persisted),
  `MoviesPreferencesTab`, `help/movies.html`.
- **What we did:**
  - An existing `{edition-X}` tag is always kept on rename, verbatim, whatever the
    setting. Common mistakes are read leniently and rewritten correctly:
    `{editon-`, `{edtion-`, `{edtition-`, `[edition-...}`, `{edition-...)`, and a lone
    keyword run followed by `}` ("(1970) Remastered}").
  - New "Support Plex editions" option (off by default): edition keywords after the
    year become a tag. Recognised: Criterion, Director's Cut (also Directors Cut,
    Directors.Cut, DirectorsCut), Unrated, Ultimate, Uncut, Extended, IMAX, Special
    Edition, Colorized (also Colourised/Colorised), Remastered (also Remaster).
    Several are joined with ", " in a fixed order with Remastered last.
  - Keywords before the year are left in the title, so titles that end in an edition
    word are not misread. With no year, a trailing keyword run is moved out of the
    title so the TMDB search uses the bare title.
  - Text inside an edition tag no longer counts as a year or an episode number.
  - Dry run over a 6,000-file library: all 506 existing tags read, 7 malformed tags
    repaired, 3 files gained an edition from keywords, no false positives.

### 79) Preferences grouped by task; movie rename format beside the TV one
- **Why:** The tabs mixed two groupings: Movies and Matching by content type,
  Renaming by task, and General held app-wide settings next to TV-only ones. Movie
  users read past TV settings, and the TV and movie data sources lived on different
  tabs. Users wanted the TV and movie rename formats side by side.
- **Where:** `PreferencesDialog` (one `create*Tab` per tab, `initializeControls`),
  `MoviePreferenceSections` (was `MoviesPreferencesTab`), new `TokenPills`,
  `MovieReplacementFormatter` (`%D`), `Constants`, help pages. Design and plan in
  `docs/superpowers/specs|plans/2026-12-03-preferences-reorg*`.
- **What we did:**
  - Tabs: General (adding files, file handling, application), Renaming, Moving,
    Data Sources, Tagging, Matching. Each task tab has a TV Episodes section and a
    Movies section where both apply. Prefs keys unchanged, so no migration.
  - "Enable renaming" / "Enable moving" sit at the top of their tabs and also grey
    out the movie fields; tagging greys out movie cover art and rating country.
    "Remove emptied directories" now follows Enable moving too.
  - The movie format has clickable/draggable token pills and a preview produced by
    the real formatter. Pills wrap instead of stacking one per line.
  - New `%D` director token (first director). A missing value also removes a
    dangling or doubled ` - ` separator, not just empty brackets.
  - Kept one rename switch for TV and movies: separate ones would leave the main
    window's Rename/Full/Dry Run button unable to describe a mixed batch.

### 80) Removed the dead "preload folder" setting
- **Why:** Help described a preference that scans a folder at startup, but it had
  no control, was never saved or loaded, and was always null, so the startup scan
  never ran. Drag and drop and Add Folder already cover the need.
- **Where:** `UserPreferences`, `UserPreference`, `EpisodeDb`, `ResultsTable`;
  help pages `preferences.html`, `adding-files.html`, `index.html`.
- **What we did:** Removed the field, getter, enum value, `EpisodeDb.preload()` and
  its startup call, and every help mention.

### 81) Renaming and Moving merged into one Rename & Move tab
- **Why:** After #79 every tab was less than half full except Matching, and the
  Renaming and Moving tabs answer one question: what is the file called and where
  does it end up. Splitting them hid half of the answer.
- **Where:** `PreferencesDialog.createRenameMoveTab`, `MoviePreferenceSections.createOutput`,
  new `OutputPreview` (+ `OutputPreviewTest`), `Constants.RENAME_MOVE_LABEL`,
  `preferences.html`, `movies.html`.
- **What we did:**
  - Tabs are now General, Rename & Move, Data Sources, Tagging, Matching.
  - Enable renaming, Enable moving and Remove emptied directories share the top row.
  - TV and Movies sections each hold tokens, format, folder (and season prefix for
    TV), then a Result line with the full destination path for a sample file. It
    follows the master checkboxes: original name when renaming is off,
    `(current folder)` when moving is off.
  - The path rules live in `OutputPreview` so they are unit tested; they mirror
    `FileEpisode.getMoveToDirectory()` (show folder, optional season folder; movies
    flat, falling back to the TV folder).

### 82) "Only add file types" allow list
- **Why:** Download folders hold `.txt`, `.nfo`, images and other clutter next to
  the media. Each one became a table row that failed to parse, so the user had to
  clear them by hand before renaming.
- **Where:** `UserPreferences`, `UserPreference`, `UserPreferencesPersistence`,
  `EpisodeDb`, `PreferencesDialog`, `Constants`; help pages `preferences.html`,
  `adding-files.html`; `AllowedExtensionsTest`.
- **What we did:** New General-tab field above "Ignore filenames containing",
  defaulting to every video extension `FileUtilities` knows plus every subtitle
  extension `SubtitlePairing` supports (a test keeps the three in step).
  `EpisodeDb.addFileToQueue` skips other files before a row is created. An empty
  field allows everything; a prefs file without the setting gets the defaults,
  while a saved empty value stays empty. Changing the list affects later adds only.

### 83) Ignore keywords match the filename only
- **Why:** Keywords were matched against the whole path, so a show or season folder
  whose name contained one (e.g. a show with "Proof" in its title) silently marked
  every episode inside it as ignored. The label also said "files", not paths.
- **Where:** `EpisodeDb.ignorableReason`, `Constants` (label and tooltip), help
  `preferences.html`; `EpisodeDbIgnoreTest`.
- **What we did:** Matching now looks at the file's own name only, and the label
  reads "Ignore filenames containing". Trade-off: a file inside a "Sample" folder
  is no longer ignored unless its own name contains the keyword.

### 84) Code Review Round 5: High and Medium findings (#1-36) resolved
- **Why:** First review since Round 4, covering 108 commits (Movies, TVMaze default,
  TVDB v4, Preferences reorganisation). Run against the new 23-category
  `docs/Code Review Spec.md`. The worst findings were silent damage in the move
  pipeline, which no test ran with more than one file.
- **Where:** `docs/Code-Review-261204.md` (findings, dispositions, status).
- **What:**
  - Move pipeline (tests first, 16 multi-file MoveRunner tests): subtitles no longer
    clash with their own video; a batch's own files are not conflicts; movie years are
    not season/episode numbers; Always Overwrite cannot let batch files replace each
    other; a failed overwrite keeps the existing file (Windows REPLACE_EXISTING deleted
    the target before trying the move; now an atomic move); same-file guards; case-only
    renames happen; duplicate cleanup uses the Recycle Bin.
  - Silent wrong results: season prefix keeps its trailing space on reload; a cleared
    ignore list stays empty; the episode combo keeps the user's choice; no 99-character
    cap on folder/format fields; Save writes the TVDB key before switching provider.
  - Network: one shared transport (`controller.net`) with a per-host rate limiter,
    Retry-After, retries on 429/5xx/IO, transient failures not cached; lookups always
    notify listeners; show pins record their provider (bare legacy pins migrate as
    tvdb); provider-switch race closed; Validate tells "rejected" from "unreachable".
  - External tools: Windows argument quoting; size-scaled tagging timeout; ffmpeg
    remux goes through the integrity gate; MP4Box `#` in paths (dropped in Round 4).
  - Parsing and movies: per-token CamelCase split; frame rate/bit depth stay movies;
    movie subtitles classified as movies; subtitle language tags kept on rename (TV
    too, which previously dropped them); year field in Choose Movie.
  - Preferences and UI: session Move checkbox no longer saved; unreadable prefs.xml
    backed up and reported; movie folder validated; files in a folder named exactly
    like an ignore keyword are ignored; in-memory table sort; adding files runs on a
    worker thread.
  - Docs, policy, build: help/README drift fixed and pinned by `HelpDocsConsistencyTest`;
    real names replaced in test data, specs and README; versioned jar is a copy of
    tvrenamer.jar with a CI Main-Class check; debug mode logs FINE for org.tvrenamer.
  - Tests now run with `user.home` under `build/test-home` (a test had overwritten the
    real prefs.xml during this round). Suite: 656 to 793 tests.
- **Notes:** #50 declined (no notice for files skipped by the type filter). Lows
  (#37-65) handled in #85.

### 85) Code Review Round 5: Low findings (#37-49, #51-65) resolved
- **Why:** The Lows from `docs/Code-Review-261204.md`, implemented as recommended
  in the review.
- **Where:** Four branches merged together: build/CI/policy, move/tools/movies,
  providers/dead code, preferences/UI.
- **What:**
  - Build and CI: Gradle wrapper 9.9.2 (checksum verified), GitHub Actions pinned
    to commit SHAs, CLAUDE.md and the review spec updated (parsing-token and
    player-name exceptions, out-of-scope items go to TODO in the same commit).
  - Move and names: a subtitle follows its video's `versions\` index ("Name (2).en.srt");
    the episode basename goes through `sanitisePathComponent` (reserved names,
    trailing dots and spaces) and falls back to the original name when nothing is
    left; Save refuses a TV format with no season, episode or title token; quotes
    are stripped from the TV folder.
  - Movies: mask tokens expanded in one pass; `--contentRating` only for US, and a
    country change refreshes matched rows' certification; title matching keeps
    letters and digits of any script.
  - External tools: PATH hits resolved to absolute paths at detection; a killed
    process is awaited before returning.
  - Providers: a rejected TVDB v4 key is not resent until it changes; null-id
    episodes skipped; one search per shared query string; a non-JSON TMDB body is
    a transient failure, not a cached "not found"; typed selection-required flag
    and one show-listener factory (rematch shows "Select Show"); Select Show
    marking uses the override-applied query.
  - Network: a non-retryable HTTP status (404) is no longer retried by the download
    loop (it caught its own exception). `TvdbV4Transport` is now
    `controller.net.HttpTransport`, `JdkHttpTransport` moved to `controller.net`,
    `TvdbProviders` renamed `EpisodeDataProviders`; JSON helpers shared in
    `JsonFields`.
  - Dead code removed: the discontinued-API chain, `XPathUtilities`, `Fields.themeMode`
    and about a dozen unused constants.
  - Preferences and UI: invalid prefs.xml values logged with the default used
    (a non-boolean now keeps the default, one-character ignore keywords dropped);
    Preferences theme palette disposed with its shell; one destination refresh per
    Save; both lists split on commas and semicolons only (a space is part of an
    ignore keyword); sentence-case labels without colons; `updateUserPreferences`
    is an exhaustive switch.
  - Text and docs: provider tooltip, missing-key message and ignore tooltip match
    behaviour; help names the real action buttons (Dry Run, Rename, Move, Full),
    pinned by a test; specials-on-TVMaze note; Movies, Strings, Unified Evaluator
    and Title Language specs refreshed.
  - Suite: 793 to 836 tests.
- **Notes:** Deferred to TODO: provider `getShowOptions` sharing, the subtitle
  index edge case in `versions\`, and a denylist scan for real names. Earlier
  entries keep the class names that were current when they were written.

### 86) Minimum Java version raised from 17 to 21
- **Why:** SWT has been compiled for Java 21 since 3.133.0 (adopted 2026-03-28,
  first tagged in v1.0.257), so the app could no longer load on Java 17 even though
  the EXE and the docs still accepted it. CI builds and tests on JDK 21 only, so
  nothing flagged the mismatch.
- **Where:** `build.gradle`, `README.md`, `CLAUDE.md`, help pages (Getting Started,
  Troubleshooting), `docs/tv-and-movies-explainer.html`.
- **What:** `options.release` and the Launch4j `jreMinVersion` are both 21, so the EXE
  asks for a newer Java instead of failing while loading SWT. Docs state Java 21+.

---

## Related records

- Release notes live in GitHub Releases (local copies removed 2026-12-04).
- Specs:
  - `docs/Unified Evaluator Spec.md`
  - `docs/Unifying Matches Spec.md`
  - `docs/Strings Spec.md`
  - `docs/Episode Chain Spec.md`
