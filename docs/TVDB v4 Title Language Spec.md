# TVDB v4 Title Language — Design Spec

## Context

TVRenamer renames files using the show name (`%S`) and episode title (`%t`)
returned by the provider. Under the v4 provider these currently come back in the
show's **primary language** — whatever the series was originally catalogued in.
For a show whose primary language is not the user's, the output is "wrong
language": e.g. a series catalogued in Spanish renames to its Spanish title even
when the user wants English.

Verified against the live v4 API (2026-08-04):

- **Matching is already language-agnostic.** Searching a series by either its
  original-language name or its English name returns the *same* series id. So
  this feature is about **output**, not matching — no search change is needed.
- **Series name is translatable** via `GET /series/{id}/translations/{lang}`
  (returns the translated `name`). The series object also exposes a
  `nameTranslations` array listing which language codes are available.
- **Episode titles are translatable** via
  `GET /series/{id}/episodes/{season-type}/{lang}` (returns per-episode `name`
  in the requested language, falling back per-episode to the default where a
  translation is absent).
- The language-specific *episodes* endpoint does **not** translate the series
  object embedded in its envelope — so the series name needs its own
  translations call.

**Goal:** let the user pick a **Title language** (default English) that governs
the language of the show name and episode titles written into renamed files
under the v4 provider.

## Non-goals / out of scope
- The TVMaze provider. Its titles are English-only and it has no translation
  support. The Title-language setting is ignored (and its control disabled)
  when TVMaze is selected. (An earlier TheTVDB v1 XML provider, also
  English-only, has been removed.)
- Changing matching / search behaviour (already language-agnostic).
- Subtitle language (a separate, unrelated preference).
- Translating anything other than `%S` and `%t`.

## Decisions (settled with the user)
- The setting governs **both** the show name (`%S`) and episode titles (`%t`).
- **Default is English (`eng`)**. The translation is fetched for every resolved
  series regardless of language (English included) and applied when non-blank —
  there is no skip. English-primary shows are visually unchanged (the English
  translation equals the original), but non-English-primary shows now render in
  English by default, which is the feature's intent.
- Graceful fallback to the show's primary/default language when a translation
  is unavailable — never a blank title.
- v4-only; TVMaze is untouched by the setting.

## Language list

A new enum `TitleLanguage` (display name → ISO 639-2/T code), English first/default:

| Display | Code | | Display | Code |
|---|---|---|---|---|
| English | `eng` | | Japanese | `jpn` |
| Spanish | `spa` | | Korean | `kor` |
| French | `fra` | | Chinese | `zho` |
| German | `deu` | | Arabic | `ara` |
| Italian | `ita` | | Swedish | `swe` |
| Portuguese | `por` | | Polish | `pol` |
| Dutch | `nld` | | Turkish | `tur` |
| Russian | `rus` | | | |

Modelled on `ThemeMode`/`EpisodeDataProviderType`: `toString()` returns the
display name (for the UI combo and persistence-by-name), a `code()` accessor
returns the 3-letter API code, and `fromString(...)` is case-insensitive.

## Architecture

### Preference
- New `titleLanguage` preference on `UserPreferences` (enum `TitleLanguage`,
  default `ENGLISH`), persisted exactly like `themeMode` — register in the
  constructor default, `fromParsedXml`, `UserPreferencesPersistence.persist()`
  + `SCALAR_FIELDS`, and add a `TITLE_LANGUAGE` value to the `UserPreference`
  enum. Setter guards with `valuesAreDifferent` + `preferenceChanged`.

### Episode titles (the clean path)
The title flows through a mutable pipeline set entirely in the parser
(`EpisodeInfo.episodeName` → `Episode.title` → `%t`), so only the request URL
changes:
- Thread the language code from `TheTVDBv4Provider.getSeriesListing` →
  `fetchAll(...)` → `TvdbV4Client.episodesJson(id, seasonType, lang, page)`,
  building `/series/{id}/episodes/{seasonType}/{lang}?page=N`.
- Wrap the language request in a try/fallback: if the language-qualified
  request **throws** (non-200, network or parse failure; `fetchAll`), retry the
  un-qualified `/series/{id}/episodes/{seasonType}` (default language). An empty
  200 response is not a failure and is not retried.
- A language-qualified listing that succeeds can still carry `"name": null` for
  episodes with no translation (a series with no translated titles at all
  comes back with every title null). `fillMissingTitles` then fetches the
  un-qualified listing once and fills each missing title from it, matched by
  episode id. If that second fetch fails the listing is kept as is: a missing
  title must not cost the whole listing.
- Interaction with the existing DVD-order fallback: season-type is chosen first
  (`dvd` vs `default`; a DVD fetch that is empty **or fails** falls back to
  `default`, only a failed `default` fetch is fatal), then the
  language segment is appended to whichever season-type is used; a failed
  language request falls back to that same season-type without a language
  segment.

### Series name (needs a display-name override)
`ShowOption.name` is `final` and the `Series` is created at *search* time from
the primary-language name, so the translated name cannot be injected there
cheaply (search returns candidates; translating each would be N extra calls and
would also pollute the disambiguation UI with translated names). Instead:
- Add `TvdbV4Client.seriesTranslationName(id, lang)` →
  `GET /series/{id}/translations/{lang}`, returning the translated `name` (or
  null if unavailable / call fails).
