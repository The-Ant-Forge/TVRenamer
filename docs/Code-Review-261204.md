# Code Review Round 5 (December 2026)

Review against `docs/Code Review Spec.md` (23 categories). Base: commit
`965f4264` (Round 4 document), head `92ce8094`.

**Process note:** 108 commits since Round 4, against a trigger of ~30. Movies,
the TVMaze default provider, TVDB v1 removal and v4 addition, title language,
and the Preferences reorganisation all landed unreviewed. The size of this
document reflects that backlog.

Conducted as five parallel slice reviews (Movies; TV providers and network;
file pipeline; view layer and preferences; build, docs and policy), then
consolidated. Findings reported by more than one slice are merged and noted.
Several findings were confirmed by running small harnesses against
`build/classes` outside the repo; the lead reviewer re-read the code for every
High finding.

**Status:** #1-36 approved and implemented (2026-12-05, Completed #84). #50 declined. Lows #37-49 and #51-65 implemented as recommended (2026-12-05, Completed #85); provider `getShowOptions` sharing (part of #56) deferred to TODO.

---

## Carry-forward from Round 4

Round 4 closed all 51 findings and deferred none. Rechecked:

| Round 4 item | Status |
|---|---|
| #4 CLAUDE.md prerequisites | Holds. |
| #33 README dependency versions | Holds (README points to the catalog). New, different gap: Gson missing from dependency lists (#61). |
| #34 preferences.html drift | **RECURRED** for the third round running (#29). Needs a structural fix: a help-consistency test. |
| #23 CI upload glob | Holds, but the versioned jar it uploads has no Main-Class (#14). |
| #35 real names | **Partly recurred** in two files added since; test data was never in its scope (#30). Needs a structural guard. |
| #14 MP4Box `#` in subtitle path | **DROPPED**: never fixed, never deferred, not in TODO.md (#21). |
| #10 provider retry/backoff | **RECURRED**: the fix lived in the TVDB v1 HTTP path, which was deleted (#10). |
| #7 prefs corruption recovery | Partly holds: writes are atomic, but a malformed file is still silently reset (#25). |
| #17, #21, #22, #44-#47, #13 | Hold. |
| Out-of-scope: external-tool re-detect action | Never reached TODO.md (#65). |
| Out-of-scope: ResultsTable decomposition | Never reached TODO.md; file has grown from ~2,860 to ~3,460 lines (#65). |
| Out-of-scope: SWT-OS/SWT-Arch workaround removal | Done (Completed #68); one orphan comment left (#61). |

---

## Summary table

Impact: H/M/L. Effort: S/M/L. Risk (of the fix): L/M/H. Conf: C = confirmed
(code read and/or harness), P = plausible (code path confirmed, trigger
depends on environment).

| # | Category | Description | Action | Impact | Effort | Risk | Conf |
|---|---|---|---|---|---|---|---|
| 1 | 2 Data safety | Subtitle with same base name as its video is moved to `versions\` as "(2)" | Only video files conflict with each other | H | S | L | C |
| 2 | 2 Data safety | Batch's own source files count as conflicts; rename-in-place gets "(2)" | Exclude movers' sources from conflict scans | H | S | L | C |
| 3 | 2 Data safety | Movie year parsed as S/E; same-year movies collide into `versions\` | Skip S/E identity check for movies | H | S | L | C |
| 4 | 2 Data safety | Always Overwrite lets one batch file destroy another moved moments earlier | Always detect in-batch collisions | H | S | L | C |
| 5 | 2 Data safety | Same file via mapped drive and UNC can delete itself under overwrite | `Files.isSameFile` before any overwrite/delete | H | S | L | P |
| 6 | 17 Persisted state | Trailing space in season prefix lost on reload: "Season1" folders | Stop trimming scalar values | H | S | L | C |
| 7 | 1 Correctness | User's choice in a two-option episode combo reverted on sort/refresh/Rename | Fuzzy pre-select once only | H | S | L | C |
| 8 | 7 Error handling | Unexpected exception in show lookup leaves rows "Downloading" forever | Catch RuntimeException, map to FailedShow | H | S | L | C |
| 9 | 1 Correctness | Show pins carry no provider; foreign id fetched as a confident wrong match | Provider-prefixed pins + migration | H | M | M | C |
| 10 | 18 API contracts | No shared HTTP policy: TVMaze rate limit exceeded, failures cached; retries differ per provider (RECURRING) | One shared transport: limiter, Retry-After, backoff | H | M | L | P |
| 11 | 2 Data safety | Failed overwrite-rename deletes the existing destination | Clean up only files this mover created | M | S | L | C |
| 12 | 1 Correctness | Case-only rename never happens on Windows | Detect case-only difference, rename via temp | M | S | L | C |
| 13 | 1 Correctness | TV folder and rename format fields truncate at 99 characters | Remove the 99 limit for path/format fields | M | S | L | C |
| 14 | 20 Build/CI | Versioned release jar has no Main-Class | Copy tvrenamer.jar; CI manifest check | M | S | L | C |
| 15 | 14 Concurrency | Save applies provider switch before API key and language | Save key/language first, or defer | M | S | L | C |
| 16 | 14 Concurrency | Provider-switch race fills cleared caches with old-provider ids | Record provider on Series / generation counter | M | M | M | P |
| 17 | 21 External tools | Embedded quotes in overview split argv for AtomicParsley/ffmpeg | Windows argv escaper in ProcessRunner | M | S | M | C |
| 18 | 21 External tools | 30 s episode tagging timeout too short for full remux | Size-scaled timeout | M | S | L | C |
| 19 | 2 Data safety | ffmpeg tag remux replaces original with no integrity gate or retry | Reuse SubtitleSwap gate and swap | M | S | L | P |
| 20 | 1 Correctness | Movie subtitle sidecars parsed as TV "S20E19" | Classify by sibling video's kind | M | M | L | C |
| 21 | 21 External tools | MP4Box `-add` breaks on `#` in subtitle path (Round 4 #14, dropped) | Fix + pinning test | M | S | L | C |
| 22 | 2 Data safety | Duplicate cleanup deletes permanently; list can hold a file twice | Recycle Bin + dedupe | M | S | L | C |
| 23 | 17 Persisted state | Clearing "Ignore filenames containing" reverts to "sample" | Persist empty list | M | S | L | C |
| 24 | 1 Correctness | Session Move checkbox gets persisted, and drifts from Preferences | Keep override out of prefs | M | M | M | C |
| 25 | 19 Config | Malformed prefs.xml silently reset to defaults and overwritten | Back up file, tell the user | M | S | L | C |
| 26 | 13 Performance | Add Files/Folder/drop walks and parses on the UI thread | Worker + batched asyncExec | M | M | M | C |
| 27 | 13 Performance | Table sort is O(n^2) with native calls, runs on every Rename | In-memory sort, skip if unchanged | M | M | M | C |
| 28 | 22 Logging | `-Dtvrenamer.debug=true` cannot capture FINE records | Raise root level in debug mode | M | S | L | C |
| 29 | 11 Doc drift | Help/README point to removed tabs, wrong defaults, wrong filtering claims (RECURRING x3) | Fix + help-consistency test | M | S/M | L | C |
| 30 | 12 Policy | Real show titles and release-group names in test data, docs, README | Replace + denylist guard | M | M | L | C |
| 31 | 10 Test gaps | No MoveRunner test with more than one file | Add multi-file MoveRunner tests | M | M | L | C |
| 32 | 1 Correctness | CamelCase split skipped when a suffix follows ("TheQuietOnes.US") | Split per token | M | S | L | C |
| 33 | 1 Correctness | Frame rate / bit depth after year turns a movie into TV "S20E19" | Tighten BARE_NUMBER lookahead | M | S | L | C |
| 34 | 1 Correctness | Movie chooser always filters by the filename year | Year field / "any year" | L | S | L | C |
| 35 | 19 Config | Invalid movie folder string throws on every refresh | Validate and strip quotes on Save | L | S | L | P |
| 36 | 1 Correctness | Sample clips inside `Sample\` no longer ignored (side effect of #83) | Also check immediate parent folder | L | S | L | P |
| 37 | 18 API contracts | Invalid TVDB v4 key re-sent to login on every request | Remember auth failure per key | L | S | L | C |
| 38 | 1 Correctness | Specials (S00) never match on TVMaze | Document; later support | L | S | L | P |
| 39 | 1 Correctness | Tokens inside a movie title/director are re-expanded | One-pass token scan | L | S | L | C |
| 40 | 1 Correctness | Rating country change ignores matched rows; non-US rating to AtomicParsley | Refresh matched rows; map ratings | L | S | L | C/P |
| 41 | 1 Correctness | Non-Latin movie titles never auto-pick | Keep `\p{L}\p{N}` in normalize | L | S | L | C |
| 42 | 8 Security | Episode filenames skip reserved-name check; blank/token-free format accepted | `sanitisePathComponent`; validate format | L | S | L | C |
| 43 | 1 Correctness | `addIndices` comparator overflows on large files | `Long.compare` | L | S | L | C |
| 44 | 21 External tools | Bare tool names let Windows search the current directory | Resolve to absolute path at detection | L | S | L | P |
| 45 | 15 Resources | Killed process not awaited before temp-file cleanup | `waitFor` after `destroyForcibly` | L | S | L | P |
| 46 | 1 Correctness | One v4 episode with null id fails the whole listing | Skip null-id episodes | L | S | L | P |
| 47 | 14 Concurrency | Duplicate searches when two names share a query string | Atomic check-and-add on QueryString | L | S | L | C |
| 48 | 15 Resources | New HttpClient per OMDb call / Validate click | Reuse client | L | S | L | C |
| 49 | 19 Config | Invalid pref values silently defaulted, mostly unlogged | Collect warnings, show once | L | S | L | C |
| 50 | 7 Error handling | Explicitly picked files with a disallowed extension vanish silently | Report count for explicit picks | L | S | L | C |
| 51 | 9 Type safety | "Show selection required" matched by message substring; two drifted listeners | Typed flag + shared listener | L | S | L | C |
| 52 | 1 Correctness | Select Show marking uses extracted name, not override-applied name | Use `getFilenameShow()` | L | S | L | P |
| 53 | 15 Resources | Preferences ThemePalette never disposed; disposeExec pins every palette | Dispose on shell close | L | S | L | C |
| 54 | 13 Performance | One Preferences Save fires up to ~6 full-table refreshes | Coalesce via asyncExec | L | S | L | C |
| 55 | 3 Dead code | Discontinued-API latch, XPathUtilities, unused constants, unread fields | Delete | L | S | L | C |
| 56 | 5 Duplication | Provider parsers/clients duplicated; shared transport lives in `tvdb` package | Consolidate with #10 | L | M | L | C |
| 57 | 11 Doc drift | Specs and two user-visible strings describe removed code or tabs | Update | L | S | L | C |
| 58 | 20 Build/CI | Build-metadata task has no inputs; incremental builds embed stale version | Declare inputs | L | S | L | P |
| 59 | 20 Build/CI | SpotBugs runs with no visible output; unused dist tasks in CI | Upload report or baseline; disable dist | L | S | L | C |
| 60 | 20 Build/CI | Actions pinned by tag; no wrapper checksum; no dependency verification | Pin SHAs, add checksums | L | S | L | P |
| 61 | 11 Doc drift | Stale build comments; Gson missing from dependency lists; dead TestMain | Tidy | L | S | L | C |
| 62 | 22 Logging | Provider missing from prefs dump; duplicate/verbose stack traces | Tidy | L | S | L | C |
| 63 | 6 Naming | Adjacent fields use different separators; mixed label styles; non-exhaustive event switch | Align | L | S | L | C |
| 64 | 12 Policy | Functional parsing tokens name real companies; rule has no exception for them | Add written exception | L | S | L | P |
| 65 | 23 TODO audit | Round 4 out-of-scope items never reached TODO.md; stale TODO entries | Add/trim; spec closing step | L | S | L | C |

---

## Detailed findings

Ranked by impact, then effort. Findings 1-4, 11, 12, 22 and 43 all live in
`MoveRunner.resolveConflicts` / `FileMover`, code no test executes with more
than one file (#31). Write #31's tests first, then fix against them.

### 1. Subtitle with the same base name as its video goes to `versions\` as "(2)"
- **Category:** 2 Data safety. **Where:** MoveRunner.java:326-359 (groups by base name without extension), :236-245 (`addIndices`); FileMover.java:639-645.
- **Problem:** `Solar Drift [1x01] Pilot.mkv` and `.srt` share a base, so the group has 2 entries; the larger keeps the clean name and the srt gets `destIndex=2`. With moving on it lands in `<season>\versions\... (2).srt`. Harness-confirmed.
- **Scenario:** Overwrite off (default), episodes renamed with their subtitles. Every subtitle is split off; players and the post-batch merge no longer pair it. The preview showed the clean name.
- **Fix:** Only video files conflict with video files; sidecars conflict only on full name.

### 2. The batch's own source files count as existing conflicts
- **Category:** 2 Data safety / 1 Correctness. **Where:** MoveRunner.java:341-353, 378-441.
- **Problem:** Both scans of the destination folder include files that are themselves being moved. In rename-only mode the destination is the source folder, so every file finds itself. Harness: `solar.drift.s01e01.mkv` + `.srt`, rename-only, gives `destIndex` 3 and 4. FileMover applies `destIndex` (FileMover.java:639) before its "already in place" check (:680).
- **Scenario:** Rename-only batches produce "(2)"/"(3)" names; re-tidying files already in the library moves them into `versions\`. Masked only when Always Overwrite is on.
- **Fix:** Exclude every mover's current path from both scans.

### 3. Movie year parsed as season/episode; same-year movies collide
- **Category:** 2 Data safety. **Where:** MoveRunner.java:346-353 (`extractSeasonEpisode` on the destination name).
- **Problem:** "(2019)" parses as 20x19, so every same-year movie in the flat movie folder is a conflict.
- **Scenario:** Folder holds `Westmark (2019).mkv`; moving `Solar.Drift.2019.mkv` lands in `versions\Solar Drift (2019) (2).mkv`. In a real library this hits most movies.
- **Fix:** Skip the identity check for movie rows; keep the base-name check.

### 4. Always Overwrite lets one batch file destroy another
- **Category:** 2 Data safety. **Where:** MoveRunner.java:492-498 (conflict resolution skipped when overwrite on); FileMover.java:689-701; FileUtilities.java:274-298.
- **Problem:** Overwrite is meant for files already at the destination, but it also lets file B replace file A moved there seconds earlier in the same batch. A's source is gone, so A is lost.
- **Scenario:** 1080p and 720p copies of one episode both checked; the 720p replaces the 1080p.
- **Fix:** Always resolve in-batch collisions; apply overwrite only to files that existed before the batch.

### 5. Same file via mapped drive and UNC can delete itself
- **Category:** 2 Data safety. **Where:** FileMover.java:678-701 (`destPath.equals(realSrc)`), :306-318 (`copyAndDelete` deletes destination first), FileUtilities.java:334-354.
- **Problem:** Source added as `Z:\TV\...`, TV folder set as `\\server\tv`, overwrite on, file already in place. Paths differ as strings, stores differ, so copy-then-delete runs and first deletes the "existing destination", which is the source.
- **Fix:** `Files.isSameFile(realSrc, destPath)` before any overwrite or delete, and inside `copyAndDelete`. Plausible: depends on how Windows reports the two FileStores.

### 6. Season prefix loses its trailing space on every reload
- **Category:** 17 Persisted state. **Where:** UserPreferencesPersistence.java:228-229 (`getElementText` trims); FileEpisode.java:1143-1157.
- **Problem:** Default prefix `"Season "` is written correctly and read back as `"Season"` (harness-confirmed). Introduced by the XStream replacement (March 2026). The rename format loses edge spaces the same way.
- **Scenario:** After any restart, new episodes go to `Show\Season2\` beside the existing `Season 2\`. (Your own prefs use an empty prefix, which is why this was never seen here.)
- **Fix:** Do not trim value elements (trim path fields only if needed). Round-trip tests for seasonPrefix and renameReplacementMask.

### 7. Two-option episode combo reverts the user's choice
- **Category:** 1 Correctness. **Where:** ResultsTable.java:388-405 (`setComboBoxProposedDest` re-runs `fuzzyPreSelectEpisode`), :1662 (`renameFiles` calls `ensureTableSorted`), :1936-1960, :1984-2000.
- **Problem:** Every editor rebuild re-applies the fuzzy pick over the current choice, and a sort column is always set, so every Rename rebuilds every editor first.
- **Scenario:** User picks the second title and clicks Rename; the file is renamed with the title they rejected, and chained rows follow.
- **Fix:** Apply the fuzzy pick once when listings arrive (flag on FileEpisode); rebuilds only reflect `getChosenEpisode()`.

### 8. Show lookup hangs forever on an unexpected exception
- **Category:** 7 Error handling. **Where:** ShowStore.java:551-606 (catches only two checked types; Future discarded at :365); V4Parser.java:245-247 and TvdbV4Client.java:117 (unguarded JSON parse); Series.java:109-111.
- **Problem:** A RuntimeException ends the task silently: no listener notified, query string stuck (`needsQuery()` false) for the session. Separately, a garbage episode page becomes "0 episodes" instead of a failure.
- **Scenario:** A captive portal returns HTML with HTTP 200; every file of that show stays on "Downloading", as does every later file with the same name.
- **Fix:** Catch RuntimeException in the Callable and map to FailedShow (ListingsLookup.java:67-79 already does); parsers throw TVRenamerIOException consistently.

### 9. Show pins don't record their provider
- **Category:** 1 Correctness. **Where:** UserPreferences.java:565-590; ShowSelectionEvaluator.java:238-242; ShowStore.java:557-560; EpisodeDataProvider.java:33-58.
- **Problem:** The TVMaze spec accepted mixed id namespaces because a foreign id "won't match candidates". Commit 85eeb13a broke that: a pinned id missing from results is now fetched directly by id from the current provider. Pending disambiguations also survive a provider switch.
- **Scenario:** Pins saved under TVDB, user now on TVMaze. Where the number exists in both namespaces, an unrelated show is auto-resolved "via pinned ID" with no prompt.
- **Fix:** Store `tvmaze:123` / `tvdb:123`; migrate bare legacy values as TVDB; ignore other providers' pins; clear pending disambiguations on switch.

### 10. No shared HTTP policy: rate limits, retries, consistency (RECURRING)
- **Category:** 18 API contracts (merged from providers and Movies slices). **Where:** TvMazeClient.java:435-461 and TmdbClient.java:94-111 (copy-pasted single 1.5 s retry on 429, Retry-After ignored); TvdbV4Client.java:168-192 and OmdbClient.java:186-213 (no retry); ShowStore.java:127-128 + ListingsLookup.java:31-37 (two 4-thread pools on one host); ShowName.java:461-465, Series.java:163-187 (failures cached for the session).
- **Problem:** Round 4 #10's bounded retry lived in the deleted v1 path. Now a folder with ~40 shows can exceed TVMaze's ~20 requests/10 s, the single retry lands in the same window, and real shows are cached as not-found. One TMDB 503 fails every movie row. Validate reports a timeout as "key rejected".
- **Note:** TODO.md already lists the TVMaze rate limit as a known, unreported limitation; this finding upgrades it because transient failures are cached for the whole session.
- **Fix:** One shared transport (rename out of `controller.tvdb`): per-host limiter, Retry-After, 2-3 retries with backoff on 429/5xx/IO, no session caching of transient failures, auth vs transport failure distinguished. Pin with a test (structural fix for the recurrence).

### 11. Failed overwrite-rename deletes the existing destination
- **Category:** 2 Data safety. **Where:** FileMover.java:511-522 → `failToCopy` :240-257.
- **Problem:** When an overwriting rename fails (source locked), both files are intact, but `failToCopy` sees the destination and deletes it as an "incomplete copy".
- **Scenario:** New download still locked by an AV scanner; the user's existing good copy is deleted.
- **Fix:** Only delete files this mover created.

### 12. Case-only rename never happens
- **Category:** 1 Correctness. **Where:** FileMover.java:679-688 (`WindowsPath.equals` ignores case).
- **Problem:** With overwrite on the file is "already in place"; with it off, #2 gives "(2)". The preview promises the new casing.
- **Fix:** Detect a case-only difference by comparing file name strings; let `Files.move` (or a temp hop) do the rename.

### 13. TV folder and rename format truncate at 99 characters
- **Category:** 1 Correctness. **Where:** PreferencesDialog.java:220-245 (`setTextLimit(99)`), :326-344 (Browse).
- **Problem:** SWT win32 `Text.setText` truncates to the limit, so a browsed path over 99 characters is cut mid-name; Save accepts it and moves create a new truncated folder. Token pills truncate the format the same way. The movie folder field has no limit.
- **Fix:** Drop the limit for path and format fields.

### 14. Versioned release jar has no Main-Class
- **Category:** 20 Build/CI. **Where:** build.gradle:234-245.
- **Problem:** `shadowJarVersioned` is a separate ShadowJar task and doesn't inherit the application manifest. Released `tvrenamer-426.jar` fails with "no main manifest attribute"; README says either jar runs.
- **Fix:** Make it a Copy of `tvrenamer.jar`; add a CI check that every `tvrenamer*.jar` has Main-Class.

### 15. Save applies the provider switch before the API key
- **Category:** 14 Concurrency. **Where:** PreferencesDialog.java:2163-2170; ResultsTable.java:2365-2373; TvdbV4Client.java:105-108.
- **Problem:** Change events fire synchronously; switching to v4 starts lookups before `setTvdbV4ApiKey` runs.
- **Scenario:** First-time v4 setup in one Save fails with "API key not configured", cached until the next switch.
- **Fix:** Save key and language before the provider, or defer the provider handling with asyncExec.

### 16. Provider-switch race
- **Category:** 14 Concurrency. **Where:** ShowStore.java:560 and ListingsLookup.java:62 each call `TvdbProviders.current()`; ResultsTable.java:2370-2372; Series.java:98-117.
- **Problem:** A search from the old provider finishing after the cache clear creates a Series with the old id, whose listings are then fetched from the new provider.
- **Fix:** Record the provider on Series, or a generation counter checked before publishing. Plausible (timing).

### 17. Embedded quotes split command-line arguments
- **Category:** 21 External tools. **Where:** MovieTagBuilder.java:161-176, 198-204; ProcessRunner.java:99.
- **Problem:** The JDK on Windows quotes arguments with spaces but doesn't escape embedded `"`. Harness: `She said "go home now" and left` arrived as three arguments. Overviews often contain quotes.
- **Fix:** MSVCRT-rules argv escaper in ProcessRunner (all tools), with a test.

### 18. Episode tagging timeout too short
- **Category:** 21 External tools. **Where:** Mp4MetadataTagger.java:90 (30 s), :230, :249; movies use 600 s.
- **Problem:** The ffmpeg fallback always remuxes the whole file; a 3 GB episode on an SMB share is killed every time, possibly leaving AtomicParsley's temp file behind.
- **Fix:** Reuse `SubtitleSwap.computeTimeoutSeconds`.

### 19. ffmpeg tag remux has no integrity gate
- **Category:** 2 Data safety. **Where:** Mp4MetadataTagger.java:249-252, 363-366.
- **Problem:** A truncated output with exit 0 replaces the original; a transient lock fails with no retry. The subtitle mergers guard both.
- **Fix:** Route through `SubtitleSwap.integrityGate` and `swap`.

### 20. Movie subtitle sidecars parsed as TV episodes
- **Category:** 1 Correctness. **Where:** FilenameParser.java:172; MovieFilenameParser.java:149-155 (only mkv/mp4 can be movies).
- **Problem:** `Solar.Drift.2019.1080p.srt` becomes show "Solar.Drift", S20E19, while its mkv is a movie.
- **Fix:** Classify subtitles by a same-base sibling video's kind in the batch.

### 21. MP4Box `-add` breaks on `#` (Round 4 #14, dropped)
- **Category:** 21 External tools. **Where:** Mp4SubtitleMerger.java:216.
- **Problem:** Never fixed or tracked. `Solar Drift #1.en.srt` makes MP4Box misparse the path; merge fails (no data loss).
- **Fix:** Fix plus a test pinning `buildCommand` with `#`.

### 22. Duplicate cleanup deletes permanently
- **Category:** 2 Data safety. **Where:** ResultsTable.java:2496-2499 → FileUtilities.java:822-844; MoveRunner.java:937-946.
- **Problem:** Confirmed deletes bypass the Recycle Bin; fuzzy matching (similarity ≥0.5) can list another show's episode; the list isn't de-duplicated. Items start unchecked, which mitigates.
- **Fix:** `Desktop.moveToTrash` where supported; LinkedHashSet.

### 23. Clearing ignore keywords reverts to "sample"
- **Category:** 17 Persisted state. **Where:** UserPreferencesPersistence.java:113-121, :256; UserPreferences.java:413-417.
- **Problem:** An empty list is never written, and absent means default. Harness-confirmed. (The new allow list handles this correctly.)
- **Fix:** Always write the element; present-but-empty means empty. Test.

### 24. Session Move checkbox
- **Category:** 1 Correctness. **Where:** ResultsTable.java:2866-2880, :2447, :2002-2008, :1803.
- **Problem:** The "session only" toggle writes the singleton prefs, which the next `store()` (end of every batch) persists. Conversely, changing "Enable moving" in Preferences leaves the button, header and checkbox showing the startup value while the movers use the new one.
- **Fix:** Keep the override out of UserPreferences; clear it on MOVE_SELECTED; use the live pref.

### 25. Malformed prefs.xml silently reset
- **Category:** 19 Config. **Where:** UserPreferencesPersistence.java:180-205; UserPreferences.java:1106-1127.
- **Problem:** One XML error (an unescaped `&` from a hand edit) gives defaults with no message; the next batch overwrites the file, losing overrides and pins.
- **Fix:** Copy to `prefs.xml.corrupt-<timestamp>` and show a one-time message.

### 26. Adding files walks and parses on the UI thread
- **Category:** 13 Performance (reported by two slices). **Where:** ResultsTable.java:2711-2737, :2908-2921 → EpisodeDb.java:271-358.
- **Problem:** Directory walk, parsing and row creation run in the SWT listener; a NAS folder of thousands of files shows "Not responding". UserPreferences.java:122-125 (written today) describes "file-adding threads" that don't exist.
- **Fix:** Walk and parse on a worker, publish in batches via asyncExec; fix the comment.

### 27. Table sort is O(n^2) on every Rename
- **Category:** 13 Performance. **Where:** ResultsTable.java:1906-1925, :1936-1960, :1662.
- **Problem:** Insertion sort with native `getText` per comparison, then every editor rebuilt; runs at the start of every Rename.
- **Fix:** Read values once, sort in memory, skip when order is unchanged. Also removes #7's trigger.

### 28. Debug logging cannot capture FINE
- **Category:** 22 Logging. **Where:** Launcher.java:146-147; resources/logging.properties `.level = INFO`.
- **Problem:** The handler is ALL but the root level stays INFO, so `-Dtvrenamer.debug=true` never records FINE, though CLAUDE.md and README present it as the diagnostic path. Blocks an open TODO bug.
- **Fix:** Raise the root level to FINE when debug is on.

### 29. Help and README drift (RECURRING, third round)
- **Category:** 11 Doc drift (reported by three slices). **Where:**
  - renaming.html:24, :120 ("Preferences → Renaming", "→ Moving"); renaming.html:74 (wrong label)
  - README.md:49, :56 (TMDB key and provider are on Data Sources); README.md:32 (says TVDB; TVMaze is default)
  - preferences.html:112 (default format shown as `%S S%0sE%0e %t`; actual `%S [%sx%0e] %t`, wrong since January)
  - adding-files.html:35 ("does not filter by extension", false since today's allow list) and :21 ("skipped"; ignored files are shown as ignored)
- **Fix:** Correct all. Structural: a unit test that asserts every "Preferences → X" in help/README names a real tab constant, preferences.html headings match the tab list, and documented defaults equal `DEFAULT_REPLACEMENT_MASK`, `DEFAULT_MOVIE_REPLACEMENT_MASK` and `DEFAULT_ALLOWED_EXTENSIONS`.

### 30. Real names in test data, docs and README
- **Category:** 12 Policy (merged from three slices). **Where:**
  - FilenameParserTest.java: about 40 real show titles and 58 release-group suffixes
  - StringUtilsTest.java:225, 227, 544; FileEpisodeTest.java:125, 566; MovieFilenameParserTest.java:65, 165
  - docs/Strings Spec.md (one real title throughout), docs/TVDB v4 Provider Spec.md:210
  - StringUtils.java:437 and MovieFilenameParser.java:181, 197 (comments)
  - README.md:8 (release-group suffix in the example)
- **Fix:** Replace with fictional names of the same parse shape (numeric titles, year suffixes, dotted acronyms, apostrophes). Structural: a local denylist scan (hashed, or kept outside the repo, since the list itself contains the names).

### 31. No multi-file MoveRunner tests
- **Category:** 10 Test gaps. **Where:** MoveTest.java:318/396 (single mover); ConflictTest sets `destIndex` by hand.
- **Problem:** #1-4, #11, #12, #43 live in code no test executes. No MoveRunner test covers movie rows.
- **Fix:** Tests for mkv+srt, rename-in-place, movie same-year, in-batch collision with overwrite, case-only rename, size ordering. Do this first.

### 32. CamelCase split regression
- **Category:** 1 Correctness. **Where:** StringUtils.java:424-431.
- **Problem:** `TheQuietOnes.S01E01` splits correctly, but `TheQuietOnes.US.S01E01` gives "thequietones us" because the separator test runs on the whole input. Worked before the change.
- **Fix:** Decide per token. Add tests.

### 33. Frame rate or bit depth after the year makes a movie TV
- **Category:** 1 Correctness. **Where:** MovieFilenameParser.java:124-126; FilenameParser.java:304-306.
- **Problem:** `Solar Drift (2019) 2160p 23.976fps.mkv`, `... 10 bit.mkv`, `... 60 FPS.mkv` become show "Solar Drift" S20E19.
- **Fix:** Treat decimals and numbers followed by fps/bit/ch as non-episode; keep the existing "2019 103" test.

### 34. Movie chooser always filters by the filename year
- **Category:** 1 Correctness. **Where:** MovieChooserDialog.java:152; TmdbMovieService.java:44-49.
- **Problem:** If the filename year is wrong and that year has any result, the right film never appears, even for typed queries.
- **Fix:** Year field or "any year" toggle.

### 35. Invalid movie folder string throws on every refresh
- **Category:** 19 Config. **Where:** UserPreferences.java:831, :834-840; FileEpisode.java:1121.
- **Problem:** A pasted `"D:\Movies"` (quotes from "Copy as path") is stored unchecked; `Paths.get` throws on the UI thread for every movie row.
- **Fix:** Strip quotes and validate at Save, with a message.

### 36. Sample clips inside `Sample\` folders no longer ignored
- **Category:** 1 Correctness. **Where:** EpisodeDb.java:46-58 (filename-only matching, Completed #83, today).
- **Problem:** `Release\Sample\solar.drift.s01e01.mkv` is named like the real episode, so nothing ignores it; it then collides with the episode (#1-4).
- **Fix:** Also match the immediate parent folder name, or the size floor already in TODO.

### 37. Invalid TVDB v4 key re-sent on every request
- **Category:** 18 API contracts. **Where:** TvdbV4Client.java:104-116, :144-152; TvdbProviders.java:10.
- **Problem:** A mistyped key with 150 shows sends 150+ failing logins; the token isn't invalidated on key change.
- **Fix:** Remember the auth failure per key value.

### 38. Specials never match on TVMaze
- **Category:** 1 Correctness. **Where:** TvMazeClient.java:431-433; TvMazeParser.java:549-554.
- **Problem:** TVMaze omits specials by default and gives them no episode number. S00 files fail on the default provider. Plausible (from API docs).
- **Fix:** Note in help/troubleshooting now; support later (TODO).

### 39. Tokens inside a movie title are re-expanded
- **Category:** 1 Correctness. **Where:** MovieReplacementFormatter.java:47-51.
- **Problem:** Chained `replace`: a title containing `%D` or `%Y` is corrupted. Harness-confirmed.
- **Fix:** Single-pass token scan.

### 40. Rating country handling
- **Category:** 1 Correctness. **Where:** ResultsTable.java:2397-2401, :970-979; MovieTagBuilder.java:169.
- **Problem:** Changing the country only re-looks-up unmatched rows, so matched rows keep the old country's rating. Non-US ratings are passed raw to AtomicParsley's `--contentRating`, which expects US values (plausible).
- **Fix:** Refresh matched rows' certification; map or skip non-US values for AtomicParsley.

### 41. Non-Latin movie titles never auto-pick
- **Category:** 1 Correctness. **Where:** MovieMatcher.java:94-104.
- **Fix:** Normalise with `[^\p{L}\p{N}]`.

### 42. Episode filename hardening and format validation
- **Category:** 8 Security / 19 Config (merged). **Where:** EpisodeReplacementFormatter.java:138 (`sanitiseTitle`, not `sanitisePathComponent`); UserPreferences.java:1580-1591.
- **Problem:** A title like "Aux" with mask `%t` produces a reserved device name; a missing title gives ".mkv"; a blank or token-free format is accepted, so every file gets the same name (dangerous with overwrite, see #4).
- **Fix:** `sanitisePathComponent` on the final basename; warn on Save for a blank/token-free format.

### 43. `addIndices` comparator overflow
- **Category:** 1 Correctness. **Where:** MoveRunner.java:238 (`(int)(size2 - size1)`).
- **Problem:** Differences over 2 GB wrap, so the wrong file keeps the clean name.
- **Fix:** `Long.compare`.

### 44. Bare tool names search the current directory
- **Category:** 21 External tools. **Where:** ExternalToolDetector.java:32-53; MkvMetadataTagger.java:382.
- **Fix:** Resolve PATH hits to absolute paths at detection.

### 45. Killed process not awaited
- **Category:** 15 Resources. **Where:** ProcessRunner.java:134-139.
- **Problem:** After a timeout, temp-file cleanup races the dying process's handle; orphans left beside media.
- **Fix:** `waitFor(2, SECONDS)` after `destroyForcibly`.

### 46. One v4 episode with a null id fails the listing
- **Category:** 1 Correctness. **Where:** V4Parser.java:334-340; Show.java:233-238.
- **Fix:** Skip null-id episodes in the parser.

### 47. Duplicate searches for one query string
- **Category:** 14 Concurrency. **Where:** ShowStore.java:423-427.
- **Problem:** "The Bullpen" and "the.bullpen" are different ShowNames sharing a QueryString; both start searches (adds to #10's pressure). Movies have the same gap for identical title/year.
- **Fix:** Check-and-add atomically on the QueryString.

### 48. New HttpClient per call
- **Category:** 15 Resources. **Where:** MovieLookup.java:178; PreferencesDialog.java:2394.
- **Fix:** Reuse one client (falls out of #10).

### 49. Invalid pref values silently defaulted
- **Category:** 19 Config (merged). **Where:** UserPreferences.java:224-403, :862-865, :1434-1444.
- **Problem:** Unknown provider, language, country, subtitle language, garbage booleans and one-character keywords are replaced without telling the user, mostly without a log line; a newer build's enum value is lost when an older build saves. The try/catch around `parseBoolean` (325-339, 356-360) is dead.
- **Fix:** `fromParsedXml` collects warnings; UI shows them once.

### 50. Disallowed explicit picks vanish silently
- **Category:** 7 Error handling. **Where:** EpisodeDb.java:202-206 (today's allow list).
- **Fix:** Filter silently during folder recursion only; report a count for explicit picks.

### 51. "Show selection required" is a message string
- **Category:** 9 Type safety. **Where:** ShowStore.java:584; ResultsTable.java:1027-1044, :2296-2313.
- **Problem:** Control flow matches exception text by substring, in two near-copy listeners that have drifted (the rematch path never shows "Select Show").
- **Fix:** Typed flag on FailedShow; one shared listener factory.

### 52. Select Show marking uses the extracted name
- **Category:** 1 Correctness. **Where:** ResultsTable.java:1117-1123 vs :994.
- **Fix:** Compare against `makeQueryString(episode.getFilenameShow())`.

### 53. Preferences ThemePalette never disposed
- **Category:** 15 Resources. **Where:** PreferencesDialog.java:2589-2592; ThemePalette.java:81.
- **Fix:** Dispose on shell close; register disposeExec only for app-lifetime palettes.

### 54. One Save fires several full refreshes
- **Category:** 13 Performance. **Where:** ResultsTable.java:2331-2349, :2393-2395.
- **Fix:** Pending flag plus asyncExec, as `scheduleListingRefresh` does.

### 55. Dead code
- **Category:** 3 Dead code (merged from three slices).
  - The "API discontinued" chain: `DiscontinuedApiException` (never thrown), its throws clauses, handlers in ShowStore/ShowName, `apiHasBeenDeprecated`, ResultsTable's `apiDeprecated` latch, GET_UPDATE_MESSAGE/NEED_UPDATE.
  - XPathUtilities (no references); HttpConnectionHandler's 404 special case.
  - Unused constants: TVDB_V4_KEY_LABEL_TEXT (dialog hardcodes the text), XML_SUFFIX, QUIT_LABEL, RENAME_LABEL, JUST_MOVE_LABEL, RENAME_AND_MOVE, NO_ACTION_TOOLTIP, ERROR_PARSING_XML, ERROR_PARSING_NUMBERS, TIMEOUT_DOWNLOADING, DOWNLOADING_FAILED_MESSAGE, TMP_DIR.
  - `Fields.themeMode` (written, never read); `createText`'s always-false `setSize`; `TmdbMovieService.clearCache()`; orphaned javadocs in ResultsTable (:792-797, :1132-1150).
  - The DVD dual index (EpisodeInfo, Episode, Show) is never filled by either provider: decide delete vs reuse (see out-of-scope).

### 56. Duplication across providers; misplaced shared transport
- **Category:** 5 Duplication / 6 Naming. **Where:** `str()` and year parsing duplicated in TvMazeParser/V4Parser; near-identical provider `getShowOptions`; three HTTP stacks; `TvdbV4Transport`/`JdkHttpTransport` in `controller.tvdb` used by every provider; `TvdbProviders` returns TVMaze; stale "TheTVDB API version" javadoc; "trimmed" comments that don't trim.
- **Fix:** Fold into #10's transport work.

### 57. Spec and user-visible string drift
- **Category:** 11 Doc drift. **Where:**
  - User-visible: Constants.java:166-167 PROVIDER_TOOLTIP ("Which TheTVDB API to use"); MovieLookup.java:35-36 NO_KEY_MESSAGE ("Preferences > Movies").
  - Movies Spec.md: "not yet merged", Movies tab, US-only certification, tokens without %D, out-of-scope list naming things since built.
  - Strings Spec.md: XML responses and the v1 endpoint. Unified Evaluator Spec.md:88: `TheTVDBProvider`.
  - TVDB v4 Title Language Spec: says title-language change is a no-op for existing rows (it refreshes), fallback and retry rules differ from code. TVDB v4 Provider Spec: "English only", parse error behaviour (see #8).
  - TVMaze spec :161-163 pin assumption (see #9). SubtitleSwap.java:21 cites a deleted spec.
- **Fix:** Update; user-visible strings first.

### 58. Build metadata can be stale in incremental builds
- **Category:** 20 Build/CI. **Where:** build.gradle:168-184 (outputs, no inputs).
- **Fix:** `inputs.property` for build number and SHA. Plausible (Gradle up-to-date rules; masked by the mandated clean build).

### 59. CI does zero-signal work
- **Category:** 20 Build/CI. **Where:** build.gradle:35-46, 1-9.
- **Problem:** SpotBugs runs every build (~24 s), finds bugs, `ignoreFailures = true`, report never uploaded. Unused dist tasks also run.
- **Fix:** Upload the report or adopt a ratcheting baseline; disable dist tasks.

### 60. Supply-chain pinning gaps
- **Category:** 20 Build/CI. **Where:** windows-build.yml:17-40; gradle-wrapper.properties.
- **Problem:** Actions pinned by tag, no `distributionSha256Sum`, no Gradle dependency verification. Counterpoint: SHA pinning adds bump churn; setup-gradle validates the wrapper jar.
- **Fix:** Pin action SHAs; add wrapper checksum; consider verification metadata.

### 61. Stale build comments, missing Gson, dead test resource
- **Category:** 11 Doc drift / 3 Dead code. **Where:** build.gradle:97-102 (run number), :190-191 (orphan SWT comment), :77 (Gson "for v4" only); README.md:154-156 and CLAUDE.md dependency lists omit Gson; src/test/resources/TestMain.java (points to a missing script).

### 62. Logging gaps
- **Category:** 22 Logging. **Where:** UserPreferences.java:1622-1660 (`toString` omits provider and title language); HttpConnectionHandler.java:65 + UpdateChecker.java:63-68 (same offline failure logged twice with traces); MovieLookup.java:89, 145 (stack trace per movie at INFO).
- **Fix:** Add fields; one line at INFO, stack at FINE.

### 63. Inconsistent separators, labels and event handling
- **Category:** 6 Naming. **Where:** UserPreferences.java:1511 vs Constants.java:123; dialog labels; ResultsTable.java:2397-2408.
- **Problem:** Adjacent General-tab fields accept different separators (allow list takes spaces, ignore keywords does not), so "sample proof" is one keyword. Labels mix colons and case styles. The preference-event switch silently ignores new values; an exhaustive switch would catch them.
- **Fix:** Same separators for both; pick one label style; exhaustive switch.

### 64. Functional tokens name real companies
- **Category:** 12 Policy. **Where:** FileEpisode.java:1332 (streaming source tags in a junk-token regex); MovieFilenameParser.java:46-55, MoviePreferenceSections.java:141, help/movies.html:49 (edition keywords naming a disc distributor and a large-format brand).
- **Problem:** Needed for parsing, but the rule as written forbids them.
- **Fix:** Add a "functional parsing tokens" exception to CLAUDE.md; keep tooltip/help wording generic. Also clarify whether README may name players (README.md:38).

### 65. TODO.md hygiene
- **Category:** 23 TODO audit. **Where:** docs/TODO.md:45, :51-52; Code-Review-260708.md:685-690.
- **Problem:** Round 4's re-detect action and ResultsTable decomposition never reached TODO.md; movies "shipped on feature/movies" is stale; the ignore-keyword half of the extras/samples item is done.
- **Fix:** Update TODO.md. Structural: add to Code Review Spec.md: "out-of-scope items are added to TODO.md in the same commit as the review document." (The TODO.md additions for this round are already made: see Out-of-scope below.)

---

## Coverage

| # | Category | Findings |
|---|---|---|
| 1 | Correctness | 7, 9, 12, 13, 20, 24, 32, 33, 34, 36, 38, 39, 40, 41, 43, 46, 52 |
| 2 | Data safety on user files | 1, 2, 3, 4, 5, 11, 19, 22. Also checked: cross-volume copy failure keeps the source; long paths handled by NIO; delete-after-merge only after success. |
| 3 | Dead code | 55, 61 |
| 4 | Dead dependencies | **No findings.** Gson used by six classes, SWT is the UI. No known CVE for the current versions (advisories after the reviewers' knowledge cutoff not checked). |
| 5 | Duplication | 56 (and 19, 51) |
| 6 | Naming & consistency | 56, 63 |
| 7 | Error handling | 8, 50 |
| 8 | Security | 42. XML parsing still hardened; poster paths validated; ids regex-checked before URLs; keys never logged. |
| 9 | Type safety | 51. No raw types or unchecked casts found; setData keys are constants. |
| 10 | Test gaps | 31; regression tests listed with 6, 7, 21, 23, 32 |
| 11 | Documentation drift | 29, 57, 61 |
| 12 | Project-policy compliance | 30, 64 |
| 13 | Performance | 26, 27, 54 |
| 14 | Concurrency & UI thread | 15, 16, 47. Movie callbacks and dialogs re-check disposal correctly. |
| 15 | Resource lifecycle | 45, 48, 53. Poster Images disposed; TableEditor disposal holds. |
| 16 | File I/O correctness | **No findings** beyond the data-safety items. `writeStringAtomically` is sound. |
| 17 | Persisted-state compatibility | 6, 23. Removed preload setting loads cleanly; allowedExtensions handles absent vs empty. |
| 18 | API contracts | 10, 37 |
| 19 | Configuration hygiene | 25, 35, 42, 49 |
| 20 | Build, packaging & CI | 14, 58, 59, 60 |
| 21 | External tools | 17, 18, 21, 44 |
| 22 | Logging | 28, 62 |
| 23 | TODO audit | 65. Zero TODO/FIXME/HACK markers in src. |

---

## Out-of-scope items (added to TODO.md with this document)

- Preview computed by the same code that executes (would show `versions\`, "(2)" and case changes). Structural fix for the preview/execution drift behind #1, #2, #3, #12.
- Batch undo journal (source → destination log).
- External-tool re-detect action (carried from Round 4).
- ResultsTable decomposition: row-sort model and listing-callback factory first (makes #7, #27, #51 testable). Carried from Round 4.
- Per-episode DVD-to-aired fallback for TVDB v4 reusing the DVD dual index (alternative to deleting it in #55).
- TVMaze specials mapped to S00; TVMaze aliases for scoring.
- Watchdog for rows stuck on "Downloading".
- Long-path (>260) support in external tools.
- Treat `.avi` and other containers as possible movies.
- Thumbnail cache across poster-chooser openings.
- Re-filter existing rows when the allowed-extensions list changes.
- "Save unvalidated" option for Matching rows when offline; validate pins against the provider selected in the dialog.
- Build the format preview from `EpisodeReplacementFormatter` instead of a duplicated replace chain.
- SpotBugs ratcheting baseline (if #59 takes the upload route).

---

## Suggested implementation order

1. **Data safety (tests first):** 31, then 1, 2, 3, 43, 4, 11, 5, 12, 22, 36.
2. **Silent wrong results:** 6, 7, 8, 23, 13, 15, 42, 20, 33, 32, 39.
3. **Network:** 10 (with 56, 48), then 9, 16, 37, 47, 46, 38.
4. **External tools:** 17, 18, 19, 21, 44, 45.
5. **Preferences and config:** 24, 25, 35, 49, 50, 63, 53, 54.
6. **UI performance:** 26, 27 (after 7).
7. **Docs, policy, build:** 29 (with its test), 57, 30, 64, 14, 28, 58, 59, 60, 61, 65.
8. **Cleanup and polish:** 55, 51, 52, 62, 34, 40, 41.
