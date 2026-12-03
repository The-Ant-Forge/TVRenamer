# Preferences Reorganisation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Reorganise the Preferences dialog into six task-based tabs and add a movie rename template section (pills, preview, `%D` director token) on the Renaming tab.

**Architecture:** `PreferencesDialog` keeps owning the dialog and TV controls; it creates one composite per tab and places sections on them. Movie controls move from a self-built tab (`MoviesPreferencesTab`) to a `MoviePreferenceSections` class whose methods fill a given parent. Token pill code moves to a reusable `TokenPills` helper bound to a target `Text`.

**Tech Stack:** Java 21 toolchain, SWT, JUnit 5, Gradle.

**Spec:** `docs/superpowers/specs/2026-12-03-preferences-reorg-design.md`

## Global Constraints

- Prefs storage keys unchanged; no migration.
- No real show, studio, streaming-service or scene names in code, tests or docs (sample movie: "Solar Drift", director "Ada Marsh").
- No em or en dashes in new text.
- `./gradlew clean build` before each commit.

## Review Focus

- `%D` with no director: `"%D - %T (%Y)"` must give `Solar Drift (2019)`, not `- Solar Drift (2019)`.
- `%D` with no director mid-mask: `"%T - %D - %Y"` must give `Solar Drift - 2019`.
- Multiple directors: only the first is used.
- "Open on Matching tab" still selects Matching (selected by item reference, not index).
- Save still validates the TV destination when moving is enabled, now on the Moving tab.

---

### Task 1: `%D` director token

**Files:** Modify `src/main/java/org/tvrenamer/model/MovieReplacementFormatter.java`; Test `src/test/java/org/tvrenamer/model/MovieRenameTest.java`

**Produces:** `MovieReplacementFormatter.DIRECTOR_TOKEN = "%D"`.

- [ ] Tests: `directorToken` (`"%D - %T (%Y)"` with directors `[Ada Marsh, Bo Lind]` gives `Ada Marsh - Solar Drift (2019)`), `missingDirectorLeavesNoDanglingSeparator` (both Review Focus cases above). Run, expect FAIL.
- [ ] Replace `%D` with first director or `""`; after the bracket tidy, collapse repeated `-` separators to one ` - ` and strip leading/trailing `-`/whitespace. Run, expect PASS. Commit.

### Task 2: Extract `TokenPills`

**Files:** Create `src/main/java/org/tvrenamer/view/TokenPills.java`; Modify `PreferencesDialog.java` (remove pill/drag/insert code).

**Produces:** `static Composite TokenPills.createContainer(Composite parent, int wrapWidth)`; `static void TokenPills.add(Composite container, String label, String token, Text target)`; `static void TokenPills.makeDropTarget(Text target)`.

- [ ] Move `createTokenPill`, `insertTokenAtCaret`, `createTokenDragSource`, `PreferencesDropTargetListener` and pill constants into `TokenPills`, parameterised on the target `Text`. Container is a horizontal wrapping `RowLayout` with `widthHint = wrapWidth`.
- [ ] Build; manually open Preferences, click and drag a TV pill. Commit.

### Task 3: Six-tab layout

**Files:** Modify `PreferencesDialog.java`, `MoviesPreferencesTab.java` (renamed to `MoviePreferenceSections.java`), `Constants.java`.

**Consumes:** Task 1 token, Task 2 `TokenPills`.
**Produces:** `MoviePreferenceSections` with `createDataSources(Composite)`, `createRenaming(Composite)`, `createFolder(Composite)`, `createTagging(Composite)`, `setRenameEnabled(boolean)`, `setMoveEnabled(boolean)`, `save(UserPreferences)`.

- [ ] Tabs in order General, Renaming, Moving, Data Sources, Tagging, Matching, contents per spec layout table. Section headers via the dialog's `createSectionHeader`.
- [ ] Rename checkbox toggles TV template + movie template + editions; move checkbox toggles TV folder, season prefix, movie folder.
- [ ] Movie preview via `MovieReplacementFormatter.format` on sample movie `Solar Drift`, 2019, director `Ada Marsh`, `1080p`.
- [ ] Rename labels to "Enable renaming" / "Enable moving"; fix tooltip text naming the Movies tab.
- [ ] `./gradlew clean build shadowJar`; open each tab, check layout, save/reopen round trip, Matching link. Commit.

### Task 4: Docs

**Files:** help `preferences.html`, `movies.html`, `renaming.html`, `subtitle-merge.html`, `troubleshooting.html`, `metadata-tagging.html` (only where a tab is named); `docs/Completed.md`.

- [ ] Restructure `preferences.html` by tab; update tab names elsewhere; add `%D` row to the movies token table. Commit.