- Add a **mutable display-name override** to `Show` (or `ShowOption`): a
  nullable `displayNameOverride` field with a setter; `getName()` returns the
  override when set, otherwise the original `name`. This is the single read
  point for `%S` (`EpisodeReplacementFormatter` reads `show.getName()`), so no
  formatter change is needed.
- In `TheTVDBv4Provider.getSeriesListing` (where the resolved series id is
  available): **reset** the override first (so a prior provider/language choice
  can't leak via the cached `Series` in `KNOWN_SERIES`), then, if the title
  language is not the show's already-default, fetch the translation and set the
  override when a non-blank translated name is returned. If the language is
  unavailable, leave the override cleared → original name is used.
  (As built, the translation is requested for every resolved series, English
  included; there is no "already default" skip.)
- The reset-then-maybe-set discipline makes the override deterministic on every
  listings fetch, which also addresses the cross-provider `KNOWN_SERIES` cache
  note deferred from the previous review (a v4-set name can no longer persist
  onto a later v1 lookup of the same series).

### UI
- Add a **Title language** dropdown to the "TV data provider" group in
  Preferences → Data Sources, populated from `TitleLanguage.values()`.
- Enabled only when the v4 provider is selected (mirror the existing
  enable/disable of the API-key field via `updateProviderControlsEnabled()`);
  disabled with TVMaze since TVMaze titles are English-only.
- Load the current value on open; read back + commit in `savePreferences()`
  (mirror the `themeMode`/provider combo round-trip).

### Re-match on change (as built: existing rows are refreshed)
Changing the title language (or the DVD-order preference) refreshes rows that
are already resolved, once per Save. `ResultsTable.updateUserPreferences`
handles `TITLE_LANGUAGE` and `PREFER_DVD_ORDER` by calling
`scheduleListingRefresh()`, which defers one pass with `asyncExec` so a Save that
changes both runs a single refresh. The pass is skipped when the selected
provider does not support ordering and language (TVMaze). Otherwise it clears
the cached `Series` and the query cache (a cached `Series` keeps its listing,
so the old language would be handed back) and re-matches every row that has a
resolved show. The listing fetch resets and re-applies the display-name
override, so the series name follows the new language too.

The first version of this feature applied the language only to subsequently
matched files; that was changed because users expect the visible table to
follow the setting.

## Insertion points (from code mapping)
- `%S` read: `EpisodeReplacementFormatter` `show.getName()`; stored value
  `ShowOption.name` (final) + new `displayNameOverride`.
- `%t` read: `EpisodeReplacementFormatter` `episode.getTitle()`; value
  `Episode.title` ← `EpisodeInfo.episodeName` ← `V4Parser.parseEpisodes` `name`.
- v4 HTTP: `TvdbV4Client.episodesJson` (add lang segment) + new
  `seriesTranslationName`.
- Prefs: `UserPreferences`, `UserPreferencesPersistence`, `UserPreference`,
  `PreferencesDialog` (mirror `themeMode` + the provider group).

## Fallback semantics (summary)
1. Title language = show's primary language (or English on an English-primary
   show) → behaves exactly as today.
2. Series translation missing for the chosen language → original series name.
3. Episode translation missing → TVDB returns the default per-episode name.
4. Language-qualified episodes request errors → retry without the language
   segment (same season-type).
   Language-qualified request succeeds but some titles are null → fill those
   from the un-qualified listing, matched by episode id.
5. Never produce an empty `%S`/`%t`.

## Testing
Unit tests (no network; fictional show/episode names, e.g. a series with a
Spanish primary name and an English translation, both invented):
- `TitleLanguage.fromString` / `code()` round-trip.
- `titleLanguage` preference persistence round-trip + default English.
- `TvdbV4Client` URL construction: episodes URL includes `/{lang}`; translation
  URL is `/series/{id}/translations/{lang}`.
- v4 provider: display-name override set from a stubbed translation; override
  reset when translation absent; episode-language fallback to the un-qualified
  endpoint on error/empty.
- `getName()` returns the override when set, the original name otherwise.
- Existing v4 and TVMaze tests remain green.

## Verification (end-to-end, Windows)
1. `./gradlew build`; then `shadowJar createExe`.
2. Preferences → Data Sources → v4 selected → set Title language = English; add a
   file for a non-English-primary show → confirm `%S` and `%t` render in
   English. Switch Title language to the show's primary language → confirm the
   original-language title. Switch to a language the show lacks → confirm
   graceful fallback to the primary-language name (no blank).
3. Confirm the dropdown is disabled under the TVMaze provider.
4. `-Dtvrenamer.debug=true`: confirm the episodes request carries the language
   segment and a single translations call per resolved series.

## Risks / counterpoints
- **Extra API call per resolved series** (the translations fetch). Bounded (one
  per series, cached by `Series`) and issued unconditionally for every resolved
  series regardless of language — never skipped; an accepted cost.
- **New mutable field on an otherwise-immutable `ShowOption`/`Show`.** Kept
  minimal (one nullable override + setter) and made safe by the reset-on-every-
  listings-fetch discipline; still a small departure from the current immutable
  design.
- **Episode-level translations are sparser than series-level** on TVDB. Many
  shows have a translated series name but only default-language episode titles;
  the per-episode fallback means the user may see a translated show name with
  original-language episode titles. This is TVDB data completeness, not a bug —
  worth noting in the help text.
- **TVMaze asymmetry**: the setting does nothing under TVMaze. Disabling the
  control communicates this, but a user switching providers may be surprised;
  the help page states the setting is TheTVDB v4 only.
