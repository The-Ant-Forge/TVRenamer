# Code Review Spec

How we run the periodic consolidation review. CLAUDE.md points here; read this
file in full before starting a review.

---

## When

Review all source, tests, build config, CI, docs, and metadata **after each
major feature ships, or after ~30 commits since the last review, whichever
comes first**. Count the commits since the last review with
`git log --oneline --since=<date of last Code-Review-*.md>`.

### Scope

- **Full depth** for code added or changed since the previous review.
- **Lighter sweep** over everything else, mainly looking for cross-cutting
  duplication between old and new code, which is what a consolidation
  review is for.

---

## Process

1. **Carry forward first.** Re-read the previous `docs/Code-Review-*.md`.
   - Re-check every DEFERRED item: still relevant? Still deferred?
   - Look for **recurring** findings: anything found again that was "fixed"
     before. A recurring finding needs a structural fix (a guard, a test, a
     build check), not another manual edit. Say so in the finding.
2. **Produce the review document.** Do NOT implement during the review.
3. Review and approve findings with the user.
4. Implement approved items in focused commits.
5. Re-run tests after each change (`./gradlew build`; `./gradlew clean build`
   before pushing).
6. **Close out.** Out-of-scope items from the review are added to
   `docs/TODO.md` in the same commit as the review document, so they are not
   lost between the review and the next one.

---

## Checklist

Each concern has exactly **one** home. If a finding fits several categories,
file it once, under the most specific one, so it isn't reported twice.

1. **Correctness** - logic errors, wrong edge-case behaviour, broken state
   transitions. Domain hotspots: filename parsing, episode and movie
   matching, rename-format token expansion, results-table row state
   transitions.
2. **Data safety on user files** - never lose or damage the user's media.
   Destination-already-exists handling, case-only renames on
   case-insensitive NTFS, cross-volume move that fails partway through
   copy-then-delete, paths over 260 characters, Unicode normalisation of
   names, delete paths (duplicate cleanup), preview vs. what is actually
   executed.
3. **Dead code** - unused functions, classes, modules, imports, config keys.
4. **Dead dependencies** - libraries unused or underused; CVE exposure.
   (Version currency is out of scope; it belongs to the dependency-update
   process.)
5. **Duplication** - repeated or near-identical logic that should be shared.
6. **Naming & consistency** - mixed conventions, unclear names, stale
   comments.
7. **Error handling** - inconsistent patterns, swallowed exceptions, missing
   user-facing messages.
8. **Security (desktop threat model)** - XML parsing hardening (XXE/doctype
   resolution in XmlUtilities, for provider responses and user-editable
   prefs/overrides files); path handling (destination traversal, Windows
   reserved names in generated filenames); secrets in source or logs.
   Command-line construction for external tools lives in #21.
9. **Type safety (Java)** - raw types, unchecked casts, `@SuppressWarnings`
   audit, null-contract consistency, stringly-typed keys (e.g. `setData`
   magic strings, where typos fail silently), enums vs string constants.
10. **Test gaps** - untested code paths, stale tests, missing edge cases.
    Named checks: (a) logic trapped in the untested `view/` layer that could
    be extracted and unit-tested; (b) recent bug fixes that shipped without
    a regression test pinning the behaviour.
11. **Documentation drift** - README, docstrings, `docs/*Spec.md` files, and
    the in-app help pages (`src/main/resources/help/*.html`) that no longer
    match the code. Check help pages especially after any UI or
    preferences change.
12. **Project-policy compliance** - no real TV show names, streaming
    services, studios, or release/scene-group names in code, comments,
    tests, test data, docs, or help (see CLAUDE.md for the media-player
    exception).
13. **Performance** - focus on what users feel: work blocking the SWT UI
    thread, and behaviour with large batches (thousands of files).
14. **Concurrency & UI thread safety** - SWT widget access from the correct
    thread, safe handoff from workers, cancellation/timeouts. Includes a
    static mutable state audit: caches, test seams, reset paths,
    cross-instance leakage (detection caches in mergers/taggers, ShowStore,
    SubtitleSwap).
15. **Resource lifecycle & disposal** - SWT resources (Color, Font, Image),
    streams, executors, shutdown hooks, missing cleanup on error paths.
16. **File I/O correctness** - path normalisation, encoding, atomicity,
    partial-write recovery, platform path differences. (Risk to the user's
    media files goes in #2; this is about the app's own files and I/O
    mechanics.)
17. **Persisted-state compatibility** - prefs and overrides files across
    versions: old files with removed or renamed keys load cleanly; a file
    written by a newer build doesn't silently lose settings in an older one;
    removed keys are dropped rather than carried forever; migration paths
    are tested.
18. **API contract correctness** - HTTP status handling, retries/backoff,
    rate limits, serialization mismatches, schema drift. Check
    **consistency across providers** (TVDB, TVMaze, TMDB, OMDb): shared
    error/retry/rate-limit behaviour rather than per-provider variants.
19. **Configuration hygiene** - magic numbers, hardcoded values, safe
    defaults. Invalid config must be **detected and reported to the user**,
    never silently defaulted and never a startup crash.
20. **Build, packaging & CI** - `build.gradle`, Launch4j config, shadowJar
    manifest (SWT-OS/SWT-Arch), `.github/workflows/*.yml` (do the upload
    globs match real artifacts?), lockfile freshness, reproducibility.
21. **External tool integration** - command-line construction safety
    (filenames containing `:`, `=`, `#`, quotes; attacker-influenceable
    media filenames), output-parsing resilience to tool version drift
    (mkvmerge JSON, MP4Box -info), detection-cache correctness and reset
    paths, process lifecycle (timeouts, stream draining, orphaned children),
    graceful degradation when a tool is absent.
22. **Logging & diagnosability** - adequate debug signal, no sensitive data
    in logs, actionable error context.
23. **TODO/FIXME/HACK audit** - resolve or remove stale markers; reconcile
    TODO.md against Completed.md (resolved items must move, not linger).

---

## Deliverable

A review document at `docs/Code-Review-YYMMDD.md` containing:

- **Carry-forward section** - status of the previous review's deferred and
  recurring items.
- **Summary table** - Category, Description, Action, Impact, Effort, Risk.
- **Detailed findings** ranked by impact (then effort) **across the whole
  review**, not in checklist order.
- **Coverage table** - every checklist category listed with either the
  finding numbers filed under it or **"No findings"**.
- **Out-of-scope items** noted for TODO.md.

### "No findings" is a valid result

The checklist is a list of places to look, **not a quota**. If a category
has nothing worth acting on, write "No findings" for it in the coverage
table and move on. Do not pad a category with weak or speculative findings
to fill it. A short review with real findings is better than a long one
padded out. Optionally add one line on what was checked, so "No findings"
reads as "looked, found nothing" rather than "skipped".
